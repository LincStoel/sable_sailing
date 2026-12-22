package com.lincstoel.sablesailing.sail;

import com.google.common.collect.ImmutableList;
import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.mixin.KineticEffectHandlerAccessor;
import com.lincstoel.sablesailing.wind.Wind;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.content.contraptions.IDisplayAssemblyExceptions;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.utility.CreateLang;
import com.simibubi.create.foundation.utility.ServerSpeedProvider;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

public class HalyardWinchBlockEntity extends KineticBlockEntity
        implements IControlContraption, IDisplayAssemblyExceptions, BlockEntitySubLevelActor {
    /** One step of the slider that sets how far the shaft turns to furl the sail. */
    private static final int DEGREES_PER_STEP = 45;
    private static final int MAX_STEPS = 64;
    private static final int DEFAULT_STEPS = 8;
    /** Where a sail with no room for its rolls stops: nearly in, but still out. */
    private static final float JAMMED = 0.02f;
    /** How far from a new winch to look for rolls left behind by the one it replaces. */
    private static final int ADOPT_REACH = 64;

    private enum State {
        /** The sail, if there is one, is ordinary blocks. */
        LOOSE,
        /** The sail is a contraption, wholly or partly out. */
        SET,
        /** The sail is rolled up in {@link FurledSailBlock}s. */
        FURLED
    }

    private State state = State.LOOSE;
    /** How far out the sail is, from 0 (furled) to 1 (fully set). */
    private float openness = 1;
    private float previousOpenness = 1;
    /** On the client, what the server last said, kept moving in between; {@link #openness} eases towards it. */
    private float serverOpenness = 1;
    /** How far the furthest roll is from the one at the winch. */
    private int rollReach;
    private int windBlocks;
    @Nullable
    private AssemblyException lastException;
    /** Whether the next update should have clients flash the winch. */
    private boolean flashFailure;

    private ScrollValueBehaviour turns;
    @Nullable
    private SailContraptionEntity sail;
    /** The honey glue of the sail that was last unpacked, and when that was. */
    private List<Entity> unpackedGlue = List.of();
    private long unpackedAt = -1;
    @Nullable
    private List<SailForce.Cloth> cloth;

    public HalyardWinchBlockEntity(BlockPos pos, BlockState blockState) {
        super(SailingRegistry.HALYARD_WINCH_BE.get(), pos, blockState);
        setLazyTickRate(3);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        turns = new TurnsBehaviour(this);
        behaviours.add(turns);
    }

    /** The side to take a sail from: the first that touches cloth, or failing that, an accessory such as a chain. */
    private Direction findSail() {
        List<Direction> sides = HalyardWinchBlock.sailSides(getBlockState());
        for (Predicate<BlockState> wanted : List.<Predicate<BlockState>>of(SailBlocks::catchesWind, SailBlocks::isAllowed)) {
            for (Direction side : sides) {
                if (wanted.test(level.getBlockState(worldPosition.relative(side)))) {
                    return side;
                }
            }
        }
        return sides.getFirst();
    }

    public boolean isFurled() {
        return state == State.FURLED;
    }

    public boolean isSet() {
        return state == State.SET;
    }

    public float openness(float partialTick) {
        return state == State.FURLED ? 0 : Mth.lerp(partialTick, previousOpenness, openness);
    }

    @Nullable
    public SailContraption sail() {
        return sail != null && sail.getContraption() instanceof SailContraption contraption ? contraption : null;
    }

    // Assembling

    void toggleAssembled(Player player) {
        if (state == State.SET && sail == null) {
            // Another contraption, such as one on a Mechanical Bearing, picked up the winch and left its sail as blocks.
            state = State.LOOSE;
        }
        switch (state) {
            case LOOSE -> assemble();
            case SET -> {
                if (openness >= 1) {
                    unpackSail();
                } else {
                    player.displayClientMessage(Component.translatable("sable_sailing.winch.unfurl_first"), true);
                }
            }
            case FURLED -> player.displayClientMessage(Component.translatable("sable_sailing.winch.unfurl_first"), true);
        }
    }

    public void assemble() {
        if (adoptRolls()) {
            return;
        }
        SailContraption contraption = new SailContraption(findSail());
        try {
            if (!contraption.assemble(level, worldPosition)) {
                return;
            }
            lastException = null;
        } catch (AssemblyException e) {
            fail(e);
            return;
        }
        contraption.takeFromWorld(level);
        openness = 1;
        hoist(contraption);
        AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(level, worldPosition);
    }

    /** Says why the winch can't do as it was told, in the goggle tooltip and with a red flash. */
    private void fail(AssemblyException reason) {
        lastException = reason;
        flashFailure = true;
        notifyUpdate();
    }

    /** Takes charge of a furled sail whose winch was broken, if this one has been put in its place. */
    private boolean adoptRolls() {
        List<FurledSailBlockEntity> rolls = findRolls(ADOPT_REACH);
        if (rolls.isEmpty()) {
            return false;
        }
        state = State.FURLED;
        openness = 0;
        rollReach = rolls.stream().mapToInt(FurledSailBlockEntity::reach).max().orElseThrow();
        windBlocks = (int) rolls.stream().flatMap(roll -> roll.sails().stream())
                .filter(block -> SailBlocks.catchesWind(block.state())).count();
        lastException = null;
        notifyUpdate();
        return true;
    }

    private void hoist(SailContraption contraption) {
        sail = SailContraptionEntity.create(level, this, contraption);
        cloth = null;
        state = State.SET;
        level.addFreshEntity(sail);
        windBlocks = cloth().size();
        notifyUpdate();
    }

    /** Turns a set sail back into ordinary blocks, all the way out. */
    public void unpackSail() {
        if (sail != null) {
            sail.disassemble();
        }
    }

    /** Lets go of a sail that was turned back into blocks or destroyed. */
    void onSailGone(SailContraptionEntity entity) {
        if (entity == sail) {
            sail = null;
            cloth = null;
            state = State.LOOSE;
            openness = 1;
            windBlocks = 0;
            notifyUpdate();
        }
    }

    void onGlueUnpacked(List<Entity> honeyGlue) {
        unpackedGlue = honeyGlue;
        unpackedAt = level.getGameTime();
    }

    /**
     * Has the sail's honey glue follow a winch that is being moved to or from a ship, or to another one. All that unpacks
     * a set sail first, and by then the Physics Assembler has already looked for the glue that is to come along.
     */
    void takeGlueAlong(Level to, BlockPos offset) {
        if (unpackedAt == level.getGameTime()) {
            for (Entity glue : unpackedGlue) {
                // On the way back to the world, it has seen to it itself.
                if (!glue.isRemoved()) {
                    HoneyGlue.place(to, glue.getBoundingBox().move(offset));
                    glue.discard();
                }
            }
        }
        unpackedGlue = List.of();
    }

    @Override
    public void remove() {
        if (!level.isClientSide) {
            unpackSail();
        }
        super.remove();
    }

    // Furling

    /** How much a tick's turning lets the sail out, or if negative, takes it in. */
    private float opennessPerTick() {
        return convertToAngular(getSpeed()) / (turns.getValue() * DEGREES_PER_STEP);
    }

    @Override
    public void tick() {
        super.tick();
        previousOpenness = openness;
        if (level.isClientSide) {
            if (state == State.SET) {
                serverOpenness = Mth.clamp(serverOpenness + opennessPerTick() * ServerSpeedProvider.get(), 0, 1);
                openness = Math.abs(serverOpenness - openness) < 0.002f ? serverOpenness
                        : Mth.lerp(0.5f, openness, serverOpenness);
            }
            return;
        }
        float change = opennessPerTick();
        if (change == 0) {
            return;
        }
        if (state == State.SET && sail != null) {
            float before = openness;
            openness = Mth.clamp(openness + change, 0, 1);
            if (openness == 0) {
                furl();
            } else if (openness == 1 && before < 1) {
                level.playSound(null, worldPosition, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 0.6f);
                notifyUpdate();
            }
        } else if (state == State.FURLED && change > 0) {
            unfurl();
        }
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        if (!level.isClientSide && state == State.SET && getSpeed() != 0) {
            notifyUpdate();
        }
    }

    /** Swaps the sail for rolls along its edge, each taking the blocks nearest to it. */
    private void furl() {
        SailContraption contraption = sail();
        BlockPos anchor = worldPosition.relative(contraption.getFacing());
        Map<SailLayout.Roll, List<StructureBlockInfo>> shares = shareOut(level, anchor, contraption);
        if (shares.isEmpty()) {
            openness = JAMMED;
            if (lastException == null) {
                fail(SailAssemblyException.noRoom());
            }
            return;
        }
        SailLayout.Roll atWinch = shares.keySet().stream()
                .min(Comparator.comparingInt(roll -> roll.pos().distManhattan(BlockPos.ZERO))).orElseThrow();

        SailContraptionEntity furled = sail;
        sail = null;
        cloth = null;
        state = State.FURLED;
        openness = 0;
        rollReach = 0;
        for (SailLayout.Roll roll : shares.keySet()) {
            for (Direction.Axis axis : Direction.Axis.values()) {
                rollReach = Math.max(rollReach, Math.abs(roll.pos().get(axis)));
            }
        }
        lastException = null;
        furled.discard();
        shares.forEach((roll, blocks) -> {
            BlockPos pos = anchor.offset(roll.pos());
            level.setBlock(pos, rollState(contraption.getFacing(), roll, blocks), Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof FurledSailBlockEntity holder) {
                holder.store(worldPosition.subtract(pos), rollReach,
                        blocks.stream().map(block -> new PackedSailBlock(block.pos().subtract(roll.pos()),
                                block.state(), block.nbt())).toList(),
                        roll == atWinch ? from(roll, contraption.glue()) : List.of(),
                        roll == atWinch ? from(roll, contraption.honeyGlue()) : List.of());
            }
        });
        level.playSound(null, worldPosition, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1f, 0.8f);
        notifyUpdate();
    }

    private static List<AABB> from(SailLayout.Roll roll, List<AABB> glue) {
        return glue.stream().map(box -> box.move(BlockPos.ZERO.subtract(roll.pos()))).toList();
    }

    /** Which of a sail's blocks go into which roll: each into the nearest. Empty if there is no room for any rolls. */
    public static Map<SailLayout.Roll, List<StructureBlockInfo>> shareOut(Level level, BlockPos anchor, SailContraption sail) {
        return shareOut(heldRolls(level, anchor, sail), sail.getBlocks().values());
    }

    /** Which blocks go into which of the given rolls: each into the nearest. Empty if there are no rolls. */
    public static Map<SailLayout.Roll, List<StructureBlockInfo>> shareOut(List<SailLayout.Roll> rolls,
            Collection<StructureBlockInfo> blocks) {
        Map<SailLayout.Roll, List<StructureBlockInfo>> shares = new HashMap<>();
        if (!rolls.isEmpty()) {
            for (StructureBlockInfo block : blocks) {
                SailLayout.Roll nearest = rolls.stream()
                        .min(Comparator.comparingInt(roll -> roll.pos().distManhattan(block.pos()))).orElseThrow();
                shares.computeIfAbsent(nearest, roll -> new ArrayList<>()).add(block);
            }
        }
        return shares;
    }

    /**
     * The rolls that there is room for and that something holds up: the winch, a spar, or another roll. One past a gap,
     * where a roll was broken, would hang in mid-air, and a ship would sail off without it.
     */
    private static List<SailLayout.Roll> heldRolls(Level level, BlockPos anchor, SailContraption sail) {
        Map<BlockPos, SailLayout.Roll> loose = new LinkedHashMap<>();
        for (SailLayout.Roll roll : sail.layout().rolls()) {
            if (level.getBlockState(anchor.offset(roll.pos())).canBeReplaced()) {
                loose.put(roll.pos(), roll);
            }
        }
        List<SailLayout.Roll> held = new ArrayList<>();
        for (SailLayout.Roll roll : loose.values()) {
            for (Direction side : List.of(sail.getFacing().getOpposite(), roll.along(), roll.along().getOpposite())) {
                if (!held.contains(roll) && !level.getBlockState(anchor.offset(roll.pos()).relative(side)).canBeReplaced()) {
                    held.add(roll);
                }
            }
        }
        held.forEach(roll -> loose.remove(roll.pos()));
        for (int i = 0; i < held.size(); i++) {
            for (Direction side : Direction.values()) {
                SailLayout.Roll next = loose.remove(held.get(i).pos().relative(side));
                if (next != null) {
                    held.add(next);
                }
            }
        }
        return held;
    }

    /**
     * The roll that a stretch of sail makes. It is a thick one if any full block is drawn up through it.
     *
     * @param facing from the winch to the sail
     */
    public static BlockState rollState(Direction facing, SailLayout.Roll roll, List<StructureBlockInfo> blocks) {
        Direction.Axis along = roll.along().getAxis();
        boolean thick = blocks.stream().anyMatch(block ->
                block.pos().get(along) == roll.pos().get(along) && SailBlocks.isThick(block.state()));
        return SailingRegistry.FURLED_SAIL.get().defaultBlockState()
                .setValue(FurledSailBlock.FACING, facing.getOpposite())
                .setValue(FurledSailBlock.ALONG, roll.along())
                .setValue(FurledSailBlock.COLOR, mainColor(blocks))
                .setValue(FurledSailBlock.THICK, thick);
    }

    /** The most common colour of a stretch of sail. */
    private static DyeColor mainColor(List<StructureBlockInfo> blocks) {
        Map<DyeColor, Integer> counts = new EnumMap<>(DyeColor.class);
        for (StructureBlockInfo block : blocks) {
            DyeColor color = SailBlocks.color(block.state());
            if (color != null) {
                counts.merge(color, 1, Integer::sum);
            }
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(DyeColor.WHITE);
    }

    /** This winch's rolls, which are all on the same side of it. */
    private List<FurledSailBlockEntity> findRolls(int reach) {
        for (Direction side : HalyardWinchBlock.sailSides(getBlockState())) {
            List<FurledSailBlockEntity> rolls = findRolls(side, reach);
            if (!rolls.isEmpty()) {
                return rolls;
            }
        }
        return List.of();
    }

    /** The rolls of a sail on one side, which are all level with the block that the winch touches there. */
    private List<FurledSailBlockEntity> findRolls(Direction facing, int reach) {
        List<FurledSailBlockEntity> rolls = new ArrayList<>();
        BlockPos anchor = worldPosition.relative(facing);
        Direction.Axis axis = facing.getAxis();
        BlockPos corner = new BlockPos(axis == Direction.Axis.X ? 0 : reach, axis == Direction.Axis.Y ? 0 : reach,
                axis == Direction.Axis.Z ? 0 : reach);
        for (BlockPos pos : BlockPos.betweenClosed(anchor.subtract(corner), anchor.offset(corner))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState block = level.getBlockState(pos);
            if (block.is(SailingRegistry.FURLED_SAIL) && block.getValue(FurledSailBlock.FACING) == facing.getOpposite()
                    && level.getBlockEntity(pos) instanceof FurledSailBlockEntity roll && roll.winch().equals(worldPosition)) {
                rolls.add(roll);
            }
        }
        return rolls;
    }

    /** A ship is loaded all at once, but a wide sail in the world may have rolls in chunks that aren't. */
    @SuppressWarnings("deprecation")
    private boolean areRollsLoaded() {
        int reach = rollReach + 1;
        return Sable.HELPER.getContaining(this) != null || level.hasChunksAt(worldPosition.getX() - reach,
                worldPosition.getZ() - reach, worldPosition.getX() + reach, worldPosition.getZ() + reach);
    }

    private void unfurl() {
        if (!areRollsLoaded()) {
            return;
        }
        List<FurledSailBlockEntity> rolls = findRolls(rollReach);
        if (rolls.isEmpty()) {
            // Every roll has been broken, so there is nothing left to let out.
            state = State.LOOSE;
            openness = 1;
            windBlocks = 0;
            notifyUpdate();
            return;
        }
        // The rolls say which side the sail is on, as they turn along with the winch when a ship or a bearing moves them.
        Direction facing = rolls.getFirst().getBlockState().getValue(FurledSailBlock.FACING).getOpposite();
        SailContraption contraption = new SailContraption(facing);
        contraption.unroll(level, worldPosition.relative(facing), rolls);
        for (FurledSailBlockEntity roll : rolls) {
            roll.clearContent();
            level.setBlock(roll.getBlockPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        openness = Math.min(opennessPerTick(), 1);
        hoist(contraption);
        level.playSound(null, worldPosition, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 0.6f);
    }

    // Wind

    private List<SailForce.Cloth> cloth() {
        SailContraption contraption = sail();
        if (contraption == null) {
            return List.of();
        }
        if (cloth == null) {
            cloth = contraption.cloth();
        }
        return cloth;
    }

    @Override
    public void sable$physicsTick(ServerSubLevel ship, RigidBodyHandle body, double timeStep) {
        if (state != State.SET || cloth().isEmpty()) {
            return;
        }
        SailForce.Push push = SailForce.compute(ship, body, worldPosition.relative(sail().getFacing()), cloth(), Wind.velocity(ship.getLevel()),
                SailingConfig.SAIL_FORCE.get() * openness, SailingConfig.SAIL_LEVER.get());
        push.force().mul(timeStep);
        push.torque().mul(timeStep);
        QueuedForceGroup forces = ship.getOrCreateQueuedForceGroup(SailingRegistry.WIND_FORCE.get());
        forces.getForceTotal().applyLinearAndAngularImpulse(push.force(), push.torque());
        forces.recordPointForce(push.center(), push.force());
    }

    // Contraption control

    @Override
    public void attach(ControlledContraptionEntity entity) {
        if (entity instanceof SailContraptionEntity sailEntity && (sail == null || sail.isRemoved())) {
            sail = sailEntity;
            cloth = null;
            if (!level.isClientSide && state != State.SET) {
                state = State.SET;
                notifyUpdate();
            }
        }
    }

    @Override
    public boolean isAttachedTo(AbstractContraptionEntity entity) {
        return sail == entity;
    }

    @Override
    public void onStall() {
    }

    @Override
    public boolean isValid() {
        return !isRemoved();
    }

    @Override
    public BlockPos getBlockPosition() {
        return worldPosition;
    }

    @Override
    @Nullable
    public AssemblyException getLastAssemblyException() {
        return lastException;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        if (state != State.LOOSE) {
            CreateLang.builder().add(Component.translatable("sable_sailing.winch.sail_size", windBlocks)
                    .withStyle(ChatFormatting.GRAY)).forGoggles(tooltip);
            CreateLang.builder().add(Component.translatable("sable_sailing.winch.sail_out",
                    Math.round(openness(1) * 100)).withStyle(ChatFormatting.AQUA)).forGoggles(tooltip, 1);
        }
        return true;
    }

    /** The rolls drawn while the sail is on its way in or out can be far from the winch. */
    @Override
    protected AABB createRenderBoundingBox() {
        return super.createRenderBoundingBox().inflate(48);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putString("Sail", state.name());
        tag.putFloat("Openness", openness);
        tag.putInt("RollReach", rollReach);
        tag.putInt("WindBlocks", windBlocks);
        AssemblyException.write(tag, registries, lastException);
        if (clientPacket && flashFailure) {
            tag.putBoolean("FlashFailure", true);
            flashFailure = false;
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        State before = state;
        state = tag.contains("Sail") ? State.valueOf(tag.getString("Sail")) : State.LOOSE;
        rollReach = tag.getInt("RollReach");
        windBlocks = tag.getInt("WindBlocks");
        lastException = AssemblyException.read(tag, registries);
        serverOpenness = tag.contains("Openness") ? tag.getFloat("Openness") : 1;
        if (!clientPacket || state != before) {
            openness = serverOpenness;
            previousOpenness = serverOpenness;
        }
        if (clientPacket && state != State.SET) {
            sail = null;
        }
        if (clientPacket && tag.getBoolean("FlashFailure")) {
            // What Create does to an overstressed block. Asking it to would flash green, as the winch isn't really one.
            ((KineticEffectHandlerAccessor) effects).sableSailing$setOverStressedEffect(1);
            effects.spawnEffect(ParticleTypes.SMOKE, 0.2f, 5);
        }
    }

    /** The slider on the winch's open sides. */
    private static class TurnsBehaviour extends ScrollValueBehaviour {
        TurnsBehaviour(HalyardWinchBlockEntity winch) {
            super(Component.translatable("sable_sailing.winch.turns"), winch,
                    new CenteredSideValueBoxTransform((blockState, side) ->
                            side.getAxis() != blockState.getValue(DirectionalKineticBlock.FACING).getAxis()
                                    && side.getAxis() != ((DirectionalAxisKineticBlock) blockState.getBlock())
                                            .getRotationAxis(blockState)));
            between(1, MAX_STEPS);
            value = DEFAULT_STEPS;
            withFormatter(TurnsBehaviour::degrees);
        }

        private static String degrees(int steps) {
            return steps * DEGREES_PER_STEP + "°";
        }

        @Override
        public ValueSettingsBoard createBoard(Player player, BlockHitResult hit) {
            return new ValueSettingsBoard(label, MAX_STEPS, 360 / DEGREES_PER_STEP,
                    ImmutableList.of(Component.translatable("sable_sailing.winch.turns.row")),
                    new ValueSettingsFormatter(setting -> Component.literal(degrees(Math.max(1, setting.value())))));
        }

        /** Holding the button opens the slider; a click works the winch, as it does anywhere else on the block. */
        @Override
        public void onShortInteract(Player player, InteractionHand hand, Direction side, BlockHitResult hit) {
            if (!getWorld().isClientSide && player.getItemInHand(hand).isEmpty()) {
                ((HalyardWinchBlockEntity) blockEntity).toggleAssembled(player);
            }
        }

        @Override
        public void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
            super.read(tag, registries, clientPacket);
            value = Mth.clamp(value == 0 ? DEFAULT_STEPS : value, 1, MAX_STEPS);
        }
    }
}

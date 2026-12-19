package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.ContraptionType;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.MountedStorageManager;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.render.ClientContraption;
import com.simibubi.create.foundation.collision.CollisionList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import net.createmod.catnip.data.Iterate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;

/** A set sail: a contraption made only of sail blocks and accessories, hanging off a Halyard Winch. */
public class SailContraption extends Contraption {
    private static final CollisionList NO_COLLISION = new CollisionList();

    /** From the winch to the sail. */
    private Direction facing = Direction.DOWN;
    private HoneyGlue honeyGlue;
    /** The boxes of honey glue whose blocks have all been queued up while gathering the sail. */
    private final Set<AABB> searchedHoneyGlue = new HashSet<>();
    /**
     * The glue on the winch, of either kind, which the sail has to stay out of. It is usually around the whole ship, so
     * there is no telling which of the wool in it is sail and which is hull.
     */
    private List<AABB> winchGlue = List.of();
    /** The names of the blocks stuck to the sail that can't be part of one, and where the first of them is. */
    private final Set<Component> incompatible = new LinkedHashSet<>();
    @Nullable
    private BlockPos firstIncompatible;
    /** The honey glue that came out of the world with the sail, as {@link #superglue} is for the other kind. */
    private final List<AABB> ownHoneyGlue = new ArrayList<>();
    private SailLayout layout;

    public SailContraption() {
        // A block's contents stay in its saved data, as a furled sail has nowhere to keep a mounted inventory.
        storage = new MountedStorageManager() {
            @Override
            public void addBlock(Level level, BlockState state, BlockPos globalPos, BlockPos localPos,
                    @Nullable BlockEntity be) {
            }
        };
    }

    SailContraption(Direction facing) {
        this();
        this.facing = facing;
    }

    /** Gathers the sail touching a winch, or explains why it can't be. */
    @Override
    public boolean assemble(Level level, BlockPos winch) throws AssemblyException {
        BlockPos touched = winch.relative(facing);
        if (!SailBlocks.isAllowed(level.getBlockState(touched))) {
            throw SailAssemblyException.noSail();
        }
        honeyGlue = HoneyGlue.around(level, touched);
        winchGlue = new ArrayList<>(honeyGlue.holding(winch));
        // As far around as Create looks for it.
        for (SuperGlueEntity glue : level.getEntitiesOfClass(SuperGlueEntity.class,
                SuperGlueEntity.span(winch, winch).inflate(16))) {
            if (glue.contains(winch)) {
                winchGlue.add(glue.getBoundingBox());
            }
        }
        if (!searchMovedStructure(level, touched, null)) {
            return false;
        }
        if (firstIncompatible != null) {
            throw SailAssemblyException.incompatibleBlocks(incompatible, firstIncompatible);
        }
        if (blocks.values().stream().noneMatch(block -> SailBlocks.catchesWind(block.state()))) {
            throw SailAssemblyException.noSail();
        }
        startMoving(level);
        return true;
    }

    /** Puts a sail back together from the rolls that hold it. */
    void unroll(Level level, BlockPos touched, List<FurledSailBlockEntity> rolls) {
        anchor = touched;
        bounds = new AABB(BlockPos.ZERO);
        for (FurledSailBlockEntity roll : rolls) {
            for (PackedSailBlock sail : roll.sails()) {
                BlockPos pos = roll.getBlockPos().offset(sail.offset());
                BlockEntity data = sail.data() == null ? null
                        : BlockEntity.loadStatic(pos, sail.state(), sail.data().copy(), level.registryAccess());
                addBlock(level, pos, Pair.of(new StructureBlockInfo(pos, sail.state(), sail.data()), data));
            }
            for (AABB box : roll.glue()) {
                superglue.add(box.move(roll.getBlockPos().subtract(anchor)));
            }
            for (AABB box : roll.honeyGlue()) {
                ownHoneyGlue.add(box.move(roll.getBlockPos().subtract(anchor)));
            }
        }
        startMoving(level);
    }

    @Override
    protected boolean moveBlock(Level level, @Nullable Direction forcedDirection, Queue<BlockPos> frontier,
            Set<BlockPos> visited) throws AssemblyException {
        BlockPos pos = frontier.peek();
        if (pos != null && !isAnchoringBlockAt(pos) && level.isLoaded(pos)) {
            BlockState state = level.getBlockState(pos);
            if (BlockMovementChecks.isMovementNecessary(state, level, pos) && !SailBlocks.isAllowed(state)) {
                // Carries on, to name all of them at once, but not through this one, which may lead to the whole ship.
                incompatible.add(state.getBlock().getName());
                if (firstIncompatible == null) {
                    firstIncompatible = pos;
                }
                visited.add(frontier.poll());
                return true;
            }
        }
        if (!super.moveBlock(level, forcedDirection, frontier, visited)) {
            return false;
        }
        if (pos != null && blocks.containsKey(pos.subtract(anchor))) {
            Vec3 center = Vec3.atCenterOf(pos);
            if (winchGlue.stream().anyMatch(box -> box.contains(center))) {
                throw SailAssemblyException.gluedToWinch();
            }
            // Unlike super glue, a box of honey glue holds all that is in it, even what doesn't touch the rest.
            for (AABB box : honeyGlue.holding(pos)) {
                if (searchedHoneyGlue.add(box)) {
                    for (BlockPos next : BlockPos.betweenClosed(BlockPos.containing(box.getMinPosition().add(0.5, 0.5, 0.5)),
                            BlockPos.containing(box.getMaxPosition().subtract(0.5, 0.5, 0.5)))) {
                        if (!visited.contains(next) && !isAnchoringBlockAt(next) && canBeGlued(level, next)) {
                            frontier.add(next.immutable());
                        }
                    }
                }
            }
        }
        return true;
    }

    /** Whether there is a block to pull in. One in an unloaded chunk counts, so that the search stops there and says so. */
    private boolean canBeGlued(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return true;
        }
        BlockState state = level.getBlockState(pos);
        return BlockMovementChecks.isMovementNecessary(state, level, pos) && movementAllowed(state, level, pos);
    }

    /** Another sail's rolls are passed over rather than pulled in. */
    @Override
    protected boolean movementAllowed(BlockState state, Level level, BlockPos pos) {
        return !state.is(SailingRegistry.FURLED_SAIL) && super.movementAllowed(state, level, pos);
    }

    @Override
    protected boolean isAnchoringBlockAt(BlockPos pos) {
        return pos.equals(anchor.relative(facing.getOpposite()));
    }

    /**
     * Takes the sail's blocks out of the world, along with the glue that holds nothing else. Create's own version
     * takes every box that touches them, but one may also be holding something else on the ship. As the sail goes
     * nowhere, that one can stay where it is.
     */
    void takeFromWorld(Level level) {
        Vec3 origin = Vec3.atLowerCornerOf(anchor);
        AABB around = bounds.move(origin);
        takeGlue(level, level.getEntitiesOfClass(SuperGlueEntity.class, around.inflate(16)), superglue);
        takeGlue(level, HoneyGlue.find(level, around), ownHoneyGlue);
        int flags = Block.UPDATE_MOVE_BY_PISTON | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE
                | Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE;
        // Blocks that need support, such as banners, go first so that they don't pop off.
        for (boolean brittle : Iterate.trueAndFalse) {
            for (StructureBlockInfo block : blocks.values()) {
                if (BlockMovementChecks.isBrittle(block.state()) == brittle) {
                    BlockPos pos = block.pos().offset(anchor);
                    level.removeBlockEntity(pos);
                    level.setBlock(pos, level.getFluidState(pos).createLegacyBlock(), flags);
                }
            }
        }
        for (StructureBlockInfo block : blocks.values()) {
            BlockPos pos = block.pos().offset(anchor);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), block.state(), level.getBlockState(pos),
                    Block.UPDATE_MOVE_BY_PISTON | Block.UPDATE_ALL, Block.UPDATE_LIMIT);
        }
    }

    private void takeGlue(Level level, List<? extends Entity> glue, List<AABB> taken) {
        for (Entity box : glue) {
            AABB bounds = box.getBoundingBox();
            if (blocks.keySet().stream().anyMatch(pos -> bounds.contains(Vec3.atCenterOf(pos.offset(anchor))))
                    && !holdsOtherBlocks(level, bounds)) {
                taken.add(bounds.move(Vec3.atLowerCornerOf(anchor).scale(-1)));
                box.discard();
            }
        }
    }

    /**
     * Puts the honey glue back, which Create doesn't know to do along with the blocks.
     *
     * @param transform where those have gone
     */
    List<Entity> placeHoneyGlue(Level level, StructureTransform transform) {
        List<Entity> placed = ownHoneyGlue.stream().map(box -> HoneyGlue.place(level, new AABB(
                transform.apply(box.getMinPosition()), transform.apply(box.getMaxPosition())))).filter(Objects::nonNull).toList();
        ownHoneyGlue.clear();
        return placed;
    }

    private boolean holdsOtherBlocks(Level level, AABB glue) {
        return BlockPos.betweenClosedStream(glue.deflate(0.25)).anyMatch(pos ->
                !blocks.containsKey(pos.subtract(anchor)) && !level.getBlockState(pos).canBeReplaced());
    }

    List<AABB> glue() {
        return superglue;
    }

    List<AABB> honeyGlue() {
        return ownHoneyGlue;
    }

    public SailLayout layout() {
        if (layout == null) {
            Map<BlockPos, BlockState> states = new HashMap<>();
            blocks.forEach((pos, block) -> states.put(pos, block.state()));
            layout = SailLayout.of(states, facing);
        }
        return layout;
    }

    List<SailForce.Cloth> cloth() {
        List<SailForce.Cloth> cloth = new ArrayList<>();
        for (StructureBlockInfo block : blocks.values()) {
            if (SailBlocks.catchesWind(block.state())) {
                cloth.add(SailForce.Cloth.of(block.pos(), block.state(),
                        pos -> blocks.containsKey(pos) && SailBlocks.catchesWind(blocks.get(pos).state())));
            }
        }
        return cloth;
    }

    @Override
    public CollisionList getSimplifiedEntityColliders() {
        // A sail that is part-way in is squeezed only in looks, so nothing should bump into where it used to be.
        return entity instanceof SailContraptionEntity sail && sail.openness(1) < 1 ? NO_COLLISION
                : super.getSimplifiedEntityColliders();
    }

    @Override
    protected ClientContraption createClientContraption() {
        return new FramelessRendering(this);
    }

    @Override
    public CompoundTag writeNBT(HolderLookup.Provider registries, boolean spawnPacket) {
        CompoundTag tag = super.writeNBT(registries, spawnPacket);
        tag.putInt("Facing", facing.get3DDataValue());
        if (!spawnPacket) {
            tag.put("HoneyGlue", HoneyGlue.save(ownHoneyGlue));
        }
        return tag;
    }

    @Override
    public void readNBT(Level level, CompoundTag tag, boolean spawnData) {
        facing = Direction.from3DDataValue(tag.getInt("Facing"));
        ownHoneyGlue.clear();
        ownHoneyGlue.addAll(HoneyGlue.load(tag.getList("HoneyGlue", Tag.TAG_COMPOUND)));
        super.readNBT(level, tag, spawnData);
    }

    @Override
    public boolean canBeStabilized(Direction facing, BlockPos localPos) {
        return false;
    }

    @Override
    public ContraptionType getType() {
        return SailingRegistry.SAIL_CONTRAPTION.get();
    }

    public Direction getFacing() {
        return facing;
    }

    /** Draws the sail as bare cloth, without the wooden frames its blocks have in the world. */
    private static class FramelessRendering extends ClientContraption {
        private final Contraption sail;

        FramelessRendering(Contraption sail) {
            super(sail);
            this.sail = sail;
        }

        @Override
        public RenderedBlocks getRenderedBlocks() {
            return new RenderedBlocks(pos -> {
                StructureBlockInfo block = sail.getBlocks().get(pos);
                return block == null ? Blocks.AIR.defaultBlockState() : SailBlocks.withoutFrame(block.state(), side -> {
                    StructureBlockInfo next = sail.getBlocks().get(pos.relative(side));
                    return next != null && SailBlocks.catchesWind(next.state());
                });
            }, sail.getBlocks().keySet());
        }
    }
}

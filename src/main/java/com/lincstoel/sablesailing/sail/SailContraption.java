package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.ContraptionType;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.MountedStorageManager;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.render.ClientContraption;
import com.simibubi.create.foundation.collision.CollisionList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import net.createmod.catnip.data.Iterate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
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
        honeyGlue = HoneyGlue.around(level, touched, winch);
        if (!searchMovedStructure(level, touched, null)) {
            return false;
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
                throw SailAssemblyException.notASail(pos, state);
            }
        }
        if (!super.moveBlock(level, forcedDirection, frontier, visited)) {
            return false;
        }
        if (pos != null && blocks.containsKey(pos.subtract(anchor))) {
            for (Direction direction : Iterate.directions) {
                BlockPos next = pos.relative(direction);
                if (!visited.contains(next) && !isAnchoringBlockAt(next) && honeyGlue.joins(pos, next)
                        && movementAllowed(level.getBlockState(next), level, next)) {
                    frontier.add(next);
                }
            }
        }
        return true;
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
     * Takes the sail's blocks out of the world, along with the super glue that holds nothing else. Create's own version
     * takes every box that touches them, but one may also be holding the winch to its ship. As the sail goes nowhere,
     * that one can stay where it is.
     */
    void takeFromWorld(Level level) {
        Vec3 origin = Vec3.atLowerCornerOf(anchor);
        AABB around = bounds.move(origin).inflate(16);
        for (SuperGlueEntity glue : level.getEntitiesOfClass(SuperGlueEntity.class, around)) {
            if (blocks.keySet().stream().anyMatch(pos -> glue.contains(pos.offset(anchor)))
                    && !holdsOtherBlocks(level, glue.getBoundingBox())) {
                superglue.add(glue.getBoundingBox().move(origin.scale(-1)));
                glue.discard();
            }
        }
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

    private boolean holdsOtherBlocks(Level level, AABB glue) {
        return BlockPos.betweenClosedStream(glue.deflate(0.25)).anyMatch(pos ->
                !blocks.containsKey(pos.subtract(anchor)) && !level.getBlockState(pos).canBeReplaced());
    }

    List<AABB> glue() {
        return superglue;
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
        return tag;
    }

    @Override
    public void readNBT(Level level, CompoundTag tag, boolean spawnData) {
        facing = Direction.from3DDataValue(tag.getInt("Facing"));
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

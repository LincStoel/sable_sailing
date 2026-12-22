package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.KinematicContraption;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** A set sail in the world. It never moves from its winch; it only draws in towards it. */
public class SailContraptionEntity extends ControlledContraptionEntity {
    /** Squeezing it completely flat would leave nothing to light. */
    private static final float THINNEST = 0.02f;

    /** Whether Sable's physics was last told that ships bump into the sail. */
    private boolean solid;

    public SailContraptionEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    static SailContraptionEntity create(Level level, HalyardWinchBlockEntity winch, SailContraption sail) {
        SailContraptionEntity entity = new SailContraptionEntity(SailingRegistry.SAIL_ENTITY.get(), level);
        entity.controllerPos = winch.getBlockPos();
        entity.setContraption(sail);
        entity.setRotationAxis(sail.getFacing().getAxis());
        BlockPos anchor = winch.getBlockPos().relative(sail.getFacing());
        entity.setPos(anchor.getX(), anchor.getY(), anchor.getZ());
        return entity;
    }

    /** How far out the sail is, from 0 (furled) to 1 (fully set). */
    float openness(float partialTick) {
        return getController() instanceof HalyardWinchBlockEntity winch ? winch.openness(partialTick) : 1;
    }

    /**
     * Takes the place of the method Sable mixes into every contraption. The winch pushes the whole sail itself, wool
     * and all, so Sable's own lift and drag for Create's sails is left off.
     */
    @SuppressWarnings("unused")
    public Map<BlockPos, BlockSubLevelLiftProvider.LiftProviderContext> sable$liftProviders() {
        return Map.of();
    }

    /**
     * Takes the place of another of Sable's methods, which says whether ships bump into the sail. They pass by one that
     * is part-way in, as everything else does. Sable only asks when it adds the sail to its physics.
     */
    @SuppressWarnings("unused")
    public boolean sable$shouldCollide() {
        return solid = openness(1) >= 1;
    }

    @Override
    public void tick() {
        super.tick();
        // Sable adds the sail to its physics on its first tick, and works out its mass just before.
        KinematicContraption body = (KinematicContraption) this;
        if (!level().isClientSide && !isRemoved() && body.sable$getMassTracker() != null && solid != (openness(1) >= 1)) {
            PhysicsPipeline physics = SubLevelPhysicsSystem.require(level()).getPipeline();
            physics.remove(body);
            physics.add(body);
        }
    }

    /** Lets the winch know if the sail is gone for good, such as by a command. */
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && !level().isClientSide && getController() instanceof HalyardWinchBlockEntity winch) {
            winch.onSailGone(this);
        }
    }

    @Override
    public void disassemble() {
        // Also called by the Physics Assembler, which unpacks every contraption on a ship before moving it.
        boolean unpacking = isAlive() && !level().isClientSide;
        HalyardWinchBlockEntity winch = unpacking && getController() instanceof HalyardWinchBlockEntity found ? found : null;
        if (winch != null) {
            winch.onSailGone(this);
        }
        StructureTransform transform = makeStructureTransform();
        super.disassemble();
        if (unpacking && contraption instanceof SailContraption sail) {
            List<Entity> glue = sail.placeHoneyGlue(level(), transform);
            if (winch != null) {
                winch.onGlueUnpacked(glue);
            }
        }
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void applyLocalTransforms(PoseStack pose, float partialTick) {
        super.applyLocalTransforms(pose, partialTick);
        float openness = openness(partialTick);
        if (openness >= 1 || !(contraption instanceof SailContraption sail)) {
            return;
        }
        squeeze(pose, sail.layout(), openness);
    }

    /** Draws a sail that is part-way in squeezed towards its winch, from the corner of the block the winch touches. */
    public static void squeeze(PoseStack pose, SailLayout layout, float openness) {
        squeeze(pose, layout.compactAxis(), layout.pivot(), Math.max(openness, THINNEST));
        squeeze(pose, layout.depthAxis(), layout.depthPivot(), Mth.lerp(openness, 1f / layout.depth(), 1));
    }

    private static void squeeze(PoseStack pose, Axis axis, double pivot, float size) {
        double shift = pivot * (1 - size);
        pose.translate(axis == Axis.X ? shift : 0, axis == Axis.Y ? shift : 0, axis == Axis.Z ? shift : 0);
        pose.scale(axis == Axis.X ? size : 1, axis == Axis.Y ? size : 1, axis == Axis.Z ? size : 1);
    }
}

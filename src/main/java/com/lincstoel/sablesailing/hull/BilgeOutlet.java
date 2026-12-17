package com.lincstoel.sablesailing.hull;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.FluidFX;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pump.PumpBlock;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

/**
 * The pipe on top of a Bilge Pump. While the pump is drawing water out of the ship, whatever is on top gets water as if from
 * a Mechanical Pump at the same speed with no end of water behind it. With nothing there, the water splashes out.
 *
 * <p>To a pipe it is a tank to draw from, and all the pump does is put pressure on the pipes. Being a pipe itself as well is
 * how it hears from Create that the pipes have changed, and that the pressure has to be put on them again.
 */
final class BilgeOutlet extends FluidTransportBehaviour {
    /** How many drops splash out each tick at 256 RPM. */
    private static final float DROPS = 6;
    /** How far from the middle of the pipe they come out, at most. */
    private static final double RADIUS = 3 / 16.0;

    private final BilgePumpBlockEntity pump;
    private final IFluidHandler water = new Water();
    private boolean speedChanged;
    private boolean pressureLost;

    BilgeOutlet(BilgePumpBlockEntity pump) {
        super(pump);
        this.pump = pump;
    }

    /** What others can draw water from. */
    IFluidHandler water() {
        return water;
    }

    void onSpeedChanged() {
        speedChanged = true;
    }

    @Override
    public boolean canHaveFlowToward(BlockState state, Direction side) {
        return side == Direction.UP;
    }

    @Override
    public boolean hasAnyPressure() {
        return pump.getSpeed() != 0;
    }

    @Override
    public void wipePressure() {
        pressureLost = true;
    }

    /** Doesn't do what other pipes do, as no water goes through it. */
    @Override
    public void tick() {
        Level level = getWorld();
        BlockPos above = getPos().above();
        if (level.isClientSide) {
            if (pump.isDraining() && !isConnected(level, above)
                    && !level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN)) {
                splash(level);
            }
            return;
        }
        if (speedChanged) {
            speedChanged = false;
            // This also tells any other pumps on the same pipes, and this one.
            FluidPropagator.propagateChangedPipe(level, getPos(), pump.getBlockState());
        }
        if (pressureLost) {
            pressureLost = false;
            if (isPipe(level, above)) {
                new Pressure(pump).put();
            }
        }
        if (pump.isDraining() && !isPipe(level, above)) {
            fill(level.getCapability(Capabilities.FluidHandler.BLOCK, above, Direction.DOWN));
        }
    }

    private static boolean isConnected(Level level, BlockPos above) {
        return isPipe(level, above) || FluidPropagator.hasFluidCapability(level, above, Direction.DOWN);
    }

    private static boolean isPipe(Level level, BlockPos above) {
        FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, above);
        return pipe != null && pipe.canHaveFlowToward(level.getBlockState(above), Direction.DOWN);
    }

    private void fill(@Nullable IFluidHandler tank) {
        if (tank != null) {
            FluidStack left = water.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE);
            if (!left.isEmpty()) {
                water.drain(tank.fill(left, IFluidHandler.FluidAction.EXECUTE), IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    /** Not with the game's own splashes: those vanish in the sea, which as far as they know is also inside the ship. */
    private void splash(Level level) {
        RandomSource random = level.random;
        ParticleOptions drop = FluidFX.getFluidParticle(new FluidStack(Fluids.WATER, 1));
        int drops = Mth.floor(Math.abs(pump.getSpeed()) / 256 * DROPS + random.nextFloat());
        for (int i = 0; i < drops; i++) {
            double x = random.nextDouble() * 2 - 1;
            double z = random.nextDouble() * 2 - 1;
            level.addParticle(drop, getPos().getX() + 0.5 + x * RADIUS, getPos().getY() + 1.05,
                    getPos().getZ() + 0.5 + z * RADIUS, x * 0.06, 0.14 + random.nextDouble() * 0.1, z * 0.06);
        }
    }

    /** As much water as a Mechanical Pump would move each tick, while there is any in the ship. */
    private final class Water implements IFluidHandler {
        private long tick;
        private int drawn;

        private int rate() {
            return Math.max(1, (int) (Math.abs(pump.getSpeed()) / 2));
        }

        private int left() {
            if (!pump.isDraining()) {
                return 0;
            }
            long now = getWorld().getGameTime();
            if (now != tick) {
                tick = now;
                drawn = 0;
            }
            return rate() - drawn;
        }

        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return drain(Integer.MAX_VALUE, FluidAction.SIMULATE);
        }

        @Override
        public int getTankCapacity(int tank) {
            return rate();
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return false;
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            return 0;
        }

        @Override
        public FluidStack drain(FluidStack stack, FluidAction action) {
            return FluidStack.isSameFluidSameComponents(stack, new FluidStack(Fluids.WATER, 1))
                    ? drain(stack.getAmount(), action) : FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int most, FluidAction action) {
            int amount = Math.min(most, left());
            if (amount <= 0) {
                return FluidStack.EMPTY;
            }
            if (action.execute()) {
                drawn += amount;
            }
            return new FluidStack(Fluids.WATER, amount);
        }
    }

    /** A Mechanical Pump that isn't in the world, for how it works out which pipes to push water along and how hard. */
    private static final class Pressure extends PumpBlockEntity {
        private Pressure(BilgePumpBlockEntity pump) {
            super(AllBlockEntityTypes.MECHANICAL_PUMP.get(), pump.getBlockPos(),
                    AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(PumpBlock.FACING, Direction.UP));
            setLevel(pump.getLevel());
            setSpeed(pump.getSpeed());
        }

        private void put() {
            distributePressureTo(Direction.UP);
        }
    }
}

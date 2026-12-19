package com.lincstoel.sablesailing.fishing;

import com.wdiscute.starcatcher.bobentity.FishingBobEntity;
import com.wdiscute.starcatcher.registry.SCEntities;
import com.wdiscute.starcatcher.registry.SCItems;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Starcatcher's rod and bobber for the GameTests, apart so that nothing loads Starcatcher's classes without it. */
final class StarcatcherBobber {
    static ItemStack rod() {
        return new ItemStack(SCItems.ROD.get());
    }

    /** A bobber that nothing bites, so that it stays in the water however long a test takes. */
    static Entity cast(GameTestHelper helper, Player angler, Vec3 where) {
        FishingBobEntity bobber = SCEntities.FISHING_BOB.get().create(helper.getLevel());
        bobber.setOwner(angler);
        bobber.minTicksToFish = 100_000;
        bobber.maxTicksToFish = 100_000;
        bobber.setPos(helper.absoluteVec(where));
        helper.getLevel().addFreshEntity(bobber);
        return bobber;
    }

    private StarcatcherBobber() {
    }
}

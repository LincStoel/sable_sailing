package com.lincstoel.sablesailing.client.ponder;

import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueBlockEntity.Part;
import com.simibubi.create.AllItems;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import java.util.function.Consumer;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Ponder scenes for the Statue. Posing is shown by setting each pose in turn, as the posing screen can't be shown in a
 * scene. The schematics are {@code statue/gallery}, with statues on the floor, a wall and a ceiling, and
 * {@code statue/dressing}, with one statue and a row of the other creatures behind it.
 */
final class StatuePonderScenes {
    static final String GALLERY = "statue/gallery";
    static final String DRESSING = "statue/dressing";

    private static final BlockPos FLOOR = new BlockPos(3, 1, 2);
    private static final BlockPos WALL = new BlockPos(5, 2, 5);
    private static final BlockPos CEILING = new BlockPos(1, 4, 4);
    private static final BlockPos DRESSED = new BlockPos(3, 1, 2);

    static void posing(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("statue_posing", "Placing and Posing Statues");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.85f);
        scene.setSceneOffsetY(-1);
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(FLOOR, FLOOR.above()), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(70)
                .text("A Statue stands up out of whichever face it's placed on, facing you")
                .pointAt(util.vector().centerOf(FLOOR.above()))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        scene.world().showSection(util.select().fromTo(0, 1, 6, 6, 5, 6).add(util.select().fromTo(0, 5, 3, 2, 5, 5)),
                Direction.DOWN);
        scene.idle(15);
        scene.world().showSection(util.select().fromTo(WALL, WALL.north()), Direction.SOUTH);
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(CEILING, CEILING.below()), Direction.UP);
        scene.idle(15);
        scene.overlay().showText(115)
                .text("On a wall it stands out sideways, and on a ceiling it hangs upside down")
                .pointAt(util.vector().centerOf(WALL.north()))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(125);

        Vec3 figure = util.vector().centerOf(FLOOR.above());
        scene.overlay().showControls(figure, Pointing.DOWN, 30).rightClick();
        scene.idle(10);
        pose(scene, FLOOR, pose -> {
            pose.setAngles("right_arm", 0, 0, 150);
            pose.setAngles("head", 0, 0, 10);
        });
        scene.overlay().showText(130)
                .text("Right-click with an empty hand to open the pose editor GUI and change the position")
                .pointAt(figure)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(140);

        pose(scene, FLOOR, pose -> {
            pose.setAngles("hips", 0, 0, 20);
            pose.setAngles("left_leg", 0, 0, -20);
            pose.setAngles("right_arm", 0, 0, 40);
            pose.setAngles("left_arm", 0, 0, -40);
        });
        scene.idle(10);
        AABB platform = new AABB(FLOOR.getX() + 1 / 16.0, FLOOR.getY(), FLOOR.getZ() + 1 / 16.0,
                FLOOR.getX() + 15 / 16.0, FLOOR.getY() + 1 / 16.0, FLOOR.getZ() + 15 / 16.0);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.GREEN, platform, platform, 80);
        scene.overlay().showText(80)
                .text("It can lean however you like, as long as part of it still touches its base")
                .colored(PonderPalette.GREEN)
                .pointAt(util.vector().topOf(FLOOR).add(0, -0.9, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        // Leaning from the hips on straight legs, its feet swing out past the platform's edge.
        scene.world().modifyBlockEntity(FLOOR, StatueBlockEntity.class, entity -> {
            FigurePose pose = entity.getPose().straightened();
            pose.setAngles("hips", 0, 0, 60);
            entity.setPose(pose);
        });
        scene.idle(10);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.RED, platform, platform, 80);
        scene.overlay().showText(90)
                .text("If no part of it touches its base, the editor won't save the pose")
                .colored(PonderPalette.RED)
                .pointAt(util.vector().topOf(FLOOR).add(0, -0.9, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(100);

        // Back to standing straight, but sunk to the chest.
        scene.world().modifyBlockEntity(FLOOR, StatueBlockEntity.class, entity -> {
            FigurePose pose = entity.getPose().straightened();
            pose.setSink(20);
            entity.setPose(pose);
        });
        scene.idle(10);
        scene.overlay().showText(70)
                .text("Sink it into its base to make a bust")
                .pointAt(util.vector().topOf(FLOOR).add(0, -0.6, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);
    }

    static void dressing(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("statue_dressing", "Dressing Up Statues");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.85f);
        scene.setSceneOffsetY(-1);
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(DRESSED, DRESSED.above()), Direction.DOWN);
        scene.idle(20);

        Vec3 figure = util.vector().centerOf(DRESSED.above());
        Vec3 platform = util.vector().topOf(DRESSED).add(0, -0.9, -0.4);
        scene.overlay().showControls(figure, Pointing.DOWN, 25).withItem(new ItemStack(Items.COPPER_BLOCK)).rightClick();
        scene.idle(7);
        look(scene, Part.FIGURE, Blocks.COPPER_BLOCK);
        scene.idle(25);
        scene.overlay().showControls(platform, Pointing.DOWN, 25).withItem(new ItemStack(Items.POLISHED_BLACKSTONE))
                .rightClick();
        scene.idle(7);
        look(scene, Part.PLATFORM, Blocks.POLISHED_BLACKSTONE);
        scene.overlay().showText(80)
                .text("Right-click the figure or its platform with a block to give it that block's look")
                .pointAt(figure)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        scene.overlay().showControls(platform, Pointing.DOWN, 25).withItem(AllItems.WRENCH.asStack()).rightClick();
        scene.idle(7);
        look(scene, Part.PLATFORM, null);
        scene.overlay().showText(70)
                .text("A Wrench takes the look off again")
                .pointAt(platform)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        wear(scene, EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        scene.idle(10);
        wear(scene, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        scene.idle(10);
        wear(scene, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        scene.overlay().showText(70)
                .text("Dress it like an armor stand")
                .pointAt(figure)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        Vec3 head = util.vector().topOf(DRESSED.above()).add(0, -0.25, 0);
        scene.overlay().showControls(head, Pointing.DOWN, 30).rightClick().whileSneaking();
        scene.idle(7);
        wear(scene, EquipmentSlot.HEAD, ItemStack.EMPTY);
        scene.overlay().showText(70)
                .text("Sneak and right-click with an empty hand to take things off")
                .pointAt(head)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        scene.world().showSection(util.select().fromTo(1, 1, 5, 5, 2, 5), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(80)
                .text("A stonecutter turns it into other creatures")
                .pointAt(util.vector().centerOf(5, 1, 5))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);
    }

    private static void pose(CreateSceneBuilder scene, BlockPos statue, Consumer<FigurePose> change) {
        scene.world().modifyBlockEntity(statue, StatueBlockEntity.class, entity -> {
            FigurePose pose = entity.getPose().copy();
            change.accept(pose);
            entity.setPose(pose);
        });
    }

    private static void look(CreateSceneBuilder scene, Part part, @Nullable Block block) {
        scene.world().modifyBlockEntity(DRESSED, StatueBlockEntity.class,
                entity -> entity.setLook(part, block == null ? null : block.defaultBlockState()));
    }

    private static void wear(CreateSceneBuilder scene, EquipmentSlot slot, ItemStack stack) {
        scene.world().modifyBlockEntity(DRESSED, StatueBlockEntity.class, entity -> entity.setItem(slot, stack.copy()));
    }

    private StatuePonderScenes() {
    }
}

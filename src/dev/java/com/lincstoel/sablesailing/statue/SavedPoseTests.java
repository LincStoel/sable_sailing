package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SableSailing;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.authlib.GameProfile;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.lincstoel.sablesailing.sail.SailTests.require;

/**
 * Poses saved from the posing screen's drawer: kept as files in the world, one name to a player, and deleted only by
 * whoever saved them or an operator. Each test saves under owners of its own and deletes what it saved.
 */
@GameTestHolder(SableSailing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SavedPoseTests {
    private static final String ARENA = "arena";

    private record Owner(UUID id, String name) {
        static Owner of(String name) {
            return new Owner(UUID.nameUUIDFromBytes(name.getBytes()), name);
        }
    }

    private static FigurePose waving(StatueModel model, float yaw) {
        FigurePose pose = FigurePose.standing(model);
        pose.setAngles(model.bones().get(1), 0, 30, 10);
        pose.setYaw(yaw);
        return pose;
    }

    private static SavedPoses.Result save(MinecraftServer server, Owner owner, String name, FigurePose pose) {
        return SavedPoses.save(server, owner.id, owner.name, name, pose, false);
    }

    private static SavedPoses.Result replace(MinecraftServer server, Owner owner, String name, FigurePose pose) {
        return SavedPoses.save(server, owner.id, owner.name, name, pose, true);
    }

    private static long count(MinecraftServer server, Owner owner) {
        long count = 0;
        for (StatueModel model : StatueModel.values()) {
            count += SavedPoses.list(server, model).stream().filter(p -> p.ownerId().equals(owner.id)).count();
        }
        return count;
    }

    /** Deletes every pose an owner saved, as an operator would. */
    private static void clear(MinecraftServer server, Owner... owners) {
        for (Owner owner : owners) {
            for (StatueModel model : StatueModel.values()) {
                for (SavedPose pose : SavedPoses.list(server, model)) {
                    if (pose.ownerId().equals(owner.id)) {
                        SavedPoses.delete(server, owner.id, owner.name, true, pose.key());
                    }
                }
            }
        }
    }

    @GameTest(template = ARENA)
    public static void aSavedPoseIsAFileNamedForItsOwner(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceSaves");
        FigurePose pose = waving(StatueModel.PLAYER, 90);
        require(helper, save(server, alice, "Big Wave", pose) == SavedPoses.Result.SAVED, "The pose wasn't saved");
        Path file = SavedPoses.directory(server).resolve("AliceSaves-Big Wave.nbt");
        require(helper, Files.isRegularFile(file), "No file " + file);
        require(helper, file.startsWith(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .normalize()), "The file isn't in the world's folder: " + file);
        SavedPose kept = SavedPoses.find(server, SavedPose.key("AliceSaves", "Big Wave"));
        require(helper, kept != null && kept.owner().equals("AliceSaves") && kept.ownerId().equals(alice.id),
                "Saved as " + kept);
        FigurePose facingNowhere = pose.copy();
        facingNowhere.setYaw(0);
        require(helper, kept.pose().equals(facingNowhere), "The pose kept was " + kept.pose().save());
        clear(server, alice);
        require(helper, !Files.exists(file), "Deleting left the file");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void aNameTakenIsReplacedOnlyWhenAsked(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceNames");
        Owner bob = Owner.of("BobNames");
        FigurePose first = waving(StatueModel.PLAYER, 0);
        FigurePose second = FigurePose.standing();
        second.setAngles("left_leg", -60, 0, 0);
        save(server, alice, "Wave", first);
        require(helper, save(server, alice, "wave", second) == SavedPoses.Result.TAKEN,
                "The same name in other letters was saved without asking");
        require(helper, save(server, alice, "Wave", waving(StatueModel.CAT, 0)) == SavedPoses.Result.TAKEN,
                "The same name was saved for another model without asking");
        require(helper, SavedPoses.findOwn(server, alice.id, "WAVE").pose().equals(first),
                "Asking changed the pose kept");
        require(helper, save(server, bob, "Wave", waving(StatueModel.PLAYER, 0)) == SavedPoses.Result.SAVED,
                "Another player couldn't use the name");

        require(helper, replace(server, alice, "wave", second) == SavedPoses.Result.SAVED, "Replacing was refused");
        SavedPose kept = SavedPoses.findOwn(server, alice.id, "Wave");
        require(helper, kept != null && kept.name().equals("wave") && kept.pose().equals(second),
                "After replacing, the pose kept is " + kept);
        require(helper, count(server, alice) == 1, "Replacing left " + count(server, alice) + " poses");
        Path directory = SavedPoses.directory(server);
        try (var files = Files.list(directory)) {
            List<String> names = files.map(f -> f.getFileName().toString()).filter(f -> f.startsWith("AliceNames-"))
                    .toList();
            require(helper, names.equals(List.of("AliceNames-wave.nbt")), "The files are " + names);
        } catch (java.io.IOException error) {
            throw new AssertionError(error);
        }

        require(helper, replace(server, alice, "Wave", waving(StatueModel.CAT, 0)) == SavedPoses.Result.SAVED,
                "Couldn't replace with a pose for another model");
        require(helper, SavedPoses.findOwn(server, alice.id, "wave").pose().model() == StatueModel.CAT,
                "The pose wasn't replaced by the cat's");
        require(helper, SavedPoses.findOwn(server, bob.id, "Wave").pose().model() == StatueModel.PLAYER,
                "Replacing touched another player's pose of the same name");
        clear(server, alice, bob);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void badNamesAreRefused(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceBad");
        for (String name : List.of("", " ", " Wave", "Wave ", "a/b", "..", "../Wave", "a\\b", "Wave.", "C:Wave",
                "x".repeat(SavedPose.MAX_NAME_LENGTH + 1))) {
            require(helper, save(server, alice, name, waving(StatueModel.PLAYER, 0)) == SavedPoses.Result.BAD_NAME,
                    "Saved a pose named \"" + name + "\"");
        }
        require(helper, SavedPoses.list(server, StatueModel.PLAYER).stream().noneMatch(p -> p.ownerId().equals(alice.id)),
                "A badly named pose was kept");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void onlyItsOwnerOrAnOperatorDeletesAPose(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceDeletes");
        Owner bob = Owner.of("BobDeletes");
        save(server, alice, "Mine", waving(StatueModel.PLAYER, 0));
        save(server, bob, "His", waving(StatueModel.PLAYER, 0));
        String mine = SavedPose.key(alice.name, "Mine");
        String his = SavedPose.key(bob.name, "His");
        require(helper, !SavedPoses.delete(server, alice.id, alice.name, false, his), "Alice deleted Bob's pose");
        require(helper, SavedPoses.find(server, his) != null, "Bob's pose is gone");
        require(helper, SavedPoses.delete(server, alice.id, alice.name, false, mine), "Alice couldn't delete her own");
        require(helper, SavedPoses.delete(server, alice.id, alice.name, true, his), "An operator couldn't delete Bob's");
        require(helper, SavedPoses.find(server, mine) == null && SavedPoses.find(server, his) == null,
                "Deleted poses are still listed");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void aDeletedPoseIsPutBackOnlyByWhoeverDeletedIt(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceUndoes");
        Owner bob = Owner.of("BobUndoes");
        FigurePose pose = waving(StatueModel.PLAYER, 0);
        save(server, alice, "Wave", pose);
        String key = SavedPose.key(alice.name, "Wave");
        Path file = SavedPoses.directory(server).resolve(alice.name + "-Wave.nbt");
        require(helper, SavedPoses.delete(server, alice.id, alice.name, false, key), "Alice couldn't delete her pose");
        require(helper, !Files.exists(file), "The file is still there");
        require(helper, !SavedPoses.undoDelete(server, bob.id, bob.name, key), "Bob put back Alice's pose");
        require(helper, SavedPoses.undoDelete(server, alice.id, alice.name, key), "Alice couldn't put her pose back");
        SavedPose back = SavedPoses.find(server, key);
        require(helper, back != null && back.pose().equals(pose) && Files.exists(file), "The pose came back as " + back);
        require(helper, !SavedPoses.undoDelete(server, alice.id, alice.name, key), "A pose was put back twice");

        // Nothing is put back over a pose saved under the name since.
        require(helper, SavedPoses.delete(server, alice.id, alice.name, false, key), "Alice couldn't delete it again");
        save(server, alice, "WAVE", waving(StatueModel.PLAYER, 30));
        require(helper, !SavedPoses.undoDelete(server, alice.id, alice.name, key), "Put back over a newer pose");
        clear(server, alice);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void eachModelListsOnlyItsOwnPoses(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceModels");
        save(server, alice, "Sitting Up", waving(StatueModel.CAT, 0));
        save(server, alice, "Standing", waving(StatueModel.PLAYER, 0));
        List<String> cats = SavedPoses.list(server, StatueModel.CAT).stream()
                .filter(p -> p.ownerId().equals(alice.id)).map(SavedPose::name).toList();
        require(helper, cats.equals(List.of("Sitting Up")), "The cat's poses were " + cats);
        clear(server, alice);
        helper.succeed();
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void aPlayerKeepsOnlySoManyPoses(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Owner alice = Owner.of("AliceMany");
        int most = SavedPoses.maxPerPlayer();
        for (int i = 0; i < most; i++) {
            require(helper, save(server, alice, "Pose " + i, waving(StatueModel.PLAYER, 0)) == SavedPoses.Result.SAVED,
                    "Couldn't save pose " + i);
        }
        require(helper, save(server, alice, "One Too Many", waving(StatueModel.PLAYER, 0))
                == SavedPoses.Result.TOO_MANY, "Saved more than " + most);
        require(helper, replace(server, alice, "Pose 0", waving(StatueModel.CAT, 0)) == SavedPoses.Result.SAVED,
                "Replacing a pose was refused for having the most poses");
        clear(server, alice);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void filesPutInOrTakenOutByHandShow(GameTestHelper helper) throws Exception {
        MinecraftServer server = helper.getLevel().getServer();
        Owner carol = Owner.of("CarolByHand");
        Path directory = SavedPoses.directory(server);
        // Looked over as if a while had passed each time, as the folder is otherwise left alone for a moment.
        Files.createDirectories(directory);
        Path file = directory.resolve("CarolByHand-Copied In.nbt");
        NbtIo.writeCompressed(new SavedPose("Copied In", carol.name, carol.id, waving(StatueModel.WOLF, 0)).save(), file);
        SavedPoses.refresh(server, Util.getMillis() + SavedPoses.REFRESH_MILLIS);
        require(helper, SavedPoses.list(server, StatueModel.WOLF).stream().anyMatch(p -> p.name().equals("Copied In")),
                "A file put in the folder isn't listed");
        Files.delete(file);
        SavedPoses.refresh(server, Util.getMillis() + SavedPoses.REFRESH_MILLIS);
        require(helper, SavedPoses.list(server, StatueModel.WOLF).stream().noneMatch(p -> p.name().equals("Copied In")),
                "A file taken out of the folder is still listed");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void aPlayerSeesWhichPosesAreTheirs(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        // A fake player, as a mock one with a connection draws packets from other mods that the test can't take.
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes("PoseLooker".getBytes()), "PoseLooker"));
        Owner me = new Owner(player.getUUID(), player.getGameProfile().getName());
        Owner other = Owner.of("SomeoneElse");
        save(server, me, "Mine To See", waving(StatueModel.SKELETON, 0));
        save(server, other, "Theirs To See", waving(StatueModel.SKELETON, 0));
        List<SavedPosePayloads.Entry> entries = SavedPosePayloads.listing(player, StatueModel.SKELETON).entries();
        SavedPosePayloads.Entry mine = entries.stream().filter(e -> e.name().equals("Mine To See")).findFirst()
                .orElseThrow();
        SavedPosePayloads.Entry theirs = entries.stream().filter(e -> e.name().equals("Theirs To See")).findFirst()
                .orElseThrow();
        require(helper, mine.mine() && mine.deletable(), "My own pose: " + mine);
        require(helper, !theirs.mine() && !theirs.deletable(), "Someone else's pose: " + theirs);
        require(helper, !SavedPoses.delete(player, theirs.key()), "A player who isn't an operator deleted another's pose");
        clear(server, me, other);
        helper.succeed();
    }
}

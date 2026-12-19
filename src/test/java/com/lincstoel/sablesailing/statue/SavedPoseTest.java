package com.lincstoel.sablesailing.statue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class SavedPoseTest {
    @Test
    void namesAreWhatAFileNameCanHold() {
        assertTrue(SavedPose.isValidName("Wave"));
        assertTrue(SavedPose.isValidName("Big wave, (left) & right!"));
        assertTrue(SavedPose.isValidName("Ünïcode 2"));
        assertTrue(SavedPose.isValidName("x".repeat(SavedPose.MAX_NAME_LENGTH)));
        for (String bad : new String[] {"", " ", " Wave", "Wave ", "a/b", "a\\b", "..", "Wave.", "C:", "a*b", "a?b",
                "a\"b", "a<b", "a|b", "line\nbreak", "x".repeat(SavedPose.MAX_NAME_LENGTH + 1)}) {
            assertFalse(SavedPose.isValidName(bad), bad);
        }
    }

    @Test
    void theFileIsTheOwnerThenTheName() {
        assertEquals("Steve-Big Wave", SavedPose.fileName("Steve", "Big Wave"));
        assertEquals("steve-big wave", SavedPose.key("Steve", "Big Wave"));
        // A name an offline server let through can't make a path.
        assertEquals("_.._x-Wave".replace('.', '_'), SavedPose.fileName("/../x", "Wave"));
    }

    @Test
    void aSavedPoseFacesNowhereAndReadsBack() {
        FigurePose pose = FigurePose.standing(StatueModel.WOLF);
        pose.setAngles("tail", 40, 0, 0);
        pose.setYaw(135);
        SavedPose saved = new SavedPose("Tail Up", "Steve", UUID.randomUUID(), pose);
        assertEquals(0, saved.pose().yaw());
        assertEquals(135, pose.yaw(), "The pose given was changed");
        SavedPose read = SavedPose.load(saved.save());
        assertNotNull(read);
        assertEquals(saved, read);
        assertEquals(StatueModel.WOLF, read.pose().model());
    }

    @Test
    void aFileThatIsntAPoseReadsAsNothing() {
        assertNull(SavedPose.load(new CompoundTag()));
        CompoundTag noOwner = new SavedPose("Wave", "Steve", UUID.randomUUID(), FigurePose.standing()).save();
        noOwner.remove("OwnerId");
        assertNull(SavedPose.load(noOwner));
    }

    @Test
    void aFileWithANameOrOwnerTheGameWouldntSaveReadsAsNothing() {
        CompoundTag longName = new SavedPose("Wave", "Steve", UUID.randomUUID(), FigurePose.standing()).save();
        longName.putString("Name", "x".repeat(200));
        assertNull(SavedPose.load(longName));
        CompoundTag badName = new SavedPose("Wave", "Steve", UUID.randomUUID(), FigurePose.standing()).save();
        badName.putString("Name", "../Wave");
        assertNull(SavedPose.load(badName));
        CompoundTag longOwner = new SavedPose("Wave", "Steve", UUID.randomUUID(), FigurePose.standing()).save();
        longOwner.putString("Owner", "x".repeat(SavedPose.MAX_OWNER_LENGTH + 1));
        assertNull(SavedPose.load(longOwner));
        CompoundTag noOwner = new SavedPose("Wave", "Steve", UUID.randomUUID(), FigurePose.standing()).save();
        noOwner.putString("Owner", "");
        assertNull(SavedPose.load(noOwner));
    }

    @Test
    void aPlayerAskingTooFastIsAnsweredOnlyAsTheirBudgetAllows() {
        UUID player = UUID.randomUUID();
        long now = 1_000_000;
        for (int i = 0; i < SavedPoses.REQUEST_BURST; i++) {
            assertTrue(SavedPoses.mayAsk(player, now), "Request " + i);
        }
        assertFalse(SavedPoses.mayAsk(player, now));
        assertTrue(SavedPoses.mayAsk(UUID.randomUUID(), now), "Another player's budget was spent");
        assertTrue(SavedPoses.mayAsk(player, now + SavedPoses.REQUEST_MILLIS));
        assertFalse(SavedPoses.mayAsk(player, now + SavedPoses.REQUEST_MILLIS));
        // Waiting long enough fills the budget again.
        long later = now + 100 * SavedPoses.REQUEST_MILLIS;
        for (int i = 0; i < SavedPoses.REQUEST_BURST; i++) {
            assertTrue(SavedPoses.mayAsk(player, later), "Request " + i + " later");
        }
    }
}

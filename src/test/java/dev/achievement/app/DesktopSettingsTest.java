package dev.achievement.app;

import dev.achievement.app.platform.NotificationPosition;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DesktopSettingsTest {
    @Test
    void desktopOptionsPersistAndInvalidValuesFallBack(@TempDir Path directory) throws Exception {
        var options = new DesktopSettings(directory, ignored -> {});
        assertEquals(NotificationPosition.BOTTOM_RIGHT, options.notificationPosition());
        assertEquals(13, options.fontSize());

        for (var position : NotificationPosition.values()) {
            options.setNotificationPosition(position);
            options.setFontSize(15);
            var restarted = new DesktopSettings(directory, ignored -> {});
            assertEquals(position, restarted.notificationPosition());
            assertEquals(15, restarted.fontSize());
        }

        assertThrows(IllegalArgumentException.class, () -> options.setFontSize(16));
        assertEquals(15, options.fontSize());
        Files.writeString(directory.resolve("notifications.position"), "UNKNOWN");
        Files.writeString(directory.resolve("interface.font-size"), "invalid");
        assertEquals(NotificationPosition.BOTTOM_RIGHT, options.notificationPosition());
        assertEquals(13, options.fontSize());
    }
    @Test
    void volumeAppliesImmediatelyAndPersistsIndependentlyOfMute(@TempDir Path directory) throws Exception {
        var changes = new ArrayList<Integer>();
        var first = new DesktopSettings(directory, ignored -> {});
        first.onSoundVolumeChanged(changes::add);
        assertEquals(80, first.soundVolume());

        first.setSoundVolume(35);
        first.setSound(false);
        var restarted = new DesktopSettings(directory, ignored -> {});
        assertFalse(restarted.soundEnabled());
        assertEquals(35, restarted.soundVolume());
        restarted.setSound(true);
        assertEquals(35, restarted.soundVolume());

        first.setSoundVolume(0);
        first.setSoundVolume(100);
        assertEquals(100, restarted.soundVolume());
        assertThrows(IllegalArgumentException.class, () -> first.setSoundVolume(-1));
        assertThrows(IllegalArgumentException.class, () -> first.setSoundVolume(101));
        assertEquals(List.of(35, 0, 100), changes);

        java.nio.file.Files.writeString(directory.resolve("notifications.volume"), "invalid");
        assertEquals(80, restarted.soundVolume());
    }
    @Test
    void savesAiConnectionAndProtectedKeyAcrossRestarts(@TempDir Path directory) throws Exception {
        var original = new DesktopSettings(directory, ignored -> {});
        assertTrue(original.aiConnection().model().isEmpty());
        original.saveAiConnection("http://127.0.0.1:1234/v1/chat/completions", " local-model ", "session-token");
        assertEquals("session-token", original.aiKey());
        var restarted = new DesktopSettings(directory, ignored -> {});
        assertEquals(original.aiConnection(), restarted.aiConnection());
        assertEquals("local-model", restarted.aiConnection().model());
        assertEquals("session-token", restarted.aiKey());
        assertFalse(java.nio.file.Files.readString(directory.resolve("ai.properties")).contains("session-token"));
        assertThrows(IllegalArgumentException.class, () ->
                original.saveAiConnection("http://example.com/v1/chat/completions", "other", "new-token"));
        assertEquals("session-token", original.aiKey());
        assertEquals("local-model", original.aiConnection().model());
        restarted.saveAiConnection(restarted.aiConnection().endpoint(), "local-model", "");
        assertEquals("", original.aiKey());
    }

    @Test
    void soundChangesApplyImmediatelyAndSurviveRestart(@TempDir Path directory) throws Exception {
        var changes = new ArrayList<Boolean>();
        var first = new DesktopSettings(directory, changes::add);
        assertTrue(first.soundEnabled());
        first.setSound(false);
        var restarted = new DesktopSettings(directory, changes::add);
        assertFalse(restarted.soundEnabled());
        restarted.setSound(true);
        assertTrue(first.soundEnabled());
        assertEquals(List.of(false, true), changes);
    }
}

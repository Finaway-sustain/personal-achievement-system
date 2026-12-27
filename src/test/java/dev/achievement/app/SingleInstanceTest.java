package dev.achievement.app;

import dev.achievement.app.platform.ShowRequestServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SingleInstanceTest {
    @TempDir
    Path tempDir;

    @Test
    void secondLaunchSignalsPrimaryAndPortFileIsCleanedUp() throws Exception {
        Path portFile = tempDir.resolve("instance.port");
        CountDownLatch shown = new CountDownLatch(1);
        AtomicBoolean callback = new AtomicBoolean();
        try (ShowRequestServer server = ShowRequestServer.start(portFile, () -> {
            callback.set(true);
            shown.countDown();
        })) {
            assertTrue(Files.exists(portFile));
            assertTrue(ShowRequestServer.signalShow(portFile));
            assertTrue(shown.await(2, TimeUnit.SECONDS));
            assertTrue(callback.get());
        }
        assertFalse(Files.exists(portFile));
    }
}

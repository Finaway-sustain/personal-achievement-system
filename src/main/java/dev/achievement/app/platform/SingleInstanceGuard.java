package dev.achievement.app.platform;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Keeps the desktop application single-instance for the lifetime of the process. */
public final class SingleInstanceGuard implements AutoCloseable {
    private final Path lockFile;
    private final FileChannel channel;
    private final FileLock lock;

    private SingleInstanceGuard(Path lockFile, FileChannel channel, FileLock lock) {
        this.lockFile = lockFile;
        this.channel = channel;
        this.lock = lock;
    }

    /**
     * @return the guard when this process becomes the primary instance, or
     *         {@code null} when another process already owns the lock
     */
    public static SingleInstanceGuard tryAcquire(Path lockFile) throws IOException {
        Files.createDirectories(lockFile.toAbsolutePath().getParent());
        FileChannel channel = FileChannel.open(
                lockFile,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE
        );
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) {
                channel.close();
                return null;
            }
            return new SingleInstanceGuard(lockFile, channel, lock);
        } catch (OverlappingFileLockException alreadyHeld) {
            channel.close();
            return null;
        }
    }

    @Override
    public void close() {
        try {
            if (lock != null && lock.isValid()) {
                lock.release();
            }
        } catch (IOException ignored) {
            // The OS also releases the lock when the process exits.
        }
        try {
            channel.close();
        } catch (IOException ignored) {
            // Nothing useful remains to do.
        }
        try {
            Files.deleteIfExists(lockFile);
        } catch (IOException ignored) {
            // Leaving an unlocked marker file is harmless.
        }
    }
}

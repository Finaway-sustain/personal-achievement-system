package dev.achievement.app.platform;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Lightweight diagnostics for native platform integration. */
public final class PlatformLog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private PlatformLog() {
    }

    public static synchronized void log(String message) {
        System.out.println("[" + TIME.format(LocalDateTime.now()) + "] "
                + Thread.currentThread().getName() + " " + message);
    }
}

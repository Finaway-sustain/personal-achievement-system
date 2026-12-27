package dev.achievement.app;

import java.nio.file.Path;

final class AppPaths {
    private AppPaths() {
    }

    static Path databasePath(String argumentValue) {
        if (argumentValue != null && !argumentValue.isBlank()) {
            return Path.of(argumentValue).toAbsolutePath();
        }
        String configured = System.getProperty("achievement.db");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured).toAbsolutePath();
        }
        String environment = System.getenv("ACHIEVEMENT_DB");
        if (environment != null && !environment.isBlank()) {
            return Path.of(environment).toAbsolutePath();
        }
        return appDataDirectory().resolve("achievements.db");
    }

    static Path appDataDirectory() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            return Path.of(localAppData, "PersonalAchievementSystem");
        }
        return Path.of(System.getProperty("user.home"), ".personal-achievement-system");
    }

    static Path instanceLockPath() {
        return appDataDirectory().resolve("instance.lock");
    }

    static Path instancePortPath() {
        return appDataDirectory().resolve("instance.port");
    }
}

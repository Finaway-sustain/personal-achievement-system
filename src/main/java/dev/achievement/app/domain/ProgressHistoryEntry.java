package dev.achievement.app.domain;

import java.time.Instant;

/** One recorded cumulative-progress change for a counter condition. */
public record ProgressHistoryEntry(
        long id,
        long achievementId,
        int beforeValue,
        int afterValue,
        boolean completed,
        Instant recordedAt
) {
}

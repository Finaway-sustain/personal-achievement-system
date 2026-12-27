package dev.achievement.app.domain;

import java.time.Instant;
import java.util.Objects;

public record Achievement(
        long id,
        long categoryId,
        String title,
        String description,
        Rarity rarity,
        boolean hidden,
        boolean builtin,
        Instant createdAt,
        Instant updatedAt,
        Completion completion,
        AchievementCondition condition,
        String icon
) {
    public Achievement {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(rarity, "rarity");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    public boolean completed() {
        return completion != null;
    }

    /**
     * Hidden content is concealed only until the first completion. The
     * completion record is never removed by reopening, so the reveal is
     * permanent for the lifetime of this achievement.
     */
    public boolean concealed() {
        return hidden && completion == null;
    }

    public boolean editable() {
        return !builtin;
    }

    public boolean automatic() {
        return condition != null;
    }
}

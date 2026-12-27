package dev.achievement.app.domain;

import java.time.Instant;
import java.util.Objects;

public record Category(
        long id,
        String name,
        String description,
        boolean system,
        boolean builtin,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt
) {
    public Category {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    public boolean isUnclassified() {
        return system;
    }
}

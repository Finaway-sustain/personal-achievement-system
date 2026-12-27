package dev.achievement.app.domain;

import java.time.Instant;
import java.util.Objects;

/** Completion is permanent; there is no state transition back to incomplete. */
public record Completion(Instant completedAt, CompletionTrigger trigger) {
    public Completion {
        Objects.requireNonNull(completedAt, "completedAt");
        Objects.requireNonNull(trigger, "trigger");
    }
}

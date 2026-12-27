package dev.achievement.app.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;

/** Editable definition of an automatic condition; progress is managed separately. */
public record ConditionDraft(
        ConditionType type,
        int targetValue,
        String unit,
        Rarity rarityScope,
        LocalDate targetDate,
        LocalTime targetTime
) {
    public static final int MAX_TARGET = 1_000_000;
    public static final int MAX_UNIT_LENGTH = 20;

    public LocalDateTime targetDateTime() {
        return targetDate == null ? null : targetDate.atTime(targetTime);
    }

    public ConditionDraft(ConditionType type, int targetValue, String unit, Rarity rarityScope, LocalDate targetDate) {
        this(type, targetValue, unit, rarityScope, targetDate, null);
    }

    public ConditionDraft {
        if (type == null) {
            throw new IllegalArgumentException("type");
        }
        if (type == ConditionType.DATE) {
            if (targetDate == null) {
                throw new IllegalArgumentException("targetDate");
            }
            targetTime = targetTime == null ? LocalTime.MIDNIGHT : targetTime.withSecond(0).withNano(0);
            targetValue = 1;
            unit = "";
            rarityScope = null;
        } else {
            targetDate = null;
            targetTime = null;
            if (targetValue < 1 || targetValue > MAX_TARGET) {
                throw new IllegalArgumentException("targetValue");
            }
            unit = unit == null ? "" : unit.trim();
            if (unit.length() > MAX_UNIT_LENGTH) {
                throw new IllegalArgumentException("unit");
            }
            if (type != ConditionType.ACHIEVEMENT_COUNT) {
                rarityScope = null;
            }
        }
    }

    public ConditionDraft(ConditionType type, int targetValue, String unit, Rarity rarityScope) {
        this(type, targetValue, unit, rarityScope, null);
    }

    public ConditionDraft(ConditionType type, int targetValue, String unit) {
        this(type, targetValue, unit, null, null);
    }

    public ConditionDraft(ConditionType type, int targetValue) {
        this(type, targetValue, "", null, null);
    }

    public static ConditionDraft date(LocalDate targetDate) {
        return new ConditionDraft(ConditionType.DATE, 1, "", null, targetDate);
    }
}

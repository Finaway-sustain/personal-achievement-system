package dev.achievement.app.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.util.Objects;

/** An automatic condition together with its current, persisted progress. */
public record AchievementCondition(
        ConditionType type,
        int targetValue,
        int currentValue,
        String unit,
        Rarity rarityScope,
        LocalDate targetDate,
        LocalTime targetTime
) {
    public LocalDateTime targetDateTime() {
        return targetDate == null ? null : targetDate.atTime(targetTime);
    }

    public AchievementCondition(ConditionType type, int targetValue, int currentValue, String unit, Rarity rarityScope, LocalDate targetDate) {
        this(type, targetValue, currentValue, unit, rarityScope, targetDate, null);
    }

    public AchievementCondition {
        Objects.requireNonNull(type, "type");
        if (type == ConditionType.DATE) {
            if (targetDate == null) {
                throw new IllegalArgumentException("targetDate");
            }
            targetTime = targetTime == null ? LocalTime.MIDNIGHT : targetTime.withSecond(0).withNano(0);
            targetValue = 1;
            currentValue = 0;
            unit = "";
            rarityScope = null;
        } else {
            targetDate = null;
            targetTime = null;
            if (targetValue < 1 || targetValue > ConditionDraft.MAX_TARGET) {
                throw new IllegalArgumentException("targetValue");
            }
            if (currentValue < 0) {
                throw new IllegalArgumentException("currentValue");
            }
            unit = unit == null ? "" : unit.trim();
            if (unit.length() > ConditionDraft.MAX_UNIT_LENGTH) {
                throw new IllegalArgumentException("unit");
            }
            if (type != ConditionType.ACHIEVEMENT_COUNT) {
                rarityScope = null;
            }
        }
    }

    public boolean manualProgress() {
        return type.manualProgress();
    }

    public boolean generatedFromCompletions() {
        return type.generatedFromCompletions();
    }

    public boolean dateBased() {
        return type.dateBased();
    }

    public boolean reached() {
        return currentValue >= targetValue;
    }

    public int remaining() {
        return Math.max(0, targetValue - currentValue);
    }

    public double progressRatio() {
        return Math.min(1.0, (double) currentValue / targetValue);
    }

    public String unitSuffix() {
        return unit.isEmpty() ? "" : " " + unit;
    }

    public String valueText() {
        return currentValue + " / " + targetValue + unitSuffix();
    }

    public String rarityScopeLabel() {
        return rarityScope == null ? "全部稀有度" : rarityScope.displayName();
    }

    public ConditionDraft toDraft() {
        return new ConditionDraft(type, targetValue, unit, rarityScope, targetDate, targetTime);
    }
}

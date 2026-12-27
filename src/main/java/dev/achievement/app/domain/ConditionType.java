package dev.achievement.app.domain;

/** Types of automatic progress conditions supported by the engine. */
public enum ConditionType {
    COUNTER("累计进度"),
    ACHIEVEMENT_COUNT("解锁成就数"),
    DATE("日期");

    private final String displayName;

    ConditionType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    /** Counter progress is entered by the user; generated conditions follow app data. */
    public boolean manualProgress() {
        return this == COUNTER;
    }

    /** Progress for this type is derived from other achievements' completion records. */
    public boolean generatedFromCompletions() {
        return this == ACHIEVEMENT_COUNT;
    }

    /** Completion is driven by reaching a calendar date. */
    public boolean dateBased() {
        return this == DATE;
    }

    public static ConditionType fromDatabase(String value) {
        try {
            return ConditionType.valueOf(value);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("未知的自动条件类型: " + value, error);
        }
    }
}

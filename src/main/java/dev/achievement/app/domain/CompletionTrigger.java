package dev.achievement.app.domain;

public enum CompletionTrigger {
    MANUAL("手动完成"),
    HOTKEY("快捷键完成"),
    AUTOMATIC("自动条件完成");

    private final String displayName;

    CompletionTrigger(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static CompletionTrigger fromDatabase(String value) {
        return CompletionTrigger.valueOf(value);
    }
}

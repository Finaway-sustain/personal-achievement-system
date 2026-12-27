package dev.achievement.app.platform;

/** Available anchors for unlock notifications on the primary screen. */
public enum NotificationPosition {
    TOP_LEFT("左上角"),
    TOP_RIGHT("右上角"),
    BOTTOM_LEFT("左下角"),
    BOTTOM_RIGHT("右下角"),
    CENTER("屏幕中央");

    private final String displayName;

    NotificationPosition(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}

package dev.achievement.app.platform;

/** Content of one unlock notification. */
public record NotificationSpec(
        NotificationRarity rarity,
        NotificationPosition position,
        String title,
        String description
) {
    public NotificationSpec {
        if (rarity == null) {
            throw new IllegalArgumentException("rarity");
        }
        if (position == null) {
            throw new IllegalArgumentException("position");
        }
        if (title == null || title.isBlank()) {
            title = "未命名成就";
        }
        if (description == null) {
            description = "";
        }
    }
}

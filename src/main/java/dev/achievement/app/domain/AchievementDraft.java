package dev.achievement.app.domain;

public record AchievementDraft(
        long categoryId,
        String title,
        String description,
        Rarity rarity,
        boolean hidden,
        ConditionDraft condition,
        String icon
) {
    public AchievementDraft(long categoryId, String title, String description, Rarity rarity,
                            boolean hidden, ConditionDraft condition) {
        this(categoryId,title,description,rarity,hidden,condition,null);
    }

    /** Convenience constructor for a manual achievement. */
    public AchievementDraft(long categoryId, String title, String description,
                            Rarity rarity, boolean hidden) {
        this(categoryId, title, description, rarity, hidden, null);
    }
}

package dev.achievement.app.domain;

/** The product intentionally has exactly two rarities. */
public enum Rarity {
    COMMON("普通"),
    RARE("稀有");

    private final String displayName;

    Rarity(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static Rarity fromDatabase(String value) {
        return Rarity.valueOf(value);
    }

    @Override
    public String toString() {
        return displayName;
    }
}

package dev.achievement.app.ui;

import dev.achievement.app.domain.Rarity;
import javafx.scene.paint.Color;

/** UI palette for the two rarities; domain and persistence stay colour-free. */
public enum RarityVisuals {
    COMMON(
            "common",
            Color.web("#B0A8A0"),
            Color.web("#9C9389"),
            Color.web("#D4CBBE"),
            Color.web("#FDF9F0"),
            Color.web("#E6DED1"),
            Color.web("#7D7264")
    ),
    RARE(
            "rare",
            Color.web("#E8B76A"),
            Color.web("#D5A04A"),
            Color.web("#F0D098"),
            Color.web("#FEFAF0"),
            Color.web("#F8DCA8"),
            Color.web("#8B5A1A")
    );

    private final String cssName;
    private final Color accent;
    private final Color accentSecondary;
    private final Color border;
    private final Color cardBase;
    private final Color pillBackground;
    private final Color pillText;

    RarityVisuals(String cssName, Color accent, Color accentSecondary, Color border,
                  Color cardBase, Color pillBackground, Color pillText) {
        this.cssName = cssName;
        this.accent = accent;
        this.accentSecondary = accentSecondary;
        this.border = border;
        this.cardBase = cardBase;
        this.pillBackground = pillBackground;
        this.pillText = pillText;
    }

    public static RarityVisuals of(Rarity rarity) {
        return rarity == Rarity.RARE ? RARE : COMMON;
    }

    public String cssName() {
        return cssName;
    }

    public Color accent() {
        return accent;
    }

    public Color accentSecondary() {
        return accentSecondary;
    }

    public Color border() {
        return border;
    }

    public Color cardBase() {
        return cardBase;
    }

    public Color pillBackground() {
        return pillBackground;
    }

    public Color pillText() {
        return pillText;
    }
}

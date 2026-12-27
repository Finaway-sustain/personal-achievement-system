package dev.achievement.app.platform;

import dev.achievement.app.domain.Rarity;
import javafx.scene.paint.Color;

/**
 * Two notification rarities, styled after the supplied cream-and-gold
 * reference. "Rare" inherits the stronger presentation that used to belong
 * to the former legendary rarity: gold frame, richer sound and ornate motion.
 */
public enum NotificationRarity {
    COMMON(
            "普通",
            "COMMON",
            Color.web("#B0A8A0"),
            Color.web("#9C9389"),
            Color.web("#D4CBBE"),
            Color.web("#FDF9F0"),
            Color.web("#FBF4E6"),
            Color.web("#E6DED1"),
            Color.web("#7D7264"),
            Color.web("#55483A", 0.20),
            20.0,
            0.05,
            "common.wav",
            false
    ),
    RARE(
            "稀有",
            "RARE",
            Color.web("#E8B76A"),
            Color.web("#D5A04A"),
            Color.web("#F0D098"),
            Color.web("#FEFAF0"),
            Color.web("#FBF2DD"),
            Color.web("#F8DCA8"),
            Color.web("#8B5A1A"),
            Color.web("#B7802E", 0.30),
            24.0,
            0.10,
            "rare.wav",
            true
    );

    public static NotificationRarity of(Rarity rarity) {
        return rarity == Rarity.RARE ? RARE : COMMON;
    }

    private final String displayName;
    private final String englishName;
    private final Color accent;
    private final Color accentSecondary;
    private final Color borderColor;
    private final Color cardBase;
    private final Color cardTint;
    private final Color pillBackground;
    private final Color pillText;
    private final Color shadowColor;
    private final double shadowRadius;
    private final double shadowSpread;
    private final String soundResource;
    private final boolean ornate;

    NotificationRarity(String displayName,
           String englishName,
           Color accent,
           Color accentSecondary,
           Color borderColor,
           Color cardBase,
           Color cardTint,
           Color pillBackground,
           Color pillText,
           Color shadowColor,
           double shadowRadius,
           double shadowSpread,
           String soundResource,
           boolean ornate) {
        this.displayName = displayName;
        this.englishName = englishName;
        this.accent = accent;
        this.accentSecondary = accentSecondary;
        this.borderColor = borderColor;
        this.cardBase = cardBase;
        this.cardTint = cardTint;
        this.pillBackground = pillBackground;
        this.pillText = pillText;
        this.shadowColor = shadowColor;
        this.shadowRadius = shadowRadius;
        this.shadowSpread = shadowSpread;
        this.soundResource = soundResource;
        this.ornate = ornate;
    }

    public String displayName() {
        return displayName;
    }

    public String englishName() {
        return englishName;
    }

    public Color accent() {
        return accent;
    }

    public Color accentSecondary() {
        return accentSecondary;
    }

    public Color borderColor() {
        return borderColor;
    }

    public Color cardBase() {
        return cardBase;
    }

    public Color cardTint() {
        return cardTint;
    }

    public Color pillBackground() {
        return pillBackground;
    }

    public Color pillText() {
        return pillText;
    }

    public Color shadowColor() {
        return shadowColor;
    }

    public double shadowRadius() {
        return shadowRadius;
    }

    public double shadowSpread() {
        return shadowSpread;
    }

    public String soundResource() {
        return soundResource;
    }

    public boolean ornate() {
        return ornate;
    }

    @Override
    public String toString() {
        return displayName + " · " + englishName;
    }
}

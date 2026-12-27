package dev.achievement.app.platform;

import java.util.Locale;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Scale;

/**
 * Light cream-and-gold notification card modelled on the supplied reference
 * image. The reference only differentiates two rarities; rare keeps the
 * stronger gold presentation that the former legendary tier used to have.
 */
public final class UnlockCard {
    /** The whole prompt, including text and icon, is rendered at 70% size. */
    public static final double SCALE = 0.70;
    private static final double DESIGN_STAGE_WIDTH = 660.0;
    private static final double DESIGN_STAGE_HEIGHT = 210.0;
    private static final double DESIGN_CARD_WIDTH = 600.0;
    private static final double DESIGN_CARD_HEIGHT = 150.0;
    public static final double STAGE_WIDTH = DESIGN_STAGE_WIDTH * SCALE;
    public static final double STAGE_HEIGHT = DESIGN_STAGE_HEIGHT * SCALE;
    public static final double CARD_WIDTH = DESIGN_CARD_WIDTH * SCALE;
    public static final double CARD_HEIGHT = DESIGN_CARD_HEIGHT * SCALE;

    private static final String CJK_FONT = pickFont("Microsoft YaHei UI", "Microsoft YaHei", "Segoe UI");
    private static final Color TITLE_COLOR = Color.web("#4A4032");
    private static final Color BODY_COLOR = Color.web("#8F8371");
    private static final Color DIVIDER_COLOR = Color.web("#D8CEBE");
    private static final Color STAR_COLOR = Color.web("#FCF7EB");

    private final StackPane designRoot;
    private final Group root;
    private final StackPane card;
    private final DropShadow shadow;
    private final Rectangle shimmer;
    private final NotificationRarity rarity;

    public UnlockCard(NotificationSpec spec) {
        this.rarity = spec.rarity();

        designRoot = new StackPane();
        designRoot.setMinSize(DESIGN_STAGE_WIDTH, DESIGN_STAGE_HEIGHT);
        designRoot.setPrefSize(DESIGN_STAGE_WIDTH, DESIGN_STAGE_HEIGHT);
        designRoot.setMaxSize(DESIGN_STAGE_WIDTH, DESIGN_STAGE_HEIGHT);
        designRoot.setPickOnBounds(false);
        designRoot.setFocusTraversable(false);
        designRoot.setStyle("-fx-background-color: transparent;");

        card = new StackPane();
        card.setMinSize(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        card.setPrefSize(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        card.setMaxSize(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        card.setPickOnBounds(false);
        card.setFocusTraversable(false);
        card.setStyle(cardStyle(rarity));

        shadow = new DropShadow(
                BlurType.GAUSSIAN,
                rarity.shadowColor(),
                rarity.shadowRadius(),
                rarity.shadowSpread(),
                0,
                7
        );
        card.setEffect(shadow);

        HBox content = buildContent(spec);
        card.getChildren().add(content);

        shimmer = buildShimmerRectangle(rarity);
        if (shimmer != null) {
            card.getChildren().add((Pane) shimmer.getParent());
        }

        designRoot.getChildren().add(card);

        // Scale the complete designed scene once around its top-left corner.
        // Node.setScaleX/Y uses the node centre as the pivot, which would
        // shift the visible card away from the notification window origin.
        root = new Group(designRoot);
        root.getTransforms().add(new Scale(SCALE, SCALE, 0, 0));
    }

    public Parent root() {
        return root;
    }

    public StackPane card() {
        return card;
    }

    public DropShadow shadow() {
        return shadow;
    }

    /** Null for the common rarity. */
    public Rectangle shimmer() {
        return shimmer;
    }

    public NotificationRarity rarity() {
        return rarity;
    }

    private static HBox buildContent(NotificationSpec spec) {
        NotificationRarity rarity = spec.rarity();

        StackPane medalBox = new StackPane(buildMedal(rarity));
        medalBox.setMinSize(104, 112);
        medalBox.setPrefSize(104, 112);
        medalBox.setMaxSize(104, 112);
        medalBox.setMouseTransparent(true);
        medalBox.setAlignment(Pos.CENTER);

        Region divider = new Region();
        divider.setMinWidth(1);
        divider.setPrefWidth(1);
        divider.setMaxWidth(1);
        divider.setPrefHeight(88);
        divider.setMaxHeight(88);
        divider.setStyle("-fx-background-color: " + rgba(DIVIDER_COLOR, 0.9) + ";");

        Label title = new Label(spec.title());
        title.setTextFill(TITLE_COLOR);
        title.setFont(Font.font(CJK_FONT, FontWeight.BOLD, 26));
        title.setMinWidth(0);
        title.setMaxWidth(Double.MAX_VALUE);
        title.setTextOverrun(OverrunStyle.ELLIPSIS);
        title.setMouseTransparent(true);
        HBox.setHgrow(title, Priority.ALWAYS);

        Label badge = new Label(rarity.displayName());
        badge.setTextFill(rarity.pillText());
        badge.setFont(Font.font(CJK_FONT, FontWeight.SEMI_BOLD, 15.5));
        badge.setAlignment(Pos.CENTER);
        badge.setMinWidth(84);
        badge.setPrefWidth(84);
        badge.setMouseTransparent(true);
        badge.setStyle("-fx-background-color: " + rgba(rarity.pillBackground(), 1.0) + ";"
                + "-fx-background-radius: 999;"
                + "-fx-padding: 5 19 5 19;");

        HBox titleRow = new HBox(10, title, badge);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        titleRow.setMaxWidth(Double.MAX_VALUE);

        Label description = new Label(spec.description());
        description.setTextFill(BODY_COLOR);
        description.setFont(Font.font(CJK_FONT, FontWeight.NORMAL, 14.5));
        description.setWrapText(true);
        description.setMaxWidth(Double.MAX_VALUE);
        description.setMaxHeight(42);
        description.setTextAlignment(TextAlignment.LEFT);
        description.setMouseTransparent(true);

        VBox text = new VBox(6, titleRow, description);
        text.setAlignment(Pos.CENTER_LEFT);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox content = new HBox(14, medalBox, divider, text);
        content.setAlignment(Pos.CENTER_LEFT);
        content.setPadding(new Insets(18, 22, 18, 22));
        content.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        content.setPickOnBounds(false);
        content.setFocusTraversable(false);
        return content;
    }

    /**
     * Renders the medal-with-ribbon emblem from the reference using only JavaFX
     * vector shapes, so it follows both rarity palettes without image assets.
     */
    private static Group buildMedal(NotificationRarity rarity) {
        Group medal = new Group();

        SVGPath leftRibbon = new SVGPath();
        leftRibbon.setContent("M 32 62 L 17 108 L 37 99 L 46 113 L 55 68 Z");
        leftRibbon.setFill(rarity.accentSecondary());

        SVGPath rightRibbon = new SVGPath();
        rightRibbon.setContent("M 80 62 L 95 108 L 75 99 L 66 113 L 57 68 Z");
        rightRibbon.setFill(rarity.accentSecondary());

        Circle disc = new Circle(56, 43, 34, rarity.accent());

        SVGPath star = new SVGPath();
        star.setContent("M 56 17 Q 57.5 38 75 43 Q 57.5 47 56 69 Q 54.5 47 37 43 Q 54.5 38 56 17 Z");
        star.setFill(STAR_COLOR);

        Line rayOne = ray(80, 18, 87, 9, rarity.accent());
        Line rayTwo = ray(90, 31, 100, 27, rarity.accent());
        Line rayThree = ray(76, 10, 79, 2, rarity.accent());

        medal.getChildren().addAll(leftRibbon, rightRibbon, disc, star, rayOne, rayTwo, rayThree);
        medal.setMouseTransparent(true);
        return medal;
    }

    private static Line ray(double startX, double startY, double endX, double endY, Color color) {
        Line line = new Line(startX, startY, endX, endY);
        line.setStroke(color);
        line.setStrokeWidth(2.2);
        line.setStrokeLineCap(StrokeLineCap.ROUND);
        return line;
    }

    private static Rectangle buildShimmerRectangle(NotificationRarity rarity) {
        if (!rarity.ornate()) {
            return null;
        }

        Pane pane = new Pane();
        pane.setMinSize(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        pane.setPrefSize(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        pane.setMaxSize(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        pane.setMouseTransparent(true);
        pane.setPickOnBounds(false);

        Rectangle clip = new Rectangle(DESIGN_CARD_WIDTH, DESIGN_CARD_HEIGHT);
        clip.setArcWidth(56);
        clip.setArcHeight(56);
        pane.setClip(clip);

        Rectangle sweep = new Rectangle(130, DESIGN_CARD_HEIGHT);
        sweep.setFill(new LinearGradient(
                0, 0, 1, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.color(1, 1, 1, 0.0)),
                new Stop(0.42, Color.color(1, 0.96, 0.82, 0.06)),
                new Stop(0.5, Color.color(1, 0.97, 0.82, 0.42)),
                new Stop(0.58, Color.color(1, 0.96, 0.82, 0.06)),
                new Stop(1.0, Color.color(1, 1, 1, 0.0))
        ));
        sweep.setOpacity(0.72);
        sweep.setTranslateX(-200);
        sweep.setMouseTransparent(true);
        pane.getChildren().add(sweep);
        return sweep;
    }

    private static String cardStyle(NotificationRarity rarity) {
        String background = "linear-gradient(to bottom right, "
                + rgba(rarity.cardBase(), 1.0) + ", "
                + rgba(rarity.cardTint(), 1.0) + ")";
        return "-fx-background-color: " + background + ";"
                + "-fx-background-radius: 28;"
                + "-fx-border-color: " + rgba(rarity.borderColor(), 0.95) + ";"
                + "-fx-border-width: " + (rarity.ornate() ? 2.0 : 1.7) + ";"
                + "-fx-border-radius: 28;";
    }

    private static String pickFont(String... candidates) {
        for (String candidate : candidates) {
            if (Font.getFamilies().stream().anyMatch(family -> family.equalsIgnoreCase(candidate))) {
                return candidate;
            }
        }
        return "System";
    }

    public static String rgba(Color color, double alpha) {
        return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.3f)",
                Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255),
                Math.round(color.getBlue() * 255),
                alpha);
    }
}

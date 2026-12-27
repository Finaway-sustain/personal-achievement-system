package dev.achievement.app.ui;

import javafx.scene.Group;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.transform.Scale;

/**
 * The medal-with-ribbon emblem from the design reference, drawn with vector
 * shapes. It extends Region so layout containers reserve the scaled size.
 */
public final class MedalIcon extends Region {
    private static final double DESIGN_WIDTH = 100.0;
    private static final double DESIGN_HEIGHT = 113.0;
    private static final Color STAR_COLOR = Color.web("#FCF7EB");

    public MedalIcon(Color accent, Color accentSecondary, double scale, double opacity) {
        Group medal = new Group();

        SVGPath leftRibbon = new SVGPath();
        leftRibbon.setContent("M 32 62 L 17 108 L 37 99 L 46 113 L 55 68 Z");
        leftRibbon.setFill(accentSecondary);

        SVGPath rightRibbon = new SVGPath();
        rightRibbon.setContent("M 80 62 L 95 108 L 75 99 L 66 113 L 57 68 Z");
        rightRibbon.setFill(accentSecondary);

        Circle disc = new Circle(56, 43, 34, accent);

        SVGPath star = new SVGPath();
        star.setContent("M 56 17 Q 57.5 38 75 43 Q 57.5 47 56 69 Q 54.5 47 37 43 Q 54.5 38 56 17 Z");
        star.setFill(STAR_COLOR);

        Line rayOne = ray(80, 18, 87, 9, accent);
        Line rayTwo = ray(90, 31, 100, 27, accent);
        Line rayThree = ray(76, 10, 79, 2, accent);

        medal.getChildren().addAll(leftRibbon, rightRibbon, disc, star, rayOne, rayTwo, rayThree);
        medal.setMouseTransparent(true);
        medal.getTransforms().add(new Scale(scale, scale, 0, 0));

        getChildren().add(medal);
        double width = DESIGN_WIDTH * scale;
        double height = DESIGN_HEIGHT * scale;
        setMinSize(width, height);
        setPrefSize(width, height);
        setMaxSize(width, height);
        setOpacity(opacity);
        setMouseTransparent(true);
        setPickOnBounds(false);
    }

    private static Line ray(double startX, double startY, double endX, double endY, Color color) {
        Line line = new Line(startX, startY, endX, endY);
        line.setStroke(color);
        line.setStrokeWidth(2.2);
        line.setStrokeLineCap(StrokeLineCap.ROUND);
        return line;
    }
}

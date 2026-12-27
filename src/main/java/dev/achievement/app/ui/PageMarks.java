package dev.achievement.app.ui;

import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.canvas.Canvas;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

final class PageMarks {
    static final String CHEVRON = "M 2 1 L 6 5 L 2 9";
    static final String LOCK = "M 2 7 H 16 V 17 H 2 Z M 5 7 V 5 A 4 4 0 0 1 13 5 V 7";

    private PageMarks() {}

    static Group line(String path) {
        var shape = new SVGPath();
        shape.setContent(path);
        shape.getStyleClass().add("page-line-icon");
        return new Group(shape);
    }

    static StackPane iconWell(String path) {
        var icon = new StackPane(line(path));
        icon.getStyleClass().add("page-icon-well");
        return icon;
    }

    static StackPane completion(boolean completed) {
        var circle = new Circle(8);
        circle.getStyleClass().add(completed ? "map-state-complete" : "map-state-open");
        var mark = new StackPane(circle);
        mark.setMaxSize(19, 19);
        mark.setMouseTransparent(true);
        if (completed) {
            var check = line("M 0 4 L 3 7 L 9 0");
            check.getChildren().getFirst().getStyleClass().add("map-state-check");
            mark.getChildren().add(check);
        }
        return mark;
    }

    static void addContours(StackPane panel) {
        var canvas = new Canvas();
        canvas.setManaged(false);
        canvas.setMouseTransparent(true);
        StackPane.setAlignment(canvas, Pos.TOP_LEFT);
        canvas.widthProperty().bind(panel.widthProperty());
        canvas.heightProperty().bind(panel.heightProperty());
        canvas.widthProperty().addListener(obs -> paintContours(canvas));
        canvas.heightProperty().addListener(obs -> paintContours(canvas));
        panel.getChildren().addFirst(canvas);
        var clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(32);
        clip.setArcHeight(32);
        clip.widthProperty().bind(panel.widthProperty());
        clip.heightProperty().bind(panel.heightProperty());
        panel.setClip(clip);
    }

    private static void paintContours(Canvas canvas) {
        double width = canvas.getWidth(), height = canvas.getHeight();
        var pen = canvas.getGraphicsContext2D();
        pen.clearRect(0, 0, width, height);
        pen.setStroke(Color.web("#e3e8e2"));
        double x = width - 23, y = 12;
        for (int i = 0; i < 10; i++) {
            double r = 26 + 11 * i;
            pen.beginPath();
            pen.moveTo(x + r, y);
            pen.bezierCurveTo(x + r, y + r * .47, x + r * .55, y + r * .46, x + r * .4, y + r * .72);
            pen.bezierCurveTo(x + r * .16, y + r * 1.05, x - r * .46, y + r * .83, x - r * .72, y + r * .59);
            pen.bezierCurveTo(x - r, y + r * .34, x - r * 1.06, y - r * .22, x - r * .76, y - r * .5);
            pen.bezierCurveTo(x - r * .43, y - r * .8, x + r * .22, y - r * .61, x + r * .53, y - r * .65);
            pen.bezierCurveTo(x + r * .88, y - r * .62, x + r, y - r * .25, x + r, y);
            pen.closePath();
            pen.stroke();
        }
    }
}

package dev.achievement.app.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;

final class NavIcons {
    private NavIcons() {
    }

    static Node icon(AppPage page) {
        StackPane holder = new StackPane();
        holder.setMinSize(24, 24);
        holder.setPrefSize(24, 24);
        holder.setMaxSize(24, 24);
        holder.setAlignment(Pos.CENTER);
        holder.setMouseTransparent(true);
        holder.getChildren().add(switch (page) {
            case HOME -> home();
            case LIBRARY -> library();
            case SETTINGS -> settings();
        });
        return holder;
    }

    private static Node home() {
        SVGPath path = new SVGPath();
        path.setContent("M 3 11 L 12 3 L 21 11 L 21 21 L 14 21 L 14 14 L 10 14 L 10 21 L 3 21 Z");
        path.setFill(Color.TRANSPARENT);
        path.getStyleClass().add("nav-icon-stroke");
        return path;
    }

    private static Node library() {
        Rectangle back = new Rectangle(3, 4, 12, 14);
        Rectangle front = new Rectangle(9, 8, 12, 14);
        back.setArcWidth(3);
        back.setArcHeight(3);
        front.setArcWidth(3);
        front.setArcHeight(3);
        back.setFill(Color.TRANSPARENT);
        front.setFill(Color.TRANSPARENT);
        back.getStyleClass().add("nav-icon-stroke");
        front.getStyleClass().add("nav-icon-stroke");
        return new javafx.scene.Group(back, front);
    }

    private static Node settings() {
        Line first = line(3, 7, 21, 7);
        Line second = line(3, 12, 21, 12);
        Line third = line(3, 17, 21, 17);
        Line knobOne = line(8, 4, 8, 10);
        Line knobTwo = line(17, 9, 17, 15);
        Line knobThree = line(11, 14, 11, 20);
        return new javafx.scene.Group(first, second, third, knobOne, knobTwo, knobThree);
    }

    private static Line line(double x1, double y1, double x2, double y2) {
        Line line = new Line(x1, y1, x2, y2);
        line.getStyleClass().add("nav-icon-stroke");
        return line;
    }
}

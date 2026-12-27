package dev.achievement.app.ui;

import dev.achievement.app.data.MapLinks;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementIcon;
import java.util.*;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.util.Duration;

final class AchievementMap extends VBox {
    private static final int WIDTH = 150, HEIGHT = 96, STEP_X = 205, STEP_Y = 169, MARGIN = 50;
    private final Label collected = new Label();
    private final Pane edges = new Pane();
    private final Map<Long,Point2D> points = new LinkedHashMap<>();
    private Map<Long,Long> parents = Map.of();
    private double minX, minY;
    private final Pane world = new Pane();
    private final Canvas contours = new Canvas();
    private final Pane viewport = new Pane(contours, world);
    private final MapLinks links;
    private final Consumer<Achievement> open;
    private List<Achievement> all = List.of();
    private Long category;
    private double contentWidth, contentHeight, offsetX, offsetY, startX, startY, originX, originY;

    AchievementMap(Consumer<Achievement> open, MapLinks links) {
        this.open = open;
        this.links = links;
        setPadding(new Insets(32, 32, 88, 32));
        setSpacing(12);
        Label title = new Label("成就图谱");
        title.getStyleClass().add("relief-heading");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(title, spacer, collected);
        header.setAlignment(Pos.CENTER_LEFT);
        collected.getStyleClass().add("map-count");
        collected.setGraphic(statusMark(true));
        Tooltip tooltip = new Tooltip("拖动卡片定位，拖动空白处浏览。右键管理前序与排列。连线表示展示顺序。");
        tooltip.setMaxWidth(280);
        tooltip.setWrapText(true);
        Tooltip.install(viewport, tooltip);
        getChildren().addAll(header, viewport);
        viewport.getStyleClass().add("map-field");
        VBox.setVgrow(viewport, Priority.ALWAYS);
        Rectangle clip = new Rectangle();
        clip.setArcWidth(32);
        clip.setArcHeight(32);
        clip.widthProperty().bind(viewport.widthProperty());
        clip.heightProperty().bind(viewport.heightProperty());
        viewport.setClip(clip);
        contours.setManaged(false);
        contours.setMouseTransparent(true);
        contours.widthProperty().bind(viewport.widthProperty());
        contours.heightProperty().bind(viewport.heightProperty());
        contours.widthProperty().addListener(obs -> paintContours());
        contours.heightProperty().addListener(obs -> paintContours());
        world.setManaged(false);
        viewport.setCursor(Cursor.OPEN_HAND);
        viewport.widthProperty().addListener(obs -> position());
        viewport.heightProperty().addListener(obs -> position());
        viewport.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            startX = e.getSceneX(); startY = e.getSceneY();
            originX = offsetX; originY = offsetY;
            viewport.setCursor(Cursor.CLOSED_HAND);
        });
        viewport.setOnMouseDragged(e -> {
            if (!e.isPrimaryButtonDown()) return;
            offsetX = originX + e.getSceneX() - startX;
            offsetY = originY + e.getSceneY() - startY;
            position();
        });
        viewport.setOnMouseReleased(e -> viewport.setCursor(Cursor.OPEN_HAND));
    }

    private void paintContours() {
        double width = contours.getWidth();
        double height = contours.getHeight();
        var pen = contours.getGraphicsContext2D();
        pen.clearRect(0, 0, width, height);
        pen.setStroke(Color.web("#e4e8e3"));
        pen.setLineWidth(1);
        drawContourField(pen, width * 0.99, height * 0.085, 0.85);
        drawContourField(pen, -width * 0.07, height * 0.89, 1.05);
    }

    private static void drawContourField(GraphicsContext pen, double x, double y, double aspect) {
        for (int index = 0; index < 10; index++) {
            double r = 46 + index * 16;
            double h = r * aspect;
            pen.beginPath();
            pen.moveTo(x + r, y);
            pen.bezierCurveTo(x + 1.04 * r, y + 0.47 * h, x + 0.62 * r, y + 0.55 * h, x + 0.46 * r, y + 0.9 * h);
            pen.bezierCurveTo(x + 0.22 * r, y + 1.35 * h, x - 0.42 * r, y + 1.02 * h, x - 0.72 * r, y + 0.74 * h);
            pen.bezierCurveTo(x - 1.06 * r, y + 0.42 * h, x - 1.14 * r, y - 0.13 * h, x - 0.87 * r, y - 0.49 * h);
            pen.bezierCurveTo(x - 0.56 * r, y - 0.87 * h, x - 0.15 * r, y - 0.62 * h, x + 0.17 * r, y - 0.82 * h);
            pen.bezierCurveTo(x + 0.58 * r, y - 1.05 * h, x + 0.98 * r, y - 0.50 * h, x + r, y);
            pen.closePath();
            pen.stroke();
        }
    }

    private void position() {
        double w = viewport.getWidth(), h = viewport.getHeight();
        if (w <= 0 || h <= 0) return;
        double baseX = Math.max(MARGIN, (w - contentWidth) / 2);
        double baseY = Math.max(MARGIN, (h - contentHeight) / 2);
        offsetX = Math.clamp(offsetX, Math.min(0, w - contentWidth - 2 * baseX) - MARGIN, MARGIN);
        offsetY = Math.clamp(offsetY, Math.min(0, h - contentHeight - 2 * baseY) - MARGIN, MARGIN);
        world.setLayoutX(baseX + offsetX - minX);
        world.setLayoutY(baseY + offsetY - minY);
    }

    void update(List<Achievement> achievements, Long scope) {
        if (!Objects.equals(category, scope)) { offsetX = 0; offsetY = 0; }
        category = scope;
        all = achievements;
        var visible = new LinkedHashMap<Long, Achievement>();
        achievements.stream().filter(a -> scope == null || a.categoryId() == scope)
                .sorted(Comparator.comparingLong(Achievement::id)).forEach(a -> visible.put(a.id(), a));
        parents = links.read();
        var children = new HashMap<Long, List<Long>>();
        var order = new ArrayList<Long>();
        for (long id : visible.keySet()) {
            Long parent = parents.get(id);
            if (visible.containsKey(parent)) children.computeIfAbsent(parent, k -> new ArrayList<>()).add(id);
            else order.add(id);
        }
        for (int i=0; i<order.size(); i++) order.addAll(children.getOrDefault(order.get(i), List.of()));
        var spans = new HashMap<Long,Integer>();
        for (long id : order.reversed()) {
            int rows = children.getOrDefault(id,List.of()).stream().mapToInt(spans::get).sum();
            spans.put(id, Math.max(1, rows));
        }
        points.clear();
        var pinned = links.positions();
        for (long id : visible.keySet()) {
            var pin = pinned.get(id);
            if (pin != null) points.put(id,new Point2D(pin.x(),pin.y()));
        }
        long completed = visible.values().stream().filter(Achievement::completed).count();
        collected.setText(completed + " / " + visible.size());
        collected.setAccessibleText("已解锁 " + completed + " 项，共 " + visible.size() + " 项");
        int rootRow = 0;
        var nextChildX = new HashMap<Long,Double>();
        for (long id : order) {
            Long parent = parents.get(id);
            Point2D anchor = points.get(parent);
            double x, y = 0;
            if (anchor != null && visible.containsKey(parent)) {
                y = anchor.getY()+STEP_Y;
                double left = nextChildX.getOrDefault(parent, anchor.getX()-(spans.get(parent)-1)*STEP_X/2.0);
                x = left+(spans.get(id)-1)*STEP_X/2.0;
                nextChildX.put(parent,left+spans.get(id)*STEP_X);
            } else {
                x = (rootRow+(spans.get(id)-1)/2.0)*STEP_X;
                rootRow += spans.get(id);
            }
            if (!points.containsKey(id)) {
                while (occupied(x,y)) x += STEP_X;
                points.put(id,new Point2D(x,y));
            }
        }
        edges.setManaged(false);
        edges.setMouseTransparent(true);
        world.getChildren().setAll(edges);
        drawEdges();
        minX = points.values().stream().mapToDouble(Point2D::getX).min().orElse(0);
        minY = points.values().stream().mapToDouble(Point2D::getY).min().orElse(0);
        contentWidth = contentHeight = 0;
        for (var entry : points.entrySet()) {
            var p = entry.getValue();
            var node = tile(visible.get(entry.getKey()));
            node.resizeRelocate(p.getX(), p.getY(), WIDTH, HEIGHT);
            world.getChildren().add(node);
            contentWidth = Math.max(contentWidth, p.getX() - minX + WIDTH);
            contentHeight = Math.max(contentHeight, p.getY() - minY + HEIGHT);
        }
        if (visible.isEmpty()) {
            var empty = new Label("此分类还没有成就");
            empty.getStyleClass().add("map-empty");
            empty.resize(140, 32);
            world.getChildren().add(empty);
            contentWidth = 140; contentHeight = 32;
        }
        world.resize(contentWidth, contentHeight);
        position();
    }

    private boolean occupied(double x,double y) {
        return points.values().stream().anyMatch(p -> Math.abs(x-p.getX()) < WIDTH+16 && Math.abs(y-p.getY()) < HEIGHT+16);
    }

    private void drawEdges() {
        edges.getChildren().clear();
        for (var entry : points.entrySet()) {
            Point2D parent = points.get(parents.get(entry.getKey()));
            if (parent == null) continue;
            Point2D child = entry.getValue();
            double dx = child.getX()-parent.getX(), dy = child.getY()-parent.getY();
            boolean horizontal = Math.abs(dx)/WIDTH >= Math.abs(dy)/HEIGHT;
            double nx = horizontal ? Math.signum(dx) : 0, ny = horizontal ? 0 : Math.signum(dy);
            Point2D start = parent.add((1+nx)*WIDTH/2,(1+ny)*HEIGHT/2);
            Point2D end = child.add((1-nx)*WIDTH/2,(1-ny)*HEIGHT/2);
            double bend = Math.max(20, Math.min(100, start.distance(end)/2));
            var curve = new CubicCurve(start.getX(),start.getY(),start.getX()+nx*bend,start.getY()+ny*bend,
                    end.getX()-nx*bend,end.getY()-ny*bend,end.getX(),end.getY());
            curve.getStyleClass().add("map-link");
            var arrow = new Polygon(end.getX(),end.getY(),end.getX()-nx*10+ny*5,end.getY()-ny*10-nx*5,
                    end.getX()-nx*10-ny*5,end.getY()-ny*10+nx*5);
            arrow.setFill(Color.web("#979f97"));
            edges.getChildren().addAll(curve,arrow);
        }
    }

    private StackPane tile(Achievement a) {
        String name = a.concealed() ? "隐藏成就" : a.title();
        String state = a.completed() ? "已解锁" : "未解锁";
        String symbol = AchievementIcon.PRESETS.getOrDefault(a.icon() == null ? "" : a.icon(), "✦");
        var glyph = new Label(symbol);
        glyph.getStyleClass().add("map-symbol");
        var icon = a.concealed() ? lockedIcon()
                : a.icon() != null && a.icon().startsWith("image:") ? IconView.show(a.icon(), 30, glyph) : glyph;
        var iconWell = new StackPane(icon);
        iconWell.setMinSize(36, 36);
        iconWell.setMaxSize(36, 36);
        iconWell.getStyleClass().add("map-icon-well");
        var title = new Label(name);
        title.setMaxWidth(WIDTH - 22);
        title.setAlignment(Pos.CENTER);
        title.getStyleClass().add("map-name");
        var content = new VBox(6, iconWell, title);
        content.setAlignment(Pos.CENTER);
        var status = statusMark(a.completed());
        StackPane.setAlignment(status, Pos.TOP_RIGHT);
        StackPane.setMargin(status, new Insets(8, 8, 0, 0));
        var tile = new StackPane(content, status);
        tile.setManaged(false);
        tile.getStyleClass().add("map-node");
        String text = a.concealed() ? "完成后揭示内容" : a.rarity().displayName() + " · " + state + "\n" + a.description();
        var tip = new Tooltip(name + "\n" + text);
        tip.setMaxWidth(310); tip.setWrapText(true); tip.setShowDelay(Duration.millis(180));
        Tooltip.install(tile, tip);
        tile.setFocusTraversable(true);
        tile.setAccessibleText(name + "，" + state);
        tile.setCursor(Cursor.HAND);
        var original = points.get(a.id());
        var press = new Point2D[1];
        var dragged = new boolean[1];
        tile.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) return;
            press[0] = new Point2D(e.getSceneX(), e.getSceneY());
            dragged[0] = false;
            tile.requestFocus();
            e.consume();
        });
        tile.setOnMouseDragged(e -> {
            if (!e.isPrimaryButtonDown() || press[0] == null) return;
            Point2D delta = new Point2D(e.getSceneX(),e.getSceneY()).subtract(press[0]);
            if (delta.magnitude() >= 5) dragged[0] = true;
            if (dragged[0]) {
                var point = original.add(delta);
                points.put(a.id(),point);
                tile.relocate(point.getX(),point.getY());
                drawEdges();
            }
            e.consume();
        });
        tile.setOnMouseReleased(e -> {
            if (e.getButton() != MouseButton.PRIMARY || press[0] == null) return;
            press[0] = null;
            if (dragged[0]) {
                var point = points.get(a.id());
                links.position(a.id(),new MapLinks.Position(point.getX(),point.getY()));
                // Preserve the world origin when the new bounding box is recentered.
                double oldX = world.getLayoutX(), oldY = world.getLayoutY();
                update(all,category);
                offsetX += oldX-world.getLayoutX();
                offsetY += oldY-world.getLayoutY();
                position();
            } else if (tile.contains(e.getX(),e.getY())) open.accept(a);
            e.consume();
        });
        tile.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ENTER) open.accept(a); });
        tile.setOnContextMenuRequested(e -> {
            var select = new Menu("设置前序");
            for (Achievement other : all) {
                if (a.id() == other.id()) continue;
                var item = new MenuItem((other.concealed() ? "隐藏成就" : other.title()) + "  #" + other.id());
                item.setOnAction(event -> change(a.id(), other.id()));
                select.getItems().add(item);
            }
            var clear = new MenuItem("移除前序");
            clear.setOnAction(event -> change(a.id(), null));
            var reset = new MenuItem("恢复自动排列");
            reset.setDisable(!links.positions().containsKey(a.id()));
            reset.setOnAction(event -> { links.position(a.id(),null); update(all,category); });
            new ContextMenu(select, clear, reset).show(tile, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        return tile;
    }

    private static StackPane statusMark(boolean completed) {
        var circle = new Circle(8);
        circle.getStyleClass().add(completed ? "map-state-complete" : "map-state-open");
        var mark = new StackPane(circle);
        mark.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        mark.setMouseTransparent(true);
        if (completed) {
            var check = new Polyline(0, 4, 3, 7, 9, 0);
            check.getStyleClass().add("map-state-check");
            mark.getChildren().add(check);
        }
        return mark;
    }

    private static Shape lockedIcon() {
        var lock = new Path(new MoveTo(0, 7), new HLineTo(14), new VLineTo(17),
                new HLineTo(0), new ClosePath(), new MoveTo(3, 7),
                new VLineTo(4), new QuadCurveTo(3, 0, 7, 0),
                new QuadCurveTo(11, 0, 11, 4), new VLineTo(7));
        lock.getStyleClass().add("map-lock");
        return lock;
    }

    private void change(long child, Long parent) {
        try {
            links.set(child, parent);
            update(all, category);
        } catch (RuntimeException ex) {
            var alert = new Alert(Alert.AlertType.WARNING, ex.getMessage(), ButtonType.OK);
            alert.initOwner(getScene().getWindow());
            alert.setHeaderText("无法保存前序关系");
            alert.showAndWait();
        }
    }
}

package dev.achievement.app.ui;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.SnapshotParameters;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.shape.Rectangle;
import javafx.scene.paint.Color;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

final class BottomNav extends StackPane {
    private final Map<AppPage, ToggleButton> buttons = new EnumMap<>(AppPage.class);
    private final StackPane backdrop;
    private final Region tint = new Region();
    private final ImageView frost = new ImageView();
    private final Rectangle mask = new Rectangle();
    private WritableImage sample;
    private WritableImage refracted;
    private int[] backdropPixels;
    private int[] glassPixels;
    private int[] refractionMap;
    private boolean captureQueued;
    private final Region lens = new Region();
    private final HBox row = new HBox();
    private final Timeline motion = new Timeline();
    private final Consumer<AppPage> onSelect;
    private AppPage selected = AppPage.HOME;
    private double pressX;
    private boolean dragging;
    private double slotWidth;

    BottomNav(StackPane backdrop, Consumer<AppPage> onSelect) {
        this.backdrop = backdrop;
        this.onSelect = onSelect;
        getStyleClass().add("nav-bar");
        setMaxSize(366, 60);
        setMinHeight(60);
        lens.getStyleClass().add("nav-lens");
        lens.setMouseTransparent(true);
        lens.setManaged(false);
        frost.setEffect(new GaussianBlur(6));
        frost.setMouseTransparent(true);
        frost.setManaged(false);
        mask.setArcWidth(60);
        mask.setArcHeight(60);
        StackPane glass = new StackPane(frost);
        glass.setManaged(false);
        glass.setMouseTransparent(true);
        glass.setClip(mask);
        tint.getStyleClass().add("glass-tint");
        tint.setManaged(false);
        tint.setMouseTransparent(true);
        widthProperty().addListener(obs -> refreshGlass());
        heightProperty().addListener(obs -> refreshGlass());
        mask.widthProperty().bind(widthProperty());
        mask.heightProperty().bind(heightProperty());

        getChildren().addAll(glass, tint, lens, row);
        ToggleGroup group = new ToggleGroup();
        for (AppPage page : AppPage.values()) {
            ToggleButton button = new ToggleButton();
            button.setAccessibleText(page.label());
            button.setToggleGroup(group);
            button.getStyleClass().add("nav-item");
            button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            Label label = new Label(page.label());
            label.getStyleClass().add("nav-label");
            VBox graphic = new VBox(1, NavIcons.icon(page), label);
            graphic.setAlignment(Pos.CENTER);
            button.setGraphic(graphic);
            button.setMinWidth(0);
            button.setPrefWidth(0);
            button.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            HBox.setHgrow(button, Priority.ALWAYS);
            button.setOnAction(event -> onSelect.accept(page));
            buttons.put(page, button);
            row.getChildren().add(button);
        }
        buttons.get(selected).setSelected(true);
        addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                pressX = event.getSceneX();
                dragging = false;
            }
        });
        addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            if (!event.isPrimaryButtonDown() || slotWidth == 0) return;
            if (!dragging && Math.abs(event.getSceneX() - pressX) < 4) return;
            dragging = true;
            motion.stop();
            double x = row.sceneToLocal(event.getSceneX(), event.getSceneY()).getX();
            lens.setTranslateX(Math.clamp(x - slotWidth / 2, 0, row.getWidth() - slotWidth));
            lens.setScaleX(1.06);
            event.consume();
        });
        addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            if (!dragging || event.getButton() != MouseButton.PRIMARY) return;
            dragging = false;
            buttons.values().forEach(ToggleButton::disarm);
            double x = row.sceneToLocal(event.getSceneX(), event.getSceneY()).getX();
            int index = Math.clamp((int) (x / slotWidth), 0, buttons.size() - 1);
            onSelect.accept(AppPage.values()[index]);
            event.consume();
        });
    }

    // Sample only the small strip underneath the bar when the page or scroll position changes.
    void refreshGlass() {
        if (captureQueued) return;
        captureQueued = true;
        Platform.runLater(() -> {
            captureQueued = false;
            int width = (int) Math.ceil(getWidth());
            int height = (int) Math.ceil(getHeight());
            if (getScene() == null || width < 1 || height < 1) return;
            backdrop.applyCss();
            backdrop.layout();
            Bounds area = backdrop.sceneToLocal(localToScene(getLayoutBounds()));
            SnapshotParameters params = new SnapshotParameters();
            params.setFill(Color.WHITE);
            params.setViewport(new Rectangle2D(area.getMinX(), area.getMinY(), width, height));
            if (sample == null || sample.getWidth() != width || sample.getHeight() != height) {
                sample = new WritableImage(width, height);
                refracted = new WritableImage(width, height);
                backdropPixels = new int[width * height];
                glassPixels = new int[width * height];
                refractionMap = refractionMap(width, height);
            }
            backdrop.snapshot(params, sample);
            var format = PixelFormat.getIntArgbPreInstance();
            sample.getPixelReader().getPixels(0, 0, width, height, format, backdropPixels, 0, width);
            for (int i = 0; i < glassPixels.length; i++) {
                glassPixels[i] = backdropPixels[refractionMap[i]];
            }
            refracted.getPixelWriter().setPixels(0, 0, width, height, format, glassPixels, 0, width);
            frost.setImage(refracted);
        });
    }

    // Bend the sampled pixels near the curved rim. The capsule center is left nearly flat.
    private static int[] refractionMap(int width, int height) {
        int[] map = new int[width * height];
        double radius = height / 2.0;
        double midY = (height - 1) / 2.0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double cx = Math.clamp(x, radius, Math.max(radius, width - radius - 1));
                double dx = x - cx;
                double dy = y - midY;
                double edge = Math.hypot(dx, dy) / radius;
                double bend = 0.24 * Math.pow(Math.clamp(edge, 0, 1), 4);
                int sx = (int) Math.clamp(Math.round(x - dx * bend), 0, width - 1);
                int sy = (int) Math.clamp(Math.round(y - dy * bend), 0, height - 1);
                map[y * width + x] = sy * width + sx;
            }
        }
        return map;
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        tint.resizeRelocate(0, 0, getWidth(), getHeight());
        double width = row.getWidth() / buttons.size();
        lens.resizeRelocate(row.getLayoutX(), row.getLayoutY(), width, row.getHeight());
        if (width != slotWidth) {
            slotWidth = width;
            motion.stop();
            lens.setScaleX(1);
            lens.setTranslateX(selected.ordinal() * width);
        }
    }

    void setSelected(AppPage page) {
        selected = page;
        buttons.get(page).setSelected(true);
        double target = page.ordinal() * slotWidth;
        double delta = target - lens.getTranslateX();
        motion.stop();
        if (slotWidth == 0 || Math.abs(delta) < 0.5) {
            lens.setTranslateX(target);
            lens.setScaleX(1);
            return;
        }
        motion.getKeyFrames().setAll(
                new KeyFrame(Duration.millis(100),
                        new KeyValue(lens.scaleXProperty(), 1.08, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(210),
                        new KeyValue(lens.translateXProperty(), target + Math.signum(delta) * 2, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(300),
                        new KeyValue(lens.translateXProperty(), target, Interpolator.EASE_BOTH),
                        new KeyValue(lens.scaleXProperty(), 1, Interpolator.EASE_BOTH)));
        motion.playFromStart();
    }
}

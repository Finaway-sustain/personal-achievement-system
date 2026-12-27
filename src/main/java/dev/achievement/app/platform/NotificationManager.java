package dev.achievement.app.platform;

import com.sun.jna.platform.win32.WinDef;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.media.AudioClip;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

/**
 * Owns one pre-warmed, passive Stage and turns queued unlock requests into
 * rarity-specific notification animations.
 */
public final class NotificationManager {
    private static final Duration PUMP_INTERVAL = Duration.millis(160);
    private static final long DISPLAY_MILLIS = 5_000L;
    private static final double SCREEN_MARGIN = 18.0;

    private final Stage stage;
    private final Scene scene;
    private final DoubleProperty animatedStageX = new SimpleDoubleProperty();
    private final Deque<NotificationTicket> queue = new ArrayDeque<>();
    private final Map<NotificationRarity, AudioClip> clips = new EnumMap<>(NotificationRarity.class);
    private final Timeline pump;

    private NotificationTicket current;
    private UnlockCard currentView;
    private Timeline entryTimeline;
    private Timeline glowTimeline;
    private Timeline shimmerTimeline;
    private Timeline exitTimeline;
    private PauseTransition holdTransition;
    private boolean soundEnabled = true;
    private int soundVolume = dev.achievement.app.DesktopSettings.DEFAULT_SOUND_VOLUME;
    private boolean suppressionLogged;
    private boolean shuttingDown;
    private boolean nativeVisible = true;
    private int shownSequence;
    private WinDef.HWND notificationWindow;

    public record NotificationTicket(
            NotificationSpec spec,
            CompletableFuture<Void> shown,
            CompletableFuture<Void> completed
    ) {
    }

    /**
     * targetX/startX are in screen coordinates. Edge notifications start
     * completely outside the selected screen edge, then slide to targetX.
     */
    private record Placement(boolean edge, double startX, double targetX, double targetY) {
    }

    public NotificationManager() {
        loadSounds();

        stage = new Stage(StageStyle.TRANSPARENT);
        stage.setTitle("Achievement Unlock");
        stage.setAlwaysOnTop(true);
        stage.setResizable(false);
        stage.setOpacity(0.0);
        stage.setX(-30_000);
        stage.setY(-30_000);
        // Window.xProperty() is read-only. A tiny writable proxy lets a
        // Timeline move the native window for the side-entry slide.
        animatedStageX.addListener((observable, oldValue, newValue) ->
                stage.setX(newValue.doubleValue()));

        StackPane initialRoot = new StackPane();
        initialRoot.setStyle("-fx-background-color: transparent;");
        scene = new Scene(initialRoot, 1, 1, Color.TRANSPARENT);
        stage.setScene(scene);

        prewarm();

        pump = new Timeline(new KeyFrame(PUMP_INTERVAL, event -> tryShowNext()));
        pump.setCycleCount(Animation.INDEFINITE);
        pump.play();
    }

    private void loadSounds() {
        for (NotificationRarity rarity : NotificationRarity.values()) {
            URL resource = getClass().getResource("/sounds/" + rarity.soundResource());
            if (resource == null) {
                PlatformLog.log("AUDIO_MISSING " + rarity + " " + rarity.soundResource());
                continue;
            }
            try {
                AudioClip clip = new AudioClip(resource.toExternalForm());
                clips.put(rarity, clip);
                PlatformLog.log("AUDIO_LOADED " + rarity + " " + resource);
            } catch (Throwable error) {
                PlatformLog.log("AUDIO_LOAD_FAILED " + rarity + " " + error);
            }
        }
    }

    private void prewarm() {
        Win32Support.WindowEntry previous = Win32Support.foreground();
        PlatformLog.log("PREWARM foregroundBefore=" + (previous == null ? "<none>" : previous.describe()));
        stage.setWidth(1);
        stage.setHeight(1);
        stage.setX(-30_000);
        stage.setY(-30_000);
        stage.show();
        PlatformLog.log("PREWARM_AFTER_FIRST_SHOW foreground=" + Win32Support.foregroundDescription());
        notificationWindow = Win32Support.findOwnWindow("Achievement Unlock");
        int style = Win32Support.applyPassiveNotificationStyle(notificationWindow);
        PlatformLog.log(String.format(Locale.ROOT, "PREWARM_STYLE applied=0x%08X stageFocused=%s hwnd=0x%X",
                style, stage.isFocused(), Win32Support.handleValue(notificationWindow)));
        boolean restored = previous != null && Win32Support.restoreForeground(previous.hwnd());
        PlatformLog.log("PREWARM_FOCUS_RESTORE requested=" + (previous != null)
                + " success=" + restored
                + " foreground=" + Win32Support.foregroundDescription());
        Win32Support.removeFromTaskbar(notificationWindow);
        stage.setWidth(UnlockCard.STAGE_WIDTH);
        stage.setHeight(UnlockCard.STAGE_HEIGHT);
        stage.setX(-30_000);
        stage.setY(-30_000);
        stage.setOpacity(0.0);
        nativeVisible = true;
        PlatformLog.log("PREWARM_IDLE foreground=" + Win32Support.foregroundDescription()
                + " stageShowing=" + stage.isShowing() + " stageFocused=" + stage.isFocused());
        // Keep the native window and its passive styles, but hide it while no
        // notification is showing. An off-screen visible JavaFX window can be
        // selected as the foreground window when the main window hides (or
        // when the previous foreground app closes), leaving focus invisible.
        nativeHideIdle();
    }

    private void ensureNativeVisible() {
        if (!nativeVisible) {
            Win32Support.showWindowNoActivate(notificationWindow);
            nativeVisible = true;
            PlatformLog.log("NOTIFICATION_WINDOW_SHOWN_NO_ACTIVATE");
        }
    }

    private void nativeHideIdle() {
        if (!nativeVisible) {
            return;
        }
        stage.setOpacity(0.0);
        animatedStageX.set(-30_000);
        stage.setY(-30_000);
        Win32Support.hideWindow(notificationWindow);
        nativeVisible = false;
        PlatformLog.log("NOTIFICATION_HOST_HIDDEN");
    }

    public NotificationTicket enqueue(NotificationSpec spec) {
        NotificationTicket ticket = new NotificationTicket(
                spec,
                new CompletableFuture<>(),
                new CompletableFuture<>()
        );
        if (Platform.isFxApplicationThread()) {
            queue.addLast(ticket);
            PlatformLog.log("REQUEST rarity=" + spec.rarity() + " position=" + spec.position()
                    + " title='" + spec.title() + "' queued=" + queue.size());
            tryShowNext();
        } else {
            Platform.runLater(() -> {
                queue.addLast(ticket);
                PlatformLog.log("REQUEST rarity=" + spec.rarity() + " position=" + spec.position()
                        + " title='" + spec.title() + "' queued=" + queue.size());
                tryShowNext();
            });
        }
        return ticket;
    }

    private void tryShowNext() {
        if (shuttingDown || current != null || queue.isEmpty()) {
            return;
        }
        if (Win32Support.shouldSuppressNotifications()) {
            if (!suppressionLogged) {
                suppressionLogged = true;
                PlatformLog.log("SUPPRESSED pending=" + queue.size() + " reason="
                        + Win32Support.suppressionReason());
            }
            return;
        }
        suppressionLogged = false;
        show(queue.pollFirst());
    }

    private void show(NotificationTicket ticket) {
        if (ticket == null) {
            return;
        }
        NotificationSpec spec = ticket.spec();
        UnlockCard view = new UnlockCard(spec);
        current = ticket;
        currentView = view;
        shownSequence++;

        scene.setRoot(view.root());
        stage.setWidth(UnlockCard.STAGE_WIDTH);
        stage.setHeight(UnlockCard.STAGE_HEIGHT);
        Placement placement = computePlacement(spec.position());
        animatedStageX.set(placement.startX());
        stage.setY(placement.targetY());

        String foregroundBefore = Win32Support.foregroundDescription();
        int styleBeforeShow = Win32Support.extendedStyle(notificationWindow);
        long hwndBeforeShow = Win32Support.handleValue(notificationWindow);
        // The JavaFX Stage stays showing for its lifetime, but its native
        // window may be hidden while the host lives in the tray. Show it
        // without activation before revealing the card.
        ensureNativeVisible();
        stage.setOpacity(1.0);

        long hwndAfterShow = Win32Support.handleValue(notificationWindow);
        int styleAfterShow = Win32Support.extendedStyle(notificationWindow);
        String foregroundAfter = Win32Support.foregroundDescription();
        PlatformLog.log(String.format(Locale.ROOT,
                "SHOW #%d rarity=%s position=%s title='%s' startX=%.0f targetX=%.0f y=%.0f "
                        + "size=%.0fx%.0f edge=%s hwnd=0x%X->0x%X exStyle=0x%08X->0x%08X "
                        + "foregroundBefore=[%s] foregroundAfterShow=[%s]",
                shownSequence, spec.rarity(), spec.position(), spec.title(),
                placement.startX(), placement.targetX(), placement.targetY(),
                UnlockCard.STAGE_WIDTH, UnlockCard.STAGE_HEIGHT, placement.edge(),
                hwndBeforeShow, hwndAfterShow, styleBeforeShow, styleAfterShow,
                foregroundBefore, foregroundAfter));

        startAnimations(view, spec, placement);
        playSound(spec.rarity());
        ticket.shown().complete(null);

        PauseTransition focusCheck = new PauseTransition(Duration.millis(380));
        focusCheck.setOnFinished(event -> {
            if (current == ticket) {
                PlatformLog.log("FOCUS_AFTER_380MS #" + shownSequence
                        + " stageFocusedProperty=" + stage.isFocused()
                        + " (informational; Win32 foreground is authoritative)"
                        + " foreground=[" + Win32Support.foregroundDescription() + "]");
            }
        });
        focusCheck.play();
    }

    private Placement computePlacement(NotificationPosition position) {
        Rectangle2D visual = Screen.getPrimary().getVisualBounds();
        double width = UnlockCard.STAGE_WIDTH;
        double height = UnlockCard.STAGE_HEIGHT;
        double targetX;
        double targetY;
        boolean edge = true;
        switch (position) {
            case TOP_LEFT -> {
                targetX = visual.getMinX() + SCREEN_MARGIN;
                targetY = visual.getMinY() + SCREEN_MARGIN;
            }
            case TOP_RIGHT -> {
                targetX = visual.getMaxX() - width - SCREEN_MARGIN;
                targetY = visual.getMinY() + SCREEN_MARGIN;
            }
            case BOTTOM_LEFT -> {
                targetX = visual.getMinX() + SCREEN_MARGIN;
                targetY = visual.getMaxY() - height - SCREEN_MARGIN;
            }
            case BOTTOM_RIGHT -> {
                targetX = visual.getMaxX() - width - SCREEN_MARGIN;
                targetY = visual.getMaxY() - height - SCREEN_MARGIN;
            }
            case CENTER -> {
                targetX = visual.getMinX() + (visual.getWidth() - width) / 2.0;
                targetY = visual.getMinY() + (visual.getHeight() - height) / 2.0;
                edge = false;
            }
            default -> throw new IllegalStateException("Unknown position " + position);
        }

        double startX = switch (position) {
            case TOP_LEFT, BOTTOM_LEFT -> visual.getMinX() - width;
            case TOP_RIGHT, BOTTOM_RIGHT -> visual.getMaxX();
            case CENTER -> targetX;
        };
        return new Placement(edge, startX, targetX, targetY);
    }

    private void startAnimations(UnlockCard view, NotificationSpec spec, Placement placement) {
        NotificationRarity rarity = spec.rarity();
        Parent root = view.root();
        StackPane card = view.card();
        boolean ornate = rarity.ornate();
        List<KeyFrame> frames = new ArrayList<>();

        root.setTranslateY(0.0);
        if (placement.edge()) {
            // The whole native notification window starts outside the screen
            // edge. Moving the Stage (not just the card inside the Stage) makes
            // the notification genuinely slide in from the side.
            root.setOpacity(1.0);
            double startScale = ornate ? 0.94 : 1.0;
            card.setScaleX(startScale);
            card.setScaleY(startScale);

            frames.add(new KeyFrame(Duration.ZERO,
                    new KeyValue(animatedStageX, placement.startX()),
                    new KeyValue(card.scaleXProperty(), startScale),
                    new KeyValue(card.scaleYProperty(), startScale)));

            if (ornate) {
                frames.add(new KeyFrame(Duration.millis(520),
                        new KeyValue(animatedStageX, placement.targetX(), Interpolator.EASE_OUT),
                        new KeyValue(card.scaleXProperty(), 1.035, Interpolator.EASE_OUT),
                        new KeyValue(card.scaleYProperty(), 1.035, Interpolator.EASE_OUT)));
                frames.add(new KeyFrame(Duration.millis(700),
                        new KeyValue(card.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(card.scaleYProperty(), 1.0, Interpolator.EASE_BOTH)));
            } else {
                frames.add(new KeyFrame(Duration.millis(420),
                        new KeyValue(animatedStageX, placement.targetX(), Interpolator.EASE_OUT)));
            }
        } else {
            // The center has no screen edge to enter from, so use the previous
            // scale/fade presentation. Rare keeps the old "legendary" motion.
            root.setOpacity(0.0);
            double startScale = ornate ? 0.80 : 0.96;
            card.setScaleX(startScale);
            card.setScaleY(startScale);

            frames.add(new KeyFrame(Duration.ZERO,
                    new KeyValue(root.opacityProperty(), 0.0),
                    new KeyValue(card.scaleXProperty(), startScale),
                    new KeyValue(card.scaleYProperty(), startScale)));
            if (ornate) {
                frames.add(new KeyFrame(Duration.millis(190),
                        new KeyValue(root.opacityProperty(), 1.0, Interpolator.EASE_OUT)));
                frames.add(new KeyFrame(Duration.millis(310),
                        new KeyValue(card.scaleXProperty(), 1.07, Interpolator.EASE_OUT),
                        new KeyValue(card.scaleYProperty(), 1.07, Interpolator.EASE_OUT)));
                frames.add(new KeyFrame(Duration.millis(520),
                        new KeyValue(card.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(card.scaleYProperty(), 1.0, Interpolator.EASE_BOTH)));
            } else {
                frames.add(new KeyFrame(Duration.millis(160),
                        new KeyValue(root.opacityProperty(), 1.0, Interpolator.EASE_OUT)));
                frames.add(new KeyFrame(Duration.millis(260),
                        new KeyValue(card.scaleXProperty(), 1.0, Interpolator.EASE_BOTH),
                        new KeyValue(card.scaleYProperty(), 1.0, Interpolator.EASE_BOTH)));
            }
        }

        entryTimeline = new Timeline(frames.toArray(KeyFrame[]::new));
        entryTimeline.play();

        if (ornate) {
            double base = rarity.shadowRadius();
            glowTimeline = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(view.shadow().radiusProperty(), base)),
                    new KeyFrame(Duration.millis(560),
                            new KeyValue(view.shadow().radiusProperty(), base * 1.35, Interpolator.EASE_BOTH)),
                    new KeyFrame(Duration.millis(1_120),
                            new KeyValue(view.shadow().radiusProperty(), base, Interpolator.EASE_BOTH))
            );
            glowTimeline.setCycleCount(Animation.INDEFINITE);
            glowTimeline.play();
        }

        if (view.shimmer() != null) {
            view.shimmer().setTranslateX(-200.0);
            shimmerTimeline = new Timeline(
                    new KeyFrame(Duration.ZERO,
                            new KeyValue(view.shimmer().translateXProperty(), -200.0)),
                    new KeyFrame(Duration.millis(1_250),
                            new KeyValue(view.shimmer().translateXProperty(), 720.0, Interpolator.EASE_BOTH))
            );
            shimmerTimeline.setDelay(Duration.millis(120));
            shimmerTimeline.play();
        }

        holdTransition = new PauseTransition(Duration.millis(DISPLAY_MILLIS));
        holdTransition.setOnFinished(event -> beginExit(view));
        holdTransition.play();
    }

    private void beginExit(UnlockCard view) {
        if (current == null || currentView != view) {
            return;
        }
        stop(glowTimeline);
        stop(shimmerTimeline);
        stop(entryTimeline);

        Parent root = view.root();
        exitTimeline = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(root.opacityProperty(), 1.0)),
                new KeyFrame(Duration.millis(190),
                        new KeyValue(root.opacityProperty(), 0.0, Interpolator.EASE_IN))
        );
        exitTimeline.setOnFinished(event -> finishCurrent());
        exitTimeline.play();
    }

    private void finishCurrent() {
        NotificationTicket ticket = current;
        current = null;
        currentView = null;
        // Keep the native window alive for the next notification. Hiding and
        // showing the Stage would create a fresh HWND without the passive
        // styles and would steal focus again.
        stage.setOpacity(0.0);
        animatedStageX.set(-30_000);
        stage.setY(-30_000);
        if (ticket != null) {
            PlatformLog.log("HIDE #" + shownSequence + " title='" + ticket.spec().title()
                    + "' foreground=[" + Win32Support.foregroundDescription() + "]");
            ticket.completed().complete(null);
        }
        nativeHideIdle();
        Platform.runLater(this::tryShowNext);
    }

    private void playSound(NotificationRarity rarity) {
        if (!soundEnabled) {
            PlatformLog.log("AUDIO_SKIPPED " + rarity + " (disabled)");
            return;
        }
        if (soundVolume == 0) {
            PlatformLog.log("AUDIO_SKIPPED " + rarity + " (zero volume)");
            return;
        }
        AudioClip clip = clips.get(rarity);
        if (clip == null) {
            PlatformLog.log("AUDIO_SKIPPED " + rarity + " (missing)");
            return;
        }
        try {
            clip.play(soundVolume / 100.0);
            PlatformLog.log("AUDIO_PLAY " + rarity + " " + rarity.soundResource() + " volume=" + soundVolume);
        } catch (Throwable error) {
            PlatformLog.log("AUDIO_PLAY_FAILED " + rarity + " " + error);
        }
    }

    private static void stop(Animation animation) {
        if (animation != null) {
            animation.stop();
        }
    }

    public void setSoundEnabled(boolean soundEnabled) {
        this.soundEnabled = soundEnabled;
    }

    public void setSoundVolume(int soundVolume) {
        this.soundVolume = soundVolume;
    }

    public void shutdown() {
        shuttingDown = true;
        stop(pump);
        stop(entryTimeline);
        stop(glowTimeline);
        stop(shimmerTimeline);
        stop(exitTimeline);
        if (holdTransition != null) {
            holdTransition.stop();
        }
        if (current != null) {
            current.completed().complete(null);
            current = null;
        }
        queue.clear();
        stage.hide();
    }
}

package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.DataAccessException;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.platform.NotificationManager;
import dev.achievement.app.platform.NotificationSpec;
import dev.achievement.app.platform.PlatformLog;
import dev.achievement.app.platform.ShowRequestServer;
import dev.achievement.app.platform.SingleInstanceGuard;
import dev.achievement.app.platform.TrayService;
import dev.achievement.app.platform.Win32Support;
import dev.achievement.app.service.AchievementService;
import dev.achievement.app.service.BackupService;
import dev.achievement.app.service.CategoryService;
import dev.achievement.app.service.HotkeyBindingService;
import dev.achievement.app.ui.MainView;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;
import javax.imageio.ImageIO;

public final class MainApp extends Application {
    private static final String CSS = "/dev/achievement/app/ui.css";

    private static SingleInstanceGuard instanceGuard;
    private Path databasePath;
    private Database database;
    private Stage stage;
    private AchievementController controller;
    private NotificationManager notificationManager;
    private TrayService trayService;
    private ShowRequestServer showRequestServer;
    private Timeline dateConditionTimeline;
    private boolean platformEnabled;
    private final DesktopSettings preferences = new DesktopSettings(AppPaths.appDataDirectory(), enabled -> {
        if (notificationManager != null) notificationManager.setSoundEnabled(enabled);
    });
    private boolean restart;
    private boolean exiting;
    private boolean stopped;

    public static void main(String[] args) {
        if (!isScreenshotInvocation(args)) {
            try {
                instanceGuard = SingleInstanceGuard.tryAcquire(AppPaths.instanceLockPath());
                if (instanceGuard != null) {
                    PlatformLog.log("SINGLE_INSTANCE_PRIMARY lock=" + AppPaths.instanceLockPath());
                } else {
                    boolean signaled = ShowRequestServer.signalShow(AppPaths.instancePortPath());
                    PlatformLog.log("SINGLE_INSTANCE_SECONDARY signaled=" + signaled);
                    System.exit(0);
                }
            } catch (IOException error) {
                PlatformLog.log("SINGLE_INSTANCE_LOCK_FAILED " + error);
            }
        }
        launch(args);
    }

    private static boolean isScreenshotInvocation(String[] args) {
        String environment = System.getenv("ACHIEVEMENT_SCREENSHOT");
        if (environment != null && !environment.isBlank()) {
            return true;
        }
        String property = System.getProperty("achievement.screenshot");
        if (property != null && !property.isBlank()) {
            return true;
        }
        for (String arg : args) {
            if (arg.startsWith("--screenshot=")) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        databasePath = AppPaths.databasePath(getParameters().getNamed().get("db"));
        platformEnabled = screenshotPath() == null;
        try {
            if (BackupService.applyPendingRestore(databasePath)) {
                PlatformLog.log("PENDING_RESTORE_APPLIED path=" + databasePath);
            }
            database = Database.open(databasePath);
        } catch (RuntimeException error) {
            showStartupError(stage, error);
            return;
        }
        System.out.println("Personal Achievement System database: " + databasePath);

        Clock clock = Clock.systemDefaultZone();
        CategoryRepository categoryRepository = new CategoryRepository(database);
        AchievementRepository achievementRepository = new AchievementRepository(database);
        HotkeyRepository hotkeyRepository = new HotkeyRepository(database);
        ConditionRepository conditionRepository = new ConditionRepository(database);
        CategoryService categoryService =
                new CategoryService(database, categoryRepository, achievementRepository, clock);
        AchievementService achievementService = new AchievementService(
                database, achievementRepository, categoryRepository, conditionRepository, clock);
        HotkeyBindingService hotkeyBindingService =
                new HotkeyBindingService(hotkeyRepository, achievementRepository, clock);
        controller = new AchievementController(achievementService, hotkeyBindingService);
        BackupService backupService = new BackupService(database);

        MainView view = new MainView(
                stage, categoryService, controller, databasePath.toString(),
                backupService, new dev.achievement.app.data.MapLinks(database), preferences, () -> { restart = true; requestExit(); }, this::requestExit);
        Scene scene = new Scene(view, 569, 830);
        scene.getStylesheets().add(MainApp.class.getResource(CSS).toExternalForm());
        stage.setTitle("个人成就系统");
        loadIcons(stage);
        stage.setScene(scene);
        stage.setResizable(false);
        stage.centerOnScreen();

        stage.setOnCloseRequest(event -> {
            if (exiting) {
                return;
            }
            event.consume();
            if (platformEnabled && trayService != null) {
                boolean focusHandedOff = Win32Support.focusNextWindowOutsideProcess();
                stage.hide();
                PlatformLog.log("MAIN_WINDOW_HIDDEN_TO_TRAY focusHandedOff=" + focusHandedOff);
            } else {
                requestExit();
            }
        });
        stage.show();

        if (platformEnabled) {
            initializePlatform(view);
            view.startUpdateChecks();
        }

        String screenshot = screenshotPath();
        if (screenshot != null) {
            String page = getParameters().getNamed().getOrDefault("page", "");
            if ("settings".equals(page)) view.showSettings();
            if ("library".equals(page)) view.showLibrary();
            takeScreenshotAndExit(scene, Path.of(screenshot).toAbsolutePath());
        }
    }

    private void initializePlatform(MainView view) {
        Platform.setImplicitExit(false);

        notificationManager = new NotificationManager();
        notificationManager.setSoundEnabled(preferences.soundEnabled());
        notificationManager.setSoundVolume(preferences.soundVolume());
        preferences.onSoundVolumeChanged(notificationManager::setSoundVolume);
        controller.setNotificationSink(spec -> notificationManager.enqueue(new NotificationSpec(
                spec.rarity(), preferences.notificationPosition(), spec.title(), spec.description())));

        trayService = TrayService.install(this::showMainWindow, () -> createAchievementFromTray(view), this::requestExit);
        controller.startHotkeys();

        try {
            showRequestServer = ShowRequestServer.start(
                    AppPaths.instancePortPath(),
                    () -> Platform.runLater(this::showMainWindow)
            );
        } catch (IOException error) {
            PlatformLog.log("SINGLE_INSTANCE_SHOW_SERVER_FAILED " + error);
        }
        PlatformLog.log("PLATFORM_READY tray=" + (trayService != null)
                + " hotkeys=true notification=true");
        startDateConditionWatcher();
    }

    private void startDateConditionWatcher() {
        processDueDateConditions();
        scheduleNextMinute();
    }

    private void scheduleNextMinute() {
        long delay = 60_000 - Math.floorMod(System.currentTimeMillis(), 60_000);
        dateConditionTimeline = new Timeline(new KeyFrame(Duration.millis(delay), event -> {
            processDueDateConditions();
            if (!exiting) scheduleNextMinute();
        }));
        dateConditionTimeline.play();
    }

    private void processDueDateConditions() {
        if (exiting || controller == null) {
            return;
        }
        try {
            dev.achievement.app.ui.DateCountdown.refresh();
            int count = controller.processDueDateConditions();
            if (count > 0) {
                PlatformLog.log("DATE_CONDITIONS_COMPLETED count=" + count);
            }
        } catch (RuntimeException error) {
            PlatformLog.log("DATE_CONDITION_CHECK_FAILED " + error);
        }
    }

    private void showMainWindow() {
        if (exiting || stage == null) {
            return;
        }
        if (!stage.isShowing()) {
            stage.show();
        }
        dev.achievement.app.ui.DateCountdown.refresh();
        stage.setIconified(false);
        stage.toFront();
        stage.requestFocus();
        Platform.runLater(this::requestNativeForeground);
    }

    private void createAchievementFromTray(MainView view) {
        if (exiting) return;
        showMainWindow();
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage dialog && dialog.getOwner() == stage
                    && dialog.getModality() != Modality.NONE) {
                dialog.toFront();
                dialog.requestFocus();
                return;
            }
        }
        view.createAchievement();
    }

    private void requestNativeForeground() {
        if (exiting || stage == null) {
            return;
        }
        var hwnd = Win32Support.findOwnWindow(stage.getTitle());
        if (hwnd != null) {
            Win32Support.requestForeground(hwnd);
        }
    }

    private void requestExit() {
        if (exiting) {
            return;
        }
        exiting = true;
        Platform.runLater(Platform::exit);
    }

    private void loadIcons(Stage stage) {
        for (int size : new int[]{16, 32, 48, 64, 128, 256}) {
            var stream = MainApp.class.getResourceAsStream(
                    "/dev/achievement/app/app-icon-" + size + ".png");
            if (stream != null) {
                stage.getIcons().add(new Image(stream));
            }
        }
    }

    private String screenshotPath() {
        String named = getParameters().getNamed().get("screenshot");
        if (named != null && !named.isBlank()) {
            return named;
        }
        String environment = System.getenv("ACHIEVEMENT_SCREENSHOT");
        if (environment != null && !environment.isBlank()) {
            return environment;
        }
        String property = System.getProperty("achievement.screenshot");
        return property == null || property.isBlank() ? null : property;
    }

    private void takeScreenshotAndExit(Scene scene, Path target) {
        PauseTransition pause = new PauseTransition(Duration.millis(900));
        pause.setOnFinished(event -> {
            try {
                scene.getRoot().applyCss();
                scene.getRoot().layout();
                WritableImage image = scene.getRoot().snapshot(null, null);
                int width = (int) Math.round(image.getWidth());
                int height = (int) Math.round(image.getHeight());
                BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                PixelReader reader = image.getPixelReader();
                int[] pixels = new int[width * height];
                reader.getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
                buffered.setRGB(0, 0, width, height, pixels, 0, width);
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                ImageIO.write(buffered, "png", target.toFile());
                System.out.println("Screenshot: " + target);
            } catch (IOException error) {
                System.err.println("Screenshot failed: " + error);
            } finally {
                requestExit();
            }
        });
        pause.play();
    }

    private void showStartupError(Stage stage, RuntimeException error) {
        if (platformEnabled) {
            Platform.setImplicitExit(false);
        }
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle("无法启动个人成就系统");
        alert.setHeaderText("无法打开本地数据文件");
        alert.setContentText(error.getMessage() == null ? "请检查数据目录权限。" : error.getMessage());
        alert.showAndWait();
        requestExit();
    }

    @Override
    public void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        PlatformLog.log("APP_STOP");
        if (dateConditionTimeline != null) {
            dateConditionTimeline.stop();
            dateConditionTimeline = null;
        }
        if (controller != null) {
            try {
                controller.close();
            } catch (RuntimeException error) {
                PlatformLog.log("CONTROLLER_CLOSE_FAILED " + error);
            }
        }
        if (notificationManager != null) {
            try {
                notificationManager.shutdown();
            } catch (RuntimeException error) {
                PlatformLog.log("NOTIFICATION_SHUTDOWN_FAILED " + error);
            }
        }
        if (trayService != null) {
            try {
                trayService.close();
            } catch (RuntimeException error) {
                PlatformLog.log("TRAY_CLOSE_FAILED " + error);
            }
        }
        if (showRequestServer != null) {
            showRequestServer.close();
        }
        if (database != null) {
            try {
                database.close();
            } catch (DataAccessException error) {
                System.err.println("Database close failed: " + error);
            }
        }
        if (instanceGuard != null) instanceGuard.close();
        if (restart) {
            try {
                DesktopSettings.launchRestored(databasePath);
            } catch (Exception error) {
                javax.swing.JOptionPane.showMessageDialog(null, "备份已暂存。请手动打开程序完成恢复。\n" + error.getMessage(),
                        "自动重启失败", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        }
    }
}

package dev.achievement.app.ui;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.MapLinks;
import dev.achievement.app.domain.CompletionTrigger;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.StackPane;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ContextMenuEvent;
import javafx.event.EventType;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AchievementMapDesktopTest {
    @BeforeAll
    static void startJavaFx() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    private static void onDesktop(Runnable action) throws Exception {
        var task = new FutureTask<Void>(action, null);
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void verticalBranchCanBeDraggedAndResetFromContextMenu(@TempDir Path directory) throws Exception {
        try (var db = Database.open(directory.resolve("map.db"))) {
            var achievements = new AchievementRepository(db);
            assertTrue(achievements.insertCompletion(1, Instant.now(), CompletionTrigger.MANUAL));
            var links = new MapLinks(db);
            links.set(2, 1L);
            Stage[] stage = new Stage[1];
            try {
                onDesktop(() -> {
                    var map = new AchievementMap(a -> {}, links);
                    map.update(achievements.findAll(), null);
                    stage[0] = new Stage();
                    stage[0].setScene(new Scene(map, 569, 830));
                    stage[0].show();
                    var tiles = map.lookupAll(".map-node").stream().sorted(java.util.Comparator.comparingDouble(Node::getLayoutY)).toArray(Node[]::new);
                    assertEquals(2, tiles.length);
                    assertEquals(tiles[0].getLayoutX(), tiles[1].getLayoutX());
                    assertTrue(tiles[1].getLayoutY() > tiles[0].getLayoutY());
                    assertNotNull(tiles[0].lookup(".map-state-check"));
                    assertNotNull(tiles[1].lookup(".map-state-open"));
                    assertTrue(tiles[0].getAccessibleText().endsWith("已解锁"));
                    assertTrue(tiles[1].getAccessibleText().endsWith("未解锁"));
                    var child = tiles[1];
                    mouse(child, MouseEvent.MOUSE_PRESSED, 60, true);
                    mouse(child, MouseEvent.MOUSE_DRAGGED, 105, true);
                    mouse(child, MouseEvent.MOUSE_RELEASED, 105, false);
                    assertTrue(links.positions().containsKey(2L));
                    var moved = map.lookupAll(".map-node").stream().filter(n -> n.getAccessibleText().equals(child.getAccessibleText())).findFirst().orElseThrow();
                    var screen = moved.localToScreen(60, 45);
                    moved.fireEvent(new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                            60, 45, screen.getX(), screen.getY(), false, null));
                    var menu = Window.getWindows().stream().filter(ContextMenu.class::isInstance)
                            .map(ContextMenu.class::cast).findFirst().orElseThrow();
                    menu.getItems().stream().filter(i -> i.getText().equals("恢复自动排列"))
                            .findFirst().orElseThrow().fire();
                    assertFalse(links.positions().containsKey(2L));
                    assertEquals(1L, links.read().get(2L));
                });
            } finally {
                onDesktop(() -> { if (stage[0] != null) stage[0].close(); });
            }
        }
    }

    @Test
    void libraryCanOpenRecentItemsAndTheGlassSelectionSlidesAndSettles(@TempDir Path directory) throws Exception {
        try (var db = Database.open(directory.resolve("library.db"))) {
            var achievements = new AchievementRepository(db);
            assertTrue(achievements.insertCompletion(1, Instant.now(), CompletionTrigger.MANUAL));
            var finished = new CompletableFuture<Void>();
            Stage[] stage = new Stage[1];
            try {
                onDesktop(() -> {
                    var library = new LibraryView(() -> {}, tapped -> {});
                    library.update(List.of(), achievements.findAll(), null);
                    var content = new StackPane(library);
                    var navigation = new BottomNav(content, page -> {});
                    var root = new StackPane(content, navigation);
                    StackPane.setAlignment(navigation, javafx.geometry.Pos.BOTTOM_CENTER);
                    stage[0] = new Stage();
                    var scene = new Scene(root, 569, 830);
                    scene.getStylesheets().add(getClass().getResource("/dev/achievement/app/ui.css").toExternalForm());
                    stage[0].setScene(scene);
                    stage[0].show();
                    root.applyCss();
                    root.layout();

                    assertEquals(2, library.lookupAll(".collection-card").size());
                    var recent = (TitledPane) library.lookup(".collection-recent");
                    assertFalse(recent.isExpanded());
                    recent.setExpanded(true);
                    assertNotNull(recent.getContent().lookup(".collection-record"));

                    var lens = navigation.lookup(".nav-lens");
                    var settings = navigation.lookupAll(".nav-item").stream().map(ToggleButton.class::cast)
                            .filter(button -> "设置".equals(button.getAccessibleText())).findFirst().orElseThrow();
                    var stretched = new java.util.concurrent.atomic.AtomicBoolean();
                    lens.scaleXProperty().addListener((obs, was, scale) -> {
                        if (scale.doubleValue() > 1.02) stretched.set(true);
                    });
                    navigation.setSelected(AppPage.SETTINGS);
                    assertTrue(settings.isSelected());
                    PauseTransition settled = new PauseTransition(Duration.millis(520));
                    settled.setOnFinished(event -> {
                        try {
                            assertTrue(stretched.get(), "The selection expands while moving");
                            assertEquals(1.0, lens.getScaleX(), 0.001);
                            assertEquals(lens.getLayoutBounds().getWidth() * 2, lens.getTranslateX(), 1.0);
                            finished.complete(null);
                        } catch (Throwable error) {
                            finished.completeExceptionally(error);
                        }
                    });
                    settled.play();
                });
                finished.get(10, TimeUnit.SECONDS);
            } finally {
                onDesktop(() -> { if (stage[0] != null) stage[0].close(); });
            }
        }
    }

    private static void mouse(Node target, EventType<MouseEvent> type, int x, boolean pressed) {
        target.fireEvent(new MouseEvent(type, x, 45, x, 45, MouseButton.PRIMARY, 1,
                false, false, false, false, pressed, false, false, false, false, false, null));
    }
}

package dev.achievement.app.ui;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.Category;
import dev.achievement.app.domain.Rarity;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Collection summary displayed at the top of the library. */
final class HomeView extends VBox {
    private static final int RECENT_LIMIT = 5;
    private final Label completed = label("0", "collection-score");
    private final Label total = label("/ 0 已解锁", "collection-total");
    private final Label common = label("", "collection-total");
    private final Label rare = label("", "collection-total");
    private final ProgressBar progress = new ProgressBar(0);
    private final VBox records = new VBox(2);
    private final TitledPane recent = new TitledPane("最近完成", records);

    HomeView() {
        super(0);
        HBox score = new HBox(7, PageMarks.completion(true), completed, total);
        score.setAlignment(Pos.CENTER_LEFT);
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setAccessibleText("解锁进度");
        progress.getStyleClass().add("collection-progress");
        recent.setAnimated(false);
        recent.setExpanded(false);
        recent.setMaxWidth(Double.MAX_VALUE);
        recent.getStyleClass().add("collection-recent");
        records.getStyleClass().add("collection-recent-records");

        VBox main = new VBox(5, score, progress, recent);
        HBox.setHgrow(main, Priority.ALWAYS);
        VBox rarity = new VBox(6, rarityRow("普通", common), rarityRow("稀有", rare));
        rarity.getStyleClass().add("collection-rarity");
        rarity.setMinWidth(120);
        HBox header = new HBox(20, main, rarity);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("collection-summary-content");
        StackPane panel = new StackPane(header);
        panel.getStyleClass().add("collection-summary");
        PageMarks.addContours(panel);
        getChildren().add(panel);
    }

    void update(List<Category> categories, List<Achievement> scoped, Consumer<Achievement> open) {
        List<Achievement> unlocked = scoped.stream().filter(Achievement::completed)
                .sorted(Comparator.comparing((Achievement a) -> a.completion().completedAt()).reversed())
                .toList();
        completed.setText(Integer.toString(unlocked.size()));
        total.setText("/ " + scoped.size() + " 已解锁");
        progress.setProgress(scoped.isEmpty() ? 0 : (double) unlocked.size() / scoped.size());
        common.setText(rarityCount(scoped, Rarity.COMMON));
        rare.setText(rarityCount(scoped, Rarity.RARE));

        Map<Long, String> categoryNames = categories.stream().collect(Collectors.toMap(Category::id, Category::name));
        records.getChildren().clear();
        if (unlocked.isEmpty()) {
            records.getChildren().add(label("还没有完成记录", "collection-total"));
            return;
        }
        unlocked.stream().limit(RECENT_LIMIT).forEach(achievement -> {
            String category = categoryNames.getOrDefault(achievement.categoryId(), "未分类");
            String meta = category + " · " + UiFormat.date(achievement.completion().completedAt())
                    + " · " + achievement.rarity().displayName() + (achievement.hidden() ? " · 隐藏已揭示" : "");
            Label title = label(achievement.title(), "library-card-title");
            Label details = label(meta, "collection-total");
            Button record = new Button();
            record.setGraphic(new VBox(2, title, details));
            record.setAccessibleText(achievement.title() + "，" + meta);
            record.setMaxWidth(Double.MAX_VALUE);
            record.getStyleClass().add("collection-record");
            record.setOnAction(event -> open.accept(achievement));
            records.getChildren().add(record);
        });
    }

    private static String rarityCount(List<Achievement> achievements, Rarity rarity) {
        var visible = achievements.stream().filter(a -> !a.concealed() && a.rarity() == rarity).toList();
        return visible.stream().filter(Achievement::completed).count() + " / " + visible.size();
    }

    private static HBox rarityRow(String title, Label value) {
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        return new HBox(8, label(title, "collection-total"), space, value);
    }

    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }
}

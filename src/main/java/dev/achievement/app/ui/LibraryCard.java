package dev.achievement.app.ui;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.AchievementIcon;
import dev.achievement.app.domain.Rarity;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

final class LibraryCard extends StackPane {
    LibraryCard(Achievement achievement, Runnable onOpen) {
        getStyleClass().addAll("library-card", "collection-card");
        setMaxWidth(Double.MAX_VALUE);
        setAccessibleRole(AccessibleRole.BUTTON);
        setAccessibleText(accessibleText(achievement));
        setFocusTraversable(true);
        setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                requestFocus();
                onOpen.run();
            }
        });
        setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER || event.getCode() == KeyCode.SPACE) {
                onOpen.run();
                event.consume();
            }
        });

        boolean concealed = achievement.concealed();
        var icon = PageMarks.iconWell(PageMarks.LOCK);
        if (!concealed) {
            String symbol = AchievementIcon.PRESETS.getOrDefault(
                    achievement.icon() == null ? "" : achievement.icon(), "✦");
            Label glyph = label(symbol, "collection-symbol");
            var image = achievement.icon() != null && achievement.icon().startsWith("image:")
                    ? IconView.show(achievement.icon(), 30, glyph) : glyph;
            icon.getChildren().setAll(image);
        }
        Label title = label(concealed ? "隐藏成就" : achievement.title(), "library-card-title");
        title.setMinWidth(0);
        HBox titleRow = new HBox(6, title);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        if (!concealed && achievement.rarity() == Rarity.RARE) {
            Label pill = label("稀有", "collection-rare");
            titleRow.getChildren().add(pill);
        }

        var condition = achievement.condition();
        VBox text = new VBox(4, titleRow);
        if (achievement.completed()) {
            String date = UiFormat.date(achievement.completion().completedAt());
            text.getChildren().add(label(date + " 解锁", "collection-card-meta"));
        } else if (condition != null && condition.dateBased()) {
            var remaining = DateCountdown.until(condition.targetDateTime());
            Label date = label("", "collection-card-meta");
            date.textProperty().bind(Bindings.concat(UiFormat.dateTime(condition.targetDateTime()),
                    " 自动解锁 · ", remaining));
            accessibleTextProperty().bind(Bindings.concat(accessibleText(achievement), "，", remaining));
            text.getChildren().add(date);
        } else if (condition != null) {
            text.getChildren().add(progressRow(condition));
        } else {
            text.getChildren().add(label(concealed ? "完成后揭示内容。" : achievement.description(), "collection-card-meta"));
        }
        if (!concealed && !achievement.description().isBlank()) {
            Tooltip tip = new Tooltip(achievement.description());
            tip.setMaxWidth(340);
            tip.setWrapText(true);
            Tooltip.install(this, tip);
        }
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox row = new HBox(12, icon, text, PageMarks.completion(achievement.completed()),
                PageMarks.line(PageMarks.CHEVRON));
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMouseTransparent(true);
        getChildren().add(row);
    }

    private static HBox progressRow(AchievementCondition condition) {
        ProgressBar bar = new ProgressBar(condition.progressRatio());
        bar.getStyleClass().add("collection-progress");
        bar.setPrefWidth(58);
        bar.setMinWidth(38);
        HBox row = new HBox(7, label(condition.valueText(), "collection-card-meta"), bar);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    private static String accessibleText(Achievement achievement) {
        String progress = achievement.completed()
                ? "" : conditionAccessibleText(achievement.condition());
        if (achievement.concealed()) {
            return "隐藏成就，完成前内容不可见" + progress;
        }
        String state = achievement.completed() ? "已解锁" : "未解锁";
        return achievement.title() + "，" + achievement.rarity().displayName() + "，"
                + state + progress;
    }

    private static String conditionAccessibleText(AchievementCondition condition) {
        if (condition == null) {
            return "";
        }
        if (condition.dateBased()) {
            return "，将在 " + UiFormat.dateTime(condition.targetDateTime()) + " 自动完成";
        }
        return "，进度 " + condition.valueText();
    }
}

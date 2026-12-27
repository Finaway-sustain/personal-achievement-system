package dev.achievement.app.ui;

import dev.achievement.app.AchievementController;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.ProgressHistoryEntry;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.Priority;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;

final class ProgressHistoryDialog {
    private final Dialog<Void> dialog = new Dialog<>();

    ProgressHistoryDialog(Window owner, String achievementTitle, String unit,
                          AchievementController controller, Achievement achievement) {
        var entries = new java.util.ArrayList<>(controller.progressHistory(achievement.id()));
        var values = new java.util.ArrayList<Label>();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("进度历史");
        dialog.setHeaderText(null);
        dialog.setResizable(false);

        Label heading = new Label("进度历史");
        heading.getStyleClass().add("editor-title");

        Label title = new Label(achievementTitle);
        title.getStyleClass().add("progress-history-title");
        title.setWrapText(true);

        Label count = new Label(entries.isEmpty() ? "暂无记录" : "共 " + entries.size() + " 条记录");
        count.getStyleClass().add("progress-history-time");

        VBox content = new VBox(12, heading, title, count);
        if (entries.isEmpty()) {
            Label empty = new Label("还没有进度记录。");
            empty.getStyleClass().add("progress-history-empty");
            content.getChildren().add(empty);
        } else {
            var hint = new Label(achievement.completed()
                    ? "修改历史会保留解锁时间和完成时的进度。"
                    : "修改最新一条会同步当前进度。修改早期记录会更新下一条的起始值。");
            hint.setWrapText(true);
            hint.getStyleClass().add("editor-hint");
            content.getChildren().add(hint);
            VBox records = new VBox(8);
            String suffix = unit == null || unit.isBlank() ? "" : " " + unit;
            for (ProgressHistoryEntry entry : entries) {
                VBox item = new VBox(4);
                item.getStyleClass().add("progress-history-item");

                HBox itemHeader = new HBox(8);
                itemHeader.setAlignment(Pos.CENTER_LEFT);
                Label time = new Label(UiFormat.dateTime(entry.recordedAt()));
                time.getStyleClass().add("progress-history-time");
                itemHeader.getChildren().add(time);
                if (entry.completed()) {
                    Label completed = new Label("当时解锁");
                    completed.getStyleClass().add("progress-history-badge");
                    itemHeader.getChildren().add(completed);
                }

                var spacer = new javafx.scene.layout.Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                var edit = new Button("修改");
                edit.getStyleClass().add("app-button");
                itemHeader.getChildren().addAll(spacer, edit);
                int index = values.size();
                Label change = new Label(changeText(entry, suffix));
                values.add(change);
                edit.setOnAction(event -> {
                    ProgressHistoryEntry selected = entries.get(index);
                    var input = new TextInputDialog(Integer.toString(selected.afterValue()));
                    input.initOwner(dialog.getDialogPane().getScene().getWindow());
                    input.setTitle("修改进度记录");
                    input.setHeaderText(UiFormat.dateTime(selected.recordedAt()) + " · " + changeText(selected, suffix));
                    input.setContentText("修正后的累计值");
                    UiDialogs.style(input.getDialogPane());
                    var answer = input.showAndWait();
                    if (answer.isEmpty()) return;
                    try {
                        int value = Integer.parseInt(answer.get().trim());
                        if (value == selected.afterValue()) return;
                        if (value < 0 || value > dev.achievement.app.domain.ConditionDraft.MAX_TARGET)
                            throw new NumberFormatException();
                        if (index == 0 && !achievement.completed() && value >= achievement.condition().targetValue()
                                && !UiDialogs.confirm(dialog.getDialogPane().getScene().getWindow(),
                                "确认解锁", "修正后将达到目标", "进度会记为目标值并永久解锁，完成后不可撤销。", "确认并解锁")) return;
                        if (controller.correctProgress(achievement.id(), selected, value)) {
                            dialog.close();
                            return;
                        }
                        var updated = controller.progressHistory(achievement.id());
                        entries.clear();
                        entries.addAll(updated);
                        for (int i = 0; i < entries.size(); i++) {
                            values.get(i).setText(changeText(entries.get(i), suffix));
                        }
                    } catch (NumberFormatException error) {
                        UiDialogs.error(dialog.getDialogPane().getScene().getWindow(), "无法保存", "累计值无效",
                                "请输入 0 到 1000000 之间的整数。");
                    } catch (RuntimeException error) {
                        UiDialogs.error(dialog.getDialogPane().getScene().getWindow(), "无法修改记录", "请检查输入", error.getMessage());
                    }
                });
                change.getStyleClass().add("progress-history-change");
                item.getChildren().addAll(itemHeader, change);
                records.getChildren().add(item);
            }
            ScrollPane scroll = new ScrollPane(records);
            scroll.setFitToWidth(true);
            scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
            scroll.setPannable(false);
            scroll.setPrefViewportWidth(380);
            scroll.setMaxHeight(360);
            scroll.getStyleClass().add("progress-history-scroll");
            content.getChildren().add(scroll);
        }

        content.getStyleClass().add("editor-surface");
        content.setPadding(new Insets(18));

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(content);
        pane.setPrefWidth(420);
        Button export = new Button("导出 CSV…");
        export.getStyleClass().add("app-button");
        export.setDisable(entries.isEmpty());
        export.setOnAction(event -> {
            var chooser = new javafx.stage.FileChooser();
            chooser.setTitle("导出进度历史");
            chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("CSV 表格", "*.csv"));
            chooser.setInitialFileName("进度历史-" + java.time.LocalDate.now() + ".csv");
            var selected = chooser.showSaveDialog(pane.getScene().getWindow());
            if (selected == null) return;
            try {
                dev.achievement.app.service.ProgressHistoryCsv.write(selected.toPath(),achievementTitle,unit,entries,
                        java.time.ZoneId.systemDefault());
                UiDialogs.info(pane.getScene().getWindow(),"导出完成","已导出 " + entries.size() + " 条记录",selected.toString());
            } catch (java.io.IOException ex) {
                UiDialogs.error(pane.getScene().getWindow(),"导出失败","无法保存 CSV",ex.getMessage());
            }
        });
        content.getChildren().add(export);
        ButtonType closeType = new ButtonType("关闭", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().setAll(closeType);
        UiDialogs.style(pane);
        Button closeButton = (Button) pane.lookupButton(closeType);
        if (closeButton != null) {
            closeButton.getStyleClass().add("app-button");
        }
    }

    private static String changeText(ProgressHistoryEntry entry, String suffix) {
        return entry.beforeValue() + " → " + entry.afterValue() + suffix;
    }

    void showAndWait() {
        dialog.showAndWait();
    }
}

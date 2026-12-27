package dev.achievement.app.ui;

import dev.achievement.app.AchievementController;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.Category;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.KeyCombo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;

final class AchievementDetailDialog {
    private final Dialog<DetailAction> dialog = new Dialog<>();
    private final Achievement achievement;
    private final AchievementController controller;

    private final Runnable changeListener = this::handleControllerChange;
    private Label hotkeyValue;
    private Button recordHotkeyButton;
    private Button clearHotkeyButton;
    private Label hotkeyHint;
    private Label hotkeyError;
    private Label progressValueLabel;
    private ProgressBar progressBar;
    private Button recordProgressButton;
    private Button progressHistoryButton;
    private Label progressHint;
    private Label progressError;
    private boolean recording;
    private boolean observing;

    AchievementDetailDialog(Stage owner, Achievement achievement, Category category,
                            AchievementController controller) {
        this.achievement = achievement;
        this.controller = controller;
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("成就详情");
        dialog.setHeaderText(null);
        dialog.setResizable(false);

        VBox body = buildBody(achievement, category);
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setPannable(false);
        scroll.getStyleClass().add("detail-dialog-scroll");
        scroll.setPrefViewportWidth(488);
        scroll.setMaxHeight(460);

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(scroll);
        pane.setPrefWidth(520);

        List<ButtonType> types = new ArrayList<>();
        final ButtonType completeType = achievement.completed()
                ? null : new ButtonType("完成", ButtonBar.ButtonData.OK_DONE);
        final ButtonType editType = achievement.editable()
                ? new ButtonType("编辑", ButtonBar.ButtonData.OTHER) : null;
        if (completeType != null) {
            types.add(completeType);
        }
        if (editType != null) {
            types.add(editType);
        }
        ButtonType deleteType = new ButtonType("删除", ButtonBar.ButtonData.OTHER);
        ButtonType closeType = new ButtonType("关闭", ButtonBar.ButtonData.CANCEL_CLOSE);
        types.add(deleteType);
        types.add(closeType);
        pane.getButtonTypes().setAll(types);
        UiDialogs.style(pane);

        Button completeButton = completeType == null ? null : (Button) pane.lookupButton(completeType);
        if (completeButton != null) {
            completeButton.getStyleClass().add("app-button-primary");
        }
        Button editButton = editType == null ? null : (Button) pane.lookupButton(editType);
        if (editButton != null) {
            editButton.getStyleClass().add("app-button");
        }
        Button deleteButton = (Button) pane.lookupButton(deleteType);
        if (deleteButton != null) {
            deleteButton.getStyleClass().add("app-button-danger");
        }
        Button closeButton = (Button) pane.lookupButton(closeType);
        if (closeButton != null) {
            closeButton.getStyleClass().add("app-button");
        }

        dialog.setResultConverter(button -> {
            if (button == completeType) {
                return DetailAction.COMPLETE;
            }
            if (button == editType) {
                return DetailAction.EDIT;
            }
            if (button == deleteType) {
                return DetailAction.DELETE;
            }
            return null;
        });

        pane.addEventFilter(KeyEvent.KEY_PRESSED, this::handleKeyPressed);
        dialog.setOnShown(event -> {
            var window = dialog.getDialogPane().getScene().getWindow();
            window.focusedProperty().addListener((observable, wasFocused, isFocused) -> {
                if (wasFocused && !isFocused && recording) {
                    cancelHotkeyCapture();
                }
            });
            if (!observing) {
                controller.addChangeListener(changeListener);
                observing = true;
            }
        });
        dialog.setOnHidden(event -> {
            if (observing) {
                controller.removeChangeListener(changeListener);
                observing = false;
            }
            if (recording) {
                cancelHotkeyCapture();
            }
        });
    }

    private void handleControllerChange() {
        if (!observing) {
            return;
        }
        Optional<Achievement> current = controller.findAchievement(achievement.id());
        if (current.isEmpty() || (!achievement.completed() && current.get().completed())) {
            dialog.close();
            return;
        }
        refreshProgressState();
    }

    Optional<DetailAction> showAndWait() {
        return dialog.showAndWait();
    }

    private VBox buildBody(Achievement achievement, Category category) {
        VBox body = new VBox(10);
        body.getStyleClass().add("detail-surface");
        body.setPadding(new Insets(18));
        boolean concealed = achievement.concealed();

        if (concealed) {
            body.getChildren().addAll(
                    new MedalIcon(Color.web("#C8BFB1"), Color.web("#B4AA99"), 0.64, 0.55),
                    label("隐藏成就", "detail-title"),
                    badges(category, achievement, true),
                    label("完成此成就后永久揭示名称、描述与稀有度。", "detail-description")
            );
        } else {
            RarityVisuals visuals = RarityVisuals.of(achievement.rarity());
            body.getChildren().addAll(
                    IconView.show(achievement.icon(),64,new MedalIcon(visuals.accent(), visuals.accentSecondary(), 0.64,
                            achievement.completed() ? 1.0 : 0.68)),
                    label(achievement.title(), "detail-title"),
                    badges(category, achievement, false),
                    descriptionLabel(achievement.description())
            );
        }

        VBox completionBox = new VBox(3);
        completionBox.getStyleClass().add("completion-box");
        if (achievement.completed()) {
            completionBox.getChildren().addAll(
                    label("已解锁", "completion-title"),
                    label(UiFormat.dateTime(achievement.completion().completedAt())
                            + " · " + achievement.completion().trigger().displayName(), "completion-caption")
            );
            if (achievement.hidden()) {
                completionBox.getChildren().add(label("隐藏成就已永久揭示", "completion-caption"));
            }
        } else {
            String unlockHint;
            if (concealed) {
                unlockHint = achievement.automatic()
                        ? "隐藏成就会被隐藏至首次完成；" + automaticCompletionHint(achievement)
                        : "隐藏成就会被隐藏至首次完成。";
            } else {
                unlockHint = achievement.automatic()
                        ? "可随时手动完成；" + automaticCompletionHint(achievement)
                        : "可随时手动完成，无需条件。";
            }
            completionBox.getChildren().addAll(
                    label("未解锁", "completion-title"),
                    label(unlockHint, "completion-caption")
            );
        }
        body.getChildren().add(completionBox);

        if (achievement.condition() != null) {
            body.getChildren().add(buildProgressSection());
        }
        if (!achievement.completed()) {
            body.getChildren().add(buildHotkeySection());
        }
        if (achievement.builtin()) {
            body.getChildren().add(label("默认成就 · 内容只读，可删除。", "default-note"));
        }
        if (!achievement.completed()) {
            Label note = label("完成后不可撤销，也无法重新打开；删除是唯一的移除方式。", "method-note");
            note.setWrapText(true);
            body.getChildren().add(note);
        }
        return body;
    }

    private VBox buildProgressSection() {
        VBox section = new VBox(7);
        section.getStyleClass().add("progress-box");

        String titleText = "自动条件 · " + achievement.condition().type().displayName();
        if (achievement.condition().generatedFromCompletions()
                && achievement.condition().rarityScope() != null) {
            titleText += "（仅" + achievement.condition().rarityScope().displayName() + "）";
        }
        Label title = label(titleText, "progress-title");
        progressValueLabel = label("", "progress-value");
        progressValueLabel.setAlignment(Pos.CENTER_RIGHT);
        progressValueLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(progressValueLabel, Priority.ALWAYS);
        HBox header = new HBox(8, title, progressValueLabel);
        header.setAlignment(Pos.CENTER_LEFT);

        progressBar = new ProgressBar(0);
        progressBar.getStyleClass().add("detail-progress");
        progressBar.setMaxWidth(Double.MAX_VALUE);

        recordProgressButton = new Button("记录进度");
        recordProgressButton.getStyleClass().add("app-button");
        recordProgressButton.setOnAction(event -> openProgressDialog());
        progressHistoryButton = new Button("进度历史");
        progressHistoryButton.getStyleClass().add("app-button");
        progressHistoryButton.setOnAction(event -> openProgressHistory());

        progressHint = label("", "progress-hint");
        progressHint.setWrapText(true);
        progressError = label("", "progress-error");
        progressError.setWrapText(true);
        progressError.setVisible(false);
        progressError.setManaged(false);
        HBox actions = new HBox(8, recordProgressButton, progressHistoryButton, progressHint);
        actions.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(progressHint, Priority.ALWAYS);

        section.getChildren().addAll(header, progressBar, actions, progressError);
        refreshProgressState();
        return section;
    }

    private void openProgressDialog() {
        hideProgressError();
        Optional<Achievement> current = controller.findAchievement(achievement.id());
        if (current.isEmpty() || current.get().condition() == null || current.get().completed()
                || !current.get().condition().manualProgress()) {
            return;
        }
        var owner = dialog.getDialogPane().getScene().getWindow();
        Optional<Integer> result =
                new ProgressDialog(owner, current.get().condition()).showAndWait();
        if (result.isEmpty()) {
            return;
        }
        try {
            controller.recordProgress(achievement.id(), result.get());
            if (dialog.isShowing()) {
                refreshProgressState();
            }
        } catch (RuntimeException error) {
            if (dialog.isShowing()) {
                showProgressError(error.getMessage());
                refreshProgressState();
            }
        }
    }

    private void openProgressHistory() {
        hideProgressError();
        Optional<Achievement> current = controller.findAchievement(achievement.id());
        if (current.isEmpty() || current.get().condition() == null
                || !current.get().condition().manualProgress()) {
            return;
        }
        new ProgressHistoryDialog(
                dialog.getDialogPane().getScene().getWindow(),
                current.get().concealed() ? "隐藏成就" : current.get().title(),
                current.get().condition().unit(),
                controller, current.get()
        ).showAndWait();
    }

    private void refreshProgressState() {
        if (progressValueLabel == null) {
            return;
        }
        Optional<Achievement> current = controller.findAchievement(achievement.id());
        if (current.isEmpty() || current.get().condition() == null) {
            return;
        }
        Achievement achievementNow = current.get();
        AchievementCondition condition = achievementNow.condition();
        boolean dateBased = condition.dateBased();
        if (dateBased) {
            progressValueLabel.setText(UiFormat.dateTime(condition.targetDateTime()));
            progressBar.setVisible(false);
            progressBar.setManaged(false);
        } else {
            progressValueLabel.setText(condition.valueText());
            progressBar.setProgress(condition.progressRatio());
            progressBar.setVisible(true);
            progressBar.setManaged(true);
        }
        boolean completed = achievementNow.completed();
        boolean manualProgress = condition.manualProgress();
        recordProgressButton.setVisible(!completed && manualProgress);
        recordProgressButton.setManaged(!completed && manualProgress);
        progressHistoryButton.setVisible(manualProgress);
        progressHistoryButton.setManaged(manualProgress);
        progressHint.textProperty().unbind();
        if (completed) {
            progressHint.setText(achievementNow.completion().trigger() == CompletionTrigger.AUTOMATIC
                    ? "自动条件已达成。"
                    : "已通过手动或快捷键完成；自动条件不再生效。");
        } else if (manualProgress) {
            progressHint.setText("达到目标后会自动完成；完成不可撤销。");
        } else if (dateBased) {
            progressHint.textProperty().bind(DateCountdown.until(condition.targetDateTime()));
        } else {
            String scope = condition.rarityScope() == null
                    ? "已解锁成就数"
                    : "已解锁的" + condition.rarityScope().displayName() + "成就数";
            progressHint.setText("系统按" + scope + "自动统计；达到目标后会自动完成。");
        }
    }

    private static String automaticCompletionHint(Achievement achievement) {
        if (achievement.condition() != null && achievement.condition().dateBased()) {
            return "到达指定日期时也会完成。";
        }
        return "达到自动条件目标时也会完成。";
    }

    private void showProgressError(String message) {
        if (progressError == null) {
            return;
        }
        progressError.setText(message == null || message.isBlank()
                ? "进度记录失败，请稍后再试。" : message);
        progressError.setManaged(true);
        progressError.setVisible(true);
    }

    private void hideProgressError() {
        if (progressError == null) {
            return;
        }
        progressError.setText("");
        progressError.setManaged(false);
        progressError.setVisible(false);
    }

    private VBox buildHotkeySection() {
        VBox section = new VBox(7);
        section.getStyleClass().add("hotkey-box");

        Label title = label("全局快捷键", "hotkey-title");
        hotkeyValue = label("未设置", "hotkey-value");
        hotkeyValue.setAlignment(Pos.CENTER_RIGHT);
        hotkeyValue.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(hotkeyValue, Priority.ALWAYS);
        HBox header = new HBox(8, title, hotkeyValue);
        header.setAlignment(Pos.CENTER_LEFT);

        recordHotkeyButton = new Button("设置");
        recordHotkeyButton.getStyleClass().add("app-button");
        recordHotkeyButton.setOnAction(event -> beginHotkeyCapture());
        clearHotkeyButton = new Button("清除");
        clearHotkeyButton.getStyleClass().add("app-button");
        clearHotkeyButton.setOnAction(event -> clearHotkey());
        HBox actions = new HBox(8, recordHotkeyButton, clearHotkeyButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        hotkeyHint = label("完成后按此快捷键即可解锁；全屏时自动暂停。", "hotkey-hint");
        hotkeyHint.setWrapText(true);
        hotkeyError = label("", "hotkey-error");
        hotkeyError.setWrapText(true);
        hotkeyError.setVisible(false);
        hotkeyError.setManaged(false);

        section.getChildren().addAll(header, actions, hotkeyHint, hotkeyError);
        refreshHotkeyState();
        return section;
    }

    private void beginHotkeyCapture() {
        if (recording) {
            return;
        }
        hideHotkeyError();
        try {
            controller.setHotkeyCaptureMode(true);
        } catch (RuntimeException error) {
            showHotkeyError(error.getMessage());
            return;
        }
        recording = true;
        hotkeyValue.setText("请按下组合键…");
        hotkeyHint.setText("按 Esc 取消。至少需要 Ctrl、Alt、Shift 或 Win 中的一个修饰键。");
        recordHotkeyButton.setText("正在录制…");
        recordHotkeyButton.setDisable(true);
        clearHotkeyButton.setDisable(true);
        dialog.getDialogPane().requestFocus();
    }

    private void handleKeyPressed(KeyEvent event) {
        if (!recording) {
            return;
        }
        event.consume();
        KeyCode code = event.getCode();
        if (HotkeyKeys.isModifierKey(code)) {
            return;
        }
        int modifiers = HotkeyKeys.modifierBits(event);
        if (code == KeyCode.ESCAPE && modifiers == 0) {
            cancelHotkeyCapture();
            return;
        }
        if (modifiers == 0) {
            showHotkeyError("快捷键至少需要 Ctrl、Alt、Shift 或 Win 中的一个修饰键");
            return;
        }
        int virtualKey = HotkeyKeys.virtualKey(code);
        if (virtualKey == 0) {
            showHotkeyError("这个按键不支持作为快捷键，请换一个组合");
            return;
        }
        finishHotkeyCapture(new KeyCombo(modifiers, virtualKey, HotkeyKeys.keyLabel(code)));
    }

    private void finishHotkeyCapture(KeyCombo combo) {
        recording = false;
        try {
            controller.setHotkeyCaptureMode(false);
            controller.bindHotkey(achievement.id(), combo);
            hideHotkeyError();
            hotkeyHint.setText("已保存。完成后按此快捷键即可解锁；全屏时自动暂停。");
        } catch (RuntimeException error) {
            showHotkeyError(error.getMessage());
            hotkeyHint.setText("完成后按此快捷键即可解锁；全屏时自动暂停。");
        } finally {
            recordHotkeyButton.setDisable(false);
            refreshHotkeyState();
        }
    }

    private void cancelHotkeyCapture() {
        if (!recording) {
            return;
        }
        recording = false;
        try {
            controller.setHotkeyCaptureMode(false);
        } catch (RuntimeException error) {
            showHotkeyError(error.getMessage());
        }
        hotkeyHint.setText("完成后按此快捷键即可解锁；全屏时自动暂停。");
        recordHotkeyButton.setDisable(false);
        refreshHotkeyState();
    }

    private void clearHotkey() {
        hideHotkeyError();
        try {
            controller.clearHotkey(achievement.id());
            hotkeyHint.setText("完成后按此快捷键即可解锁；全屏时自动暂停。");
        } catch (RuntimeException error) {
            showHotkeyError(error.getMessage());
        }
        refreshHotkeyState();
    }

    private void refreshHotkeyState() {
        if (hotkeyValue == null) {
            return;
        }
        Optional<KeyCombo> binding = controller.hotkeyFor(achievement.id());
        hotkeyValue.setText(binding.map(KeyCombo::displayName).orElse("未设置"));
        recordHotkeyButton.setText(recording ? "正在录制…" : binding.isPresent() ? "修改" : "设置");
        clearHotkeyButton.setDisable(recording || binding.isEmpty());
        recordHotkeyButton.setDisable(recording);
    }

    private void showHotkeyError(String message) {
        if (hotkeyError == null) {
            return;
        }
        hotkeyError.setText(message == null || message.isBlank()
                ? "快捷键设置失败，请换一个组合。" : message);
        hotkeyError.setManaged(true);
        hotkeyError.setVisible(true);
    }

    private void hideHotkeyError() {
        if (hotkeyError == null) {
            return;
        }
        hotkeyError.setText("");
        hotkeyError.setManaged(false);
        hotkeyError.setVisible(false);
    }

    private HBox badges(Category category, Achievement achievement, boolean concealed) {
        HBox badges = new HBox(6);
        badges.setAlignment(Pos.CENTER_LEFT);
        if (category != null) {
            badges.getChildren().add(pill(category.name(), "meta-pill"));
        }
        if (concealed) {
            badges.getChildren().add(pill("隐藏", "rarity-pill", "hidden"));
        } else {
            RarityVisuals visuals = RarityVisuals.of(achievement.rarity());
            badges.getChildren().add(pill(achievement.rarity().displayName(),
                    "rarity-pill", visuals.cssName()));
            if (achievement.hidden()) {
                badges.getChildren().add(pill("隐藏已揭示", "meta-pill"));
            }
        }
        if (achievement.builtin()) {
            badges.getChildren().add(pill("默认内容", "meta-pill"));
        }
        return badges;
    }

    private Label descriptionLabel(String description) {
        Label label = new Label(description);
        label.getStyleClass().add("detail-description");
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    private Label pill(String text, String... classes) {
        Label pill = new Label(text);
        for (String cssClass : classes) {
            pill.getStyleClass().add(cssClass);
        }
        return pill;
    }

    private static Label label(String text, String cssClass) {
        Label label = new Label(text);
        label.getStyleClass().add(cssClass);
        return label;
    }
}

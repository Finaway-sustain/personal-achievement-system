package dev.achievement.app.ui;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.Category;
import dev.achievement.app.domain.ConditionDraft;
import dev.achievement.app.domain.ConditionType;
import dev.achievement.app.domain.Rarity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

final class AchievementEditorDialog {
    private static final int TITLE_LIMIT = 120;
    private static final int DESCRIPTION_LIMIT = 2000;
    private static final RarityScopeChoice ALL_RARITIES =
            new RarityScopeChoice(null, "全部稀有度");
    private static final RarityScopeChoice COMMON_SCOPE =
            new RarityScopeChoice(Rarity.COMMON, "仅普通成就");
    private static final RarityScopeChoice RARE_SCOPE =
            new RarityScopeChoice(Rarity.RARE, "仅稀有成就");

    private String icon;
    private final javafx.scene.control.MenuButton iconMenu = new javafx.scene.control.MenuButton();
    private final Dialog<AchievementDraft> dialog = new Dialog<>();
    private final Achievement existing;
    private final TextField titleField = new TextField();
    private final TextArea descriptionField = new TextArea();
    private final ComboBox<Category> categoryBox = new ComboBox<>();
    private final ComboBox<Rarity> rarityBox = new ComboBox<>();
    private final CheckBox automaticCheck = new CheckBox("启用自动条件");
    private final ComboBox<ConditionType> conditionTypeBox = new ComboBox<>();
    private final ComboBox<RarityScopeChoice> conditionRarityScopeBox = new ComboBox<>();
    private final ComboBox<String> hours = timePart(24, "小时");
    private final ComboBox<String> minutes = timePart(60, "分钟");
    private final DatePicker conditionDatePicker = new DatePicker();
    private final TextField conditionTargetField = new TextField();
    private final TextField conditionUnitField = new TextField();
    private final VBox conditionFields = new VBox(8);
    private final Function<Rarity, Integer> completedCountForRarity;
    private HBox conditionInputsBox;
    private VBox conditionUnitFieldBox;
    private VBox conditionRarityScopeFieldBox;
    private VBox conditionDateFieldBox;
    private final Label conditionHint = new Label();
    private final CheckBox hiddenCheck = new CheckBox("配置为隐藏成就");
    private final Label errorLabel = new Label();
    private final Label hiddenHint = new Label();
    private final VBox surface = new VBox(10);

    AchievementEditorDialog(Stage owner, List<Category> categories,
                            Long preselectedCategoryId, Achievement existing,
                            Function<Rarity, Integer> completedCountForRarity) {
        if (existing != null && existing.builtin()) {
            throw new IllegalArgumentException("Default achievement content is read-only");
        }
        this.existing = existing;
        icon = existing == null ? "" : existing.icon();
        var standard = new javafx.scene.control.MenuItem("默认奖章");
        standard.setOnAction(e -> selectIcon(""));
        iconMenu.getItems().add(standard);
        for (String name : java.util.List.of("星辰","山峰","花朵","音乐","爱心")) {
            var item = new javafx.scene.control.MenuItem(name,IconView.show(name,22,null));
            item.setOnAction(e -> selectIcon(name));
            iconMenu.getItems().add(item);
        }
        var upload = new javafx.scene.control.MenuItem("选择图片或 GIF 动图…");
        upload.setOnAction(e -> {
            var chooser = new javafx.stage.FileChooser();
            chooser.setTitle("选择成就图标");
            chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("PNG、JPEG、GIF（支持框选）","*.png","*.jpg","*.jpeg","*.gif"));
            var file = chooser.showOpenDialog(dialog.getDialogPane().getScene().getWindow());
            if (file == null) return;
            try { IconCropDialog.choose(dialog.getDialogPane().getScene().getWindow(),file.toPath()).ifPresent(this::selectIcon); }
            catch (Exception ex) { UiDialogs.error(owner,"无法使用图标","请选择其他图片",ex.getMessage()); }
        });
        iconMenu.getItems().addAll(new javafx.scene.control.SeparatorMenuItem(),upload);
        selectIcon(icon);
        this.completedCountForRarity = completedCountForRarity;
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle(existing == null ? "新建成就" : "编辑成就");
        dialog.setHeaderText(null);
        dialog.setResizable(false);

        Label heading = new Label("成就内容");
        heading.getStyleClass().add("editor-title");

        titleField.getStyleClass().add("app-input");
        titleField.setPromptText("例如：独立开发者");
        descriptionField.getStyleClass().add("app-input");
        descriptionField.setPromptText("这条成就对你意味着什么？");
        descriptionField.setWrapText(true);
        descriptionField.setPrefRowCount(4);

        categoryBox.getStyleClass().add("app-input");
        categoryBox.setMaxWidth(Double.MAX_VALUE);
        categoryBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Category category) {
                return category == null ? "" : category.name();
            }

            @Override
            public Category fromString(String string) {
                return null;
            }
        });
        categoryBox.getItems().setAll(categories);
        categoryBox.setPromptText("选择分类");

        rarityBox.getStyleClass().add("app-input");
        rarityBox.setMaxWidth(Double.MAX_VALUE);
        rarityBox.getItems().setAll(Rarity.values());
        rarityBox.setPromptText("选择稀有度");

        VBox categoryField = field("分类", categoryBox);
        VBox rarityField = field("稀有度", rarityBox);
        HBox.setHgrow(categoryField, Priority.ALWAYS);
        HBox.setHgrow(rarityField, Priority.ALWAYS);
        HBox selectors = new HBox(12, categoryField, rarityField);

        automaticCheck.getStyleClass().add("check-box");
        conditionTypeBox.getStyleClass().add("app-input");
        conditionTypeBox.setMaxWidth(Double.MAX_VALUE);
        conditionTypeBox.getItems().setAll(ConditionType.values());
        conditionTypeBox.setPromptText("选择条件类型");
        conditionTypeBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(ConditionType type) {
                return type == null ? "" : type.displayName();
            }

            @Override
            public ConditionType fromString(String string) {
                return null;
            }
        });
        conditionRarityScopeBox.getStyleClass().add("app-input");
        conditionRarityScopeBox.setMaxWidth(Double.MAX_VALUE);
        conditionRarityScopeBox.getItems().setAll(ALL_RARITIES, COMMON_SCOPE, RARE_SCOPE);
        conditionRarityScopeBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(RarityScopeChoice choice) {
                return choice == null ? "" : choice.label();
            }

            @Override
            public RarityScopeChoice fromString(String string) {
                return null;
            }
        });
        conditionDatePicker.getStyleClass().add("app-input");
        conditionDatePicker.setMaxWidth(Double.MAX_VALUE);
        conditionDatePicker.setEditable(false);
        conditionDatePicker.setShowWeekNumbers(false);
        conditionDatePicker.setDayCellFactory(picker -> new javafx.scene.control.DateCell() {
            @Override public void updateItem(LocalDate day, boolean empty) {
                super.updateItem(day, empty);
                setDisable(empty || (day != null && day.isBefore(LocalDate.now()) && (existing == null || !existing.completed())));
            }
        });
        conditionDatePicker.setPromptText("选择日期");
        conditionDatePicker.setConverter(new StringConverter<>() {
            @Override
            public String toString(LocalDate date) {
                return UiFormat.date(date);
            }

            @Override
            public LocalDate fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                try {
                    return LocalDate.parse(text.trim());
                } catch (RuntimeException error) {
                    return null;
                }
            }
        });
        conditionTargetField.getStyleClass().add("app-input");
        conditionTargetField.setPromptText("例如：12");
        conditionUnitField.getStyleClass().add("app-input");
        conditionUnitField.setPromptText("本 / 次 / 天");
        conditionHint.getStyleClass().add("editor-hint");
        conditionHint.setWrapText(true);

        VBox targetField = field("目标数量", conditionTargetField);
        conditionUnitFieldBox = field("单位（可选）", conditionUnitField);
        conditionRarityScopeFieldBox = field("统计稀有度", conditionRarityScopeBox);
        HBox clock = new HBox(5, hours, new Label(":"), minutes);
        clock.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        VBox calendar = field("日期", conditionDatePicker);
        HBox.setHgrow(calendar, Priority.ALWAYS);
        HBox schedule = new HBox(12, calendar, field("时间 · 24 小时制", clock));
        schedule.getStyleClass().add("schedule-panel");
        conditionDateFieldBox = field("自动完成时间", schedule);
        HBox.setHgrow(targetField, Priority.ALWAYS);
        HBox.setHgrow(conditionUnitFieldBox, Priority.ALWAYS);
        conditionInputsBox = new HBox(12, targetField, conditionUnitFieldBox);
        VBox conditionTypeField = field("条件类型", conditionTypeBox);
        conditionFields.getChildren().addAll(
                conditionTypeField, conditionInputsBox, conditionRarityScopeFieldBox,
                conditionDateFieldBox, conditionHint);
        VBox conditionBox = new VBox(7, automaticCheck, conditionFields);
        conditionBox.getStyleClass().add("condition-box");

        hiddenCheck.getStyleClass().add("check-box");
        hiddenHint.getStyleClass().add("editor-hint");
        hiddenHint.setWrapText(true);

        Label methodNote = new Label("完成后不可撤销，也不能重新打开；删除是唯一的移除方式。");
        methodNote.getStyleClass().add("editor-hint");
        methodNote.setWrapText(true);

        errorLabel.getStyleClass().add("error-label");
        errorLabel.setWrapText(true);

        surface.getStyleClass().add("editor-surface");
        surface.setPadding(new Insets(18));
        surface.getChildren().addAll(
                new HBox(18,heading,iconMenu),
                field("成就名称", titleField),
                field("成就描述", descriptionField),
                selectors,
                conditionBox,
                hiddenCheck,
                hiddenHint,
                methodNote,
                errorLabel
        );

        if (existing == null) {
            titleField.setText("");
            descriptionField.setText("");
            rarityBox.getSelectionModel().select(Rarity.COMMON);
            hiddenCheck.setSelected(false);
            automaticCheck.setSelected(false);
            conditionTypeBox.getSelectionModel().select(ConditionType.COUNTER);
            conditionRarityScopeBox.getSelectionModel().select(ALL_RARITIES);
            conditionDatePicker.setValue(LocalDate.now().plusDays(1));
            conditionUnitField.setText("次");
            Category initial = categories.stream()
                    .filter(category -> preselectedCategoryId != null
                            && category.id() == preselectedCategoryId)
                    .findFirst()
                    .orElseGet(() -> categories.isEmpty() ? null : categories.get(0));
            if (initial != null) {
                categoryBox.getSelectionModel().select(initial);
            }
        } else {
            titleField.setText(existing.title());
            descriptionField.setText(existing.description());
            rarityBox.getSelectionModel().select(existing.rarity());
            hiddenCheck.setSelected(existing.hidden());
            if (existing.condition() != null) {
                automaticCheck.setSelected(true);
                conditionTypeBox.getSelectionModel().select(existing.condition().type());
                conditionRarityScopeBox.getSelectionModel().select(
                        scopeChoice(existing.condition().rarityScope()));
                if (existing.condition().targetTime() != null) {
                    hours.getSelectionModel().select(existing.condition().targetTime().getHour());
                    minutes.getSelectionModel().select(existing.condition().targetTime().getMinute());
                }
                conditionDatePicker.setValue(existing.condition().targetDate() == null
                        ? LocalDate.now().plusDays(1) : existing.condition().targetDate());
                conditionTargetField.setText(Integer.toString(existing.condition().targetValue()));
                conditionUnitField.setText(existing.condition().unit());
            } else {
                automaticCheck.setSelected(false);
                conditionTypeBox.getSelectionModel().select(ConditionType.COUNTER);
                conditionRarityScopeBox.getSelectionModel().select(ALL_RARITIES);
                conditionDatePicker.setValue(LocalDate.now().plusDays(1));
                conditionUnitField.setText("次");
            }
            categories.stream()
                    .filter(category -> category.id() == existing.categoryId())
                    .findFirst()
                    .ifPresent(categoryBox.getSelectionModel()::select);
        }

        hiddenCheck.selectedProperty().addListener((observable, oldValue, newValue) -> updateHiddenStyle());
        updateHiddenStyle();
        automaticCheck.selectedProperty().addListener(
                (observable, oldValue, newValue) -> updateConditionFields());
        conditionTypeBox.valueProperty().addListener(
                (observable, oldValue, newValue) -> updateConditionFields());
        conditionRarityScopeBox.valueProperty().addListener(
                (observable, oldValue, newValue) -> updateConditionFields());
        conditionDatePicker.valueProperty().addListener(obs -> updateConditionFields());
        hours.valueProperty().addListener(obs -> updateConditionFields());
        minutes.valueProperty().addListener(obs -> updateConditionFields());
        updateConditionFields();

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(surface);
        pane.setPrefWidth(520);
        ButtonType saveType = new ButtonType("保存", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelType = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        pane.getButtonTypes().setAll(saveType, cancelType);
        UiDialogs.style(pane);

        Button saveButton = (Button) pane.lookupButton(saveType);
        if (saveButton != null) {
            saveButton.getStyleClass().add("app-button-primary");
            saveButton.addEventFilter(ActionEvent.ACTION, event -> {
                if (!validate()) {
                    event.consume();
                }
            });
        }

        dialog.setResultConverter(button -> button == saveType ? buildDraft() : null);
        dialog.setOnShown(event -> {
            titleField.requestFocus();
            titleField.selectAll();
        });
    }

    Optional<AchievementDraft> showAndWait() {
        return dialog.showAndWait();
    }

    private void updateHiddenStyle() {
        surface.getStyleClass().remove("hidden-configured");
        if (hiddenCheck.isSelected()) {
            surface.getStyleClass().add("hidden-configured");
            hiddenHint.setText("未完成前只显示「隐藏成就」与说明；完成后永久揭示名称、描述和稀有度。");
        } else {
            hiddenHint.setText("未隐藏的成就会直接显示名称与描述。");
        }
    }

    private void updateConditionFields() {
        boolean enabled = automaticCheck.isSelected();
        conditionFields.setVisible(enabled);
        conditionFields.setManaged(enabled);
        if (!enabled) {
            resizeDialogToContent();
            return;
        }
        ConditionType type = conditionTypeBox.getSelectionModel().getSelectedItem();
        if (type == null) {
            type = ConditionType.COUNTER;
        }
        boolean generated = type.generatedFromCompletions();
        boolean dateBased = type.dateBased();
        conditionInputsBox.setVisible(!dateBased);
        conditionInputsBox.setManaged(!dateBased);
        conditionUnitFieldBox.setVisible(!generated && !dateBased);
        conditionUnitFieldBox.setManaged(!generated && !dateBased);
        conditionRarityScopeFieldBox.setVisible(generated);
        conditionRarityScopeFieldBox.setManaged(generated);
        conditionDateFieldBox.setVisible(dateBased);
        conditionDateFieldBox.setManaged(dateBased);
        if (existing != null && existing.completed()) {
            conditionHint.setText("成就已完成；自动条件不会再触发。");
            resizeDialogToContent();
            return;
        }
        if (dateBased) {
            LocalDate date = conditionDatePicker.getValue();
            if (date == null) {
                conditionHint.setText("请选择自动完成日期；时间必须晚于现在。");
            } else {
                conditionHint.setText("将在 " + UiFormat.dateTime(date.atTime(selectedTime()))
                        + " 按本地时间自动完成。");
            }
            resizeDialogToContent();
            return;
        }
        if (generated) {
            RarityScopeChoice choice = selectedRarityScope();
            Rarity scope = choice.rarity();
            int count = countForScope(scope);
            String rarityLabel = scope == null ? "" : scope.displayName();
            String countLabel = "当前已解锁 " + count + " 个其他" + rarityLabel + "成就";
            String suffix = "；目标必须大于当前数量，达到目标后会自动完成。";
            if (existing != null && existing.condition() != null) {
                if (existing.condition().type().generatedFromCompletions()) {
                    String prefix = existing.condition().rarityScope() == scope
                            ? "" : "切换统计稀有度后，";
                    conditionHint.setText(prefix + countLabel + suffix);
                } else {
                    conditionHint.setText("切换为解锁成就数后，" + countLabel + suffix);
                }
            } else {
                conditionHint.setText(countLabel + suffix);
            }
            resizeDialogToContent();
            return;
        }
        if (existing != null && existing.condition() != null
                && existing.condition().type().manualProgress()) {
            conditionHint.setText("当前进度 " + existing.condition().valueText()
                    + "；目标必须大于当前进度，达到目标后会自动完成。");
        } else if (existing != null && existing.condition() != null) {
            conditionHint.setText("切换为累计进度后，进度从 0 开始；达到目标后会自动完成。");
        } else {
            conditionHint.setText("进度从 0 开始；达到目标后会以“自动条件完成”解锁。");
        }
        resizeDialogToContent();
    }

    private void resizeDialogToContent() {
        if (!dialog.isShowing()) {
            return;
        }
        Platform.runLater(() -> {
            if (!dialog.isShowing()) {
                return;
            }
            DialogPane pane = dialog.getDialogPane();
            pane.applyCss();
            pane.layout();
            Window window = pane.getScene().getWindow();
            if (window == null) {
                return;
            }
            window.sizeToScene();
            clampDialogOnScreen(window);
        });
    }

    private static void clampDialogOnScreen(Window window) {
        List<Screen> screens = Screen.getScreensForRectangle(
                window.getX(), window.getY(), window.getWidth(), window.getHeight());
        Screen screen = screens.isEmpty() ? Screen.getPrimary() : screens.get(0);
        Rectangle2D area = screen.getVisualBounds();
        double margin = 8;
        double x = Math.max(area.getMinX() + margin,
                Math.min(window.getX(), area.getMaxX() - window.getWidth() - margin));
        double y = Math.max(area.getMinY() + margin,
                Math.min(window.getY(), area.getMaxY() - window.getHeight() - margin));
        if (Math.abs(x - window.getX()) > 0.5) {
            window.setX(x);
        }
        if (Math.abs(y - window.getY()) > 0.5) {
            window.setY(y);
        }
    }

    private static RarityScopeChoice scopeChoice(Rarity rarity) {
        if (rarity == Rarity.COMMON) {
            return COMMON_SCOPE;
        }
        if (rarity == Rarity.RARE) {
            return RARE_SCOPE;
        }
        return ALL_RARITIES;
    }

    private RarityScopeChoice selectedRarityScope() {
        RarityScopeChoice selected = conditionRarityScopeBox.getSelectionModel().getSelectedItem();
        return selected == null ? ALL_RARITIES : selected;
    }

    private int countForScope(Rarity rarityScope) {
        Integer count = completedCountForRarity.apply(rarityScope);
        return count == null ? 0 : count;
    }

    private boolean validate() {
        String title = titleField.getText() == null ? "" : titleField.getText().trim();
        if (title.isEmpty()) {
            return fail("成就名称不能为空。", titleField);
        }
        if (title.length() > TITLE_LIMIT) {
            return fail("成就名称不能超过 " + TITLE_LIMIT + " 个字符。", titleField);
        }
        String description = descriptionField.getText() == null ? "" : descriptionField.getText().trim();
        if (description.length() > DESCRIPTION_LIMIT) {
            return fail("成就描述不能超过 " + DESCRIPTION_LIMIT + " 个字符。", descriptionField);
        }
        if (categoryBox.getSelectionModel().getSelectedItem() == null) {
            return fail("请选择分类。", categoryBox);
        }
        if (rarityBox.getSelectionModel().getSelectedItem() == null) {
            return fail("请选择稀有度。", rarityBox);
        }
        if (automaticCheck.isSelected()) {
            ConditionType selectedType = conditionTypeBox.getSelectionModel().getSelectedItem();
            if (selectedType == null) {
                return fail("请选择自动条件类型。", conditionTypeBox);
            }
            if (selectedType == ConditionType.DATE) {
                LocalDate date = conditionDatePicker.getValue();
                if (date == null) {
                    return fail("请选择自动完成日期。", conditionDatePicker);
                }
                if ((existing == null || !existing.completed()) && !date.atTime(selectedTime()).isAfter(java.time.LocalDateTime.now())) {
                    return fail("自动完成时间必须晚于现在。", conditionDatePicker);
                }
                return true;
            }
            String targetText = conditionTargetField.getText() == null
                    ? "" : conditionTargetField.getText().trim();
            int target;
            try {
                target = Integer.parseInt(targetText);
            } catch (NumberFormatException error) {
                return fail("目标数量必须是 1 到 " + ConditionDraft.MAX_TARGET + " 之间的整数。",
                        conditionTargetField);
            }
            if (target < 1 || target > ConditionDraft.MAX_TARGET) {
                return fail("目标数量必须是 1 到 " + ConditionDraft.MAX_TARGET + " 之间的整数。",
                        conditionTargetField);
            }
            if (selectedType == ConditionType.ACHIEVEMENT_COUNT) {
                if (existing == null || !existing.completed()) {
                    Rarity scope = selectedRarityScope().rarity();
                    int current = countForScope(scope);
                    if (target <= current) {
                        String currentLabel = scope == null
                                ? "当前已解锁成就数"
                                : "当前已解锁" + scope.displayName() + "成就数";
                        return fail("目标数量必须大于" + currentLabel + " " + current + "。",
                                conditionTargetField);
                    }
                }
            } else {
                String unit = conditionUnitField.getText() == null
                        ? "" : conditionUnitField.getText().trim();
                if (unit.length() > ConditionDraft.MAX_UNIT_LENGTH) {
                    return fail("进度单位不能超过 " + ConditionDraft.MAX_UNIT_LENGTH + " 个字符。",
                            conditionUnitField);
                }
                int current = existing != null && existing.condition() != null
                        && existing.condition().type().manualProgress()
                        ? existing.condition().currentValue() : 0;
                if ((existing == null || !existing.completed()) && target <= current) {
                    return fail("目标数量必须大于当前进度 " + current + "。", conditionTargetField);
                }
            }
        }
        return true;
    }

    private boolean fail(String message, javafx.scene.Node focusTarget) {
        errorLabel.setText(message);
        focusTarget.requestFocus();
        return false;
    }

    private void selectIcon(String value) {
        icon = value == null ? "" : value;
        iconMenu.setText("图标 · " + (icon.isEmpty() ? "默认奖章" : icon.startsWith("image:") ? "自选图片" : icon));
        iconMenu.setGraphic(IconView.show(icon,24,null));
    }

    private AchievementDraft buildDraft() {
        Category category = categoryBox.getSelectionModel().getSelectedItem();
        ConditionDraft condition = null;
        if (automaticCheck.isSelected()) {
            ConditionType type = conditionTypeBox.getSelectionModel().getSelectedItem();
            if (type == ConditionType.DATE) {
                condition = new ConditionDraft(ConditionType.DATE, 1, "", null, conditionDatePicker.getValue(), selectedTime());
            } else {
                String unit = type == ConditionType.ACHIEVEMENT_COUNT
                        ? "个" : conditionUnitField.getText();
                Rarity rarityScope = type == ConditionType.ACHIEVEMENT_COUNT
                        ? selectedRarityScope().rarity() : null;
                condition = new ConditionDraft(
                        type,
                        Integer.parseInt(conditionTargetField.getText().trim()),
                        unit,
                        rarityScope
                );
            }
        }
        return new AchievementDraft(
                category == null ? -1 : category.id(),
                titleField.getText(),
                descriptionField.getText(),
                rarityBox.getSelectionModel().getSelectedItem(),
                hiddenCheck.isSelected(),
                condition, icon
        );
    }

    private static ComboBox<String> timePart(int limit, String name) {
        ComboBox<String> box = new ComboBox<>();
        for (int i = 0; i < limit; i++) box.getItems().add(String.format(java.util.Locale.ROOT, "%02d", i));
        box.getSelectionModel().selectFirst();
        box.setAccessibleText(name);
        box.setVisibleRowCount(8);
        box.getStyleClass().add("app-input");
        return box;
    }

    private java.time.LocalTime selectedTime() {
        return java.time.LocalTime.of(hours.getSelectionModel().getSelectedIndex(), minutes.getSelectionModel().getSelectedIndex());
    }

    private static VBox field(String labelText, javafx.scene.Node control) {
        Label label = new Label(labelText);
        label.getStyleClass().add("editor-field-label");
        VBox box = new VBox(5, label, control);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    private record RarityScopeChoice(Rarity rarity, String label) {
    }
}

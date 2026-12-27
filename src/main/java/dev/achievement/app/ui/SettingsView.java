package dev.achievement.app.ui;

import dev.achievement.app.AchievementController;
import dev.achievement.app.DesktopSettings;
import dev.achievement.app.platform.NotificationPosition;
import dev.achievement.app.service.AppUpdate;
import dev.achievement.app.service.BackupService;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.IntConsumer;
import javafx.geometry.Insets;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

final class SettingsView extends ScrollPane {
    final UpdateCard updates;

    SettingsView(AchievementController controller, Stage owner, String databasePath, BackupService backupService,
                 DesktopSettings preferences, IntConsumer applyFontSize, Runnable restart, Runnable onExit) {
        getStyleClass().add("settings-scroll");
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);

        Label title = label("设置", "relief-heading");
        VBox menu = page(title);
        updates = new UpdateCard(owner, preferences, onExit);
        OptionSections options = options(controller, owner, databasePath, backupService, preferences,
                applyFontSize, restart, onExit);
        VBox general = group(menu, "偏好", true);
        addEntry(menu, general, "成就通知", "解锁音效、音量与弹窗位置",
                "M 1 15 H 15 L 13 11 V 7 A 5 5 0 0 0 3 7 V 11 Z M 6 18 Q 8 21 10 18", null, options.notifications());
        addEntry(menu, general, "界面与主题", "字体大小与当前主题",
                "M 0 1 H 18 V 12 H 0 Z M 9 12 V 17 M 5 17 H 13", null, options.appearance(),
                card("当前主题", label("默认主题", "settings-body"), label("自定义主题尚未开放。", "settings-caption")));
        addEntry(menu, general, "后台运行", "登录时启动与退出程序",
                "M 9 0 V 8 M 5 3 A 8 8 0 1 0 13 3", null, options.background());

        VBox application = group(menu, "应用与数据", false);
        addEntry(menu, application, "备份与迁移", "数据库备份、恢复与 JSON 交换",
                "M 1 4 A 8 3 0 1 0 17 4 A 8 3 0 1 0 1 4 M 1 4 V 15 A 8 3 0 0 0 17 15 V 4 M 1 10 A 8 3 0 0 0 17 10",
                null, options.data());
        addEntry(menu, application, "AI 配置", "用于生成成就建议的服务",
                "M 9 0 L 11 6 L 17 9 L 11 11 L 9 17 L 6 11 L 0 9 L 6 6 Z", null, aiCard(preferences));
        addEntry(menu, application, "关于与更新", "版本信息与检查更新",
                "M 18 9 A 9 9 0 1 0 0 9 A 9 9 0 1 0 18 9 M 9 8 V 14 M 9 4 V 4.5",
                AppUpdate.VERSION, card("个人成就系统", label("版本 " + AppUpdate.BUILD_VERSION, "settings-body")), updates);
        setContent(menu);
    }

    private static VBox group(VBox menu, String title, boolean contours) {
        VBox entries = new VBox();
        StackPane box = new StackPane(entries);
        box.getStyleClass().add("settings-group-box");
        if (contours) PageMarks.addContours(box);
        VBox section = new VBox(8, label(title, "settings-group-title"), box);
        section.getStyleClass().add("settings-group");
        menu.getChildren().add(section);
        return entries;
    }

    private void addEntry(VBox menu, VBox group, String title, String description, String icon,
                          String trailing, Node... sections) {
        Button entry = new Button();
        entry.setAccessibleText(title + "，" + description + (trailing == null ? "" : "，" + trailing));
        entry.setMaxWidth(Double.MAX_VALUE);
        entry.getStyleClass().add("settings-hub-row");
        VBox copy = new VBox(2, label(title, "settings-row-title"), label(description, "settings-row-caption"));
        HBox.setHgrow(copy, Priority.ALWAYS);
        HBox graphic = new HBox(12, PageMarks.iconWell(icon), copy);
        graphic.setAlignment(Pos.CENTER_LEFT);
        graphic.setMaxWidth(Double.MAX_VALUE);
        if (trailing != null) graphic.getChildren().add(label(trailing, "settings-row-caption"));
        graphic.getChildren().add(PageMarks.line(PageMarks.CHEVRON));
        entry.setGraphic(graphic);
        if (!group.getChildren().isEmpty()) {
            var divider = new javafx.scene.layout.Region();
            divider.getStyleClass().add("settings-row-divider");
            VBox.setMargin(divider, new Insets(0, 16, 0, 64));
            group.getChildren().add(divider);
        }
        group.getChildren().add(entry);

        Button back = button("返回设置");
        VBox section = page(back, label(title, "settings-title"));
        section.getChildren().addAll(sections);
        entry.setOnAction(event -> showPage(section, back));
        back.setOnAction(event -> showPage(menu, entry));
    }

    private void showPage(VBox page, Button focus) {
        setContent(page);
        setVvalue(0);
        focus.requestFocus();
    }

    private static VBox page(Node... children) {
        VBox page = new VBox(12, children);
        page.getStyleClass().add("settings-content");
        page.setPadding(new Insets(31, 32, 96, 32));
        return page;
    }

    private static Button button(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("app-button");
        return button;
    }

    private record OptionSections(VBox notifications, VBox appearance, VBox data, VBox background) {}

    private static OptionSections options(AchievementController controller, Stage owner, String databasePath,
                                BackupService backupService, DesktopSettings preferences,
                                IntConsumer applyFontSize, Runnable restart, Runnable onExit) {
        var sound = new CheckBox("播放成就解锁音效");
        sound.setSelected(preferences.soundEnabled());
        sound.setOnAction(event -> {
            try {
                preferences.setSound(sound.isSelected());
            } catch (IOException error) {
                sound.setSelected(preferences.soundEnabled());
                UiDialogs.error(owner, "音效设置失败", "无法保存设置", error.getMessage());
            }
        });

        var position = new ComboBox<NotificationPosition>();
        position.getStyleClass().add("settings-choice");
        position.getItems().setAll(NotificationPosition.values());
        position.setValue(preferences.notificationPosition());
        position.setOnAction(event -> {
            var previous = preferences.notificationPosition();
            if (position.getValue() == previous) return;
            try {
                preferences.setNotificationPosition(position.getValue());
            } catch (IOException error) {
                position.setValue(previous);
                UiDialogs.error(owner, "弹窗位置设置失败", "无法保存设置", error.getMessage());
            }
        });

        var font = new ComboBox<Integer>();
        font.getStyleClass().add("settings-choice");
        font.getItems().setAll(DesktopSettings.FONT_SIZES);
        font.setValue(preferences.fontSize());
        font.setOnAction(event -> {
            int previous = preferences.fontSize();
            if (font.getValue() == previous) return;
            try {
                preferences.setFontSize(font.getValue());
                applyFontSize.accept(font.getValue());
            } catch (IOException error) {
                font.setValue(previous);
                UiDialogs.error(owner, "字体设置失败", "无法保存设置", error.getMessage());
            }
        });

        var startup = new CheckBox("登录 Windows 时自动启动");
        try {
            startup.setSelected(preferences.startupEnabled());
            startup.setDisable(!preferences.canRegister() && !startup.isSelected());
        } catch (RuntimeException error) {
            startup.setDisable(true);
            startup.setTooltip(new Tooltip("无法读取 Windows 自启动设置"));
        }
        startup.setOnAction(event -> {
            try {
                preferences.setStartup(startup.isSelected());
            } catch (RuntimeException error) {
                startup.setSelected(!startup.isSelected());
                UiDialogs.error(owner, "自启动设置失败", "无法保存设置", message(error, "请稍后重试"));
            }
        });
        var exit = new Button("退出程序");
        exit.getStyleClass().add("app-button-danger");
        exit.setOnAction(event -> {
            if (onExit != null) onExit.run();
        });

        var backup = button("备份数据…");
        backup.setOnAction(event -> backupData(owner, backupService));
        var restore = button("恢复备份…");
        restore.setOnAction(event -> restoreData(owner, backupService, restart));
        var export = button("导出 JSON…");
        export.setOnAction(event -> transfer(owner, controller, false));
        var merge = button("导入并合并…");
        merge.setOnAction(event -> transfer(owner, controller, true));

        return new OptionSections(
                card("成就通知", sound, volumeControl(owner, preferences, sound), field("弹窗位置", position)),
                card("界面", field("字体大小（像素）", font)),
                card("数据", label("数据库", "settings-label"), path(databasePath),
                        new HBox(8, backup, restore), new HBox(8, export, merge)),
                card("后台运行", startup, exit));
    }

    private static HBox field(String title, Node control) {
        Label label = label(title, "settings-body");
        label.setLabelFor(control);
        HBox row = new HBox(10, label, control);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static HBox volumeControl(Stage owner, DesktopSettings preferences,
                                      CheckBox sound) {
        var slider = new Slider(0, 100, preferences.soundVolume());
        slider.getStyleClass().add("settings-volume");
        slider.setAccessibleText("成就音效音量");
        slider.setBlockIncrement(5);
        slider.setMaxWidth(Double.MAX_VALUE);
        slider.disableProperty().bind(sound.selectedProperty().not());
        HBox.setHgrow(slider, Priority.ALWAYS);
        var percent = label("", "settings-body");
        percent.setAlignment(Pos.CENTER_RIGHT);
        percent.setMinWidth(44);
        percent.textProperty().bind(Bindings.createStringBinding(
                () -> Math.round(slider.getValue()) + "%", slider.valueProperty()));
        Runnable save = () -> {
            int volume = (int) Math.round(slider.getValue());
            int previous = preferences.soundVolume();
            if (volume == previous) return;
            try {
                preferences.setSoundVolume(volume);
            } catch (IOException error) {
                slider.setValue(previous);
                UiDialogs.error(owner, "音量设置失败", "无法保存设置", error.getMessage());
            }
        };
        slider.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (!slider.isValueChanging()) save.run();
        });
        slider.valueChangingProperty().addListener((observable, wasChanging, changing) -> {
            if (!changing) save.run();
        });
        var label = label("音量", "settings-body");
        label.setLabelFor(slider);
        var row = new HBox(10, label, slider, percent);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static VBox aiCard(DesktopSettings preferences) {
        var endpoint = new javafx.scene.control.TextField();
        endpoint.setPromptText("https://服务商/v1/chat/completions");
        var model = new javafx.scene.control.TextField();
        model.setPromptText("服务商提供的模型 ID");
        var key = new javafx.scene.control.PasswordField();
        key.setPromptText("由 Windows 加密保存，留空可清除");
        var status = label("", "settings-caption");
        try {
            var connection = preferences.aiConnection();
            endpoint.setText(connection.endpoint());
            model.setText(connection.model());
            key.setText(preferences.aiKey());
        } catch (Exception error) {
            status.setText(error.getMessage());
        }
        var save = new Button("保存 AI 配置");
        save.getStyleClass().add("app-button");
        save.setOnAction(event -> {
            try {
                preferences.saveAiConnection(endpoint.getText(),model.getText(),key.getText());
                status.setText("配置已保存，可在新建分类时生成成就。");
            } catch (Exception error) {
                status.setText(error.getMessage());
            }
        });
        return card("AI 服务", label("Chat Completions 完整地址", "settings-label"), endpoint,
                label("模型 ID", "settings-label"), model, label("API 密钥", "settings-label"), key, save, status);
    }

    private static void transfer(Stage owner, AchievementController controller, boolean merge) {
        FileChooser chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON 文件", "*.json"));
        if (!merge) chooser.setInitialFileName("个人成就.json");
        File file = merge ? chooser.showOpenDialog(owner) : chooser.showSaveDialog(owner);
        if (file == null) return;
        try {
            if (merge) {
                if (!UiDialogs.confirm(owner, "导入 JSON", "将合并到当前成就库", "已有完成记录会保留，导入的完成状态永久生效。", "确认合并")) return;
                int added = controller.importJson(file.toPath());
                UiDialogs.info(owner, "合并完成", "新增 " + added + " 个成就", "已有成就的完成记录、进度历史和连线已合并。");
            } else {
                controller.exportJson(file.toPath());
                UiDialogs.info(owner, "导出完成", "文件已保存", file.toString());
            }
        } catch (Exception error) {
            UiDialogs.error(owner, "JSON 操作失败", "无法完成操作", error.getMessage());
        }
    }

    private static void backupData(Stage owner, BackupService backupService) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("备份数据");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("个人成就系统备份 (*.db)", "*.db"));
        chooser.setInitialFileName("achievements-backup-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                + ".db");
        File initial = initialDirectory();
        if (initial != null) {
            chooser.setInitialDirectory(initial);
        }
        File selected = chooser.showSaveDialog(owner);
        if (selected == null) {
            return;
        }
        Path target = selected.toPath().toAbsolutePath();
        if (!target.getFileName().toString().toLowerCase().endsWith(".db")) {
            target = target.resolveSibling(target.getFileName() + ".db");
        }
        try {
            backupService.backupTo(target);
            UiDialogs.info(owner, "备份完成", "数据已备份", "备份文件：\n" + target);
        } catch (RuntimeException error) {
            UiDialogs.error(owner, "备份失败", "无法备份数据",
                    message(error, "请检查备份位置是否可写，或文件是否正在被占用。"));
        }
    }

    private static void restoreData(Stage owner, BackupService backupService, Runnable onExit) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("恢复备份");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("个人成就系统备份 (*.db)", "*.db"));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("所有文件", "*.*"));
        File initial = initialDirectory();
        if (initial != null) {
            chooser.setInitialDirectory(initial);
        }
        File selected = chooser.showOpenDialog(owner);
        if (selected == null) {
            return;
        }
        boolean confirmed = UiDialogs.confirm(owner, "恢复备份", "将覆盖当前数据",
                "恢复会先校验备份，并自动把当前数据另存为安全副本。\n\n"
                        + "准备完成后应用将自动重启并恢复数据。\n\n"
                        + "请确认继续。",
                "确认恢复");
        if (!confirmed) {
            return;
        }
        try {
            BackupService.PreparedRestore prepared = backupService.prepareRestore(selected.toPath());
            UiDialogs.info(owner, "恢复已准备", "应用将自动重启",
                    "备份已验证，点击确定后自动重启。\n\n"
                            + "恢复前数据的安全副本：\n" + prepared.safetyBackup());
            if (onExit != null) {
                onExit.run();
            }
        } catch (RuntimeException error) {
            UiDialogs.error(owner, "恢复失败", "无法准备恢复备份",
                    message(error, "请确认选择的是个人成就系统备份文件。"));
        }
    }

    private static String message(RuntimeException error, String fallback) {
        return error.getMessage() == null || error.getMessage().isBlank()
                ? fallback : error.getMessage();
    }

    private static File initialDirectory() {
        String home = System.getProperty("user.home");
        if (home == null) {
            return null;
        }
        Path documents = Path.of(home, "Documents");
        Path directory = Files.isDirectory(documents) ? documents : Path.of(home);
        return Files.isDirectory(directory) ? directory.toFile() : null;
    }

    private static VBox card(String section, Node... children) {
        VBox card = new VBox(7);
        card.getStyleClass().add("settings-card");
        Label sectionLabel = label(section, "settings-section");
        card.getChildren().add(sectionLabel);
        for (Node child : children) {
            if (child instanceof Label label) {
                label.setWrapText(true);
            }
        }
        card.getChildren().addAll(children);
        return card;
    }

    private static Label path(String databasePath) {
        Label path = label(databasePath, "settings-path");
        path.setWrapText(true);
        path.setMaxWidth(Double.MAX_VALUE);
        return path;
    }

    private static Label label(String text, String cssClass) {
        Label label = new Label(text);
        label.getStyleClass().add(cssClass);
        return label;
    }
}

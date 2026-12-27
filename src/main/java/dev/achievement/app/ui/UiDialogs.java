package dev.achievement.app.ui;

import dev.achievement.app.DesktopSettings;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.stage.Modality;
import javafx.stage.Window;

final class UiDialogs {
    private static final String CSS = "/dev/achievement/app/ui.css";

    private static int fontSize = DesktopSettings.DEFAULT_FONT_SIZE;

    private UiDialogs() {
    }

    static void setFontSize(int size) {
        fontSize = size;
    }

    static void style(DialogPane pane) {
        pane.setStyle("-fx-font-size: " + fontSize + "px;");
        pane.getStylesheets().add(UiDialogs.class.getResource(CSS).toExternalForm());
        pane.getStyleClass().add("app-dialog");
    }

    static boolean confirm(Window owner, String title, String header, String content,
                           String confirmLabel) {
        Alert alert = new Alert(Alert.AlertType.NONE);
        alert.initOwner(owner);
        alert.initModality(Modality.WINDOW_MODAL);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        ButtonType confirmType = new ButtonType(confirmLabel, ButtonBar.ButtonData.OTHER);
        ButtonType cancelType = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(confirmType, cancelType);
        style(alert.getDialogPane());
        return alert.showAndWait().filter(confirmType::equals).isPresent();
    }

    static void error(Window owner, String title, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(owner);
        alert.initModality(Modality.WINDOW_MODAL);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        style(alert.getDialogPane());
        alert.showAndWait();
    }

    static void info(Window owner, String title, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(owner);
        alert.initModality(Modality.WINDOW_MODAL);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        style(alert.getDialogPane());
        alert.showAndWait();
    }
}

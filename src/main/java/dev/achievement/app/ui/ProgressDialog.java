package dev.achievement.app.ui;

import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.ConditionDraft;
import java.util.Optional;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;

final class ProgressDialog {
    private final Dialog<Integer> dialog = new Dialog<>();
    private final AchievementCondition condition;
    private final TextField valueField = new TextField();
    private final Label warningLabel = new Label();
    private final Label errorLabel = new Label();

    ProgressDialog(Window owner, AchievementCondition condition) {
        this.condition = condition;
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("记录进度");
        dialog.setHeaderText(null);
        dialog.setResizable(false);

        Label heading = new Label(condition.type().displayName());
        heading.getStyleClass().add("editor-title");

        Label current = new Label("当前进度：" + condition.valueText());
        current.getStyleClass().add("progress-current");

        Label fieldLabel = new Label("更新为");
        fieldLabel.getStyleClass().add("editor-field-label");

        valueField.getStyleClass().add("app-input");
        int suggestion = Math.min(condition.currentValue() + 1, ConditionDraft.MAX_TARGET);
        valueField.setText(Integer.toString(suggestion));
        valueField.setPromptText("当前累计总数");

        Label hint = new Label("填写新的累计总数；目标完成后会自动解锁。");
        hint.getStyleClass().add("editor-hint");
        hint.setWrapText(true);

        warningLabel.getStyleClass().add("progress-warning");
        warningLabel.setWrapText(true);

        errorLabel.getStyleClass().add("error-label");
        errorLabel.setWrapText(true);

        VBox surface = new VBox(9, heading, current, fieldLabel, valueField, hint,
                warningLabel, errorLabel);
        surface.getStyleClass().add("editor-surface");
        surface.setPadding(new Insets(18));

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(surface);
        pane.setPrefWidth(380);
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

        valueField.textProperty().addListener((observable, oldValue, newValue) -> updateWarning());
        dialog.setResultConverter(button -> button == saveType ? parseValue() : null);
        dialog.setOnShown(event -> {
            valueField.requestFocus();
            valueField.selectAll();
        });
        updateWarning();
    }

    Optional<Integer> showAndWait() {
        return dialog.showAndWait();
    }

    private Integer parseValue() {
        try {
            return Integer.parseInt(valueField.getText() == null ? "" : valueField.getText().trim());
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private boolean validate() {
        Integer value = parseValue();
        if (value == null || value < 0 || value > ConditionDraft.MAX_TARGET) {
            errorLabel.setText("进度必须是 0 到 " + ConditionDraft.MAX_TARGET + " 之间的整数。");
            valueField.requestFocus();
            return false;
        }
        errorLabel.setText("");
        return true;
    }

    private void updateWarning() {
        Integer value = parseValue();
        boolean willComplete = value != null && value >= condition.targetValue();
        warningLabel.getStyleClass().remove("progress-warning-strong");
        if (willComplete) {
            warningLabel.getStyleClass().add("progress-warning-strong");
            warningLabel.setText("保存后将达到目标并自动完成，且无法撤销。");
        } else {
            warningLabel.setText("达到目标后会自动完成；完成后不可撤销。");
        }
    }
}

package dev.achievement.app.ui;

import java.util.Optional;
import java.util.function.Predicate;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

final class CategoryEditorDialog {
    private static final int NAME_LIMIT = 40;
    private static final int DESCRIPTION_LIMIT = 200;

    private final Dialog<CategoryInput> dialog = new Dialog<>();
    private final TextField nameField = new TextField();
    private final TextArea descriptionField = new TextArea();
    private final Label errorLabel = new Label();
    private final Predicate<String> nameTaken;

    private java.util.List<dev.achievement.app.service.AchievementAi.Suggestion> suggestions = java.util.List.of();

    CategoryEditorDialog(Stage owner, String title, String actionLabel,
                         String initialName, String initialDescription,
                         Predicate<String> nameTaken, AiSuggestionsDialog ai) {
        this.nameTaken = nameTaken;
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.setResizable(false);

        Label heading = new Label("分类设置");
        heading.getStyleClass().add("editor-title");

        nameField.getStyleClass().add("app-input");
        nameField.setPromptText("分类名称");
        nameField.setText(initialName == null ? "" : initialName);

        descriptionField.getStyleClass().add("app-input");
        descriptionField.setPromptText("分类说明（可选）");
        descriptionField.setWrapText(true);
        descriptionField.setPrefRowCount(3);
        descriptionField.setText(initialDescription == null ? "" : initialDescription);

        Label hint = new Label("删除分类时，分类下的成就不会被删除，而是移动到系统分类「未分类」。");
        hint.getStyleClass().add("editor-hint");
        hint.setWrapText(true);

        errorLabel.getStyleClass().add("error-label");
        errorLabel.setWrapText(true);

        VBox surface = new VBox(10,
                heading,
                field("分类名称", nameField),
                field("分类说明", descriptionField),
                hint,
                errorLabel
        );
        if (ai != null) {
            var generate = new Button("AI 生成成就…");
            generate.getStyleClass().add("app-button");
            var selected = new Label();
            generate.setOnAction(event -> {
                if (!validate()) return;
                errorLabel.setText("");
                var result = ai.show(dialog.getDialogPane().getScene().getWindow(),
                        nameField.getText().strip(),descriptionField.getText().strip());
                if (!result.isEmpty()) {
                    suggestions = result;
                    selected.setText("已选 " + result.size() + " 项");
                }
            });
            var clear = new Button("清除建议");
            clear.visibleProperty().bind(selected.textProperty().isNotEmpty());
            clear.managedProperty().bind(clear.visibleProperty());
            Runnable reset = () -> { suggestions = java.util.List.of(); selected.setText(""); };
            clear.setOnAction(event -> reset.run());
            nameField.textProperty().addListener(obs -> reset.run());
            descriptionField.textProperty().addListener(obs -> reset.run());
            surface.getChildren().add(3,new javafx.scene.layout.HBox(8,generate,selected,clear));
        }
        surface.getStyleClass().add("editor-surface");
        surface.setPadding(new Insets(18));

        DialogPane pane = dialog.getDialogPane();
        pane.setContent(surface);
        pane.setPrefWidth(500);
        ButtonType saveType = new ButtonType(actionLabel, ButtonBar.ButtonData.OK_DONE);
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

        dialog.setResultConverter(button -> button == saveType
                ? new CategoryInput(nameField.getText(), descriptionField.getText(), suggestions)
                : null);
        dialog.setOnShown(event -> {
            nameField.requestFocus();
            nameField.selectAll();
        });
    }

    Optional<CategoryInput> showAndWait() {
        return dialog.showAndWait();
    }

    private boolean validate() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            errorLabel.setText("分类名称不能为空。");
            nameField.requestFocus();
            return false;
        }
        if (name.length() > NAME_LIMIT) {
            errorLabel.setText("分类名称不能超过 " + NAME_LIMIT + " 个字符。");
            nameField.requestFocus();
            return false;
        }
        if (nameTaken.test(name)) {
            errorLabel.setText("已经存在同名分类：" + name);
            nameField.requestFocus();
            return false;
        }
        String description = descriptionField.getText() == null ? "" : descriptionField.getText().trim();
        if (description.length() > DESCRIPTION_LIMIT) {
            errorLabel.setText("分类说明不能超过 " + DESCRIPTION_LIMIT + " 个字符。");
            descriptionField.requestFocus();
            return false;
        }
        return true;
    }

    private static VBox field(String labelText, javafx.scene.Node control) {
        Label label = new Label(labelText);
        label.getStyleClass().add("editor-field-label");
        VBox box = new VBox(5, label, control);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    record CategoryInput(String name, String description, java.util.List<dev.achievement.app.service.AchievementAi.Suggestion> suggestions) {
    }
}

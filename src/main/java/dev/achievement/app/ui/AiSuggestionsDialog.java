package dev.achievement.app.ui;

import dev.achievement.app.DesktopSettings;
import dev.achievement.app.service.AchievementAi;
import dev.achievement.app.service.AchievementAi.Suggestion;
import java.util.ArrayList;
import java.util.List;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

final class AiSuggestionsDialog {
    private final DesktopSettings preferences;

    AiSuggestionsDialog(DesktopSettings preferences) {
        this.preferences = preferences;
    }

    List<Suggestion> show(Window owner, String name, String description) {
        DesktopSettings.AiConnection connection;
        java.net.URI uri;
        String token;
        try {
            connection = preferences.aiConnection();
            if (connection.model().isBlank()) throw new IllegalArgumentException("请先在「设置 → AI 服务」填写并保存模型。");
            uri = AchievementAi.endpoint(connection.endpoint());
            token = preferences.aiKey();
        } catch (java.io.IOException | IllegalArgumentException error) {
            UiDialogs.error(owner,"无法生成成就","请检查「设置 → AI 服务」",error.getMessage());
            return List.of();
        }
        var dialog = new Dialog<List<Suggestion>>();
        dialog.initOwner(owner);
        dialog.setTitle("AI 生成成就");
        var pane = dialog.getDialogPane();
        UiDialogs.style(pane);
        var count = new Spinner<Integer>(1, 10, 5);
        var fields = new VBox(6,new Label("建议数量"),count);
        var generate = new Button("生成建议");
        var status = new Label("所填分类名称和说明将发送给已配置的 AI 服务。");
        status.setWrapText(true);
        var results = new VBox(8);
        var scroll = new ScrollPane(results);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(245);
        scroll.managedProperty().bind(scroll.visibleProperty());
        scroll.setVisible(false);
        pane.setContent(new VBox(12,fields,generate,status,scroll));
        pane.setPrefWidth(530);
        var accept = new ButtonType("使用所选建议", ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().setAll(accept, new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE));
        var apply = pane.lookupButton(accept);
        apply.setDisable(true);
        var picked = new ArrayList<CheckBox>();
        var choices = new ArrayList<Suggestion>();
        var active = new java.util.concurrent.atomic.AtomicReference<Task<List<Suggestion>>>();
        generate.setOnAction(event -> {
            int requested = count.getValue();
            var task = new Task<List<Suggestion>>() {
                @Override protected List<Suggestion> call() throws Exception {
                    return AchievementAi.generate(uri,connection.model(),token,name,description,requested);
                }
            };
            active.set(task);
            apply.setDisable(true);
            fields.setDisable(true);
            generate.setDisable(true);
            status.setText("正在生成建议…");
            task.setOnSucceeded(done -> {
                choices.clear();
                choices.addAll(task.getValue());
                picked.clear();
                results.getChildren().clear();
                for (var item : choices) {
                    var option = new CheckBox(item.title() + " · " + item.rarity().displayName());
                    option.setWrapText(true);
                    option.setSelected(true);
                    var detail = new Label(item.description());
                    detail.setWrapText(true);
                    picked.add(option);
                    option.selectedProperty().addListener((obs,oldValue,newValue) ->
                            apply.setDisable(picked.stream().noneMatch(CheckBox::isSelected)));
                    results.getChildren().add(new VBox(3,option,detail));
                }
                scroll.setVisible(true);
                fields.setDisable(false);
                generate.setDisable(false);
                apply.setDisable(false);
                status.setText("已生成 " + choices.size() + " 条。勾选想随分类创建的成就。");
                pane.getScene().getWindow().sizeToScene();
            });
            task.setOnFailed(failed -> {
                status.setText(task.getException().getMessage());
                fields.setDisable(false);
                generate.setDisable(false);
                apply.setDisable(picked.stream().noneMatch(CheckBox::isSelected));
            });
            Thread.startVirtualThread(task);
        });
        dialog.setOnHidden(event -> {
            var task = active.get();
            if (task != null) task.cancel();
        });
        dialog.setResultConverter(button -> button == accept
                ? java.util.stream.IntStream.range(0, choices.size()).filter(i -> picked.get(i).isSelected())
                    .mapToObj(choices::get).toList()
                : null);
        return dialog.showAndWait().orElseGet(List::of);
    }
}

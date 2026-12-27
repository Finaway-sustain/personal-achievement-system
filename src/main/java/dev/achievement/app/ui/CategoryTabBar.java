package dev.achievement.app.ui;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.Category;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class CategoryTabBar extends VBox {
    private final Consumer<Long> onSelect;
    private final Runnable onCreate;
    private final Consumer<Category> onRename;
    private final Consumer<Category> onDelete;
    private final HBox tabs = new HBox(6);

    CategoryTabBar(Consumer<Long> onSelect, Runnable onCreate,
                   Consumer<Category> onRename, Consumer<Category> onDelete) {
        this.onSelect = onSelect;
        this.onCreate = onCreate;
        this.onRename = onRename;
        this.onDelete = onDelete;
        getStyleClass().add("tab-bar");
        tabs.getStyleClass().add("tab-row");
        tabs.setAlignment(Pos.BOTTOM_LEFT);

        ScrollPane scroll = new ScrollPane(tabs);
        scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(false);
        scroll.getStyleClass().add("tab-scroll");
        getChildren().add(scroll);
    }

    void update(List<Category> categories, List<Achievement> achievements, Long selectedCategoryId) {
        Map<Long, Integer> counts = new HashMap<>();
        for (Achievement achievement : achievements) {
            counts.merge(achievement.categoryId(), 1, Integer::sum);
        }
        tabs.getChildren().clear();
        tabs.getChildren().add(tab("全部", selectedCategoryId == null, null));

        for (Category category : categories) {
            int count = counts.getOrDefault(category.id(), 0);
            if (category.system() && count == 0) {
                continue;
            }
            tabs.getChildren().add(tab(category.name(), Objects.equals(selectedCategoryId, category.id()),
                    category));
        }

        Button add = new Button("＋");
        add.getStyleClass().addAll("category-tab", "category-tab-plus");
        add.setOnAction(event -> onCreate.run());
        add.setTooltip(new Tooltip("新建分类"));
        tabs.getChildren().add(add);
    }

    private Button tab(String label, boolean active, Category category) {
        Button tab = new Button(label);
        tab.getStyleClass().add("category-tab");
        if (active) {
            tab.getStyleClass().add("active");
        }
        if (category == null) {
            tab.setOnAction(event -> onSelect.accept(null));
            return tab;
        }
        tab.setOnAction(event -> onSelect.accept(category.id()));
        if (!category.system()) {
            String hint = "右键可重命名或删除";
            String tooltip = category.description().isBlank()
                    ? hint
                    : category.description() + "\n" + hint;
            tab.setTooltip(new Tooltip(tooltip));
            ContextMenu menu = new ContextMenu();
            MenuItem rename = new MenuItem("重命名");
            rename.setOnAction(event -> onRename.accept(category));
            MenuItem delete = new MenuItem("删除分类");
            delete.setOnAction(event -> onDelete.accept(category));
            menu.getItems().addAll(rename, delete);
            tab.setContextMenu(menu);
        } else if (!category.description().isBlank()) {
            tab.setTooltip(new Tooltip(category.description()));
        }
        return tab;
    }
}

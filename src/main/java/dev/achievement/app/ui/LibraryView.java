package dev.achievement.app.ui;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.Category;
import java.util.List;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

final class LibraryView extends VBox {
    private final Consumer<Achievement> onOpen;
    private final Label categoryLabel = new Label();
    private final Label countLabel = new Label();
    private final HomeView overview = new HomeView();
    private final VBox cards = new VBox(7);
    private final ScrollPane scroll;

    LibraryView(Runnable onCreate, Consumer<Achievement> onOpen) {
        this.onOpen = onOpen;
        getStyleClass().add("library-content");
        setPadding(new Insets(30, 32, 0, 32));
        setSpacing(9);

        Label title = new Label("成就库");
        title.getStyleClass().add("relief-heading");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        Button add = new Button("新建成就", PageMarks.line("M 0 5 H 10 M 5 0 V 10"));
        add.getStyleClass().add("collection-create");
        add.setTooltip(new Tooltip("新建成就"));
        add.setOnAction(event -> onCreate.run());
        HBox header = new HBox(10, title, space, add);
        header.setAlignment(Pos.CENTER_LEFT);

        categoryLabel.getStyleClass().add("collection-list-title");
        countLabel.getStyleClass().add("collection-total");
        Region listSpace = new Region();
        HBox.setHgrow(listSpace, Priority.ALWAYS);
        HBox listHeader = new HBox(8, categoryLabel, listSpace, countLabel);
        VBox list = new VBox(11, overview, listHeader, cards);
        list.setPadding(new Insets(1, 1, 92, 1));
        scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("library-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().addAll(header, scroll);
    }

    void onScrollChanged(Runnable listener) {
        scroll.vvalueProperty().addListener(obs -> listener.run());
    }

    void update(List<Category> categories, List<Achievement> achievements, Long selectedCategoryId) {
        List<Achievement> scoped = selectedCategoryId == null ? achievements : achievements.stream()
                .filter(a -> a.categoryId() == selectedCategoryId).toList();
        String categoryName = selectedCategoryId == null ? "全部成就" : categories.stream()
                .filter(category -> category.id() == selectedCategoryId)
                .map(Category::name).findFirst().orElse("未分类");
        categoryLabel.setText(categoryName);
        countLabel.setText(scoped.size() + " 项");
        overview.update(categories, scoped, onOpen);
        cards.getChildren().clear();
        if (scoped.isEmpty()) {
            Label empty = new Label("这个分类还没有成就");
            empty.getStyleClass().add("collection-empty");
            empty.setMaxWidth(Double.MAX_VALUE);
            cards.getChildren().add(empty);
            return;
        }
        for (Achievement achievement : scoped) {
            cards.getChildren().add(new LibraryCard(achievement, () -> onOpen.accept(achievement)));
        }
    }
}

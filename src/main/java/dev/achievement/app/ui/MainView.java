package dev.achievement.app.ui;

import dev.achievement.app.AchievementController;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.Category;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.service.BackupService;
import dev.achievement.app.service.CategoryService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public final class MainView extends BorderPane {
    private final Stage stage;
    private final CategoryService categoryService;
    private final AchievementController controller;

    private final CategoryTabBar tabBar;
    private final AchievementMap homeView;
    private final AiSuggestionsDialog ai;
    private final LibraryView libraryView;
    private final SettingsView settingsView;
    private final StackPane content = new StackPane();
    private final BottomNav bottomNav;

    private List<Category> categories = List.of();
    private List<Achievement> achievements = List.of();
    private Long selectedCategoryId;

    public MainView(Stage stage, CategoryService categoryService,
                    AchievementController controller, String databasePath,
                    BackupService backupService, dev.achievement.app.data.MapLinks links, dev.achievement.app.DesktopSettings preferences, Runnable restart, Runnable onExit) {
        this.stage = stage;
        ai = new AiSuggestionsDialog(preferences);
        this.categoryService = categoryService;
        this.controller = controller;
        getStyleClass().add("app-root");
        applyFontSize(preferences.fontSize());

        tabBar = new CategoryTabBar(
                this::selectCategory,
                this::createCategory,
                this::renameCategory,
                this::deleteCategory
        );
        homeView = new AchievementMap(this::openAchievement, links);
        libraryView = new LibraryView(this::createAchievement, this::openAchievement);
        settingsView = new SettingsView(controller, stage, databasePath, backupService, preferences,
                this::applyFontSize, restart, onExit);
        content.getChildren().addAll(homeView, libraryView, settingsView);
        bottomNav = new BottomNav(content, this::showPage);


        setCenter(new StackPane(content, bottomNav));
        settingsView.vvalueProperty().addListener(obs -> bottomNav.refreshGlass());
        settingsView.contentProperty().addListener(obs -> bottomNav.refreshGlass());
        libraryView.onScrollChanged(bottomNav::refreshGlass);
        StackPane.setAlignment(bottomNav, javafx.geometry.Pos.BOTTOM_CENTER);
        StackPane.setMargin(bottomNav, new javafx.geometry.Insets(0, 0, 16, 0));
        controller.addChangeListener(this::refresh);
        refresh();
        showPage(AppPage.HOME);
    }

    private void applyFontSize(int size) {
        setStyle("-fx-font-size: " + size + "px;");
        UiDialogs.setFontSize(size);
    }

    public void startUpdateChecks() { settingsView.updates.start(); }

    public void refresh() {
        categories = categoryService.listCategories();
        achievements = controller.listAchievements();

        Map<Long, Integer> counts = countsByCategory();
        if (selectedCategoryId != null) {
            Category selected = categories.stream()
                    .filter(category -> category.id() == selectedCategoryId)
                    .findFirst()
                    .orElse(null);
            if (selected == null || (selected.system() && counts.getOrDefault(selectedCategoryId, 0) == 0)) {
                selectedCategoryId = null;
            }
        }

        tabBar.update(categories, achievements, selectedCategoryId);
        homeView.update(achievements, selectedCategoryId);
        libraryView.update(categories, achievements, selectedCategoryId);
        bottomNav.refreshGlass();
    }

    public void showLibrary() { showPage(AppPage.LIBRARY); }

    public void showSettings() { showPage(AppPage.SETTINGS); }

    private void showPage(AppPage page) {
        boolean home = page == AppPage.HOME;
        pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("relief-home"), home);
        VBox tabsHost = switch (page) {
            case HOME -> homeView;
            case LIBRARY -> libraryView;
            case SETTINGS -> null;
        };
        if (tabBar.getParent() != tabsHost) {
            if (tabBar.getParent() instanceof VBox previous) previous.getChildren().remove(tabBar);
            if (tabsHost != null) tabsHost.getChildren().add(1, tabBar);
        }
        bottomNav.setSelected(page);
        homeView.setVisible(page == AppPage.HOME);
        homeView.setManaged(page == AppPage.HOME);
        libraryView.setVisible(page == AppPage.LIBRARY);
        libraryView.setManaged(page == AppPage.LIBRARY);
        settingsView.setVisible(page == AppPage.SETTINGS);
        settingsView.setManaged(page == AppPage.SETTINGS);
        bottomNav.refreshGlass();
    }

    private void selectCategory(Long categoryId) {
        if (Objects.equals(selectedCategoryId, categoryId)) {
            return;
        }
        selectedCategoryId = categoryId;
        tabBar.update(categories, achievements, selectedCategoryId);
        homeView.update(achievements, selectedCategoryId);
        libraryView.update(categories, achievements, selectedCategoryId);
        bottomNav.refreshGlass();
    }

    public void createAchievement() {
        AchievementEditorDialog dialog = new AchievementEditorDialog(
                stage, categories, selectedCategoryId, null,
                rarityScope -> controller.completedAchievementCount(null, rarityScope));
        Optional<AchievementDraft> result = dialog.showAndWait();
        if (result.isEmpty()) {
            return;
        }
        try {
            controller.createAchievement(result.get());
            if (selectedCategoryId != null && selectedCategoryId != result.get().categoryId()) {
                selectedCategoryId = result.get().categoryId();
            }
            refresh();
        } catch (RuntimeException error) {
            showError("无法创建成就", error);
        }
    }

    private void openAchievement(Achievement achievement) {
        Category category = categories.stream()
                .filter(item -> item.id() == achievement.categoryId())
                .findFirst()
                .orElse(null);
        Optional<DetailAction> result =
                new AchievementDetailDialog(stage, achievement, category, controller).showAndWait();
        if (result.isEmpty()) {
            return;
        }
        switch (result.get()) {
            case COMPLETE -> completeAchievement(achievement);
            case EDIT -> editAchievement(achievement);
            case DELETE -> deleteAchievement(achievement);
        }
    }

    private void editAchievement(Achievement achievement) {
        AchievementEditorDialog dialog = new AchievementEditorDialog(
                stage, categories, achievement.categoryId(), achievement,
                rarityScope -> controller.completedAchievementCount(achievement.id(), rarityScope));
        Optional<AchievementDraft> result = dialog.showAndWait();
        if (result.isEmpty()) {
            return;
        }
        try {
            controller.updateAchievement(achievement.id(), result.get());
            if (selectedCategoryId != null && selectedCategoryId != result.get().categoryId()) {
                selectedCategoryId = result.get().categoryId();
            }
            refresh();
        } catch (RuntimeException error) {
            showError("无法更新成就", error);
        }
    }

    private void completeAchievement(Achievement achievement) {
        boolean concealed = achievement.concealed();
        String content = concealed
                ? "这是一项隐藏成就。完成后内容会永久揭示，且无法撤销或重新打开。"
                : "「" + achievement.title() + "」完成后不可撤销，也无法重新打开。";
        boolean confirmed = UiDialogs.confirm(
                stage, "完成成就", "标记为完成？", content, "完成");
        if (!confirmed) {
            return;
        }
        try {
            controller.completeAchievement(achievement.id(), CompletionTrigger.MANUAL);
        } catch (RuntimeException error) {
            showError("无法完成成就", error);
        }
    }

    private void deleteAchievement(Achievement achievement) {
        String content = achievement.concealed()
                ? "这是一项隐藏成就。删除后无法恢复，也不会揭示其内容。"
                : "「" + achievement.title() + "」及其完成记录都会被删除，无法恢复。";
        boolean confirmed = UiDialogs.confirm(
                stage, "删除成就", "删除这项成就？", content, "删除");
        if (!confirmed) {
            return;
        }
        try {
            controller.deleteAchievement(achievement.id());
        } catch (RuntimeException error) {
            showError("无法删除成就", error);
        }
    }

    private void createCategory() {
        CategoryEditorDialog dialog = new CategoryEditorDialog(
                stage,
                "新建分类",
                "创建",
                "",
                "",
                name -> categories.stream().anyMatch(category -> category.name().equalsIgnoreCase(name)), ai
        );
        Optional<CategoryEditorDialog.CategoryInput> result = dialog.showAndWait();
        if (result.isEmpty()) {
            return;
        }
        try {
            Category created = categoryService.createCategory(
                    result.get().name(), result.get().description(), result.get().suggestions());
            selectedCategoryId = created.id();
            refresh();
        } catch (RuntimeException error) {
            showError("无法创建分类", error);
        }
    }

    private void renameCategory(Category category) {
        CategoryEditorDialog dialog = new CategoryEditorDialog(
                stage,
                "重命名分类",
                "保存",
                category.name(),
                category.description(),
                name -> categories.stream().anyMatch(other ->
                        other.id() != category.id() && other.name().equalsIgnoreCase(name)), null
        );
        Optional<CategoryEditorDialog.CategoryInput> result = dialog.showAndWait();
        if (result.isEmpty()) {
            return;
        }
        try {
            categoryService.renameCategory(category.id(), result.get().name(), result.get().description());
            refresh();
        } catch (RuntimeException error) {
            showError("无法更新分类", error);
        }
    }

    private void deleteCategory(Category category) {
        long count = achievements.stream()
                .filter(achievement -> achievement.categoryId() == category.id())
                .count();
        String content = count > 0
                ? "其中的 " + count + " 个成就会移到「未分类」，成就本身和完成记录不会被删除。"
                : "这个分类是空的，删除后无法恢复。";
        boolean confirmed = UiDialogs.confirm(
                stage,
                "删除分类",
                "删除分类「" + category.name() + "」？",
                content,
                "删除分类"
        );
        if (!confirmed) {
            return;
        }
        try {
            categoryService.deleteCategory(category.id());
            if (Objects.equals(selectedCategoryId, category.id())) {
                selectedCategoryId = null;
            }
            refresh();
        } catch (RuntimeException error) {
            showError("无法删除分类", error);
        }
    }

    private void showError(String header, RuntimeException error) {
        String message = error.getMessage() == null || error.getMessage().isBlank()
                ? "操作失败，请稍后重试。"
                : error.getMessage();
        UiDialogs.error(stage, "操作失败", header, message);
    }

    private Map<Long, Integer> countsByCategory() {
        Map<Long, Integer> counts = new HashMap<>();
        for (Achievement achievement : achievements) {
            counts.merge(achievement.categoryId(), 1, Integer::sum);
        }
        return counts;
    }
}

package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.Category;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.Rarity;
import dev.achievement.app.service.AchievementService;
import dev.achievement.app.service.CategoryService;
import dev.achievement.app.service.ValidationException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreServicesTest {
    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

    @TempDir
    Path tempDir;

    private Database database;
    private CategoryService categoryService;
    private AchievementService achievementService;

    @BeforeEach
    void setUp() {
        database = Database.open(tempDir.resolve("achievements.db"));
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CategoryRepository categoryRepository = new CategoryRepository(database);
        AchievementRepository achievementRepository = new AchievementRepository(database);
        ConditionRepository conditionRepository = new ConditionRepository(database);
        categoryService = new CategoryService(database, categoryRepository, achievementRepository, clock);
        achievementService = new AchievementService(
                database, achievementRepository, categoryRepository, conditionRepository, clock);
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            database.close();
        }
    }

    @Test
    void seedsDefaultContentExactlyOnce() {
        List<Category> categories = categoryService.listCategories();
        assertEquals(List.of("里程碑", "创造", "未分类"), categories.stream().map(Category::name).toList());
        Category fallback = categories.get(2);
        assertTrue(fallback.system());
        assertEquals("未分类", fallback.name());

        List<Achievement> achievements = achievementService.listAchievements();
        assertEquals(List.of("第一次解锁", "独立开发者"),
                achievements.stream().map(Achievement::title).toList());
        assertTrue(achievements.stream().allMatch(Achievement::builtin));
        assertTrue(achievements.stream().noneMatch(Achievement::completed));

        database.close();
        database = Database.open(tempDir.resolve("achievements.db"));
        CategoryRepository reopenedCategories = new CategoryRepository(database);
        AchievementRepository reopenedAchievements = new AchievementRepository(database);
        ConditionRepository reopenedConditions = new ConditionRepository(database);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CategoryService reopenedCategoryService =
                new CategoryService(database, reopenedCategories, reopenedAchievements, clock);
        AchievementService reopenedAchievementService = new AchievementService(
                database, reopenedAchievements, reopenedCategories, reopenedConditions, clock);
        assertEquals(3, reopenedCategoryService.listCategories().size());
        assertEquals(2, reopenedAchievementService.listAchievements().size());
    }

    @Test
    void manualCompletionIsPermanentAndIdempotent() {
        Achievement original = findByTitle("第一次解锁");
        assertTrue(achievementService.completeAchievement(original.id(), CompletionTrigger.MANUAL));

        Achievement completed = achievementService.findAchievement(original.id()).orElseThrow();
        assertTrue(completed.completed());
        assertNotNull(completed.completion());
        assertEquals(CompletionTrigger.MANUAL, completed.completion().trigger());
        assertEquals(NOW, completed.completion().completedAt());

        assertFalse(achievementService.completeAchievement(original.id(), CompletionTrigger.HOTKEY));
        Achievement afterSecondAttempt = achievementService.findAchievement(original.id()).orElseThrow();
        assertEquals(CompletionTrigger.MANUAL, afterSecondAttempt.completion().trigger());
        assertEquals(completed.completion().completedAt(), afterSecondAttempt.completion().completedAt());
    }

    @Test
    void hiddenAchievementIsConcealedUntilFirstCompletion() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"),
                "秘密里程碑",
                "完成前不显示内容。",
                Rarity.RARE,
                true
        ));
        Achievement hidden = achievementService.findAchievement(id).orElseThrow();
        assertTrue(hidden.hidden());
        assertTrue(hidden.concealed());
        assertFalse(hidden.completed());

        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));
        Achievement revealed = achievementService.findAchievement(id).orElseThrow();
        assertTrue(revealed.hidden());
        assertFalse(revealed.concealed());
        assertTrue(revealed.completed());
        assertEquals("秘密里程碑", revealed.title());
    }

    @Test
    void completionAndHiddenRevealSurviveDatabaseReopen() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "重启后仍然完成", "内容会永久保留。", Rarity.RARE, true));
        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));
        database.close();

        database = Database.open(tempDir.resolve("achievements.db"));
        CategoryRepository reopenedCategories = new CategoryRepository(database);
        AchievementRepository reopenedAchievements = new AchievementRepository(database);
        ConditionRepository reopenedConditions = new ConditionRepository(database);
        AchievementService reopened = new AchievementService(
                database, reopenedAchievements, reopenedCategories, reopenedConditions,
                Clock.fixed(NOW, ZoneOffset.UTC));
        Achievement achievement = reopened.findAchievement(id).orElseThrow();
        assertTrue(achievement.completed());
        assertTrue(achievement.hidden());
        assertFalse(achievement.concealed());
        assertEquals(CompletionTrigger.MANUAL, achievement.completion().trigger());
    }

    @Test
    void builtinContentIsReadOnlyButCanBeDeleted() {
        Achievement builtin = findByTitle("独立开发者");
        AchievementDraft edit = new AchievementDraft(
                builtin.categoryId(), "改名", "改描述", Rarity.COMMON, false);
        assertThrows(ValidationException.class,
                () -> achievementService.updateAchievement(builtin.id(), edit));

        achievementService.deleteAchievement(builtin.id());
        assertTrue(achievementService.findAchievement(builtin.id()).isEmpty());
    }

    @Test
    void deletingCategoryMovesAchievementsAndPreservesCompletion() {
        Category created = categoryService.createCategory("临时", "将会被删除");
        long id = achievementService.createAchievement(new AchievementDraft(
                created.id(), "可移动的成就", "分类删除后去往未分类。", Rarity.COMMON, false));
        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));

        int moved = categoryService.deleteCategory(created.id());
        assertEquals(1, moved);
        assertTrue(categoryService.findCategory(created.id()).isEmpty());

        Category fallback = categoryService.listCategories().stream()
                .filter(Category::system)
                .findFirst()
                .orElseThrow();
        Achievement movedAchievement = achievementService.findAchievement(id).orElseThrow();
        assertEquals(fallback.id(), movedAchievement.categoryId());
        assertTrue(movedAchievement.completed());
    }

    @Test
    void systemFallbackCannotBeDeletedOrRenamed() {
        Category fallback = categoryService.listCategories().stream()
                .filter(Category::system)
                .findFirst()
                .orElseThrow();
        assertThrows(ValidationException.class, () -> categoryService.deleteCategory(fallback.id()));
        assertThrows(ValidationException.class,
                () -> categoryService.renameCategory(fallback.id(), "改名", ""));
    }

    @Test
    void defaultCategoriesCanBeDeletedWithExplicitMovePolicy() {
        Category milestone = categoryService.listCategories().stream()
                .filter(category -> !category.system() && "里程碑".equals(category.name()))
                .findFirst()
                .orElseThrow();
        Achievement defaultAchievement = findByTitle("第一次解锁");
        assertEquals(milestone.id(), defaultAchievement.categoryId());

        int moved = categoryService.deleteCategory(milestone.id());
        assertEquals(1, moved);
        assertTrue(achievementService.findAchievement(defaultAchievement.id()).isPresent());
        assertEquals(categoryService.listCategories().stream()
                        .filter(Category::system).findFirst().orElseThrow().id(),
                achievementService.findAchievement(defaultAchievement.id()).orElseThrow().categoryId());
    }

    @Test
    void deletingAchievementRemovesCompletionAndRecreatingSameTitleIsNewAchievement() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "重复的名字", "第一份", Rarity.COMMON, false));
        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));
        achievementService.deleteAchievement(id);

        long recreated = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "重复的名字", "第二份", Rarity.COMMON, false));
        assertTrue(recreated != id);
        assertFalse(achievementService.findAchievement(recreated).orElseThrow().completed());
    }

    @Test
    void categoryNamesAreUniqueCaseInsensitivelyAndTrimmed() {
        Category created = categoryService.createCategory("  My Category  ", "说明");
        assertEquals("My Category", created.name());
        assertThrows(ValidationException.class,
                () -> categoryService.createCategory("my category", "另一个"));
        Category renamed = categoryService.renameCategory(created.id(), "MY CATEGORY", "");
        assertEquals("MY CATEGORY", renamed.name());
    }

    @Test
    void titleAndDescriptionAreValidated() {
        assertThrows(ValidationException.class,
                () -> achievementService.createAchievement(new AchievementDraft(
                        categoryId("创造"), "   ", "描述", Rarity.COMMON, false)));
        assertThrows(ValidationException.class,
                () -> achievementService.createAchievement(new AchievementDraft(
                        999_999, "有效标题", "描述", Rarity.COMMON, false)));
    }

    private Achievement findByTitle(String title) {
        return achievementService.listAchievements().stream()
                .filter(achievement -> achievement.title().equals(title))
                .findFirst()
                .orElseThrow();
    }

    private long categoryId(String name) {
        return categoryService.listCategories().stream()
                .filter(category -> category.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }
}

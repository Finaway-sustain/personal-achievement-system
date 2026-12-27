package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.ConditionDraft;
import dev.achievement.app.domain.ConditionType;
import dev.achievement.app.domain.KeyCombo;
import dev.achievement.app.domain.Rarity;
import dev.achievement.app.platform.NotificationSpec;
import dev.achievement.app.service.AchievementService;
import dev.achievement.app.service.CategoryService;
import dev.achievement.app.service.HotkeyBindingService;
import dev.achievement.app.service.ValidationException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutomaticConditionTest {
    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

    @TempDir
    Path tempDir;

    private Database database;
    private CategoryService categoryService;
    private AchievementService achievementService;
    private ConditionRepository conditionRepository;
    private HotkeyBindingService hotkeyService;

    @BeforeEach
    void setUp() {
        database = Database.open(tempDir.resolve("achievements.db"));
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CategoryRepository categoryRepository = new CategoryRepository(database);
        AchievementRepository achievementRepository = new AchievementRepository(database);
        conditionRepository = new ConditionRepository(database);
        HotkeyRepository hotkeyRepository = new HotkeyRepository(database);
        categoryService = new CategoryService(database, categoryRepository, achievementRepository, clock);
        achievementService = new AchievementService(
                database, achievementRepository, categoryRepository, conditionRepository, clock);
        hotkeyService = new HotkeyBindingService(hotkeyRepository, achievementRepository, clock);
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            database.close();
        }
    }

    @Test
    void automaticConditionPersistsAndStartsAtZero() {
        long id = createAutomatic("读完 12 本书", 12, "本");

        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        assertTrue(achievement.automatic());
        assertEquals(ConditionType.COUNTER, achievement.condition().type());
        assertEquals(0, achievement.condition().currentValue());
        assertEquals(12, achievement.condition().targetValue());
        assertEquals("本", achievement.condition().unit());
        assertFalse(achievement.completed());

        AchievementCondition reopened = conditionRepository.findByAchievement(id).orElseThrow();
        assertEquals(achievement.condition(), reopened);
    }

    @Test
    void progressBelowTargetUpdatesWithoutCompleting() {
        long id = createAutomatic("跑 100 公里", 100, "公里");

        AchievementService.ProgressResult result = achievementService.recordProgress(id, 37);
        assertFalse(result.newlyCompleted());
        assertEquals(37, result.after().condition().currentValue());
        assertFalse(result.after().completed());
        assertEquals(0.37, result.after().condition().progressRatio(), 0.0001);

        Achievement reloaded = achievementService.findAchievement(id).orElseThrow();
        assertFalse(reloaded.completed());
        assertEquals(37, reloaded.condition().currentValue());
    }

    @Test
    void reachingTargetCompletesAutomaticallyAndClampsProgress() {
        long id = createAutomatic("完成 3 次", 3, "次");

        AchievementService.ProgressResult result = achievementService.recordProgress(id, 9);
        assertTrue(result.newlyCompleted());
        Achievement completed = result.after();
        assertTrue(completed.completed());
        assertEquals(CompletionTrigger.AUTOMATIC, completed.completion().trigger());
        assertEquals(3, completed.condition().currentValue());
        assertEquals(1.0, completed.condition().progressRatio(), 0.0001);
        assertEquals(NOW, completed.completion().completedAt());

        assertThrows(ValidationException.class, () -> achievementService.recordProgress(id, 1));
        assertFalse(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));
    }

    @Test
    void manualCompletionRemainsAllowedAndStopsProgressChanges() {
        long id = createAutomatic("手动优先", 10, "次");

        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));
        Achievement completed = achievementService.findAchievement(id).orElseThrow();
        assertEquals(CompletionTrigger.MANUAL, completed.completion().trigger());
        assertEquals(0, completed.condition().currentValue());

        assertThrows(ValidationException.class, () -> achievementService.recordProgress(id, 5));
        assertEquals(0, achievementService.findAchievement(id).orElseThrow()
                .condition().currentValue());
    }

    @Test
    void targetMayBeRaisedButNotLoweredToCurrentProgress() {
        long id = createAutomatic("目标校验", 10, "次");
        achievementService.recordProgress(id, 5);

        long createCategory = categoryId("创造");
        ValidationException error = assertThrows(ValidationException.class,
                () -> achievementService.updateAchievement(
                        id, draft(createCategory, "目标校验", 5, "次")));
        assertTrue(error.getMessage().contains("大于当前进度"));
        assertEquals(10, achievementService.findAchievement(id).orElseThrow()
                .condition().targetValue());

        achievementService.updateAchievement(id, draft(createCategory, "目标校验", 8, "次"));
        Achievement updated = achievementService.findAchievement(id).orElseThrow();
        assertEquals(5, updated.condition().currentValue());
        assertEquals(8, updated.condition().targetValue());
    }

    @Test
    void removingConditionKeepsAchievementButDeletesProgress() {
        long id = createAutomatic("转为手动", 10, "次");
        achievementService.recordProgress(id, 4);

        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "转为手动", "", Rarity.COMMON, false));

        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        assertNull(achievement.condition());
        assertFalse(achievement.automatic());
        assertTrue(conditionRepository.findByAchievement(id).isEmpty());

        achievementService.updateAchievement(id, draft(categoryId("创造"), "重新启用", 5, "次"));
        Achievement restarted = achievementService.findAchievement(id).orElseThrow();
        assertEquals(0, restarted.condition().currentValue());
        assertEquals(5, restarted.condition().targetValue());
    }

    @Test
    void deletingAchievementCascadesAutomaticCondition() {
        long id = createAutomatic("删除自动条件", 10, "次");
        achievementService.deleteAchievement(id);
        assertTrue(conditionRepository.findByAchievement(id).isEmpty());
    }

    @Test
    void hiddenAutomaticAchievementRevealsAfterAutomaticCompletion() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "隐藏自动成就", "自动完成后揭示。", Rarity.RARE, true,
                new ConditionDraft(ConditionType.COUNTER, 2, "次")));
        assertTrue(achievementService.findAchievement(id).orElseThrow().concealed());

        AchievementService.ProgressResult result = achievementService.recordProgress(id, 2);
        assertTrue(result.newlyCompleted());
        assertFalse(result.after().concealed());
        assertTrue(result.after().hidden());
        assertEquals("隐藏自动成就", result.after().title());
    }

    @Test
    void controllerAutomaticCompletionNotifiesAndClearsHotkey() {
        long id = createAutomatic("控制器自动完成", 2, "次");
        hotkeyService.setBinding(id, new KeyCombo(
                KeyCombo.MOD_CONTROL | KeyCombo.MOD_ALT, 0x7A, "F11"));
        List<NotificationSpec> notifications = new ArrayList<>();
        int[] changes = new int[1];

        AchievementController controller =
                new AchievementController(achievementService, hotkeyService);
        controller.setNotificationSink(notifications::add);
        controller.addChangeListener(() -> changes[0]++);
        try {
            assertTrue(controller.recordProgress(id, 2));
            assertEquals(1, notifications.size());
            assertEquals("控制器自动完成", notifications.get(0).title());
            assertEquals(1, changes[0]);
            assertTrue(controller.hotkeyFor(id).isEmpty());
            assertTrue(controller.findAchievement(id).orElseThrow().completed());
        } finally {
            controller.close();
        }
    }

    private long createAutomatic(String title, int target, String unit) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"),
                title,
                "自动条件测试。",
                Rarity.COMMON,
                false,
                new ConditionDraft(ConditionType.COUNTER, target, unit)
        ));
    }

    private AchievementDraft draft(long categoryId, String title, int target, String unit) {
        return new AchievementDraft(
                categoryId, title, "自动条件测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, target, unit));
    }

    private long categoryId(String name) {
        return categoryService.listCategories().stream()
                .filter(category -> category.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }
}

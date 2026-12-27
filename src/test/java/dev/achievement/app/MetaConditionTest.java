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

class MetaConditionTest {
    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

    @TempDir
    Path tempDir;

    private Database database;
    private AchievementService achievementService;
    private CategoryService categoryService;
    private HotkeyBindingService hotkeyService;
    private ConditionRepository conditionRepository;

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
    void countConditionStartsFromExistingCompletionsAndRejectsImmediateTarget() {
        long alreadyCompleted = createManual("已经完成");
        achievementService.completeAchievement(alreadyCompleted, CompletionTrigger.MANUAL);

        long id = createMeta("解锁 3 个成就", 3);
        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        assertTrue(achievement.automatic());
        assertEquals(ConditionType.ACHIEVEMENT_COUNT, achievement.condition().type());
        assertEquals(1, achievement.condition().currentValue());
        assertEquals("个", achievement.condition().unit());
        assertFalse(achievement.completed());

        assertThrows(ValidationException.class, () -> createMeta("立即完成", 1));
        assertThrows(ValidationException.class, () -> createMeta("等于当前数量", 1));
    }

    @Test
    void countProgressUpdatesAndMetaConditionCompletesFromAnotherUnlock() {
        long meta = createMeta("解锁两个成就", 2);
        long first = createManual("第一个");
        long second = createManual("第二个");

        List<Achievement> firstCompletions =
                achievementService.completeAchievementWithCascade(first, CompletionTrigger.MANUAL);
        assertEquals(List.of(first), firstCompletions.stream().map(Achievement::id).toList());
        assertEquals(1, current(meta));
        assertFalse(achievementService.findAchievement(meta).orElseThrow().completed());

        List<Achievement> secondCompletions =
                achievementService.completeAchievementWithCascade(second, CompletionTrigger.MANUAL);
        assertEquals(List.of(second, meta),
                secondCompletions.stream().map(Achievement::id).toList());
        Achievement completed = achievementService.findAchievement(meta).orElseThrow();
        assertTrue(completed.completed());
        assertEquals(CompletionTrigger.AUTOMATIC, completed.completion().trigger());
        assertEquals(2, completed.condition().currentValue());
    }

    @Test
    void manualCompletionOfMetaFreezesCountProgress() {
        long meta = createMeta("手动完成元成就", 5);
        assertTrue(achievementService.completeAchievement(meta, CompletionTrigger.MANUAL));
        assertEquals(0, current(meta));

        long first = createManual("后来完成一");
        long second = createManual("后来完成二");
        achievementService.completeAchievement(first, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(second, CompletionTrigger.MANUAL);

        Achievement completed = achievementService.findAchievement(meta).orElseThrow();
        assertTrue(completed.completed());
        assertEquals(CompletionTrigger.MANUAL, completed.completion().trigger());
        assertEquals(0, completed.condition().currentValue());
    }

    @Test
    void countConditionCannotBeProgressedManually() {
        long meta = createMeta("系统统计", 2);
        ValidationException error = assertThrows(ValidationException.class,
                () -> achievementService.recordProgress(meta, 1));
        assertTrue(error.getMessage().contains("不能手动记录进度"));
        assertEquals(0, current(meta));
    }

    @Test
    void deletingCompletedAchievementLowersPendingCountProgress() {
        long meta = createMeta("解锁三个", 6);
        long first = createManual("删除前 1");
        long second = createManual("删除前 2");
        achievementService.completeAchievement(first, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(second, CompletionTrigger.MANUAL);
        assertEquals(2, current(meta));

        achievementService.deleteAchievement(first);

        assertEquals(1, current(meta));
        assertFalse(achievementService.findAchievement(meta).orElseThrow().completed());
    }

    @Test
    void completedMetaConditionStaysCompletedWhenCountLaterDrops() {
        long meta = createMeta("永久元成就", 2);
        long first = createManual("永久元成就 1");
        long second = createManual("永久元成就 2");
        achievementService.completeAchievement(first, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(second, CompletionTrigger.MANUAL);
        Achievement beforeDelete = achievementService.findAchievement(meta).orElseThrow();
        assertTrue(beforeDelete.completed());
        assertEquals(CompletionTrigger.AUTOMATIC, beforeDelete.completion().trigger());
        assertEquals(2, beforeDelete.condition().currentValue());

        achievementService.deleteAchievement(first);

        Achievement afterDelete = achievementService.findAchievement(meta).orElseThrow();
        assertTrue(afterDelete.completed());
        assertEquals(2, afterDelete.condition().currentValue());
    }

    @Test
    void rarityScopeOnlyCountsMatchingRarityCompletions() {
        long meta = createScopedMeta("普通成就里程碑", 3, Rarity.COMMON, Rarity.COMMON);
        long rare = createManual("稀有成就", Rarity.RARE);
        achievementService.completeAchievement(rare, CompletionTrigger.MANUAL);
        assertEquals(0, current(meta));

        long commonOne = createManual("普通成就一", Rarity.COMMON);
        long commonTwo = createManual("普通成就二", Rarity.COMMON);
        achievementService.completeAchievement(commonOne, CompletionTrigger.MANUAL);
        assertEquals(1, current(meta));
        achievementService.completeAchievement(commonTwo, CompletionTrigger.MANUAL);
        assertEquals(2, current(meta));
        assertFalse(achievementService.findAchievement(meta).orElseThrow().completed());
    }

    @Test
    void rarityScopedMetaCompletesOnlyWhenMatchingRarityReachesTarget() {
        long meta = createScopedMeta("普通双成就", 2, Rarity.COMMON, Rarity.COMMON);
        long rareOne = createManual("稀有 1", Rarity.RARE);
        long rareTwo = createManual("稀有 2", Rarity.RARE);
        long commonOne = createManual("普通 1", Rarity.COMMON);
        long commonTwo = createManual("普通 2", Rarity.COMMON);

        achievementService.completeAchievement(rareOne, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(commonOne, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(rareTwo, CompletionTrigger.MANUAL);
        assertEquals(1, current(meta));
        assertFalse(achievementService.findAchievement(meta).orElseThrow().completed());

        List<Achievement> completions =
                achievementService.completeAchievementWithCascade(commonTwo, CompletionTrigger.MANUAL);
        assertEquals(List.of(commonTwo, meta),
                completions.stream().map(Achievement::id).toList());
        assertEquals(CompletionTrigger.AUTOMATIC,
                achievementService.findAchievement(meta).orElseThrow().completion().trigger());
    }

    @Test
    void scopedTargetAndScopeEditsUseFilteredCount() {
        long meta = createScopedMeta("可调整范围", 2, Rarity.RARE, Rarity.COMMON);
        long commonOne = createManual("范围普通 1", Rarity.COMMON);
        long commonTwo = createManual("范围普通 2", Rarity.COMMON);
        long rareOne = createManual("范围稀有 1", Rarity.RARE);
        achievementService.completeAchievement(commonOne, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(commonTwo, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(rareOne, CompletionTrigger.MANUAL);
        assertEquals(1, current(meta));

        ValidationException sameCount = assertThrows(ValidationException.class,
                () -> achievementService.updateAchievement(meta,
                        scopedDraft("可调整范围", 1, Rarity.RARE)));
        assertTrue(sameCount.getMessage().contains("当前已解锁稀有成就数"));

        ValidationException narrower = assertThrows(ValidationException.class,
                () -> achievementService.updateAchievement(meta,
                        scopedDraft("可调整范围", 2, Rarity.COMMON)));
        assertTrue(narrower.getMessage().contains("当前已解锁普通成就数"));

        achievementService.updateAchievement(meta, scopedDraft("可调整范围", 3, Rarity.COMMON));
        Achievement updated = achievementService.findAchievement(meta).orElseThrow();
        assertEquals(Rarity.COMMON, updated.condition().rarityScope());
        assertEquals(2, updated.condition().currentValue());
        assertEquals(3, updated.condition().targetValue());
    }

    @Test
    void rarityScopedCascadeCanUseACompletedMetaAsAnotherMatch() {
        long firstMeta = createScopedMeta("普通单成就", 1, Rarity.COMMON, Rarity.COMMON);
        long secondMeta = createScopedMeta("普通双成就", 2, Rarity.COMMON, Rarity.COMMON);
        long starter = createManual("普通起点", Rarity.COMMON);

        List<Achievement> completions =
                achievementService.completeAchievementWithCascade(starter, CompletionTrigger.MANUAL);
        assertEquals(List.of(starter, firstMeta, secondMeta),
                completions.stream().map(Achievement::id).toList());
        assertTrue(achievementService.findAchievement(firstMeta).orElseThrow().completed());
        assertTrue(achievementService.findAchievement(secondMeta).orElseThrow().completed());
    }

    @Test
    void rarityScopeIsIgnoredForCounterConditions() {
        long counter = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "带范围的累计", "范围测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, 4, "次", Rarity.RARE)));
        Achievement achievement = achievementService.findAchievement(counter).orElseThrow();
        assertNull(achievement.condition().rarityScope());
        assertEquals(ConditionType.COUNTER, achievement.condition().type());
    }

    @Test
    void targetEditMustExceedCurrentAchievementCount() {
        long meta = createMeta("目标编辑", 5);
        long first = createManual("目标编辑 1");
        long second = createManual("目标编辑 2");
        achievementService.completeAchievement(first, CompletionTrigger.MANUAL);
        achievementService.completeAchievement(second, CompletionTrigger.MANUAL);
        assertEquals(2, current(meta));

        ValidationException error = assertThrows(ValidationException.class,
                () -> achievementService.updateAchievement(meta, draft("目标编辑", 2)));
        assertTrue(error.getMessage().contains("当前已解锁成就数"));

        achievementService.updateAchievement(meta, draft("目标编辑", 4));
        Achievement updated = achievementService.findAchievement(meta).orElseThrow();
        assertEquals(2, updated.condition().currentValue());
        assertEquals(4, updated.condition().targetValue());
    }

    @Test
    void switchingConditionTypesDerivesOrResetsProgress() {
        long alreadyCompleted = createManual("类型切换基准");
        achievementService.completeAchievement(alreadyCompleted, CompletionTrigger.MANUAL);
        long id = createCounter("类型切换", 5);
        achievementService.recordProgress(id, 3);
        assertEquals(3, current(id));

        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "类型切换", "切换测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, 2, "本")));
        Achievement meta = achievementService.findAchievement(id).orElseThrow();
        assertEquals(ConditionType.ACHIEVEMENT_COUNT, meta.condition().type());
        assertEquals(1, meta.condition().currentValue());
        assertEquals("个", meta.condition().unit());

        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "类型切换", "切换测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, 4, "次")));
        Achievement counter = achievementService.findAchievement(id).orElseThrow();
        assertEquals(ConditionType.COUNTER, counter.condition().type());
        assertEquals(0, counter.condition().currentValue());
        assertEquals("次", counter.condition().unit());
    }

    @Test
    void controllerCascadeNotifiesEveryUnlockAndClearsGeneratedHotkeys() {
        long firstMeta = createMeta("元成就一", 1);
        long secondMeta = createMeta("元成就二", 2);
        long starter = createManual("触发成就");
        KeyCombo firstCombo = new KeyCombo(
                KeyCombo.MOD_CONTROL | KeyCombo.MOD_ALT, 0x7B, "F12");
        KeyCombo secondCombo = new KeyCombo(
                KeyCombo.MOD_CONTROL | KeyCombo.MOD_SHIFT, 0x7A, "F11");
        hotkeyService.setBinding(firstMeta, firstCombo);
        hotkeyService.setBinding(secondMeta, secondCombo);
        List<NotificationSpec> notifications = new ArrayList<>();
        int[] changes = new int[1];

        AchievementController controller =
                new AchievementController(achievementService, hotkeyService);
        controller.setNotificationSink(notifications::add);
        controller.addChangeListener(() -> changes[0]++);
        try {
            assertTrue(controller.completeAchievement(starter, CompletionTrigger.MANUAL));

            assertEquals(1, changes[0]);
            assertEquals(3, notifications.size());
            assertEquals(List.of("触发成就", "元成就一", "元成就二"),
                    notifications.stream().map(NotificationSpec::title).toList());
            assertTrue(controller.hotkeyFor(firstMeta).isEmpty());
            assertTrue(controller.hotkeyFor(secondMeta).isEmpty());
            assertEquals(CompletionTrigger.AUTOMATIC,
                    controller.findAchievement(firstMeta).orElseThrow().completion().trigger());
            assertEquals(CompletionTrigger.AUTOMATIC,
                    controller.findAchievement(secondMeta).orElseThrow().completion().trigger());
        } finally {
            controller.close();
        }
    }

    @Test
    void counterCompletionCascadesIntoMetaConditionAndNotifiesBoth() {
        long meta = createMeta("累计完成后解锁", 1);
        long counter = createCounter("累计目标", 2);
        List<NotificationSpec> notifications = new ArrayList<>();
        int[] changes = new int[1];

        AchievementController controller =
                new AchievementController(achievementService, hotkeyService);
        controller.setNotificationSink(notifications::add);
        controller.addChangeListener(() -> changes[0]++);
        try {
            assertTrue(controller.recordProgress(counter, 2));

            assertEquals(1, changes[0]);
            assertEquals(2, notifications.size());
            assertEquals(List.of("累计目标", "累计完成后解锁"),
                    notifications.stream().map(NotificationSpec::title).toList());
            assertEquals(CompletionTrigger.AUTOMATIC,
                    controller.findAchievement(meta).orElseThrow().completion().trigger());
            assertEquals(1, controller.findAchievement(meta).orElseThrow()
                    .condition().currentValue());
        } finally {
            controller.close();
        }
    }

    private long createManual(String title) {
        return createManual(title, Rarity.COMMON);
    }

    private long createManual(String title, Rarity rarity) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "元成就测试。", rarity, false));
    }

    private long createScopedMeta(String title, int target, Rarity rarityScope, Rarity rarity) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "元成就测试。", rarity, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, target, "个", rarityScope)));
    }

    private AchievementDraft scopedDraft(String title, int target, Rarity rarityScope) {
        return new AchievementDraft(
                categoryId("创造"), title, "元成就测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, target, "个", rarityScope));
    }

    private long createCounter(String title, int target) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "元成就测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, target, "次")));
    }

    private long createMeta(String title, int target) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "元成就测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, target, "个")));
    }

    private AchievementDraft draft(String title, int target) {
        return new AchievementDraft(
                categoryId("创造"), title, "元成就测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, target, "个"));
    }

    private int current(long id) {
        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        AchievementCondition condition = achievement.condition();
        return condition == null ? -1 : condition.currentValue();
    }

    private long categoryId(String name) {
        return categoryService.listCategories().stream()
                .filter(category -> category.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }
}

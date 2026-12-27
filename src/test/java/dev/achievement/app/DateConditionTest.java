package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.domain.Achievement;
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
import java.time.LocalDate;
import java.time.ZoneId;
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

class DateConditionTest {
    private static final Instant START = Instant.parse("2026-12-21T10:00:00Z");

    @TempDir
    Path tempDir;

    private MutableClock clock;
    private Database database;
    private CategoryService categoryService;
    private AchievementService achievementService;
    private HotkeyBindingService hotkeyService;
    private ConditionRepository conditionRepository;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(START, ZoneOffset.UTC);
        database = Database.open(tempDir.resolve("achievements.db"));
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
    void dateConditionPersistsWithNormalizedFields() {
        LocalDate target = LocalDate.of(2026, 12, 25);
        long id = createDate("日期成就", target, Rarity.COMMON, false);

        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        assertTrue(achievement.automatic());
        assertEquals(ConditionType.DATE, achievement.condition().type());
        assertEquals(1, achievement.condition().targetValue());
        assertEquals(0, achievement.condition().currentValue());
        assertEquals("", achievement.condition().unit());
        assertNull(achievement.condition().rarityScope());
        assertEquals(target, achievement.condition().targetDate());

        assertEquals(achievement.condition(),
                conditionRepository.findByAchievement(id).orElseThrow());
    }

    @Test
    void dateTargetMustBeAfterTodayForIncompleteConditions() {
        LocalDate today = LocalDate.of(2026, 12, 21);
        assertThrows(ValidationException.class,
                () -> createDate("今天不合法", today, Rarity.COMMON, false));
        assertThrows(ValidationException.class,
                () -> createDate("过去不合法", today.minusDays(1), Rarity.COMMON, false));

        long id = createDate("未来日期", today.plusDays(2), Rarity.COMMON, false);
        assertThrows(ValidationException.class,
                () -> updateDate(id, "未来日期", today));
        assertThrows(ValidationException.class,
                () -> updateDate(id, "未来日期", today.minusDays(1)));

        LocalDate later = today.plusDays(4);
        updateDate(id, "未来日期", later);
        assertEquals(later, achievementService.findAchievement(id).orElseThrow()
                .condition().targetDate());
    }

    @Test
    void sameDayConditionWaitsForTheChosenMinute() {
        var date = LocalDate.of(2026, 12, 21);
        var time = java.time.LocalTime.of(10, 7);
        var draft = new ConditionDraft(ConditionType.DATE, 1, "", null, date, time);
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "定时解锁", "", Rarity.COMMON, false, draft));
        assertEquals(time, conditionRepository.findByAchievement(id).orElseThrow().targetTime());
        clock.set(Instant.parse("2026-12-21T10:06:59Z"));
        assertTrue(achievementService.completeDueDateConditions().isEmpty());
        clock.set(Instant.parse("2026-12-21T10:07:00Z"));
        assertEquals(id, achievementService.completeDueDateConditions().getFirst().id());
        assertTrue(achievementService.completeDueDateConditions().isEmpty());
    }

    @Test
    void dateConditionCannotRecordProgress() {
        long id = createDate("日期不能手动记", LocalDate.of(2026, 12, 25), Rarity.COMMON, false);
        ValidationException error = assertThrows(ValidationException.class,
                () -> achievementService.recordProgress(id, 1));
        assertTrue(error.getMessage().contains("不能手动记录进度"));
        assertEquals(ConditionType.DATE,
                achievementService.findAchievement(id).orElseThrow().condition().type());
    }

    @Test
    void dateCompletesWhenCalendarDateArrivesButNotBefore() {
        long id = createDate("到期成就", LocalDate.of(2026, 12, 25), Rarity.COMMON, false);
        clock.set(Instant.parse("2026-12-24T23:59:00Z"));
        assertTrue(achievementService.completeDueDateConditions().isEmpty());
        assertFalse(achievementService.findAchievement(id).orElseThrow().completed());

        clock.set(Instant.parse("2026-12-25T00:00:00Z"));
        List<Achievement> completions = achievementService.completeDueDateConditions();
        assertEquals(List.of(id), completions.stream().map(Achievement::id).toList());
        Achievement completed = achievementService.findAchievement(id).orElseThrow();
        assertTrue(completed.completed());
        assertEquals(CompletionTrigger.AUTOMATIC, completed.completion().trigger());
        assertEquals(clock.instant(), completed.completion().completedAt());
        assertTrue(achievementService.completeDueDateConditions().isEmpty());
    }

    @Test
    void manualCompletionBeforeDatePreventsAutomaticCompletion() {
        long id = createDate("提前手动完成", LocalDate.of(2026, 12, 25), Rarity.COMMON, false);
        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));

        clock.set(Instant.parse("2026-12-25T00:00:00Z"));
        assertTrue(achievementService.completeDueDateConditions().isEmpty());
        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        assertEquals(CompletionTrigger.MANUAL, achievement.completion().trigger());
    }

    @Test
    void hiddenDateConditionRevealsAtDueDate() {
        LocalDate target = LocalDate.of(2026, 12, 25);
        long id = createDate("隐藏日期成就", target, Rarity.RARE, true);
        assertTrue(achievementService.findAchievement(id).orElseThrow().concealed());

        clock.set(Instant.parse("2026-12-25T00:00:00Z"));
        List<Achievement> completions = achievementService.completeDueDateConditions();
        assertEquals(1, completions.size());
        Achievement completed = completions.get(0);
        assertFalse(completed.concealed());
        assertTrue(completed.hidden());
        assertEquals("隐藏日期成就", completed.title());
    }

    @Test
    void dateCompletionCascadesIntoMetaConditionsAndNotifies() {
        long meta = createMeta("日期触发的元成就", 1);
        long date = createDate("日期触发", LocalDate.of(2026, 12, 25), Rarity.COMMON, false);
        hotkeyService.setBinding(meta, new KeyCombo(
                KeyCombo.MOD_CONTROL | KeyCombo.MOD_ALT, 0x7B, "F12"));
        List<NotificationSpec> notifications = new ArrayList<>();
        int[] changes = new int[1];

        AchievementController controller =
                new AchievementController(achievementService, hotkeyService);
        controller.setNotificationSink(notifications::add);
        controller.addChangeListener(() -> changes[0]++);
        try {
            clock.set(Instant.parse("2026-12-25T00:00:00Z"));
            assertEquals(2, controller.processDueDateConditions());

            assertEquals(1, changes[0]);
            assertEquals(2, notifications.size());
            assertEquals(List.of("日期触发", "日期触发的元成就"),
                    notifications.stream().map(NotificationSpec::title).toList());
            assertTrue(controller.findAchievement(meta).orElseThrow().completed());
            assertEquals(CompletionTrigger.AUTOMATIC,
                    controller.findAchievement(meta).orElseThrow().completion().trigger());
            assertTrue(controller.hotkeyFor(meta).isEmpty());
            assertEquals(0, controller.processDueDateConditions());
        } finally {
            controller.close();
        }
    }

    @Test
    void completedDateConditionCanBeEditedWithoutRetriggering() {
        long id = createDate("可编辑的日期", LocalDate.of(2026, 12, 25), Rarity.COMMON, false);
        assertTrue(achievementService.completeAchievement(id, CompletionTrigger.MANUAL));

        updateDate(id, "可编辑的日期", LocalDate.of(2020, 1, 1));
        Achievement achievement = achievementService.findAchievement(id).orElseThrow();
        assertTrue(achievement.completed());
        assertEquals(CompletionTrigger.MANUAL, achievement.completion().trigger());
        assertEquals(LocalDate.of(2020, 1, 1), achievement.condition().targetDate());
    }

    @Test
    void switchingBetweenDateAndOtherConditionTypesUsesExpectedProgress() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "切换日期", "", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, 5, "次")));
        achievementService.recordProgress(id, 2);

        LocalDate target = LocalDate.of(2026, 12, 25);
        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "切换日期", "", Rarity.COMMON, false,
                ConditionDraft.date(target)));
        Achievement date = achievementService.findAchievement(id).orElseThrow();
        assertEquals(ConditionType.DATE, date.condition().type());
        assertEquals(0, date.condition().currentValue());
        assertEquals(target, date.condition().targetDate());

        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "切换日期", "", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, 4, "次")));
        Achievement counter = achievementService.findAchievement(id).orElseThrow();
        assertEquals(ConditionType.COUNTER, counter.condition().type());
        assertEquals(0, counter.condition().currentValue());
        assertNull(counter.condition().targetDate());
    }

    private long createDate(String title, LocalDate date, Rarity rarity, boolean hidden) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "日期条件测试。", rarity, hidden,
                ConditionDraft.date(date)));
    }

    private long createMeta(String title, int target) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "日期条件测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, target, "个")));
    }

    private void updateDate(long id, String title, LocalDate date) {
        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), title, "日期条件测试。", Rarity.COMMON, false,
                ConditionDraft.date(date)));
    }

    private long categoryId(String name) {
        return categoryService.listCategories().stream()
                .filter(category -> category.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        void set(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}

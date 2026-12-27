package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.KeyCombo;
import dev.achievement.app.domain.Rarity;
import dev.achievement.app.platform.NotificationPosition;
import dev.achievement.app.platform.NotificationRarity;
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
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Stage2ServicesTest {
    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final KeyCombo FIRST = new KeyCombo(
            KeyCombo.MOD_CONTROL | KeyCombo.MOD_ALT, 0x78, "F9");
    private static final KeyCombo SECOND = new KeyCombo(
            KeyCombo.MOD_CONTROL | KeyCombo.MOD_SHIFT, 0x7A, "F11");

    @TempDir
    Path tempDir;

    private Database database;
    private CategoryService categoryService;
    private AchievementService achievementService;
    private HotkeyBindingService hotkeyService;
    private HotkeyRepository hotkeyRepository;

    @BeforeEach
    void setUp() {
        database = Database.open(tempDir.resolve("achievements.db"));
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CategoryRepository categoryRepository = new CategoryRepository(database);
        AchievementRepository achievementRepository = new AchievementRepository(database);
        hotkeyRepository = new HotkeyRepository(database);
        ConditionRepository conditionRepository = new ConditionRepository(database);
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
    void keyComboNamesModifiersAndRegistersWithNoRepeat() {
        KeyCombo combo = new KeyCombo(
                KeyCombo.MOD_CONTROL | KeyCombo.MOD_ALT | KeyCombo.MOD_SHIFT,
                0x78,
                "F9");
        assertEquals("Ctrl + Alt + Shift + F9", combo.displayName());
        assertTrue(combo.hasModifier());
        assertEquals(combo.modifiers() | KeyCombo.MOD_NOREPEAT, combo.registrationModifiers());
        assertThrows(IllegalArgumentException.class, () -> new KeyCombo(KeyCombo.MOD_CONTROL, 0, "F9"));
    }

    @Test
    void hotkeyBindingPersistsAndCanBeCleared() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "快捷键成就", "使用快捷键完成。", Rarity.COMMON, false));

        hotkeyService.setBinding(id, FIRST);
        assertEquals(FIRST, hotkeyService.findBinding(id).orElseThrow());
        assertEquals(Map.of(id, FIRST), hotkeyService.listBindings());

        hotkeyService.clearBinding(id);
        assertTrue(hotkeyService.findBinding(id).isEmpty());
    }

    @Test
    void hotkeyCombinationIsUniqueAcrossAchievements() {
        long first = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "第一个", "", Rarity.COMMON, false));
        long second = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "第二个", "", Rarity.COMMON, false));

        hotkeyService.setBinding(first, FIRST);
        ValidationException error = assertThrows(ValidationException.class,
                () -> hotkeyService.setBinding(second, FIRST));
        assertTrue(error.getMessage().contains("其他成就"));
        assertTrue(hotkeyService.findBinding(second).isEmpty());
    }

    @Test
    void completedAchievementCannotReceiveHotkey() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "已经完成", "", Rarity.RARE, false));
        achievementService.completeAchievement(id, CompletionTrigger.MANUAL);

        assertThrows(ValidationException.class, () -> hotkeyService.setBinding(id, SECOND));
    }

    @Test
    void completedOrMissingAchievementBindingsArePruned() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "待清理", "", Rarity.COMMON, false));
        hotkeyService.setBinding(id, FIRST);
        achievementService.completeAchievement(id, CompletionTrigger.HOTKEY);

        Map<Long, KeyCombo> valid = hotkeyService.pruneInvalidBindings();
        assertTrue(valid.isEmpty());
        assertTrue(hotkeyService.listBindings().isEmpty());
    }

    @Test
    void deletingAchievementCascadesItsHotkey() {
        long id = achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), "删除我", "", Rarity.COMMON, false));
        hotkeyService.setBinding(id, FIRST);
        achievementService.deleteAchievement(id);

        assertTrue(hotkeyRepository.findByAchievement(id).isEmpty());
    }

    @Test
    void controllerCompletionNotifiesOnceAndClearsHotkey() {
        Achievement rare = findByTitle("独立开发者");
        hotkeyService.setBinding(rare.id(), FIRST);
        List<NotificationSpec> notifications = new ArrayList<>();
        int[] changes = new int[1];

        AchievementController controller =
                new AchievementController(achievementService, hotkeyService);
        controller.setNotificationSink(notifications::add);
        controller.addChangeListener(() -> changes[0]++);
        try {
            assertTrue(controller.completeAchievement(rare.id(), CompletionTrigger.HOTKEY));
            assertFalse(controller.completeAchievement(rare.id(), CompletionTrigger.HOTKEY));

            assertEquals(1, notifications.size());
            NotificationSpec spec = notifications.get(0);
            assertEquals(NotificationRarity.RARE, spec.rarity());
            assertEquals(NotificationPosition.BOTTOM_RIGHT, spec.position());
            assertEquals("独立开发者", spec.title());
            assertEquals(1, changes[0]);
            assertTrue(controller.hotkeyFor(rare.id()).isEmpty());
        } finally {
            controller.close();
        }
    }

    private long categoryId(String name) {
        return categoryService.listCategories().stream()
                .filter(category -> category.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private Achievement findByTitle(String title) {
        return achievementService.listAchievements().stream()
                .filter(achievement -> achievement.title().equals(title))
                .findFirst()
                .orElseThrow();
    }
}

package dev.achievement.app;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.ProgressHistoryRepository;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.ConditionDraft;
import dev.achievement.app.domain.ConditionType;
import dev.achievement.app.domain.ProgressHistoryEntry;
import dev.achievement.app.domain.Rarity;
import dev.achievement.app.service.AchievementService;
import dev.achievement.app.service.CategoryService;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressHistoryTest {
    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

    @TempDir
    Path tempDir;

    private Database database;
    private CategoryService categoryService;
    private AchievementService achievementService;
    private ProgressHistoryRepository historyRepository;

    @BeforeEach
    void setUp() {
        database = Database.open(tempDir.resolve("achievements.db"));
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        CategoryRepository categoryRepository = new CategoryRepository(database);
        AchievementRepository achievementRepository = new AchievementRepository(database);
        ConditionRepository conditionRepository = new ConditionRepository(database);
        historyRepository = new ProgressHistoryRepository(database);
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
    void progressChangesAreRecordedNewestFirst() {
        long id = createCounter("历史顺序", 10);
        achievementService.recordProgress(id, 3);
        achievementService.recordProgress(id, 7);

        List<ProgressHistoryEntry> history = achievementService.progressHistory(id);
        assertEquals(2, history.size());
        ProgressHistoryEntry newest = history.get(0);
        ProgressHistoryEntry oldest = history.get(1);
        assertEquals(3, newest.beforeValue());
        assertEquals(7, newest.afterValue());
        assertFalse(newest.completed());
        assertEquals(0, oldest.beforeValue());
        assertEquals(3, oldest.afterValue());
        assertFalse(oldest.completed());
        assertEquals(NOW, newest.recordedAt());
    }

    @Test
    void sameProgressDoesNotCreateDuplicateHistory() {
        long id = createCounter("重复值", 10);
        achievementService.recordProgress(id, 3);
        achievementService.recordProgress(id, 3);
        assertEquals(1, achievementService.progressHistory(id).size());
    }

    @Test
    void reachingTargetRecordsCompletedAndClampsValue() {
        long id = createCounter("完成记录", 5);
        achievementService.recordProgress(id, 9);

        List<ProgressHistoryEntry> history = achievementService.progressHistory(id);
        assertEquals(1, history.size());
        ProgressHistoryEntry entry = history.get(0);
        assertEquals(0, entry.beforeValue());
        assertEquals(5, entry.afterValue());
        assertTrue(entry.completed());
        assertTrue(achievementService.findAchievement(id).orElseThrow().completed());
    }

    @Test
    void downwardCorrectionIsRecorded() {
        long id = createCounter("向下修正", 10);
        achievementService.recordProgress(id, 7);
        achievementService.recordProgress(id, 4);

        ProgressHistoryEntry newest = achievementService.progressHistory(id).get(0);
        assertEquals(7, newest.beforeValue());
        assertEquals(4, newest.afterValue());
        assertFalse(newest.completed());
    }

    @Test
    void manualCompletionDoesNotAddProgressHistory() {
        long id = createCounter("手动完成", 10);
        achievementService.recordProgress(id, 3);
        achievementService.completeAchievement(id, CompletionTrigger.MANUAL);
        assertEquals(1, achievementService.progressHistory(id).size());
        assertEquals(3, achievementService.progressHistory(id).get(0).afterValue());
    }

    @Test
    void targetEditKeepsProgressHistory() {
        long id = createCounter("修改目标", 10);
        achievementService.recordProgress(id, 3);
        achievementService.updateAchievement(id, draft(categoryId("创造"), 8));

        List<ProgressHistoryEntry> history = achievementService.progressHistory(id);
        assertEquals(1, history.size());
        assertEquals(3, history.get(0).afterValue());
    }

    @Test
    void removingConditionDeletesProgressHistory() {
        long id = createCounter("移除条件", 10);
        achievementService.recordProgress(id, 3);
        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "移除条件", "", Rarity.COMMON, false));

        assertTrue(achievementService.progressHistory(id).isEmpty());
    }

    @Test
    void changingConditionTypeDeletesProgressHistory() {
        long id = createCounter("切换类型", 10);
        achievementService.recordProgress(id, 3);
        achievementService.updateAchievement(id, new AchievementDraft(
                categoryId("创造"), "切换类型", "", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT, 2, "个")));

        assertTrue(achievementService.progressHistory(id).isEmpty());
        assertEquals(ConditionType.ACHIEVEMENT_COUNT,
                achievementService.findAchievement(id).orElseThrow().condition().type());
    }

    @Test
    void deletingAchievementCascadesProgressHistory() {
        long id = createCounter("删除历史", 10);
        achievementService.recordProgress(id, 3);
        achievementService.deleteAchievement(id);
        assertTrue(historyRepository.findByAchievement(id).isEmpty());
    }

    private long createCounter(String title, int target) {
        return achievementService.createAchievement(new AchievementDraft(
                categoryId("创造"), title, "进度历史测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, target, "次")));
    }

    @Test
    void repeatedCrossDatabaseMergeKeepsNamesHistoryLinksAndPermanentCompletion() throws Exception {
        long id = createCounter("同名", 10);
        long parent = createCounter("同名", 12);
        new dev.achievement.app.data.MapLinks(database).set(id, parent);
        achievementService.recordProgress(id, 6);
        achievementService.recordProgress(id, 3);
        Path old = tempDir.resolve("old.json");
        achievementService.exportJson(old);
        achievementService.recordProgress(id, 10);
        Path latest = tempDir.resolve("latest.json");
        achievementService.exportJson(latest);
        try (var other = Database.open(tempDir.resolve("other.db"))) {
            var service = new AchievementService(other, new AchievementRepository(other),
                    new CategoryRepository(other), new ConditionRepository(other), Clock.systemUTC());
            service.createAchievement(new AchievementDraft(1, "同名", "", Rarity.COMMON, false, null));
            assertEquals(2, service.importJson(latest).added());
            assertEquals(0, service.importJson(latest).added());
            assertEquals(0, service.importJson(old).added());
            var links = new dev.achievement.app.data.MapLinks(other).read();
            assertEquals(1, links.size());
            long child = links.keySet().iterator().next();
            assertTrue(service.findAchievement(child).orElseThrow().completed());
            assertFalse(service.findAchievement(links.get(child)).orElseThrow().completed());
            assertEquals(List.of(10,3,6), service.progressHistory(child).stream().map(ProgressHistoryEntry::afterValue).toList());
            assertEquals(3, service.listAchievements().stream().filter(a -> a.title().equals("同名")).count());
        }
    }

    @Test
    void invalidReferenceRollsBackWholeImport() throws Exception {
        long child = createCounter("新增", 5);
        new dev.achievement.app.data.MapLinks(database).set(child, 1L);
        Path file = tempDir.resolve("broken.json");
        achievementService.exportJson(file);
        java.nio.file.Files.writeString(file, java.nio.file.Files.readString(file).replace("\"parent\":1", "\"parent\":9999"));
        achievementService.deleteAchievement(child);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> achievementService.importJson(file));
        assertTrue(achievementService.listAchievements().stream().noneMatch(a -> a.title().equals("新增")));
    }

    @Test
    void customIconRoundTripsAsOriginalAnimatedGif() throws Exception {
        Path image=tempDir.resolve("motion.gif");
        try (var stream=getClass().getResourceAsStream("/icon-motion.gif")) {
            java.nio.file.Files.copy(stream,image);
        }
        String icon=dev.achievement.app.domain.AchievementIcon.fromFile(image);
        var draft=new AchievementDraft(1,"自选图标","",Rarity.COMMON,true,null,icon);
        long id=achievementService.createAchievement(draft);
        java.nio.file.Files.delete(image);
        assertTrue(achievementService.findAchievement(id).orElseThrow().concealed());
        Path file=tempDir.resolve("icons.json");
        achievementService.exportJson(file);
        try(var other=Database.open(tempDir.resolve("dest.db"))) {
            var service=new AchievementService(other,new AchievementRepository(other),new CategoryRepository(other),
                    new ConditionRepository(other),Clock.systemUTC());
            assertEquals(1,service.importJson(file).added());
            var imported=service.listAchievements().stream().filter(a -> a.title().equals("自选图标")).findFirst().orElseThrow();
            assertEquals(icon,imported.icon());
            service.updateAchievement(imported.id(),new AchievementDraft(1,"自选图标","",Rarity.COMMON,true,null,"星辰"));
            service.importJson(file);
            assertEquals("星辰",service.findAchievement(imported.id()).orElseThrow().icon());
            service.updateAchievement(imported.id(),new AchievementDraft(1,"自选图标","",Rarity.COMMON,true,null,""));
            org.junit.jupiter.api.Assertions.assertNull(service.findAchievement(imported.id()).orElseThrow().icon());
        }
    }

    @Test
    void invalidImageLeavesExistingAchievementIntact() {
        long id=createCounter("保留",10);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,()->
                achievementService.updateAchievement(id,new AchievementDraft(1,"改名","",Rarity.COMMON,false,null,"image:AAAA")));
        assertEquals("保留",achievementService.findAchievement(id).orElseThrow().title());
    }

    @Test
    void correctingEarlierTotalRepairsNextDeltaOnly() {
        long id = createCounter("旧记录", 10);
        for (int value : List.of(2, 6, 8)) achievementService.recordProgress(id, value);
        var original = achievementService.progressHistory(id);
        var result = achievementService.correctProgress(id, original.get(1), 4);
        assertEquals(8, result.after().condition().currentValue());
        var entries = achievementService.progressHistory(id);
        assertEquals(3, entries.size());
        assertEquals(4, entries.get(0).beforeValue());
        assertEquals(4, entries.get(1).afterValue());
        assertEquals(original.get(1).recordedAt(), entries.get(1).recordedAt());
        assertEquals(original.get(2), entries.get(2));
    }

    @Test
    void latestCorrectionCanUnlockAndCascadeExactlyOnce() {
        long id = createCounter("最新记录", 10);
        long meta = achievementService.createAchievement(new AchievementDraft(1,"首次","",Rarity.COMMON,false,
                new ConditionDraft(ConditionType.ACHIEVEMENT_COUNT,1)));
        achievementService.recordProgress(id, 5);
        var first = achievementService.progressHistory(id).getFirst();
        assertEquals(3, achievementService.correctProgress(id, first, 3).after().condition().currentValue());
        var fixed = achievementService.progressHistory(id).getFirst();
        var result = achievementService.correctProgress(id, fixed, 15);
        assertEquals(2, result.completions().size());
        assertTrue(achievementService.findAchievement(meta).orElseThrow().completed());
        var finalEntry = achievementService.progressHistory(id).getFirst();
        assertTrue(finalEntry.completed());
        assertEquals(10, finalEntry.afterValue());
        assertEquals(first.id(), finalEntry.id());
        assertTrue(achievementService.correctProgress(id, finalEntry, 1).completions().isEmpty());
        assertEquals(result.after(), achievementService.findAchievement(id).orElseThrow());
        assertEquals(1, achievementService.progressHistory(id).getFirst().afterValue());
    }

    @Test
    void manualCompletionStaysFrozenWhenCorrected() {
        long id = createCounter("提前完成", 10);
        achievementService.recordProgress(id, 3);
        achievementService.completeAchievement(id, CompletionTrigger.MANUAL);
        var before = achievementService.findAchievement(id).orElseThrow();
        var entry = achievementService.progressHistory(id).getFirst();
        assertEquals(before, achievementService.correctProgress(id, entry, 0).after());
        assertEquals(0, achievementService.progressHistory(id).getFirst().afterValue());
        assertFalse(achievementService.completeAchievement(id, CompletionTrigger.AUTOMATIC));
    }

    @Test
    void rejectsStaleForeignAndInvalidCorrections() {
        long id = createCounter("校验", 10);
        long other = createCounter("另一条", 10);
        achievementService.recordProgress(id, 2);
        var entry = achievementService.progressHistory(id).getFirst();
        var invalid = dev.achievement.app.service.ValidationException.class;
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () -> achievementService.correctProgress(other, entry, 9));
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () -> achievementService.correctProgress(id, entry, -1));
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () -> achievementService.correctProgress(id, entry, 1000001));
        achievementService.correctProgress(id, entry, 4);
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () -> achievementService.correctProgress(id, entry, 10));
        assertEquals(4, achievementService.findAchievement(id).orElseThrow().condition().currentValue());
    }

    private AchievementDraft draft(long categoryId, int target) {
        return new AchievementDraft(
                categoryId, "修改目标", "进度历史测试。", Rarity.COMMON, false,
                new ConditionDraft(ConditionType.COUNTER, target, "次"));
    }

    private long categoryId(String name) {
        return categoryService.listCategories().stream()
                .filter(category -> category.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }
}

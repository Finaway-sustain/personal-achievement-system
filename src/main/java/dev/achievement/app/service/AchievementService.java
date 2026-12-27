package dev.achievement.app.service;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.CategoryRepository;
import dev.achievement.app.data.ConditionRepository;
import dev.achievement.app.data.Database;
import dev.achievement.app.data.ProgressHistoryRepository;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementCondition;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.ConditionDraft;
import dev.achievement.app.domain.ConditionType;
import dev.achievement.app.domain.ProgressHistoryEntry;
import dev.achievement.app.domain.Rarity;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class AchievementService {
    private final Database database;
    private final AchievementRepository achievements;
    private final CategoryRepository categories;
    private final ConditionRepository conditions;
    private final ProgressHistoryRepository history;
    private final Clock clock;

    public AchievementService(Database database, AchievementRepository achievements,
                              CategoryRepository categories, ConditionRepository conditions,
                              Clock clock) {
        this(database, achievements, categories, conditions,
                new ProgressHistoryRepository(database), clock);
    }

    public AchievementService(Database database, AchievementRepository achievements,
                              CategoryRepository categories, ConditionRepository conditions,
                              ProgressHistoryRepository history, Clock clock) {
        this.database = database;
        this.achievements = achievements;
        this.categories = categories;
        this.conditions = conditions;
        this.history = history;
        this.clock = clock;
    }

    public record ProgressResult(
            Achievement before,
            Achievement after,
            boolean newlyCompleted,
            List<Achievement> completions
    ) {
    }

    public void exportJson(java.nio.file.Path path) {
        new dev.achievement.app.data.JsonTransfer(database).exportFile(path);
    }

    public record MergeResult(int added, List<Achievement> completed) {}

    public MergeResult importJson(java.nio.file.Path file) throws java.io.IOException {
        String json = java.nio.file.Files.readString(file);
        var before = new java.util.HashSet<Long>();
        var added = new int[1];
        var completed = new ArrayList<Achievement>();
        database.inTransaction(() -> {
            for (var a : achievements.findAll()) if (a.completed()) before.add(a.id());
            added[0] = new dev.achievement.app.data.JsonTransfer(database).merge(json);
            Instant now = clock.instant();
            for (var a : achievements.findAll()) {
                var condition = a.condition();
                if (!a.completed() && condition != null && condition.type().dateBased()
                        && !condition.targetDateTime().isAfter(java.time.LocalDateTime.now(clock))) {
                    achievements.insertCompletion(a.id(), now, CompletionTrigger.AUTOMATIC);
                }
            }
            completeGeneratedConditions(now);
            for (var a : achievements.findAll()) if (a.completed() && !before.contains(a.id())) completed.add(a);
        });
        return new MergeResult(added[0], List.copyOf(completed));
    }

    public List<Achievement> listAchievements() {
        return achievements.findAll();
    }

    public Optional<Achievement> findAchievement(long id) {
        return achievements.findById(id);
    }

    public long createAchievement(AchievementDraft draft) {
        AchievementDraft normalized = validate(draft, null);
        Instant now = clock.instant();
        long[] id = new long[1];
        database.inTransaction(() -> {
            id[0] = achievements.insert(
                    normalized.categoryId(),
                    normalized.title(),
                    normalized.description(),
                    normalized.rarity(),
                    normalized.hidden(),
                    false,
                    now
            );
            achievements.setIcon(id[0],normalized.icon());
            if (normalized.condition() != null) {
                int current = conditionCurrent(normalized.condition(), null, id[0]);
                conditions.insert(id[0], normalized.condition(), current, now);
            }
        });
        return id[0];
    }

    public void updateAchievement(long id, AchievementDraft draft) {
        Achievement existing = achievements.findById(id)
                .orElseThrow(() -> new ValidationException("成就不存在"));
        if (existing.builtin()) {
            throw new ValidationException("默认成就是只读内容，只能删除，不能编辑");
        }
        AchievementDraft normalized = validate(draft, existing);
        Instant now = clock.instant();
        boolean clearHistory = existing.condition() != null
                && (normalized.condition() == null
                || normalized.condition().type() != existing.condition().type());
        database.inTransaction(() -> {
            int changed = achievements.update(
                    id,
                    normalized.categoryId(),
                    normalized.title(),
                    normalized.description(),
                    normalized.rarity(),
                    normalized.hidden(),
                    now
            );
            if (changed != 1) {
                throw new ValidationException("成就不存在或无法修改");
            }
            achievements.setIcon(id,normalized.icon());
            if (normalized.condition() == null) {
                conditions.delete(id);
            } else {
                int current = conditionCurrent(normalized.condition(), existing, id);
                if (existing.condition() == null) {
                    conditions.insert(id, normalized.condition(), current, now);
                } else {
                    int changedCondition =
                            conditions.updateDefinition(id, normalized.condition(), current, now);
                    if (changedCondition != 1) {
                        throw new ValidationException("自动条件不存在");
                    }
                }
            }
            if (clearHistory) {
                history.deleteByAchievement(id);
            }
        });
    }

    public void deleteAchievement(long id) {
        Instant now = clock.instant();
        database.inTransaction(() -> {
            int deleted = achievements.delete(id);
            if (deleted != 1) {
                throw new ValidationException("成就不存在");
            }
            refreshGeneratedProgress(now);
        });
    }

    /**
     * Completion is idempotent: the first completion wins, later attempts do
     * nothing. There is no method that reopens an achievement.
     *
     * @return true only when this call created the requested achievement's
     * completion record
     */
    public boolean completeAchievement(long id, CompletionTrigger trigger) {
        return completeAchievementWithCascade(id, trigger).stream()
                .anyMatch(achievement -> achievement.id() == id);
    }

    /**
     * Completes one achievement and then resolves achievements whose generated
     * completion-count condition became satisfied by that completion. The
     * whole cascade is one database transaction.
     *
     * @return every newly completed achievement, primary first
     */
    public List<Achievement> completeAchievementWithCascade(long id, CompletionTrigger trigger) {
        if (trigger == null) {
            throw new IllegalArgumentException("trigger");
        }
        Achievement existing = achievements.findById(id)
                .orElseThrow(() -> new ValidationException("成就不存在"));
        if (existing.completed()) {
            return List.of();
        }
        Instant now = clock.instant();
        List<Long> completedIds = new ArrayList<>();
        database.inTransaction(() -> {
            if (!achievements.insertCompletion(id, now, trigger)) {
                return;
            }
            completedIds.add(id);
            completedIds.addAll(completeGeneratedConditions(now));
        });
        return reload(completedIds);
    }

    /**
     * Updates a counter condition. If the new value reaches the target, the
     * completion row and the final progress value are committed in one
     * transaction and the completion trigger is {@code AUTOMATIC}. Completion
     * count conditions triggered by that completion are resolved in the same
     * transaction.
     */
    public ProgressResult recordProgress(long id, int newValue) {
        return saveProgress(id, newValue, null);
    }

    public ProgressResult correctProgress(long id, ProgressHistoryEntry entry, int value) {
        return saveProgress(id, value, java.util.Objects.requireNonNull(entry));
    }

    private ProgressResult saveProgress(long id, int newValue, ProgressHistoryEntry edit) {
        if (newValue < 0) {
            throw new ValidationException("进度不能小于 0");
        }
        if (newValue > ConditionDraft.MAX_TARGET) {
            throw new ValidationException("进度不能超过 " + ConditionDraft.MAX_TARGET);
        }
        Achievement before = achievements.findById(id)
                .orElseThrow(() -> new ValidationException("成就不存在"));
        if (before.completed() && edit == null) {
            throw new ValidationException("成就已完成，不能再修改进度");
        }
        AchievementCondition condition = before.condition();
        if (condition == null) {
            throw new ValidationException("这个成就没有自动条件");
        }
        if (!condition.manualProgress()) {
            throw new ValidationException("这个自动条件不能手动记录进度");
        }

        int previousValue = condition.currentValue();
        int storedValue = Math.min(newValue, condition.targetValue());
        Instant now = clock.instant();
        List<Long> completedIds = new ArrayList<>();
        boolean[] primaryCompleted = new boolean[1];
        database.inTransaction(() -> {
            if (edit != null) {
                var entries = history.findByAchievement(id);
                int index = entries.indexOf(edit);
                if (index < 0) throw new ValidationException("记录已变更，请重新打开进度历史");
                if (newValue == edit.afterValue()) return;
                if (index > 0 || before.completed()) {
                    history.correct(edit, index > 0 ? entries.get(index - 1) : null, newValue, false);
                    return;
                }
            }
            int changed = conditions.updateCurrent(id, storedValue, now);
            if (changed != 1) {
                throw new ValidationException("自动条件不存在");
            }
            if (storedValue >= condition.targetValue()
                    && achievements.insertCompletion(id, now, CompletionTrigger.AUTOMATIC)) {
                primaryCompleted[0] = true;
                completedIds.add(id);
                completedIds.addAll(completeGeneratedConditions(now));
            }
            if (edit != null) {
                history.correct(edit, null, storedValue, primaryCompleted[0]);
            } else if (storedValue != previousValue || primaryCompleted[0]) {
                history.insert(id, previousValue, storedValue, primaryCompleted[0], now);
            }
        });
        Achievement after = achievements.findById(id)
                .orElseThrow(() -> new ValidationException("成就不存在"));
        boolean newlyCompleted = completedIds.contains(id);
        return new ProgressResult(before, after, newlyCompleted, reload(completedIds));
    }

    /**
     * Completes every date condition whose calendar date has arrived, then
     * resolves meta conditions unlocked by those completions in one transaction.
     */
    public List<Achievement> completeDueDateConditions() {
        Instant now = clock.instant();
        var localNow = java.time.LocalDateTime.ofInstant(now, clock.getZone());
        List<Long> completedIds = new ArrayList<>();
        database.inTransaction(() -> {
            List<Achievement> due = achievements.findAll().stream()
                    .filter(achievement -> !achievement.completed()
                            && achievement.condition() != null
                            && achievement.condition().type().dateBased()
                            && achievement.condition().targetDate() != null
                            && !achievement.condition().targetDateTime().isAfter(localNow))
                    .sorted(Comparator
                            .comparing((Achievement achievement) ->
                                    achievement.condition().targetDateTime())
                            .thenComparingLong(Achievement::id))
                    .toList();
            for (Achievement achievement : due) {
                if (achievements.insertCompletion(
                        achievement.id(), now, CompletionTrigger.AUTOMATIC)) {
                    completedIds.add(achievement.id());
                }
            }
            if (!completedIds.isEmpty()) {
                completedIds.addAll(completeGeneratedConditions(now));
            }
        });
        return reload(completedIds);
    }

    public List<ProgressHistoryEntry> progressHistory(long achievementId) {
        if (achievements.findById(achievementId).isEmpty()) {
            throw new ValidationException("成就不存在");
        }
        return history.findByAchievement(achievementId);
    }

    /** Number of completed achievements, optionally excluding one achievement. */
    public int completedAchievementCount(Long excludedAchievementId) {
        return completedAchievementCount(excludedAchievementId, null);
    }

    /** Completed achievements in the requested rarity, optionally excluding one achievement. */
    public int completedAchievementCount(Long excludedAchievementId, Rarity rarityScope) {
        return achievements.countCompletedExcluding(
                excludedAchievementId == null ? 0 : excludedAchievementId, rarityScope);
    }

    public CompletionTrigger manualTrigger() {
        return CompletionTrigger.MANUAL;
    }

    private AchievementDraft validate(AchievementDraft draft, Achievement existing) {
        if (draft == null) {
            throw new ValidationException("成就内容不能为空");
        }
        String title = draft.title() == null ? "" : draft.title().trim();
        if (title.isEmpty()) {
            throw new ValidationException("成就名称不能为空");
        }
        if (title.length() > 120) {
            throw new ValidationException("成就名称不能超过 120 个字符");
        }
        String description = draft.description() == null ? "" : draft.description().trim();
        if (description.length() > 2000) {
            throw new ValidationException("成就描述不能超过 2000 个字符");
        }
        if (categories.findById(draft.categoryId()).isEmpty()) {
            throw new ValidationException("请选择有效的分类");
        }
        if (draft.rarity() == null) {
            throw new ValidationException("请选择稀有度");
        }
        ConditionDraft condition = validateCondition(draft.condition(), existing);
        dev.achievement.app.domain.AchievementIcon.validate(draft.icon());
        return new AchievementDraft(
                draft.categoryId(), title, description, draft.rarity(), draft.hidden(), condition, draft.icon());
    }

    private ConditionDraft validateCondition(ConditionDraft draft, Achievement existing) {
        if (draft == null) {
            return null;
        }
        ConditionType type = draft.type();
        if (type == null) {
            throw new ValidationException("自动条件类型无效");
        }
        if (type.dateBased()) {
            LocalDate targetDate = draft.targetDate();
            if (targetDate == null) {
                throw new ValidationException("请选择自动完成日期");
            }
            boolean completed = existing != null && existing.completed();
            if (!completed && !draft.targetDateTime().isAfter(java.time.LocalDateTime.now(clock))) {
                throw new ValidationException("自动完成时间必须晚于现在；如果要结束成就，请使用手动完成");
            }
            return new ConditionDraft(type, 1, "", null, targetDate, draft.targetTime());
        }
        int target = draft.targetValue();
        if (target < 1 || target > ConditionDraft.MAX_TARGET) {
            throw new ValidationException(
                    "目标数量必须是 1 到 " + ConditionDraft.MAX_TARGET + " 之间的整数");
        }
        String unit;
        if (type.generatedFromCompletions()) {
            unit = "个";
        } else {
            unit = draft.unit() == null ? "" : draft.unit().trim();
            if (unit.length() > ConditionDraft.MAX_UNIT_LENGTH) {
                throw new ValidationException(
                        "进度单位不能超过 " + ConditionDraft.MAX_UNIT_LENGTH + " 个字符");
            }
        }
        ConditionDraft normalized = new ConditionDraft(type, target, unit, draft.rarityScope());
        long excludedId = existing == null ? 0 : existing.id();
        int current = conditionCurrent(normalized, existing, excludedId);
        boolean completed = existing != null && existing.completed();
        if (!completed && target <= current) {
            String currentLabel;
            if (type.generatedFromCompletions()) {
                currentLabel = normalized.rarityScope() == null
                        ? "当前已解锁成就数"
                        : "当前已解锁" + normalized.rarityScope().displayName() + "成就数";
            } else {
                currentLabel = "当前进度";
            }
            throw new ValidationException("目标数量必须大于" + currentLabel + " " + current
                    + "；如果要结束成就，请使用手动完成");
        }
        return normalized;
    }

    /**
     * The stored progress that belongs to the proposed condition. Counter
     * progress is preserved unless the condition type changed; generated
     * progress always comes from other achievements' completions.
     */
    private int conditionCurrent(ConditionDraft condition, Achievement existing, long excludedId) {
        if (condition.type().generatedFromCompletions()) {
            if (existing != null && existing.completed() && existing.condition() != null
                    && existing.condition().type().generatedFromCompletions()) {
                return existing.condition().currentValue();
            }
            return achievements.countCompletedExcluding(excludedId, condition.rarityScope());
        }
        if (existing != null && existing.condition() != null
                && existing.condition().type().manualProgress()) {
            return existing.condition().currentValue();
        }
        return 0;
    }

    /**
     * Resolves all incomplete achievement-count conditions, repeatedly, until
     * no further generated completion is triggered. Runs inside a transaction.
     */
    private List<Long> completeGeneratedConditions(Instant now) {
        List<Long> completedIds = new ArrayList<>();
        while (true) {
            List<Achievement> pending = achievements.findAll().stream()
                    .filter(achievement -> !achievement.completed()
                            && achievement.condition() != null
                            && achievement.condition().generatedFromCompletions())
                    .sorted(Comparator
                            .comparingInt((Achievement achievement) ->
                                    achievement.condition().targetValue())
                            .thenComparingLong(Achievement::id))
                    .toList();
            Map<Long, Integer> counts = new HashMap<>();
            for (Achievement achievement : pending) {
                int count = achievements.countCompletedExcluding(
                        achievement.id(), achievement.condition().rarityScope());
                counts.put(achievement.id(), count);
                if (achievement.condition().currentValue() != count) {
                    conditions.updateCurrent(achievement.id(), count, now);
                }
            }
            Achievement next = pending.stream()
                    .filter(achievement -> counts.get(achievement.id())
                            >= achievement.condition().targetValue())
                    .findFirst()
                    .orElse(null);
            if (next == null) {
                break;
            }
            conditions.updateCurrent(next.id(), next.condition().targetValue(), now);
            if (!achievements.insertCompletion(next.id(), now, CompletionTrigger.AUTOMATIC)) {
                throw new ValidationException("自动条件完成记录写入失败");
            }
            completedIds.add(next.id());
        }
        return completedIds;
    }

    /** Recomputes incomplete generated progress after a deletion. No new completion can arise. */
    private void refreshGeneratedProgress(Instant now) {
        for (Achievement achievement : achievements.findAll()) {
            if (!achievement.completed()
                    && achievement.condition() != null
                    && achievement.condition().generatedFromCompletions()) {
                int count = achievements.countCompletedExcluding(
                        achievement.id(), achievement.condition().rarityScope());
                if (achievement.condition().currentValue() != count) {
                    conditions.updateCurrent(achievement.id(), count, now);
                }
            }
        }
    }

    private List<Achievement> reload(List<Long> ids) {
        List<Achievement> result = new ArrayList<>(ids.size());
        for (long id : ids) {
            result.add(achievements.findById(id)
                    .orElseThrow(() -> new ValidationException("刚完成的成就不存在")));
        }
        return result;
    }
}

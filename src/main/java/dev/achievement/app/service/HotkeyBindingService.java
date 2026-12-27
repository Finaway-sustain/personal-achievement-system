package dev.achievement.app.service;

import dev.achievement.app.data.AchievementRepository;
import dev.achievement.app.data.HotkeyRepository;
import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.KeyCombo;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;

public final class HotkeyBindingService {
    private final HotkeyRepository hotkeys;
    private final AchievementRepository achievements;
    private final Clock clock;

    public HotkeyBindingService(HotkeyRepository hotkeys, AchievementRepository achievements, Clock clock) {
        this.hotkeys = hotkeys;
        this.achievements = achievements;
        this.clock = clock;
    }

    public Map<Long, KeyCombo> listBindings() {
        return hotkeys.findAll();
    }

    public Optional<KeyCombo> findBinding(long achievementId) {
        return hotkeys.findByAchievement(achievementId);
    }

    /**
     * Persists the binding after checking that the achievement is still open
     * and that the combination is not assigned to another achievement.
     */
    public void setBinding(long achievementId, KeyCombo combo) {
        if (combo == null) {
            throw new ValidationException("请按下要使用的快捷键");
        }
        if (!combo.hasModifier()) {
            throw new ValidationException("快捷键至少需要 Ctrl、Alt、Shift 或 Win 中的一个修饰键");
        }
        Achievement achievement = achievements.findById(achievementId)
                .orElseThrow(() -> new ValidationException("成就不存在"));
        if (achievement.completed()) {
            throw new ValidationException("已完成的成就无需设置快捷键");
        }
        Optional<Long> owner = hotkeys.findOwner(combo);
        if (owner.isPresent() && owner.get() != achievementId) {
            throw new ValidationException("这个快捷键已经分配给其他成就");
        }
        hotkeys.save(achievementId, combo, clock.instant());
    }

    public int clearBinding(long achievementId) {
        return hotkeys.delete(achievementId);
    }

    /**
     * Removes bindings whose achievement no longer exists or is already
     * completed, then returns the bindings that remain valid.
     */
    public Map<Long, KeyCombo> pruneInvalidBindings() {
        Map<Long, KeyCombo> bindings = hotkeys.findAll();
        bindings.entrySet().removeIf(entry -> {
            Optional<Achievement> achievement = achievements.findById(entry.getKey());
            boolean invalid = achievement.isEmpty() || achievement.get().completed();
            if (invalid) {
                hotkeys.delete(entry.getKey());
            }
            return invalid;
        });
        return bindings;
    }
}

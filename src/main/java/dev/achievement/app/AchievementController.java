package dev.achievement.app;

import dev.achievement.app.domain.Achievement;
import dev.achievement.app.domain.AchievementDraft;
import dev.achievement.app.domain.CompletionTrigger;
import dev.achievement.app.domain.KeyCombo;
import dev.achievement.app.domain.ProgressHistoryEntry;
import dev.achievement.app.domain.Rarity;
import dev.achievement.app.platform.GlobalHotkeyManager;
import dev.achievement.app.platform.NotificationPosition;
import dev.achievement.app.platform.NotificationRarity;
import dev.achievement.app.platform.NotificationSpec;
import dev.achievement.app.platform.PlatformLog;
import dev.achievement.app.service.AchievementService;
import dev.achievement.app.service.HotkeyBindingService;
import dev.achievement.app.service.ValidationException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javafx.application.Platform;

/**
 * Single mutation path for the UI and for background hotkeys. It guarantees
 * that a successful completion emits one notification, clears the now-useless
 * hotkey, and refreshes every active view.
 */
public final class AchievementController implements AutoCloseable {
    private final AchievementService achievements;
    private final HotkeyBindingService hotkeyBindings;
    private final GlobalHotkeyManager hotkeys;
    private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private volatile Consumer<NotificationSpec> notificationSink = spec -> { };

    public AchievementController(AchievementService achievements,
                                 HotkeyBindingService hotkeyBindings) {
        this.achievements = achievements;
        this.hotkeyBindings = hotkeyBindings;
        this.hotkeys = new GlobalHotkeyManager(this::handleHotkey);
    }

    public void setNotificationSink(Consumer<NotificationSpec> notificationSink) {
        this.notificationSink = notificationSink == null ? spec -> { } : notificationSink;
    }

    public List<Achievement> listAchievements() {
        return achievements.listAchievements();
    }

    public Optional<Achievement> findAchievement(long id) {
        return achievements.findAchievement(id);
    }

    public int completedAchievementCount(Long excludedAchievementId) {
        return achievements.completedAchievementCount(excludedAchievementId);
    }

    public List<ProgressHistoryEntry> progressHistory(long achievementId) {
        return achievements.progressHistory(achievementId);
    }

    public int completedAchievementCount(Long excludedAchievementId, Rarity rarityScope) {
        return achievements.completedAchievementCount(excludedAchievementId, rarityScope);
    }

    public long createAchievement(AchievementDraft draft) {
        long id = achievements.createAchievement(draft);
        notifyChanged();
        return id;
    }

    public void updateAchievement(long id, AchievementDraft draft) {
        achievements.updateAchievement(id, draft);
        notifyChanged();
    }

    public void deleteAchievement(long id) {
        achievements.deleteAchievement(id);
        hotkeys.unbind(id);
        notifyChanged();
    }

    /**
     * Runs on the JavaFX thread. Completion is idempotent; side effects only
     * happen when this call creates the completion record.
     */
    public boolean completeAchievement(long id, CompletionTrigger trigger) {
        achievements.findAchievement(id)
                .orElseThrow(() -> new ValidationException("成就不存在"));
        List<Achievement> completions = achievements.completeAchievementWithCascade(id, trigger);
        if (completions.isEmpty()) {
            return false;
        }
        finishCompletions(completions);
        return true;
    }

    /**
     * Records automatic-condition progress. The service commits progress and
     * any automatic completion atomically; this method only adds the same
     * notification, hotkey cleanup, and view refresh as every other trigger.
     */
    public int processDueDateConditions() {
        List<Achievement> completions = achievements.completeDueDateConditions();
        if (completions.isEmpty()) {
            return 0;
        }
        finishCompletions(completions);
        return completions.size();
    }

    public boolean recordProgress(long id, int newValue) {
        return finishProgress(achievements.recordProgress(id, newValue));
    }

    public boolean correctProgress(long id, ProgressHistoryEntry entry, int value) {
        return finishProgress(achievements.correctProgress(id, entry, value));
    }

    private boolean finishProgress(AchievementService.ProgressResult result) {
        if (result.completions().isEmpty()) {
            notifyChanged();
        } else {
            finishCompletions(result.completions());
        }
        return result.newlyCompleted();
    }

    private void finishCompletions(List<Achievement> completions) {
        for (Achievement achievement : completions) {
            finishCompletion(achievement);
        }
        notifyChanged();
    }

    private void finishCompletion(Achievement achievement) {
        long id = achievement.id();
        hotkeys.unbind(id);
        try {
            hotkeyBindings.clearBinding(id);
        } catch (RuntimeException error) {
            PlatformLog.log("HOTKEY_CLEANUP_FAILED achievement=" + id + " " + error);
        }

        try {
            notificationSink.accept(new NotificationSpec(
                    NotificationRarity.of(achievement.rarity()),
                    NotificationPosition.BOTTOM_RIGHT,
                    achievement.title(),
                    achievement.description()
            ));
        } catch (RuntimeException error) {
            PlatformLog.log("NOTIFICATION_ENQUEUE_FAILED achievement=" + id + " " + error);
        }
    }

    public void exportJson(java.nio.file.Path path) { achievements.exportJson(path); }

    public int importJson(java.nio.file.Path path) throws java.io.IOException {
        var result = achievements.importJson(path);
        finishCompletions(result.completed());
        return result.added();
    }

    public void startHotkeys() {
        Map<Long, KeyCombo> bindings = hotkeyBindings.pruneInvalidBindings();
        hotkeys.startAll(bindings);
        PlatformLog.log("HOTKEY_STARTUP bindings=" + bindings.size());
    }

    public Optional<KeyCombo> hotkeyFor(long achievementId) {
        return hotkeyBindings.findBinding(achievementId);
    }

    /**
     * Persists the binding first, then registers it. If the native
     * registration fails (usually because another app owns the combination),
     * the previous database binding is restored and the UI receives a
     * user-facing error.
     */
    public void bindHotkey(long achievementId, KeyCombo combo) {
        Optional<KeyCombo> previous = hotkeyBindings.findBinding(achievementId);
        hotkeyBindings.setBinding(achievementId, combo);
        if (!hotkeys.bind(achievementId, combo)) {
            try {
                if (previous.isPresent()) {
                    hotkeyBindings.setBinding(achievementId, previous.get());
                } else {
                    hotkeyBindings.clearBinding(achievementId);
                }
            } catch (RuntimeException rollbackError) {
                PlatformLog.log("HOTKEY_ROLLBACK_FAILED achievement=" + achievementId
                        + " " + rollbackError);
            }
            throw new ValidationException("这个快捷键已被其他程序占用，请换一个组合");
        }
    }

    public void clearHotkey(long achievementId) {
        hotkeys.unbind(achievementId);
        hotkeyBindings.clearBinding(achievementId);
    }

    /**
     * Recording must temporarily release every global hotkey so the JavaFX
     * dialog can receive even combinations that are already registered.
     */
    public void setHotkeyCaptureMode(boolean active) {
        if (active) {
            hotkeys.suspendAll();
        } else {
            hotkeys.resumeAll(hotkeyBindings.listBindings());
        }
    }

    public void addChangeListener(Runnable listener) {
        if (listener != null) {
            changeListeners.add(listener);
        }
    }

    public void removeChangeListener(Runnable listener) {
        changeListeners.remove(listener);
    }

    private void handleHotkey(long achievementId) {
        Platform.runLater(() -> {
            try {
                completeAchievement(achievementId, CompletionTrigger.HOTKEY);
            } catch (RuntimeException error) {
                PlatformLog.log("HOTKEY_COMPLETE_FAILED achievement=" + achievementId + " " + error);
            }
        });
    }

    private void notifyChanged() {
        for (Runnable listener : changeListeners) {
            try {
                listener.run();
            } catch (RuntimeException error) {
                PlatformLog.log("CHANGE_LISTENER_FAILED " + error);
            }
        }
    }

    @Override
    public void close() {
        hotkeys.shutdown();
    }
}

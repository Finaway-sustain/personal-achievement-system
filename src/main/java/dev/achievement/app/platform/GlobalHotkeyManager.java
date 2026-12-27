package dev.achievement.app.platform;

import dev.achievement.app.domain.KeyCombo;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Owns the active hotkey services. One service is needed per binding because
 * each Windows hotkey is registered on its own message-pump thread.
 */
public final class GlobalHotkeyManager implements AutoCloseable {
    private final Consumer<Long> onFire;
    private final Map<Long, GlobalHotkeyService> services = new LinkedHashMap<>();
    private boolean suspended;

    public GlobalHotkeyManager(Consumer<Long> onFire) {
        if (onFire == null) {
            throw new IllegalArgumentException("onFire");
        }
        this.onFire = onFire;
    }

    /**
     * Registers a candidate before replacing the achievement's previous
     * binding, so a failed attempt never removes a working shortcut.
     */
    public boolean bind(long achievementId, KeyCombo combo) {
        if (suspended) {
            PlatformLog.log("HOTKEY_BIND_IGNORED achievement=" + achievementId + " reason=captureMode");
            return false;
        }
        GlobalHotkeyService existing = services.get(achievementId);
        if (existing != null && existing.combo().equals(combo)) {
            return true;
        }
        GlobalHotkeyService candidate =
                new GlobalHotkeyService(combo, () -> onFire.accept(achievementId));
        if (!candidate.start()) {
            candidate.shutdown();
            PlatformLog.log("HOTKEY_BIND_FAILED achievement=" + achievementId
                    + " combo=" + combo.displayName());
            return false;
        }
        if (existing != null) {
            existing.shutdown();
        }
        services.put(achievementId, candidate);
        PlatformLog.log("HOTKEY_BOUND achievement=" + achievementId + " combo=" + combo.displayName());
        return true;
    }

    public void unbind(long achievementId) {
        GlobalHotkeyService service = services.remove(achievementId);
        if (service != null) {
            service.shutdown();
            PlatformLog.log("HOTKEY_UNBOUND achievement=" + achievementId + " combo="
                    + service.combo().displayName());
        }
    }

    public void startAll(Map<Long, KeyCombo> bindings) {
        stopAll();
        suspended = false;
        for (Map.Entry<Long, KeyCombo> entry : bindings.entrySet()) {
            bind(entry.getKey(), entry.getValue());
        }
    }

    public void suspendAll() {
        suspended = true;
        stopAll();
        PlatformLog.log("HOTKEY_CAPTURE_MODE active=true");
    }

    public void resumeAll(Map<Long, KeyCombo> bindings) {
        suspended = false;
        stopAll();
        PlatformLog.log("HOTKEY_CAPTURE_MODE active=false bindings=" + bindings.size());
        for (Map.Entry<Long, KeyCombo> entry : bindings.entrySet()) {
            bind(entry.getKey(), entry.getValue());
        }
    }

    public boolean isSuspended() {
        return suspended;
    }

    private void stopAll() {
        for (GlobalHotkeyService service : services.values()) {
            service.shutdown();
        }
        services.clear();
    }

    public void shutdown() {
        suspended = true;
        stopAll();
        PlatformLog.log("HOTKEY_MANAGER_SHUTDOWN");
    }

    @Override
    public void close() {
        shutdown();
    }
}

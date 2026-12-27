package dev.achievement.app.platform;

import com.sun.jna.Native;
import dev.achievement.app.domain.KeyCombo;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinUser;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registers one Windows global hotkey with RegisterHotKey(NULL, ...) on a
 * dedicated message-pump thread. Hotkeys are unregistered while a full-screen
 * or presentation-like foreground window is active.
 */
public final class GlobalHotkeyService implements AutoCloseable {
    private static final int HOTKEY_ID = 1;
    private static final long SUSPEND_POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(250);
    private static final long REGISTER_RETRY_NANOS = TimeUnit.SECONDS.toNanos(2);

    private final KeyCombo combo;
    private final Runnable callback;
    private final Thread thread;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean registered = new AtomicBoolean();
    private final AtomicBoolean suspended = new AtomicBoolean();
    private final AtomicBoolean registrationFailed = new AtomicBoolean();
    private final AtomicInteger fireCount = new AtomicInteger();
    private final CountDownLatch initialAttempt = new CountDownLatch(1);
    private final CountDownLatch stopped = new CountDownLatch(1);

    public GlobalHotkeyService(KeyCombo combo, Runnable callback) {
        if (combo == null) {
            throw new IllegalArgumentException("combo");
        }
        if (callback == null) {
            throw new IllegalArgumentException("callback");
        }
        this.combo = combo;
        this.callback = callback;
        this.thread = new Thread(this::runLoop, "achievement-hotkey");
        this.thread.setDaemon(true);
    }

    /**
     * @return true when the hotkey is registered or the service is pending
     *         because a full-screen window is currently active
     */
    public boolean start() {
        if (!running.compareAndSet(false, true)) {
            return registered.get() || suspended.get();
        }
        PlatformLog.log("HOTKEY_SERVICE_START combo=" + combo.displayName());
        thread.start();
        try {
            if (!initialAttempt.await(3, TimeUnit.SECONDS)) {
                PlatformLog.log("HOTKEY_INITIAL_ATTEMPT_TIMEOUT combo=" + combo.displayName());
                shutdown();
                return false;
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            shutdown();
            return false;
        }
        boolean active = registered.get() || suspended.get();
        if (!active) {
            shutdown();
        }
        return active;
    }

    private void runLoop() {
        boolean initialPending = true;
        long nextSuspendCheck = 0L;
        long nextRegisterAttempt = 0L;
        try {
            // Create the per-thread message queue before registering the hotkey.
            WinUser.MSG queueSeed = new WinUser.MSG();
            User32.INSTANCE.PeekMessage(queueSeed, null, 0, 0, 0);

            while (running.get()) {
                long now = System.nanoTime();

                if (now >= nextSuspendCheck) {
                    boolean shouldSuspend = Win32Support.shouldSuspendHotkeys();
                    if (shouldSuspend != suspended.get()) {
                        suspended.set(shouldSuspend);
                        if (shouldSuspend) {
                            if (registered.get()) {
                                User32.INSTANCE.UnregisterHotKey(null, HOTKEY_ID);
                                registered.set(false);
                                PlatformLog.log("HOTKEY_SUSPENDED combo=" + combo.displayName()
                                        + " reason=" + Win32Support.hotkeySuppressionReason());
                            }
                        } else {
                            PlatformLog.log("HOTKEY_FULLSCREEN_ENDED combo=" + combo.displayName());
                            nextRegisterAttempt = 0L;
                        }
                    }
                    nextSuspendCheck = now + SUSPEND_POLL_NANOS;
                }

                if (!suspended.get() && !registered.get() && now >= nextRegisterAttempt) {
                    boolean success = tryRegister();
                    nextRegisterAttempt = now + (success ? SUSPEND_POLL_NANOS : REGISTER_RETRY_NANOS);
                }

                if (initialPending) {
                    initialPending = false;
                    initialAttempt.countDown();
                }

                WinUser.MSG message = new WinUser.MSG();
                while (User32.INSTANCE.PeekMessage(message, null, 0, 0, 1)) {
                    if (message.message == WinUser.WM_HOTKEY
                            && message.wParam != null
                            && message.wParam.intValue() == HOTKEY_ID) {
                        if (registered.get() && !suspended.get()) {
                            int count = fireCount.incrementAndGet();
                            PlatformLog.log("HOTKEY_FIRED combo=" + combo.displayName()
                                    + " count=" + count
                                    + " foreground=[" + Win32Support.foregroundDescription() + "]");
                            try {
                                callback.run();
                            } catch (Throwable error) {
                                PlatformLog.log("HOTKEY_CALLBACK_FAILED " + error);
                            }
                        } else {
                            PlatformLog.log("HOTKEY_MESSAGE_IGNORED registered=" + registered.get()
                                    + " suspended=" + suspended.get());
                        }
                    }
                }

                Thread.sleep(15);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Throwable error) {
            PlatformLog.log("HOTKEY_SERVICE_FAILED " + error);
        } finally {
            if (registered.get()) {
                User32.INSTANCE.UnregisterHotKey(null, HOTKEY_ID);
                registered.set(false);
            }
            initialAttempt.countDown();
            stopped.countDown();
            PlatformLog.log("HOTKEY_SERVICE_STOPPED combo=" + combo.displayName()
                    + " count=" + fireCount.get());
        }
    }

    private boolean tryRegister() {
        boolean ok = User32.INSTANCE.RegisterHotKey(
                null,
                HOTKEY_ID,
                combo.registrationModifiers(),
                combo.virtualKey()
        );
        if (ok) {
            registered.set(true);
            registrationFailed.set(false);
            PlatformLog.log("HOTKEY_REGISTERED combo=" + combo.displayName()
                    + " modifiers=0x" + Integer.toHexString(combo.registrationModifiers())
                    + " vk=0x" + Integer.toHexString(combo.virtualKey()));
            return true;
        } else {
            registrationFailed.set(true);
            PlatformLog.log("HOTKEY_REGISTER_FAILED combo=" + combo.displayName()
                    + " error=" + Native.getLastError());
            return false;
        }
    }

    public KeyCombo combo() {
        return combo;
    }

    public boolean isRegistered() {
        return registered.get();
    }

    public boolean isSuspended() {
        return suspended.get();
    }

    public boolean isRegistrationFailed() {
        return registrationFailed.get();
    }

    public int fireCount() {
        return fireCount.get();
    }

    public void shutdown() {
        running.set(false);
        thread.interrupt();
        try {
            stopped.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        shutdown();
    }
}

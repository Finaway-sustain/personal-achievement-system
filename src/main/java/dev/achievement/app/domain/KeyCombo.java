package dev.achievement.app.domain;

import java.util.ArrayList;
import java.util.List;

/** A Win32 RegisterHotKey combination: modifiers plus virtual-key code. */
public record KeyCombo(int modifiers, int virtualKey, String keyLabel) {
    public static final int MOD_ALT = 0x0001;
    public static final int MOD_CONTROL = 0x0002;
    public static final int MOD_SHIFT = 0x0004;
    public static final int MOD_WIN = 0x0008;
    public static final int MOD_NOREPEAT = 0x4000;

    public KeyCombo {
        if (virtualKey <= 0 || virtualKey > 0xFF) {
            throw new IllegalArgumentException("virtualKey");
        }
        if (modifiers < 0) {
            throw new IllegalArgumentException("modifiers");
        }
        if (keyLabel == null || keyLabel.isBlank()) {
            keyLabel = "0x" + Integer.toHexString(virtualKey);
        }
    }

    public static KeyCombo defaultShortcut() {
        return new KeyCombo(
                MOD_CONTROL | MOD_ALT,
                0x78, // VK_F9
                "F9"
        );
    }

    public int registrationModifiers() {
        return modifiers | MOD_NOREPEAT;
    }

    public boolean hasModifier() {
        return (modifiers & (MOD_CONTROL | MOD_ALT | MOD_SHIFT | MOD_WIN)) != 0;
    }

    public String displayName() {
        List<String> parts = new ArrayList<>();
        if ((modifiers & MOD_CONTROL) != 0) {
            parts.add("Ctrl");
        }
        if ((modifiers & MOD_ALT) != 0) {
            parts.add("Alt");
        }
        if ((modifiers & MOD_SHIFT) != 0) {
            parts.add("Shift");
        }
        if ((modifiers & MOD_WIN) != 0) {
            parts.add("Win");
        }
        parts.add(keyLabel);
        return String.join(" + ", parts);
    }
}

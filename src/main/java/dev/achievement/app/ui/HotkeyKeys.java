package dev.achievement.app.ui;

import dev.achievement.app.domain.KeyCombo;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/** Translates JavaFX key events into the Win32 representation used by hotkeys. */
final class HotkeyKeys {
    private HotkeyKeys() {
    }

    static boolean isModifierKey(KeyCode code) {
        return code == KeyCode.CONTROL
                || code == KeyCode.ALT
                || code == KeyCode.SHIFT
                || code == KeyCode.META
                || code == KeyCode.WINDOWS
                || code == KeyCode.COMMAND
                || code == KeyCode.ALT_GRAPH;
    }

    static int modifierBits(KeyEvent event) {
        int modifiers = 0;
        if (event.isControlDown()) {
            modifiers |= KeyCombo.MOD_CONTROL;
        }
        if (event.isAltDown()) {
            modifiers |= KeyCombo.MOD_ALT;
        }
        if (event.isShiftDown()) {
            modifiers |= KeyCombo.MOD_SHIFT;
        }
        if (event.isMetaDown()) {
            modifiers |= KeyCombo.MOD_WIN;
        }
        return modifiers;
    }

    static int virtualKey(KeyCode code) {
        String name = code.getName();
        if (name.length() == 1) {
            char character = Character.toUpperCase(name.charAt(0));
            if ((character >= 'A' && character <= 'Z') || (character >= '0' && character <= '9')) {
                return character;
            }
        }
        if (name.matches("F([1-9]|1[0-9]|2[0-4])")) {
            return 0x70 + Integer.parseInt(name.substring(1)) - 1;
        }
        return switch (code) {
            case SPACE -> 0x20;
            case TAB -> 0x09;
            case ENTER -> 0x0D;
            case ESCAPE -> 0x1B;
            case BACK_SPACE -> 0x08;
            case DELETE -> 0x2E;
            case INSERT -> 0x2D;
            case HOME -> 0x24;
            case END -> 0x23;
            case PAGE_UP -> 0x21;
            case PAGE_DOWN -> 0x22;
            case UP -> 0x26;
            case DOWN -> 0x28;
            case LEFT -> 0x25;
            case RIGHT -> 0x27;
            case PRINTSCREEN -> 0x2C;
            case PAUSE -> 0x13;
            case MINUS -> 0xBD;
            case EQUALS -> 0xBB;
            case OPEN_BRACKET -> 0xDB;
            case CLOSE_BRACKET -> 0xDD;
            case BACK_SLASH -> 0xDC;
            case SEMICOLON -> 0xBA;
            case QUOTE -> 0xDE;
            case COMMA -> 0xBC;
            case PERIOD -> 0xBE;
            case SLASH -> 0xBF;
            case BACK_QUOTE -> 0xC0;
            case NUMPAD0 -> 0x60;
            case NUMPAD1 -> 0x61;
            case NUMPAD2 -> 0x62;
            case NUMPAD3 -> 0x63;
            case NUMPAD4 -> 0x64;
            case NUMPAD5 -> 0x65;
            case NUMPAD6 -> 0x66;
            case NUMPAD7 -> 0x67;
            case NUMPAD8 -> 0x68;
            case NUMPAD9 -> 0x69;
            case MULTIPLY -> 0x6A;
            case ADD -> 0x6B;
            case SUBTRACT -> 0x6D;
            case DECIMAL -> 0x6E;
            case DIVIDE -> 0x6F;
            default -> 0;
        };
    }

    static String keyLabel(KeyCode code) {
        return switch (code) {
            case SPACE -> "Space";
            case TAB -> "Tab";
            case ENTER -> "Enter";
            case ESCAPE -> "Esc";
            case BACK_SPACE -> "Backspace";
            case DELETE -> "Delete";
            case INSERT -> "Insert";
            case HOME -> "Home";
            case END -> "End";
            case PAGE_UP -> "PageUp";
            case PAGE_DOWN -> "PageDown";
            case UP -> "Up";
            case DOWN -> "Down";
            case LEFT -> "Left";
            case RIGHT -> "Right";
            case PRINTSCREEN -> "PrintScreen";
            case PAUSE -> "Pause";
            case MINUS -> "-";
            case EQUALS -> "=";
            case OPEN_BRACKET -> "[";
            case CLOSE_BRACKET -> "]";
            case BACK_SLASH -> "\\";
            case SEMICOLON -> ";";
            case QUOTE -> "'";
            case COMMA -> ",";
            case PERIOD -> ".";
            case SLASH -> "/";
            case BACK_QUOTE -> "`";
            case NUMPAD0 -> "Num0";
            case NUMPAD1 -> "Num1";
            case NUMPAD2 -> "Num2";
            case NUMPAD3 -> "Num3";
            case NUMPAD4 -> "Num4";
            case NUMPAD5 -> "Num5";
            case NUMPAD6 -> "Num6";
            case NUMPAD7 -> "Num7";
            case NUMPAD8 -> "Num8";
            case NUMPAD9 -> "Num9";
            case MULTIPLY -> "Num*";
            case ADD -> "Num+";
            case SUBTRACT -> "Num-";
            case DECIMAL -> "Num.";
            case DIVIDE -> "Num/";
            default -> code.getName();
        };
    }
}

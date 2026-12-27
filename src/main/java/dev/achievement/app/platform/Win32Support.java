package dev.achievement.app.platform;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.COM.Unknown;
import com.sun.jna.platform.win32.Guid;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WTypes;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.W32APIOptions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Thin, self-contained wrappers around the Win32 calls needed by the desktop app. */
public final class Win32Support {
    private static final int WS_EX_NOACTIVATE = 0x08000000;
    private static final int WS_EX_TOOLWINDOW = 0x00000080;
    private static final int WS_EX_TRANSPARENT = 0x00000020;
    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOZORDER = 0x0004;
    private static final int SWP_NOACTIVATE = 0x0010;
    private static final int SWP_FRAMECHANGED = 0x0020;
    private static final int SWP_SHOWWINDOW = 0x0040;
    private static final int QUNS_ACCEPTS_NOTIFICATIONS = 5;
    private static final int QUNS_APP = 7;

    private Win32Support() {
    }

    /** SHQueryUserNotificationState is not wrapped by the JNA-platform version we use. */
    private interface Shell32Extra extends Library {
        Shell32Extra INSTANCE = Native.load("shell32", Shell32Extra.class, W32APIOptions.DEFAULT_OPTIONS);

        int SHQueryUserNotificationState(IntByReference state);
    }

    public record WindowEntry(WinDef.HWND hwnd, String title, String className, int processId) {
        public String describe() {
            return String.format(Locale.ROOT, "hwnd=0x%X pid=%d class='%s' title='%s'",
                    handleValue(hwnd), processId, className, title);
        }
    }

    /**
     * A transparent JavaFX Stage is created from an undecorated native window
     * and can get a taskbar button even after WS_EX_TOOLWINDOW is added. The
     * shell's ITaskbarList::DeleteTab is the supported way to remove it.
     */
    private static final class TaskbarList extends Unknown {
        private static final Guid.GUID CLSID_TASKBAR_LIST =
                new Guid.GUID("56FDF344-FD6D-11D0-958A-006097C9A090");
        private static final Guid.GUID IID_ITASKBAR_LIST =
                new Guid.GUID("56FDF342-FD6D-11D0-958A-006097C9A090");

        TaskbarList(Pointer pointer) {
            super(pointer);
        }

        int hrInit() {
            return _invokeNativeInt(3, new Object[]{getPointer()});
        }

        int deleteTab(WinDef.HWND hwnd) {
            return _invokeNativeInt(5, new Object[]{getPointer(), hwnd});
        }
    }

    public static long handleValue(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return 0L;
        }
        Pointer pointer = hwnd.getPointer();
        return pointer == null ? 0L : Pointer.nativeValue(pointer);
    }

    public static String safeString(char[] chars, int length) {
        if (length <= 0) {
            return "";
        }
        int bounded = Math.min(length, chars.length);
        return new String(chars, 0, bounded).replace("\0", "").trim();
    }

    public static String titleOf(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return "";
        }
        char[] chars = new char[512];
        int length = User32.INSTANCE.GetWindowText(hwnd, chars, chars.length);
        return safeString(chars, length);
    }

    public static String classNameOf(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return "";
        }
        char[] chars = new char[256];
        int length = User32.INSTANCE.GetClassName(hwnd, chars, chars.length);
        return safeString(chars, length);
    }

    public static WindowEntry foreground() {
        WinDef.HWND hwnd = User32.INSTANCE.GetForegroundWindow();
        if (hwnd == null) {
            return null;
        }
        IntByReference pid = new IntByReference();
        User32.INSTANCE.GetWindowThreadProcessId(hwnd, pid);
        return new WindowEntry(hwnd, titleOf(hwnd), classNameOf(hwnd), pid.getValue());
    }

    public static String foregroundDescription() {
        WindowEntry entry = foreground();
        return entry == null ? "<none>" : entry.describe();
    }

    /**
     * Applies the three extended styles that make the notification passive:
     * never activate, stay out of the taskbar/Alt+Tab, and let mouse input pass
     * through to the window underneath.
     */
    public static int applyPassiveNotificationStyle(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return 0;
        }
        int before = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
        int after = before | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_TRANSPARENT;
        User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, after);
        User32.INSTANCE.SetWindowPos(
                hwnd,
                null,
                0,
                0,
                0,
                0,
                SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_FRAMECHANGED
        );
        PlatformLog.log(String.format(Locale.ROOT,
                "STYLE hwnd=0x%X before=0x%08X after=0x%08X (NOACTIVATE|TOOLWINDOW|TRANSPARENT)",
                handleValue(hwnd), before, after));
        return after;
    }

    public static int extendedStyle(WinDef.HWND hwnd) {
        return hwnd == null ? 0 : User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
    }

    public static boolean removeFromTaskbar(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return false;
        }
        boolean comInitialized = false;
        try {
            WinNT.HRESULT init = Ole32.INSTANCE.CoInitialize(null);
            if (COMUtils.SUCCEEDED(init)) {
                comInitialized = true;
            }
            PointerByReference taskbarPointer = new PointerByReference();
            WinNT.HRESULT create = Ole32.INSTANCE.CoCreateInstance(
                    TaskbarList.CLSID_TASKBAR_LIST,
                    null,
                    WTypes.CLSCTX_ALL,
                    TaskbarList.IID_ITASKBAR_LIST,
                    taskbarPointer
            );
            if (COMUtils.FAILED(create) || taskbarPointer.getValue() == null) {
                PlatformLog.log("TASKBAR_REMOVE_COCREATE_FAILED hr=0x"
                        + Integer.toHexString(create.intValue()));
                return false;
            }
            TaskbarList taskbar = new TaskbarList(taskbarPointer.getValue());
            try {
                int initHr = taskbar.hrInit();
                if (initHr < 0) {
                    PlatformLog.log("TASKBAR_REMOVE_INIT_FAILED hr=0x" + Integer.toHexString(initHr));
                    return false;
                }
                int deleteHr = taskbar.deleteTab(hwnd);
                PlatformLog.log("TASKBAR_REMOVE hwnd=0x" + Long.toHexString(handleValue(hwnd))
                        + " hr=0x" + Integer.toHexString(deleteHr));
                return deleteHr >= 0;
            } finally {
                taskbar.Release();
            }
        } catch (Throwable error) {
            PlatformLog.log("TASKBAR_REMOVE_FAILED " + error);
            return false;
        } finally {
            if (comInitialized) {
                Ole32.INSTANCE.CoUninitialize();
            }
        }
    }

    /** Hides a window without involving JavaFX's Stage lifecycle. */
    public static boolean hideWindow(WinDef.HWND hwnd) {
        return hwnd != null && User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_HIDE);
    }

    /** Shows a notification window without changing the foreground window. */
    public static boolean showWindowNoActivate(WinDef.HWND hwnd) {
        return hwnd != null && User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_SHOWNOACTIVATE);
    }

    /**
     * Hands foreground to the next normal top-level window outside this
     * process. Used when the main window is hidden to the tray so an invisible
     * notification-window race cannot leave the user's focus on this app.
     */
    public static boolean focusNextWindowOutsideProcess() {
        long ownPid = ProcessHandle.current().pid();
        WinDef.HWND[] candidate = new WinDef.HWND[1];
        User32.INSTANCE.EnumWindows((hwnd, pointer) -> {
            if (!User32.INSTANCE.IsWindowVisible(hwnd)) {
                return true;
            }
            IntByReference pid = new IntByReference();
            User32.INSTANCE.GetWindowThreadProcessId(hwnd, pid);
            if (pid.getValue() == ownPid) {
                return true;
            }
            if (titleOf(hwnd).isEmpty()) {
                return true;
            }
            int style = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_STYLE);
            if ((style & 0x20000000) != 0) { // WS_MINIMIZE
                return true;
            }
            int exStyle = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
            if ((exStyle & (WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE)) != 0) {
                return true;
            }
            candidate[0] = hwnd;
            return false;
        }, null);
        return candidate[0] != null && User32.INSTANCE.SetForegroundWindow(candidate[0]);
    }

    public static boolean requestForeground(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return false;
        }
        User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_SHOWNORMAL);
        return User32.INSTANCE.SetForegroundWindow(hwnd);
    }

    /** Gives a small AWT/Swing helper window native foreground so focus loss can close it. */
    public static boolean focusAwtWindow(java.awt.Window window) {
        if (window == null) {
            return false;
        }
        Pointer pointer = Native.getWindowPointer(window);
        if (pointer == null) {
            return false;
        }
        return User32.INSTANCE.SetForegroundWindow(new WinDef.HWND(pointer));
    }

    /** Restores the window that had focus before the passive Stage was pre-warmed. */
    public static boolean restoreForeground(WinDef.HWND hwnd) {
        return hwnd != null && User32.INSTANCE.SetForegroundWindow(hwnd);
    }

    /** Raises a test target to the topmost band without requiring foreground rights. */
    public static boolean bringToTop(WinDef.HWND hwnd) {
        if (hwnd == null) {
            return false;
        }
        WinDef.HWND topmost = new WinDef.HWND(Pointer.createConstant(-1L));
        return User32.INSTANCE.SetWindowPos(
                hwnd,
                topmost,
                0,
                0,
                0,
                0,
                SWP_NOSIZE | SWP_NOMOVE | SWP_SHOWWINDOW
        );
    }

    public static void closeWindow(WinDef.HWND hwnd) {
        if (hwnd != null) {
            User32.INSTANCE.PostMessage(hwnd, WinUser.WM_CLOSE, new WinDef.WPARAM(0), new WinDef.LPARAM(0));
        }
    }

    public static boolean isVisible(WinDef.HWND hwnd) {
        return hwnd != null && User32.INSTANCE.IsWindowVisible(hwnd);
    }

    public static List<WindowEntry> visibleWindows() {
        return windows(0L, true, true);
    }

    public static List<WindowEntry> windows(long processId, boolean visibleOnly, boolean requireTitle) {
        List<WindowEntry> result = new ArrayList<>();
        User32.INSTANCE.EnumWindows((hwnd, pointer) -> {
            if (visibleOnly && !User32.INSTANCE.IsWindowVisible(hwnd)) {
                return true;
            }
            IntByReference pid = new IntByReference();
            User32.INSTANCE.GetWindowThreadProcessId(hwnd, pid);
            if (processId != 0L && pid.getValue() != processId) {
                return true;
            }
            String title = titleOf(hwnd);
            if (requireTitle && title.isEmpty()) {
                return true;
            }
            result.add(new WindowEntry(hwnd, title, classNameOf(hwnd), pid.getValue()));
            return true;
        }, null);
        return result;
    }

    /**
     * Locates a top-level window created by this process by its JavaFX title.
     * The title is the notification Stage's title, which is unique in this
     * process. A fallback picks the first visible titled window of the process.
     */
    public static WinDef.HWND findOwnWindow(String preferredTitle) {
        long pid = ProcessHandle.current().pid();
        List<WindowEntry> candidates = windows(pid, true, false);
        Optional<WinDef.HWND> exact = candidates.stream()
                .filter(window -> window.title().equalsIgnoreCase(preferredTitle))
                .map(WindowEntry::hwnd)
                .findFirst();
        if (exact.isPresent()) {
            return exact.get();
        }
        return candidates.stream()
                .filter(window -> !window.title().isEmpty())
                .map(WindowEntry::hwnd)
                .findFirst()
                .orElse(null);
    }

    public static Optional<WindowEntry> findWindowByPidAndTitle(long processId, String title) {
        return windows(processId, true, false).stream()
                .filter(window -> window.title().equalsIgnoreCase(title))
                .findFirst();
    }

    /** Returns the QUNS_* value, or -1 if the API call failed. */
    public static int queryUserNotificationState() {
        try {
            IntByReference state = new IntByReference(-1);
            int hr = Shell32Extra.INSTANCE.SHQueryUserNotificationState(state);
            if (hr < 0) {
                return -1;
            }
            return state.getValue();
        } catch (Throwable error) {
            PlatformLog.log("QUNS_CALL_FAILED " + error);
            return -1;
        }
    }

    public static boolean notificationStateAllowsToasts(int state) {
        return state == QUNS_ACCEPTS_NOTIFICATIONS || state == QUNS_APP || state == -1;
    }

    public static String notificationStateName(int state) {
        return switch (state) {
            case 1 -> "QUNS_NOT_PRESENT";
            case 2 -> "QUNS_BUSY";
            case 3 -> "QUNS_RUNNING_D3D_FULL_SCREEN";
            case 4 -> "QUNS_PRESENTATION_MODE";
            case 5 -> "QUNS_ACCEPTS_NOTIFICATIONS";
            case 6 -> "QUNS_QUIET_TIME";
            case 7 -> "QUNS_APP";
            case -1 -> "QUERY_FAILED";
            default -> "UNKNOWN(" + state + ")";
        };
    }

    /**
     * Best-effort detection of a foreground borderless/full-screen window.
     * It compares the Win32 window rect with the Win32 monitor rect, so DPI
     * scaling cannot make the two rectangles use different units.
     */
    public static boolean foregroundIsFullscreen() {
        WinDef.HWND hwnd = User32.INSTANCE.GetForegroundWindow();
        if (hwnd == null || !User32.INSTANCE.IsWindowVisible(hwnd)) {
            return false;
        }
        String className = classNameOf(hwnd);
        if (className.equals("Progman")
                || className.equals("WorkerW")
                || className.equals("Shell_TrayWnd")
                || className.equals("Shell_SecondaryTrayWnd")) {
            return false;
        }
        WinUser.HMONITOR monitor = User32.INSTANCE.MonitorFromWindow(hwnd, WinUser.MONITOR_DEFAULTTONEAREST);
        if (monitor == null) {
            return false;
        }
        WinUser.MONITORINFO info = new WinUser.MONITORINFO();
        info.cbSize = info.size();
        if (!User32.INSTANCE.GetMonitorInfo(monitor, info).booleanValue()) {
            return false;
        }
        WinDef.RECT window = new WinDef.RECT();
        if (!User32.INSTANCE.GetWindowRect(hwnd, window)) {
            return false;
        }
        WinDef.RECT screen = info.rcMonitor;
        final int tolerance = 3;
        return window.left <= screen.left + tolerance
                && window.top <= screen.top + tolerance
                && window.right >= screen.right - tolerance
                && window.bottom >= screen.bottom - tolerance;
    }

    public static boolean shouldSuppressNotifications() {
        int state = queryUserNotificationState();
        return !notificationStateAllowsToasts(state) || foregroundIsFullscreen();
    }

    /**
     * Hotkeys are suspended for full-screen/busy/presentation states. We do
     * not need to suspend for ordinary quiet-time notification settings.
     */
    public static boolean shouldSuspendHotkeys() {
        int state = queryUserNotificationState();
        boolean fullscreen = foregroundIsFullscreen();
        boolean busy = state == 2 || state == 3 || state == 4;
        return busy || fullscreen;
    }

    public static String hotkeySuppressionReason() {
        int state = queryUserNotificationState();
        return "quns=" + state + "(" + notificationStateName(state) + ") foregroundFullscreen="
                + foregroundIsFullscreen();
    }

    public static String suppressionReason() {
        int state = queryUserNotificationState();
        boolean fullscreen = foregroundIsFullscreen();
        return "quns=" + state + "(" + notificationStateName(state) + ") foregroundFullscreen=" + fullscreen;
    }
}

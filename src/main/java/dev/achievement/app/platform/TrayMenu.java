package dev.achievement.app.platform;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.plaf.basic.BasicMenuItemUI;
import javafx.application.Platform;

/**
 * Swing popup used for the tray menu. Windows AWT PopupMenu in this runtime
 * renders CJK labels as missing-glyph boxes, while Swing text renders them.
 */
final class TrayMenu {
    private static final Font MENU_FONT = new Font("Microsoft YaHei UI", Font.PLAIN, 12);
    private static final Color BACKGROUND = Color.WHITE;
    private static final Color FOREGROUND = Color.decode("#24343A");
    private static final Color DANGER = Color.decode("#A33542");
    private static final Color OUTLINE = Color.decode("#DCE5E5");
    private static final Color HOVER = Color.decode("#E2F3EE");
    private static final Color DANGER_HOVER = Color.decode("#FBE8EB");
    private static final int MENU_ARC = 20;
    private static final int ITEM_ARC = 12;

    private final Runnable onShow;
    private final Runnable onCreate;
    private final Runnable onExit;
    private JPopupMenu openMenu;
    private JDialog openInvoker;

    TrayMenu(Runnable onShow, Runnable onCreate, Runnable onExit) {
        this.onShow = onShow;
        this.onCreate = onCreate;
        this.onExit = onExit;
    }

    void showAt(int screenX, int screenY) {
        SwingUtilities.invokeLater(() -> showNow(screenX, screenY));
    }

    void close() {
        SwingUtilities.invokeLater(this::hideCurrent);
    }

    private void showNow(int screenX, int screenY) {
        hideCurrent();
        JPopupMenu menu = createMenu();
        Dimension size = menu.getPreferredSize();
        Rectangle usable = usableScreenArea(screenX, screenY);
        int menuX = Math.max(usable.x + 4,
                Math.min(screenX - size.width, usable.x + usable.width - size.width - 4));
        int menuY = Math.max(usable.y + 4,
                Math.min(screenY - size.height - 8, usable.y + usable.height - size.height - 4));
        JDialog invoker = new JDialog((Frame) null, "tray-menu-anchor", false);
        invoker.setUndecorated(true);
        invoker.setType(Window.Type.UTILITY);
        invoker.setAlwaysOnTop(true);
        invoker.setBackground(new Color(0, 0, 0, 0));
        invoker.setBounds(menuX, menuY, 2, 2);
        JPanel anchor = new JPanel();
        anchor.setFocusable(true);
        anchor.setOpaque(false);
        invoker.setContentPane(anchor);
        invoker.setFocusableWindowState(true);
        invoker.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent event) {
                if (menu.isVisible()) {
                    menu.setVisible(false);
                }
            }
        });
        invoker.setVisible(true);
        Win32Support.focusAwtWindow(invoker);
        invoker.toFront();
        invoker.requestFocus();
        anchor.requestFocusInWindow();
        openMenu = menu;
        openInvoker = invoker;
        menu.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                // The invoker only exists to let Swing manage dismissal correctly.
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                release(menu, invoker);
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent event) {
                release(menu, invoker);
            }
        });
        menu.show(invoker, 0, 0);
        Window popup = SwingUtilities.getWindowAncestor(menu);
        if (popup != null && popup != invoker
                && popup.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(
                        GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSPARENT)) {
            popup.setShape(new RoundRectangle2D.Double(0, 0, popup.getWidth(), popup.getHeight(), MENU_ARC, MENU_ARC));
        }
    }

    private JPopupMenu createMenu() {
        JPopupMenu menu = new JPopupMenu() {
            @Override
            protected void paintComponent(Graphics graphics) {
                var g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(BACKGROUND);
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), MENU_ARC, MENU_ARC);
                    g.setColor(OUTLINE);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, MENU_ARC, MENU_ARC);
                } finally {
                    g.dispose();
                }
            }
        };
        menu.setFont(MENU_FONT);
        menu.setOpaque(false);
        menu.setBackground(BACKGROUND);
        menu.setLightWeightPopupEnabled(false);
        menu.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        menu.add(item(menu, "打开主窗口", FOREGROUND, HOVER, onShow));
        menu.add(item(menu, "新建成就", FOREGROUND, HOVER, onCreate));
        menu.add(item(menu, "退出程序", DANGER, DANGER_HOVER, onExit));
        return menu;
    }

    private JMenuItem item(JPopupMenu menu, String text, Color foreground, Color hover, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.setUI(new BasicMenuItemUI() {
            @Override
            protected void installDefaults() {
                super.installDefaults();
                selectionForeground = foreground;
            }

            @Override
            protected void paintBackground(Graphics graphics, JMenuItem menuItem, Color ignored) {
                if (!menuItem.getModel().isArmed()) return;
                var g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(hover);
                    g.fillRoundRect(0, 1, menuItem.getWidth(), menuItem.getHeight() - 2, ITEM_ARC, ITEM_ARC);
                } finally {
                    g.dispose();
                }
            }
        });
        item.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        item.setFont(MENU_FONT);
        item.setForeground(foreground);
        item.setOpaque(false);
        item.setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 28));
        item.addActionListener(event -> {
            menu.setVisible(false);
            Platform.runLater(action);
        });
        return item;
    }

    private void release(JPopupMenu menu, JDialog invoker) {
        if (openMenu == menu) {
            openMenu = null;
        }
        if (openInvoker == invoker) {
            openInvoker = null;
        }
        invoker.dispose();
    }

    private void hideCurrent() {
        if (openMenu != null) {
            openMenu.setVisible(false);
            openMenu = null;
        }
        if (openInvoker != null) {
            openInvoker.dispose();
            openInvoker = null;
        }
    }

    private static Rectangle usableScreenArea(int screenX, int screenY) {
        GraphicsEnvironment environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice device = environment.getDefaultScreenDevice();
        for (GraphicsDevice candidate : environment.getScreenDevices()) {
            if (candidate.getDefaultConfiguration().getBounds().contains(screenX, screenY)) {
                device = candidate;
                break;
            }
        }
        Rectangle bounds = device.getDefaultConfiguration().getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(device.getDefaultConfiguration());
        return new Rectangle(
                bounds.x + insets.left,
                bounds.y + insets.top,
                bounds.width - insets.left - insets.right,
                bounds.height - insets.top - insets.bottom
        );
    }
}

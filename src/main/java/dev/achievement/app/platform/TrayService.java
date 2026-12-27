package dev.achievement.app.platform;

import java.awt.AWTException;
import java.awt.Image;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.InputStream;
import javax.imageio.ImageIO;
import javafx.application.Platform;

/** Owns the Windows notification-area icon and its menu actions. */
public final class TrayService implements AutoCloseable {
    private final SystemTray tray;
    private final TrayIcon trayIcon;
    private final TrayMenu trayMenu;

    private TrayService(SystemTray tray, TrayIcon trayIcon, TrayMenu trayMenu) {
        this.tray = tray;
        this.trayIcon = trayIcon;
        this.trayMenu = trayMenu;
    }

    public static TrayService install(Runnable onShow, Runnable onCreate, Runnable onExit) {
        if (!SystemTray.isSupported()) {
            PlatformLog.log("TRAY_UNSUPPORTED");
            return null;
        }
        try {
            Image image = loadIcon();
            if (image == null) {
                PlatformLog.log("TRAY_ICON_MISSING");
                return null;
            }
            TrayMenu menu = new TrayMenu(onShow, onCreate, onExit);
            TrayIcon icon = new TrayIcon(image, "个人成就系统");
            icon.setImageAutoSize(true);
            icon.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent event) {
                    if (event.getButton() == MouseEvent.BUTTON1 && event.getClickCount() <= 1) {
                        menu.close();
                        Platform.runLater(onShow);
                    } else if (event.getButton() == MouseEvent.BUTTON3 || event.isPopupTrigger()) {
                        PointerInfo pointerInfo = MouseInfo.getPointerInfo();
                        Point pointer = pointerInfo == null ? null : pointerInfo.getLocation();
                        if (pointer != null) {
                            menu.showAt(pointer.x, pointer.y);
                        } else {
                            menu.showAt(event.getXOnScreen(), event.getYOnScreen());
                        }
                    }
                }
            });
            SystemTray systemTray = SystemTray.getSystemTray();
            systemTray.add(icon);
            PlatformLog.log("TRAY_INSTALLED");
            return new TrayService(systemTray, icon, menu);
        } catch (AWTException | RuntimeException error) {
            PlatformLog.log("TRAY_INSTALL_FAILED " + error);
            return null;
        }
    }

    private static Image loadIcon() {
        var image = new java.awt.image.BufferedImage(48, 48, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(java.awt.Color.decode("#153F43"));
            g.fillRoundRect(2, 2, 44, 44, 13, 13);
            g.setColor(java.awt.Color.decode("#A6E4CF"));
            g.setStroke(new java.awt.BasicStroke(2));
            g.drawRoundRect(2, 2, 43, 43, 13, 13);
            g.setColor(java.awt.Color.decode("#FFD68A"));
            g.fillPolygon(new int[]{24,28,39,28,24,20,9,20},
                    new int[]{7,19,24,29,41,29,24,19}, 8);
        } finally { g.dispose(); }
        return image;
    }

    @Override
    public void close() {
        trayMenu.close();
        tray.remove(trayIcon);
        PlatformLog.log("TRAY_REMOVED");
    }
}

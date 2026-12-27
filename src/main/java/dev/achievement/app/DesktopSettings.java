package dev.achievement.app;

import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import dev.achievement.app.platform.NotificationPosition;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class DesktopSettings {
    private static final String RUN = "Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String NAME = "PersonalAchievementSystem";
    public static final int DEFAULT_SOUND_VOLUME = 80;
    public static final int DEFAULT_FONT_SIZE = 13;
    public static final List<Integer> FONT_SIZES = List.of(12, DEFAULT_FONT_SIZE, 14, 15);
    private final Path muted;
    private Consumer<Integer> updateVolume = ignored -> {};
    private final Consumer<Boolean> updateSound;

    DesktopSettings(Path directory, Consumer<Boolean> updateSound) {
        this.muted = directory.resolve("notifications.muted");
        this.updateSound = updateSound;
    }

    public record AiConnection(String endpoint, String model) {}

    public AiConnection aiConnection() throws IOException {
        var properties = readAiProperties();
        return new AiConnection(properties.getProperty("endpoint", "https://api.openai.com/v1/chat/completions"),
                properties.getProperty("model", ""));
    }

    public String aiKey() throws IOException {
        String protectedKey = readAiProperties().getProperty("protectedKey");
        if (protectedKey == null) return "";
        try {
            byte[] key = com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(
                    java.util.Base64.getDecoder().decode(protectedKey), 1);
            try {
                return new String(key, java.nio.charset.StandardCharsets.UTF_8);
            } finally {
                java.util.Arrays.fill(key, (byte) 0);
            }
        } catch (RuntimeException error) {
            throw new IOException("无法读取已保存的 API 密钥，请在设置中重新保存。", error);
        }
    }

    private java.util.Properties readAiProperties() throws IOException {
        var properties = new java.util.Properties();
        Path file = muted.resolveSibling("ai.properties");
        if (Files.exists(file)) {
            try (var input = Files.newInputStream(file)) {
                properties.load(input);
            }
        }
        return properties;
    }

    public void saveAiConnection(String endpoint, String model, String key) throws IOException {
        var uri = dev.achievement.app.service.AchievementAi.endpoint(endpoint);
        if (model.isBlank()) throw new IllegalArgumentException("请输入模型 ID。");
        Path file = muted.resolveSibling("ai.properties");
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "ai-", ".tmp");
        try {
            var properties = new java.util.Properties();
            properties.setProperty("endpoint", uri.toString());
            properties.setProperty("model", model.strip());
            if (!key.isBlank()) {
                byte[] secret = key.strip().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                try {
                    byte[] encrypted = com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(secret, 1);
                    properties.setProperty("protectedKey", java.util.Base64.getEncoder().encodeToString(encrypted));
                } catch (RuntimeException error) {
                    throw new IOException("Windows 无法加密 API 密钥。", error);
                } finally {
                    java.util.Arrays.fill(secret, (byte) 0);
                }
            }
            try (var output = Files.newOutputStream(temp)) {
                properties.store(output, null);
            }
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public Path updateCache() { return muted.resolveSibling("updates"); }

    public boolean autoUpdateEnabled() { return !Files.exists(muted.resolveSibling("updates.disabled")); }

    public void setAutoUpdate(boolean enabled) throws IOException {
        Path disabled = muted.resolveSibling("updates.disabled");
        if (enabled) Files.deleteIfExists(disabled);
        else { Files.createDirectories(disabled.getParent()); Files.write(disabled,new byte[0]); }
    }

    public boolean soundEnabled() { return !Files.exists(muted); }

    public void setSound(boolean enabled) throws IOException {
        if (enabled) Files.deleteIfExists(muted);
        else {
            Files.createDirectories(muted.getParent());
            Files.write(muted, new byte[0]);
        }
        updateSound.accept(enabled);
    }

    public int soundVolume() {
        try {
            int value = Integer.parseInt(readPreference("notifications.volume"));
            return value >= 0 && value <= 100 ? value : DEFAULT_SOUND_VOLUME;
        } catch (NumberFormatException invalid) {
            return DEFAULT_SOUND_VOLUME;
        }
    }

    public void setSoundVolume(int volume) throws IOException {
        if (volume < 0 || volume > 100) throw new IllegalArgumentException("音量必须在 0–100 之间。");
        writePreference("notifications.volume", Integer.toString(volume));
        updateVolume.accept(volume);
    }

    void onSoundVolumeChanged(Consumer<Integer> updateVolume) {
        this.updateVolume = updateVolume;
    }

    public NotificationPosition notificationPosition() {
        try {
            return NotificationPosition.valueOf(readPreference("notifications.position"));
        } catch (IllegalArgumentException invalid) {
            return NotificationPosition.BOTTOM_RIGHT;
        }
    }

    public void setNotificationPosition(NotificationPosition position) throws IOException {
        writePreference("notifications.position", position.name());
    }

    public int fontSize() {
        try {
            int size = Integer.parseInt(readPreference("interface.font-size"));
            return FONT_SIZES.contains(size) ? size : DEFAULT_FONT_SIZE;
        } catch (NumberFormatException invalid) {
            return DEFAULT_FONT_SIZE;
        }
    }

    public void setFontSize(int size) throws IOException {
        if (!FONT_SIZES.contains(size)) throw new IllegalArgumentException("不支持的字体大小。");
        writePreference("interface.font-size", Integer.toString(size));
    }

    private String readPreference(String name) {
        try {
            return Files.readString(muted.resolveSibling(name)).strip();
        } catch (IOException unavailable) {
            return "";
        }
    }

    private void writePreference(String name, String value) throws IOException {
        Path file = muted.resolveSibling(name);
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), name, ".tmp");
        try {
            Files.writeString(temp, value);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static Path launcher() {
        String path = System.getProperty("jpackage.app-path");
        return path == null ? null : Path.of(path);
    }

    public boolean canRegister() { return launcher() != null && Files.isRegularFile(launcher()); }

    public boolean startupEnabled() {
        return Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, RUN, NAME);
    }

    public void setStartup(boolean enable) {
        if (enable) {
            if (!canRegister()) throw new IllegalStateException("请从安装版或免安装版开启自启动");
            Advapi32Util.registryCreateKey(WinReg.HKEY_CURRENT_USER, RUN);
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, RUN, NAME, "\"" + launcher() + "\"");
        } else if (startupEnabled()) {
            Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER, RUN, NAME);
        }
    }

    static void launchRestored(Path database) throws IOException {
        List<String> command = new ArrayList<>();
        if (launcher() != null) command.add(launcher().toString());
        else {
            command.add(Path.of(System.getProperty("java.home"), "bin", "javaw.exe").toString());
            command.addAll(List.of("--module-path", System.getProperty("jdk.module.path"),
                    "--add-modules", "javafx.controls,javafx.media",
                    "--enable-native-access=javafx.graphics,javafx.media,ALL-UNNAMED",
                    "-cp", System.getProperty("java.class.path"), MainApp.class.getName()));
        }
        command.add("--db=" + database.toAbsolutePath());
        new ProcessBuilder(command).start();
    }
}

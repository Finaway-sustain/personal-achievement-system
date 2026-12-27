package dev.achievement.app.domain;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Portable preset name or original image bytes, independent of the source file. */
public final class AchievementIcon {
    public static final Map<String,String> PRESETS = Collections.unmodifiableMap(new LinkedHashMap<>(Map.of(
            "星辰","✦", "山峰","▲", "花朵","✿", "音乐","♫", "爱心","♥")));
    private static final int MAX_BYTES = 24 * 1024 * 1024;
    private AchievementIcon() {}

    public static String fromFile(Path file) throws IOException {
        try (var source=new IconImport(file)) { return source.encode(source.full()); }
    }

    public static void validate(String value) {
        if (value == null || value.isEmpty() || PRESETS.containsKey(value)) return;
        if (!value.startsWith("image:") || value.length() > 6 + 4*((MAX_BYTES+2)/3))
            throw new IllegalArgumentException("图标格式或大小无效");
        validateImage(Base64.getDecoder().decode(value.substring(6)));
    }

    private static void validateImage(byte[] bytes) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("请选择 PNG、JPEG 或 GIF 图片");
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!Set.of("png","jpeg","gif").contains(format)) throw new IllegalArgumentException("仅支持 PNG、JPEG 和 GIF");
                reader.setInput(input);
                int frames = reader.getNumImages(true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (format.equals("gif")) {
                    w = (bytes[6]&255) + ((bytes[7]&255)<<8);
                    h = (bytes[8]&255) + ((bytes[9]&255)<<8);
                }
                if (w<1 || h<1 || w>8192 || h>8192 || frames<1 || frames>250 || (long)w*h*frames>180000000L)
                    throw new IllegalArgumentException("图片尺寸或动图总帧数过大");
                for (int i=0; i<frames; i++) {
                    if (reader.getWidth(i)>w || reader.getHeight(i)>h) throw new IllegalArgumentException("图像帧尺寸无效");
                    reader.read(i).flush();
                }
            } finally { reader.dispose(); }
        } catch (IOException ex) { throw new IllegalArgumentException("图片损坏或无法读取",ex); }
    }
}

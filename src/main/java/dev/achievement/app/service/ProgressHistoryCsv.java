package dev.achievement.app.service;

import dev.achievement.app.domain.ProgressHistoryEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class ProgressHistoryCsv {
    private ProgressHistoryCsv() {}

    public static void write(Path target, String title, String unit, List<ProgressHistoryEntry> entries,
                             ZoneId zone) throws IOException {
        if (!target.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new IOException("文件名请以 .csv 结尾");
        }
        var timestamp = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX").withZone(zone);
        var ordered = entries.stream().sorted(Comparator.comparing(ProgressHistoryEntry::recordedAt)
                .thenComparingLong(ProgressHistoryEntry::id)).toList();
        Path temp = Files.createTempFile(target.toAbsolutePath().getParent(), "progress-", ".tmp");
        try {
            try (var out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                out.write("\uFEFF成就,记录时间,变更前,变更后,变化量,当前单位,达到目标\r\n");
                for (var e : ordered) {
                    out.write(String.join(",", cell(title), timestamp.format(e.recordedAt()),
                            Integer.toString(e.beforeValue()), Integer.toString(e.afterValue()),
                            Integer.toString(e.afterValue()-e.beforeValue()), cell(unit), e.completed() ? "是" : "否"));
                    out.write("\r\n");
                }
            }
            try {
                Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temp); }
    }

    private static String cell(String value) {
        String text = value == null ? "" : value;
        String trimmed = text.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}

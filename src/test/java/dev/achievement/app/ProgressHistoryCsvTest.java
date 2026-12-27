package dev.achievement.app;

import dev.achievement.app.domain.ProgressHistoryEntry;
import dev.achievement.app.service.ProgressHistoryCsv;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ProgressHistoryCsvTest {
    @TempDir Path dir;
    @Test void writesCorrectionsAndCompletionInTimeOrder() throws Exception {
        var at=Instant.parse("2026-12-01T10:00:00Z");
        var file=dir.resolve("履历.csv");
        var entries=List.of(new ProgressHistoryEntry(3,1,3,10,true,at.plusSeconds(10)),
                new ProgressHistoryEntry(2,1,5,3,false,at),new ProgressHistoryEntry(1,1,0,5,false,at));
        ProgressHistoryCsv.write(file,"读书","本",entries,ZoneOffset.ofHours(8));
        var rows=Files.readString(file).split("\r\n");
        assertTrue(rows[0].startsWith("\uFEFF成就,"));
        assertEquals(4,rows.length);
        assertEquals("\"读书\",2026-12-01 18:00:00 +08:00,0,5,5,\"本\",否",rows[1]);
        assertTrue(rows[2].endsWith(",5,3,-2,\"本\",否"));
        assertTrue(rows[3].endsWith(",3,10,7,\"本\",是"));
    }
    @Test void quotesMultilineTextAndFormulaLikeUnits() throws Exception {
        var file=dir.resolve("转义.csv");
        ProgressHistoryCsv.write(file,"第一,本\n\"书\"","=1+1",
                List.of(new ProgressHistoryEntry(1,1,0,1,false,Instant.EPOCH)),ZoneOffset.UTC);
        String text=Files.readString(file);
        assertTrue(text.contains("\"第一,本\n\"\"书\"\"\""));
        assertTrue(text.contains("\"'=1+1\""));
    }
    @Test void rejectsNonCsvWithoutOverwriting() throws Exception {
        var file=dir.resolve("原文件.db");
        Files.writeString(file,"保留");
        assertThrows(IOException.class,()->ProgressHistoryCsv.write(file,"","",List.of(),ZoneOffset.UTC));
        assertEquals("保留",Files.readString(file));
    }
}

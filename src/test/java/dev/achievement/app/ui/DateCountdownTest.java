package dev.achievement.app.ui;

import java.time.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DateCountdownTest {
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-12-31T23:59:00+08:00");

    @Test void crossingYearAndDayShowsRemainingUnits() {
        assertEquals("距解锁 2 天 3 小时 4 分钟", DateCountdown.remaining(
                NOW.plusDays(2).plusHours(3).plusMinutes(4).toLocalDateTime(), NOW));
        assertEquals("距解锁 1 天", DateCountdown.remaining(NOW.plusDays(1).toLocalDateTime(),NOW));
    }
    @Test void finalMinuteAndRounding() {
        var target=NOW.plusMinutes(1).toLocalDateTime();
        assertEquals("距解锁 1 分钟",DateCountdown.remaining(target,NOW));
        assertEquals("距解锁不足 1 分钟",DateCountdown.remaining(target,NOW.plusNanos(1)));
        assertEquals("距解锁 2 分钟",DateCountdown.remaining(target,NOW.minusNanos(1)));
    }
    @Test void dueAndOverdueDoNotClaimCompletion() {
        assertEquals("已到解锁时间",DateCountdown.remaining(NOW.toLocalDateTime(),NOW));
        assertEquals("已到解锁时间",DateCountdown.remaining(NOW.minusDays(3).toLocalDateTime(),NOW));
    }
    @Test void handlesSkippedAndRepeatedLocalMinutes() {
        var beforeJump=ZonedDateTime.parse("2026-03-08T01:55:00-05:00[America/New_York]");
        assertEquals("距解锁 5 分钟",DateCountdown.remaining(LocalDateTime.parse("2026-03-08T02:30"),beforeJump));
        var repeated=ZonedDateTime.parse("2026-11-01T01:15:00-05:00[America/New_York]");
        assertEquals("距解锁 15 分钟",DateCountdown.remaining(LocalDateTime.parse("2026-11-01T01:30"),repeated));
    }
}

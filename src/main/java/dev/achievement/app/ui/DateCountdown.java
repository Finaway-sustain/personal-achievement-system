package dev.achievement.app.ui;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.StringJoiner;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.SimpleLongProperty;

/** Display clock driven by the application's existing minute watcher on the FX thread. */
public final class DateCountdown {
    private static final SimpleLongProperty minuteTick = new SimpleLongProperty();

    private DateCountdown() {}

    public static void refresh() {
        minuteTick.set(minuteTick.get() + 1);
    }

    static StringBinding until(LocalDateTime target) {
        return Bindings.createStringBinding(() -> remaining(target, ZonedDateTime.now()), minuteTick);
    }

    static String remaining(LocalDateTime target, ZonedDateTime now) {
        if (!target.isAfter(now.toLocalDateTime())) return "已到解锁时间";
        var zone = now.getZone();
        var transition = zone.getRules().getTransition(target);
        // The local-time completion check passes a skipped target as soon as the clock jumps.
        var due = transition != null && transition.isGap() ? transition.getInstant()
                : target.atZone(zone).toInstant();
        if (due.isBefore(now.toInstant()) && transition != null && transition.isOverlap()) {
            due = target.atZone(zone).withLaterOffsetAtOverlap().toInstant();
        }
        var left = Duration.between(now.toInstant(), due);
        if (left.compareTo(Duration.ofMinutes(1)) < 0) return "距解锁不足 1 分钟";
        long minutes = left.toMinutes();
        if (left.compareTo(Duration.ofMinutes(minutes)) > 0) minutes++;
        var parts = new StringJoiner(" ", "距解锁 ", "");
        if (minutes >= 1440) parts.add(minutes / 1440 + " 天");
        if (minutes / 60 % 24 != 0) parts.add(minutes / 60 % 24 + " 小时");
        if (minutes % 60 != 0) parts.add(minutes % 60 + " 分钟");
        return parts.toString();
    }
}

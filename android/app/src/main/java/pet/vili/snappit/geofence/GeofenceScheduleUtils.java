package pet.vili.snappit.geofence;

/**
 * Pure schedule, cooldown and radius helpers shared by the native geofence
 * receiver, registrar and unit tests. Mirrors {@code src/lib/schedule.ts}.
 */
public final class GeofenceScheduleUtils {
    public static final float MIN_RADIUS_METERS = 100.0f;
    private static final long MS_PER_HOUR = 3_600_000L;

    private GeofenceScheduleUtils() {}

    /**
     * Parses "HH:MM" into minutes of day (0..1439). Invalid input returns 0.
     * Out-of-range hours and minutes are clamped.
     */
    public static int parseClock(String value) {
        if (value == null) return 0;
        String[] parts = value.split(":");
        if (parts.length < 2) return 0;
        try {
            int rawHours = Integer.parseInt(parts[0].trim());
            int rawMinutes = Integer.parseInt(parts[1].trim());
            int hours = Math.min(23, Math.max(0, rawHours));
            int minutes = Math.min(59, Math.max(0, rawMinutes));
            return hours * 60 + minutes;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * True when {@code nowMinute} (0..1439) falls inside [start, end).
     * Wraps cleanly across midnight (e.g. 22:00–06:00). Equal start and end
     * is treated as always active.
     */
    public static boolean isWithinActiveHours(int nowMinute, String start, String end) {
        int startMinute = parseClock(start);
        int endMinute = parseClock(end);
        int clampedNow = Math.min(1439, Math.max(0, nowMinute));
        if (startMinute == endMinute) return true;
        if (startMinute < endMinute) {
            return clampedNow >= startMinute && clampedNow < endMinute;
        }
        return clampedNow >= startMinute || clampedNow < endMinute;
    }

    /**
     * True while a place is still inside its per-place notification cooldown.
     */
    public static boolean isCooldownActive(long nowMs, long lastNotifiedMs, int cooldownHours) {
        if (lastNotifiedMs <= 0L || cooldownHours <= 0) return false;
        return (nowMs - lastNotifiedMs) < (cooldownHours * MS_PER_HOUR);
    }

    /**
     * Ensures registered Android geofences always meet the 100 m minimum radius.
     */
    public static float clampRadiusMeters(double radiusM) {
        if (!Double.isFinite(radiusM) || radiusM < MIN_RADIUS_METERS) {
            return MIN_RADIUS_METERS;
        }
        return (float) radiusM;
    }
}

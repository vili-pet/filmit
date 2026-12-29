package pet.vili.snappit.geofence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GeofenceScheduleUtilsTest {
    @Test
    public void parseClock_parsesValidTimes() {
        assertEquals(510, GeofenceScheduleUtils.parseClock("08:30"));
        assertEquals(1320, GeofenceScheduleUtils.parseClock("22:00"));
        assertEquals(0, GeofenceScheduleUtils.parseClock("00:00"));
    }

    @Test
    public void parseClock_handlesMalformedAndOutOfRange() {
        assertEquals(0, GeofenceScheduleUtils.parseClock(null));
        assertEquals(0, GeofenceScheduleUtils.parseClock("oops"));
        assertEquals(23 * 60 + 59, GeofenceScheduleUtils.parseClock("25:70"));
    }

    @Test
    public void isWithinActiveHours_normalWindow() {
        assertTrue(GeofenceScheduleUtils.isWithinActiveHours(9 * 60, "08:00", "22:00"));
        assertTrue(GeofenceScheduleUtils.isWithinActiveHours(21 * 60 + 59, "08:00", "22:00"));
        assertFalse(GeofenceScheduleUtils.isWithinActiveHours(7 * 60 + 59, "08:00", "22:00"));
        assertFalse(GeofenceScheduleUtils.isWithinActiveHours(22 * 60, "08:00", "22:00"));
    }

    @Test
    public void isWithinActiveHours_midnightWrap() {
        assertTrue(GeofenceScheduleUtils.isWithinActiveHours(23 * 60 + 30, "22:00", "06:00"));
        assertTrue(GeofenceScheduleUtils.isWithinActiveHours(5 * 60 + 59, "22:00", "06:00"));
        assertFalse(GeofenceScheduleUtils.isWithinActiveHours(6 * 60, "22:00", "06:00"));
        assertFalse(GeofenceScheduleUtils.isWithinActiveHours(21 * 60 + 59, "22:00", "06:00"));
    }

    @Test
    public void isWithinActiveHours_equalStartAndEndAlwaysActive() {
        assertTrue(GeofenceScheduleUtils.isWithinActiveHours(3 * 60 + 15, "08:00", "08:00"));
        assertTrue(GeofenceScheduleUtils.isWithinActiveHours(23 * 60 + 45, "08:00", "08:00"));
    }

    @Test
    public void isCooldownActive_respectsElapsedTime() {
        long hour = 3_600_000L;
        assertFalse(GeofenceScheduleUtils.isCooldownActive(10 * hour, 0L, 4));
        assertFalse(GeofenceScheduleUtils.isCooldownActive(10 * hour, 9 * hour, 0));
        assertTrue(GeofenceScheduleUtils.isCooldownActive(10 * hour, 7 * hour, 4));
        assertFalse(GeofenceScheduleUtils.isCooldownActive(11 * hour, 7 * hour, 4));
        assertFalse(GeofenceScheduleUtils.isCooldownActive(12 * hour, 7 * hour, 4));
    }

    @Test
    public void clampRadiusMeters_enforcesMinimum100m() {
        assertEquals(100.0f, GeofenceScheduleUtils.clampRadiusMeters(30.0), 0.001f);
        assertEquals(100.0f, GeofenceScheduleUtils.clampRadiusMeters(Double.NaN), 0.001f);
        assertEquals(100.0f, GeofenceScheduleUtils.clampRadiusMeters(99.9), 0.001f);
        assertEquals(150.0f, GeofenceScheduleUtils.clampRadiusMeters(150.0), 0.001f);
    }
}

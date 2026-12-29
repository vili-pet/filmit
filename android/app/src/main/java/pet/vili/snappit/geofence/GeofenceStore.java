package pet.vili.snappit.geofence;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * SharedPreferences-backed storage for native geofence configuration,
 * per-place notification cooldown timestamps and pending notification taps.
 */
public final class GeofenceStore {
    private static final String PREFS_NAME = "filmit_geofence_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_PAUSED = "paused";
    private static final String KEY_ACTIVE_START = "active_start";
    private static final String KEY_ACTIVE_END = "active_end";
    private static final String KEY_DWELL_MINUTES = "dwell_minutes";
    private static final String KEY_COOLDOWN_HOURS = "cooldown_hours";
    private static final String KEY_PLACES_JSON = "places_json";
    private static final String KEY_LAST_NOTIFIED_PREFIX = "last_notified_";

    private static final String KEY_PENDING_PLACE_ID = "pending_place_id";
    private static final String KEY_PENDING_PLACE_NAME = "pending_place_name";
    private static final String KEY_PENDING_LAT = "pending_lat";
    private static final String KEY_PENDING_LNG = "pending_lng";
    private static final String KEY_PENDING_HAS_COORD = "pending_has_coord";
    private static final String KEY_PENDING_TAPPED_AT = "pending_tapped_at";

    public static final class PlaceEntry {
        public final String id;
        public final String name;
        public final double lat;
        public final double lng;
        public final double radiusM;

        public PlaceEntry(String id, String name, double lat, double lng, double radiusM) {
            this.id = id;
            this.name = name;
            this.lat = lat;
            this.lng = lng;
            this.radiusM = radiusM;
        }
    }

    public static final class Config {
        public final boolean enabled;
        public final boolean paused;
        public final String activeStart;
        public final String activeEnd;
        public final int dwellMinutes;
        public final int cooldownHours;
        public final List<PlaceEntry> places;

        public Config(
            boolean enabled,
            boolean paused,
            String activeStart,
            String activeEnd,
            int dwellMinutes,
            int cooldownHours,
            List<PlaceEntry> places
        ) {
            this.enabled = enabled;
            this.paused = paused;
            this.activeStart = activeStart;
            this.activeEnd = activeEnd;
            this.dwellMinutes = dwellMinutes;
            this.cooldownHours = cooldownHours;
            this.places = places;
        }
    }

    public static final class PendingArrival {
        public final String placeId;
        public final String placeName;
        public final boolean hasCoord;
        public final double lat;
        public final double lng;
        public final long tappedAt;

        public PendingArrival(
            String placeId,
            String placeName,
            boolean hasCoord,
            double lat,
            double lng,
            long tappedAt
        ) {
            this.placeId = placeId;
            this.placeName = placeName;
            this.hasCoord = hasCoord;
            this.lat = lat;
            this.lng = lng;
            this.tappedAt = tappedAt;
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("placeId", placeId != null ? placeId : JSONObject.NULL);
                obj.put("placeName", placeName != null ? placeName : JSONObject.NULL);
                if (hasCoord) {
                    obj.put("lat", lat);
                    obj.put("lng", lng);
                }
                obj.put("tappedAt", tappedAt);
            } catch (JSONException ignored) {
                // Fields are primitives/strings.
            }
            return obj;
        }
    }

    private GeofenceStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static void saveConfig(Context context, Config config) {
        JSONArray placesArray = new JSONArray();
        for (PlaceEntry place : config.places) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", place.id);
                obj.put("name", place.name);
                obj.put("lat", place.lat);
                obj.put("lng", place.lng);
                obj.put("radiusM", place.radiusM);
                placesArray.put(obj);
            } catch (JSONException ignored) {
                // Skip invalid place entries.
            }
        }
        prefs(context)
            .edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putBoolean(KEY_PAUSED, config.paused)
            .putString(KEY_ACTIVE_START, config.activeStart)
            .putString(KEY_ACTIVE_END, config.activeEnd)
            .putInt(KEY_DWELL_MINUTES, Math.max(1, config.dwellMinutes))
            .putInt(KEY_COOLDOWN_HOURS, Math.max(0, config.cooldownHours))
            .putString(KEY_PLACES_JSON, placesArray.toString())
            .apply();
    }

    public static Config loadConfig(Context context) {
        SharedPreferences p = prefs(context);
        boolean enabled = p.getBoolean(KEY_ENABLED, false);
        boolean paused = p.getBoolean(KEY_PAUSED, false);
        String activeStart = p.getString(KEY_ACTIVE_START, "08:00");
        String activeEnd = p.getString(KEY_ACTIVE_END, "22:00");
        int dwellMinutes = p.getInt(KEY_DWELL_MINUTES, 3);
        int cooldownHours = p.getInt(KEY_COOLDOWN_HOURS, 4);
        String rawPlaces = p.getString(KEY_PLACES_JSON, "[]");
        List<PlaceEntry> places = parsePlaces(rawPlaces);
        return new Config(enabled, paused, activeStart, activeEnd, dwellMinutes, cooldownHours, places);
    }

    public static PlaceEntry findPlace(Context context, String placeId) {
        if (placeId == null) return null;
        for (PlaceEntry entry : loadConfig(context).places) {
            if (placeId.equals(entry.id)) {
                return entry;
            }
        }
        return null;
    }

    public static long getLastNotifiedMs(Context context, String placeId) {
        if (placeId == null) return 0L;
        return prefs(context).getLong(KEY_LAST_NOTIFIED_PREFIX + placeId, 0L);
    }

    public static void setLastNotifiedMs(Context context, String placeId, long timestampMs) {
        if (placeId == null) return;
        prefs(context).edit().putLong(KEY_LAST_NOTIFIED_PREFIX + placeId, timestampMs).apply();
    }

    public static void setPendingArrival(Context context, PendingArrival arrival) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_PENDING_PLACE_ID, arrival.placeId);
        editor.putString(KEY_PENDING_PLACE_NAME, arrival.placeName);
        editor.putBoolean(KEY_PENDING_HAS_COORD, arrival.hasCoord);
        if (arrival.hasCoord) {
            editor.putLong(KEY_PENDING_LAT, Double.doubleToRawLongBits(arrival.lat));
            editor.putLong(KEY_PENDING_LNG, Double.doubleToRawLongBits(arrival.lng));
        }
        editor.putLong(KEY_PENDING_TAPPED_AT, arrival.tappedAt);
        editor.apply();
    }

    public static synchronized PendingArrival consumePendingArrival(Context context) {
        SharedPreferences p = prefs(context);
        long tappedAt = p.getLong(KEY_PENDING_TAPPED_AT, 0L);
        if (tappedAt <= 0L) return null;
        String placeId = p.getString(KEY_PENDING_PLACE_ID, null);
        String placeName = p.getString(KEY_PENDING_PLACE_NAME, null);
        boolean hasCoord = p.getBoolean(KEY_PENDING_HAS_COORD, false);
        double lat = hasCoord ? Double.longBitsToDouble(p.getLong(KEY_PENDING_LAT, 0L)) : 0.0;
        double lng = hasCoord ? Double.longBitsToDouble(p.getLong(KEY_PENDING_LNG, 0L)) : 0.0;
        p.edit()
            .remove(KEY_PENDING_PLACE_ID)
            .remove(KEY_PENDING_PLACE_NAME)
            .remove(KEY_PENDING_HAS_COORD)
            .remove(KEY_PENDING_LAT)
            .remove(KEY_PENDING_LNG)
            .remove(KEY_PENDING_TAPPED_AT)
            .apply();
        return new PendingArrival(placeId, placeName, hasCoord, lat, lng, tappedAt);
    }

    private static List<PlaceEntry> parsePlaces(String raw) {
        List<PlaceEntry> list = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return list;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) continue;
                String id = obj.optString("id", "");
                String name = obj.optString("name", "");
                double lat = obj.optDouble("lat", Double.NaN);
                double lng = obj.optDouble("lng", Double.NaN);
                double radiusM = obj.optDouble("radiusM", GeofenceScheduleUtils.MIN_RADIUS_METERS);
                if (id.isEmpty() || !Double.isFinite(lat) || !Double.isFinite(lng)) continue;
                list.add(new PlaceEntry(id, name, lat, lng, radiusM));
            }
        } catch (JSONException ignored) {
            // Return empty list if corrupted.
        }
        return list;
    }
}

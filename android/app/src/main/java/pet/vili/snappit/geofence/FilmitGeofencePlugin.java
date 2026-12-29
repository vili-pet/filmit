package pet.vili.snappit.geofence;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Capacitor bridge for native Android OS-level geofencing, permissions and
 * arrival notification tap delivery.
 */
@CapacitorPlugin(
    name = "FilmitGeofence",
    permissions = {
        @Permission(
            alias = "location",
            strings = {
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            }
        ),
        @Permission(
            alias = "notifications",
            strings = { Manifest.permission.POST_NOTIFICATIONS }
        )
    }
)
public class FilmitGeofencePlugin extends Plugin {
    private static WeakReference<FilmitGeofencePlugin> activeInstance = new WeakReference<>(null);

    @Override
    public void load() {
        super.load();
        activeInstance = new WeakReference<>(this);
        GeofenceBroadcastReceiver.ensureChannel(getContext());
    }

    @Override
    protected void handleOnDestroy() {
        FilmitGeofencePlugin current = activeInstance.get();
        if (current == this) {
            activeInstance.clear();
        }
        super.handleOnDestroy();
    }

    public static void notifyArrivalTapIfActive(GeofenceStore.PendingArrival arrival) {
        FilmitGeofencePlugin plugin = activeInstance.get();
        if (plugin == null) return;
        JSObject payload = new JSObject();
        payload.put("placeId", arrival.placeId);
        payload.put("placeName", arrival.placeName);
        if (arrival.hasCoord) {
            payload.put("lat", arrival.lat);
            payload.put("lng", arrival.lng);
        }
        payload.put("tappedAt", arrival.tappedAt);
        plugin.notifyListeners("geofenceArrivalTap", payload, true);
    }

    private JSObject permissionSnapshot(Context context) {
        JSObject status = new JSObject();
        status.put("fine", GeofenceRegistrar.hasFineLocation(context) ? "granted" : "denied");
        status.put(
            "background",
            GeofenceRegistrar.hasBackgroundLocation(context) ? "granted" : "denied"
        );
        status.put(
            "notifications",
            GeofenceRegistrar.hasNotificationPermission(context) ? "granted" : "denied"
        );
        return status;
    }

    @PluginMethod
    public void syncConfig(PluginCall call) {
        boolean enabled = call.getBoolean("enabled", false);
        boolean paused = call.getBoolean("paused", false);
        String activeStart = call.getString("activeStart", "08:00");
        String activeEnd = call.getString("activeEnd", "22:00");
        int dwellMinutes = call.getInt("dwellMinutes", 3);
        int cooldownHours = call.getInt("cooldownHours", 4);
        JSArray rawPlaces = call.getArray("places");

        List<GeofenceStore.PlaceEntry> places = new ArrayList<>();
        if (rawPlaces != null) {
            for (int i = 0; i < rawPlaces.length(); i++) {
                try {
                    JSONObject obj = rawPlaces.getJSONObject(i);
                    String id = obj.optString("id", "");
                    String name = obj.optString("name", "");
                    double lat = obj.optDouble("lat", Double.NaN);
                    double lng = obj.optDouble("lng", Double.NaN);
                    double radiusM = obj.optDouble("radiusM", GeofenceScheduleUtils.MIN_RADIUS_METERS);
                    if (id.isEmpty() || !Double.isFinite(lat) || !Double.isFinite(lng)) continue;
                    places.add(new GeofenceStore.PlaceEntry(id, name, lat, lng, radiusM));
                } catch (JSONException ignored) {
                    // Ignore malformed entries.
                }
            }
        }

        GeofenceStore.Config config = new GeofenceStore.Config(
            enabled,
            paused,
            activeStart,
            activeEnd,
            dwellMinutes,
            cooldownHours,
            places
        );
        Context context = getContext();
        GeofenceStore.saveConfig(context, config);
        GeofenceBroadcastReceiver.ensureChannel(context);

        GeofenceRegistrar.sync(context, registeredCount -> {
            JSObject result = permissionSnapshot(context);
            result.put("registeredCount", registeredCount);
            call.resolve(result);
        });
    }

    @PluginMethod
    public void getPermissionStatus(PluginCall call) {
        call.resolve(permissionSnapshot(getContext()));
    }

    @PluginMethod
    public void requestPermissions(PluginCall call) {
        Context context = getContext();
        List<String> aliases = new ArrayList<>();
        if (!GeofenceRegistrar.hasFineLocation(context)) {
            aliases.add("location");
        }
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !GeofenceRegistrar.hasNotificationPermission(context)
        ) {
            aliases.add("notifications");
        }
        if (aliases.isEmpty()) {
            call.resolve(permissionSnapshot(context));
            return;
        }
        requestPermissionForAliases(
            aliases.toArray(new String[0]),
            call,
            "onPermissionsResult"
        );
    }

    @PermissionCallback
    private void onPermissionsResult(PluginCall call) {
        Context context = getContext();
        GeofenceBroadcastReceiver.ensureChannel(context);
        call.resolve(permissionSnapshot(context));
    }

    @PluginMethod
    public void openLocationSettings(PluginCall call) {
        Context context = getContext();
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", context.getPackageName(), null));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            call.resolve();
        } catch (Exception error) {
            call.reject("Asetuksia ei voitu avata.", error);
        }
    }

    @PluginMethod
    public void consumePendingArrival(PluginCall call) {
        GeofenceStore.PendingArrival pending = GeofenceStore.consumePendingArrival(getContext());
        JSObject result = new JSObject();
        if (pending == null) {
            result.put("arrival", JSObject.NULL);
            call.resolve(result);
            return;
        }
        JSObject arrival = new JSObject();
        arrival.put("placeId", pending.placeId);
        arrival.put("placeName", pending.placeName);
        if (pending.hasCoord) {
            arrival.put("lat", pending.lat);
            arrival.put("lng", pending.lng);
        }
        arrival.put("tappedAt", pending.tappedAt);
        result.put("arrival", arrival);
        call.resolve(result);
    }
}

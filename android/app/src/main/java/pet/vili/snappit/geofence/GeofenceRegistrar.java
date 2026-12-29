package pet.vili.snappit.geofence;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import androidx.core.content.ContextCompat;
import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import java.util.ArrayList;
import java.util.List;

/**
 * Registers and clears OS-managed dwell geofences via Play Services
 * GeofencingClient using an explicit mutable PendingIntent.
 */
public final class GeofenceRegistrar {
    private static final String TAG = "FilmitGeofence";
    private static final int MAX_GEOFENCES = 100;
    private static final int NOTIFICATION_RESPONSIVENESS_MS = 30_000;

    public interface Callback {
        void onComplete(int registeredCount);
    }

    private GeofenceRegistrar() {}

    public static boolean hasFineLocation(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasBackgroundLocation(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return true;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasNotificationPermission(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED;
    }

    private static PendingIntent buildPendingIntent(Context context) {
        Intent intent = new Intent(context.getApplicationContext(), GeofenceBroadcastReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        return PendingIntent.getBroadcast(context.getApplicationContext(), 0, intent, flags);
    }

    @SuppressLint("MissingPermission")
    public static void sync(Context context, Callback callback) {
        Context appContext = context.getApplicationContext();
        GeofencingClient client = LocationServices.getGeofencingClient(appContext);
        PendingIntent pendingIntent = buildPendingIntent(appContext);
        GeofenceStore.Config config = GeofenceStore.loadConfig(appContext);

        client
            .removeGeofences(pendingIntent)
            .addOnCompleteListener(removeTask -> {
                if (
                    !config.enabled
                        || config.paused
                        || config.places.isEmpty()
                        || !hasFineLocation(appContext)
                        || !hasBackgroundLocation(appContext)
                ) {
                    if (callback != null) callback.onComplete(0);
                    return;
                }

                List<Geofence> geofences = new ArrayList<>();
                int loiteringDelayMs = Math.max(1, config.dwellMinutes) * 60_000;
                int limit = Math.min(config.places.size(), MAX_GEOFENCES);
                for (int i = 0; i < limit; i++) {
                    GeofenceStore.PlaceEntry place = config.places.get(i);
                    float radius = GeofenceScheduleUtils.clampRadiusMeters(place.radiusM);
                    geofences.add(
                        new Geofence.Builder()
                            .setRequestId(place.id)
                            .setCircularRegion(place.lat, place.lng, radius)
                            .setExpirationDuration(Geofence.NEVER_EXPIRE)
                            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_DWELL)
                            .setLoiteringDelay(loiteringDelayMs)
                            .setNotificationResponsiveness(NOTIFICATION_RESPONSIVENESS_MS)
                            .build()
                    );
                }

                GeofencingRequest request = new GeofencingRequest.Builder()
                    .setInitialTrigger(0)
                    .addGeofences(geofences)
                    .build();

                try {
                    client
                        .addGeofences(request, pendingIntent)
                        .addOnSuccessListener(unused -> {
                            Log.d(TAG, "Registered " + geofences.size() + " dwell geofences");
                            if (callback != null) callback.onComplete(geofences.size());
                        })
                        .addOnFailureListener(error -> {
                            Log.w(TAG, "Failed to register geofences", error);
                            if (callback != null) callback.onComplete(0);
                        });
                } catch (SecurityException error) {
                    Log.w(TAG, "Missing location permission for geofences", error);
                    if (callback != null) callback.onComplete(0);
                }
            });
    }
}

package pet.vili.snappit.geofence;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;
import java.util.Calendar;
import java.util.List;
import pet.vili.snappit.MainActivity;

/**
 * Receives OS geofence dwell events without spinning up the WebView,
 * applying pause, active-hours and per-place cooldown filters natively.
 */
public class GeofenceBroadcastReceiver extends BroadcastReceiver {
    private static final String TAG = "FilmitGeofence";
    public static final String CHANNEL_ID = "arrival";
    public static final String EXTRA_ACTION = "filmit_action";
    public static final String ACTION_CAPTURE = "capture";
    public static final String EXTRA_PLACE_ID = "filmit_place_id";
    public static final String EXTRA_PLACE_NAME = "filmit_place_name";
    public static final String EXTRA_PLACE_LAT = "filmit_place_lat";
    public static final String EXTRA_PLACE_LNG = "filmit_place_lng";

    @Override
    public void onReceive(Context context, Intent intent) {
        GeofencingEvent event = GeofencingEvent.fromIntent(intent);
        if (event == null || event.hasError()) {
            if (event != null) {
                Log.w(TAG, "Geofencing error code: " + event.getErrorCode());
            }
            return;
        }
        if (event.getGeofenceTransition() != Geofence.GEOFENCE_TRANSITION_DWELL) {
            return;
        }

        GeofenceStore.Config config = GeofenceStore.loadConfig(context);
        if (!config.enabled || config.paused) {
            return;
        }

        Calendar calendar = Calendar.getInstance();
        int nowMinute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
        if (!GeofenceScheduleUtils.isWithinActiveHours(nowMinute, config.activeStart, config.activeEnd)) {
            return;
        }

        List<Geofence> triggering = event.getTriggeringGeofences();
        if (triggering == null || triggering.isEmpty()) {
            return;
        }

        long nowMs = System.currentTimeMillis();
        for (Geofence geofence : triggering) {
            String placeId = geofence.getRequestId();
            GeofenceStore.PlaceEntry place = GeofenceStore.findPlace(context, placeId);
            if (place == null) continue;

            long lastNotifiedMs = GeofenceStore.getLastNotifiedMs(context, place.id);
            if (GeofenceScheduleUtils.isCooldownActive(nowMs, lastNotifiedMs, config.cooldownHours)) {
                continue;
            }

            GeofenceStore.setLastNotifiedMs(context, place.id, nowMs);
            postArrivalNotification(context, place);
        }
    }

    @SuppressLint("MissingPermission")
    private void postArrivalNotification(Context context, GeofenceStore.PlaceEntry place) {
        if (!GeofenceRegistrar.hasNotificationPermission(context)) {
            Log.d(TAG, "Skipping arrival notification; POST_NOTIFICATIONS not granted");
            return;
        }

        ensureChannel(context);

        Intent tapIntent = new Intent(context, MainActivity.class);
        tapIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        tapIntent.putExtra(EXTRA_ACTION, ACTION_CAPTURE);
        tapIntent.putExtra(EXTRA_PLACE_ID, place.id);
        tapIntent.putExtra(EXTRA_PLACE_NAME, place.name);
        tapIntent.putExtra(EXTRA_PLACE_LAT, place.lat);
        tapIntent.putExtra(EXTRA_PLACE_LNG, place.lng);

        int notificationId = place.id.hashCode() & 0x7fffffff;
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(context, notificationId, tapIntent, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(context.getApplicationInfo().icon)
            .setContentTitle("Saavuit: " + place.name)
            .setContentText("Tallenna 7 sekunnin filmi?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent);

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build());
        } catch (SecurityException error) {
            Log.w(TAG, "Notification permission denied while posting arrival alert", error);
        }
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel existing = manager.getNotificationChannel(CHANNEL_ID);
        if (existing != null) return;
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID,
            "Saapumismuistutukset",
            NotificationManager.IMPORTANCE_HIGH
        );
        channel.setLockscreenVisibility(NotificationCompat.VISIBILITY_PRIVATE);
        manager.createNotificationChannel(channel);
    }
}

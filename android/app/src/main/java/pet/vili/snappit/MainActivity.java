package pet.vili.snappit;

import android.content.Intent;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import pet.vili.snappit.geofence.FilmitGeofencePlugin;
import pet.vili.snappit.geofence.GeofenceBroadcastReceiver;
import pet.vili.snappit.geofence.GeofenceStore;
import pet.vili.snappit.montage.FilmitMontagePlugin;

public class MainActivity extends BridgeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(FilmitGeofencePlugin.class);
        registerPlugin(FilmitMontagePlugin.class);
        super.onCreate(savedInstanceState);
        handleArrivalIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleArrivalIntent(intent);
    }

    private void handleArrivalIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getStringExtra(GeofenceBroadcastReceiver.EXTRA_ACTION);
        if (!GeofenceBroadcastReceiver.ACTION_CAPTURE.equals(action)) return;

        String placeId = intent.getStringExtra(GeofenceBroadcastReceiver.EXTRA_PLACE_ID);
        String placeName = intent.getStringExtra(GeofenceBroadcastReceiver.EXTRA_PLACE_NAME);
        boolean hasCoord =
            intent.hasExtra(GeofenceBroadcastReceiver.EXTRA_PLACE_LAT)
                && intent.hasExtra(GeofenceBroadcastReceiver.EXTRA_PLACE_LNG);
        double lat = hasCoord
            ? intent.getDoubleExtra(GeofenceBroadcastReceiver.EXTRA_PLACE_LAT, 0.0)
            : 0.0;
        double lng = hasCoord
            ? intent.getDoubleExtra(GeofenceBroadcastReceiver.EXTRA_PLACE_LNG, 0.0)
            : 0.0;

        GeofenceStore.PendingArrival arrival = new GeofenceStore.PendingArrival(
            placeId,
            placeName,
            hasCoord,
            lat,
            lng,
            System.currentTimeMillis()
        );
        GeofenceStore.setPendingArrival(this, arrival);
        FilmitGeofencePlugin.notifyArrivalTapIfActive(arrival);

        // Clear action so configuration changes do not re-trigger camera launch.
        intent.removeExtra(GeofenceBroadcastReceiver.EXTRA_ACTION);
    }
}

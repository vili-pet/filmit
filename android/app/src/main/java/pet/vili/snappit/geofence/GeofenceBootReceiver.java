package pet.vili.snappit.geofence;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Re-registers saved geofences after device reboot or app update.
 */
public class GeofenceBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        if (
            !Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
        ) {
            return;
        }
        PendingResult pendingResult = goAsync();
        try {
            GeofenceRegistrar.sync(context, registeredCount -> pendingResult.finish());
        } catch (Exception ignored) {
            pendingResult.finish();
        }
    }
}

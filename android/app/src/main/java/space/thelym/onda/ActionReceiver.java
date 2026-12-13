package space.thelym.onda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationManagerCompat;

/** Recibe los botones de la notificación y se los pasa al servicio de reproducción. */
public class ActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PlaybackService service = PlaybackService.get();
        if (service != null) {
            service.handleAction(intent.getAction());
        } else {
            // La app ya no está en marcha: la notificación es antigua, se retira.
            NotificationManagerCompat.from(context).cancel(PlaybackService.NOTIFICATION_ID);
        }
    }
}

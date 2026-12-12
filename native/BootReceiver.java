package ar.alertacrecidascba.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reinicia el monitoreo al prender el celular o actualizar la app. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        boolean activo = context.getSharedPreferences(MonitorService.PREFS, Context.MODE_PRIVATE)
                .getBoolean(MonitorService.K_ACTIVO, false);
        if (activo) {
            try { MonitorService.iniciar(context); } catch (Exception ignored) { }
        }
    }
}

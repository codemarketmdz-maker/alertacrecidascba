package ar.alertacrecidascba.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.app.NotificationManagerCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

@CapacitorPlugin(
    name = "Monitor",
    permissions = { @Permission(strings = { Manifest.permission.POST_NOTIFICATIONS }, alias = "notifications") }
)
public class MonitorPlugin extends Plugin {

    @PluginMethod
    public void iniciar(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "permisoCb");
            return;
        }
        arrancar(call);
    }

    @PermissionCallback
    private void permisoCb(PluginCall call) {
        // Aunque el permiso se niegue, el servicio corre; solo que no se verán las notificaciones.
        arrancar(call);
    }

    private void arrancar(PluginCall call) {
        Context c = getContext();
        c.getSharedPreferences(MonitorService.PREFS, Context.MODE_PRIVATE).edit().putBoolean(MonitorService.K_ACTIVO, true).apply();
        try {
            MonitorService.iniciar(c);
            call.resolve(estadoObj());
        } catch (Exception e) {
            call.reject("No se pudo iniciar el monitoreo: " + e.getMessage());
        }
    }

    @PluginMethod
    public void detener(PluginCall call) {
        Context c = getContext();
        c.getSharedPreferences(MonitorService.PREFS, Context.MODE_PRIVATE).edit().putBoolean(MonitorService.K_ACTIVO, false).apply();
        MonitorService.detener(c);
        call.resolve(estadoObj());
    }

    @PluginMethod
    public void estado(PluginCall call) {
        call.resolve(estadoObj());
    }

    private JSObject estadoObj() {
        Context c = getContext();
        JSObject r = new JSObject();
        r.put("activo", c.getSharedPreferences(MonitorService.PREFS, Context.MODE_PRIVATE).getBoolean(MonitorService.K_ACTIVO, false));
        r.put("notificaciones", NotificationManagerCompat.from(c).areNotificationsEnabled());
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        r.put("bateria", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        return r;
    }

    @PluginMethod
    public void pedirBateria(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject("No se pudo abrir el ajuste de batería: " + e.getMessage());
        }
    }

    @PluginMethod
    public void abrirAjustes(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getContext().getPackageName());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject("No se pudieron abrir los ajustes: " + e.getMessage());
        }
    }

    @PluginMethod
    public void probar(PluginCall call) {
        MonitorService.notificarPrueba(getContext());
        call.resolve();
    }
}

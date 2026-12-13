package ar.alertacrecidascba.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio en primer plano: mantiene una notificación fija con el estado de los ríos y playas
 * y manda alertas (con sonido y vibración) cuando el riesgo sube. Funciona con la app cerrada.
 */
public class MonitorService extends Service {
    static final String PREFS = "monitor";
    static final String K_ACTIVO = "activo", K_ESTADO = "estado", K_VISTOS = "vistos", K_ULTIMO = "ultimo";
    static final String CH_FIJA = "estado_fijo", CH_ALERTA = "alertas_crecida";
    static final int ID_FIJA = 1001;
    static final int MINUTOS = 10;
    static final double[] UMBRAL = {3, 15, 30};
    static final double SUELO = 30;

    static class Lugar {
        final String nom, rio, dep; final double cLat, cLon, tv;
        Lugar(String nom, String rio, String dep, double cLat, double cLon, double tv) {
            this.nom = nom; this.rio = rio; this.dep = dep; this.cLat = cLat; this.cLon = cLon; this.tv = tv;
        }
    }

    static class Res {
        final Lugar l; final int lv; final double ult3, prox3; final List<String> smn = new ArrayList<>();
        Res(Lugar l, int lv, double ult3, double prox3) { this.l = l; this.lv = lv; this.ult3 = ult3; this.prox3 = prox3; }
        int efectivo() { return Math.max(lv, smn.isEmpty() ? 0 : 1); }
    }

    static final Lugar[] LUGARES = {
        new Lugar("Capilla del Monte", "Calabalumba", "punilla", -30.83, -64.47, 0.5),
        new Lugar("Río Ceballos", "Río Ceballos", "colon", -31.13, -64.39, 0.5),
        new Lugar("Unquillo", "Río Unquillo", "colon", -31.21, -64.40, 0.5),
        new Lugar("Cosquín", "Río Cosquín", "punilla", -31.25, -64.65, 1.5),
        new Lugar("Tanti", "Río Tanti", "punilla", -31.37, -64.68, 0.5),
        new Lugar("Icho Cruz", "Río San Antonio", "punilla", -31.55, -64.72, 1),
        new Lugar("San Antonio de Arredondo", "Río San Antonio", "punilla", -31.55, -64.72, 1.5),
        new Lugar("Villa Carlos Paz", "Río San Antonio", "punilla", -31.55, -64.72, 2),
        new Lugar("Mina Clavero", "Río Mina Clavero", "san alberto", -31.66, -64.86, 1),
        new Lugar("Nono", "Río Chico de Nono", "san alberto", -31.76, -64.88, 1),
        new Lugar("Los Reartes", "Río Los Reartes", "calamuchita", -31.88, -64.72, 1),
        new Lugar("Santa Rosa de Calamuchita", "Río Santa Rosa", "calamuchita", -32.02, -64.75, 1.5)
    };

    private ScheduledExecutorService ex;

    public static void iniciar(Context c) {
        Intent i = new Intent(c, MonitorService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    public static void detener(Context c) {
        c.stopService(new Intent(c, MonitorService.class));
    }

    static void crearCanales(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel fija = new NotificationChannel(CH_FIJA, "Estado de ríos y playas", NotificationManager.IMPORTANCE_LOW);
        fija.setDescription("Notificación fija que muestra si hay alertas de crecida");
        fija.setShowBadge(false);
        fija.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(fija);
        NotificationChannel al = new NotificationChannel(CH_ALERTA, "Alertas de crecida", NotificationManager.IMPORTANCE_HIGH);
        al.setDescription("Avisos cuando puede crecer un río o hay tormenta fuerte");
        al.enableVibration(true);
        al.setVibrationPattern(new long[]{0, 600, 300, 600, 300, 900});
        al.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(al);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        crearCanales(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = fija("Iniciando monitoreo…", "Buscando lluvia en las sierras", "", Color.parseColor("#2e7d4f"));
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID_FIJA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(ID_FIJA, n);
        if (ex == null) {
            ex = Executors.newSingleThreadScheduledExecutor();
            ex.scheduleWithFixedDelay(this::ciclo, 0, MINUTOS, TimeUnit.MINUTES);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (ex != null) ex.shutdownNow();
        ex = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    // ---------- ciclo de monitoreo ----------
    private void ciclo() {
        PowerManager.WakeLock wl = null;
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alertacrecidas:ciclo");
            wl.acquire(90000L);
            Res[] res = calcularLluvia();
            cargarSMN(res);
            publicar(res);
        } catch (Throwable e) {
            String ult = getSharedPreferences(PREFS, MODE_PRIVATE).getString(K_ULTIMO, "sin datos todavía");
            actualizarFija("Sin conexión: no pude actualizar", "Último estado: " + ult + ". Reintento en unos minutos. Mirá el cielo hacia las sierras.", "", Color.parseColor("#5b6a66"));
        } finally {
            if (wl != null && wl.isHeld()) wl.release();
        }
    }

    private Res[] calcularLluvia() throws Exception {
        StringBuilder la = new StringBuilder(), lo = new StringBuilder();
        for (Lugar l : LUGARES) {
            if (la.length() > 0) { la.append(','); lo.append(','); }
            la.append(String.format(Locale.US, "%.4f", l.cLat));
            lo.append(String.format(Locale.US, "%.4f", l.cLon));
        }
        String txt = get("https://api.open-meteo.com/v1/forecast?latitude=" + la + "&longitude=" + lo
                + "&hourly=precipitation&past_days=4&forecast_days=2&timezone=GMT");
        org.json.JSONArray arr = txt.trim().startsWith("[") ? new org.json.JSONArray(txt) : new org.json.JSONArray().put(new JSONObject(txt));
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        long ahora = System.currentTimeMillis();
        Res[] out = new Res[LUGARES.length];
        for (int i = 0; i < LUGARES.length; i++) {
            JSONObject h = arr.getJSONObject(i).getJSONObject("hourly");
            org.json.JSONArray t = h.getJSONArray("time"), p = h.getJSONArray("precipitation");
            int n = t.length();
            for (int k = 0; k < t.length(); k++) {
                if (f.parse(t.getString(k)).getTime() > ahora) { n = k; break; }
            }
            double ult3 = suma(p, n - 3, n), prox3 = suma(p, n, n + 3), prev72 = suma(p, n - 75, n - 3);
            int lv = 0;
            for (double u : UMBRAL) if (ult3 + prox3 >= u) lv++;
            if (lv > 0 && prev72 >= SUELO) lv = Math.min(3, lv + 1);
            out[i] = new Res(LUGARES[i], lv, ult3, prox3);
        }
        return out;
    }

    private static double suma(org.json.JSONArray a, int i, int j) {
        double s = 0;
        for (int k = Math.max(0, i); k < Math.min(a.length(), j); k++) s += a.optDouble(k, 0);
        return s;
    }

    private void cargarSMN(Res[] res) {
        try {
            String xml = get("https://ssl.smn.gob.ar/CAP/AR.php");
            Matcher it = Pattern.compile("<item>([\\s\\S]*?)</item>").matcher(xml);
            while (it.find()) {
                String s = it.group(1), link = tag(s, "link"), desc = tag(s, "description");
                if (!link.contains("avisocortoplazo")) continue;
                Matcher c = Pattern.compile("CORDOBA:\\s*([^.]*)\\.", Pattern.CASE_INSENSITIVE).matcher(desc);
                if (!c.find()) continue;
                Matcher t = Pattern.compile("(\\d{4})_(\\d{2})_(\\d{2})_(\\d{2})(\\d{2})_cap").matcher(link);
                if (t.find()) {
                    Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
                    cal.clear();
                    cal.set(Integer.parseInt(t.group(1)), Integer.parseInt(t.group(2)) - 1, Integer.parseInt(t.group(3)),
                            Integer.parseInt(t.group(4)), Integer.parseInt(t.group(5)));
                    if (System.currentTimeMillis() - cal.getTimeInMillis() > 12L * 3600L * 1000L) continue;
                }
                Set<String> deptos = new HashSet<>();
                for (String d : c.group(1).split(" - ")) deptos.add(norm(d));
                for (Res r : res) if (deptos.contains(r.l.dep)) r.smn.add(link);
            }
        } catch (Exception ignored) { }
    }

    private static String tag(String s, String n) {
        Matcher m = Pattern.compile("<" + n + ">([\\s\\S]*?)</" + n + ">").matcher(s);
        return m.find() ? m.group(1).replace("<![CDATA[", "").replace("]]>", "").trim() : "";
    }

    private static String norm(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "").trim();
    }

    private static String get(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "alertacrecidasCBA/1.0");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    // ---------- textos y notificaciones ----------
    private static String tipo(Res r) {
        String t;
        if (r.lv >= 3) t = "PELIGRO: salí del agua YA";
        else if (r.lv == 2) t = "Salí del agua, el río puede crecer";
        else if (r.lv == 1) t = "Atento: llueve en las sierras";
        else t = "Aviso de tormenta del SMN";
        if (r.lv > 0 && !r.smn.isEmpty()) t += " (y aviso del SMN)";
        return t;
    }

    private static String hora() {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/Argentina/Cordoba"));
        return f.format(new Date());
    }

    private void publicar(Res[] res) throws Exception {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        JSONObject estado = new JSONObject(sp.getString(K_ESTADO, "{}"));
        Set<String> vistos = new HashSet<>(sp.getStringSet(K_VISTOS, new HashSet<String>()));
        if (vistos.size() > 200) vistos.clear();
        long ahora = System.currentTimeMillis();
        List<Res> con = new ArrayList<>();

        for (int i = 0; i < res.length; i++) {
            Res r = res[i];
            if (r.efectivo() > 0) con.add(r);
            JSONObject prev = estado.optJSONObject(r.l.nom);
            int plv = prev == null ? 0 : prev.optInt("lv", 0);
            long pt = prev == null ? 0 : prev.optLong("t", 0);
            boolean subio = r.lv >= 1 && r.lv > plv;
            boolean recordar = r.lv >= 2 && ahora - pt > 3L * 3600L * 1000L;
            boolean smnNuevo = false;
            for (String link : r.smn) {
                if (vistos.add(r.l.nom + "|" + link)) smnNuevo = true;
            }
            if (subio || recordar || smnNuevo) {
                alerta(i, r);
                pt = ahora;
            }
            estado.put(r.l.nom, new JSONObject().put("lv", r.lv).put("t", r.lv < 1 ? 0 : pt));
        }
        sp.edit().putString(K_ESTADO, estado.toString()).putStringSet(K_VISTOS, vistos).apply();

        Collections.sort(con, new Comparator<Res>() {
            @Override public int compare(Res a, Res b) { return b.efectivo() - a.efectivo(); }
        });
        String h = hora();
        if (con.isEmpty()) {
            String t = "Sin alertas en los " + res.length + " ríos y playas de Córdoba";
            sp.edit().putString(K_ULTIMO, "todo en calma a las " + h).apply();
            actualizarFija("Todo en calma", t + " · actualizado " + h, t + ".\nActualizado a las " + h + ".", Color.parseColor("#2e7d4f"));
        } else {
            int peor = con.get(0).efectivo();
            String nivel = peor >= 3 ? "PELIGRO" : peor == 2 ? "ALERTA" : "ATENCIÓN";
            String donde = con.size() == 1 ? con.get(0).l.nom : con.size() + " lugares";
            StringBuilder big = new StringBuilder();
            for (Res r : con) big.append("• ").append(r.l.nom).append(": ").append(tipo(r)).append('\n');
            big.append("Actualizado a las ").append(h).append('.');
            String corto = con.get(0).l.nom + ": " + tipo(con.get(0)) + (con.size() > 1 ? " y " + (con.size() - 1) + " más" : "");
            int color = Color.parseColor(peor >= 3 ? "#c8322b" : peor == 2 ? "#e8812c" : "#b8960c");
            sp.edit().putString(K_ULTIMO, nivel.toLowerCase(Locale.ROOT) + " en " + donde + " a las " + h).apply();
            actualizarFija(nivel + " en " + donde, corto, big.toString(), color);
        }
    }

    private PendingIntent abrirApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification fija(String titulo, String texto, String grande, int color) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH_FIJA)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setColor(color)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(abrirApp());
        if (grande != null && grande.length() > 0) b.setStyle(new NotificationCompat.BigTextStyle().bigText(grande));
        return b.build();
    }

    private void actualizarFija(String titulo, String texto, String grande, int color) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        nm.notify(ID_FIJA, fija(titulo, texto, grande, color));
    }

    private void alerta(int idx, Res r) {
        String titulo, cuerpo;
        if (r.lv >= 3) {
            titulo = "PELIGRO en " + r.l.nom + ": salí del agua YA";
            cuerpo = "Hay lluvia muy fuerte en las sierras sobre el río. El agua puede llegar en ~" + horas(r.l.tv)
                    + " o menos, aunque ahí haya sol. Salí del río, alejate de la orilla y subí a un lugar alto.";
        } else if (r.lv == 2) {
            titulo = "Salí del agua en " + r.l.nom;
            cuerpo = "Llueve fuerte en las sierras y el río puede crecer en ~" + horas(r.l.tv)
                    + " o menos, aunque ahí haya sol. Salí del agua y alejate de la orilla.";
        } else if (r.lv == 1) {
            titulo = "Atento en " + r.l.nom;
            cuerpo = "Está lloviendo en las sierras, río arriba. Quedate cerca de la salida y fijate si el agua se pone marrón o sube.";
        } else {
            titulo = "Aviso de tormenta del SMN en " + r.l.nom;
            cuerpo = "El Servicio Meteorológico avisó tormentas fuertes en esta zona. Fijate en el río y salí del agua si ves señales de crecida.";
        }
        if (r.lv >= 1 && !r.smn.isEmpty()) cuerpo += " Además hay un aviso del SMN.";
        int color = Color.parseColor(r.lv >= 3 ? "#c8322b" : r.lv == 2 ? "#e8812c" : "#b8960c");
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH_ALERTA)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(cuerpo))
            .setColor(color)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(r.lv >= 2 ? NotificationCompat.CATEGORY_ALARM : NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(abrirApp());
        ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(2000 + idx, b.build());
    }

    private static String horas(double h) {
        return h < 1 ? "media hora" : (h == Math.floor(h) ? String.valueOf((int) h) : String.valueOf(h)) + " h";
    }

    /** Notificación de prueba para comprobar que los avisos llegan. */
    static void notificarPrueba(Context c) {
        crearCanales(c);
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CH_ALERTA)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Prueba: los avisos funcionan")
            .setContentText("Así te vamos a avisar si puede crecer un río. Esto es solo una prueba.")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pi);
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(3000, b.build());
    }
}

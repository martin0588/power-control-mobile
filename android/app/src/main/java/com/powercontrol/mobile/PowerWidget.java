package com.powercontrol.mobile;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;
import android.widget.Toast;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Widget de inicio: un equipo por widget, con estado y botones rápidos. */
public class PowerWidget extends AppWidgetProvider {
    static final String ACTION_REFRESH = "com.powercontrol.mobile.REFRESH";
    static final String ACTION_DO = "com.powercontrol.mobile.DO";
    static final String ACTION_PINNED = "com.powercontrol.mobile.PINNED";
    static final String EXTRA_HOST = "host", EXTRA_ACTION = "action";
    static final String WPREFS = "power_widgets";

    static final int GREEN = 0xFF3DDC97, RED = 0xFFFF5C7A, AMBER = 0xFFFFB547, MUTED = 0xFF8C9BB5;

    static SharedPreferences wprefs(Context c) { return c.getSharedPreferences(WPREFS, Context.MODE_PRIVATE); }

    static void assign(Context c, int widgetId, String hostId) {
        wprefs(c).edit().putString("w_" + widgetId, hostId).apply();
    }

    /** Equipo del widget; si no tiene uno asignado (o se borró) usa el primero. */
    static JSONObject hostFor(Context c, int widgetId) {
        String id = wprefs(c).getString("w_" + widgetId, null);
        JSONObject h = id == null ? null : PowerApi.host(c, id);
        if (h == null) { JSONArray a = PowerApi.hosts(c); h = a.length() > 0 ? a.optJSONObject(0) : null; }
        return h;
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : m.getAppWidgetIds(new ComponentName(c, PowerWidget.class))) draw(c, m, id);
    }

    private static PendingIntent broadcast(Context c, String action, String hostId, String what, int req) {
        // Se ejecuta dentro de una actividad invisible: HyperOS corta la red a las apps en segundo plano.
        Intent i = new Intent(c, WidgetRunActivity.class).setAction(action)
                .setData(android.net.Uri.parse("powercontrol://run/" + req))
                .putExtra(EXTRA_HOST, hostId).putExtra(EXTRA_ACTION, what)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent confirm(Context c, String hostId, String what, int req) {
        Intent i = new Intent(c, WidgetActionActivity.class)
                .putExtra(EXTRA_HOST, hostId).putExtra(EXTRA_ACTION, what)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void draw(Context c, AppWidgetManager m, int wid) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_power);
        JSONObject h = hostFor(c, wid);
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_header, open);
        if (h == null) {
            v.setTextViewText(R.id.w_name, "POWER CONTROL");
            v.setTextViewText(R.id.w_status, "Toca para agregar un equipo");
            v.setTextColor(R.id.w_dot, MUTED);
            for (int id : new int[]{R.id.w_lock, R.id.w_sleep, R.id.w_reboot, R.id.w_off, R.id.w_wake, R.id.w_refresh})
                v.setOnClickPendingIntent(id, open);
            m.updateAppWidget(wid, v);
            return;
        }
        String hid = h.optString("id");
        SharedPreferences p = wprefs(c);
        // Tocar el nombre: elegir qué equipo muestra este widget. Tocar el icono: abrir la app.
        Intent pick = new Intent(c, WidgetConfigActivity.class)
                .setData(android.net.Uri.parse("powercontrol://widget/" + wid))
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        v.setOnClickPendingIntent(R.id.w_header, PendingIntent.getActivity(c, wid * 10 + 9, pick,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.w_icon, open);
        String name = h.optString("name");
        v.setTextViewText(R.id.w_icon, name.toLowerCase(Locale.ROOT).contains("lap") ? "💻" : "🖥️");
        v.setTextViewText(R.id.w_name, name);
        v.setTextViewText(R.id.w_status, p.getString("st_" + hid, "Toca ↻ para comprobar"));
        v.setTextColor(R.id.w_dot, p.getInt("sc_" + hid, MUTED));

        int base = wid * 10;
        v.setOnClickPendingIntent(R.id.w_refresh, broadcast(c, ACTION_REFRESH, hid, "status", base));
        v.setOnClickPendingIntent(R.id.w_lock, broadcast(c, ACTION_DO, hid, "lock", base + 1));
        v.setOnClickPendingIntent(R.id.w_wake, broadcast(c, ACTION_DO, hid, "wake", base + 2));
        v.setOnClickPendingIntent(R.id.w_sleep, confirm(c, hid, "suspend", base + 3));
        v.setOnClickPendingIntent(R.id.w_reboot, confirm(c, hid, "reboot", base + 4));
        v.setOnClickPendingIntent(R.id.w_off, confirm(c, hid, "poweroff", base + 5));
        m.updateAppWidget(wid, v);
    }

    static void setStatus(Context c, String hostId, String text, int color) {
        wprefs(c).edit().putString("st_" + hostId, text).putInt("sc_" + hostId, color).apply();
        updateAll(c);
    }

    static String now() { return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()); }

    static void checkStatus(Context c, JSONObject h) {
        String hid = h.optString("id");
        try { setStatus(c, hid, "En línea · " + PowerApi.status(h) + " · " + now(), GREEN); }
        catch (Exception e) { setStatus(c, hid, PowerApi.friendlyError(e) + " · " + now(), RED); }
    }

    static void toast(Context c, String s) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_SHORT).show());
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) draw(c, m, id);
        // Actualiza el estado de todos los equipos en segundo plano
        Context app = c.getApplicationContext();
        new Thread(() -> {
            JSONArray a = PowerApi.hosts(app);
            for (int i = 0; i < a.length(); i++) { JSONObject h = a.optJSONObject(i); if (h != null) checkStatus(app, h); }
        }).start();
    }

    @Override public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor e = wprefs(c).edit();
        for (int id : ids) e.remove("w_" + id);
        e.apply();
    }

    @Override public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (ACTION_PINNED.equals(a)) {
            int wid = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
            String hid = intent.getStringExtra(EXTRA_HOST);
            if (wid != -1 && hid != null) { assign(c, wid, hid); draw(c, AppWidgetManager.getInstance(c), wid); }
            return;
        }
        if (!ACTION_REFRESH.equals(a) && !ACTION_DO.equals(a)) { super.onReceive(c, intent); return; }

        // Compatibilidad con widgets antiguos: hacer el trabajo en la actividad visible.
        Intent run = new Intent(intent).setClass(c, WidgetRunActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try { c.startActivity(run); } catch (Exception ignored) {}
    }

    /** Ejecuta una acción del widget (bloqueante: llamar desde un hilo). */
    static void run(Context app, String a, JSONObject h, String what) {
        String hid = h.optString("id");
        setStatus(app, hid, ACTION_REFRESH.equals(a) ? "Comprobando…" : "Enviando…", MUTED);
        if (ACTION_REFRESH.equals(a)) {
            checkStatus(app, h);
        } else if ("wake".equals(what)) {
            try {
                PowerApi.wake(h);
                setStatus(app, hid, "⚡ Señal de encendido enviada · " + now(), AMBER);
                toast(app, "⚡ Encendiendo " + h.optString("name"));
            } catch (Exception e) {
                setStatus(app, hid, "Sin MAC para encender", RED);
                toast(app, e.getMessage());
            }
        } else {
            try {
                String r = PowerApi.action(h, what);
                toast(app, "✓ " + r);
                checkStatus(app, h);
            } catch (Exception e) {
                String err = PowerApi.friendlyError(e);
                setStatus(app, hid, err + " · " + now(), RED);
                toast(app, "No se pudo " + PowerApi.actionLabel(what) + ": " + err);
            }
        }
    }
}

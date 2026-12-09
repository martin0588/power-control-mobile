package com.powercontrol.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import org.json.JSONObject;
import java.util.Locale;

/** Ventana de confirmación transparente para acciones peligrosas lanzadas desde el widget. */
public class WidgetActionActivity extends Activity {
    private boolean sending;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        JSONObject h = PowerApi.host(this, getIntent().getStringExtra(PowerWidget.EXTRA_HOST));
        String action = getIntent().getStringExtra(PowerWidget.EXTRA_ACTION);
        if (h == null || action == null) { finish(); return; }
        String verb = PowerApi.actionLabel(action);
        String emoji = action.equals("poweroff") ? "🔴 " : action.equals("reboot") ? "🔄 " : "🌙 ";
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(emoji + "¿" + verb.substring(0, 1).toUpperCase(Locale.ROOT) + verb.substring(1) + " " + h.optString("name") + "?")
                .setMessage("Guarda tu trabajo antes de continuar.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Sí, " + verb, (x, w) -> {
                    sending = true;
                    Context app = getApplicationContext();
                    PowerWidget.setStatus(app, h.optString("id"), "Enviando…", PowerWidget.MUTED);
                    new Thread(() -> {
                        try {
                            PowerWidget.toast(app, "✓ " + PowerApi.action(h, action));
                            PowerWidget.setStatus(app, h.optString("id"), "Orden enviada: " + verb + " · " + PowerWidget.now(), PowerWidget.AMBER);
                        } catch (Exception e) {
                            String err = PowerApi.friendlyError(e);
                            PowerWidget.setStatus(app, h.optString("id"), err + " · " + PowerWidget.now(), PowerWidget.RED);
                            PowerWidget.toast(app, "No se pudo " + verb + ": " + err);
                        } finally { runOnUiThread(this::finish); }
                    }).start();
                })
                .create();
        d.setOnDismissListener(x -> { if (!sending) finish(); });
        d.show();
    }
}

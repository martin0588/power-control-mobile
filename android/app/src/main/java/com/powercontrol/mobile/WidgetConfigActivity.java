package com.powercontrol.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import org.json.*;

/** Al colocar (o reconfigurar) el widget, deja elegir qué equipo controla. */
public class WidgetConfigActivity extends Activity {
    private int wid;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        wid = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (wid == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return; }
        // Por defecto se acepta (el widget usa el primer equipo) aunque se cierre sin elegir.
        done();
        JSONArray a = PowerApi.hosts(this);
        if (a.length() <= 1) { finishPick(a.length() == 1 ? a.optJSONObject(0).optString("id") : null); return; }
        String[] names = new String[a.length()];
        for (int i = 0; i < a.length(); i++) names[i] = a.optJSONObject(i).optString("name");
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("¿Qué equipo controla este widget?")
                .setItems(names, (x, which) -> finishPick(a.optJSONObject(which).optString("id")))
                .create();
        d.setOnDismissListener(x -> finish());
        d.show();
    }

    private void done() {
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid));
    }

    private void finishPick(String hostId) {
        if (hostId != null) PowerWidget.assign(this, wid, hostId);
        PowerWidget.draw(this, AppWidgetManager.getInstance(this), wid);
        done();
        finish();
    }
}

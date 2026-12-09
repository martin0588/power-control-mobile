package com.powercontrol.mobile;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import org.json.JSONObject;

/** Actividad invisible: ejecuta la acción del widget en primer plano (con red) y se cierra sola. */
public class WidgetRunActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        JSONObject h = PowerApi.host(this, getIntent().getStringExtra(PowerWidget.EXTRA_HOST));
        String a = getIntent().getAction();
        String what = getIntent().getStringExtra(PowerWidget.EXTRA_ACTION);
        if (h == null || a == null) { finish(); return; }
        Context app = getApplicationContext();
        new Thread(() -> {
            try { PowerWidget.run(app, a, h, what); }
            finally { runOnUiThread(() -> { finish(); overridePendingTransition(0, 0); }); }
        }).start();
    }
}

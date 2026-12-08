package com.powercontrol.mobile;

import android.animation.LayoutTransition;
import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    // Paleta
    static final int BG_TOP = 0xFF0E1A33, BG_BOTTOM = 0xFF060A13;
    static final int CARD = 0xFF121C2E, CARD_2 = 0xFF0F1828, STROKE = 0xFF22314A;
    static final int TEXT = 0xFFEEF3FF, MUTED = 0xFF8C9BB5, ACCENT = 0xFF6EA8FF, ACCENT_2 = 0xFF8B7CFF;
    static final int GREEN = 0xFF3DDC97, RED = 0xFFFF5C7A, AMBER = 0xFFFFB547, VIOLET = 0xFFA78BFA;

    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root, list, form;
    private TextView summary, addToggle;
    private EditText name, ip, port, token, fingerprint, mac, broadcast;
    private final Map<String, Boolean> online = new HashMap<>();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        buildUi();
        renderHosts();
    }

    @Override protected void onResume() { super.onResume(); refreshAll(); }

    // ---------- utilidades de diseño ----------
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    GradientDrawable shape(int color, float radiusDp, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    GradientDrawable gradient(int a, int b, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    static int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    TextView label(String s, float sp, int color, int style) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setTypeface(Typeface.create(style == 2 ? "sans-serif-medium" : style == 3 ? "sans-serif-black" : "sans-serif", style == 1 ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    LinearLayout.LayoutParams lp(int w, int h, float topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(topDp); return p;
    }

    EditText field(String hint, String value, boolean secret) {
        EditText e = new EditText(this);
        e.setSingleLine(true); e.setTextSize(15); e.setTextColor(TEXT); e.setHintTextColor(0xFF5D6C86);
        e.setHint(hint); e.setText(value);
        e.setPadding(dp(16), dp(13), dp(16), dp(13));
        e.setBackground(shape(0xFF0A1220, 14, STROKE));
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    TextView pillButton(String title, int bg, int fg) {
        TextView b = label(title, 15, fg, 2);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setBackground(ripple(shape(bg, 16, 0)));
        b.setClickable(true);
        return b;
    }

    // ---------- pantalla ----------
    private void buildUi() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG_TOP, BG_BOTTOM, BG_BOTTOM}));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(28));
        root.setLayoutTransition(new LayoutTransition());
        scroll.addView(root);
        frame.addView(scroll);
        setContentView(frame);

        // Respetar barras del sistema (Android 15+ dibuja de borde a borde)
        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop(), bottom = insets.getSystemWindowInsetBottom();
            root.setPadding(dp(20), top + dp(16), dp(20), bottom + dp(28));
            return insets;
        });

        // Encabezado
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL); header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_power);
        logo.setPadding(dp(13), dp(13), dp(13), dp(13));
        logo.setBackground(gradient(ACCENT, ACCENT_2, 18));
        header.addView(logo, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1); tlp.leftMargin = dp(14);
        header.addView(titles, tlp);
        TextView brand = label("POWER CONTROL", 11, ACCENT, 1); brand.setLetterSpacing(0.18f);
        titles.addView(brand);
        titles.addView(label("Tus equipos", 26, TEXT, 3));

        addToggle = label("＋", 24, Color.WHITE, 1);
        addToggle.setGravity(Gravity.CENTER);
        addToggle.setBackground(ripple(shape(0xFF1B2840, 16, STROKE)));
        addToggle.setOnClickListener(v -> toggleForm(form.getVisibility() != View.VISIBLE));
        header.addView(addToggle, new LinearLayout.LayoutParams(dp(48), dp(48)));

        summary = label("", 13, MUTED, 0);
        root.addView(summary, lp(-1, -2, 14));

        // Formulario (plegable)
        form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(18), dp(18), dp(18));
        form.setBackground(shape(CARD, 24, STROKE));
        root.addView(form, lp(-1, -2, 16));
        form.addView(label("Agregar computadora", 18, TEXT, 1));
        form.addView(label("Copia los datos que muestra el instalador del agente.", 13, MUTED, 0), lp(-1, -2, 4));
        name = field("Nombre · ej. Laptop de Martín", "", false); form.addView(name, lp(-1, -2, 14));
        ip = field("IP · 192.168.1.100", "", false); form.addView(ip, lp(-1, -2, 10));
        port = field("Puerto · 8765", "8765", false); port.setInputType(InputType.TYPE_CLASS_NUMBER); form.addView(port, lp(-1, -2, 10));
        token = field("Token", "", true); form.addView(token, lp(-1, -2, 10));
        fingerprint = field("Huella SHA-256 (64 caracteres)", "", true); form.addView(fingerprint, lp(-1, -2, 10));
        mac = field("MAC para encender (opcional)", "", false); form.addView(mac, lp(-1, -2, 10));
        broadcast = field("Broadcast (opcional) · 192.168.1.255", "255.255.255.255", false); form.addView(broadcast, lp(-1, -2, 10));
        TextView save = pillButton("Guardar computadora", ACCENT, 0xFF06101F);
        save.setBackground(ripple(gradient(ACCENT, ACCENT_2, 16)));
        save.setTextColor(Color.WHITE);
        save.setOnClickListener(v -> saveHost());
        form.addView(save, lp(-1, -2, 16));

        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutTransition(new LayoutTransition());
        root.addView(list, lp(-1, -2, 4));

        TextView tip = label("💡 Mantén presionado el escritorio de tu teléfono → Widgets → POWER CONTROL para controlar tus PCs sin abrir la app.", 12, MUTED, 0);
        tip.setLineSpacing(dp(2), 1f);
        tip.setPadding(dp(16), dp(14), dp(16), dp(14));
        tip.setBackground(shape(alpha(ACCENT, 0x14), 16, 0));
        root.addView(tip, lp(-1, -2, 22));
    }

    private void toggleForm(boolean show) {
        form.setVisibility(show ? View.VISIBLE : View.GONE);
        addToggle.setText(show ? "✕" : "＋");
        addToggle.setTextSize(show ? 20 : 24);
    }

    private void updateSummary() {
        int n = PowerApi.hosts(this).length(), on = 0;
        for (Boolean v : online.values()) if (Boolean.TRUE.equals(v)) on++;
        summary.setText(n == 0 ? "Agrega tu primera computadora para empezar."
                : n + (n == 1 ? " equipo" : " equipos") + "  ·  " + on + " en línea");
    }

    private void saveHost() {
        String n = name.getText().toString().trim(), address = ip.getText().toString().trim();
        String p = port.getText().toString().trim(), tok = token.getText().toString().trim();
        String fp = fingerprint.getText().toString().replace(":", "").replace(" ", "").trim().toLowerCase(Locale.ROOT);
        String m = mac.getText().toString().trim(), bc = broadcast.getText().toString().trim();
        if (n.isEmpty() || !PowerApi.isPrivateIpv4(address) || tok.length() < 32 || !fp.matches("[0-9a-f]{64}")) {
            toast("Completa nombre, IP privada, token y huella SHA-256 válida."); return;
        }
        int pn;
        try { pn = Integer.parseInt(p); if (pn < 1 || pn > 65535) throw new Exception(); }
        catch (Exception ex) { toast("Puerto inválido."); return; }
        if (!m.isEmpty() && !PowerApi.validMac(m)) { toast("La MAC debe tener formato AA:BB:CC:DD:EE:FF."); return; }
        try {
            JSONObject h = new JSONObject();
            h.put("id", UUID.randomUUID().toString()); h.put("name", n); h.put("ip", address);
            h.put("port", pn); h.put("token", tok); h.put("fingerprint", fp); h.put("mac", m); h.put("broadcast", bc);
            JSONArray a = PowerApi.hosts(this); a.put(h); PowerApi.saveHosts(this, a);
            name.setText(""); ip.setText(""); port.setText("8765"); token.setText(""); fingerprint.setText(""); mac.setText("");
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(ip.getWindowToken(), 0);
            toggleForm(false);
            renderHosts(); refreshAll(); PowerWidget.updateAll(this);
            toast("Computadora guardada.");
        } catch (JSONException e) { toast("No se pudo guardar."); }
    }

    // ---------- tarjetas ----------
    private final Map<String, TextView[]> statusViews = new HashMap<>();

    private void renderHosts() {
        list.removeAllViews(); statusViews.clear();
        JSONArray a = PowerApi.hosts(this);
        toggleForm(a.length() == 0);
        updateSummary();
        if (a.length() == 0) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null) list.addView(card(h), lp(-1, -2, 16));
        }
    }

    private boolean looksLikeLaptop(JSONObject h) {
        String n = h.optString("name").toLowerCase(Locale.ROOT);
        return n.contains("lap") || n.contains("portátil") || n.contains("portatil") || n.contains("notebook");
    }

    private View card(JSONObject h) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable cg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{CARD, CARD_2});
        cg.setCornerRadius(dp(26)); cg.setStroke(dp(1), STROKE);
        card.setBackground(cg);

        // Fila superior: icono + nombre + menú
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top);
        TextView icon = label(looksLikeLaptop(h) ? "💻" : "🖥️", 24, TEXT, 0);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape(0xFF1A2742, 16, 0));
        top.addView(icon, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, -2, 1); ip.leftMargin = dp(14);
        top.addView(info, ip);
        info.addView(label(h.optString("name"), 19, TEXT, 1));
        info.addView(label(h.optString("ip") + "  ·  puerto " + h.optInt("port"), 12, MUTED, 0), lp(-2, -2, 2));

        TextView more = label("⋮", 22, MUTED, 1);
        more.setGravity(Gravity.CENTER);
        more.setBackground(ripple(shape(Color.TRANSPARENT, 14, 0)));
        more.setOnClickListener(v -> showMenu(v, h));
        top.addView(more, new LinearLayout.LayoutParams(dp(40), dp(44)));

        // Estado
        LinearLayout pill = new LinearLayout(this); pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), dp(8), dp(14), dp(8));
        pill.setBackground(ripple(shape(0xFF0B1322, 14, 0)));
        pill.setOnClickListener(v -> refresh(h));
        TextView dot = label("●", 12, MUTED, 0);
        pill.addView(dot);
        TextView st = label("Comprobando…", 13, MUTED, 2);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(0, -2, 1); stp.leftMargin = dp(8);
        pill.addView(st, stp);
        pill.addView(label("↻", 16, MUTED, 0));
        card.addView(pill, lp(-1, -2, 16));
        statusViews.put(h.optString("id"), new TextView[]{dot, st});

        // Acciones 2×2
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
        card.addView(r1, lp(-1, -2, 14)); card.addView(r2, lp(-1, -2, 10));
        r1.addView(tile("🔒", "Bloquear", ACCENT, v -> confirm(h, "lock")), tileLp(false));
        r1.addView(tile("🌙", "Suspender", VIOLET, v -> confirm(h, "suspend")), tileLp(true));
        r2.addView(tile("🔄", "Reiniciar", AMBER, v -> confirm(h, "reboot")), tileLp(false));
        r2.addView(tile("POWER", "Apagar", RED, v -> confirm(h, "poweroff")), tileLp(true));

        // Encender (Wake-on-LAN)
        boolean canWake = PowerApi.validMac(h.optString("mac"));
        TextView wake = pillButton(canWake ? "⚡  Encender" : "⚡  Encender · agrega la MAC", alpha(GREEN, 0x26), canWake ? GREEN : MUTED);
        wake.setOnClickListener(v -> wake(h));
        card.addView(wake, lp(-1, -2, 10));
        return card;
    }

    private LinearLayout.LayoutParams tileLp(boolean right) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        if (right) p.leftMargin = dp(10);
        return p;
    }

    private View tile(String emoji, String title, int color, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL); t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(14), dp(14), dp(14), dp(14));
        t.setBackground(ripple(shape(alpha(color, 0x1F), 18, alpha(color, 0x33))));
        if (emoji.equals("POWER")) {
            ImageView iv = new ImageView(this);
            iv.setImageResource(R.drawable.ic_power);
            iv.setImageTintList(ColorStateList.valueOf(color));
            t.addView(iv, new LinearLayout.LayoutParams(dp(22), dp(22)));
        } else t.addView(label(emoji, 18, color, 1));
        TextView tx = label(title, 14, TEXT, 2);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.leftMargin = dp(10);
        t.addView(tx, p);
        t.setOnClickListener(l);
        return t;
    }

    private void showMenu(View anchor, JSONObject h) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Comprobar estado");
        m.getMenu().add(0, 2, 1, "Añadir widget al inicio");
        m.getMenu().add(0, 3, 2, "Eliminar equipo");
        m.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == 1) refresh(h);
            else if (it.getItemId() == 2) pinWidget(h);
            else dialog().setTitle("Eliminar equipo").setMessage("¿Eliminar " + h.optString("name") + "?")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Eliminar", (d, w) -> deleteHost(h.optString("id"))).show();
            return true;
        });
        m.show();
    }

    private void pinWidget(JSONObject h) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        if (!mgr.isRequestPinAppWidgetSupported()) {
            toast("Tu launcher no permite añadirlo desde aquí. Mantén presionado el inicio → Widgets → POWER CONTROL.");
            return;
        }
        Intent cb = new Intent(this, PowerWidget.class).setAction(PowerWidget.ACTION_PINNED)
                .putExtra(PowerWidget.EXTRA_HOST, h.optString("id"));
        PendingIntent pi = PendingIntent.getBroadcast(this, h.optString("id").hashCode(), cb,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        mgr.requestPinAppWidget(new ComponentName(this, PowerWidget.class), null, pi);
    }

    private void deleteHost(String id) {
        JSONArray old = PowerApi.hosts(this), out = new JSONArray();
        for (int i = 0; i < old.length(); i++) {
            JSONObject h = old.optJSONObject(i);
            if (h != null && !id.equals(h.optString("id"))) out.put(h);
        }
        PowerApi.saveHosts(this, out); online.remove(id);
        renderHosts(); PowerWidget.updateAll(this);
    }

    // ---------- acciones ----------
    private void refreshAll() {
        JSONArray a = PowerApi.hosts(this);
        for (int i = 0; i < a.length(); i++) { JSONObject h = a.optJSONObject(i); if (h != null) refresh(h); }
    }

    private void setStatus(String id, int color, String text) {
        TextView[] v = statusViews.get(id);
        if (v == null) return;
        v[0].setTextColor(color); v[1].setText(text); v[1].setTextColor(color == MUTED ? MUTED : TEXT);
    }

    private void refresh(JSONObject h) {
        String id = h.optString("id");
        setStatus(id, MUTED, "Comprobando…");
        pool.execute(() -> {
            try {
                String s = PowerApi.status(h);
                handler.post(() -> { online.put(id, true); setStatus(id, GREEN, "En línea · " + s); updateSummary(); });
            } catch (Exception e) {
                String err = PowerApi.friendlyError(e);
                handler.post(() -> { online.put(id, false); setStatus(id, RED, err); updateSummary(); });
            }
        });
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private void confirm(JSONObject h, String action) {
        if (action.equals("lock")) { send(h, action); return; }
        String verb = PowerApi.actionLabel(action);
        dialog().setTitle("¿" + verb.substring(0, 1).toUpperCase(Locale.ROOT) + verb.substring(1) + " " + h.optString("name") + "?")
                .setMessage("Guarda tu trabajo antes de continuar.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Sí, " + verb, (d, w) -> send(h, action)).show();
    }

    private void send(JSONObject h, String action) {
        toast("Enviando…");
        pool.execute(() -> {
            try {
                String r = PowerApi.action(h, action);
                handler.post(() -> toast("✓ " + r));
            } catch (Exception e) {
                String err = PowerApi.friendlyError(e);
                handler.post(() -> toast("No se pudo " + PowerApi.actionLabel(action) + ": " + err));
            }
        });
    }

    private void wake(JSONObject h) {
        if (!PowerApi.validMac(h.optString("mac"))) {
            toast("Para encender: registra la MAC del equipo y habilita Wake-on-LAN."); return;
        }
        String id = h.optString("id");
        pool.execute(() -> {
            try {
                PowerApi.wake(h);
                handler.post(() -> { setStatus(id, AMBER, "Señal de encendido enviada…"); toast("⚡ Señal enviada a " + h.optString("name")); });
                handler.postDelayed(() -> refresh(h), 25000);
            } catch (Exception e) { handler.post(() -> toast("Error: " + e.getMessage())); }
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    @Override protected void onDestroy() { pool.shutdownNow(); handler.removeCallbacksAndMessages(null); super.onDestroy(); }
}

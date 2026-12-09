package com.powercontrol.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;

/** Lógica compartida entre la app y los widgets: equipos guardados, llamadas HTTPS con pinning y Wake-on-LAN. */
public final class PowerApi {
    public static final String PREFS = "power_control_hosts";
    private PowerApi() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static JSONArray hosts(Context c) {
        try { return new JSONArray(prefs(c).getString("hosts", "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    public static void saveHosts(Context c, JSONArray a) {
        prefs(c).edit().putString("hosts", a.toString()).apply();
    }

    public static JSONObject host(Context c, String id) {
        JSONArray a = hosts(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null && h.optString("id").equals(id)) return h;
        }
        return null;
    }

    public static boolean isPrivateIpv4(String s) {
        try {
            String[] x = s.split("\\.");
            if (x.length != 4) return false;
            int a = Integer.parseInt(x[0]), b = Integer.parseInt(x[1]);
            for (String q : x) { int v = Integer.parseInt(q); if (v < 0 || v > 255) return false; }
            return a == 10 || a == 192 && b == 168 || a == 172 && b >= 16 && b <= 31;
        } catch (Exception e) { return false; }
    }

    public static boolean validMac(String s) { return s != null && s.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}"); }

    public static String actionLabel(String action) {
        switch (action) {
            case "poweroff": return "apagar";
            case "reboot": return "reiniciar";
            case "suspend": return "suspender";
            case "lock": return "bloquear";
            case "wake": return "encender";
            default: return action;
        }
    }

    private static SSLSocketFactory pinnedFactory(String expected) throws Exception {
        final String pin = expected.toLowerCase(Locale.ROOT);
        X509TrustManager tm = new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException {
                throw new CertificateException("No se usan certificados de cliente");
            }
            public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                if (chain == null || chain.length == 0) throw new CertificateException("Certificado ausente");
                try {
                    byte[] digest = MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
                    StringBuilder sb = new StringBuilder();
                    for (byte b : digest) sb.append(String.format(Locale.ROOT, "%02x", b));
                    if (!MessageDigest.isEqual(sb.toString().getBytes(), pin.getBytes()))
                        throw new CertificateException("La huella del certificado no coincide");
                } catch (CertificateException e) { throw e; } catch (Exception e) { throw new CertificateException(e); }
            }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[]{tm}, new SecureRandom());
        return ctx.getSocketFactory();
    }

    public static JSONObject call(JSONObject h, String path, String method, JSONObject body) throws Exception {
        String url = "https://" + h.getString("ip") + ":" + h.getInt("port") + path;
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        c.setSSLSocketFactory(pinnedFactory(h.getString("fingerprint")));
        // La confianza se limita a la huella SHA-256 exacta de arriba.
        c.setHostnameVerifier((hostname, session) -> true);
        c.setConnectTimeout(4500); c.setReadTimeout(4500); c.setRequestMethod(method);
        c.setRequestProperty("Authorization", "Bearer " + h.getString("token"));
        c.setRequestProperty("Accept", "application/json");
        if (body != null) {
            c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = c.getOutputStream()) { os.write(body.toString().getBytes("UTF-8")); }
        }
        try {
            int code = c.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (in != null) { byte[] buf = new byte[2048]; int n; while ((n = in.read(buf)) > 0) out.write(buf, 0, n); }
            JSONObject result = out.size() > 0 ? new JSONObject(out.toString("UTF-8")) : new JSONObject();
            if (code < 200 || code >= 300) throw new Exception(result.optString("error", "HTTP " + code));
            return result;
        } finally { c.disconnect(); }
    }

    /** Devuelve un texto corto de estado, p. ej. "Linux · 85 %". Lanza excepción si no conecta. */
    public static String status(JSONObject h) throws Exception {
        JSONObject r = call(h, "/api/status", "GET", null);
        JSONObject bat = r.optJSONObject("battery");
        String p = shortPlatform(r.optString("platform", ""));
        return p + ((bat != null && bat.optBoolean("available")) ? " · " + bat.optInt("percent") + " %" : "");
    }

    /** "Linux-7.0.0-44-generic-x86_64…" → "Linux", "Windows-10-10.0.19045-SP0" → "Windows 10". */
    public static String shortPlatform(String p) {
        if (p == null || p.isEmpty()) return "Conectado";
        String[] x = p.split("[-_ ]");
        String s = x[0];
        if (s.equalsIgnoreCase("windows") && x.length > 1) s = s + " " + x[1];
        if (s.equalsIgnoreCase("darwin")) s = "macOS";
        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    public static String action(JSONObject h, String action) throws Exception {
        JSONObject b = new JSONObject(); b.put("action", action);
        return call(h, "/api/action", "POST", b).optString("message", "Solicitud aceptada.");
    }

    public static void wake(JSONObject h) throws Exception {
        String m = h.optString("mac", "").trim();
        String bc = h.optString("broadcast", "").trim();
        if (bc.isEmpty()) bc = "255.255.255.255";
        if (!validMac(m)) throw new Exception("Registra la MAC del equipo para poder encenderlo.");
        String[] parts = m.split(":"); byte[] macBytes = new byte[6];
        for (int i = 0; i < 6; i++) macBytes[i] = (byte) Integer.parseInt(parts[i], 16);
        byte[] packet = new byte[102]; Arrays.fill(packet, 0, 6, (byte) 0xff);
        for (int i = 6; i < packet.length; i++) packet[i] = macBytes[(i - 6) % 6];
        java.util.LinkedHashSet<String> targets = new java.util.LinkedHashSet<>();
        targets.add(bc);
        String ip = h.optString("ip", "");
        if (ip.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) targets.add(ip.substring(0, ip.lastIndexOf('.')) + ".255");
        try (DatagramSocket ds = new DatagramSocket()) {
            ds.setBroadcast(true);
            for (int round = 0; round < 3; round++) {
                for (String t : targets) {
                    InetAddress addr = InetAddress.getByName(t);
                    ds.send(new DatagramPacket(packet, packet.length, addr, 9));
                    ds.send(new DatagramPacket(packet, packet.length, addr, 7));
                }
                if (round < 2) Thread.sleep(150);
            }
        }
    }

    public static String friendlyError(Exception e) {
        String m = e.getMessage();
        if (e instanceof SocketTimeoutException || e instanceof ConnectException || e instanceof NoRouteToHostException) return "Apagado o fuera de la red";
        if (e instanceof UnknownHostException) return "Sin red";
        if (m == null) return "Sin conexión";
        if (m.contains("huella")) return "Huella no coincide";
        if (m.contains("ECONNREFUSED") || m.contains("refused")) return "Agente detenido";
        if (m.contains("EHOSTUNREACH") || m.contains("ENETUNREACH") || m.contains("timed out") || m.contains("timeout")) return "Apagado o fuera de la red";
        return m.length() > 40 ? m.substring(0, 40) + "…" : m;
    }
}

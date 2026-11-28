package be.krustysquad.staff;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.webkit.CookieManager;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * ⭐ LA PARTIE NATIVE ÉCRIT ENFIN DANS LE JOURNAL DISTANT (v1.12, 28/11/2026).
 *
 * Jusqu'ici seule la PAGE écrivait (`/api/device-log`) : quand l'app était
 * derrière l'écran d'accueil ou l'écran éteint, la page était en pause et on ne
 * savait PAS si le service de fond avait vu la commande et sonné (vécu chez
 * Krusty le 28/11 à 1 h 56 : impossible de répondre).
 * ⇒ Le service et la mise à jour écrivent ici, avec le cookie du personnel
 * (la route est derrière la porte staff), sous un identifiant à part
 * (« A-xxxxxxxx ») pour ne pas se mélanger aux signes de vie de la page.
 *
 * ⛔ Jamais bloquant, jamais sur le thread principal, jamais d'exception
 * remontée : un journal ne casse pas la surveillance qu'il observe.
 */
final class NativeLog {

    private static final String TAG = "NativeLog";

    private NativeLog() {}

    /** « A- » + 8 caractères stables de l'appareil (≤ 20 signes, limite du serveur). */
    @SuppressLint("HardwareIds")
    static String appareil(Context ctx) {
        try {
            String id = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (id != null && id.length() >= 8) return "A-" + id.substring(0, 8).toUpperCase();
        } catch (Exception ignored) { }
        return "A-inconnu";
    }

    /** « app=1.12 android=15 » — le début de chaque message natif. */
    static String entete() {
        return "app=" + BuildConfig.VERSION_NAME + " android=" + Build.VERSION.RELEASE;
    }

    /** La cuisine choisie sur la tablette (cookie `staff_location`), sinon « - ». */
    static String cuisine(String cookie) {
        if (cookie == null) return "-";
        for (String part : cookie.split(";")) {
            String p = part.trim();
            if (p.startsWith("staff_location=")) return p.substring("staff_location=".length());
        }
        return "-";
    }

    /** Envoie une ligne au journal distant, en tâche de fond. */
    static void envoyer(Context ctx, String kind, boolean ok, String message) {
        final Context app = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            HttpURLConnection c = null;
            try {
                String cookie = CookieManager.getInstance().getCookie(OrderWatchService.BASE_URL);
                if (cookie == null || !cookie.contains("staff_auth")) return; // personne de connecté
                JSONObject body = new JSONObject();
                body.put("location", cuisine(cookie));
                body.put("device", appareil(app));
                body.put("kind", kind);
                body.put("ok", ok);
                body.put("message", entete() + " " + message);
                byte[] octets = body.toString().getBytes(StandardCharsets.UTF_8);
                c = (HttpURLConnection) new URL(OrderWatchService.BASE_URL + "/api/device-log").openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Cookie", cookie);
                try (OutputStream out = c.getOutputStream()) { out.write(octets); }
                c.getResponseCode();
            } catch (Exception e) {
                Log.w(TAG, "Journal distant impossible : " + e);
            } finally {
                if (c != null) c.disconnect();
            }
        });
        t.setDaemon(true);
        t.start();
    }
}

package be.krustysquad.staff;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * ⭐⭐ L'INSTALLATION PAR L'APPLICATION ELLE-MÊME (v1.12, 28/11/2026).
 *
 * Avant : l'app ouvrait l'écran d'installation d'Android (ACTION_VIEW) — deux
 * gestes à chaque version (« Mettre à jour » puis « Installer »). Le
 * restaurateur n'est pas technicien, et une version non installée n'atteint
 * jamais la cuisine.
 *
 * Maintenant : l'app installe elle-même par l'installateur interne d'Android
 * (`PackageInstaller`). Depuis Android 12, elle peut demander de NE PAS
 * solliciter l'utilisateur (`USER_ACTION_NOT_REQUIRED`) — Android l'accepte
 * quand l'app est SON PROPRE INSTALLATEUR. ⇒ La première installation par ce
 * chemin demande encore une confirmation (l'installateur d'origine était le
 * navigateur / l'ancien écran) ; les suivantes passent seules.
 *
 * ⛔ Android refuse toute version signée d'une autre clé : la clé permanente
 * reste le seul garde-fou d'identité, comme avant.
 */
final class UpdateInstaller {

    private static final String TAG = "UpdateInstaller";
    static final String ACTION_RESULTAT = "be.krustysquad.staff.RESULTAT_MAJ";

    private UpdateInstaller() {}

    /** L'app est-elle son propre installateur ? (condition de l'installation silencieuse) */
    static String installateurActuel(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                InstallSourceInfo info = ctx.getPackageManager().getInstallSourceInfo(ctx.getPackageName());
                return info.getInstallingPackageName();
            }
            return ctx.getPackageManager().getInstallerPackageName(ctx.getPackageName());
        } catch (Exception e) {
            return null;
        }
    }

    static boolean silencePossible(Context ctx) {
        return Build.VERSION.SDK_INT >= 31 && ctx.getPackageName().equals(installateurActuel(ctx));
    }

    /**
     * Télécharge l'APK. Rend null si tout va bien, sinon le motif de l'échec.
     * ⚠️ Un téléchargement coupé ne lève pas d'exception : la taille est comparée.
     */
    static String telecharger(String apkUrl, File apk) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(apkUrl).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(30_000);
            if (conn.getResponseCode() != 200) return "le serveur a répondu " + conn.getResponseCode();
            long annonce = conn.getContentLengthLong();
            long ecrits = 0;
            try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); ecrits += n; }
            }
            if (annonce > 0 && ecrits != annonce) {
                apk.delete();
                return "téléchargement incomplet (" + ecrits + " sur " + annonce + " octets)";
            }
            return null;
        } catch (Exception e) {
            String m = e.getMessage();
            return m != null ? m : e.getClass().getSimpleName();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * Confie l'APK à l'installateur d'Android. Le verdict arrive dans
     * {@link Resultat} (succès, échec, ou « confirmation demandée »).
     * `origine` = « dialogue » (quelqu'un est devant) ou « silence » (au repos).
     */
    static void installer(Context ctx, File apk, String origine) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = s.openWrite("staff-app.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent retour = new Intent(ctx, Resultat.class).setAction(ACTION_RESULTAT).putExtra("origine", origine);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pin = PendingIntent.getBroadcast(ctx, id, retour, flags);
            s.commit(pin.getIntentSender());
        }
    }

    /** Le verdict de l'installateur d'Android. */
    public static class Resultat extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            int statut = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String origine = intent.getStringExtra("origine");
            if (statut == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                // Android veut une confirmation (1re installation par ce chemin,
                // ou réglage du système). Au repos, personne n'est là : on
                // n'insiste pas, la proposition reviendra à l'ouverture de l'app.
                NativeLog.envoyer(context, "maj_app", true,
                        "confirmation demandee par Android (" + origine + ")");
                if (!"dialogue".equals(origine)) return;
                Intent confirmer = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirmer != null) {
                    confirmer.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { context.startActivity(confirmer); } catch (Exception e) { Log.w(TAG, "confirmation : " + e); }
                }
                return;
            }
            if (statut == PackageInstaller.STATUS_SUCCESS) {
                // Rarement reçu : l'installation remplace le processus. Le signal
                // fiable est `MY_PACKAGE_REPLACED` (BootReceiver).
                NativeLog.envoyer(context, "maj_app", true, "installee (" + origine + ")");
                return;
            }
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            NativeLog.envoyer(context, "maj_app", false,
                    "echec " + statut + " (" + origine + ") : " + (msg != null ? msg : "?"));
        }
    }
}

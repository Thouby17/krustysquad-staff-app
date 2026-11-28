package be.krustysquad.staff;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

/**
 * Relance la surveillance des commandes :
 *  · après un redémarrage de la tablette (coupure de courant au resto…) ;
 *  · ⭐ v1.12 — après une MISE À JOUR de l'app (`MY_PACKAGE_REPLACED`) : une
 *    installation arrête le processus, et un service « START_STICKY » n'est PAS
 *    relancé après une mise à jour. Sans ce réveil, une mise à jour silencieuse
 *    du matin laissait la tablette muette jusqu'à la réouverture de l'app.
 * L'écran des commandes, lui, se rouvre d'un toucher (Android interdit souvent
 * d'ouvrir une interface depuis l'arrière-plan) — on essaie quand même.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(action);
        boolean majApp = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        if (!boot && !majApp) return;
        try {
            Intent svc = new Intent(context, OrderWatchService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
        } catch (Exception ignored) {
            // Certaines versions récentes d'Android restreignent ce démarrage :
            // dans ce cas la surveillance reprendra à la 1re ouverture de l'app.
        }
        if (majApp) {
            NativeLog.envoyer(context, "maj_app", true, "installee, service relance");
            // ⭐ v1.13 — MESURÉ le 28/11 chez Krusty (Android 15) : après la mise
            // à jour, NI l'écran NI le service ne sont repartis — 1 h 22 sans
            // surveillance en plein service, jusqu'à ce que quelqu'un rouvre
            // l'app. Android refuse les deux démarrages depuis l'arrière-plan,
            // mais il AUTORISE une notification. ⇒ Une alerte qui sonne et reste
            // affichée tant que l'app n'est pas rouverte ; un toucher la rouvre
            // (et l'écran relance le service). Effacée par MainActivity.onResume.
            afficherRouvrir(context);
            try {
                Intent ecran = new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(ecran);
            } catch (Exception ignored) {
                // Refusé par Android : l'écran se rouvrira au prochain toucher.
            }
        }
    }

    static final int NOTIF_ROUVRIR_ID = 1_000_003;
    private static final String CH_MAJ = "maj_app_v1";

    private static void afficherRouvrir(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = context.getSystemService(NotificationManager.class);
                NotificationChannel ch = new NotificationChannel(
                        CH_MAJ, "Application mise à jour", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Rappelle de rouvrir l'écran des commandes après une mise à jour");
                nm.createNotificationChannel(ch);
            }
            Intent ouvrir = new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getActivity(context, NOTIF_ROUVRIR_ID, ouvrir, flags);
            Notification n = new NotificationCompat.Builder(context, CH_MAJ)
                    .setSmallIcon(R.drawable.ic_stat_order)
                    .setContentTitle("Application mise à jour")
                    .setContentText("Touchez ici pour rouvrir l'écran des commandes.")
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(
                            "L'application vient d'être mise à jour. Touchez ici pour rouvrir "
                            + "l'écran des commandes — sinon les nouvelles commandes ne sonneront pas."))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setOngoing(true)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();
            NotificationManagerCompat.from(context).notify(NOTIF_ROUVRIR_ID, n);
            NativeLog.envoyer(context, "maj_app", true, "notification 'rouvrir' affichee");
        } catch (SecurityException e) {
            // Notifications refusées sur la tablette : on le DIT, c'est actionnable.
            NativeLog.envoyer(context, "maj_app", false, "notification 'rouvrir' refusee : " + e);
        } catch (Exception e) {
            NativeLog.envoyer(context, "maj_app", false, "notification 'rouvrir' impossible : " + e);
        }
    }
}
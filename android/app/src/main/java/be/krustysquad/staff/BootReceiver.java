package be.krustysquad.staff;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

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
            try {
                Intent ecran = new Intent(context, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(ecran);
            } catch (Exception ignored) {
                // Refusé par Android : l'écran se rouvrira au prochain toucher.
            }
        }
    }
}

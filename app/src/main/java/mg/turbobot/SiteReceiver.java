package mg.turbobot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * v1.10.57 — La fenêtre de connexion (processus :wbN) envoie ici le site choisi (PR.SOCIAL / TurboAbonnés) ; le processus principal l'enregistre
 * pour que l'Accueil et l'écran Navigateurs affichent le bon site (les préférences ne se partagent pas entre processus).
 */
public class SiteReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent in) {
        try {
            int idx = in.getIntExtra("idx", 0);
            if (idx < 1 || idx > WebBotStore.MAX) return;
            new WebBotStore(c).setSite(idx, in.getStringExtra("site"));
        } catch (Throwable ignored) { }
    }
}

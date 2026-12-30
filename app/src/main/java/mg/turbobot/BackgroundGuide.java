package mg.turbobot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

import java.util.Locale;

/**
 * v1.10.55 — Guide « mode arrière-plan » STANDARD pour tous les téléphones (Samsung, Xiaomi, Oppo/Realme, Vivo, Huawei/Honor, Tecno/Infinix/Itel, Infinix, OnePlus, Asus, Motorola, Google…).
 * Les navigateurs intégrés doivent continuer quand on utilise Facebook, un appel ou Instagram ou quand l'écran est éteint : il faut (1) la batterie « sans restriction »,
 * (2) le démarrage automatique / lancement en arrière-plan de la marque, (3) verrouiller TurboPR dans les applis récentes.
 */
final class BackgroundGuide {
    private BackgroundGuide() { }

    static boolean batteryIgnored(Context c) {
        try { return Build.VERSION.SDK_INT < 23 || ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName()); }
        catch (Throwable t) { return true; }
    }

    /** Boîte système « Autoriser TurboPR à fonctionner sans restriction » (repli : liste des applis). */
    static void askBattery(Activity a) {
        try { a.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.getPackageName()))); return; } catch (Throwable ignored) { }
        try { a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Throwable t) { toast(a, "Réglages › Batterie › TurboPR › Sans restriction"); }
    }

    /** Marque du téléphone en minuscules (« xiaomi », « samsung », « tecno »…). */
    static String brand() { return (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT); }

    static String brandName() {
        String b = brand();
        if (b.contains("xiaomi") || b.contains("redmi") || b.contains("poco")) return "Xiaomi";
        if (b.contains("samsung")) return "Samsung";
        if (b.contains("oppo") || b.contains("realme")) return "Oppo / Realme";
        if (b.contains("vivo") || b.contains("iqoo")) return "Vivo";
        if (b.contains("huawei") || b.contains("honor")) return "Huawei / Honor";
        if (b.contains("tecno") || b.contains("infinix") || b.contains("itel") || b.contains("transsion")) return "Tecno / Infinix / Itel";
        if (b.contains("oneplus")) return "OnePlus";
        if (b.contains("asus")) return "Asus";
        return "";
    }

    private static final String[][] SCREENS = {
        // marque (sous-chaînes séparées par |), paquet, activité
        {"xiaomi|redmi|poco", "com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
        {"huawei|honor", "com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
        {"huawei|honor", "com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"},
        {"oppo|realme", "com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
        {"oppo|realme", "com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
        {"oppo|realme", "com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"},
        {"vivo|iqoo", "com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
        {"vivo|iqoo", "com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"},
        {"tecno|infinix|itel|transsion", "com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"},
        {"oneplus", "com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"},
        {"asus", "com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"},
        {"samsung", "com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"},
    };

    /** Ouvre l'écran « démarrage automatique / applis en arrière-plan » de la marque s'il existe, sinon les réglages de l'application. */
    static void openAutostart(Activity a) {
        String b = brand();
        for (String[] s : SCREENS) {
            boolean match = false;
            for (String k : s[0].split("\\|")) if (b.contains(k)) match = true;
            if (!match) continue;
            try { a.startActivity(new Intent().setComponent(new ComponentName(s[1], s[2])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (Throwable ignored) { }
        }
        try { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.getPackageName()))); }
        catch (Throwable t) { toast(a, "Réglages › Applis › TurboPR › Batterie / Démarrage automatique"); }
    }

    /** Conseils de la marque (texte court). */
    static String brandTip() {
        String n = brandName();
        switch (n) {
            case "Xiaomi": return "Xiaomi : Sécurité › Autorisations › Démarrage automatique › TurboPR ; Batterie › TurboPR › « Aucune restriction ».";
            case "Samsung": return "Samsung : Paramètres › Batterie › Limites d'utilisation en arrière-plan › retirez TurboPR des applis en veille ; Batterie de l'appli › « Sans restriction ».";
            case "Oppo / Realme": return "Oppo / Realme : Paramètres › Batterie › TurboPR › autoriser l'activité en arrière-plan ; activez le démarrage automatique.";
            case "Vivo": return "Vivo : i Manager › Applications › Démarrage automatique › TurboPR ; Batterie › Consommation en arrière-plan › autoriser.";
            case "Huawei / Honor": return "Huawei / Honor : Lancement d'appli › TurboPR › « Gérer manuellement » et cochez les 3 options (auto-lancement, lancement secondaire, arrière-plan).";
            case "Tecno / Infinix / Itel": return "Tecno / Infinix / Itel : Phone Master / Gestionnaire › Démarrage automatique › TurboPR ; Batterie › TurboPR › « Pas de restriction ».";
            case "OnePlus": return "OnePlus : Batterie › Optimisation de la batterie › TurboPR › Ne pas optimiser ; autorisez le lancement automatique.";
            default: return "Réglages › Applis › TurboPR › Batterie › « Sans restriction » ; autorisez le démarrage automatique / l'activité en arrière-plan.";
        }
    }

    static String guideText() {
        return "Pour que les navigateurs continuent quand vous utilisez Facebook, un appel, Instagram ou quand l'écran est éteint :\n\n"
                + "1. Batterie : « Sans restriction » pour TurboPR (bouton 1).\n"
                + "2. Démarrage automatique / arrière-plan de votre téléphone (bouton 2).\n   " + brandTip() + "\n"
                + "3. Ouvrez les applis récentes et VERROUILLEZ TurboPR (maintenez sa carte › cadenas / « Verrouiller »). Sans cela, beaucoup de téléphones la ferment.\n"
                + "4. Ne la fermez jamais en la balayant.\n\n"
                + "Téléphone détecté : " + (brandName().isEmpty() ? Build.MANUFACTURER + " " + Build.MODEL : brandName() + " (" + Build.MODEL + ")") + ".";
    }

    static void showGuide(final Activity a) {
        if (a.isFinishing()) return;
        try { a.getSharedPreferences("bgguide", Context.MODE_PRIVATE).edit().putBoolean("seen", true).apply(); } catch (Throwable ignored) { }
        new AlertDialog.Builder(a)
                .setTitle("Mode arrière-plan (important)")
                .setMessage(guideText() + "\n\nBatterie : " + (batteryIgnored(a) ? "déjà autorisée (OK)" : "PAS ENCORE autorisée"))
                .setPositiveButton("1 · Batterie", (d, w) -> askBattery(a))
                .setNeutralButton("2 · Démarrage auto", (d, w) -> openAutostart(a))
                .setNegativeButton("Fermer", null)
                .show();
    }

    /** Au premier démarrage d'un navigateur : si la batterie n'est pas autorisée, on affiche le guide (une fois), sinon seulement un rappel. */
    static void maybeAsk(Activity a) {
        boolean seen = a.getSharedPreferences("bgguide", Context.MODE_PRIVATE).getBoolean("seen", false);
        if (!seen) showGuide(a);
        else if (!batteryIgnored(a)) toast(a, "Conseil : autorisez TurboPR « sans restriction » (Mode arrière-plan), sinon Android peut arrêter le robot.");
    }

    private static void toast(Context c, String m) { try { Toast.makeText(c, m, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { } }
}

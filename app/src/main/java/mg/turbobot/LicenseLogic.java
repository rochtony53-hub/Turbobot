package mg.turbobot;

import java.util.Arrays;

/**
 * Regles de la licence (Java pur, testable) : jeton = date limite absolue + appareil, detection d'une
 * horloge reculee, heure en ligne (depuis 1.9.20) pour qu'aucune manipulation de l'horloge ni reinstallation
 * ne redonne de jours.
 */
final class LicenseLogic {

    // Etats
    static final int NONE = 0;
    static final int ACTIVE = 1;
    static final int EXPIRED = 2;
    static final int CLOCK = 3;

    // Resultats d'activation
    static final int A_OK = 0;
    static final int A_WRONG_DEVICE = 3;
    static final int A_ALREADY_USED = 4;
    static final int A_CLOCK = 5;
    static final int A_DATE_PASSED = 7;
    static final int A_OLD_TOKEN = 8;       // ancien format (generation 1, ou duree apres activation) : plus accepte
    static final int A_NOT_BOUND = 9;       // jeton « public » (sans code appareil) : plus accepte
    static final int A_PUBLIC_LONG = 11;    // jeton « public » (promo) valable trop longtemps : refuse
    static final int A_NO_NET = 10;         // impossible de lire l'heure en ligne (activation impossible sans Internet)

    static final long DAY_MS = 86400000L;
    /** Date plancher (7/12/2026 UTC = date de cette version) : une horloge plus ancienne est forcement fausse. */
    static final long CLOCK_FLOOR_MS = 1796601600000L;
    static long clockFloorMs = CLOCK_FLOOR_MS;       // modifiable par les tests uniquement
    static final long CLOCK_TOLERANCE_MS = 5 * 60 * 1000L;
    /**
     * Jeton « public » (promo, sans code appareil) : accepte par TurboBot SEULEMENT s'il expire dans les
     * 31 jours qui suivent l'activation. Un jeton public fuite forcement : sa duree est donc bornee.
     */
    static final long PUBLIC_MAX_MS = 31L * DAY_MS;

    private LicenseLogic() {}

    static final class State {
        long exp;                 // fin de la licence (ms), 0 = jamais activee
        long act;                 // derniere activation
        long last;                // dernier instant vu (anti-recul d'horloge)
        long net;                 // dernier instant confirme EN LIGNE (0 = jamais) : une horloge reculee ne l'efface pas
        String used = "";         // identifiants de jetons deja utilises (separes par des virgules)

        boolean hasUsed(String id) {
            if (used.isEmpty()) return false;
            for (String p : used.split(",")) if (p.equals(id)) return true;
            return false;
        }
    }

    /** Etat a l'instant now. Fait avancer state.last (jamais reculer). */
    static int status(State s, long now) {
        if (s.exp == 0L) return NONE;
        if (s.net >= s.exp) return EXPIRED;          // l'heure en ligne a depasse la fin : expire, meme si l'horloge du telephone est reculee
        if (now < clockFloorMs) return CLOCK;
        if (now + CLOCK_TOLERANCE_MS < s.last) return CLOCK;
        if (now > s.last) s.last = now;
        return now < s.exp ? ACTIVE : EXPIRED;
    }

    /** Fin du dernier jour valable (inclus) d'un jeton a date limite, a l'heure locale (tzOffsetMs). */
    static long endOfDayMs(long untilEpochDay, long tzOffsetMs) {
        return (untilEpochDay + 1) * DAY_MS - tzOffsetMs;
    }

    /** Fin d'un jeton a date + heure limite : minuit du jour + units x 10 min (144 = fin de journee), heure locale. */
    static long endMs(long untilEpochDay, int units, long tzOffsetMs) {
        return untilEpochDay * DAY_MS + units * LicenseCodec.UNIT_MS - tzOffsetMs;
    }

    /**
     * Applique un jeton deja verifie (signature OK). Modifie state seulement si A_OK.
     *
     * Regles (depuis 1.9.19) : un jeton est TOUJOURS une date limite absolue ET lie a un appareil.
     *  - il n'y a plus de « duree apres activation » (reinstaller l'application effacerait le compteur et
     *    redonnerait des jours) : la date de fin est dans le jeton, reinstaller ne change rien ;
     *  - un jeton « public » (sans code appareil) n'est accepte que pour une promo de 31 jours maximum ; sinon le jeton ne marche que sur le telephone dont il porte le code ;
     *  - apres la date, le jeton est refuse, que le telephone soit neuf, reinstalle ou deja actif.
     * Ressaisir le meme jeton ne rallonge rien ; un nouveau jeton (date plus lointaine) prolonge la licence.
     */
    static int activate(State s, LicenseCodec.Token t, byte[] myDeviceTag, long now, long tzOffsetMs) {
        if (t.legacy || !t.absolute) return A_OLD_TOKEN;   // anciens formats : plus d'activation (une licence deja active reste valable)
        boolean pub = !t.isDeviceBound();                  // jeton public (promo) : n'importe quel appareil, duree bornee
        if (!pub && !Arrays.equals(t.device, myDeviceTag)) return A_WRONG_DEVICE;
        if (now < clockFloorMs) return A_CLOCK;
        if (s.exp != 0L && now + CLOCK_TOLERANCE_MS < s.last) return A_CLOCK;
        long end = endMs(t.untilEpochDay, t.untilUnits, tzOffsetMs);
        if (now >= end) return A_DATE_PASSED;
        if (pub && end - now > PUBLIC_MAX_MS) return A_PUBLIC_LONG;
        s.exp = Math.max(s.exp, end);
        s.act = now;
        s.last = Math.max(s.last, now);
        s.net = Math.max(s.net, now);                 // « now » est l'heure EN LIGNE (voir LicenseManager.activate)
        return A_OK;
    }

    /**
     * Controle sans horloge ni Internet : refuse tout de suite un jeton d'ancien format, public ou d'un autre
     * appareil (message exact meme hors ligne). A_OK = il reste a verifier la date avec l'heure en ligne.
     */
    static int precheck(LicenseCodec.Token t, byte[] myDeviceTag) {
        if (t.legacy || !t.absolute) return A_OLD_TOKEN;
        if (t.isDeviceBound() && !Arrays.equals(t.device, myDeviceTag)) return A_WRONG_DEVICE;   // public (tag 0) : date verifiee ensuite
        return A_OK;
    }

    /** Releve d'heure en ligne : memorise le plus grand instant confirme (jamais de recul). */
    static boolean sync(State s, long netNow) {
        if (netNow < clockFloorMs) return false;      // heure en ligne absurde : ignoree
        boolean changed = netNow > s.net;
        if (changed) s.net = netNow;
        if (netNow > s.last) { s.last = netNow; changed = true; }
        return changed;
    }

    /** Compatibilite : fuseau UTC. */
    static int activate(State s, LicenseCodec.Token t, byte[] myDeviceTag, long now) {
        return activate(s, t, myDeviceTag, now, 0L);
    }
}

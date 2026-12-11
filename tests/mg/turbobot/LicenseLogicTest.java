package mg.turbobot;

import java.util.Arrays;

/** Regles de licence (depuis 1.9.19) : jeton = date limite absolue + appareil obligatoire ; anciens formats refuses. */
public class LicenseLogicTest {
    static int total = 0, fails = 0;
    static void check(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC: " + name); } }
    static final long D = LicenseLogic.DAY_MS;

    static byte[] id(int b) { byte[] id = new byte[8]; Arrays.fill(id, (byte) b); return id; }
    static LicenseCodec.Token until(int idByte, long day, byte[] dev) { return LicenseCodec.Token.until(id(idByte), day, dev); }
    static LicenseCodec.Token duration(int idByte, int days, byte[] dev) { return new LicenseCodec.Token(id(idByte), days, dev, true); }
    static long ms(java.time.LocalDate d) { return d.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(); }

    public static void main(String[] a) {
        LicenseLogic.clockFloorMs = 0L;                    // les tests choisissent leurs dates
        byte[] any = new byte[4];
        byte[] me = {1, 2, 3, 4};
        byte[] other = {9, 9, 9, 9};
        long tz = 3 * 3600_000L;                            // Madagascar : UTC+3
        long day = java.time.LocalDate.of(2026, 12, 30).toEpochDay();
        long endLocal = LicenseLogic.endOfDayMs(day, tz);
        long dec1 = ms(java.time.LocalDate.of(2026, 12, 1));
        long dec28 = dec1 + 27 * D;

        // --- jamais active ---
        LicenseLogic.State s = new LicenseLogic.State();
        check("neuf : aucune licence", LicenseLogic.status(s, dec1) == LicenseLogic.NONE);

        // --- jeton nominal : date limite + appareil ---
        LicenseCodec.Token tk = until(1, day, me);
        check("fin du 30/12 a minuit local (21h00 UTC)", endLocal == ms(java.time.LocalDate.of(2026, 12, 31)) - tz);
        check("bon appareil : active", LicenseLogic.activate(s, tk, me, dec1, tz) == LicenseLogic.A_OK);
        check("valable jusqu'a la date", s.exp == endLocal);
        check("actif le 29/12", LicenseLogic.status(s, endLocal - 2 * D) == LicenseLogic.ACTIVE);
        check("actif le 30/12 a 23h59", LicenseLogic.status(s, endLocal - 60000L) == LicenseLogic.ACTIVE);
        check("expire a minuit", LicenseLogic.status(s, endLocal) == LicenseLogic.EXPIRED);
        check("expire le 31/12", LicenseLogic.status(s, endLocal + 1000L) == LicenseLogic.EXPIRED);

        // --- UNIQUE : un autre telephone ne peut pas activer ce jeton ---
        check("autre appareil : refuse", LicenseLogic.activate(new LicenseLogic.State(), tk, other, dec1, tz) == LicenseLogic.A_WRONG_DEVICE);
        LicenseLogic.State so = new LicenseLogic.State();
        LicenseLogic.activate(so, tk, other, dec1, tz);
        check("autre appareil : rien d'enregistre", so.exp == 0L);

        // --- JETON PUBLIC (promo, sans appareil) : accepte seulement s'il expire dans les 31 jours ---
        LicenseLogic.State sp = new LicenseLogic.State();
        check("public (29 j) : accepte sur n'importe quel appareil", LicenseLogic.activate(sp, until(2, day, any), me, dec1, tz) == LicenseLogic.A_OK);
        check("public : fin = fin du jour limite", sp.exp == endLocal);
        LicenseLogic.State sp2 = new LicenseLogic.State();
        check("public : accepte aussi sur un autre appareil", LicenseLogic.activate(sp2, until(2, day, any), other, dec1, tz) == LicenseLogic.A_OK);
        long nov20 = ms(java.time.LocalDate.of(2026, 11, 20));
        LicenseLogic.State sp3 = new LicenseLogic.State();
        check("public trop long (> 31 j) : refuse", LicenseLogic.activate(sp3, until(2, day, any), me, nov20, tz) == LicenseLogic.A_PUBLIC_LONG);
        check("public trop long : rien d'enregistre", sp3.exp == 0L);
        check("public : date depassee refusee", LicenseLogic.activate(new LicenseLogic.State(), until(2, day, any), me, endLocal + 1, tz) == LicenseLogic.A_DATE_PASSED);
        check("public : pas de duree apres activation", LicenseLogic.activate(new LicenseLogic.State(), duration(4, 30, any), me, dec1, tz) == LicenseLogic.A_OLD_TOKEN);

        // --- ANCIENS FORMATS refuses (duree apres activation, generation 1) ---
        check("duree apres activation (lie a l'appareil) : refuse", LicenseLogic.activate(new LicenseLogic.State(), duration(3, 30, me), me, dec1, tz) == LicenseLogic.A_OLD_TOKEN);
        check("duree apres activation (public) : refuse", LicenseLogic.activate(new LicenseLogic.State(), duration(4, 30, any), me, dec1, tz) == LicenseLogic.A_OLD_TOKEN);
        check("date de generation 1 : refusee", LicenseLogic.activate(new LicenseLogic.State(), LicenseCodec.Token.until(id(5), day, me, true), me, dec1, tz) == LicenseLogic.A_OLD_TOKEN);

        // --- REINSTALLATION : donnees effacees, meme date de fin (aucun jour regagne) ---
        LicenseLogic.State fresh = new LicenseLogic.State();    // application reinstallee
        check("reinstallation avant la date : active", LicenseLogic.activate(fresh, tk, me, dec28, tz) == LicenseLogic.A_OK);
        check("reinstallation : meme fin, pas plus", fresh.exp == endLocal);
        long jan2 = endLocal + 2 * D;
        check("reinstallation APRES la date : refuse", LicenseLogic.activate(new LicenseLogic.State(), tk, me, jan2, tz) == LicenseLogic.A_DATE_PASSED);
        check("ancien client apres la date : refuse", LicenseLogic.activate(s, tk, me, jan2, tz) == LicenseLogic.A_DATE_PASSED);
        check("rien n'est enregistre apres refus", new LicenseLogic.State().exp == 0L);

        // --- re-saisie du meme jeton : sans effet ---
        LicenseLogic.State again = new LicenseLogic.State();
        LicenseLogic.activate(again, tk, me, dec1, tz);
        long before = again.exp;
        check("re-saisie : acceptee sans effet", LicenseLogic.activate(again, tk, me, dec1 + D, tz) == LicenseLogic.A_OK && again.exp == before);

        // --- renouvellement : un nouveau jeton (date plus lointaine, meme appareil) prolonge ---
        long day2 = java.time.LocalDate.of(2027, 1, 30).toEpochDay();
        check("nouveau jeton plus lointain : accepte", LicenseLogic.activate(again, until(6, day2, me), me, dec1 + 10 * D, tz) == LicenseLogic.A_OK);
        check("licence prolongee jusqu'au 30/01", again.exp == LicenseLogic.endOfDayMs(day2, tz));
        check("jeton plus court : ne raccourcit pas", LicenseLogic.activate(again, until(7, day, me), me, dec1 + 11 * D, tz) == LicenseLogic.A_OK
                && again.exp == LicenseLogic.endOfDayMs(day2, tz));
        check("renouvellement pour un autre appareil : refuse", LicenseLogic.activate(again, until(8, day2 + 30, other), me, dec1 + 12 * D, tz) == LicenseLogic.A_WRONG_DEVICE);

        // --- licence deja active (ancien jeton a duree) : reste valable, rien ne la casse ---
        LicenseLogic.State legacyActive = new LicenseLogic.State();
        legacyActive.exp = dec1 + 20 * D;
        legacyActive.act = dec1;
        legacyActive.last = dec1;
        check("licence existante : active", LicenseLogic.status(legacyActive, dec1 + D) == LicenseLogic.ACTIVE);
        check("ancien jeton sur licence active : refuse", LicenseLogic.activate(legacyActive, duration(9, 30, me), me, dec1 + D, tz) == LicenseLogic.A_OLD_TOKEN);
        check("licence existante inchangee", legacyActive.exp == dec1 + 20 * D);

        // --- horloge reculee ---
        LicenseLogic.State c = new LicenseLogic.State();
        LicenseLogic.activate(c, tk, me, dec1, tz);
        LicenseLogic.status(c, dec1 + 10 * D);
        check("retour au jour 2 : horloge reculee", LicenseLogic.status(c, dec1 + 2 * D) == LicenseLogic.CLOCK);
        check("l'heure ne recule jamais", c.last == dec1 + 10 * D);
        check("activation refusee pendant le recul", LicenseLogic.activate(c, until(10, day2, me), me, dec1 + 2 * D, tz) == LicenseLogic.A_CLOCK);
        check("tolerance de 4 min", LicenseLogic.status(c, dec1 + 10 * D - 4 * 60000L) == LicenseLogic.ACTIVE);
        check("hors tolerance (6 min)", LicenseLogic.status(c, dec1 + 10 * D - 6 * 60000L) == LicenseLogic.CLOCK);
        check("retour a l'heure : de nouveau actif", LicenseLogic.status(c, dec1 + 10 * D + 1000) == LicenseLogic.ACTIVE);
        LicenseLogic.State d6 = new LicenseLogic.State();
        LicenseLogic.activate(d6, tk, me, dec28, tz);
        LicenseLogic.status(d6, endLocal + D);
        check("apres la date : expire", LicenseLogic.status(d6, endLocal + D) == LicenseLogic.EXPIRED);
        check("recul apres la date : bloque (horloge)", LicenseLogic.status(d6, dec28) == LicenseLogic.CLOCK);

        // --- date plancher : une horloge anterieure a cette version est forcement fausse ---
        LicenseLogic.clockFloorMs = LicenseLogic.CLOCK_FLOOR_MS;
        long beforeFloor = LicenseLogic.CLOCK_FLOOR_MS - 3 * D;
        check("plancher : activation refusee avec une horloge trop ancienne", LicenseLogic.activate(new LicenseLogic.State(), tk, me, beforeFloor, tz) == LicenseLogic.A_CLOCK);
        LicenseLogic.State f2 = new LicenseLogic.State();
        long afterFloor = LicenseLogic.CLOCK_FLOOR_MS + 2 * D;
        check("plancher : activation normale apres la date", LicenseLogic.activate(f2, tk, me, afterFloor, tz) == LicenseLogic.A_OK);
        check("plancher : etat CLOCK si horloge reculee avant la date plancher", LicenseLogic.status(f2, beforeFloor) == LicenseLogic.CLOCK);
        LicenseLogic.clockFloorMs = 0L;

        // --- HEURE EN LIGNE (1.9.20) ---
        // reinstallation APRES la date avec l'horloge du telephone reculee : seule l'heure en ligne compte
        long afterEnd = endLocal + 3 * D;                  // heure reelle (en ligne)
        check("reinstall + horloge reculee : activation avec l'heure en ligne -> date depassee",
                LicenseLogic.activate(new LicenseLogic.State(), tk, me, afterEnd, tz) == LicenseLogic.A_DATE_PASSED);
        LicenseLogic.State n1 = new LicenseLogic.State();
        check("activation : l'heure en ligne est memorisee", LicenseLogic.activate(n1, tk, me, dec28, tz) == LicenseLogic.A_OK && n1.net == dec28);
        // releve en ligne apres la fin, alors que le telephone a l'horloge reculee
        check("releve en ligne accepte", LicenseLogic.sync(n1, afterEnd));
        check("horloge du telephone reculee (actif ?) : expire quand meme", LicenseLogic.status(n1, dec1) == LicenseLogic.EXPIRED);
        check("horloge normale apres la fin : expire", LicenseLogic.status(n1, afterEnd) == LicenseLogic.EXPIRED);
        check("l'heure en ligne ne recule jamais", !LicenseLogic.sync(n1, dec1) && n1.net == afterEnd);
        // un releve en ligne avant la fin ne change pas l'etat actif et fait avancer 'last'
        LicenseLogic.State n2 = new LicenseLogic.State();
        LicenseLogic.activate(n2, tk, me, dec28, tz);
        LicenseLogic.sync(n2, dec28 + 2 * D);
        check("releve avant la fin : encore actif", LicenseLogic.status(n2, dec28 + 2 * D) == LicenseLogic.ACTIVE);
        check("releve avant la fin : horloge reculee detectee", LicenseLogic.status(n2, dec28) == LicenseLogic.CLOCK);
        // renouvellement apres un releve en ligne : le nouveau jeton remet l'etat actif
        long day3 = java.time.LocalDate.of(2027, 2, 28).toEpochDay();
        LicenseLogic.State n3 = new LicenseLogic.State();
        LicenseLogic.activate(n3, tk, me, dec28, tz);
        LicenseLogic.sync(n3, endLocal + D);
        check("expire en ligne", LicenseLogic.status(n3, endLocal + D) == LicenseLogic.EXPIRED);
        check("renouvellement apres expiration : actif", LicenseLogic.activate(n3, until(11, day3, me), me, endLocal + D, tz) == LicenseLogic.A_OK
                && LicenseLogic.status(n3, endLocal + D + 1000L) == LicenseLogic.ACTIVE);
        // heure en ligne absurde (avant le plancher) ignoree
        LicenseLogic.clockFloorMs = LicenseLogic.CLOCK_FLOOR_MS;
        LicenseLogic.State n4 = new LicenseLogic.State();
        LicenseLogic.activate(n4, tk, me, LicenseLogic.CLOCK_FLOOR_MS + D, tz);
        check("heure en ligne absurde : ignoree", !LicenseLogic.sync(n4, 1000L) && n4.net == LicenseLogic.CLOCK_FLOOR_MS + D);
        LicenseLogic.clockFloorMs = 0L;
        // precheck (sans heure ni reseau)
        check("precheck : bon jeton", LicenseLogic.precheck(tk, me) == LicenseLogic.A_OK);
        check("precheck : autre appareil", LicenseLogic.precheck(tk, other) == LicenseLogic.A_WRONG_DEVICE);
        check("precheck : public (verifie ensuite par la date)", LicenseLogic.precheck(until(2, day, any), me) == LicenseLogic.A_OK);
        check("precheck : ancien format", LicenseLogic.precheck(duration(3, 30, me), me) == LicenseLogic.A_OLD_TOKEN);
        // licence enregistree avant 1.9.20 (net = 0) : fonctionne comme avant
        LicenseLogic.State old = new LicenseLogic.State();
        old.exp = endLocal; old.act = dec1; old.last = dec1;
        check("ancienne licence (net=0) : active", LicenseLogic.status(old, dec28) == LicenseLogic.ACTIVE);
        // lecture de l'en-tete HTTP Date
        check("NetTime : date HTTP", NetTime.parseHttpDate("Tue, 08 Dec 2026 02:39:00 GMT") == 1796697540000L);
        check("NetTime : illisible", NetTime.parseHttpDate("n'importe quoi") == -1L && NetTime.parseHttpDate(null) == -1L);

        // --- HEURE LIMITE (format 5) : « jusqu'a 23h » ---
        LicenseCodec.Token t23 = LicenseCodec.Token.untilAt(id(20), day, 138, me);     // 23h00 le 30/12
        long end23 = LicenseLogic.endMs(day, 138, tz);
        check("23h00 locale = 20h00 UTC", end23 == ms(java.time.LocalDate.of(2026, 12, 30)) + 20 * 3600_000L);
        LicenseLogic.State h1 = new LicenseLogic.State();
        check("heure limite : activation avant", LicenseLogic.activate(h1, t23, me, dec28, tz) == LicenseLogic.A_OK && h1.exp == end23);
        check("heure limite : actif a 22h59", LicenseLogic.status(h1, end23 - 60000L) == LicenseLogic.ACTIVE);
        check("heure limite : expire a 23h00", LicenseLogic.status(h1, end23) == LicenseLogic.EXPIRED);
        check("heure limite : 23h30 deja expire", LicenseLogic.status(h1, end23 + 30 * 60000L) == LicenseLogic.EXPIRED);
        check("fin de journee (144) = ancien comportement", LicenseLogic.endMs(day, 144, tz) == endLocal);
        check("heure limite deja passee le jour meme : refuse", LicenseLogic.activate(new LicenseLogic.State(), t23, me, end23 + 1000L, tz) == LicenseLogic.A_DATE_PASSED);
        check("heure limite : refuse apres reinstallation tardive", LicenseLogic.activate(new LicenseLogic.State(), t23, me, end23 + 2 * D, tz) == LicenseLogic.A_DATE_PASSED);
        check("heure limite : autre appareil refuse", LicenseLogic.activate(new LicenseLogic.State(), t23, other, dec28, tz) == LicenseLogic.A_WRONG_DEVICE);
        check("heure limite : heure en ligne apres 23h : expire (horloge reculee)",
                LicenseLogic.sync(h1, end23 + 60000L) && LicenseLogic.status(h1, dec28) == LicenseLogic.EXPIRED);
        LicenseLogic.State h2 = new LicenseLogic.State();
        LicenseLogic.activate(h2, until(21, day, me), me, dec28, tz);
        check("sans heure : valable jusqu'a minuit (23h30 encore actif)", LicenseLogic.status(h2, end23 + 30 * 60000L) == LicenseLogic.ACTIVE);

        System.out.println("Licence : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}

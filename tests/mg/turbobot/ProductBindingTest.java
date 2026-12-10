package mg.turbobot;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;

/** Un jeton AfreeBot ne doit pas marcher dans TurboBot (et inversement), meme sur le meme telephone. */
public class ProductBindingTest {
    static int total, fails;

    static void check(String name, boolean ok) {
        total++;
        if (!ok) { fails++; System.out.println("ECHEC: " + name); }
    }

    /** Etiquette appareil telle que la calcule AfreeBot (prefixe « afreebot-device: »). */
    static byte[] afreeTag(String seed) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(("afreebot-device:" + seed).getBytes(StandardCharsets.UTF_8));
        return Arrays.copyOf(h, 4);
    }

    public static void main(String[] a) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = g.generateKeyPair();
        byte[] id = {1, 2, 3, 4, 5, 6, 7, 8};
        long day = 20800;

        for (String seed : new String[]{"abc", "9774d56d682e549c", "android-id-xyz", "0000"}) {
            byte[] afree = afreeTag(seed);
            byte[] turbo = LicenseCodec.deviceTag(seed);
            check("meme telephone, etiquettes differentes (" + seed + ")", !Arrays.equals(afree, turbo));

            LicenseCodec.Result fromAfree = LicenseCodec.verify(kp.getPublic(), LicenseCodec.createUntil(kp.getPrivate(), id, day, afree));
            check("jeton AfreeBot : signature OK", fromAfree.code == LicenseCodec.OK);
            check("jeton AfreeBot refuse par TurboBot (autre appareil)", LicenseLogic.precheck(fromAfree.token, turbo) == LicenseLogic.A_WRONG_DEVICE);

            LicenseCodec.Result fromTurbo = LicenseCodec.verify(kp.getPublic(), LicenseCodec.createUntil(kp.getPrivate(), id, day, turbo));
            check("jeton TurboBot accepte par TurboBot", LicenseLogic.precheck(fromTurbo.token, turbo) == LicenseLogic.A_OK);
            check("jeton TurboBot refuse par AfreeBot (etiquette AfreeBot)", LicenseLogic.precheck(fromTurbo.token, afree) == LicenseLogic.A_WRONG_DEVICE);

            // jeton a heure limite (format 5) : meme regle
            LicenseCodec.Result h = LicenseCodec.verify(kp.getPublic(), LicenseCodec.createUntilAt(kp.getPrivate(), id, day, 45, turbo));
            check("jeton TurboBot avec heure : accepte, tranche 45", h.code == LicenseCodec.OK && h.token.untilUnits == 45
                    && LicenseLogic.precheck(h.token, turbo) == LicenseLogic.A_OK);
        }

        // code appareil affiche : « TB- » + XXXX-XXXX ; l'administrateur retire « TB- » et lit la meme etiquette
        byte[] tag = LicenseCodec.deviceTag("seed");
        String shown = "TB-" + LicenseCodec.deviceCode(tag);
        String compact = shown.replaceAll("[\\s-]", "").toUpperCase();
        check("code affiche : commence par TB-", shown.startsWith("TB-") && shown.length() == 12);
        check("l'admin retrouve l'etiquette", compact.startsWith("TB") && Arrays.equals(LicenseCodec.parseDeviceCode(compact.substring(2)), tag));
        check("un code AfreeBot ne commence jamais par TB", !LicenseCodec.deviceCode(afreeTag("seed")).toUpperCase().startsWith("TB"));

        System.out.println("ProductBinding : " + total + " verifications, " + fails + " echec(s)");
        if (fails > 0) System.exit(1);
    }
}

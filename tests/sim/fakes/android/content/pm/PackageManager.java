package android.content.pm;
public class PackageManager {
    public static class NameNotFoundException extends Exception { }
    public static String[] MISSING = new String[0];
    public android.content.Intent getLaunchIntentForPackage(String p) { for (String m : MISSING) if (m.equals(p)) return null; return new android.content.Intent("android.intent.action.MAIN").setPackage(p); }
    public PackageInfo getPackageInfo(String p, int f) throws NameNotFoundException {
        for (String m : MISSING) if (m.equals(p)) throw new NameNotFoundException();
        return null;
    }
}

package mg.turbobot;
public class UrlToolsTest {
  static int f=0,n=0;
  static void eq(Object a,Object b,String m){ n++; if(a==null?b!=null:!a.equals(b)){f++;System.out.println("FAIL "+m+" got="+a+" want="+b);} }
  public static void main(String[] x){
    eq(UrlTools.intentFallback("intent://x#Intent;scheme=fb;S.browser_fallback_url=https%3A%2F%2Fm.facebook.com%2Flogin%3Fa%3D1;end"),"https://m.facebook.com/login?a=1","fb");
    eq(UrlTools.intentFallback("intent://x#Intent;scheme=fb;end"),null,"none");
    eq(UrlTools.intentFallback("intent://x#Intent;S.browser_fallback_url=javascript%3Aalert(1);end"),null,"js");
    eq(UrlTools.intentFallback("intent://x#Intent;S.browser_fallback_url=file%3A%2F%2F%2Fsdcard;end"),null,"file");
    eq(UrlTools.intentFallback("https://a.com"),null,"http");
    eq(UrlTools.intentFallback(null),null,"null");
    eq(UrlTools.intentFallback("INTENT://x#Intent;S.browser_fallback_url=http%3A%2F%2Fa.com;end"),"http://a.com","upper");
    eq(UrlTools.intentFallback("intent://x#Intent;S.browser_fallback_url=https%3A%2F%2Fa.com%2F%3Fx%3D1"),"https://a.com/?x=1","noend");
    eq(UrlTools.isWeb("https://a.com"),true,"w1"); eq(UrlTools.isWeb("javascript:1"),false,"w2"); eq(UrlTools.isWeb("mailto:a@b"),false,"w3"); eq(UrlTools.isWeb(null),false,"w4"); eq(UrlTools.isWeb(" HTTP://a"),true,"w5");
    System.out.println("UrlTools : "+n+" verifications, "+f+" echec(s)");
    System.exit(f==0?0:1);
  }
}

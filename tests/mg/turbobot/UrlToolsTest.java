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
    // v1.10.57 : économiseur de données
    String igImg="https://scontent-cdg4-1.cdninstagram.com/v/t51.2885-15/123_n.jpg?stp=dst-jpg&_nc_ht=x";
    eq(UrlTools.heavyMedia(igImg,true),true,"ig jpg");
    eq(UrlTools.heavyMedia(igImg,false),false,"pr jpg non coupe");
    eq(UrlTools.heavyMedia("https://scontent.fbcdn.net/v/t39.30808-6/1.webp?x=1",true),true,"fbcdn webp");
    eq(UrlTools.heavyMedia("https://scontent-cdg4-1.cdninstagram.com/o1/v/t16/f2/m86/AQ.mp4?efg=1&bytestart=0",true),true,"ig mp4");
    eq(UrlTools.heavyMedia("https://scontent-cdg4-1.cdninstagram.com/o1/v/t16/f2/m86/AQ?efg=1",true),true,"ig video sans extension");
    eq(UrlTools.heavyMedia("https://video.xx.fbcdn.net/v/t42.1790-2/1.m4s",true),true,"m4s");
    eq(UrlTools.heavyMedia("https://example.com/clip.MP4",false),true,"video partout");
    eq(UrlTools.heavyMedia("https://example.com/live/index.m3u8?a=1",false),true,"m3u8");
    eq(UrlTools.heavyMedia("https://static.cdninstagram.com/rsrc.php/v3/yX/r/app.js",true),false,"js jamais");
    eq(UrlTools.heavyMedia("https://static.cdninstagram.com/rsrc.php/v3/yX/r/app.css",true),false,"css jamais");
    eq(UrlTools.heavyMedia("https://static.cdninstagram.com/rsrc.php/v3/yX/r/font.woff2",true),false,"police jamais");
    eq(UrlTools.heavyMedia("https://www.instagram.com/f1/",true),false,"page jamais");
    eq(UrlTools.heavyMedia("https://www.instagram.com/api/v1/users/web_profile_info/?username=a.jpg",true),false,"api jamais meme avec .jpg en requete");
    eq(UrlTools.heavyMedia("https://evil.com/x.jpg?u=cdninstagram.com",true),false,"autre hote");
    eq(UrlTools.heavyMedia("https://notcdninstagram.com/x.jpg",true),false,"faux hote");
    eq(UrlTools.heavyMedia("https://pr.social/logo.png",false),false,"image PR conservee");
    eq(UrlTools.heavyMedia("data:image/png;base64,AAAA",true),false,"data:");
    eq(UrlTools.heavyMedia(null,true),false,"null");
    eq(UrlTools.heavyMedia("https://x.cdninstagram.com/a.svg",true),false,"svg conserve");
    System.out.println("UrlTools : "+n+" verifications, "+f+" echec(s)");
    System.exit(f==0?0:1);
  }
}

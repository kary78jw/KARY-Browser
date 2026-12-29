package app.kary.browser.gecko;
public final class SiteIconPolicyTest {
  private static int checks;
  public static void main(String[] args){
    check(SiteIconPolicy.sameOrigin("https://example.com/a","https://EXAMPLE.com:443/b"));
    check(SiteIconPolicy.sameOrigin("http://example.com/a","http://example.com:80/b"));
    check(!SiteIconPolicy.sameOrigin("http://example.com","https://example.com"));
    check(!SiteIconPolicy.sameOrigin("https://example.com","https://other.example.com"));
    check(!SiteIconPolicy.sameOrigin("https://example.com:8443","https://example.com"));
    check(!SiteIconPolicy.sameOrigin("file:///a","file:///a"));
    check(!SiteIconPolicy.sameOrigin("https://user@example.com","https://example.com"));
    check(SiteIconPolicy.sameDocument("https://example.com#foo","https://EXAMPLE.com:443/#bar"));
    check(SiteIconPolicy.sameDocument("https://example.com/a?q=1#foo","https://example.com/a?q=1#bar"));
    check(!SiteIconPolicy.sameDocument("https://example.com/a","https://example.com/b"));
    check(!SiteIconPolicy.sameDocument("https://example.com/a?q=1","https://example.com/a?q=2"));
    check(!SiteIconPolicy.sameDocument(null,"https://example.com"));
    check(SiteIconPolicy.shouldReplaceBookmarkIcon("https://example.com/a",false,"https://example.com/b"));
    check(SiteIconPolicy.shouldReplaceBookmarkIcon("https://example.com/a",true,"https://example.com/a"));
    check(!SiteIconPolicy.shouldReplaceBookmarkIcon("https://example.com/a",true,"https://example.com/b"));
    check(!SiteIconPolicy.shouldReplaceBookmarkIcon("https://example.com/a",false,"https://other.example.com/a"));
    check(!SiteIconPolicy.shouldReplaceBookmarkIcon("https://example.com/a",false,"http://example.com/a"));
    check(SiteIconPolicy.shouldReplaceBookmarkIcon("https://example.com/a",true,"https://example.com/a#fragment"));
    byte[] image=new byte[33];
    int[] head={137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,32,0,0,0,32};
    for(int i=0;i<head.length;i++)image[i]=(byte)head[i];
    check(SiteIconPolicy.validPng(image));
    image[19]=49;check(!SiteIconPolicy.validPng(image));
    image[19]=0;check(!SiteIconPolicy.validPng(image));
    image[19]=32;image[0]=0;check(!SiteIconPolicy.validPng(image));
    check(!SiteIconPolicy.validPng(new byte[32]));
    check(!SiteIconPolicy.validPng(new byte[SiteIconPolicy.MAX_BYTES+1]));
    System.out.println("Site icon scope and raster bounds: "+checks+" checks passed");
  }
  private static void check(boolean valid){checks++;if(!valid)throw new AssertionError("check "+checks);}
}

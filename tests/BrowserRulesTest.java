package app.kary.browser.gecko;
final class BrowserRulesTest {
 public static void main(String[] args) {
  if (!BrowserRules.webUrl("https://www.google.com/")) throw new AssertionError("https");
  if (BrowserRules.webUrl("javascript:alert(1)")) throw new AssertionError("javascript");
  if (BrowserRules.webUrl("https://a:b@example.com/")) throw new AssertionError("userinfo");
  if (!BrowserRules.destination("naver.com").equals("https://naver.com")) throw new AssertionError("host");
  if (!BrowserRules.destination("한국어 검색").startsWith("https://www.google.com/search?q=")) throw new AssertionError("search");
  System.out.println("BrowserRules: 5 assertions passed");
 }
}

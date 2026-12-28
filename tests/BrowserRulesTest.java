package app.kary.browser.gecko;
final class BrowserRulesTest {
 public static void main(String[] args) {
  if (!BrowserRules.webUrl("https://www.google.com/")) throw new AssertionError("https");
  if (BrowserRules.webUrl("javascript:alert(1)")) throw new AssertionError("javascript");
  if (BrowserRules.webUrl("https://a:b@example.com/")) throw new AssertionError("userinfo");
  if (!BrowserRules.destination("naver.com").equals("https://naver.com")) throw new AssertionError("host");
  if (!BrowserRules.destination("한국어 검색").startsWith("https://www.google.com/search?q=")) throw new AssertionError("search");
  if (!BrowserRules.displayAddress("https://www.naver.com/news?id=123#view").equals("naver.com")) throw new AssertionError("compact HTTPS");
  if (!BrowserRules.displayAddress("https://news.naver.com/article/123").equals("news.naver.com")) throw new AssertionError("subdomain");
  if (!BrowserRules.displayAddress("https://example.com:8443/a").equals("example.com:8443")) throw new AssertionError("port");
  if (!BrowserRules.displayAddress("http://example.com/path").equals("http://example.com")) throw new AssertionError("insecure HTTP");
  if (!BrowserRules.displayAddress("https://[2001:db8::1]:8080/path").equals("[2001:db8::1]:8080")) throw new AssertionError("IPv6");
  if (!BrowserRules.displayAddress("https://한글.kr/path").equals("xn--bj0bj06e.kr")) throw new AssertionError("IDN");
  if (!BrowserRules.displayAddress("https://example.com@evil.test/path").equals("https://example.com@evil.test/path")) throw new AssertionError("userinfo unchanged");
  if (!BrowserRules.displayAddress("moz-extension://abc/options.html").equals("moz-extension://abc/options.html")) throw new AssertionError("internal address");
  if (!BrowserRules.displayAddress("").isEmpty()) throw new AssertionError("blank address");
  System.out.println("BrowserRules: 14 assertions passed");
 }
}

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
  if (!BrowserRules.siteName("https://m.naver.com/news/123","기사 제목").equals("네이버")) throw new AssertionError("site name");
  if (!BrowserRules.siteName("https://www.example.com/x","https://www.example.com/x").equals("Example")) throw new AssertionError("URL fallback");
  if (!BrowserRules.siteName("https://example.com/","My Site").equals("My Site")) throw new AssertionError("page label");
  if (!BrowserRules.siteName("https://m.youtube.com/watch?v=123","video title").equals("유튜브")) throw new AssertionError("YouTube site");
  if (!BrowserRules.articleTitle("원본 글 제목","네이버","https://m.naver.com/news/123").equals("원본 글 제목")) throw new AssertionError("article title");
  if (!BrowserRules.articleTitle("","https://www.example.com/x","https://www.example.com/x").equals("Example")) throw new AssertionError("saved title fallback");
  if (!BrowserRules.bookmarkName("내 영상","https://m.youtube.com/watch?v=123","video title").equals("내 영상")) throw new AssertionError("custom bookmark name");
  if (!BrowserRules.bookmarkName("  ","https://m.naver.com/","page title").equals("네이버")) throw new AssertionError("legacy bookmark name");
  if (!BrowserRules.bookmarkName(" 내 자료 ","https://example.com/","Example").equals("내 자료")) throw new AssertionError("trim bookmark name");
  if (!BrowserRules.siteName("https://m.cafe.naver.com/abc","글 제목").equals("네이버 카페")) throw new AssertionError("Naver Cafe");
  if (!BrowserRules.siteName("https://quasarzone.com/bbs/123","글 제목").equals("퀘이사존")) throw new AssertionError("Quasarzone");
  if (!BrowserRules.siteName("https://www.algumon.com/","글 제목").equals("알구몬")) throw new AssertionError("Algumon");
  System.out.println("BrowserRules: 26 assertions passed");
 }
}

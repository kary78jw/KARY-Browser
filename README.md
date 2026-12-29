# KARY Browser 2.0 — GeckoView
A separate, native Android browser; the original WebView version is not overwritten.

- Package: `app.kary.browser.gecko`, version 2.0.11, ARM64 (Galaxy S23 and similar Android devices).
- Actual Mozilla GeckoView 162.0.20261218144139, not Android WebView.
- uBlock Origin 1.78.2, bundled from Mozilla Add-ons, default on.
- Video Background Play Fix 1.8.1, bundled from Mozilla Add-ons, default on.
- Native media session foreground service for ongoing playback, with pause/play and stop.
- Native full-screen delegate switches to landscape and restores previous orientation on exit.
- Bright KARY interface, search/URL field, home, tabs, bookmarks, browsing history.
- The extension settings dialog shows install/enable errors explicitly. If a site is broken by blocking, disable the blocker and reload.

## Build
Use JDK 17+ (tested source compilation on JDK 21), Android SDK platform 37.2, build-tools 36.0.0, and Gradle 9.5.0.
Run `gradle :app:assembleDebug`. Gradle resolves the actual GeckoView and transitive dependencies from Google's Maven repository, Maven Central, and Mozilla Maven. The signing secret is not included. For a release use your own keystore. 

## Device test checklist
1. Open the browser and check both extension settings say enabled. Open a normal site and compare with blocker off, then enable again.
2. On YouTube, start playback of content you have permission to play; test initial and mid-video ads, navigation to another video, and normal page playback.
3. Switch to the home screen and lock the phone; observe whether playback continues; test notification playback controls.
4. Enter and leave fullscreen; verify landscape and restoration. Test browser navigation and tabs.

The extensions and callbacks are implemented, but actual website behavior is not guaranteed. YouTube may change its player, advertisement delivery or background playback restrictions. Real Android hardware and network playback tests are required. Unlike the previous app, this initial test build does not yet include its full file-upload/download workflows or migration of existing local history.

## Third-party licensing
See `app/src/main/assets/licenses/THIRD_PARTY.txt`. Both unmodified extension packages, their bundled licenses, and uBlock Origin corresponding upstream source archive are included. GeckoView is MPL-2.0; exact upstream source revision is linked in the notices. This is not a Brave, Mozilla or uBlock Origin official product. 

## 2.0.1 design update
Shield K launcher icon (white and mint on charcoal); browser engine and behavior unchanged.

## 2.0.2
Shield K home logo; custom outline bottom navigation and KARY bottom sheets for menu, tabs, bookmarks, history and settings.

## 2.0.3
Closed shield outline with mint connectors, shared by launcher and home logo.

## 2.0.4
Shield K ad-block control. Blank home with persistent user-defined website shortcuts, add from home or current page, long press to edit/delete.

## 2.0.5
Address bar bookmark star: tap to add/remove the current page, long press to open the bookmark list, tap on home to open the list. Saved pages show a filled mint star.

Home: remove the + tile; added shortcuts remain visible. Use menu → 홈에 추가 to register new websites.

Top bar: Shield K placed to the left of the address field; full 44 dp height matches the field, with a 6 dp gap.

Home: a single search/address field above the saved shortcut grid. Submit using the keyboard or search icon.

Home search: fixed YouTube, NAVER and PPOMPPU shortcut row below search; manually registered shortcuts remain below it.

Delivery: app Java sources compiled and dex merged into the existing packaged GeckoView engine; signed APK verified. Full Gradle rebuild and physical-device runtime testing were not performed.

## 2.0.6
Removed the magnifying glass from the top address field, retained home search icon. Rounded custom bookmark star with thicker 2.5dp stroke, filled mint when saved.

Tabs: full-screen scrollable card grid, cached in-memory previews via GeckoView capturePixels, active tab border, per-card close, new tab and confirmed close all. Preview failures show a fallback icon. No private mode added.

Homepage: fixed https://m.naver.com/ for launch, new tabs, and Home button. Custom home shortcut data remains stored but is no longer displayed.

Homepage is configurable in Settings → 홈페이지. NAVER is the default and can be restored. The chosen address is retained across launches and applies to launch, new tabs, and the Home button.

Delivery: compiled the updated app classes against API signatures verified in the previous GeckoView APK, merged into the existing GeckoView package, and signed with the original key. Full Gradle rebuild and physical-device runtime testing were not performed.

## 2.0.7 interface updates
Bookmark star moved to the left of the address text. Refresh and bookmark icons share a 24dp drawing area, 2.5dp rounded strokes, 38dp touch width, and softer slate-gray color; saved bookmarks retain mint highlighting.

Bottom menu: a compact, headerless two-row, four-column white sheet with consistent outline icons; no tile backgrounds or redundant title. All eight existing actions remain enabled.

Active-state accents: existing KARY mint (#087D70) for checked settings switches, enabled status text, active menu icons and labels (saved page, landscape mode and enabled ad blocker). Inactive items remain neutral gray; toggles use a pale mint track.

Address bar: rounded rectangular 9dp corners, Shield K inside left of bookmark and address. Original shield geometry drawn without black background, mint active and gray inactive. Compact anchored shield popup offers ad-block toggle (immediate save/apply), actual status, and advanced settings; general settings remain in bottom menu.

Tabs: removed the close-all action and moved the mint new-tab plus button from the header to the bottom center. Individual tab close and 12-tab limit remain.

Tabs: centered count header shows the number alone in a small rounded rectangular outline, with accessibility label and dynamic count updates.

Delivery 2.0.7: updated Java app classes compiled and merged with the retained GeckoView package. Signed using a NEW signing key; the older signed APK cannot be updated in place. Existing app data should be backed up before uninstalling. Full Gradle rebuild and physical-device runtime tests were not performed. Signing key is not contained in this source archive.

Next source-only update: the Shield K address-bar icon now toggles bookmarks; long press opens the bookmark list. The separate star button was removed. Saved pages show the shield in mint, unsaved pages gray. Ad-block controls remain in general settings and the bottom menu advanced settings. Not built.

## 2.0.8 — 자체 업데이트
- 기존 KARY Browser 2.0.7 패키지 ID와 서명키 유지, versionCode 9.
- 설정 → 업데이트 관리 / 앱 정보 → 업데이트 관리. 설치 버전, GeckoView, uBlock Origin 및 백그라운드 확장 버전 표시.
- HTTPS 배포 정보 수동 확인, 등록된 주소가 있을 때 앱을 열거나 전경에 돌아올 때 최대 하루 한 번 자동 확인. 백그라운드 자동 설치는 하지 않음.
- 사용자가 직접 APK 다운로드를 시작하면 응답 크기와 SHA-256, Android 패키지 ID, 설치된 앱의 동일한 서명 인증서, 더 높은 버전 코드, 배포판 이름/코드를 검증. APK 파일 선택을 통한 로컬 업데이트도 지원(공식 배포 정보가 없어 SHA-256 비교는 자체 무결성 저장/재검증 방식).
- 검증 파일은 앱 내부 저장소에 보관하고 Android 시스템 설치 프로그램에 읽기 URI만 부여. 시스템 설치 승인 필요. 기존 즐겨찾기, 기록, 설정과 앱의 Gecko 프로필을 유지하도록 인플레이스 업데이트.
- 열린 HTTP(S) 탭의 URL 및 제목과 활성 탭 위치 복원. 탭 목록에서 완전히 로드된 다른 웹 탭 선택 시 새로고침. 탭 버튼 길게 누르면 새 탭.
- 밝은 민트(#65DDC5) 포인트. 내장 엔진/확장 실제 버전은 변경하지 않음.

### 배포 서버 설정
실제 배포용 GitHub Releases 또는 HTTPS 파일 호스트는 이어서 등록해야 합니다. 임의의 공개 저장소나 존재하지 않는 URL을 앱에 기본으로 설정하지 않았습니다.
1. 새 버전을 만들 때 app/build.gradle에서 versionCode를 증가시키고 versionName을 갱신합니다. GeckoView/확장 변경 시 app/src/main/assets/kary-engine-versions.json도 실제 버전에 맞춰 갱신합니다.
2. 이전 KARY 2.0.7과 같은 키로 서명한 단일 APK를 준비합니다. 개인 서명키 및 pass 파일은 절대 배포하지 마세요.
3. APK를 HTTPS에서 직접 다운로드할 수 있는 위치에 올립니다.
4. Android SDK build-tools의 aapt 및 apksigner를 PATH에 추가하고 Python 3.11+에서 다음을 실행합니다:
   ```bash
   python3 tools/make_update_manifest.py /path/to/KARY-Browser-Gecko.apk \
     'https://YOUR-HOST/PATH/KARY-Browser-Gecko.apk' -o update.json --notes '업데이트 내용'
   ```
   이 도구는 APK의 서명, 패키지, 버전, 크기, SHA-256 및 패키지에 포함된 확장 버전을 검사합니다. 예시 주소는 실제 배포 주소가 아닙니다.
5. update.json을 HTTPS 호스트의 고정 주소에 올립니다. APK 업로드가 완료된 후 JSON을 게시해야 합니다. GitHub Releases를 사용하는 경우 릴리스 asset에 APK와 update.json을 넣고 latest release의 고정 다운로드 주소를 등록할 수 있습니다.
6. 앱의 설정 → 업데이트 관리 → 배포 주소에 update.json의 실제 HTTPS 주소를 입력하고 저장하세요. 자동 확인을 켜거나 수동으로 업데이트 확인을 누른 후 다운로드와 설치를 승인합니다. 배포 주소가 미등록이면 자동 확인을 하지 않습니다.

업데이트 서버를 운영하지 않는 경우: 새로 서명된 APK를 기기에 저장한 다음 설정 → 업데이트 관리 → 저장된 APK 선택하여 업데이트를 사용합니다.

### 시험
- tests/UpdatePolicyTest.java: HTTPS/버전/파일 크기/SHA-256/파일 경로 정책 단위 테스트.
- 실제 기기에서: 2.0.7에서 2.0.8 설치 및 설정 유지, 업데이터 주소 등록 및 2.0.9 새 릴리스 다운로드, 해시 불일치/다른 서명/동일·이전 버전의 차단, 설치 권한 거부/재시도, 네트워크 중단, 재시작 시 탭 복원을 시험합니다.
- 엔진 교체는 APK에 최신 GeckoView 라이브러리를 포함해 빌드하는 방식이며, 내장 확장도 같은 배포판의 자산으로 갱신합니다. uBlock의 필터 업데이트는 원래 확장 자체 기능에 맡깁니다. 앱은 직접 GeckoView 바이너리를 교체하지 않습니다.

### Delivery 2.0.8 verification
The updated app Java classes were compiled against Android API 35 and existing GeckoView API signatures, merged with the retained GeckoView DEX, and signed with the 2.0.7 signing key. APK manifest (package, version, install permission and non-exported provider), aligned ZIP, certificate, 24 update policy tests, 5 browser rule assertions, all bundled extension resources, and generated release manifest were verified. Full Gradle rebuild and physical Android device tests were not run; a deployment endpoint has not been provisioned.


## 2.0.9 — 오프라인 페이지와 자동 빌드·배포
- 하단 메뉴: 현재 페이지 추가(GeckoSession.saveAsPdf로 원본 세션의 전체 인쇄용 PDF 저장), 저장한 페이지(별도 영구 목록).
- 탭 화면: 왼쪽 뒤로가기와 대칭인 오른쪽 화살표 → 저장한 페이지. 목록에서 닫으면 탭 화면으로 복귀.
- 저장본 목록: 실제 페이지 미리보기, 제목, 도메인, 저장 일시, 용량, 쪽수, 길게 누르기 메뉴 및 삭제 확인. 인터넷 없이 Android PdfRenderer로 페이지를 읽습니다. 원본 버튼을 눌러야 온라인 페이지를 다시 엽니다.
- 오프라인 저장본은 앱 내부의 읽기 전용 PDF 스냅샷이며, 인쇄 CSS에 따라 웹사이트 배치가 달라질 수 있습니다. 입력 폼/동영상/실시간 동작, 저장 당시 아직 로딩되지 않은 요소는 보존되지 않습니다. 최대 128 MiB / 1000쪽. 저장본은 온라인 탭 자동 새로고침에서 제외됩니다.
- 2.0.8의 탭 버튼 길게 누르기, 탭 전환 시 새로고침, 웹 탭 복원, 실드 즐겨찾기, 밝은 민트색, 동일 서명 자체 업데이트를 유지합니다.
- .github/workflows/kary-release.yml: 안정판 구성 요소의 정기 확인, 버전 증가, 호스트 단위 테스트, Gradle 빌드/lint, 무결성·서명 검사, 성공 후 GitHub Releases 자동 게시. 변경 없는 릴리스는 생략합니다. 새 API/확장 권한이나 서명 문제가 발생하면 배포를 중단합니다.
- GitHub 저장소 주소나 사용자/저장소 형식을 앱에 입력하면 Latest의 update.json 주소로 변환합니다. 자동 빌드된 APK의 기본 채널 주소는 실제 GitHub 저장소로 설정됩니다.
- 초기 GitHub 연결 및 비밀 등록 절차는 release/GITHUB-SETUP.md를 참조합니다. 서명키는 소스에 포함하지 않습니다. 현재 실제 GitHub 저장소, Secrets 및 라이브 배포는 미연결입니다.

### Delivery 2.0.9 verification
Verified Java compilation against Android API 35 and the GeckoView APIs present in the real 2.0.8 package (including saveAsPdf), DEX merge, versionCode 10, same release signing certificate, package verification, original engine/add-on bytes, 30 update policy checks, 19 offline archive checks, 5 browser rule checks, 6 automation tests, GitHub workflow YAML/shell syntax and generated release manifest. The APK retains the previous GeckoView engine rather than fetching a new one in this restricted build environment. Full Gradle/Actions remote execution and physical Android device offline/installation testing have not been performed. Actual GitHub distribution remains unconnected.

## 2.0.10 — 탭 연결 및 HTML 원본 저장
- 탭 선택 시 GeckoView를 분리·재부착하지 않고 이미 열린 GeckoSession의 표시 연결만 전환합니다. 동일 탭은 그대로 유지하며 탭 선택과 확장 설정 완료 시 자동 reload를 하지 않습니다. 수동 새로고침은 유지됩니다.
- 탭 카드의 제목·미리보기·주소 영역에서 해당 세션을 선택하며, 현재 탭을 닫으면 인접 탭을 선택합니다.
- 새 오프라인 저장은 현재 문서의 HTML, CSS 및 가능한 이미지/폰트 리소스를 한 HTML 파일로 저장합니다. PDF를 새로 저장하지 않습니다. 기존 PDF 저장본은 호환성을 위해 읽기만 지원합니다.
- 저장한 페이지 세부 메뉴에서 **오프라인으로 보기**, **온라인으로 보기**, 삭제를 선택할 수 있습니다. 온라인으로 보기는 명시적으로 원래 주소를 엽니다.
- HTML 저장본 뷰어는 JavaScript, 외부 네트워크, 앱 파일 접근, 폼 전송을 차단합니다. 로그인 세션, 영상 스트리밍, 동적 기능, 프레임 및 접근 불가한 외부 리소스는 저장하지 못할 수 있습니다. 리소스 누락은 저장 알림/뷰어에 표시합니다. 앱/OS가 종료하여 세션이 소멸하면 실제 웹페이지 재연결이 필요합니다.
- GitHub 업데이트 채널 기본값을 `https://github.com/kary78jw/KARY-Browser/releases/latest/download/update.json`으로 등록했습니다. 공개 Release와 암호화 서명 비밀 설정이 완료되기 전에는 다운로드할 새 릴리스가 없습니다.

### Delivery 2.0.10 verification
Compiled Java against the exact Mozilla GeckoView 162.0.20261218144139 AAR and Android 37.2 SDK; merged the updated app DEX with the original verified engine package (no duplicate DEX classes), kept 16 original native/engine assets byte-identical, verified all bundled extension files, APK versionCode 11, aligned APK and original signing certificate. Host checks: 5 browser rules, 30 update policy, 24 offline archive, 6 session binding and 6 release automation tests. The HTML extraction fixture verifies DOM/style/image preservation and removal of script, password and form actions. Full Gradle build was blocked by plugin resolution in the current environment; physical Galaxy device testing and a successful GitHub Actions release are not yet verified.

## 2.0.11 — 저장 페이지 온라인 연결을 새 탭으로 열기
- 저장한 페이지의 **온라인으로 보기**와 오프라인 뷰어의 온라인 버튼 모두 원본 주소를 새 GeckoSession/새 탭으로 엽니다. 기존 탭의 주소, 상태 및 뒤로 가기 기록을 변경하지 않습니다.
- 최대 탭 수인 12개에 도달했으면 저장 목록을 유지하고 탭을 닫으라는 안내를 표시합니다.
- 기존 Android 패키지와 서명키, 자동 업데이트 주소를 유지하고 versionCode를 12로 증가시켰습니다.

Delivery verification: compiled against Android 37.2 and the exact GeckoView AAR, verified DEX, versionCode 12, alignment, original signing certificate, engine and bundled assets, and all 71 host assertions/tests. Full Gradle build and Galaxy runtime tests remain unverified.


## 개발 브랜치 — 보안 DNS 및 자동 재시도
- 설정에서 보안 DNS(DoH), 기본 서버(Cloudflare / Google), 접속 실패 시 자동 재시도를 개별 조절합니다. 기본값은 보안 DNS와 자동 재시도 켜짐, Cloudflare입니다. 변경은 즉시 Gecko 런타임에 적용되며 앱의 일반 URL 탐색 외 휴대전화 전체 DNS 설정을 변경하지 않습니다.
- DoH 우선 모드(TRR-first)를 사용하므로 보안 DNS 서버를 사용할 수 없으면 Gecko가 시스템 DNS로 연결할 수 있습니다. DNS 조회 실패 또는 앱에서 시작한 GET의 일부 연결 실패에는 다른 DoH 서버를 적용하고 엔진 설정을 확인한 다음 실패한 탭만 한 번 새 GET으로 다시 연결합니다. 선호 서버는 저장되며, 자동으로 전환된 서버는 앱을 다시 시작하거나 설정을 바꿀 때까지 현재 런타임에서 사용합니다.
- 기존 탭의 정상 페이지를 자동 새로고침하지 않습니다. 페이지 요청의 폼 본문을 재전송하지 않고, 인증서 오류·위험 사이트 경고·오프라인 오류에는 자동 DNS 재시도를 적용하지 않습니다. DNS 변경은 IP/지역 제한, 서버 장애, 인증 또는 모든 종류의 접속 제한을 해결하지 못합니다.
- 호스트 단위 정책 테스트: `SecureDnsPolicyTest`. 실제 기기에서는 DNS 조회 실패, 자동 전환, 연속 실패(최대 한 번), 설정 끄기, 탐색 취소 및 정상 탭 유지 여부를 별도로 확인해야 합니다.


## 개발 브랜치 — 치지직 전용 광고 차단
- KARY의 자체 WebExtension `chzzk-filter`를 번들에 추가합니다. uBlock Origin 및 백그라운드 재생 확장의 원본 파일과 자동 갱신 흐름은 변경하지 않습니다.
- 치지직 웹 페이지에서 시작한 알려진 VETA 광고 서비스(VAS, GFP, call) 요청만 차단합니다. 다른 네이버 서비스, 로그인, 채팅, 방송/영상 CDN, 페이지 이동 및 CORS 사전 요청은 이 필터의 대상이 아닙니다.
- 설정의 치지직 전용 광고 차단은 기본 켜짐이며 전체 광고 차단을 끄면 전용 필터도 꺼집니다. 전용 필터만 별도로 끌 수 있습니다. 설정 변경은 기존 탭의 자동 새로고침을 유발하지 않습니다.
- 광고 주소와 서비스 감지 기능은 바뀔 수 있습니다. 서버 합성 광고, 모든 영상 광고의 제거 또는 정상 화질을 보장하지 않습니다. 재생 문제 발생 시 전용 필터를 끄고 해당 페이지를 수동으로 새로고침하세요. 실기기에서 광고 포함 라이브/VOD, 로그인 및 채팅을 검증해야 합니다.
- 근거: https://github.com/AdguardTeam/AdguardFilters/issues/179148 및 https://github.com/uBlockOrigin/uAssets/issues/34177. 직접 작성한 규칙이며 타사 확장 코드 또는 필터 목록을 복제하지 않습니다.


## 2.0.15 — 태블릿 화면 최적화 및 기능 수정
- 현재 앱 창의 dp 크기를 기준으로 넓은 화면(600dp 이상, 높이 480dp 이상) 레이아웃이 적용됩니다. 전화기 세로 화면과 작은 분할 화면의 기본 디자인은 유지합니다.
- 큰 화면에서는 주소창과 하단 도구 모음을 중앙에 적절한 최대 너비로 배치하고, 메뉴는 도구 모음 근처에 표시합니다. 실제 웹페이지는 전체 사용 가능 영역을 이용합니다.
- 탭 목록은 넓이에 따라 3~5열로 바뀌며 카드 크기와 미리보기가 조정됩니다. 회전 및 분할 화면 크기 변경 시 기존 탭/순서를 유지하면서 그리드를 다시 배치합니다.
- 홈의 바로가기 배열, 설정/북마크/방문 기록 대화상자, 업데이트 관리, 저장한 페이지 목록 및 기존 PDF 읽기 영역에 태블릿용 너비 제한을 적용합니다.
- 화면 크기 변경에서 GeckoSession을 다시 만들거나 페이지를 자동 새로고침하지 않습니다. 사이트의 모바일/데스크탑 설정을 자동으로 강제 변경하지 않습니다.
- 검증은 호스트 단위 레이아웃 정책과 실제 GeckoView API 소스 검사에 기반합니다. 태블릿/전화기 실기기 회전, 분할 화면, 입력, 드래그 및 화면 복원 테스트가 필요합니다.


## 개발 브랜치 — 태블릿 상단 탭 바
- 넓은 창(600dp 이상, 높이 480dp 이상)에서만 주소창 위에 사이트명, 닫기, 새 탭을 제공하는 가로 탭 바를 표시합니다. 활성 탭은 KARY의 밝은 민트색으로 강조합니다.
- 탭이 많아지면 목록만 가로 스크롤되며 새 탭 버튼은 오른쪽에 고정됩니다. 선택 탭 자동 표시, 길게 눌러 순서 이동, 기존 최대 12탭 제한을 유지합니다.
- 기존 탭 목록/미리보기와 Android 전화기 UI는 유지합니다. 분할 화면과 전체 화면 영상에서는 적절히 숨겨지며, 선택/순서 변경에서 열린 GeckoSession을 재생성하거나 정상 탭을 새로고침하지 않습니다.

- 태블릿 탭 바를 48dp로 줄이고 사이트명 이니셜, 간결한 구분선, 선택 탭만 표시하는 닫기 버튼으로 구성했습니다. 이니셜은 기기에서 생성하므로 사이트 아이콘을 얻기 위한 외부 요청이 없습니다.
- 태블릿에서는 기존 하단 탐색 버튼을 주소창 양쪽으로 옮기고 하단 도구 모음을 숨깁니다(왼쪽 뒤로/앞으로/홈, 오른쪽 탭 목록/메뉴). 주소창 안의 KARY 북마크 및 새로고침은 유지합니다. 메뉴는 오른쪽 위 도구 모음 아래에 표시됩니다. 좁은 화면에서는 원래 배치로 돌아갑니다.


## 2.0.16 — 태블릿 상단 도구 모음 및 사이트 아이콘
- 사이트의 실제 favicon 또는 apple touch icon을 Gecko에서 읽어 작은 32px PNG로 렌더링합니다. 웹페이지가 아이콘을 제공하지 않으면 같은 사이트의 /favicon.ico를 시도합니다. 별도의 파비콘 조회 서비스는 사용하지 않으며, 용량, URL, 메시지 발신 탭 및 원본 출처를 검증합니다. 아이콘이 없거나 로드되지 않으면 기존 사이트명 첫 글자를 표시합니다. 아이콘은 탭 메모리 내에만 유지합니다.
- 태블릿 상단 탭 바, 주소창 양쪽 탐색 버튼, 팝업 간소화, 브라우저 자체 진한 회색 텍스트 적용. 휴대폰 웹사이트의 원본 모양은 유지합니다.


## 2.0.21 — 앱 복귀 및 Gecko 세션 복구 안정화
- 실제 앱 일시정지 후 복귀하면 기존 GeckoSession을 새 화면에 연결합니다. 살아 있는 탭에서는 URL 탐색이나 재로딩을 강제하지 않습니다.
- 종료된 엔진은 기존 탭을 유지한 채 RAM의 세션 상태를 우선 복원합니다. 포그라운드에서 12초 동안 탐색 콜백이 없으면 저장한 웹 URL로 한 번만 전환하고, 다시 실패하면 수동 재연결 화면을 표시합니다.
- 탭 선택, 일시정지 및 창 포커스 변경 시 이전 재시도 콜백을 무효화합니다. 닫힌 비활성 탭도 선택 시 복구합니다.
- Activity 재생성 시 이전 딥 링크를 다시 실행하지 않고, 열린 탭 및 선택 상태를 보존합니다. 전체 앱 프로세스 종료 시에는 기존 정책대로 URL 기반 복원만 하며 폼/세션 상태를 디스크에 저장하지 않습니다.
- 기존 UI, 기능, 엔진, 확장, 패키지 및 기존 서명키를 유지합니다.

## 2.0.22 — 스크롤 애니메이션 및 외부 앱 연결 개선
- 주소창·하단바 숨김/복귀 애니메이션을 부드럽게 조정하고 전환 중 Gecko 표시 영역의 반복 크기 변경을 줄였습니다.
- 세부 팝업의 디자인을 정리하고 불필요한 닫기 버튼을 제거했습니다.
- 사용자가 누른 카카오톡·카카오페이 등 앱 연결 링크는 별도 확인창 없이 열고 기존 웹페이지와 탭을 유지합니다. 백그라운드 앱 실행은 차단합니다.
- 기존 Gecko 엔진, 기능, 서명 인증서와 자동 업데이트 채널을 유지합니다.

## 2.0.23 — 북마크 및 저장한 페이지 개선
- 저장한 페이지 목록을 라운드 팝업과 카드로 정리했습니다.
- 북마크 제목 왼쪽에 사이트의 실제 파비콘을 표시하고 로컬 저장합니다. 기존 북마크는 사이트에 재방문하면 아이콘을 가져옵니다.
- 오프라인 HTML 저장 시 실제 웹페이지 썸네일을 함께 저장합니다. 미리보기가 없는 기존 저장본은 열었을 때 생성을 시도합니다.
- 기존 Gecko 엔진, 기능, 서명 인증서 및 자동 업데이트 채널을 유지합니다.
- 세부메뉴 북마크 별 아이콘을 다른 메뉴와 동일한 회색과 2dp 선 두께의 실드 K 아이콘으로 변경했습니다.

## 개발 브랜치 — 브라우저 보안 및 개인정보
- 주소창의 연결 정보에서 실제 Gecko TLS 상태를 표시합니다. 인증서 예외와 로드된 혼합 콘텐츠는 보안 연결로 표시하지 않습니다. HTTPS 전용 모드와 엄격한 DoH(TRR-only)는 호환성을 위해 기본 꺼짐이며 설정에서 선택할 수 있습니다. 엄격 모드에서도 사용자 선택 DoH 서버 간 제한된 재시도는 유지합니다.
- 메뉴의 새 시크릿 탭은 Gecko의 private-mode 세션으로 열립니다. 앱 방문 기록, 열린 탭 URL/제목 스냅샷, 북마크 자동 아이콘 갱신, 오프라인 저장 및 Android 자동완성을 제외합니다. 명시적으로 저장한 다운로드 파일은 남을 수 있으며 사이트/네트워크 운영자로부터 익명성을 보장하지 않습니다.
- 새 오프라인 HTML 저장본은 입력값, 선택 상태, 편집 가능한 영역 내용을 제거합니다. 라이브 화면의 민감한 입력이 썸네일로 남지 않도록 저장본을 처음 열 때 정제된 HTML로 썸네일을 생성합니다. 기존 저장본과 사이트 본문 자체에 표시된 개인정보는 자동으로 제거하지 않습니다.
- 웹 다운로드는 Gecko의 원래 응답 스트림을 Android 문서 저장 위치에 복사하며, 파일 첨부는 Android 문서 선택기를 통해 단일/다중 파일을 선택합니다. 폴더 첨부 및 직접 카메라 캡처는 미지원입니다.
- HTTPS 사이트의 위치/카메라/마이크 접근은 사용자와 Android 권한을 확인합니다. 사이트별 일반 권한은 설정 또는 주소창 연결 정보에서 허용·차단하거나 초기화할 수 있습니다. 현재 활성화된 미디어 권한을 종료하려면 해당 탭을 닫으세요. 시크릿 권한 결정은 일반 탭에 저장하지 않습니다.
- 기존 로그인 유지 기록 삭제와 별도로 전체 개인정보 삭제를 제공합니다. 전체 삭제에서는 열린 탭, 쿠키, 사이트 저장소, 권한 및 기록/캐시를 삭제합니다. 북마크, 저장한 페이지 및 사용자가 저장한 다운로드는 유지합니다.
- 호스트 테스트와 Java 구문 검증은 가능하며, 실제 Android SDK 빌드 및 Galaxy 기기 권한/다운로드/시크릿 격리 테스트는 별도로 필요합니다.

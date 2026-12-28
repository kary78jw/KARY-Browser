# KARY Browser 자동 빌드·배포 연결 (최초 1회)
## 준비
- GitHub 계정, 본인이 관리하고 APK 공개 배포를 허용한 **공개** 저장소 (앱은 로그인 없이 APK/JSON을 받아야 합니다).
- 기존 2.0.7부터 쓰는 동일한 서명 백업(KARY-Browser-signing-backup.zip). 비밀번호와 PKCS#12 파일은 공개 저장소·릴리스·채팅에 넣지 않습니다.
- 이 소스 전체를 저장소 루트에 올립니다. 숨김 폴더 `.github/workflows/`를 반드시 포함합니다. 서명 백업은 저장소 밖 별도 위치에서 압축을 풉니다.
- GitHub Actions와 기본 브랜치의 Workflow permissions에서 해당 워크플로가 저장소 콘텐츠를 작성할 수 있도록 허용합니다. 기본 브랜치 보호 정책 때문에 자동 커밋/푸시가 막히면 릴리스도 중단됩니다. 공개 배포용 전용 저장소를 권장합니다.

## 서명 비밀 등록
안전한 본인 컴퓨터에서 GitHub CLI(gh)에 로그인한 뒤, **저장소 루트**에서 실행:
```bash
bash tools/register_github_secrets.sh OWNER/REPO /path/to/extracted-signing-backup
```
스크립트는 기존 공개 인증서 지문을 대조하고 대상 저장소를 확인한 다음 승인 시 암호화된 Repository Actions secrets 두 개(`KARY_KEYSTORE_B64`, `KARY_KEYSTORE_PASSWORD`)를 등록합니다. 원본 파일을 저장소에 업로드하지 않습니다. GitHub 계정과 저장소 접근권한을 보호하세요. 워크플로/의존성을 신뢰하는 저장소에만 서명키를 등록하세요.

## 최초 게시
1. GitHub Actions → **KARY stable engine build and release** → Run workflow를 누릅니다.
2. 2.0.10을 그대로 첫 배포하려면 `refresh_components=false`, `force_release=false`로 실행합니다.
3. 성공 시 `v2.0.10` 릴리스에 서명된 APK, update.json, 해당 소스 ZIP이 공개됩니다. 실패 시 최신 공개 릴리스는 유지됩니다.
4. 설치된 KARY에서 설정 → 업데이트 관리 → 배포 주소에 `OWNER/REPO` 또는 저장소 HTTPS 주소를 입력하여 저장합니다. 앱은 `https://github.com/OWNER/REPO/releases/latest/download/update.json`으로 자동 변환합니다. 새 CI 빌드 APK에는 그 저장소의 채널 주소도 기본값으로 들어갑니다.

## 반복 자동화
매주 월요일 및 목요일 12:23 KST(03:23 UTC)에 Mozilla 안정판 GeckoView와 AMO 승인 확장 버전을 확인합니다. 실제 새 버전이 있으면 Android versionCode와 앱 패치 버전을 올린 뒤 정책 테스트, 실제 GeckoView 의존성 빌드, Android lint, APK 및 확장 무결성 검사, 동일 키 서명과 검증을 진행합니다. source changes commit 후 APK, 소스 ZIP, SHA-256 포함 JSON을 draft release에 업로드하고 원격 바이트 일치까지 확인한 뒤 Latest로 게시합니다. 변경 없으면 중복 릴리스를 생성하지 않습니다.
- GitHub가 공개 저장소 스케줄을 지연하거나 비활성화할 수 있으므로 Actions 상태를 가끔 확인합니다.
- 최신 안정판/확장에 새 권한, 데이터 수집 정책, 서명 파일/소스 제공 방식, GeckoView API/SDK 변경이 발생하면 자동 배포는 중단되고 개발자 확인을 요구합니다.
- 확장 파일은 AMO의 승인 버전과 SHA-256, ID, 권한 및 호환성을 확인합니다. 새 확장 소스 태그가 정확하게 확보되지 않으면 배포를 중단합니다. uBlock의 광고 차단 필터는 확장 내 자동 갱신을 유지합니다.
- 서명 불일치, 빌드/정책/정적 검증 실패 또는 HTTPS/파일 검증 실패 시 배포하지 않습니다.
- 기기에서 설치할 때 Android 사용자 승인이 필요합니다. APK 다운로드와 설치가 완전히 무인인 것은 아닙니다.
- ARM64 실기기 런타임 테스트는 이 GitHub-hosted 빌드와 별도입니다.
- 필요 시 실패한 draft를 확인하고 동일 소스의 자동 배포를 다시 실행하거나 수동으로 미완료 draft를 정리합니다. 이미 공개한 버전/파일은 자동으로 덮어쓰지 않습니다.

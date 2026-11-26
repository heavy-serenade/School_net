# SchoolNet Google Play Release Audit

- 작성일: 2026-11-26
- 기준 커밋: `main` @ `03be514` (v0.8.1, versionCode 10)
- 범위: Phase 0 감사만. **코드 수정 없음.**

## 0. 확인 수준 표기

| 표기 | 뜻 |
|---|---|
| **확인** | 공식 문서 원문을 직접 열어서 확인함 |
| **부분 확인** | 공식 URL은 찾았지만 검색 요약만 봄. 원문 문구는 다를 수 있음 |
| **미확인** | 공식 근거 없음. 추론 또는 기억에 기반함 |
| **코드 사실** | 저장소 코드를 읽고 확인함. 실기기 동작은 검증 안 됨 |

이 세션의 네트워크는 `support.google.com`, `play.google.com`, `adguard-dns.io`, `dl.google.com`을 차단함.

- Play Console 도움말과 AdGuard 정책은 원문을 직접 열지 못함. 대부분 **부분 확인**.
- Android SDK를 받을 수 없어 로컬 빌드 불가. 빌드 확인은 GitHub Actions 결과에만 의존함.

---

## 1. 확인한 기존 상태

### 1.1 저장소 / 빌드

| 항목 | 상태 |
|---|---|
| 최신 HEAD | `03be514` (iOS 프로파일 PR 머지). Android 코드의 마지막 변경은 `823a248` (v0.8.1) |
| CI | `Build Android APK` 최근 5회 모두 성공. **Debug APK만** 생성 |
| AGP / Kotlin / Gradle | 8.13.2 / 2.2.20 / 8.13 (CI의 setup-gradle). **Gradle wrapper 없음** |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 |
| 서명 | 디버그 키만 있음. 릴리스 keystore, Play App Signing 설정 없음 |
| 리소스 | `res/values/styles.xml`만 있음. **런처 아이콘, strings.xml 없음** |
| 의존성 | 없음 (AndroidX도 안 씀). 광고·분석 SDK 없음 |

### 1.2 Manifest

- 권한: `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`
- `SplitDnsVpnService`
  - `BIND_VPN_SERVICE` 보호
  - `exported=true`
  - `foregroundServiceType="specialUse"`
  - subtype 값: `"all-app DNS-only VPN interface"`
- `allowBackup=false`, `usesCleartextTraffic=false`

### 1.3 DNS 아키텍처 (코드 사실, 변경 대상 아님)

1. TUN 주소 `10.233.0.2/32`, DNS 서버 `10.233.0.1`, 라우트는 `10.233.0.1/32` 하나뿐.
2. `addAllowedApplication` 없음. 모든 앱에 적용.
3. `allowFamily(AF_INET6)`로 IPv6 일반 통신을 허용.
4. DNS 처리 흐름:
   - `DnsPacketCodec`가 IPv4/UDP/53 질의를 파싱.
   - 4-스레드 풀이 DoH POST(`application/dns-message`)로 전달.
   - DoH 서버: `https://unfiltered.adguard-dns.com/dns-query`
   - DoH 연결은 `Network.openConnection()`으로 현재 Wi-Fi에 바인딩.
5. Wi-Fi를 매 요청마다 다시 확인하고 `setUnderlyingNetworks` 갱신. 모바일 데이터로는 넘어가지 않음.
6. DoH 실패 시 SERVFAIL 응답.

---

## 2. 정책 조사 결과 요약

| # | 주제 | 결론 | 확인 수준 |
|---|---|---|---|
| P1 | VpnService 정책 | VPN이 핵심 기능이거나 허용 카테고리(아래 표)에 해당해야 함. 기기→VPN 엔드포인트 구간 암호화, 스토어 등록정보에 사용 사실 문서화, Play Console VpnService 신고서 제출이 필요. 수익화 목적의 트래픽 조작은 금지 | 부분 확인 |
| P2 | **VpnService 앱 = 조직 계정 + D-U-N-S** | VpnService 사용이 승인된 앱은 **D-U-N-S 번호가 있는 조직 계정**으로 게시해야 함. **2026-09-30 시행**. 핵심 VPN 앱만이 아니라 VpnService를 쓰는 모든 앱이 대상으로 읽힘 | 부분 확인 |
| P3 | Prominent Disclosure | 런타임 권한이나 동의 요청 **직전에** 앱 내 고지가 있어야 하고, 사용자의 명시적 행동이 필요함. 도메인 조회 기록을 제3자로 보내는 것은 해당될 가능성이 높음 | 부분 확인 (적용 판단은 추론) |
| P4 | Data safety | DNS 질의 → "웹 탐색 기록"으로 매핑하는 것이 가장 가까움. TLS는 Google 정의상 종단간 암호화가 아님(AdGuard가 질의를 읽을 수 있음). 그래서 신고 면제가 안 됨 | 부분 확인 / 해석은 미확인 |
| P5 | FGS 타입 | `systemExempted`가 공식적으로 "VPN apps (configured using Settings > Network & Internet > VPN)"를 포함함. `specialUse`는 다른 타입으로 안 되는 경우용이고 Play에서 심사함. VpnService도 타입 선언 면제가 아님 | **확인** |
| P6 | Target API | "Starting August 31 2026: New apps and app updates must target Android 16 (API level 36)". 연장 기한(11/1)도 지남 | **확인** |
| P7 | Android 15/16 변경 | edge-to-edge 강제(16에서는 opt-out 불가). predictive back 기본 활성. VpnService/FGS 관련 변경은 없음. 순수 Kotlin 앱이라 16KB 페이지 대응 불필요 | **확인** |
| P8 | 신규 개인 계정 | 프로덕션 신청 전 테스터 12명 이상, 연속 14일 비공개 테스트 필요 | 부분 확인 |
| P9 | AdGuard DNS | 공개 DNS에서는 개인 데이터를 처리하지 않는다고 함. 최근 24시간 요청 도메인의 익명 DB와 집계 통계를 보관. 프랑크푸르트 자체 데이터센터. unfiltered 서버의 클라이언트 IP 로깅 여부는 **미확인** | 부분 확인 |
| P10 | Device and Network Abuse | "circumvent security protections"를 돕는 앱을 금지함. 학교·기관 필터를 직접 언급한 문구는 못 찾음 | 부분 확인 |

**P1의 허용 카테고리** (VPN이 핵심 기능이 아닐 때): 자녀보호·기업관리, 앱 사용 추적, 기기 보안, 네트워크 관련 도구, 웹 브라우징, 통신사 앱.

주요 출처:
- [VpnService 정책 (answer/12564964)](https://support.google.com/googleplay/android-developer/answer/12564964)
- [Play Console 요구사항 미리보기 (answer/17125096)](https://support.google.com/googleplay/android-developer/answer/17125096)
- [User Data 정책 (answer/10144311)](https://support.google.com/googleplay/android-developer/answer/10144311)
- [Data safety (answer/10787469)](https://support.google.com/googleplay/android-developer/answer/10787469)
- [FGS 타입](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Target SDK 요구사항](https://developer.android.com/google/play/requirements/target-sdk)
- [Android 16 동작 변경](https://developer.android.com/about/versions/16/behavior-changes-16)
- [비공개 테스트 요구사항 (answer/14151465)](https://support.google.com/googleplay/android-developer/answer/14151465)
- [AdGuard DNS 개인정보처리방침](https://adguard-dns.io/en/privacy.html)
- [Device and Network Abuse (answer/16559646)](https://support.google.com/googleplay/android-developer/answer/16559646)

### 질문별 답 (지시서 6-A)

1. **DNS-only 구조가 VPN 정책에 부합하나?** 허용 카테고리에 "DNS 프라이버시"는 명시되어 있지 않음. 가장 가까운 것은 "Network related tools" 또는 "Device security". DoH(HTTPS)는 암호화 요건을 충족할 가능성이 높음. **승인 여부는 심사 전까지 알 수 없음** (추정과 승인을 구분).
2. **VPN 목적 신고 문구**: §7.3 초안 참고. 핵심은 "로컬 DNS 질의만 TUN으로 받아 DoH로 암호화 전달, 그 외 트래픽은 VPN을 통과하지 않음".
3. **specialUse가 적절한가?** 허용은 되지만 차선책. Play 심사 대상이고 설명·영상 제출 부담이 있음.
4. **systemExempted 사용 가능한가?** 가능 (확인). 권한 `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`가 필요함. 조건을 못 맞추면 `ForegroundServiceTypeNotAllowedException`이 나므로 실기기 검증 필수.
5. **별도 동의 화면이 필요한가?** 필요하다고 판단함. `VpnService.prepare()` 직전에 앱 내 고지 + "동의" 버튼.
6. **Data safety 신고 항목**: §7.2.
7. **개인정보처리방침 내용**: §7.1.
8. **targetSdk 36 필요?** **필수** (확인). 현재 35로는 신규 앱 제출이 거부됨.

---

## 3. 발견한 문제 (심각도별)

등급:
- **P0** 제출 불가 또는 거부가 거의 확실
- **P1** 거부 가능성이 높거나 심각한 결함
- **P2** 품질·안정성 문제
- **P3** 개선 사항

### P0 — 출시 차단

| ID | 문제 | 근거 | 조치 |
|---|---|---|---|
| **B1** | **개인 계정이면 VpnService 앱을 게시하지 못할 가능성이 높음.** 조직 계정 + D-U-N-S가 필요 | P2 (부분 확인) | **사용자 결정 필요.** 조직 등록(D-U-N-S 발급은 무료지만 수주 걸림) 또는 출시 전략 재검토 |
| B2 | targetSdk/compileSdk 35 | P6 (확인) | 36으로 올리고 CI의 `platforms;android-36`, `build-tools;36.x` 설치 |
| B3 | 릴리스 빌드(AAB), 업로드 키 서명, CI 자동화 없음 | 코드 사실 | `bundleRelease` + GitHub Secrets keystore + Play App Signing |
| B4 | 개인정보처리방침이 없음 | VPN 정책 + User Data 정책 (부분 확인) | `docs/privacy.html` 작성, GitHub Pages URL, 앱 내 링크 |
| B5 | `VpnService.prepare()` 전에 고지·동의 화면이 없음 | P3 (부분 확인) | 첫 연결 전 고지 화면 + 동의 상태 저장 |
| B6 | VpnService 신고서, FGS 신고, 스토어 등록정보의 VPN 사용 문서화 미준비 | P1, P5 | §7.3 문안으로 준비 |

### P1 — 거부 위험이 높거나 심각한 결함

| ID | 문제 | 근거 | 조치 안 |
|---|---|---|---|
| H1 | FGS 타입이 `specialUse` | P5 (확인) | `systemExempted` + `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`로 교체. Android 14/15/16 실기기에서 예외가 나는지 검증 |
| H2 | **앱 이름 "SchoolNet"이 "학교 네트워크 필터 우회"로 읽힐 위험** | P10 (부분 확인). 적용 여부는 추론 | **사용자 결정.** 이름 변경 또는 "DNS 프라이버시"로 포지셔닝. 등록정보에 우회·차단 해제 표현 금지 |
| H3 | `applicationId = io.schoolnet.diagnostics`는 **첫 업로드 후 영구 고정** | Play 규칙 (기억, 미확인) | 첫 업로드 전에 이름과 함께 확정 |
| H4 | 런처 아이콘 없음(기본 아이콘). 알림 아이콘이 `stat_sys_download_done`(다운로드 완료 아이콘, 오해 소지) | 코드 사실 | adaptive icon + monochrome 알림 아이콘 + 512px 스토어 아이콘 |
| H5 | SERVFAIL 응답에 질문 섹션이 없음(`QDCOUNT=0`). Android 리졸버는 질의와 응답의 질문을 비교함 → 응답이 무시되고 타임아웃까지 대기할 가능성 | 코드 사실. 리졸버 동작은 **미확인** (bionic `res_queriesmatch` 기억) | 질문 섹션을 복사해 넣기. DNS 알고리즘 변경이므로 **승인 필요** |
| H6 | DoH 요청마다 `conn.disconnect()` → keep-alive가 무효화되어 질의마다 TLS 핸드셰이크 → 지연·배터리 소모 | 코드 사실. 영향은 **미확인** (측정 필요) | 연결 재사용. 측정 후 결정 |
| H7 | UI 상태가 static `running`과 고정 지연(0.6s/1.1s)에 의존. 1.1초 뒤 실패, 프로세스 재시작, 다른 VPN의 권한 탈취(onRevoke)를 실시간으로 반영 못 함 | 코드 사실 | 서비스→UI 상태 브로드캐스트/콜백, `onResume` 재평가, 실패 사유 표시 |
| H8 | **연결 중 Wi-Fi가 끊기면 VPN은 유지되는데 모든 DNS가 실패** → 모바일 데이터에서 인터넷 전체가 마비된 것처럼 보임 | 코드 사실 + 설계 원칙 3 | **사용자 결정.** (a) 현행 유지 + 알림으로 상태 표시 (b) Wi-Fi가 없으면 자동 끊기. 셀룰러 우회는 원칙상 제외 |
| H9 | 상시 VPN(Always-on): 시스템이 보내는 `android.net.VpnService` 인텐트를 무시함(`ACTION_START`가 아니면 즉시 종료) → 상시 VPN이 동작 안 함. lockdown 모드면 네트워크 전체가 차단될 수 있음 | 코드 사실. lockdown 영향은 미확인 | 시스템 시작 인텐트도 처리하거나, 지원하지 않음을 명시 |

### P2 — 안정성·품질

| ID | 문제 | 조치 안 |
|---|---|---|
| M1 | 고정 4-스레드 풀 + 무제한 큐 + 타임아웃 3.5s×2. DNS 폭주 시 적체되고, 오래된 응답이 뒤늦게 반환됨 | 큐 크기 제한 / 오래된 질의 폐기 (승인 필요) |
| M2 | 1200바이트를 넘는 응답은 SERVFAIL. TC 비트 없음. `10.233.0.1:53` TCP는 처리 안 함 | TC 비트 응답 검토. 실사용 영향 측정 |
| M3 | 질의마다 SharedPreferences 쓰기. 여러 스레드에서 원자적이지 않은 카운터 증가(race) | 메모리 카운터 또는 제거. 디버그 status 문자열 정리 |
| M4 | edge-to-edge 강제(35/36). `window.statusBarColor` 호출은 효과 없고 deprecated. inset 처리 없음 | inset 패딩 적용. 실기기 화면 확인 |
| M5 | Android 13+에서 `POST_NOTIFICATIONS`를 요청하지 않음 → FGS 알림이 숨겨질 수 있음 | 고지 화면 다음에 알림 권한 요청 여부 결정 |
| M6 | 문자열이 Kotlin에 하드코딩(한국어만) | `strings.xml` 분리, 영어 추가 검토 |
| M7 | Gradle wrapper 없음 → 빌드 재현성 약함 | wrapper 추가 |
| M8 | 기존 디버그 APK 사용자는 서명이 달라 Play 버전으로 업데이트 불가 | 삭제 후 재설치 안내 |
| M9 | Android "개인 DNS"(DoT, 자동/엄격 모드)와의 상호작용 미검증 | 테스트 항목에 추가 |
| M10 | 다른 VPN과 동시 사용 불가 (Android 구조상 VPN은 하나만) | 고지문과 등록정보에 명시 |

### P3 — 개선

- `setUnderlyingNetworks`를 질의마다 호출(binder 비용). 네트워크 콜백 기반으로 전환 검토.
- 이미 해당 없음으로 확인한 항목:
  - `onBackPressed`를 쓰지 않으므로 predictive back 영향 없음.
  - 네이티브 라이브러리가 없으므로 16KB 페이지 대응 불필요.
- 보안 확인: 서비스가 `BIND_VPN_SERVICE`로 보호되어 다른 앱이 `EXTRA_ENDPOINT`를 주입할 수 없음 (코드 사실).
- R8 축소: 선택 사항. 의존성이 없어 효과가 작음.

---

## 4. 수정 대상 파일과 변경 계획

| 파일 | 변경 | 관련 ID |
|---|---|---|
| `app/build.gradle.kts` | compileSdk/targetSdk 36, release signingConfig(환경변수), versionCode 정책 | B2, B3 |
| `build.gradle.kts`, `gradle/wrapper/*`, `gradlew` | wrapper 추가. AGP 36 호환 확인 | M7 |
| `.github/workflows/android-apk.yml` | SDK 36 설치. debug APK 유지 | B2 |
| `.github/workflows/android-release.yml` (신규) | 태그 push → `bundleRelease` → 서명된 AAB 아티팩트 | B3 |
| `AndroidManifest.xml` | `systemExempted`, 권한 교체, 아이콘, (선택) `POST_NOTIFICATIONS`, 고지 Activity | H1, H4, M5, B5 |
| `MainActivity.kt` | 고지 흐름, 개인정보처리방침 링크, 상태 갱신 구조, inset | B5, B4, H7, M4 |
| `DisclosureActivity.kt` (신규) 또는 MainActivity 내부 화면 | 고지 + 동의 저장 | B5 |
| `SplitDnsVpnService.kt` | 상태 통지, 상시 VPN 인텐트, Wi-Fi 상실 처리(결정에 따라), 카운터 정리, 알림 아이콘 | H7, H8, H9, M3, H4 |
| `DnsPacketCodec.kt` | SERVFAIL에 질문 섹션 추가 (**승인 시에만**) | H5 |
| `res/mipmap-*`, `res/drawable/ic_stat_*`, `res/values/strings.xml` | 아이콘, 문자열 | H4, M6 |
| `docs/privacy.html` (신규) | 개인정보처리방침 | B4 |
| `docs/release/*` | 등록정보 문안, Data safety 답변, 테스트 결과 | B6 |

**보존할 것**: `addAllowedApplication` 미사용, `/32` 단일 라우트, IPv6 허용, 요청마다 Wi-Fi 재확인, 셀룰러 우회 금지, 하드코딩 없음.

---

## 5. 테스트 계획

이 환경에는 실기기와 에뮬레이터가 없음. 아래 항목은 **모두 미실시**. 사용자 기기나 Firebase Test Lab이 필요함.

| # | 항목 | 방법 | 통과 기준 |
|---|---|---|---|
| T1 | Android 10–16 설치·연결 | 실기기 또는 에뮬레이터(API 29–36) | 연결/끊기 정상, FGS 예외 없음 (특히 `systemExempted`) |
| T2 | IPv4 DNS 동작 | 브라우저 + `nslookup`(Termux) | AdGuard 응답 확인 (예: `whoami` 계열 도메인) |
| T3 | IPv6 일반 통신 | IPv6 지원 Wi-Fi에서 test-ipv6 사이트 | IPv6 연결 유지 |
| T4 | Wi-Fi 연결·해제 | 연결 상태에서 Wi-Fi 끄기/켜기 | 결정된 H8 정책대로 동작, UI·알림 일치 |
| T5 | Wi-Fi 간 전환 | SSID A→B | 재연결 후 DNS 정상 (v0.8.1 회귀 확인) |
| T6 | Wi-Fi→모바일 데이터 | Wi-Fi 끄기 | 셀룰러로 DoH가 나가지 않음. 정책대로 동작 |
| T7 | DoH 서버 실패 | 호스트 차단 Wi-Fi 또는 방화벽 | 빠른 실패(타임아웃 장시간 대기 없음), 오류 표시 |
| T8 | DNS 폭주 | 스크립트로 초당 수백 질의 | 크래시·메모리 증가 없음, 지연 상한 |
| T9 | 장시간 연결 | 8시간 이상 | 서비스 유지, 메모리 안정 |
| T10 | 다른 VPN 충돌 | 다른 VPN 앱 연결 | onRevoke → UI "연결 안 됨" 즉시 반영 |
| T11 | 시스템 권한 철회 | 설정 > VPN에서 삭제 | 서비스 정상 종료 |
| T12 | 강제 종료·재실행 | 설정에서 강제 종료, `am kill` | 재실행 시 상태 정확 |
| T13 | 상시 VPN / lockdown | 설정 > VPN > 상시 사용 | H9 결정대로 동작, 네트워크 완전 차단 없음 |
| T14 | 개인 DNS 자동/엄격 | 설정 > 개인 DNS | 동작 기록 |
| T15 | 배터리·발열 | 1시간 사용 후 배터리 통계 | 수치 기록(H6 전후 비교) |
| T16 | edge-to-edge 화면 | API 35/36, 제스처·3버튼 내비 | 텍스트·버튼 가림 없음 |
| T17 | 릴리스 AAB | `bundletool`로 APK 생성·설치 | 서명된 빌드 정상 동작 |

자동 테스트: `DnsPacketCodec` JVM 단위 테스트(파싱, 체크섬, SERVFAIL 형식)는 CI에서 실행 가능. 추가 제안.

---

## 6. 단계별 출시 로드맵

| 단계 | 내용 | 수행 주체 |
|---|---|---|
| **1. 결정** | B1 계정, H2/H3 이름·ID, H8 Wi-Fi 상실, H5/H6/M1 DNS 수정 승인 | 사용자 |
| 2. 빌드 기반 | target 36, wrapper, 릴리스 서명, AAB 워크플로 | Claude |
| 3. 정책 대응 코드 | 고지 화면, 개인정보처리방침 링크, `systemExempted`, 아이콘, 알림 | Claude |
| 4. 안정성 | UI 상태, 상시 VPN 처리, (승인 시) DNS 수정, 단위 테스트 | Claude |
| 5. 문서 | 개인정보처리방침, 등록정보, Data safety, VPN·FGS 신고 문안 | Claude 초안 → 사용자 검토 |
| 6. 실기기 테스트 | §5 매트릭스 | 사용자 (Claude가 체크리스트·스크립트 제공) |
| 7. Play Console | 계정 등록, 업로드 키, 내부 테스트 → 비공개 테스트(개인 계정이면 12명/14일) → 프로덕션 신청 | 사용자 |

---

## 7. 문서 초안 (요지)

### 7.1 개인정보처리방침에 반드시 넣을 내용

- 앱은 계정, 광고, 분석이 없고 개인정보를 서버에 저장하지 않음.
- 연결 중 기기의 DNS 질의(조회한 도메인 이름)를 HTTPS로 암호화해 **AdGuard DNS**(제3자)로 전송. AdGuard의 처리 방식과 정책 링크.
- 일반 인터넷 트래픽은 VPN을 거치지 않고 Wi-Fi로 직접 전송됨.
- 기기 안에는 연결 상태와 최근 오류 문구만 저장(로컬 전용).
- 문의처(이메일). 시행일.

### 7.2 Data safety 답변 초안 (보수적)

| 항목 | 답변 |
|---|---|
| 데이터 유형 | 웹 탐색 → 웹 탐색 기록 |
| 수집 | 예 (기기 밖으로 전송됨) |
| 공유 | 아니오로 판단할 근거 있음: 사용자가 연결을 시작하는 행동 + 앱 내 고지. **최종 판단은 사용자 몫** |
| 일시적 처리 | 예 (앱 개발자는 저장하지 않음) |
| 필수 여부 | 필수 (앱 기능) |
| 전송 중 암호화 | 예 |
| 삭제 요청 | 해당 없음 (개발자 보관 데이터 없음) |

### 7.3 VpnService 신고 / 등록정보 문안 초안

> SchoolNet uses Android's VpnService only to receive the device's DNS queries on a local virtual interface (a single /32 route to a local DNS address). Each query is encrypted with DNS-over-HTTPS and sent to a public DNS resolver. No other traffic enters the VPN; apps' web, game and other traffic go directly over Wi-Fi. The app has no accounts, ads or analytics and does not store browsing data.

- 카테고리 후보: "Network related tools" (추천) 또는 "Device security". VPN 핵심 기능 여부: "예"로 할지 "아니오"로 할지는 심사 리스크가 다름 → 사용자와 결정.

---

## 8. 사용자 결정이 필요한 항목

1. **Play 개발자 계정 유형**: 개인인가 조직인가? D-U-N-S가 있는가? (B1, 출시 가능성 자체를 좌우)
2. **앱 이름 / applicationId**: "SchoolNet" 유지 vs 변경? `io.schoolnet.diagnostics` 유지 vs 변경? (H2, H3)
3. **Wi-Fi가 끊겼을 때 동작**: 유지+알림 vs 자동 끊기 (H8)
4. **DNS 처리 코드 수정 승인 범위**: SERVFAIL 질문 섹션(H5), 연결 재사용(H6), 큐 제한(M1)
5. (선택) 정책 원문 확인을 위해 이 세션 네트워크에 `support.google.com`, `adguard-dns.io` 허용 여부

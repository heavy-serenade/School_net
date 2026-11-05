# SchoolNet

Android 네트워크 연결 진단 및 경로 비교 도구입니다.

이 저장소는 Kotlin 기반 Android 앱이며 GitHub Actions에서 디버그 APK를 빌드합니다.

## 기능

- 시스템 DNS 조회: 독립적인 ON/OFF 토글
- DoH(암호화 DNS) 조회 비교: 독립적인 ON/OFF 토글
- 직접 HTTPS 연결 검사: 독립적인 ON/OFF 토글
- 사용자 지정 HTTP CONNECT 프록시 HTTPS 검사: 독립적인 ON/OFF 토글 및 프록시 호스트/포트 입력
- 각 설정은 기기에 저장됩니다.

> **범위:** 이 버전의 토글은 앱 내부의 연결 **검사 방식**을 제어합니다. 다른 앱의 네트워크 통신을 가로채거나 학교 제한을 우회하는 범용 VPN은 아닙니다. 학교 정책과 허용 범위에서만 테스트하세요.

## APK 빌드

GitHub → Actions → **Build Android APK** → **Run workflow** 또는 main에 푸시. 성공하면 **SchoolNet-debug-apk** artifact에서 APK를 받습니다.

## v0.3 게임 네트워크 진단

게임 로그인 실패가 학교 Wi-Fi에서만 발생할 때, *로그인 서버를 직접 감청하지 않고* 공통 네트워크 문제를 비교 진단합니다.

- 네트워크 검증 여부, 캡티브 포털, 실제 DNS 및 Android Private DNS 상태
- HTTPS 301/302 리디렉션 경로(최대 4회 요청, HTTPS 목적지만)
- 대상 도메인 TCP/443 소켓 연결
- 공개 STUN 서버 `stun.l.google.com:19302`의 UDP 응답 확인
- Google DoH와 Cloudflare DoH 비교
- 학교 Wi-Fi 및 모바일 데이터별 최근 결과 저장 및 비교 (저장된 결과는 기기 안에만 유지)
- 결과 복사, 설정별 독립 ON/OFF

**주의:** STUN UDP 테스트는 게임 서버나 게임 포트에 관한 검사가 아닙니다. TCP/HTTPS 성공이 게임 로그인 성공을 뜻하지 않으며, 타 앱의 연결을 관찰하거나 차단을 우회하지 않습니다. 학교 정책에 따른 허용된 테스트와 네트워크 관리자 문의에 활용하세요.

### 권장 테스트

1. VPN을 끄고 학교 Wi-Fi에서 동일한 도메인을 테스트합니다.
2. Wi-Fi를 끄고 모바일 데이터에서 같은 도메인과 동일 토글로 테스트합니다.
3. **Wi-Fi / 모바일 데이터 결과 비교**로 차이점을 확인하고 복사해 공유할 수 있습니다.

## v0.4 DNS 차단 정밀 진단

- 기본값: `game.brawlstarsgame.com`, `github.com` 대조군 바로 선택 가능
- 시스템 DNS를 활성 네트워크별로 조회하여 루프백(`127.0.0.0/8`, `::1`) 및 무효 IP(`0.0.0.0`, `::`) 탐지
- Google DoH, Cloudflare DoH, `github.com` 대조군을 **각각 켜고 끄기 가능**
- 도메인별 Wi-Fi / 모바일 데이터 기록을 기기에만 저장하고 자동 판정
- Wi-Fi에서 루프백 응답, 모바일 데이터에서 공인 IP가 나오면 **강한 DNS 필터링 정황** 표시
- VPN 연결이나 측정 도중 네트워크가 변경되면 기록 저장을 거부해 비교 오류 방지
- v0.3 기능 유지, 진단 결과 복사 가능

### 사용 순서
1. 앱에서 **DNS 차단 정밀 진단** 선택
2. VPN을 끈 학교 Wi-Fi에서 `game.brawlstarsgame.com` 측정
3. Wi-Fi를 끄고 모바일 데이터에서 동일 도메인 측정
4. **같은 도메인 Wi-Fi / 데이터 비교** 누르기

> DoH 비교는 휴대폰이나 게임의 DNS를 변경하지 않습니다. 학교 정책에 의한 DNS 차단 여부를 판단하기 위한 *진단용* 기능입니다. 이 앱은 다른 앱의 네트워크 접속을 우회하거나 변경하지 않습니다.

## v0.5 브롤스타즈 모바일 데이터 실행 모드

- 버튼을 눌러 **시스템 인터넷 설정 패널**을 엽니다. Android 10 이상은 인터넷 패널을 사용하고, 하위 버전은 Wi-Fi 설정으로 이동합니다.
- 사용자가 직접 Wi-Fi를 끄고 모바일 데이터를 켤 수 있습니다. 앱은 네트워크 설정을 강제로 변경하지 않습니다.
- 시스템의 기본 인터넷 연결이 실제 **검증된 모바일 데이터**인지 확인한 뒤에만 **브롤스타즈 실행**을 활성화합니다.
- 브롤스타즈 공식 Android 패키지 `com.supercell.brawlstars`만 실행합니다.
- 게임 외 앱에 대한 VPN, DNS 변조, 트래픽 중계 기능은 없습니다.
- 모바일 데이터 요금이 발생할 수 있습니다.

> 이 기능은 학교 Wi-Fi 필터링을 우회하는 앱이 아닙니다. 학교의 접속 제한을 변경하지 않고, 사용자의 모바일 데이터에서 게임을 실행하도록 돕는 연결 전환 기능입니다.

## v0.6 브롤스타즈 DNS-only split tunnel (실험 버전)

이 버전은 이전 v0.5의 모바일 데이터 전환과 다르게 **학교 Wi-Fi를 유지하면서 브롤스타즈의 DNS 요청만 로컬 TUN으로 분리**하는 실제 VPNService 기반 동작을 구현합니다.

### 기술
- 사용자 VPN 권한을 요청한 뒤 Android `VpnService`의 `Builder.addAllowedApplication("com.supercell.brawlstars")` 로 브롤스타즈만 포함
- TUN IP `10.233.0.2/32`, DNS 대상 `10.233.0.1`, 추가 경로 **`10.233.0.1/32`만** 설정
- 로컬 TUN에서 IPv4 UDP/53 DNS 패킷 수신, RFC 8484 `application/dns-message` POST로 DNS 조회, DNS 응답을 로컬 UDP 패킷으로 반환
- DoH 트래픽은 명시적으로 **Wi-Fi Network.openConnection**으로 전송하므로 모바일 데이터를 사용하지 않음
- 일반 게임 IP 트래픽은 VPN에 전체 라우트가 없으므로 원래 Wi-Fi 네트워크로 직접 전송되도록 설계
- 앱에서 DNS 우회 시작/중지, 원격 DNS Wi-Fi 도달성 검사, 브롤스타즈 실행
- 사용할 서버는 AdGuard Unfiltered (기본), Quad9 또는 사용자 지정 HTTPS DNS endpoint 중 선택

### 사용
1. Wi-Fi 연결 유지. 다른 VPN과 PCAPdroid 종료.
2. 메인 메뉴에서 **브롤스타즈 Wi-Fi DNS 분리 · v0.6**
3. 우선 **Wi-Fi에서 서버 연결 검사**를 사용하여 DoH 서버의 응답을 확인
4. 응답이 성공하면 **DNS 분리 시작** -> Android VPN 권한 승인
5. 브롤스타즈를 실행해 로그인되는지 확인
6. 실패하면 돌아와 DNS 요청/오류 수치를 확인하고 **DNS 분리 중지**.

### 중요한 제한
- 현재 **실험 버전**이며 Android 기기/게임의 DNS 구현에 따라 게임 조회를 성공적으로 가로채는지 실기기 검증이 필요합니다.
- Wi-Fi에서 DoH 서버가 차단되면 이 기능도 작동하지 않습니다. 기존 Google 및 Cloudflare DoH는 실패했으므로 AdGuard 및 Quad9의 연결 테스트가 필요합니다.
- 게임의 서버 IP, TLS/SNI, 포트 또는 UDP가 따로 차단돼 있다면 DNS만 바꿔도 로그인되지 않습니다.
- DoH는 선택한 외부 사업자에게 게임의 DNS 질의를 전달합니다. 신뢰하는 서버만 사용하세요.
- 이 DNS 전용 모드는 일반 VPN/프록시 서비스나 사용자 소유 중계 서버를 제공하지 않습니다.
- UDP/53 IPv4 패킷만 구현합니다. DNS-over-TCP, 앱 자체 DoH, IPv6 전용 DNS 및 비표준 DNS 경로는 미지원입니다.
- 학교 네트워크 사용 지침을 확인하고 허용된 네트워크에서만 테스트하세요.

## v0.6.1 TUN 입력 즉시 종료 버그 수정
- Android `VpnService.Builder`는 기본적으로 TUN FD를 **non-blocking**으로 생성함.
- 종전 구현은 `read() == 0`을 종료로 해석하고 서비스 자체를 중단함 (`TUN read() 종료: 반환값=0, active=true`).
- `setBlocking(true)`로 DNS 패킷 수신을 대기하고, 혹시 `read() == 0`이 오면 짧게 대기 후 재시도하도록 보완.
- `read() < 0`만 EOF로 취급, 읽기 예외 및 권한 철회는 별도로 기록.
- IPv4 DNS만 VPN에 넣고 일반 게임 IPv6 연결이 차단되지 않도록 `allowFamily(AF_INET6)` 설정.
- **빌드 성공은 실기기에서의 로그인 성공을 보증하지 않음.** Wi-Fi에서 AdGuard DNS가 응답하는지 확인하고, VPN 상태 및 DNS 요청 횟수를 다시 검사.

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

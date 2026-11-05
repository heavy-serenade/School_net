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

# SchoolNet

모든 앱에 적용되는 **DNS-only split tunnel** Android 앱.

## 화면
- **연결**: Wi-Fi에서 DNS 전용 VPN 연결
- **끊기**: DNS 전용 VPN 연결 해제
- 현재 상태: 연결됨 / 연결 안 됨

최초 연결 시 Android VPN 권한을 요청할 수 있습니다. 화면은 연결/끊기 버튼만 제공하며 내부 DNS 설정을 노출하지 않습니다.

## 동작 원리
- 기존 앱 전용 `addAllowedApplication` 제한을 제거해 Android VPN이 **모든 앱**에 적용되도록 변경했습니다.
- 로컬 DNS 서버 `10.233.0.1`과 해당 주소의 IPv4 `/32` 라우트만 TUN으로 전송합니다.
- 시스템 DNS 질의를 Wi-Fi로 도달 가능한 암호화 DNS(DoH) 서버에 전달하고, 응답을 앱에 반환합니다.
- 일반적인 IP 패킷(TCP, UDP 게임 데이터 등)은 TUN으로 라우팅하지 않고 원래 Wi-Fi 연결을 사용합니다.
- IPv6 일반 통신은 차단되지 않도록 허용합니다.
- 앱이나 사이트 이름을 하드코딩해 검사하거나 선택하지 않습니다.

## 범위 및 한계
- **범용 DNS 처리**이지 **모든 종류의 차단을 뚫는 범용 VPN**이 아닙니다.
- 네트워크의 IP 차단, 포트 차단, TLS/SNI 필터링, 방화벽 정책은 해결하지 못합니다.
- 일부 앱은 자체 DNS/DoH, DNS 캐시 또는 별도 네트워크 바인딩을 사용하므로 시스템 DNS 분리가 적용되지 않을 수 있습니다.
- DNS 서버에 접근할 수 없으면 모든 앱의 DNS 조회가 실패할 수 있습니다. 그때는 SchoolNet에서 **끊기**를 선택하세요.
- 기존 앱 식별자와 서명 방식을 유지합니다.

## APK 다운로드
GitHub → Actions → 최신 성공한 **Build Android APK** → **SchoolNet-debug-apk** 아티팩트.

## v0.8.1 Wi-Fi 전환 대응
- Wi-Fi가 변경될 때 이전 Android `Network` 객체를 재사용하던 문제를 수정했습니다.
- DNS 요청마다 현재 Wi-Fi `Network`를 확인하고 DoH 연결을 해당 Wi-Fi로 명시적으로 보냅니다.
- `setUnderlyingNetworks`를 갱신해 VPN이 현재 Wi-Fi를 하위 네트워크로 사용하도록 명시합니다.
- Wi-Fi 연결이 사라지면 모바일 데이터로 자동 우회하지 않고 DNS 요청에 실패 응답합니다.
- Wi-Fi별 방화벽이나 DNS 정책 차이는 여전히 존재할 수 있으며, 네트워크 자체가 DoH 서버를 차단하면 처리되지 않습니다.

## iPhone (iOS)
앱 없이 **DNS 설정 프로파일**로 동일한 DoH를 적용합니다. Wi-Fi에서만 켜지고 모바일 데이터에서는 꺼집니다.
1. iPhone **Safari**로 `https://heavy-serenade.github.io/School_net/` 열기 → **프로파일 다운로드** → 허용
2. 설정 → 일반 → VPN 및 기기 관리 → **SchoolNet DNS** → 설치
3. 끄기: 설정 → 일반 → VPN 및 기기 관리 → DNS → 없음. 삭제: 프로파일 제거.

파일: `docs/SchoolNet-DNS.mobileconfig`. 연결/끊기 버튼 앱은 없음(iOS 앱은 유료 Apple Developer 계정 필요).

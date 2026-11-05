# SchoolNet

Android용 단일 버튼 연결 앱.

## 화면
- **연결**: Wi-Fi에서 기본 DNS 분리 연결 시작
- **끊기**: 연결 종료
- 상태: 연결됨 / 연결 안 됨

앱은 Android VPN 접근 권한을 처음 연결할 때 요청합니다. 연결 중에는 Android 알림 영역에 SchoolNet 연결 알림이 표시됩니다.

기존에 확인된 DNS 연결 기능과 앱별 라우팅 방식은 유지합니다. DNS 서버는 내부 기본값으로 지정되며 사용자 인터페이스에는 노출하지 않습니다. Wi-Fi 연결이 필요합니다.

## 빌드
GitHub → Actions → **Build Android APK** → 최신 성공 run → **SchoolNet-debug-apk** 아티팩트.

외부 DNS 연결 또는 목적지 접근이 네트워크 정책에 따라 실패할 수 있으며, 이 버전은 일반적인 전체 트래픽 VPN이 아닙니다.

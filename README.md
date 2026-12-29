# ResQLink 서버

Spring Boot 4 · Java 21 · PostgreSQL · MQTT. 통신 규격은 [docs/contract.md](docs/contract.md)에 있다.

```
./gradlew test          # 테스트
./gradlew bootTestRun   # PC에서 실행. DB와 브로커를 따로 설치하지 않아도 된다 (HTTP 8091, MQTT 1883)
./gradlew fakeDevice --console=plain --args="RQ-0001"   # 가짜 장치. alarm, press, timeout, battery 입력
```

운영 실행에 필요한 환경 변수: `RESQLINK_DB_URL`, `RESQLINK_DB_USER`, `RESQLINK_DB_PASSWORD`, `RESQLINK_JWT_SECRET`(32자 이상),
`RESQLINK_MQTT_HOST`, `RESQLINK_MQTT_PORT`, `RESQLINK_MQTT_USER`, `RESQLINK_MQTT_PASSWORD`

전화와 문자는 기본으로 로그만 남긴다. 실제로 보내려면 `RESQLINK_NOTIFY_MODE=solapi`와 `RESQLINK_SOLAPI_KEY`, `RESQLINK_SOLAPI_SECRET`,
`RESQLINK_SOLAPI_FROM`(SOLAPI에 등록한 발신번호)을 설정한다. 요금이 든다.

119에는 실제로 신고하지 않고 모의 기록만 남긴다.

## 배포

```
bash deploy/push.sh <SSH 이름>
```

시험과 빌드가 통과해야 올라가고, 새 버전이 켜지지 않으면 이전 버전으로 되돌린다. 종료 코드가 0일 때만 배포된 것이다.
DB 구조는 되돌리지 않으므로, 이미 배포한 `V*.sql`은 고치지 말고 새 파일을 추가한다.

- 서버 프로그램은 서버 안에서만 열린다(HTTP 8091, MQTT 1883). 비밀번호와 키는 서버의 `/etc/resqlink/server.env`에만 있다.
- 앱은 Cloudflare 터널(`https://resqlink.ye-jun.kr`)로 접속한다. 터널은 `deploy/tunnel/`로 처음 한 번만 만든다.
- 장치는 Tailscale Funnel(포트 10000, MQTT 3.1.1, TLS 1.2 이상, SNI 필요)로 접속한다. Cloudflare 터널은 MQTT를 그대로 통과시키지 못한다.
- 장치를 추가할 때는 서버에서 `sudo /opt/resqlink/add-device.sh RQ-0001`로 펌웨어에 넣을 MQTT 비밀번호와 등록 코드를 만든다.
- 이 저장소는 공개다. 비밀값, 서버의 내부 주소, SSH 정보는 넣지 않는다.

장치 접속을 열고 닫기(서버에서). 같은 서버의 다른 서비스 설정까지 지우는 `tailscale serve reset`은 쓰지 않는다.

```
sudo tailscale funnel --bg --tls-terminated-tcp=10000 tcp://127.0.0.1:1883
# 닫을 때는 테일넷 전용으로 바꾼 뒤 꺼야 공개 허용 표시까지 지워진다
sudo tailscale serve --bg --tls-terminated-tcp=10000 tcp://127.0.0.1:1883
sudo tailscale serve --tls-terminated-tcp=10000 off
```

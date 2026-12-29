# ResQLink 서버

Spring Boot 4 · Java 21 · PostgreSQL · MQTT. 통신 규격은 [docs/contract.md](docs/contract.md)에 있다.

```
./gradlew test          # 테스트
./gradlew bootTestRun   # PC에서 실행. DB와 브로커를 따로 설치하지 않아도 된다 (HTTP 8091, MQTT 1883)
```

운영 실행에 필요한 환경 변수: `RESQLINK_DB_URL`, `RESQLINK_DB_USER`, `RESQLINK_DB_PASSWORD`, `RESQLINK_JWT_SECRET`(32자 이상),
`RESQLINK_MQTT_HOST`, `RESQLINK_MQTT_PORT`, `RESQLINK_MQTT_USER`, `RESQLINK_MQTT_PASSWORD`

119에는 실제로 신고하지 않고 모의 기록만 남긴다.

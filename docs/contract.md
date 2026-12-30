# ResQLink 통신 규격

앱, 서버, 펌웨어가 함께 지키는 규격이다. Notion API 명세서를 바탕으로 하고, 달라진 곳은 **[변경]**, 새로 넣은 곳은 **[추가]**로 표시한다.

- 시각은 모두 오프셋을 포함한 ISO 8601 문자열이다. 예: `2026-12-22T00:52:00+09:00`
- 모르는 필드는 무시한다.

## 1. 앱 ↔ 서버 (HTTPS)

`POST /api/users`, `POST /api/auth/login`을 뺀 모든 요청에 `Authorization: Bearer <accessToken>`이 필요하다. **[추가]**

성공 응답은 `{"success": true, "message": "...", ...}`, 실패 응답은 아래 형식이다.

```json
{"success": false, "error": {"code": "INVALID_REQUEST", "message": "사용자에게 보여줄 문장"}}
```

| 상태 | code | 뜻 |
|---|---|---|
| 400 | `INVALID_REQUEST` | 입력값 오류 |
| 401 | `UNAUTHORIZED` | 토큰이 없거나 만료됨 |
| 401 | `INVALID_CREDENTIALS` | 전화번호나 비밀번호가 다름 |
| 403 | `FORBIDDEN` | 남의 정보에 접근 |
| 403 | `INVALID_PAIRING_CODE` | 장치 등록 코드가 다름 |
| 413 | `INVALID_REQUEST` | 요청이 16KB보다 크거나 길이가 없음 |
| 404 | `USER_NOT_FOUND`, `DEVICE_NOT_FOUND` | 대상 없음 |
| 409 | `USER_ALREADY_EXISTS`, `DEVICE_ALREADY_LINKED` | 이미 있음 |
| 429 | `TOO_MANY_ATTEMPTS` | 같은 번호로 5번 틀림(5분), 또는 한 곳에서 가입·로그인을 10분에 30번 넘게 요청 |
| 500 | `INTERNAL_SERVER_ERROR` | 서버 오류 |

### 사용자

`POST /api/users` → 201. `password`(8~64자)와 응답의 `accessToken`은 **[추가]**.

```json
{"name": "홍길동", "age": 75, "phoneNumber": "010-0000-0000", "password": "********",
 "address": "대전광역시 유성구 OO로 10",
 "guardians": [{"name": "김철수", "phoneNumber": "010-0000-0001", "relationship": "자녀"}]}
```
```json
{"success": true, "message": "...", "userId": "USER-001", "accessToken": "..."}
```

- 본인 `phoneNumber`는 휴대전화만, 보호자는 유선번호도 된다
- `age` 0~130, `guardians` 1~5명, 이름과 관계는 30자, 주소는 200자까지
- 전화번호는 하이픈이 있어도 없어도 되고, 응답은 항상 하이픈을 넣는다

`POST /api/auth/login` **[추가]** 요청 `{"phoneNumber", "password"}` → 200 `{"success", "message", "userId", "accessToken"}`

`GET /api/users/{userId}` → 200. `data`에 `userId, name, age, phoneNumber, address, guardians`.

`PATCH /api/users/{userId}` → 200. 보낸 필드만 바꾼다. `guardians`를 보내면 목록 전체를 바꾼다. `phoneNumber`와 `password`는 바꿀 수 없다.

### 장치

`POST /api/devices` **[추가]** 요청 `{"deviceId": "RQ-0001", "name": "침실", "pairingCode": "..."}` → 201 `{"success", "message", "data": Device}`. 이미 내 장치면 이름만 바꾸고 200, 남의 장치면 409. 등록 코드가 다르면 403. 코드는 앱이 BLE `pairing.get`으로 장치에서 읽는다.

`GET /api/devices` **[추가]** → 200 `{"success", "message", "data": [Device]}`

`DELETE /api/devices/{deviceId}` **[추가]** → 200. 연결만 끊고 기록은 남긴다.

```json
{"deviceId": "RQ-0001", "name": "침실", "connected": true, "lastSeenAt": "2026-12-22T01:00:00+09:00"}
```

`lastSeenAt`은 통신한 적이 없으면 `null`. 앱은 상태를 `connected`로만 보여준다.

`GET /api/devices/{deviceId}/event?before={eventId}&limit={1~100, 기본 50}` → 200. 최신순. 페이지 인자는 **[추가]**.

```json
{"success": true, "message": "...",
 "data": [{"eventId": "EVENT-002", "eventType": "NO_RESPONSE", "occurredAt": "2026-12-22T00:52:20+09:00"}]}
```

| eventType | 뜻 |
|---|---|
| `ALARM_DETECTED` | 화재 경보음 인식 |
| `FALSE_ALARM_RESPONSE` | 사용자가 버튼을 누름 |
| `NO_RESPONSE` | 사용자 미응답 |
| `GUARDIAN_NOTIFIED` **[추가]** | 보호자에게 전화나 문자를 보냄 |
| `GUARDIAN_NOTIFY_FAILED` **[추가]** | 모든 연락이 실패함(부재 포함) |
| `GUARDIAN_CONFIRMED` **[추가]** | 보호자가 전화에서 1번을 눌러 확인함. 아무도 누르지 않으면 1분 뒤 다시 걸며, 보호자마다 모두 세 번까지 건다 |
| `EMERGENCY_REPORT_SIMULATED` **[추가]** | 119 신고 모의 기록(실제 신고 아님) |
| `DEVICE_ERROR` | 장치 오류 |
| `COMMUNICATION_ERROR` | 통신 끊김 |
| `LOW_BATTERY` | 배터리 부족 |

앱은 모르는 eventType이 와도 멈추지 않아야 한다.

## 2. 장치 ↔ 서버 (MQTT)

장치 펌웨어에는 서버가 발급한 값 세 개(`deviceId`, MQTT 비밀번호, `pairingCode`)를 넣는다. `pairingCode`는 장치를 직접 만질 수 있는 사람만 등록하게 하는 값이므로 광고나 `device.info`에 넣지 않는다. **[추가]**

장치마다 계정이 따로 있고 사용자 이름은 `deviceId`다. 자기 토픽에만 접근할 수 있다. `deviceId`는 영문, 숫자, `-`, `_`로 1~64자.

**[추가]** 장치는 아래 표의 자기 토픽에 쓰기만 하고 `ack`는 읽기만 한다. 서버는 반대다. 표에 없는 토픽은 브로커가 막는다.

| 토픽 | QoS | Retain | 내용 |
|---|---|---|---|
| `alarm/{deviceId}/detected` | 1 | X | `messageId, alarmId, detectedAt` |
| `alarm/{deviceId}/response` | 1 | X | `messageId, alarmId, pressCount, respondedAt` |
| `alarm/{deviceId}/timeout` | 1 | X | `messageId, alarmId, pressCount, timeoutAt` |
| `alarm/{deviceId}/{위 셋}/ack` | 1 | X | 서버 → 장치 |
| `device/{deviceId}/status` | 1 | O | `microphone, speaker, led, button`(0 오류, 1 정상, 2 확인 불가), `checkedAt` |
| `device/{deviceId}/battery` | 1 | O | `batteryLevel, powerSource, isCharging, checkedAt` |
| `device/{deviceId}/heartbeat` | 0 | X | `sentAt` |
| `device/{deviceId}/availability` | 1 | O | `{"status": 1}` 또는 `{"status": 0}` |

- **[변경]** LWT: 토픽 `device/{deviceId}/availability`(기존 `devices/` 아님), 값 `{"status":0}`(기존 `"OFFLINE"` 아님), QoS 1, Retain O
- **[추가]** heartbeat는 60초마다 보낸다. 서버는 3분 동안 소식이 없으면 끊긴 것으로 본다
- **[추가]** `alarmId`와 `messageId`는 **재부팅한 뒤에도 겹치면 안 된다**. 같은 메시지를 다시 보낼 때만 같은 값을 쓴다
- ack가 5초 안에 안 오거나 `INTERNAL_SERVER_ERROR`로 실패하면 같은 메시지를 다시 보낸다. `INVALID_PAYLOAD`와 `ALARM_NOT_FOUND`는 다시 보내도 같으므로 재전송하지 않는다

### 경보 처리

1. `detected`를 받으면 서버도 25초(응답 20초 + 통신 여유 5초)를 잰다. **[추가]**
2. 버튼 1회는 장치의 경보음만 끈다. 2회가 되면 연락을 취소한다.
3. 취소 없이 `timeout`이 오거나 25초가 지나면 보호자 전원에게 전화와 문자를 보내고 119 모의 신고를 기록한다.
4. `detected`가 유실된 채 `timeout`만 와도 경보로 처리해 연락한다. **[추가]**

## 3. 앱 ↔ 장치 (BLE) [변경]

BLE 모듈(BoT-nLE521D)은 UART 중계기라서 특성을 새로 만들거나 Read를 쓸 수 없다. 한 줄에 JSON 하나를 보내고 `\n`으로 끝낸다.

- 서비스 `0000FFF0-0000-1000-8000-00805F9B34FB`
- 앱 → 장치: `0000FFF2-...` (Write)
- 장치 → 앱: `0000FFF1-...` (Notify)
- 한 줄이 여러 패킷으로 나뉘어 올 수 있으므로 `\n`이 올 때까지 모은다. 앱은 20바이트씩 나눠 쓴다. 한 줄은 최대 512바이트
- 광고 이름은 `RQ`로 시작한다. 모듈 제한으로 최대 8자. 예: `RQ-0001`
- 장치 버튼을 3초 누르면 5분 동안 설정 모드가 된다. `device.info`와 `output.get`을 뺀 요청은 설정 모드에서만 받는다

요청에는 앱이 정한 정수 `id`가 있고 응답이 같은 `id`를 돌려준다. 5초 안에 응답이 없으면 실패로 본다.

| 요청 | 응답에 더해지는 필드 |
|---|---|
| `{"id":1,"type":"device.info"}` | `deviceId, firmware, alarmRegistered` |
| `{"id":2,"type":"output.get"}` | `frequency, volume` |
| `{"id":3,"type":"output.set","frequency":520,"volume":80}` | 없음 |
| `{"id":4,"type":"output.preview","frequency":520,"volume":35}` | 없음. 2초 동안 소리를 내고 저장하지 않는다 |
| `{"id":5,"type":"output.stop"}` | 없음 |
| `{"id":6,"type":"alarm.register"}` | 없음. 듣기 시작했다는 뜻 |
| `{"id":7,"type":"alarm.cancel"}` | 없음 |
| `{"id":8,"type":"pairing.get"}` | `pairingCode`. **설정 모드에서만** 답한다 |

```json
{"id":3,"type":"output.set","success":true}
{"id":3,"type":"output.set","success":false,"code":"SETUP_MODE_REQUIRED"}
```

등록이 끝나면 `id` 없이 결과를 보낸다. 앱은 60초까지 기다린다.

```json
{"type":"alarm.registered","success":true}
{"type":"alarm.registered","success":false,"code":"NOT_ENOUGH_AUDIO"}
```

- 오류 코드: `SETUP_MODE_REQUIRED`, `INVALID_VALUE`, `STORAGE_ERROR`, `BUSY`, `NOT_ENOUGH_AUDIO`, `UNKNOWN_TYPE`
- `frequency`는 300~3000. 경보음과 미리 듣기는 같은 파형을 쓰며 **사각파**로 낸다. 수면 연구에서 효과가 확인된 것은 520Hz 사각파이고, 비슷한 높이의 순음은 더 커야 깼다. `volume`은 `output.preview`에서 10~100(청력 검사용 작은 소리), `output.set`에서 50~100(경보가 너무 작아지지 않게)
- 실패하면 기존 설정을 유지한다. 실제 경보 중에는 `BUSY`로 거절한다

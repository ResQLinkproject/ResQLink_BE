package com.resqlink.server.mqtt;

import com.resqlink.server.alarm.AlarmService;
import com.resqlink.server.device.DeviceService;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 장치가 보낸 MQTT 메시지를 해석한다. */
@Component
public class DeviceMessageHandler {

	private static final Logger log = LoggerFactory.getLogger(DeviceMessageHandler.class);
	private static final int MAX_BYTES = 4096;

	private final AlarmService alarms;
	private final DeviceService devices;
	private final JsonMapper json;
	private final Clock clock;

	DeviceMessageHandler(AlarmService alarms, DeviceService devices, JsonMapper json, Clock clock) {
		this.alarms = alarms;
		this.devices = devices;
		this.json = json;
		this.clock = clock;
	}

	private static class BadPayload extends RuntimeException {
	}

	/** @return ack 토픽으로 보낼 본문. ack가 없는 메시지면 빈 값. */
	public Optional<byte[]> handle(String topic, byte[] payload, boolean retained) {
		String[] parts = topic.split("/");
		if (parts.length != 3 || !DeviceService.isValidId(parts[1])) return Optional.empty();
		String deviceId = parts[1];
		if (parts[0].equals("alarm")) return Optional.of(alarm(deviceId, parts[2], payload));
		try {
			state(deviceId, parts[2], payload, retained);
		}
		catch (BadPayload e) {
			log.warn("형식이 잘못된 메시지: {}", topic);
		}
		catch (RuntimeException e) {
			log.error("장치 상태 처리 실패: {}", topic, e);
		}
		return Optional.empty();
	}

	private byte[] alarm(String deviceId, String kind, byte[] payload) {
		String messageId = null;
		try {
			JsonNode body = parse(payload);
			messageId = text(body, "messageId");
			String alarmId = text(body, "alarmId");
			Integer pressCount = null;
			boolean found = true;
			switch (kind) {
				case "detected" -> alarms.detected(deviceId, alarmId, time(body, "detectedAt"));
				case "response" -> {
					pressCount = alarms.response(deviceId, alarmId, count(body), time(body, "respondedAt")).orElse(null);
					found = pressCount != null;
				}
				case "timeout" -> alarms.timeout(deviceId, alarmId, count(body), time(body, "timeoutAt"));
				default -> throw new BadPayload();
			}
			if (!found) return failure(messageId, "ALARM_NOT_FOUND", "해당 경보 정보를 찾을 수 없습니다.");
			var ack = new LinkedHashMap<String, Object>();
			ack.put("messageId", messageId);
			ack.put("success", true);
			if (pressCount != null) ack.put("pressCount", pressCount);
			return json.writeValueAsBytes(ack);
		}
		catch (BadPayload e) {
			log.error("형식이 잘못된 경보 메시지: {} {}", deviceId, kind);
			return failure(messageId, "INVALID_PAYLOAD", "메시지 형식이 올바르지 않습니다.");
		}
		catch (RuntimeException e) {
			log.error("경보 메시지 처리 실패: {} {}", deviceId, kind, e);
			return failure(messageId, "INTERNAL_SERVER_ERROR", "경보 정보를 처리하지 못했습니다.");
		}
		finally {
			markSeen(deviceId);
		}
	}

	private void markSeen(String deviceId) {
		try {
			devices.seen(deviceId);
		}
		catch (RuntimeException e) {
			log.warn("마지막 통신 시각 갱신 실패: {}", deviceId, e);
		}
	}

	private void state(String deviceId, String kind, byte[] payload, boolean retained) {
		// 브로커가 보관하던 메시지는 지금 살아 있다는 뜻이 아니다
		boolean live = !retained;
		JsonNode body = parse(payload);
		switch (kind) {
			case "heartbeat" -> { }
			case "availability" -> {
				String status = body.path("status").asString("");
				if (status.equals("0") || status.equals("OFFLINE")) {
					devices.lost(deviceId);
					return;
				}
				if (!status.equals("1") && !status.equals("ONLINE")) throw new BadPayload();
			}
			case "status" -> devices.hardware(deviceId,
					Stream.of("microphone", "speaker", "led", "button").anyMatch(k -> number(body, k, 0, 2) == 0),
					timeOrNow(body));
			case "battery" -> devices.battery(deviceId, number(body, "batteryLevel", 0, 100), timeOrNow(body));
			default -> throw new BadPayload();
		}
		if (live) devices.seen(deviceId);
	}

	private JsonNode parse(byte[] payload) {
		if (payload.length > MAX_BYTES) throw new BadPayload();
		try {
			JsonNode node = json.readTree(payload);
			if (node == null || !node.isObject()) throw new BadPayload();
			return node;
		}
		catch (JacksonException e) {
			throw new BadPayload();
		}
	}

	private static String text(JsonNode body, String field) {
		String value = body.path(field).asString("");
		if (value.isBlank() || value.length() > 64) throw new BadPayload();
		return value;
	}

	private static int count(JsonNode body) {
		return number(body, "pressCount", 0, 1000);
	}

	private static int number(JsonNode body, String field, int min, int max) {
		JsonNode node = body.path(field);
		if (!node.isIntegralNumber() || !node.canConvertToInt()) throw new BadPayload();
		int value = node.intValue();
		if (value < min || value > max) throw new BadPayload();
		return value;
	}

	private Instant timeOrNow(JsonNode body) {
		Instant time = time(body, "checkedAt");
		return time == null ? clock.instant() : time;
	}

	/** 장치 시계가 틀렸다고 경보를 버릴 수는 없으므로, 믿을 수 없는 시각은 null로 둔다. */
	private Instant time(JsonNode body, String field) {
		try {
			Instant time = OffsetDateTime.parse(body.path(field).asString("")).toInstant().truncatedTo(ChronoUnit.MICROS);
			Instant now = clock.instant();
			boolean plausible = time.isBefore(now.plus(Duration.ofMinutes(5))) && time.isAfter(now.minus(Duration.ofDays(7)));
			return plausible ? time : null;
		}
		catch (DateTimeException e) {
			return null;
		}
	}

	private byte[] failure(String messageId, String code, String message) {
		var ack = new LinkedHashMap<String, Object>();
		ack.put("messageId", messageId);
		ack.put("success", false);
		ack.put("error", Map.of("code", code, "message", message));
		return json.writeValueAsBytes(ack);
	}
}

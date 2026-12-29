package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.resqlink.server.mqtt.DeviceMessageHandler;
import com.resqlink.server.notification.Notification;
import com.resqlink.server.notification.NotificationRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AlarmTest extends TestBase {

	@Autowired
	DeviceMessageHandler handler;
	@Autowired
	NotificationRepository notifications;
	@Autowired
	JdbcTemplate jdbc;

	Account account;
	String device;

	@BeforeEach
	void setUp() {
		account = register();
		device = unique("RQ-");
		link(account, device);
	}

	Result send(String kind, String body) {
		var ack = handler.handle("alarm/" + device + "/" + kind, body.getBytes(StandardCharsets.UTF_8), false);
		return new Result(0, new String(ack.orElseThrow(), StandardCharsets.UTF_8));
	}

	Result detected(String alarmId, Instant at) {
		return send("detected", "{\"messageId\":\"m1\",\"alarmId\":\"%s\",\"detectedAt\":\"%s\"}".formatted(alarmId, at));
	}

	Result response(String alarmId, int count) {
		return send("response", "{\"messageId\":\"m2\",\"alarmId\":\"%s\",\"pressCount\":%d,\"respondedAt\":\"%s\"}"
				.formatted(alarmId, count, clock.instant()));
	}

	Result timeout(String alarmId, int count) {
		return send("timeout", "{\"messageId\":\"m3\",\"alarmId\":\"%s\",\"pressCount\":%d,\"timeoutAt\":\"%s\"}"
				.formatted(alarmId, count, clock.instant()));
	}

	List<String> statuses() {
		return jdbc.queryForList("select status from alarm where device_id = ? order by id", String.class, device);
	}

	List<String> events() {
		// 발송은 뒤에서 따로 돌아 순서가 달라질 수 있다. NotificationTest에서 확인한다
		List<String> all = call("GET", "/api/devices/" + device + "/event", account, null).get("$.data[*].eventType");
		return all.stream().filter(e -> !e.startsWith("GUARDIAN")).toList();
	}

	List<Notification> sent() {
		var ids = jdbc.queryForList(
				"select n.id from notification n join alarm a on a.id = n.alarm_ref where a.device_id = ? order by n.id",
				Long.class, device);
		return notifications.findAllById(ids);
	}

	@Test
	void 응답이_없으면_보호자_모두에게_전화와_문자를_예약한다() {
		var ack = detected("A1", clock.instant());
		assertThat(ack.<Boolean>get("$.success")).isTrue();
		assertThat(ack.<String>get("$.messageId")).isEqualTo("m1");
		clock.advance(Duration.ofSeconds(20));
		assertThat(timeout("A1", 0).<Boolean>get("$.success")).isTrue();

		assertThat(statuses()).containsExactly("NOTIFIED");
		assertThat(events()).containsExactly("EMERGENCY_REPORT_SIMULATED", "NO_RESPONSE", "ALARM_DETECTED");
		assertThat(sent()).extracting(n -> n.getChannel() + n.getPhone()).containsExactlyInAnyOrder(
				"CALL01000000001", "SMS01000000001", "CALL020000002", "SMS020000002");
		assertThat(sent().getFirst().getBody()).contains("홍길동", "응답이 없습니다");
	}

	@Test
	void 두_번_누르면_취소되고_뒤늦은_timeout에도_연락하지_않는다() {
		detected("A1", clock.instant());
		assertThat(response("A1", 1).<Integer>get("$.pressCount")).isEqualTo(1);
		assertThat(statuses()).containsExactly("WAITING");
		response("A1", 2);
		clock.advance(Duration.ofSeconds(30));
		timeout("A1", 2);
		assertThat(statuses()).containsExactly("CANCELLED");
		assertThat(sent()).isEmpty();
	}

	@Test
	void 한_번만_누르면_소리만_끈_것이라_연락한다() {
		detected("A1", clock.instant());
		response("A1", 1);
		timeout("A1", 1);
		assertThat(statuses()).containsExactly("NOTIFIED");
		assertThat(events()).doesNotContain("NO_RESPONSE");
		assertThat(sent().getFirst().getBody()).contains("경보음은 껐지만");
	}

	@Test
	void 장치가_죽어_timeout이_안_와도_25초_뒤_연락한다() throws Exception {
		detected("A1", clock.instant());
		clock.advance(Duration.ofSeconds(24));
		Thread.sleep(2500);
		assertThat(statuses()).containsExactly("WAITING");
		clock.advance(Duration.ofSeconds(1));
		await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(statuses()).containsExactly("NOTIFIED"));
		timeout("A1", 0);
		assertThat(sent()).hasSize(4);
	}

	@Test
	void detected가_유실되고_timeout만_와도_연락한다() {
		timeout("A1", 0);
		assertThat(statuses()).containsExactly("NOTIFIED");
		assertThat(events()).contains("ALARM_DETECTED", "NO_RESPONSE");
	}

	@Test
	void 재부팅_뒤_번호가_겹쳐도_새_화재로_본다() {
		detected("A1", clock.instant());
		response("A1", 2);
		clock.advance(Duration.ofHours(1));
		timeout("A1", 0);
		assertThat(statuses()).containsExactly("CANCELLED", "NOTIFIED");
		clock.advance(Duration.ofHours(1));
		detected("A1", clock.instant());
		assertThat(statuses()).containsExactly("CANCELLED", "NOTIFIED", "WAITING");
	}

	@Test
	void 같은_메시지를_다시_보내도_한_번만_처리한다() {
		var at = clock.instant();
		detected("A1", at);
		detected("A1", at);
		timeout("A1", 0);
		timeout("A1", 0);
		assertThat(detected("A1", at).<Boolean>get("$.success")).isTrue();
		assertThat(statuses()).containsExactly("NOTIFIED");
		assertThat(sent()).hasSize(4);
	}

	@Test
	void 연달아_울리면_5분_안에는_다시_연락하지_않는다() {
		timeout("A1", 0);
		clock.advance(Duration.ofMinutes(4));
		timeout("A2", 0);
		assertThat(statuses()).containsExactly("NOTIFIED", "REPEATED");
		clock.advance(Duration.ofMinutes(2));
		timeout("A3", 0);
		assertThat(statuses()).containsExactly("NOTIFIED", "REPEATED", "NOTIFIED");
	}

	@Test
	void 장치_시계가_틀려도_경보는_받는다() {
		for (String bad : List.of("1970-01-01T00:00:00Z", "없음", "2099-01-01T00:00:00Z")) {
			var ack = send("detected", "{\"messageId\":\"m\",\"alarmId\":\"%s\",\"detectedAt\":\"%s\"}".formatted(unique("A"), bad));
			assertThat(ack.<Boolean>get("$.success")).isTrue();
		}
		assertThat(statuses()).hasSize(3);
	}

	@Test
	void 잘못된_메시지와_모르는_경보는_실패로_답한다() {
		assertThat(send("detected", "not json").<String>get("$.error.code")).isEqualTo("INVALID_PAYLOAD");
		assertThat(send("timeout", "{\"messageId\":\"m\",\"alarmId\":\"A\",\"pressCount\":\"둘\"}").<String>get("$.error.code"))
				.isEqualTo("INVALID_PAYLOAD");
		assertThat(response("NONE", 1).<String>get("$.error.code")).isEqualTo("ALARM_NOT_FOUND");
	}

	@Test
	void 버튼과_시간_초과가_동시에_와도_하나만_이긴다() throws Exception {
		try (var pool = Executors.newFixedThreadPool(2)) {
			for (int i = 0; i < 20; i++) {
				device = unique("RQ-");
				link(account, device);
				detected("A1", clock.instant());
				var both = new ArrayList<java.util.concurrent.Callable<Result>>();
				both.add(() -> response("A1", 2));
				both.add(() -> timeout("A1", 0));
				for (var f : pool.invokeAll(both)) assertThat(f.get().<Boolean>get("$.success")).isTrue();
				assertThat(sent()).hasSize(statuses().equals(List.of("CANCELLED")) ? 0 : 4);
			}
		}
	}

	@Test
	void 연결_안_된_장치는_연락할_곳이_없다고_남긴다() {
		device = unique("RQ-");
		timeout("A1", 0);
		assertThat(statuses()).containsExactly("NO_RECIPIENT");
	}

	@Test
	void 배터리와_고장은_나빠질_때만_기록한다() {
		for (int level : new int[] { 50, 20, 19, 22, 20, 30, 15 }) state("battery", "{\"batteryLevel\":%d}".formatted(level));
		for (int speaker : new int[] { 1, 0, 0, 2, 0 }) {
			state("status", "{\"microphone\":1,\"speaker\":%d,\"led\":1,\"button\":1}".formatted(speaker));
		}
		assertThat(events()).containsExactly("DEVICE_ERROR", "DEVICE_ERROR", "LOW_BATTERY", "LOW_BATTERY");
	}

	void state(String kind, String body) {
		handler.handle("device/" + device + "/" + kind, body.getBytes(StandardCharsets.UTF_8), false);
	}
}

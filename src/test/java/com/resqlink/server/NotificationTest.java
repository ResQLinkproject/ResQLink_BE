package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.resqlink.server.alarm.AlarmService;
import com.resqlink.server.notification.Notification;
import com.resqlink.server.notification.Notification.Channel;
import com.resqlink.server.notification.NotificationSender;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(NotificationTest.SenderConfig.class)
class NotificationTest extends TestBase {

	static class StubSender implements NotificationSender {
		volatile int failures;
		volatile Report callReport, smsReport;
		final AtomicInteger calls = new AtomicInteger();
		final Map<String, Channel> accepted = new ConcurrentHashMap<>();

		@Override
		public String send(Notification n) {
			if (calls.incrementAndGet() <= failures) throw new IllegalStateException("업체 장애");
			accepted.put("P" + n.getId(), n.getChannel());
			return "P" + n.getId();
		}

		@Override
		public Report check(String id) {
			return accepted.get(id) == Channel.CALL ? callReport : smsReport;
		}
	}

	@TestConfiguration
	static class SenderConfig {
		@Bean
		@Primary
		StubSender stubSender() {
			return new StubSender();
		}
	}

	static final NotificationSender.Report DONE = new NotificationSender.Report(NotificationSender.State.DELIVERED, "4000", false);
	static final NotificationSender.Report PRESSED = new NotificationSender.Report(NotificationSender.State.DELIVERED, "4000", true);
	static final NotificationSender.Report ABSENT = new NotificationSender.Report(NotificationSender.State.FAILED, "3062", false);
	static final NotificationSender.Report WAITING = new NotificationSender.Report(NotificationSender.State.WAITING, "3000", false);

	@Autowired
	StubSender sender;
	@Autowired
	AlarmService alarms;
	@Autowired
	JdbcTemplate jdbc;
	Account account;
	String device;

	@BeforeEach
	void setUp() {
		sender.calls.set(0);
		sender.accepted.clear();
		sender.failures = 0;
		sender.callReport = sender.smsReport = DONE;
		account = register();
		device = unique("RQ-");
		link(account, device);
	}

	List<String> statuses() {
		return jdbc.queryForList("""
				select distinct n.status from notification n join alarm a on a.id = n.alarm_ref
				where a.device_id = ? order by n.status""", String.class, device);
	}

	List<String> events() {
		return call("GET", "/api/devices/" + device + "/event", account, null).get("$.data[*].eventType");
	}

	void untilStatuses(String... expected) {
		await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(statuses()).containsExactly(expected));
	}

	@Test
	void 모두에게_보내고_기록은_한_번만_남긴다() {
		alarms.timeout(device, "A", 0, clock.instant());
		untilStatuses("SENT");
		assertThat(sender.accepted.values()).containsExactlyInAnyOrder(Channel.CALL, Channel.CALL, Channel.SMS, Channel.SMS);
		clock.advance(Duration.ofSeconds(15));
		untilStatuses("DELIVERED");
		assertThat(events()).containsOnlyOnce("GUARDIAN_NOTIFIED").doesNotContain("GUARDIAN_CONFIRMED", "GUARDIAN_NOTIFY_FAILED");
	}

	@Test
	void 업체가_잠깐_실패하면_다시_보낸다() {
		sender.failures = 4;
		alarms.timeout(device, "A", 0, clock.instant());
		await().until(() -> sender.calls.get() == 4);
		assertThat(events()).doesNotContain("GUARDIAN_NOTIFIED");
		await().atMost(Duration.ofSeconds(8)).until(() -> {
			clock.advance(Duration.ofSeconds(3));
			return statuses().equals(List.of("SENT")) || statuses().equals(List.of("DELIVERED"));
		});
		assertThat(events()).containsOnlyOnce("GUARDIAN_NOTIFIED");
	}

	@Test
	void 끝까지_못_보내면_실패를_기록한다() {
		sender.failures = Integer.MAX_VALUE;
		alarms.timeout(device, "A", 0, clock.instant());
		await().atMost(Duration.ofSeconds(20)).until(() -> {
			clock.advance(Duration.ofSeconds(20));
			return statuses().equals(List.of("FAILED"));
		});
		assertThat(sender.calls.get()).isEqualTo(20);
		assertThat(events()).containsOnlyOnce("GUARDIAN_NOTIFY_FAILED").doesNotContain("GUARDIAN_NOTIFIED");
	}

	@Test
	void 전화를_안_받아도_문자가_가면_실패가_아니다() {
		sender.callReport = ABSENT;
		alarms.timeout(device, "A", 0, clock.instant());
		untilStatuses("SENT");
		clock.advance(Duration.ofSeconds(15));
		untilStatuses("DELIVERED", "FAILED");
		assertThat(events()).doesNotContain("GUARDIAN_NOTIFY_FAILED");
	}

	@Test
	void 전화에서_1번을_누르면_확인으로_남긴다() {
		sender.callReport = PRESSED;
		alarms.timeout(device, "A", 0, clock.instant());
		untilStatuses("SENT");
		clock.advance(Duration.ofSeconds(15));
		untilStatuses("DELIVERED");
		assertThat(events()).containsOnlyOnce("GUARDIAN_CONFIRMED");
	}

	@Test
	void 결과가_계속_없으면_확인을_멈춘다() {
		sender.callReport = sender.smsReport = WAITING;
		alarms.timeout(device, "A", 0, clock.instant());
		untilStatuses("SENT");
		clock.advance(Duration.ofMinutes(16));
		untilStatuses("UNKNOWN");
	}
}

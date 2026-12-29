package com.resqlink.server.alarm;

import com.resqlink.server.common.KoreanTime;
import com.resqlink.server.common.ResqlinkProperties;
import com.resqlink.server.device.Device;
import com.resqlink.server.device.DeviceService;
import com.resqlink.server.event.EventType;
import com.resqlink.server.notification.Notification;
import com.resqlink.server.notification.Notification.Channel;
import com.resqlink.server.notification.NotificationRepository;
import com.resqlink.server.user.AppUser;
import com.resqlink.server.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 경보 처리. 판단이 애매하면 항상 "연락한다" 쪽을 고른다.
 * 모든 메서드가 장치 행을 먼저 잠가서, 버튼 응답과 시간 초과가 겹쳐도 하나만 이긴다.
 */
@Service
@Transactional
public class AlarmService {

	private static final Logger log = LoggerFactory.getLogger(AlarmService.class);
	private static final int PRESSES_TO_CANCEL = 2;
	/** 장치가 스스로 기다리는 시간 */
	private static final Duration DEVICE_WAIT = Duration.ofSeconds(20);

	private final AlarmRepository alarms;
	private final DeviceService devices;
	private final UserRepository users;
	private final NotificationRepository notifications;
	private final ResqlinkProperties.Alarm settings;
	private final Clock clock;

	AlarmService(AlarmRepository alarms, DeviceService devices, UserRepository users,
			NotificationRepository notifications, ResqlinkProperties properties, Clock clock) {
		this.alarms = alarms;
		this.devices = devices;
		this.users = users;
		this.notifications = notifications;
		this.settings = properties.alarm();
		this.clock = clock;
	}

	/** @param detectedAt 장치가 보낸 시각. 읽을 수 없으면 null이고, 그래도 경보는 받는다. */
	public void detected(String deviceId, String alarmId, Instant detectedAt) {
		var device = devices.require(deviceId);
		Instant now = clock.instant();
		if (isResend(deviceId, alarmId, detectedAt, now)) return;
		open(device, alarmId, detectedAt == null ? now : detectedAt, now);
	}

	/** 장치가 alarmId를 재사용해도 감지 시각이 다르면 새 화재로 본다. */
	private boolean isResend(String deviceId, String alarmId, Instant detectedAt, Instant now) {
		if (detectedAt != null) return alarms.existsByDeviceIdAndAlarmIdAndDetectedAt(deviceId, alarmId, detectedAt);
		return alarms.findFirstByDeviceIdAndAlarmIdOrderByIdDesc(deviceId, alarmId)
				.filter(a -> a.getReceivedAt().isAfter(now.minus(settings.repeatWindow()))).isPresent();
	}

	private Alarm open(Device device, String alarmId, Instant detectedAt, Instant now) {
		Duration elapsed = Duration.between(detectedAt, now);
		Duration wait = settings.responseWindow();
		if (elapsed.isPositive()) wait = wait.minus(elapsed);
		if (wait.compareTo(settings.minimumWait()) < 0) wait = settings.minimumWait();
		var alarm = alarms.save(new Alarm(device.getId(), alarmId, detectedAt, now, now.plus(wait)));
		devices.record(device, EventType.ALARM_DETECTED, detectedAt);
		return alarm;
	}

	/** @return 지금까지의 누적 횟수. 모르는 경보면 빈 값. */
	public Optional<Integer> response(String deviceId, String alarmId, int pressCount, Instant respondedAt) {
		var device = devices.require(deviceId);
		return alarms.findFirstByDeviceIdAndAlarmIdOrderByIdDesc(deviceId, alarmId).map(alarm -> {
			press(device, alarm, pressCount, respondedAt == null ? clock.instant() : respondedAt);
			return alarm.getPressCount();
		});
	}

	private void press(Device device, Alarm alarm, int pressCount, Instant at) {
		if (alarm.pressed(pressCount)) devices.record(device, EventType.FALSE_ALARM_RESPONSE, at);
		if (alarm.isWaiting() && alarm.getPressCount() >= PRESSES_TO_CANCEL) {
			alarm.close(Alarm.Status.CANCELLED, clock.instant());
		}
	}

	public void timeout(String deviceId, String alarmId, int pressCount, Instant timeoutAt) {
		var device = devices.require(deviceId);
		Instant now = clock.instant();
		Instant at = timeoutAt == null ? now : timeoutAt;
		// detected가 유실됐어도 화재 신호이므로 버리지 않는다. 번호가 같아도 오래전 경보면 다른 화재다
		var alarm = alarms.findFirstByDeviceIdAndAlarmIdOrderByIdDesc(deviceId, alarmId)
				.filter(a -> a.isWaiting() || at.isBefore(a.getDetectedAt().plus(settings.repeatWindow())))
				.orElseGet(() -> open(device, alarmId, at.minus(DEVICE_WAIT), now));
		press(device, alarm, pressCount, at);
		if (alarm.isWaiting()) contact(device, alarm, now);
	}

	/** 장치가 꺼지거나 통신이 끊겨 timeout이 오지 않은 경보. */
	public void expire(String deviceId, long id) {
		var device = devices.require(deviceId);
		var alarm = alarms.findById(id).orElseThrow();
		if (alarm.isWaiting()) contact(device, alarm, clock.instant());
	}

	private void contact(Device device, Alarm alarm, Instant now) {
		if (alarm.getPressCount() == 0) devices.record(device, EventType.NO_RESPONSE, now);
		if (alarms.existsByDeviceIdAndStatusAndClosedAtAfter(device.getId(), Alarm.Status.NOTIFIED,
				now.minus(settings.repeatWindow()))) {
			alarm.close(Alarm.Status.REPEATED, now);
			return;
		}
		if (device.getUserId() == null) {
			alarm.close(Alarm.Status.NO_RECIPIENT, now);
			log.error("연결된 사용자가 없는 장치에서 화재 경보: {}", device.getId());
			return;
		}
		alarm.notify(device.getUserId(), now);
		var user = users.findById(device.getUserId()).orElseThrow();
		for (var guardian : user.getGuardians()) {
			for (var channel : Channel.values()) {
				notifications.save(new Notification(alarm.getId(), channel, guardian.getName(), guardian.getPhone(),
						message(channel, user, alarm), now));
			}
		}
		// 실제 119 신고는 하지 않는다
		devices.record(device, EventType.EMERGENCY_REPORT_SIMULATED, now);
	}

	private static String message(Channel channel, AppUser user, Alarm alarm) {
		String response = alarm.getPressCount() == 0 ? "본인 응답이 없습니다."
				: "본인이 경보음은 껐지만 오작동이라고 알리지는 않았습니다.";
		String when = KoreanTime.spoken(alarm.getDetectedAt());
		return switch (channel) {
			case CALL -> {
				// 119라고 쓰면 "백십구"로 읽는다
				String text = "레스큐링크 화재 알림입니다. %s에 %s님 댁에서 화재 경보가 울렸습니다. %s 바로 전화해 보시고, 연락이 안 되면 일일구에 신고해 주세요. 확인하셨으면 1번을 눌러 주세요."
						.formatted(when, user.getName(), response);
				// 처음에 놓친 말을 들을 수 있게 두 번 말한다
				yield text + " 다시 한번 말씀드립니다. " + text;
			}
			case SMS -> "[ResQLink] %s님 댁 화재 경보\n%s 감지\n%s\n주소: %s\n바로 전화해 보시고, 연락이 안 되면 119에 신고해 주세요. 119에는 자동으로 신고되지 않습니다."
					.formatted(user.getName(), when, response, user.getAddress());
		};
	}
}

package com.resqlink.server.notification;

import com.resqlink.server.alarm.AlarmRepository;
import com.resqlink.server.event.DeviceEvent;
import com.resqlink.server.event.EventRepository;
import com.resqlink.server.event.EventType;
import com.resqlink.server.notification.Notification.Status;
import java.time.Clock;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 발송 결과를 저장하고, 앱에서 볼 기록은 경보마다 종류별로 한 번만 남긴다. */
@Service
@Transactional
class NotificationRecorder {

	private final NotificationRepository notifications;
	private final AlarmRepository alarms;
	private final EventRepository events;
	private final Clock clock;

	NotificationRecorder(NotificationRepository notifications, AlarmRepository alarms, EventRepository events,
			Clock clock) {
		this.notifications = notifications;
		this.alarms = alarms;
		this.events = events;
		this.clock = clock;
	}

	void update(long id, Consumer<Notification> change) {
		var found = notifications.findById(id);
		if (found.isEmpty()) return;
		var alarm = alarms.findForUpdate(found.get().getAlarmRef()).orElseThrow();
		// 기다리는 동안 다른 보호자가 1번을 눌러 지워졌을 수 있다
		if (!notifications.existsById(id)) return;
		var n = notifications.findById(id).orElseThrow();
		boolean calling = n.getStatus() == Status.SENT;
		change.accept(n);
		if (calling && !alarm.isGuardianConfirmed()) {
			var redial = n.redial(clock.instant());
			if (redial != null) notifications.save(redial);
		}
		notifications.flush();
		var all = notifications.findByAlarmRef(alarm.getId());
		if (all.stream().allMatch(x -> x.getStatus() == Status.FAILED)) {
			if (alarm.markNotifyFailed()) record(alarm.getDeviceId(), alarm.getUserId(), EventType.GUARDIAN_NOTIFY_FAILED);
		}
		if (n.getStatus() == Status.SENT && alarm.markNotified()) {
			record(alarm.getDeviceId(), alarm.getUserId(), EventType.GUARDIAN_NOTIFIED);
		}
		if (n.isConfirmed() && alarm.markConfirmed()) {
			record(alarm.getDeviceId(), alarm.getUserId(), EventType.GUARDIAN_CONFIRMED);
			// 한 명이라도 확인했으면 남은 다시 걸기는 하지 않는다
			notifications.deleteAll(all.stream().filter(Notification::isWaitingRedial).toList());
		}
	}

	private void record(String deviceId, Long userId, EventType type) {
		events.save(new DeviceEvent(deviceId, userId, type, clock.instant()));
	}
}

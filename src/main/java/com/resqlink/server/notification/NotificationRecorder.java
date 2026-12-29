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
		var alarm = alarms.findForUpdate(notifications.findById(id).orElseThrow().getAlarmRef()).orElseThrow();
		var n = notifications.findById(id).orElseThrow();
		change.accept(n);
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
		}
	}

	private void record(String deviceId, Long userId, EventType type) {
		events.save(new DeviceEvent(deviceId, userId, type, clock.instant()));
	}
}

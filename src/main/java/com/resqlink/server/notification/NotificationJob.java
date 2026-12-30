package com.resqlink.server.notification;

import com.resqlink.server.notification.Notification.Status;
import java.time.Clock;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

/**
 * 저장된 연락을 보내고 결과를 확인한다. 보낸 직후 서버가 꺼지면 한 번 더 보낼 수 있는데,
 * 화재 연락은 빠지는 것보다 두 번 가는 편이 낫다.
 */
@Component
class NotificationJob {

	private static final Logger log = LoggerFactory.getLogger(NotificationJob.class);

	private final NotificationRepository notifications;
	private final NotificationRecorder recorder;
	private final NotificationSender sender;
	private final Clock clock;

	NotificationJob(NotificationRepository notifications, NotificationRecorder recorder, NotificationSender sender,
			Clock clock) {
		this.notifications = notifications;
		this.recorder = recorder;
		this.sender = sender;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 1000)
	void run() {
		var due = notifications.findDue(clock.instant(), Limit.of(50));
		if (due.isEmpty()) return;
		// 한 통이 느려도 나머지 보호자에게는 바로 걸리도록 동시에 보낸다
		try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
			due.forEach(n -> pool.submit(() -> process(n)));
		}
	}

	private void process(Notification n) {
		try {
			if (n.getStatus() == Status.PENDING) send(n);
			else check(n);
		}
		catch (RuntimeException e) {
			log.error("연락 {} 결과 저장 실패", n.getId(), e);
		}
	}

	private void send(Notification n) {
		if (n.isWaitingRedial() && pressedMeanwhile(n)) {
			recorder.update(n.getId(), Notification::confirmedBeforeRedial);
			return;
		}
		String providerId;
		try {
			providerId = sender.send(n);
		}
		catch (RuntimeException e) {
			log.error("연락 {} 발송 실패 ({})", n.getId(), failure(e));
			recorder.update(n.getId(), x -> x.sendFailed(clock.instant()));
			return;
		}
		recorder.update(n.getId(), x -> x.accepted(providerId, clock.instant()));
	}

	private boolean pressedMeanwhile(Notification n) {
		try {
			return sender.check(n.getProviderMessageId()).confirmed();
		}
		catch (RuntimeException e) {
			log.warn("연락 {} 다시 걸기 전 확인 실패 ({})", n.getId(), failure(e));
			return false;
		}
	}

	private void check(Notification n) {
		NotificationSender.Report report;
		try {
			report = sender.check(n.getProviderMessageId());
		}
		catch (RuntimeException e) {
			log.warn("연락 {} 결과 조회 실패 ({})", n.getId(), failure(e));
			recorder.update(n.getId(), x -> x.checkLater(clock.instant()));
			return;
		}
		recorder.update(n.getId(), x -> x.checked(report, clock.instant()));
	}

	/** 예외 메시지에는 업체 응답과 전화번호가 섞일 수 있어 종류와 코드만 남긴다. */
	static String failure(RuntimeException e) {
		String kind = e.getClass().getSimpleName();
		if (e instanceof RestClientResponseException http) return kind + ", HTTP " + http.getStatusCode().value();
		if (e instanceof SolapiSender.Rejected r && r.statusCode.matches("[A-Za-z0-9]{1,16}")) return kind + ", SOLAPI " + r.statusCode;
		return kind;
	}
}

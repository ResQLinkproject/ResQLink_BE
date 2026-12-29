package com.resqlink.server.alarm;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 기한을 DB에 두고 매초 확인하므로 서버가 재시작해도 이어진다. */
@Component
class AlarmDeadlineJob {

	private static final Logger log = LoggerFactory.getLogger(AlarmDeadlineJob.class);

	private final AlarmRepository alarms;
	private final AlarmService service;
	private final Clock clock;

	AlarmDeadlineJob(AlarmRepository alarms, AlarmService service, Clock clock) {
		this.alarms = alarms;
		this.service = service;
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 1000)
	void run() {
		for (var alarm : alarms.findExpired(clock.instant())) {
			try {
				service.expire(alarm.getDeviceId(), alarm.getId());
			}
			catch (RuntimeException e) {
				// 하나가 실패해도 다른 집 경보는 처리하고, 이 건은 1초 뒤 다시 시도한다
				log.error("경보 {} 처리 실패", alarm.getId(), e);
			}
		}
	}
}

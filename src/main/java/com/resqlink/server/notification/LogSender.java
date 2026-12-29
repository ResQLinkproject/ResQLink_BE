package com.resqlink.server.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 개발용. 실제로 보내지 않고 로그만 남긴다. */
@Component
@ConditionalOnProperty(name = "resqlink.notification.mode", havingValue = "log")
class LogSender implements NotificationSender {

	private static final Logger log = LoggerFactory.getLogger(LogSender.class);

	@Override
	public String send(Notification n) {
		// 본문에는 이름과 주소가 있어 로그에 남기지 않는다
		log.info("[발송 안 함] {} → 번호 끝자리 {}", n.getChannel(), n.getPhone().substring(n.getPhone().length() - 4));
		return "log-" + n.getId();
	}

	@Override
	public Report check(String providerMessageId) {
		return new Report(State.DELIVERED, "log", false);
	}
}

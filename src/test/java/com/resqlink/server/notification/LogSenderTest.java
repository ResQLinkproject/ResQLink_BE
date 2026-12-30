package com.resqlink.server.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqlink.server.notification.Notification.Channel;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

class LogSenderTest {

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void doesNotLogPhoneNumber(CapturedOutput output) {
		new LogSender().send(new Notification(12L, Channel.SMS, "이름비공개", "phone-secret-sentinel", "주소비공개", Instant.now()));
		assertThat(output).contains("SMS", "연락 null").doesNotContain("phone-secret-sentinel", "이름비공개", "주소비공개");
	}
}

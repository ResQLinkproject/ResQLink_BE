package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.resqlink.server.common.ResqlinkProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

class SecurityHardeningTest {

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(ResqlinkProperties.class)
	static class PropertiesApp {
	}

	@Test
	void secretsAreRedactedFromPropertyString() {
		var props = new ResqlinkProperties("jwt-secret-value-that-is-long-enough", Duration.ofDays(30),
				new ResqlinkProperties.Mqtt(true, "host", 1883, "user", "mqtt-password-value"),
				new ResqlinkProperties.Alarm(null, null, null),
				new ResqlinkProperties.Device(null, "device-secret-value-that-is-long-enough"),
				new ResqlinkProperties.Notify("log", "url", "notification-key-value", "notification-secret-value", "phone-secret-sentinel"));
		String text = props.toString() + props.mqtt() + props.device() + props.notification();
		assertThat(text).doesNotContain("jwt-secret-value", "mqtt-password-value", "device-secret-value",
				"notification-key-value", "notification-secret-value", "phone-secret-sentinel");
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void shortJwtSecretDoesNotAppearInActualStartupFailure(CapturedOutput output) {
		String secret = "short-secret-should-never-print";
		assertStartupFails(output, "RESQLINK_JWT_SECRET은 32자 이상이어야 합니다.", "--resqlink.jwt-secret=" + secret,
				"--resqlink.device.secret=device-secret-value-that-is-long-enough");
		assertThat(output).doesNotContain(secret);
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void shortDeviceSecretDoesNotAppearInActualStartupFailure(CapturedOutput output) {
		String secret = "short-device-secret";
		assertStartupFails(output, "RESQLINK_DEVICE_SECRET은 32자 이상이어야 합니다.", "--resqlink.jwt-secret=jwt-secret-value-that-is-long-enough",
				"--resqlink.device.secret=" + secret);
		assertThat(output).doesNotContain(secret);
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void missingDeviceSecretDoesNotAppearInActualStartupFailure(CapturedOutput output) {
		String secret = "jwt-secret-value-that-is-long-enough";
		assertStartupFails(output, "RESQLINK_DEVICE_SECRET은 32자 이상이어야 합니다.", "--resqlink.jwt-secret=" + secret, "--resqlink.device.secret=");
		assertThat(output).doesNotContain(secret);
	}

	@Test
	@ExtendWith(OutputCaptureExtension.class)
	void equalSecretsDoNotAppearInActualStartupFailure(CapturedOutput output) {
		String secret = "same-secret-value-that-is-long-enough";
		assertStartupFails(output, "RESQLINK_JWT_SECRET과 RESQLINK_DEVICE_SECRET은 서로 달라야 합니다.", "--resqlink.jwt-secret=" + secret,
				"--resqlink.device.secret=" + secret);
		assertThat(output).doesNotContain(secret);
	}

	private static void assertStartupFails(CapturedOutput output, String expectedMessage, String jwt, String device) {
		var app = new SpringApplication(PropertiesApp.class);
		app.setDefaultProperties(java.util.Map.of("spring.main.web-application-type", "none"));
		assertThatThrownBy(() -> app.run(jwt, device))
				.isInstanceOf(RuntimeException.class).hasStackTraceContaining(expectedMessage);
	}
}

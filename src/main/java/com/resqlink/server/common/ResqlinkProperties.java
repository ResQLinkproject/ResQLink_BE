package com.resqlink.server.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("resqlink")
public record ResqlinkProperties(
		@Size(min = 32, message = "RESQLINK_JWT_SECRET은 32자 이상이어야 합니다.") String jwtSecret,
		Duration jwtTtl, Mqtt mqtt, Alarm alarm, @Valid Device device, Notify notification) {

	public record Mqtt(boolean enabled, String host, int port, String username, String password) {
	}

	public record Alarm(Duration responseWindow, Duration minimumWait, Duration repeatWindow) {
	}

	/** @param mode log(보내지 않음) 또는 solapi */
	public record Notify(String mode, String baseUrl, String apiKey, String apiSecret, String from) {
	}

	/** @param secret 장치 등록 코드를 만드는 키. 바꾸면 모든 장치의 코드가 바뀐다 */
	public record Device(Duration heartbeatTimeout,
			@NotNull @Size(min = 32, message = "RESQLINK_DEVICE_SECRET은 32자 이상이어야 합니다.") String secret) {
	}
}

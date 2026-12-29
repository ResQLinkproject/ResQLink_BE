package com.resqlink.server.common;

import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("resqlink")
public record ResqlinkProperties(
		@Size(min = 32, message = "RESQLINK_JWT_SECRET은 32자 이상이어야 합니다.") String jwtSecret,
		Duration jwtTtl, Mqtt mqtt, Alarm alarm, Device device) {

	public record Mqtt(boolean enabled, String host, int port, String username, String password) {
	}

	public record Alarm(Duration responseWindow, Duration minimumWait, Duration repeatWindow) {
	}

	public record Device(Duration heartbeatTimeout) {
	}
}

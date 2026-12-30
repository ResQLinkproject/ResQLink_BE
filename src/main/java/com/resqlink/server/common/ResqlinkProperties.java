package com.resqlink.server.common;

import jakarta.annotation.PostConstruct;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("resqlink")
public record ResqlinkProperties(
		String jwtSecret, Duration jwtTtl, Mqtt mqtt, Alarm alarm, Device device, Notify notification) {

	/** @Size 같은 검증 애너테이션은 실패할 때 거부된 값, 곧 비밀키를 시작 로그에 찍으므로 쓰지 않는다. */
	@PostConstruct
	public void validateSecrets() {
		if (jwtSecret == null || jwtSecret.length() < 32) {
			throw new IllegalStateException("RESQLINK_JWT_SECRET은 32자 이상이어야 합니다.");
		}
		if (device == null || device.secret() == null || device.secret().length() < 32) {
			throw new IllegalStateException("RESQLINK_DEVICE_SECRET은 32자 이상이어야 합니다.");
		}
		if (jwtSecret.equals(device.secret())) {
			throw new IllegalStateException("RESQLINK_JWT_SECRET과 RESQLINK_DEVICE_SECRET은 서로 달라야 합니다.");
		}
	}

	@Override
	public String toString() {
		return "ResqlinkProperties[jwtSecret=[숨김], jwtTtl=" + jwtTtl + ", mqtt=" + mqtt + ", alarm=" + alarm
				+ ", device=" + device + ", notification=" + notification + "]";
	}

	public record Mqtt(boolean enabled, String host, int port, String username, String password) {
		@Override
		public String toString() {
			return "Mqtt[enabled=" + enabled + ", host=" + host + ", port=" + port
					+ ", username=" + username + ", password=[숨김]]";
		}
	}

	public record Alarm(Duration responseWindow, Duration minimumWait, Duration repeatWindow) {
	}

	/** @param mode log(보내지 않음) 또는 solapi */
	public record Notify(String mode, String baseUrl, String apiKey, String apiSecret, String from) {
		@Override
		public String toString() {
			return "Notify[mode=" + mode + ", baseUrl=" + baseUrl
					+ ", apiKey=[숨김], apiSecret=[숨김], from=[숨김]]";
		}
	}

	/** @param secret 장치 등록 코드를 만드는 키. 바꾸면 모든 장치의 코드가 바뀐다 */
	public record Device(Duration heartbeatTimeout, String secret) {
		@Override
		public String toString() {
			return "Device[heartbeatTimeout=" + heartbeatTimeout + ", secret=[숨김]]";
		}
	}
}

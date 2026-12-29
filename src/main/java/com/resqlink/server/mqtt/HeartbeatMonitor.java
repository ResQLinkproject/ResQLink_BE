package com.resqlink.server.mqtt;

import com.resqlink.server.common.ResqlinkProperties;
import com.resqlink.server.device.DeviceRepository;
import com.resqlink.server.device.DeviceService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 오래 소식이 없는 장치를 끊긴 것으로 표시한다. */
@Component
@ConditionalOnBooleanProperty("resqlink.mqtt.enabled")
class HeartbeatMonitor {

	private final DeviceRepository devices;
	private final DeviceService service;
	private final MqttGateway gateway;
	private final Duration timeout;
	private final Clock clock;

	HeartbeatMonitor(DeviceRepository devices, DeviceService service, MqttGateway gateway,
			ResqlinkProperties properties, Clock clock) {
		this.devices = devices;
		this.service = service;
		this.gateway = gateway;
		this.timeout = properties.device().heartbeatTimeout();
		this.clock = clock;
	}

	@Scheduled(fixedDelay = 10_000)
	void run() {
		Instant limit = clock.instant().minus(timeout);
		// 서버가 방금 브로커에 붙었다면 못 들은 건 장치가 아니라 서버 탓이다
		if (gateway.connectedSince().filter(since -> since.isBefore(limit)).isEmpty()) return;
		devices.findSilentSince(limit).forEach(service::lost);
	}
}

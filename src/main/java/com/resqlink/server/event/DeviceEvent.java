package com.resqlink.server.event;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
public class DeviceEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String deviceId;
	private Long userId;
	@Enumerated(EnumType.STRING)
	private EventType type;
	private Instant occurredAt;

	protected DeviceEvent() {
	}

	public DeviceEvent(String deviceId, Long userId, EventType type, Instant occurredAt) {
		this.deviceId = deviceId;
		this.userId = userId;
		this.type = type;
		this.occurredAt = occurredAt;
	}

	public Long getId() {
		return id;
	}

	public EventType getType() {
		return type;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}
}

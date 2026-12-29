package com.resqlink.server.device;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
public class Device {

	private static final int LOW_BATTERY = 20;
	/** 20% 근처에서 오르내릴 때 알림이 반복되지 않게 한다. */
	private static final int BATTERY_RECOVERED = 25;

	@Id
	private String id;
	private String name;
	private Long userId;
	private boolean connected;
	private Instant lastSeenAt;
	private boolean hardwareError;
	private boolean batteryLow;
	private Integer batteryLevel;
	private Instant createdAt;

	protected Device() {
	}

	Device(String id, Instant createdAt) {
		this.id = id;
		this.createdAt = createdAt;
	}

	void link(Long userId, String name) {
		this.userId = userId;
		this.name = name;
	}

	void seen(Instant at) {
		connected = true;
		lastSeenAt = at;
	}

	/** 상태가 나쁜 쪽으로 바뀌었을 때만 true. */
	boolean lost() {
		boolean changed = connected;
		connected = false;
		return changed;
	}

	boolean hardware(boolean error) {
		boolean changed = error && !hardwareError;
		hardwareError = error;
		return changed;
	}

	boolean battery(int level) {
		batteryLevel = level;
		boolean low = level <= LOW_BATTERY || (batteryLow && level < BATTERY_RECOVERED);
		boolean changed = low && !batteryLow;
		batteryLow = low;
		return changed;
	}

	public String getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public Long getUserId() {
		return userId;
	}

	public boolean isConnected() {
		return connected;
	}

	public Instant getLastSeenAt() {
		return lastSeenAt;
	}
}

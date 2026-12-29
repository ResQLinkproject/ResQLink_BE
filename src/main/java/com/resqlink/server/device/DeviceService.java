package com.resqlink.server.device;

import com.resqlink.server.common.ApiException;
import com.resqlink.server.common.ErrorCode;
import com.resqlink.server.event.DeviceEvent;
import com.resqlink.server.event.EventRepository;
import com.resqlink.server.event.EventType;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class DeviceService {

	private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

	private final DeviceRepository devices;
	private final EventRepository events;
	private final PairingCodes pairingCodes;
	private final Clock clock;

	DeviceService(DeviceRepository devices, EventRepository events, PairingCodes pairingCodes, Clock clock) {
		this.devices = devices;
		this.events = events;
		this.pairingCodes = pairingCodes;
		this.clock = clock;
	}

	public static boolean isValidId(String id) {
		return id != null && ID.matcher(id).matches();
	}

	record LinkResult(Device device, boolean created) {
	}

	LinkResult link(long userId, String deviceId, String name, String pairingCode) {
		if (!pairingCodes.matches(deviceId, pairingCode)) throw new ApiException(ErrorCode.INVALID_PAIRING_CODE);
		var device = require(deviceId);
		if (device.getUserId() != null && device.getUserId() != userId) {
			throw new ApiException(ErrorCode.DEVICE_ALREADY_LINKED);
		}
		boolean created = device.getUserId() == null;
		device.link(userId, name.strip());
		return new LinkResult(device, created);
	}

	void unlink(long userId, String deviceId) {
		owned(userId, deviceId).link(null, null);
	}

	@Transactional(readOnly = true)
	List<Device> list(long userId) {
		return devices.findByUserIdOrderByCreatedAt(userId);
	}

	@Transactional(readOnly = true)
	List<DeviceEvent> events(long userId, String deviceId, long before, int limit) {
		owned(userId, deviceId);
		return events.findByDeviceIdAndUserIdAndIdLessThanOrderByIdDesc(deviceId, userId, before, Limit.of(limit));
	}

	private Device owned(long userId, String deviceId) {
		// 남의 장치인지 없는 장치인지는 알려주지 않는다
		return devices.findById(deviceId).filter(d -> d.getUserId() != null && d.getUserId() == userId)
				.orElseThrow(() -> new ApiException(ErrorCode.DEVICE_NOT_FOUND));
	}

	/** 앱에 연결하기 전에 장치가 먼저 접속할 수도 있어서, 처음 보는 장치도 만들어 둔다. 행을 잠근다. */
	public Device require(String deviceId) {
		return devices.findForUpdate(deviceId)
				.orElseGet(() -> devices.saveAndFlush(new Device(deviceId, clock.instant())));
	}

	public void record(Device device, EventType type, Instant occurredAt) {
		events.save(new DeviceEvent(device.getId(), device.getUserId(), type, occurredAt));
	}

	public void seen(String deviceId) {
		require(deviceId).seen(clock.instant());
	}

	public void lost(String deviceId) {
		var device = require(deviceId);
		if (device.lost()) record(device, EventType.COMMUNICATION_ERROR, clock.instant());
	}

	public void hardware(String deviceId, boolean error, Instant at) {
		var device = require(deviceId);
		if (device.hardware(error)) record(device, EventType.DEVICE_ERROR, at);
	}

	public void battery(String deviceId, int level, Instant at) {
		var device = require(deviceId);
		if (device.battery(level)) record(device, EventType.LOW_BATTERY, at);
	}
}

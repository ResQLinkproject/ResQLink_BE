package com.resqlink.server.device;

import com.resqlink.server.common.ApiException;
import com.resqlink.server.common.ErrorCode;
import com.resqlink.server.common.KoreanTime;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/devices")
class DeviceController {

	record LinkRequest(
			@NotNull(message = "장치 번호가 필요합니다.") @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "장치 번호를 확인해 주세요.") String deviceId,
			@NotBlank(message = "장치 이름을 입력해 주세요.") @Size(max = 30, message = "장치 이름은 30자까지 쓸 수 있습니다.") String name,
			@NotNull(message = "장치 등록 코드가 필요합니다.") @Size(max = 64, message = "장치 등록 코드를 확인해 주세요.") String pairingCode) {
	}

	record DeviceData(String deviceId, String name, boolean connected, OffsetDateTime lastSeenAt) {
		static DeviceData of(Device d) {
			return new DeviceData(d.getId(), d.getName(), d.isConnected(), KoreanTime.of(d.getLastSeenAt()));
		}
	}

	record EventData(String eventId, String eventType, OffsetDateTime occurredAt) {
	}

	record DataResponse<T>(boolean success, String message, T data) {
	}

	record MessageResponse(boolean success, String message) {
	}

	private final DeviceService devices;

	DeviceController(DeviceService devices) {
		this.devices = devices;
	}

	@PostMapping
	ResponseEntity<DataResponse<DeviceData>> link(@AuthenticationPrincipal Jwt token,
			@Valid @RequestBody LinkRequest request) {
		DeviceService.LinkResult result;
		try {
			result = devices.link(userId(token), request.deviceId(), request.name(), request.pairingCode());
		}
		catch (DataIntegrityViolationException e) {
			// 같은 순간에 장치가 처음 접속해 행을 만든 경우. 이제는 행이 있으니 다시 하면 된다
			result = devices.link(userId(token), request.deviceId(), request.name(), request.pairingCode());
		}
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
				.body(new DataResponse<>(true, "장치가 연결되었습니다.", DeviceData.of(result.device())));
	}

	@GetMapping
	DataResponse<List<DeviceData>> list(@AuthenticationPrincipal Jwt token) {
		return new DataResponse<>(true, "장치 목록이 조회되었습니다.",
				devices.list(userId(token)).stream().map(DeviceData::of).toList());
	}

	@DeleteMapping("/{deviceId}")
	MessageResponse unlink(@AuthenticationPrincipal Jwt token, @PathVariable String deviceId) {
		devices.unlink(userId(token), deviceId);
		return new MessageResponse(true, "장치 연결이 해제되었습니다.");
	}

	@GetMapping("/{deviceId}/event")
	DataResponse<List<EventData>> events(@AuthenticationPrincipal Jwt token, @PathVariable String deviceId,
			@RequestParam(required = false) String before, @RequestParam(defaultValue = "50") int limit) {
		if (limit < 1 || limit > 100) throw new ApiException(ErrorCode.INVALID_REQUEST);
		var data = devices.events(userId(token), deviceId, before == null ? Long.MAX_VALUE : eventNumber(before), limit)
				.stream().map(e -> new EventData("EVENT-%03d".formatted(e.getId()), e.getType().name(),
						KoreanTime.of(e.getOccurredAt())))
				.toList();
		return new DataResponse<>(true, "이벤트 기록이 조회되었습니다.", data);
	}

	private static long eventNumber(String eventId) {
		if (!eventId.matches("EVENT-\\d{3,18}")) throw new ApiException(ErrorCode.INVALID_REQUEST);
		return Long.parseLong(eventId.substring("EVENT-".length()));
	}

	private static long userId(Jwt token) {
		return Long.parseLong(token.getSubject());
	}
}

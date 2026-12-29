package com.resqlink.server.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

final class UserDtos {

	private static final String NOT_BLANK = "(?s).*\\S.*";

	private UserDtos() {
	}

	record GuardianDto(
			@NotBlank(message = "보호자 이름을 입력해 주세요.") @Size(max = 30, message = "보호자 이름은 30자까지 쓸 수 있습니다.") String name,
			@NotNull(message = "보호자 전화번호를 입력해 주세요.") @Pattern(regexp = PhoneNumbers.ANY, message = "보호자 전화번호를 확인해 주세요.") String phoneNumber,
			@NotBlank(message = "보호자와의 관계를 입력해 주세요.") @Size(max = 30, message = "관계는 30자까지 쓸 수 있습니다.") String relationship) {
	}

	record RegisterRequest(
			@NotBlank(message = "이름을 입력해 주세요.") @Size(max = 30, message = "이름은 30자까지 쓸 수 있습니다.") String name,
			@NotNull(message = "나이를 입력해 주세요.") @Min(value = 0, message = "나이를 확인해 주세요.") @Max(value = 130, message = "나이를 확인해 주세요.") Integer age,
			@NotNull(message = "전화번호를 입력해 주세요.") @Pattern(regexp = PhoneNumbers.MOBILE, message = "휴대전화 번호를 확인해 주세요.") String phoneNumber,
			@NotNull(message = "비밀번호를 입력해 주세요.") @Size(min = 8, max = 64, message = "비밀번호는 8자 이상 64자 이하로 정해 주세요.") String password,
			@NotBlank(message = "주소를 입력해 주세요.") @Size(max = 200, message = "주소는 200자까지 쓸 수 있습니다.") String address,
			@NotNull(message = "보호자를 한 명 이상 등록해 주세요.") @Size(min = 1, max = 5, message = "보호자는 1명에서 5명까지 등록할 수 있습니다.") List<@NotNull(message = "보호자 정보를 확인해 주세요.") @Valid GuardianDto> guardians) {
	}

	record UpdateRequest(
			@Pattern(regexp = NOT_BLANK, message = "이름을 입력해 주세요.") @Size(max = 30, message = "이름은 30자까지 쓸 수 있습니다.") String name,
			@Min(value = 0, message = "나이를 확인해 주세요.") @Max(value = 130, message = "나이를 확인해 주세요.") Integer age,
			@Pattern(regexp = NOT_BLANK, message = "주소를 입력해 주세요.") @Size(max = 200, message = "주소는 200자까지 쓸 수 있습니다.") String address,
			@Size(min = 1, max = 5, message = "보호자는 1명에서 5명까지 등록할 수 있습니다.") List<@NotNull(message = "보호자 정보를 확인해 주세요.") @Valid GuardianDto> guardians) {
	}

	record LoginRequest(
			@NotNull(message = "전화번호를 입력해 주세요.") @Size(max = 20, message = "전화번호를 확인해 주세요.") String phoneNumber,
			@NotNull(message = "비밀번호를 입력해 주세요.") @Size(max = 64, message = "비밀번호를 확인해 주세요.") String password) {
	}

	record SessionResponse(boolean success, String message, String userId, String accessToken) {
	}

	record UserData(String userId, String name, int age, String phoneNumber, String address,
			List<GuardianDto> guardians) {
	}

	record UserResponse(boolean success, String message, UserData data) {
	}

	record MessageResponse(boolean success, String message) {
	}
}

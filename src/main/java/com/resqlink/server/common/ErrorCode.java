package com.resqlink.server.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "입력한 내용을 다시 확인해 주세요."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요."),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "전화번호나 비밀번호가 맞지 않습니다."),
	FORBIDDEN(HttpStatus.FORBIDDEN, "접근할 수 없는 정보입니다."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "등록되지 않은 사용자입니다."),
	DEVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "등록되지 않은 장치입니다."),
	USER_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 등록된 전화번호입니다."),
	DEVICE_ALREADY_LINKED(HttpStatus.CONFLICT, "다른 사용자에게 연결된 장치입니다."),
	TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "여러 번 틀렸습니다. 5분 뒤에 다시 시도해 주세요."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버에 문제가 생겼습니다. 잠시 뒤에 다시 시도해 주세요.");

	final HttpStatus status;
	final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}
}

package com.resqlink.server.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "입력한 내용을 다시 확인해주세요."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "다시 로그인해주세요."),
	INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "전화번호나 비밀번호가 맞지 않아요."),
	FORBIDDEN(HttpStatus.FORBIDDEN, "볼 수 없는 정보예요."),
	INVALID_PAIRING_CODE(HttpStatus.FORBIDDEN, "장치를 확인하지 못했어요. 장치 버튼을 3초 동안 누르고 다시 해주세요."),
	NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없어요."),
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "가입되지 않은 사용자예요."),
	DEVICE_NOT_FOUND(HttpStatus.NOT_FOUND, "등록되지 않은 장치예요."),
	USER_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입한 전화번호예요."),
	DEVICE_ALREADY_LINKED(HttpStatus.CONFLICT, "다른 사람이 쓰고 있는 장치예요."),
	TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS, "여러 번 틀렸어요. 5분 뒤에 다시 해주세요."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버에 문제가 생겼어요. 잠시 뒤에 다시 해주세요.");

	final HttpStatus status;
	final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}
}

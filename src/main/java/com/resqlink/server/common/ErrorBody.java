package com.resqlink.server.common;

public record ErrorBody(boolean success, Detail error) {

	public record Detail(String code, String message) {
	}

	public static ErrorBody of(ErrorCode code) {
		return of(code, code.message);
	}

	public static ErrorBody of(ErrorCode code, String message) {
		return new ErrorBody(false, new Detail(code.name(), message));
	}
}

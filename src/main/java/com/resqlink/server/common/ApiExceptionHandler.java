package com.resqlink.server.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler
	ResponseEntity<ErrorBody> api(ApiException e) {
		return ResponseEntity.status(e.code().status).body(ErrorBody.of(e.code(), e.getMessage()));
	}

	@ExceptionHandler
	ResponseEntity<ErrorBody> invalid(MethodArgumentNotValidException e) {
		var field = e.getBindingResult().getFieldError();
		return ResponseEntity.badRequest().body(field == null ? ErrorBody.of(ErrorCode.INVALID_REQUEST)
				: ErrorBody.of(ErrorCode.INVALID_REQUEST, field.getDefaultMessage()));
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class })
	ResponseEntity<ErrorBody> unreadable(Exception e) {
		return ResponseEntity.badRequest().body(ErrorBody.of(ErrorCode.INVALID_REQUEST));
	}

	@ExceptionHandler
	ResponseEntity<ErrorBody> other(Exception e) {
		if (e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
			HttpStatusCode status = response.getStatusCode();
			return ResponseEntity.status(status)
					.body(ErrorBody.of(status.value() == 404 ? ErrorCode.NOT_FOUND : ErrorCode.INVALID_REQUEST));
		}
		log.error("처리하지 못한 오류", e);
		return ResponseEntity.internalServerError().body(ErrorBody.of(ErrorCode.INTERNAL_SERVER_ERROR));
	}
}

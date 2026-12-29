package com.resqlink.server.security;

import com.resqlink.server.common.ErrorBody;
import com.resqlink.server.common.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/** 로그인하지 않은 사람이 큰 요청으로 서버 메모리를 채우지 못하게 한다. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class BodyLimitFilter extends OncePerRequestFilter {

	private static final int MAX_BYTES = 16 * 1024;

	private final JsonMapper json;

	BodyLimitFilter(JsonMapper json) {
		this.json = json;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		// 앱은 항상 길이를 보낸다. 길이를 숨긴 요청은 크기를 알 수 없어 받지 않는다
		if (request.getContentLengthLong() > MAX_BYTES || request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null) {
			response.setStatus(413);
			response.setHeader(HttpHeaders.CONNECTION, "close");
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.getOutputStream().write(json.writeValueAsBytes(ErrorBody.of(ErrorCode.INVALID_REQUEST)));
			return;
		}
		chain.doFilter(request, response);
	}
}

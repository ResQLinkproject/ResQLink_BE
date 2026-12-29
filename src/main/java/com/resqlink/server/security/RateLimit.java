package com.resqlink.server.security;

import com.resqlink.server.common.ApiException;
import com.resqlink.server.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 로그인 없이 부를 수 있는 가입과 로그인은 한 곳에서 10분에 30번까지만 받는다. */
@Configuration
class RateLimit implements WebMvcConfigurer, HandlerInterceptor {

	private static final int LIMIT = 30;
	private static final int MAX_CLIENTS = 10_000;
	private static final Duration WINDOW = Duration.ofMinutes(10);

	private record Count(int value, Instant until) {
	}

	private final ConcurrentHashMap<String, Count> counts = new ConcurrentHashMap<>();
	private final Clock clock;

	RateLimit(Clock clock) {
		this.clock = clock;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/users", "/api/auth/login");
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		Instant now = clock.instant();
		if (counts.size() > MAX_CLIENTS) counts.values().removeIf(c -> !now.isBefore(c.until));
		if (counts.size() > MAX_CLIENTS) counts.clear();
		var count = counts.merge(client(request), new Count(1, now.plus(WINDOW)),
				(old, first) -> now.isBefore(old.until) ? new Count(old.value + 1, old.until) : first);
		if (count.value > LIMIT) {
			throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS, "요청이 너무 많아요. 잠시 뒤에 다시 해주세요.");
		}
		return true;
	}

	/** 서버는 127.0.0.1에서만 열리므로 이 헤더는 앞단(Tailscale)이 붙인 값이다. 마지막 값만 믿을 수 있다. */
	private static String client(HttpServletRequest request) {
		String forwarded = request.getHeader("X-Forwarded-For");
		String ip = forwarded == null ? request.getRemoteAddr() : forwarded.substring(forwarded.lastIndexOf(',') + 1).strip();
		if (!ip.contains(":")) return ip;
		// IPv6는 한 집이 주소를 아주 많이 가지므로 앞 64비트로 묶는다
		String[] groups = ip.split(":", 5);
		return String.join(":", java.util.Arrays.copyOf(groups, Math.min(4, groups.length)));
	}
}

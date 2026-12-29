package com.resqlink.server.user;

import com.resqlink.server.common.ApiException;
import com.resqlink.server.common.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** 같은 번호로 5번 틀리면 5분 동안 로그인을 막는다. */
@Component
class LoginGuard {

	private static final int LIMIT = 5;
	private static final Duration WINDOW = Duration.ofMinutes(5);

	private record Failures(int count, Instant until) {
	}

	private final ConcurrentHashMap<String, Failures> failures = new ConcurrentHashMap<>();
	private final Clock clock;

	LoginGuard(Clock clock) {
		this.clock = clock;
	}

	void check(String phone) {
		Failures f = failures.get(phone);
		if (f != null && f.count >= LIMIT && clock.instant().isBefore(f.until)) {
			throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS);
		}
	}

	void failed(String phone) {
		Instant now = clock.instant();
		if (failures.size() > 10_000) failures.values().removeIf(f -> !now.isBefore(f.until));
		failures.merge(phone, new Failures(1, now.plus(WINDOW)),
				(old, first) -> now.isBefore(old.until) ? new Failures(old.count + 1, first.until) : first);
	}

	void succeeded(String phone) {
		failures.remove(phone);
	}
}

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

	/** 맞는지 보기 전에 먼저 센다. 동시에 많이 보내도 제한을 넘지 못한다. */
	void attempt(String phone) {
		Instant now = clock.instant();
		if (failures.size() > 10_000) failures.values().removeIf(f -> !now.isBefore(f.until));
		var f = failures.merge(phone, new Failures(1, now.plus(WINDOW)), (old, first) -> {
			if (!now.isBefore(old.until)) return first;
			// 막힌 동안의 시도로 막히는 시간이 늘어나지는 않는다
			return new Failures(old.count + 1, old.count < LIMIT ? first.until : old.until);
		});
		if (f.count > LIMIT) throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS);
	}

	void succeeded(String phone) {
		failures.remove(phone);
	}
}

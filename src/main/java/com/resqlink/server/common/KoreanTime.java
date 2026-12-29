package com.resqlink.server.common;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

public final class KoreanTime {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter SPOKEN = DateTimeFormatter.ofPattern("M월 d일 H시 m분");

	private KoreanTime() {
	}

	public static OffsetDateTime of(Instant instant) {
		return instant == null ? null : instant.atZone(ZONE).toOffsetDateTime().truncatedTo(ChronoUnit.SECONDS);
	}

	public static String spoken(Instant instant) {
		return SPOKEN.format(instant.atZone(ZONE));
	}
}

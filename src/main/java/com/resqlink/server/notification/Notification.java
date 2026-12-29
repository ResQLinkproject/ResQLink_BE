package com.resqlink.server.notification;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Duration;
import java.time.Instant;

/** 보낼 연락. 경보 처리와 같은 트랜잭션에서 저장해 서버가 꺼져도 잃어버리지 않는다. */
@Entity
public class Notification {

	public enum Channel {
		CALL, SMS
	}

	public enum Status {
		/** 아직 보내지 못함 */
		PENDING,
		/** 업체가 접수함. 결과를 기다리는 중 */
		SENT,
		/** 전화를 받았거나 문자가 도착함 */
		DELIVERED,
		/** 여러 번 해도 보내지 못했거나 상대가 받지 않음 */
		FAILED,
		/** 시간이 지나도 결과를 알 수 없음 */
		UNKNOWN
	}

	private static final Duration[] RETRY = { Duration.ofSeconds(3), Duration.ofSeconds(10), Duration.ofSeconds(30),
			Duration.ofSeconds(60) };
	private static final Duration CHECK_INTERVAL = Duration.ofSeconds(15);
	/** 통신사가 부재중일 때 1분 간격으로 다시 거는 시간까지 넉넉히 기다린다. */
	private static final Duration CHECK_LIMIT = Duration.ofMinutes(15);

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private Long alarmRef;
	@Enumerated(EnumType.STRING)
	private Channel channel;
	private String recipientName;
	private String phone;
	private String body;
	@Enumerated(EnumType.STRING)
	private Status status = Status.PENDING;
	private int attempts;
	private Instant nextAttemptAt;
	private String providerMessageId;
	private String providerStatus;
	private boolean confirmed;
	private Instant sentAt;

	protected Notification() {
	}

	public Notification(Long alarmRef, Channel channel, String recipientName, String phone, String body, Instant now) {
		this.alarmRef = alarmRef;
		this.channel = channel;
		this.recipientName = recipientName;
		this.phone = phone;
		this.body = body;
		this.nextAttemptAt = now;
	}

	void accepted(String providerMessageId, Instant now) {
		this.providerMessageId = providerMessageId;
		status = Status.SENT;
		sentAt = now;
		nextAttemptAt = now.plus(CHECK_INTERVAL);
	}

	void sendFailed(Instant now) {
		if (attempts >= RETRY.length) {
			status = Status.FAILED;
			return;
		}
		nextAttemptAt = now.plus(RETRY[attempts++]);
	}

	void checked(NotificationSender.Report report, Instant now) {
		providerStatus = report.code();
		confirmed |= report.confirmed();
		switch (report.state()) {
			case DELIVERED -> status = Status.DELIVERED;
			case FAILED -> status = Status.FAILED;
			case WAITING -> checkLater(now);
		}
	}

	void checkLater(Instant now) {
		if (now.isAfter(sentAt.plus(CHECK_LIMIT))) status = Status.UNKNOWN;
		else nextAttemptAt = now.plus(CHECK_INTERVAL);
	}

	public Long getId() {
		return id;
	}

	Long getAlarmRef() {
		return alarmRef;
	}

	public Channel getChannel() {
		return channel;
	}

	public String getPhone() {
		return phone;
	}

	public String getBody() {
		return body;
	}

	public Status getStatus() {
		return status;
	}

	String getProviderMessageId() {
		return providerMessageId;
	}

	public boolean isConfirmed() {
		return confirmed;
	}
}

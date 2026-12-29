package com.resqlink.server.notification;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

/** 보낼 연락. 경보 처리와 같은 트랜잭션에서 저장해 서버가 꺼져도 잃어버리지 않는다. */
@Entity
public class Notification {

	public enum Channel {
		CALL, SMS
	}

	public enum Status {
		PENDING, SENT, FAILED
	}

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
	private String reply;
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
}

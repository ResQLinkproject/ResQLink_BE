package com.resqlink.server.alarm;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;

@Entity
public class Alarm {

	public enum Status {
		/** 버튼 응답을 기다리는 중 */
		WAITING,
		/** 버튼 2회로 연락 취소 */
		CANCELLED,
		/** 보호자 연락을 예약함 */
		NOTIFIED,
		/** 방금 연락한 장치라 다시 연락하지 않음 */
		REPEATED,
		/** 연결된 사용자가 없어 연락할 곳이 없음 */
		NO_RECIPIENT
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String deviceId;
	private String alarmId;
	private Instant detectedAt;
	private Instant receivedAt;
	private Instant deadlineAt;
	@Enumerated(EnumType.STRING)
	private Status status = Status.WAITING;
	private int pressCount;
	private Instant closedAt;
	/** 경보가 울린 때의 주인. 연락 중에 장치 연결이 바뀌어도 기록이 섞이지 않는다. */
	private Long userId;
	private boolean guardianNotified;
	private boolean guardianNotifyFailed;
	private boolean guardianConfirmed;

	protected Alarm() {
	}

	Alarm(String deviceId, String alarmId, Instant detectedAt, Instant receivedAt, Instant deadlineAt) {
		this.deviceId = deviceId;
		this.alarmId = alarmId;
		this.detectedAt = detectedAt;
		this.receivedAt = receivedAt;
		this.deadlineAt = deadlineAt;
	}

	/** 누적 횟수라서 늦게 도착한 작은 값은 무시한다. */
	boolean pressed(int count) {
		if (count <= pressCount) return false;
		pressCount = count;
		return true;
	}

	void close(Status status, Instant at) {
		this.status = status;
		this.closedAt = at;
	}

	/** 아래 셋은 처음 한 번만 true를 돌려준다. */
	public boolean markNotified() {
		boolean first = !guardianNotified;
		guardianNotified = true;
		return first;
	}

	public boolean markNotifyFailed() {
		boolean first = !guardianNotifyFailed;
		guardianNotifyFailed = true;
		return first;
	}

	public boolean markConfirmed() {
		boolean first = !guardianConfirmed;
		guardianConfirmed = true;
		return first;
	}

	public boolean isGuardianConfirmed() {
		return guardianConfirmed;
	}

	boolean isWaiting() {
		return status == Status.WAITING;
	}

	public Long getId() {
		return id;
	}

	public Long getUserId() {
		return userId;
	}

	void notify(Long userId, Instant at) {
		this.userId = userId;
		close(Status.NOTIFIED, at);
	}

	public String getDeviceId() {
		return deviceId;
	}

	Instant getDetectedAt() {
		return detectedAt;
	}

	Instant getReceivedAt() {
		return receivedAt;
	}

	public Status getStatus() {
		return status;
	}

	int getPressCount() {
		return pressCount;
	}
}

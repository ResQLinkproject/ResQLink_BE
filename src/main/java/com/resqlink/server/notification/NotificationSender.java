package com.resqlink.server.notification;

/** 전화와 문자를 실제로 보내는 곳. 실패하면 예외를 던지고, 부른 쪽이 다시 시도한다. */
public interface NotificationSender {

	enum State {
		WAITING, DELIVERED, FAILED
	}

	/** @param confirmed 전화를 받은 사람이 확인 버튼을 눌렀는지 */
	record Report(State state, String code, boolean confirmed) {
	}

	/** @return 결과를 조회할 때 쓸 번호 */
	String send(Notification notification);

	Report check(String providerMessageId);
}

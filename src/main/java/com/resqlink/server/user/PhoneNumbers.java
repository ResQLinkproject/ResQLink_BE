package com.resqlink.server.user;

/** DB에는 숫자만 넣고, 밖으로는 하이픈을 붙여 내보낸다. */
public final class PhoneNumbers {

	static final String MOBILE = "01[016789]-?\\d{3,4}-?\\d{4}";
	static final String ANY = "0\\d{1,2}-?\\d{3,4}-?\\d{4}";

	private PhoneNumbers() {
	}

	static String digits(String phone) {
		return phone.replace("-", "");
	}

	public static String format(String digits) {
		int area = digits.startsWith("02") ? 2 : 3;
		int last = digits.length() - 4;
		return digits.substring(0, area) + "-" + digits.substring(area, last) + "-" + digits.substring(last);
	}
}

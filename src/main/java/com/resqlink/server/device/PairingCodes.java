package com.resqlink.server.device;

import com.resqlink.server.common.ResqlinkProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * 장치 번호는 추측하기 쉬워서, 장치를 직접 만질 수 있는 사람만 아는 등록 코드를 함께 확인한다.
 * deploy/add-device.sh가 같은 방법으로 코드를 만들어 장치에 넣는다.
 */
@Component
public class PairingCodes {

	private final SecretKeySpec key;

	PairingCodes(ResqlinkProperties properties) {
		key = new SecretKeySpec(properties.device().secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	public String of(String deviceId) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(key);
			return HexFormat.of().formatHex(mac.doFinal(("pair:" + deviceId).getBytes(StandardCharsets.UTF_8)), 0, 8);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	boolean matches(String deviceId, String code) {
		return MessageDigest.isEqual(of(deviceId).getBytes(StandardCharsets.UTF_8), code.getBytes(StandardCharsets.UTF_8));
	}
}

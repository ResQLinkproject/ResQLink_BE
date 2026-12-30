package com.resqlink.server.notification;

import com.resqlink.server.common.ResqlinkProperties;
import com.resqlink.server.notification.Notification.Channel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** SOLAPI로 전화(VOICE)와 문자(LMS)를 보낸다. https://solapi.com/developers/api/messages */
@Component
@ConditionalOnProperty(name = "resqlink.notification.mode", havingValue = "solapi")
class SolapiSender implements NotificationSender {

	/** SOLAPI가 접수를 거절함 */
	static class Rejected extends RuntimeException {

		final String statusCode;

		Rejected(String statusCode) {
			super("SOLAPI 접수 실패");
			this.statusCode = statusCode;
		}
	}

	private static final Charset KOREAN = Charset.forName("MS949");
	private static final SecureRandom RANDOM = new SecureRandom();

	private final ResqlinkProperties.Notify settings;
	private final RestClient http;

	SolapiSender(ResqlinkProperties properties) {
		settings = properties.notification();
		if (!StringUtils.hasText(settings.apiKey()) || !StringUtils.hasText(settings.apiSecret())
				|| !StringUtils.hasText(settings.from())) {
			throw new IllegalStateException("SOLAPI를 쓰려면 API 키, 시크릿, 발신번호가 모두 필요합니다.");
		}
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(5));
		factory.setReadTimeout(Duration.ofSeconds(10));
		http = RestClient.builder().baseUrl(settings.baseUrl()).requestFactory(factory).build();
	}

	@Override
	public String send(Notification n) {
		var message = new LinkedHashMap<String, Object>();
		message.put("to", n.getPhone());
		message.put("from", settings.from().replace("-", ""));
		message.put("text", koreanOnly(n.getBody()));
		if (n.getChannel() == Channel.CALL) {
			message.put("type", "VOICE");
			message.put("voiceOptions", Map.of("voiceType", "FEMALE", "replyRange", 1));
		}
		else {
			message.put("type", "LMS");
			message.put("subject", "화재 경보");
		}
		JsonNode result = http.post().uri("/messages/v4/send-many/detail")
				.header(HttpHeaders.AUTHORIZATION, authorization())
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("messages", List.of(message), "showMessageList", true))
				.retrieve().body(JsonNode.class);
		if (result == null) throw new IllegalStateException("SOLAPI 응답이 비어 있음");
		JsonNode failed = result.path("failedMessageList").path(0);
		if (!failed.isMissingNode()) {
			throw new Rejected(failed.path("statusCode").asString(""));
		}
		String id = result.path("messageList").path(0).path("messageId").asString("");
		// 접수는 됐는데 번호만 없으면 다시 보내지 않는다. 결과 조회만 못 할 뿐이다
		return id.isEmpty() ? "unknown" : id;
	}

	@Override
	public Report check(String providerMessageId) {
		JsonNode result = http.get().uri("/messages/v4/list?messageId={id}", providerMessageId)
				.header(HttpHeaders.AUTHORIZATION, authorization()).retrieve().body(JsonNode.class);
		JsonNode message = result == null ? null : result.path("messageList").path(providerMessageId);
		if (message == null || message.isMissingNode()) return new Report(State.WAITING, null, false);
		String code = message.path("statusCode").asString("");
		State state = switch (code) {
			case "4000" -> State.DELIVERED;
			case "", "2000", "3000" -> State.WAITING;
			default -> State.FAILED;
		};
		return new Report(state, code, message.path("voiceReplied").asInt(0) > 0);
	}

	/** 완성형 한글에 없는 글자가 하나라도 있으면 문자 전체가 거절된다. */
	private static String koreanOnly(String text) {
		var encoder = KOREAN.newEncoder();
		var out = new StringBuilder();
		text.codePoints().forEach(c -> {
			String s = Character.toString(c);
			out.append(encoder.canEncode(s) ? s : "?");
		});
		return out.toString();
	}

	private String authorization() {
		String date = Instant.now().toString();
		byte[] random = new byte[16];
		RANDOM.nextBytes(random);
		String salt = HexFormat.of().formatHex(random);
		return "HMAC-SHA256 apiKey=%s, date=%s, salt=%s, signature=%s".formatted(settings.apiKey(), date, salt,
				sign(settings.apiSecret(), date + salt));
	}

	static String sign(String secret, String data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}
}

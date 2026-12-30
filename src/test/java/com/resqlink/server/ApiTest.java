package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.resqlink.server.device.DeviceService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class ApiTest extends TestBase {

	@Autowired JwtEncoder encoder;

	private String signed(String sub, Instant iat, Instant exp, Instant nbf) {
		var claims = JwtClaimsSet.builder().subject(sub).issuedAt(iat).expiresAt(exp);
		if (nbf != null) claims.notBefore(nbf);
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
	}

	private int protectedStatus(String token) {
		return call("GET", "/api/devices", new Account("", "", token), null).status();
	}

	@Test
	void jwtExpirationBoundaryAndIatDriftUseInjectedClock() {
		Instant now = clock.instant();
		assertThat(protectedStatus(signed("1", now.minusSeconds(1), now, null))).isEqualTo(401);
		assertThat(protectedStatus(signed("1", now.minusSeconds(1), now.plusSeconds(1), null))).isEqualTo(200);
		assertThat(protectedStatus(signed("1", now.plusSeconds(60), now.plus(Duration.ofDays(1)), null))).isEqualTo(200);
		assertThat(protectedStatus(signed("1", now.plusSeconds(61), now.plus(Duration.ofDays(1)), null))).isEqualTo(401);
	}

	@Test
	void jwtDurationSubjectAndRequiredClaimsAreChecked() throws Exception {
		Instant now = clock.instant();
		assertThat(protectedStatus(signed("1", now, now.plus(Duration.ofDays(30)), null))).isEqualTo(200);
		assertThat(protectedStatus(signed("1", now, now.plus(Duration.ofDays(30)).plusSeconds(1), null))).isEqualTo(401);
		for (String sub : new String[] {"0", "01", "+1", "-1", " 1", "1 "})
			assertThat(protectedStatus(signed(sub, now, now.plusSeconds(30), null))).as(sub).isEqualTo(401);
		String missingIat = raw(Map.of("sub", "1", "exp", now.plusSeconds(30).getEpochSecond()));
		assertThat(protectedStatus(missingIat)).isEqualTo(401);
		assertThat(protectedStatus(raw(Map.of("sub", "1", "iat", now.getEpochSecond())))).isEqualTo(401);
		assertThat(protectedStatus(signed("1", now, now.plusSeconds(30), now.plusSeconds(1)))).isEqualTo(401);
	}

	@Test
	void jwtSignedWithDifferentKeyIsUnauthorized() {
		Instant now = clock.instant();
		var other = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
				"another-test-secret-that-is-long-enough".getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
		var claims = JwtClaimsSet.builder().subject("1").issuedAt(now).expiresAt(now.plusSeconds(30)).build();
		String token = other.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
		assertThat(protectedStatus(token)).isEqualTo(401);
	}

	private String raw(Map<String, Object> claims) throws Exception {
		String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
		String payloadJson = tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(claims);
		String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
		String input = header + "." + payload;
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec("test-secret-test-secret-test-secret-0000".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		return input + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(input.getBytes(StandardCharsets.US_ASCII)));
	}

	@Autowired
	DeviceService devices;

	@Test
	void 가입하고_로그인하고_조회하고_수정한다() {
		var a = register();
		var login = call("POST", "/api/auth/login", null,
				"{\"phoneNumber\":\"%s\",\"password\":\"password1\"}".formatted(a.phone().replace("-", "")));
		assertThat(login.status()).isEqualTo(200);
		assertThat(login.<String>get("$.userId")).isEqualTo(a.userId());

		var me = call("GET", "/api/users/" + a.userId(), a, null);
		assertThat(me.<String>get("$.data.phoneNumber")).isEqualTo(a.phone());
		assertThat(me.<List<String>>get("$.data.guardians[*].phoneNumber")).containsExactly("010-0000-0001", "02-000-0002");
		assertThat(me.body()).doesNotContain("assword");

		var patch = call("PATCH", "/api/users/" + a.userId(), a,
				"{\"age\":76,\"guardians\":[{\"name\":\"박\",\"phoneNumber\":\"01000000009\",\"relationship\":\"자녀\"}]}");
		assertThat(patch.status()).isEqualTo(200);
		me = call("GET", "/api/users/" + a.userId(), a, null);
		assertThat(me.<Integer>get("$.data.age")).isEqualTo(76);
		assertThat(me.<String>get("$.data.name")).isEqualTo("홍길동");
		assertThat(me.<List<String>>get("$.data.guardians[*].name")).containsExactly("박");
	}

	@Test
	void 같은_번호로는_하이픈이_없어도_다시_가입할_수_없다() {
		var a = register();
		var r = call("POST", "/api/users", null, registration(a.phone().replace("-", "")));
		assertThat(r.status()).isEqualTo(409);
		assertThat(r.<String>get("$.error.code")).isEqualTo("USER_ALREADY_EXISTS");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"\"age\":75|\"age\":131",
			"password1|short",
			"\"name\":\"홍길동\"|\"name\":\"  \"",
			"010-0000-0001|12",
			"02-000-0002|010-0000-0001",
			"010-9999-9999|02-123-4567",
	})
	void 잘못된_입력은_이유와_함께_거절한다(String from, String to) {
		var r = call("POST", "/api/users", null, registration("010-9999-9999").replace(from, to));
		assertThat(r.status()).isEqualTo(400);
		assertThat(r.<Boolean>get("$.success")).isFalse();
		assertThat(r.<String>get("$.error.message")).matches(".*[가-힣].*");
	}

	@Test
	void 보호자_없이는_가입도_수정도_안_된다() {
		var a = register();
		assertThat(call("PATCH", "/api/users/" + a.userId(), a, "{\"guardians\":[]}").status()).isEqualTo(400);
		assertThat(call("POST", "/api/users", null, "{").status()).isEqualTo(400);
	}

	@Test
	void 다섯_번_틀리면_잠기고_5분_뒤에_풀린다() {
		var a = register();
		String wrong = "{\"phoneNumber\":\"%s\",\"password\":\"wrong-one\"}".formatted(a.phone());
		String right = wrong.replace("wrong-one", "password1");
		for (int i = 0; i < 5; i++) assertThat(call("POST", "/api/auth/login", null, wrong).status()).isEqualTo(401);
		assertThat(call("POST", "/api/auth/login", null, right).status()).isEqualTo(429);
		clock.advance(Duration.ofMinutes(6));
		assertThat(call("POST", "/api/auth/login", null, right).status()).isEqualTo(200);
	}

	@Test
	void 토큰이_없으면_401_남의_정보는_403() {
		var a = register();
		var b = register();
		var r = call("GET", "/api/devices", null, null);
		assertThat(r.status()).isEqualTo(401);
		assertThat(r.<String>get("$.error.code")).isEqualTo("UNAUTHORIZED");
		r = call("GET", "/api/devices", new Account("", "", "broken"), null);
		assertThat(r.<String>get("$.error.code")).isEqualTo("UNAUTHORIZED");
		assertThat(call("GET", "/api/users/" + b.userId(), a, null).status()).isEqualTo(403);
		assertThat(call("PATCH", "/api/users/" + b.userId(), a, "{\"age\":1}").status()).isEqualTo(403);
		assertThat(call("GET", "/api/nothing", a, null).status()).isEqualTo(404);
	}

	@Test
	void 장치는_한_사람에게만_연결된다() {
		var a = register();
		var b = register();
		String id = unique("RQ-");
		assertThat(link(a, id).status()).isEqualTo(201);
		assertThat(link(a, id).status()).isEqualTo(200);
		assertThat(link(b, id).<String>get("$.error.code")).isEqualTo("DEVICE_ALREADY_LINKED");
		assertThat(call("GET", "/api/devices/" + id + "/event", b, null).status()).isEqualTo(404);
		assertThat(call("DELETE", "/api/devices/" + id, b, null).status()).isEqualTo(404);
		assertThat(link(a, "bad/id").status()).isEqualTo(400);

		assertThat(call("GET", "/api/devices", a, null).<Object>get("$.data[0].lastSeenAt")).isNull();
		devices.seen(id);
		var list = call("GET", "/api/devices", a, null);
		assertThat(list.<Boolean>get("$.data[0].connected")).isTrue();
		assertThat(list.<String>get("$.data[0].lastSeenAt")).endsWith("+09:00");
	}

	@Test
	void 기록은_최신순으로_나뉘어_오고_새_주인에게는_안_보인다() {
		var a = register();
		String id = unique("RQ-");
		link(a, id);
		for (int i = 0; i < 3; i++) {
			devices.seen(id);
			devices.lost(id);
		}
		var first = call("GET", "/api/devices/" + id + "/event?limit=2", a, null);
		List<String> ids = first.get("$.data[*].eventId");
		assertThat(ids).hasSize(2);
		assertThat(first.<List<String>>get("$.data[*].eventType")).containsOnly("COMMUNICATION_ERROR");
		var rest = call("GET", "/api/devices/" + id + "/event?limit=2&before=" + ids.get(1), a, null);
		assertThat(rest.<List<String>>get("$.data[*].eventId")).hasSize(1).doesNotContainAnyElementsOf(ids);
		assertThat(call("GET", "/api/devices/" + id + "/event?limit=0", a, null).status()).isEqualTo(400);
		assertThat(call("GET", "/api/devices/" + id + "/event?before=x", a, null).status()).isEqualTo(400);

		assertThat(call("DELETE", "/api/devices/" + id, a, null).status()).isEqualTo(200);
		var b = register();
		assertThat(link(b, id).status()).isEqualTo(201);
		assertThat(call("GET", "/api/devices/" + id + "/event", b, null).<List<Object>>get("$.data")).isEmpty();
	}

	@Test
	void 등록_코드를_모르면_장치를_가져갈_수_없다() {
		var a = register();
		String id = unique("RQ-");
		for (String code : new String[] { "", "0000000000000000", pairingCodes.of(id + "x") }) {
			var r = call("POST", "/api/devices", a, "{\"deviceId\":\"%s\",\"name\":\"침실\",\"pairingCode\":\"%s\"}".formatted(id, code));
			assertThat(r.status()).isEqualTo(403);
			assertThat(r.<String>get("$.error.code")).isEqualTo("INVALID_PAIRING_CODE");
		}
		assertThat(call("POST", "/api/devices", a, "{\"deviceId\":\"%s\",\"name\":\"침실\"}".formatted(id)).status()).isEqualTo(400);
		// 앱의 가짜 장치와 배포 스크립트가 같은 값을 쓴다
		assertThat(pairingCodes.of("RQ-0001")).isEqualTo("4cfdb01293816ebb");
	}

	@Test
	void 한_곳에서_로그인을_너무_많이_시도하면_막는다() {
		String client = unique("client-");
		for (int i = 0; i < 30; i++) {
			String body = "{\"phoneNumber\":\"%s\",\"password\":\"x\"}".formatted(unique("0109999"));
			assertThat(call("POST", "/api/auth/login", null, body, client).status()).isEqualTo(401);
		}
		// 앞에 가짜 주소를 붙여도 마지막 값으로 센다
		var r = call("POST", "/api/auth/login", null, "{\"phoneNumber\":\"01012341234\",\"password\":\"x\"}", "1.2.3.4, " + client);
		assertThat(r.status()).isEqualTo(429);
	}

	@Test
	void 큰_요청은_읽지_않고_거절한다() {
		assertThat(call("POST", "/api/users", null, "{\"name\":\"" + "a".repeat(20_000) + "\"}").status()).isEqualTo(413);
	}
}

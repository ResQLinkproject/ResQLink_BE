package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqlink.server.device.DeviceService;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

class ApiTest extends TestBase {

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
}

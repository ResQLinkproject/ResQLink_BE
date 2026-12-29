package com.resqlink.server;

import com.jayway.jsonpath.JsonPath;
import com.resqlink.server.device.PairingCodes;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestBase.Config.class)
abstract class TestBase {

	@TestConfiguration
	static class Config {
		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock();
		}
	}

	record Account(String phone, String userId, String token) {
	}

	record Result(int status, String body) {
		<T> T get(String path) {
			return JsonPath.read(body, path);
		}
	}

	private static final AtomicInteger NEXT = new AtomicInteger(1000);

	@Autowired
	MockMvc mvc;
	@Autowired
	MutableClock clock;
	@Autowired
	PairingCodes pairingCodes;

	static String unique(String prefix) {
		return prefix + NEXT.incrementAndGet();
	}

	static String registration(String phone) {
		return """
				{"name":"홍길동","age":75,"phoneNumber":"%s","password":"password1","address":"대전 유성구",
				 "guardians":[{"name":"김철수","phoneNumber":"010-0000-0001","relationship":"자녀"},
				              {"name":"김영희","phoneNumber":"02-000-0002","relationship":"이웃"}]}""".formatted(phone);
	}

	Account register() {
		String phone = "010-0000-" + NEXT.incrementAndGet();
		var r = call("POST", "/api/users", null, registration(phone));
		if (r.status() != 201) throw new AssertionError(r.toString());
		return new Account(phone, r.get("$.userId"), r.get("$.accessToken"));
	}

	Result link(Account account, String deviceId) {
		return call("POST", "/api/devices", account, "{\"deviceId\":\"%s\",\"name\":\"침실\",\"pairingCode\":\"%s\"}".formatted(deviceId, pairingCodes.of(deviceId)));
	}

	Result call(String method, String path, Account account, String body) {
		return call(method, path, account, body, unique("client-"));
	}

	Result call(String method, String path, Account account, String body, String client) {
		var request = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), path).header("X-Forwarded-For", client);
		if (account != null) request.header("Authorization", "Bearer " + account.token());
		if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
		try {
			MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
			response.setCharacterEncoding("UTF-8");
			return new Result(response.getStatus(), response.getContentAsString());
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}

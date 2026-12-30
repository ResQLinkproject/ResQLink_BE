package com.resqlink.server.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import com.resqlink.server.common.ResqlinkProperties;
import com.resqlink.server.notification.Notification.Channel;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SolapiSenderTest {

	HttpServer server;
	String path, authorization, body, reply;
	int status = 200;
	SolapiSender sender;

	@BeforeEach
	void setUp() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			path = exchange.getRequestURI().toString();
			authorization = exchange.getRequestHeaders().getFirst("Authorization");
			body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			byte[] out = reply.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, out.length);
			exchange.getResponseBody().write(out);
			exchange.close();
		});
		server.start();
		sender = new SolapiSender(properties("key", "secret"));
	}

	ResqlinkProperties properties(String key, String secret) {
		return new ResqlinkProperties(null, null, null, null, null, new ResqlinkProperties.Notify("solapi",
				"http://127.0.0.1:" + server.getAddress().getPort(), key, secret, "02-0000-0000"));
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	Notification message(Channel channel, String text) {
		return new Notification(1L, channel, "김", "01000000001", text, Instant.now());
	}

	@Test
	void 전화는_확인_버튼과_함께_보낸다() {
		reply = "{\"failedMessageList\":[],\"messageList\":[{\"messageId\":\"M1\",\"statusCode\":\"2000\"}]}";
		assertThat(sender.send(message(Channel.CALL, "불이야"))).isEqualTo("M1");
		assertThat(path).isEqualTo("/messages/v4/send-many/detail");
		assertThat((String) JsonPath.read(body, "$.messages[0].type")).isEqualTo("VOICE");
		assertThat((String) JsonPath.read(body, "$.messages[0].from")).isEqualTo("0200000000");
		assertThat((int) JsonPath.read(body, "$.messages[0].voiceOptions.replyRange")).isEqualTo(1);
		var m = Pattern.compile("HMAC-SHA256 apiKey=key, date=(\\S+), salt=(\\w{32}), signature=(\\w{64})").matcher(authorization);
		assertThat(m.matches()).isTrue();
		assertThat(m.group(3)).isEqualTo(SolapiSender.sign("secret", m.group(1) + m.group(2)));
	}

	@Test
	void 문자에_못_쓰는_글자가_있어도_나머지는_보낸다() {
		reply = "{\"failedMessageList\":[],\"messageList\":[{\"messageId\":\"M1\"}]}";
		sender.send(message(Channel.SMS, "홍길동🔥 댁\n경보"));
		assertThat((String) JsonPath.read(body, "$.messages[0].text")).isEqualTo("홍길동? 댁\n경보");
		assertThat((String) JsonPath.read(body, "$.messages[0].type")).isEqualTo("LMS");
	}

	/** 발송에 실패했을 때 로그에 남는 말 */
	private String sendFailure() {
		try {
			sender.send(message(Channel.SMS, "가"));
		}
		catch (RuntimeException e) {
			return NotificationJob.failure(e);
		}
		throw new AssertionError("실패해야 한다");
	}

	@Test
	void 접수_실패와_서버_오류는_예외로_알린다() {
		reply = "{\"failedMessageList\":[{\"statusCode\":\"1062\"}]}";
		assertThat(sendFailure()).isEqualTo("Rejected, SOLAPI 1062");
		reply = "{\"failedMessageList\":[{\"statusCode\":\"to 01000000000\"}]}";
		assertThat(sendFailure()).isEqualTo("Rejected");
		status = 400;
		reply = "{\"errorMessage\":\"01000000000\"}";
		assertThat(sendFailure()).endsWith("HTTP 400").doesNotContain("0100");
		status = 500;
		reply = "{}";
		assertThatThrownBy(() -> sender.send(message(Channel.SMS, "가"))).isInstanceOf(RuntimeException.class);
	}

	@Test
	void 결과_코드를_읽는다() {
		reply = "{\"messageList\":{\"M1\":{\"statusCode\":\"4000\",\"voiceReplied\":1}}}";
		assertThat(sender.check("M1")).isEqualTo(new NotificationSender.Report(NotificationSender.State.DELIVERED, "4000", true));
		reply = "{\"messageList\":{\"M1\":{\"statusCode\":\"3062\",\"voiceReplied\":0}}}";
		assertThat(sender.check("M1").state()).isEqualTo(NotificationSender.State.FAILED);
		reply = "{\"messageList\":{\"M1\":{\"statusCode\":\"3000\"}}}";
		assertThat(sender.check("M1").state()).isEqualTo(NotificationSender.State.WAITING);
		reply = "{\"messageList\":{}}";
		assertThat(sender.check("M1").state()).isEqualTo(NotificationSender.State.WAITING);
	}

	@Test
	void 키가_없으면_시작하지_않는다() {
		assertThatThrownBy(() -> new SolapiSender(properties("", ""))).isInstanceOf(IllegalStateException.class);
	}
}

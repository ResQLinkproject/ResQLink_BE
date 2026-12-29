package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.resqlink.server.mqtt.MqttGateway;
import io.moquette.broker.Server;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** 실제 브로커를 거쳐 장치부터 앱 API까지 확인한다. */
@DirtiesContext
class MqttTest extends TestBase {

	static int port;
	static Server broker;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws Exception {
		port = EmbeddedBroker.freePort();
		broker = EmbeddedBroker.start(port);
		registry.add("resqlink.mqtt.enabled", () -> true);
		registry.add("resqlink.mqtt.port", () -> port);
	}

	@AfterAll
	static void stop() {
		broker.stopServer();
	}

	@Autowired
	MqttGateway gateway;

	Mqtt3AsyncClient connect(String id) {
		var client = MqttClient.builder().useMqttVersion3().identifier(id).serverHost("127.0.0.1").serverPort(port)
				.buildAsync();
		client.connectWith().willPublish().topic("device/" + id + "/availability").qos(MqttQos.AT_LEAST_ONCE).retain(true)
				.payload("{\"status\":0}".getBytes(StandardCharsets.UTF_8)).applyWillPublish().send().join();
		return client;
	}

	void publish(Mqtt3AsyncClient client, String topic, String body) {
		client.publishWith().topic(topic).qos(MqttQos.AT_LEAST_ONCE).payload(body.getBytes(StandardCharsets.UTF_8)).send().join();
	}

	boolean connected(Account a) {
		return call("GET", "/api/devices", a, null).get("$.data[0].connected");
	}

	@Test
	void 접속_경보_응답확인_연결끊김_서버_재연결() throws Exception {
		await().until(() -> gateway.connectedSince().isPresent());
		var account = register();
		String id = unique("RQ-");
		link(account, id);

		var device = connect(id);
		BlockingQueue<String> acks = new LinkedBlockingQueue<>();
		device.subscribeWith().topicFilter("alarm/" + id + "/+/ack").qos(MqttQos.AT_LEAST_ONCE)
				.callback(m -> acks.add(m.getTopic() + " " + new String(m.getPayloadAsBytes(), StandardCharsets.UTF_8)))
				.send().join();
		publish(device, "device/" + id + "/availability", "{\"status\":1}");
		await().until(() -> connected(account));

		publish(device, "alarm/" + id + "/detected",
				"{\"messageId\":\"m1\",\"alarmId\":\"A1\",\"detectedAt\":\"%s\"}".formatted(clock.instant()));
		assertThat(acks.poll(5, TimeUnit.SECONDS)).startsWith("alarm/" + id + "/detected/ack ").contains("\"m1\"", "true");
		publish(device, "alarm/" + id + "/timeout", "{\"messageId\":\"m2\",\"alarmId\":\"A1\",\"pressCount\":0}");
		assertThat(acks.poll(5, TimeUnit.SECONDS)).contains("timeout/ack", "\"m2\"", "true");

		// 브로커가 재시작해도 서버가 스스로 다시 붙는다
		broker.stopServer();
		await().until(() -> gateway.connectedSince().isEmpty());
		broker = EmbeddedBroker.start(port);
		await().atMost(Duration.ofSeconds(40)).until(() -> gateway.connectedSince().isPresent());

		var again = connect(id);
		publish(again, "device/" + id + "/heartbeat", "{}");
		await().until(() -> connected(account));
		publish(again, "device/" + id + "/availability", "{\"status\":0}");
		await().until(() -> !connected(account));
		assertThat(call("GET", "/api/devices/" + id + "/event", account, null).<List<String>>get("$.data[*].eventType"))
				.containsExactly("COMMUNICATION_ERROR", "GUARDIAN_NOTIFIED", "EMERGENCY_REPORT_SIMULATED", "NO_RESPONSE", "ALARM_DETECTED");

		// 소식 없이 3분이 지나면 끊긴 것으로 본다
		publish(again, "device/" + id + "/heartbeat", "{}");
		await().until(() -> connected(account));
		clock.advance(Duration.ofMinutes(4));
		await().atMost(Duration.ofSeconds(15)).until(() -> !connected(account));
		again.disconnect().join();
	}
}

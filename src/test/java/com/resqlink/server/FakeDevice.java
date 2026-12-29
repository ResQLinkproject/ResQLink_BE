package com.resqlink.server;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Scanner;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** 하드웨어 없이 서버를 시험하는 가짜 장치. 서버 주소는 RESQLINK_MQTT_* 환경 변수로 바꾼다. */
public class FakeDevice {

	private final String id;
	private final Mqtt3AsyncClient client;
	private String alarmId;
	private int presses;

	FakeDevice(String id) {
		this.id = id;
		var builder = MqttClient.builder().useMqttVersion3().identifier(id)
				.serverHost(env("RESQLINK_MQTT_HOST", "127.0.0.1"))
				.serverPort(Integer.parseInt(env("RESQLINK_MQTT_PORT", "1883"))).automaticReconnectWithDefaultConfig();
		String password = env("RESQLINK_MQTT_PASSWORD", "");
		if (!password.isEmpty()) {
			builder.simpleAuth().username(id).password(password.getBytes(StandardCharsets.UTF_8)).applySimpleAuth();
		}
		if (env("RESQLINK_MQTT_TLS", "false").equals("true")) builder.sslWithDefaultConfig();
		client = builder.buildAsync();
	}

	private static String env(String name, String fallback) {
		String value = System.getenv(name);
		return value == null || value.isEmpty() ? fallback : value;
	}

	private void publish(String topic, String body, boolean retain) {
		client.publishWith().topic(topic).qos(MqttQos.AT_LEAST_ONCE).retain(retain)
				.payload(body.getBytes(StandardCharsets.UTF_8)).send().join();
	}

	private void alarm(String kind, String fields) {
		publish("alarm/" + id + "/" + kind,
				"{\"messageId\":\"%s\",\"alarmId\":\"%s\",%s}".formatted(UUID.randomUUID(), alarmId, fields), false);
	}

	private static String now() {
		return OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
	}

	void run() {
		client.connectWith().willPublish().topic("device/" + id + "/availability").qos(MqttQos.AT_LEAST_ONCE).retain(true)
				.payload("{\"status\":0}".getBytes(StandardCharsets.UTF_8)).applyWillPublish().send().join();
		client.subscribeWith().topicFilter("alarm/" + id + "/+/ack").qos(MqttQos.AT_LEAST_ONCE)
				.callback(m -> System.out.println("  서버: " + m.getTopic() + " " + new String(m.getPayloadAsBytes(), StandardCharsets.UTF_8)))
				.send().join();
		publish("device/" + id + "/availability", "{\"status\":1}", true);
		publish("device/" + id + "/status", "{\"microphone\":1,\"speaker\":1,\"led\":1,\"button\":1,\"checkedAt\":\"%s\"}".formatted(now()), true);
		var heartbeat = Executors.newSingleThreadScheduledExecutor();
		heartbeat.scheduleAtFixedRate(() -> publish("device/" + id + "/heartbeat", "{\"sentAt\":\"%s\"}".formatted(now()), false), 0, 60, TimeUnit.SECONDS);
		System.out.println(id + " 연결됨. 명령: alarm(경보) press(버튼) timeout(20초 지남) battery(배터리 15%) quit");
		var in = new Scanner(System.in);
		loop: while (in.hasNextLine()) {
			String command = in.nextLine().trim();
			if (alarmId == null && (command.equals("press") || command.equals("timeout"))) {
				System.out.println("먼저 alarm을 입력하세요.");
				continue;
			}
			switch (command) {
				case "alarm" -> {
					alarmId = UUID.randomUUID().toString();
					presses = 0;
					alarm("detected", "\"detectedAt\":\"%s\"".formatted(now()));
				}
				case "press" -> alarm("response", "\"pressCount\":%d,\"respondedAt\":\"%s\"".formatted(++presses, now()));
				case "timeout" -> alarm("timeout", "\"pressCount\":%d,\"timeoutAt\":\"%s\"".formatted(presses, now()));
				case "battery" -> publish("device/" + id + "/battery", "{\"batteryLevel\":15,\"powerSource\":\"BATTERY\",\"isCharging\":false,\"checkedAt\":\"%s\"}".formatted(now()), true);
				case "quit" -> { break loop; }
				default -> System.out.println("모르는 명령입니다.");
			}
		}
		publish("device/" + id + "/availability", "{\"status\":0}", true);
		heartbeat.shutdownNow();
		client.disconnect().join();
	}

	public static void main(String[] args) {
		new FakeDevice(args.length > 0 ? args[0] : "RQ-0001").run();
		System.exit(0);
	}
}

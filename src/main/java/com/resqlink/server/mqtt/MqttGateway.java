package com.resqlink.server.mqtt;

import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.MqttGlobalPublishFilter;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import com.hivemq.client.mqtt.mqtt3.message.subscribe.Mqtt3Subscription;
import com.resqlink.server.common.ResqlinkProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/** 브로커 연결. 서버가 잠시 꺼져도 QoS 1 메시지를 브로커가 보관하도록 세션을 유지한다. */
@Component
@ConditionalOnBooleanProperty("resqlink.mqtt.enabled")
public class MqttGateway implements SmartLifecycle {

	private static final Logger log = LoggerFactory.getLogger(MqttGateway.class);

	private final ResqlinkProperties.Mqtt settings;
	private final DeviceMessageHandler handler;
	private final Clock clock;
	private Mqtt3AsyncClient client;
	/** 한 장치의 메시지를 받은 순서대로 처리한다. */
	private ExecutorService worker;
	private volatile Instant connectedSince;

	MqttGateway(ResqlinkProperties properties, DeviceMessageHandler handler, Clock clock) {
		this.settings = properties.mqtt();
		this.handler = handler;
		this.clock = clock;
	}

	public Optional<Instant> connectedSince() {
		return Optional.ofNullable(connectedSince);
	}

	@Override
	public void start() {
		worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("mqtt-worker").factory());
		var builder = MqttClient.builder().useMqttVersion3().identifier("resqlink-server")
				.serverHost(settings.host()).serverPort(settings.port())
				.automaticReconnect().maxDelay(30, TimeUnit.SECONDS).applyAutomaticReconnect()
				.addConnectedListener(context -> subscribe())
				.addDisconnectedListener(context -> {
					connectedSince = null;
					log.warn("MQTT 연결 끊김: {}", context.getCause().getMessage());
				});
		if (settings.username() != null && !settings.username().isEmpty()) {
			builder.simpleAuth().username(settings.username())
					.password(settings.password().getBytes(StandardCharsets.UTF_8)).applySimpleAuth();
		}
		client = builder.buildAsync();
		client.publishes(MqttGlobalPublishFilter.ALL, this::receive, worker, true);
		client.connectWith().cleanSession(false).keepAlive(30).send();
	}

	private void subscribe() {
		var alarmTopics = Stream.of("detected", "response", "timeout").map(k -> subscription("alarm/+/" + k, MqttQos.AT_LEAST_ONCE));
		var deviceTopics = Stream.of("status", "battery", "availability").map(k -> subscription("device/+/" + k, MqttQos.AT_LEAST_ONCE));
		var heartbeat = Stream.of(subscription("device/+/heartbeat", MqttQos.AT_MOST_ONCE));
		client.subscribeWith().addSubscriptions(Stream.of(alarmTopics, deviceTopics, heartbeat).flatMap(s -> s)).send()
				.whenComplete((ack, e) -> {
					if (e == null) {
						connectedSince = clock.instant();
						log.info("MQTT 연결됨");
					}
					else {
						log.error("MQTT 구독 실패", e);
					}
				});
	}

	private static Mqtt3Subscription subscription(String filter, MqttQos qos) {
		return Mqtt3Subscription.builder().topicFilter(filter).qos(qos).build();
	}

	private void receive(Mqtt3Publish message) {
		String topic = message.getTopic().toString();
		try {
			handler.handle(topic, message.getPayloadAsBytes(), message.isRetain()).ifPresent(ack -> client.publishWith()
					.topic(topic + "/ack").qos(MqttQos.AT_LEAST_ONCE).payload(ack).send().whenComplete((r, e) -> {
						if (e != null) log.warn("ack 전송 실패: {}", topic, e);
					}));
		}
		catch (RuntimeException e) {
			log.error("메시지 처리 실패: {}", topic, e);
		}
		finally {
			// 처리가 끝난 뒤에 확인해야, 처리 중 서버가 꺼지면 브로커가 다시 보내준다
			message.acknowledge();
		}
	}

	@Override
	public void stop() {
		worker.shutdown();
		try {
			if (!worker.awaitTermination(5, TimeUnit.SECONDS)) worker.shutdownNow();
			client.disconnect().get(3, TimeUnit.SECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		catch (Exception e) {
			log.debug("이미 끊긴 연결", e);
		}
		client = null;
	}

	@Override
	public boolean isRunning() {
		return client != null;
	}
}

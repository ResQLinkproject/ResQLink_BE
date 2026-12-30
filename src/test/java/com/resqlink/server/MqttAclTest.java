package com.resqlink.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class MqttAclTest {

	@Test
	void aclMatchesDeviceAndServerTopicDirections() throws Exception {
		String acl = Files.readString(Path.of("deploy/mosquitto.acl"));
		String gateway = Files.readString(Path.of("src/main/java/com/resqlink/server/mqtt/MqttGateway.java"));
		String fake = Files.readString(Path.of("src/test/java/com/resqlink/server/FakeDevice.java"));
		List<String> alarm = List.of("detected", "response", "timeout");
		List<String> device = List.of("status", "battery", "heartbeat", "availability");
		for (String kind : alarm) {
			assertThat(acl).contains("pattern write alarm/%u/" + kind, "pattern read alarm/%u/" + kind + "/ack",
					"topic read alarm/+/" + kind);
			assertThat(gateway).contains("\"" + kind + "\"");
		}
		for (String kind : device) {
			assertThat(acl).contains("pattern write device/%u/" + kind, "topic read device/+/" + kind);
			if (kind.equals("heartbeat")) assertThat(gateway).contains("device/+/heartbeat");
			else assertThat(gateway).contains("\"" + kind + "\"");
		}
		assertThat(acl).contains("topic write alarm/+/detected/ack", "topic write alarm/+/response/ack",
				"topic write alarm/+/timeout/ack").doesNotContain("readwrite", "alarm/#", "device/#");
		assertThat(fake).contains("topicFilter(\"alarm/\" + id + \"/+/ack\")",
				"topic(\"device/\" + id + \"/availability\")");
	}
}

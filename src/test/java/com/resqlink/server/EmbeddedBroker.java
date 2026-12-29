package com.resqlink.server;

import io.moquette.broker.Server;
import io.moquette.broker.config.MemoryConfig;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.Properties;

/** 테스트와 PC 실행에서 Mosquitto를 대신한다. */
final class EmbeddedBroker {

	private EmbeddedBroker() {
	}

	static int freePort() throws IOException {
		try (var socket = new ServerSocket(0)) {
			return socket.getLocalPort();
		}
	}

	static Server start(int port) throws IOException {
		var p = new Properties();
		p.setProperty("host", "127.0.0.1");
		p.setProperty("port", Integer.toString(port));
		p.setProperty("allow_anonymous", "true");
		p.setProperty("persistence_enabled", "false");
		p.setProperty("telemetry_enabled", "false");
		var server = new Server();
		server.startServer(new MemoryConfig(p));
		return server;
	}
}

package com.resqlink.server;

import org.springframework.boot.builder.SpringApplicationBuilder;

/** DB와 브로커 설치 없이 PC에서 실행한다: ./gradlew bootTestRun */
public class LocalServer {

	public static void main(String[] args) throws Exception {
		EmbeddedBroker.start(1883);
		new SpringApplicationBuilder(ResqlinkServerApplication.class).profiles("test")
				.run("--resqlink.mqtt.enabled=true", "--spring.datasource.url=jdbc:h2:file:./.local/resqlink;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH");
	}
}

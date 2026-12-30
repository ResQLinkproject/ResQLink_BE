package com.resqlink.server.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.resqlink.server.common.ErrorBody;
import com.resqlink.server.common.ErrorCode;
import com.resqlink.server.common.ResqlinkProperties;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

@Configuration
class SecurityConfig {

	@Bean
	SecurityFilterChain api(HttpSecurity http, JsonMapper json) throws Exception {
		AuthenticationEntryPoint unauthorized = (request, response, e) -> write(json, response, 401, ErrorCode.UNAUTHORIZED);
		return http
				// 쿠키를 쓰지 않는 토큰 인증이라 CSRF 대상이 아니다
				.csrf(AbstractHttpConfigurer::disable)
				.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(a -> a
						.requestMatchers(HttpMethod.POST, "/api/users", "/api/auth/login").permitAll()
						.requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
						.requestMatchers("/error").permitAll()
						.anyRequest().authenticated())
				.oauth2ResourceServer(o -> o.jwt(j -> { }).authenticationEntryPoint(unauthorized))
				.exceptionHandling(e -> e.authenticationEntryPoint(unauthorized)
						.accessDeniedHandler((request, response, x) -> write(json, response, 403, ErrorCode.FORBIDDEN)))
				.build();
	}

	private static void write(JsonMapper json, HttpServletResponse response, int status, ErrorCode code)
			throws IOException {
		response.setStatus(status);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getOutputStream().write(json.writeValueAsBytes(ErrorBody.of(code)));
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	JwtEncoder jwtEncoder(ResqlinkProperties properties) {
		return new NimbusJwtEncoder(new ImmutableSecret<>(key(properties)));
	}

	@Bean
	JwtDecoder jwtDecoder(ResqlinkProperties properties, Clock clock) {
		var decoder = NimbusJwtDecoder.withSecretKey(key(properties)).macAlgorithm(MacAlgorithm.HS256).build();
		var defaults = MappedJwtClaimSetConverter.withDefaults(Map.of());
		decoder.setClaimSetConverter(claims -> {
			// 기본 변환기는 빠진 iat를 스스로 채우므로 그 전에 확인한다
			if (claims.get("iat") == null || claims.get("exp") == null) throw new BadJwtException("iat 또는 exp 없음");
			return defaults.convert(claims);
		});
		decoder.setJwtValidator(jwt -> isValid(jwt, clock.instant(), properties.jwtTtl())
				? OAuth2TokenValidatorResult.success()
				: OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token")));
		return decoder;
	}

	private static boolean isValid(Jwt jwt, Instant now, Duration ttl) {
		Instant issued = jwt.getIssuedAt();
		Instant expires = jwt.getExpiresAt();
		return now.isBefore(expires)
				// 서버 시계가 살짝 되돌려져도 방금 로그인한 사람이 쫓겨나지 않게 한다
				&& !issued.isAfter(now.plusSeconds(60))
				&& expires.isAfter(issued)
				&& !expires.isAfter(issued.plus(ttl))
				&& (jwt.getNotBefore() == null || !now.isBefore(jwt.getNotBefore()))
				&& isUserId(jwt.getSubject());
	}

	private static boolean isUserId(String subject) {
		if (subject == null || !subject.matches("[1-9][0-9]{0,18}")) return false;
		try {
			Long.parseLong(subject);
			return true;
		}
		catch (NumberFormatException e) {
			return false;
		}
	}

	private static SecretKey key(ResqlinkProperties properties) {
		return new SecretKeySpec(properties.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}
}

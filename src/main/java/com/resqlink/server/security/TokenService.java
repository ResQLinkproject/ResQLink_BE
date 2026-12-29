package com.resqlink.server.security;

import com.resqlink.server.common.ResqlinkProperties;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

	private final JwtEncoder encoder;
	private final ResqlinkProperties properties;
	private final Clock clock;

	TokenService(JwtEncoder encoder, ResqlinkProperties properties, Clock clock) {
		this.encoder = encoder;
		this.properties = properties;
		this.clock = clock;
	}

	public String issue(long userId) {
		Instant now = clock.instant();
		var claims = JwtClaimsSet.builder().subject(Long.toString(userId)).issuedAt(now)
				.expiresAt(now.plus(properties.jwtTtl())).build();
		var header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}
}

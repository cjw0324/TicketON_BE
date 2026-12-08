package org.codenbug.common.util;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

/**
 * 서비스 자체 액세스 토큰(HS256). 구글 로그인 성공 시 main-server가 발급하고, main/queue 서버가 검증한다.
 * subject = userId, role 클레임 하나만 담는다.
 */
@Component
public class JwtConfig {

	private final Key key;
	private final long expirationMillis;

	public JwtConfig(@Value("${jwt.secret}") String secret, @Value("${jwt.expiration}") long expirationMillis) {
		this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
		this.expirationMillis = expirationMillis;
	}

	public record TokenClaims(Long userId, String role) {
	}

	public String generateAccessToken(Long userId, String role) {
		long now = System.currentTimeMillis();
		return Jwts.builder()
			.setSubject(String.valueOf(userId))
			.claim("role", role)
			.setIssuedAt(new Date(now))
			.setExpiration(new Date(now + expirationMillis))
			.signWith(key, SignatureAlgorithm.HS256)
			.compact();
	}

	/** 서명과 만료가 유효하면 클레임, 아니면 empty */
	public Optional<TokenClaims> parse(String token) {
		try {
			Claims claims = Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token).getBody();
			String role = claims.get("role", String.class);
			if (claims.getSubject() == null || role == null) {
				return Optional.empty();
			}
			return Optional.of(new TokenClaims(Long.valueOf(claims.getSubject()), role));
		} catch (JwtException | IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	public long getExpirationMillis() {
		return expirationMillis;
	}
}

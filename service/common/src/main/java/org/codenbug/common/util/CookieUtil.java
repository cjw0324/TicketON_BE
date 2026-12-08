package org.codenbug.common.util;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 액세스 토큰 쿠키(HttpOnly) 읽기/쓰기 */
@Component
public class CookieUtil {

	public static final String ACCESS_TOKEN = "accessToken";

	private final String domain;
	private final boolean secure;

	public CookieUtil(@Value("${cookie.domain:}") String domain, @Value("${cookie.secure:false}") boolean secure) {
		// 브라우저는 Domain=localhost 를 거부하므로 로컬에서는 도메인을 지정하지 않는다
		this.domain = (domain == null || domain.isBlank() || domain.equals("localhost")) ? null : domain;
		this.secure = secure;
	}

	public void setAccessToken(HttpServletResponse response, String token, Duration maxAge) {
		response.addHeader(HttpHeaders.SET_COOKIE, build(token, maxAge).toString());
	}

	public void clearAccessToken(HttpServletResponse response) {
		response.addHeader(HttpHeaders.SET_COOKIE, build("", Duration.ZERO).toString());
	}

	public String getAccessToken(HttpServletRequest request) {
		if (request.getCookies() == null) {
			return null;
		}
		for (Cookie cookie : request.getCookies()) {
			if (ACCESS_TOKEN.equals(cookie.getName())) {
				return cookie.getValue();
			}
		}
		return null;
	}

	private ResponseCookie build(String value, Duration maxAge) {
		ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(ACCESS_TOKEN, value)
			.httpOnly(true)
			.secure(secure)
			.sameSite("Lax")
			.path("/")
			.maxAge(maxAge);
		if (domain != null) {
			builder.domain(domain);
		}
		return builder.build();
	}
}

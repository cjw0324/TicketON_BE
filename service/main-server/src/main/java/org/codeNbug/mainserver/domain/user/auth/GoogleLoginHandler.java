package org.codeNbug.mainserver.domain.user.auth;

import java.io.IOException;
import java.time.Duration;

import org.codenbug.common.util.CookieUtil;
import org.codenbug.common.util.JwtConfig;
import org.codenbug.user.domain.user.entity.User;
import org.codenbug.user.domain.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 구글 OIDC 로그인 결과 처리.
 * Spring Security가 code 교환과 ID 토큰 검증(서명, iss, aud, exp, nonce)을 마친 뒤 호출된다.
 * 성공: 사용자 조회/생성 → 자체 JWT를 HttpOnly 쿠키로 발급 → 프론트 /auth/callback 으로 이동
 * 실패: 프론트 /auth?error=login_failed 로 이동
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GoogleLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

	private final UserRepository userRepository;
	private final JwtConfig jwtConfig;
	private final CookieUtil cookieUtil;

	@Value("${app.frontend-url}")
	private String frontendUrl;

	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
		Authentication authentication) throws IOException {
		OidcUser oidcUser = (OidcUser)authentication.getPrincipal();
		if (!Boolean.TRUE.equals(oidcUser.getEmailVerified())) {
			log.warn("이메일 미인증 구글 계정 로그인 거부: sub={}", oidcUser.getSubject());
			finish(request, response, "/auth?error=email_not_verified");
			return;
		}

		User user = userRepository.findByGoogleSub(oidcUser.getSubject())
			.map(existing -> syncEmail(existing, oidcUser.getEmail()))
			.orElseGet(() -> userRepository.save(
				User.fromGoogle(oidcUser.getSubject(), oidcUser.getEmail(), oidcUser.getFullName())));

		String token = jwtConfig.generateAccessToken(user.getUserId(), user.getRole());
		cookieUtil.setAccessToken(response, token, Duration.ofMillis(jwtConfig.getExpirationMillis()));
		finish(request, response, "/auth/callback");
	}

	@Override
	public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
		AuthenticationException exception) throws IOException {
		log.warn("구글 로그인 실패: {}", exception.getMessage());
		finish(request, response, "/auth?error=login_failed");
	}

	private User syncEmail(User user, String email) {
		if (email != null && !email.equals(user.getEmail())) {
			user.changeEmail(email);
			return userRepository.save(user);
		}
		return user;
	}

	/** 로그인 왕복용 세션(state, nonce 보관)은 더 쓰지 않으므로 지운다 */
	private void finish(HttpServletRequest request, HttpServletResponse response, String path) throws IOException {
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		response.sendRedirect(frontendUrl + path);
	}
}

package org.codeNbug.mainserver.domain.user.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.codenbug.common.util.CookieUtil;
import org.codenbug.common.util.JwtConfig;
import org.codenbug.user.domain.user.entity.User;
import org.codenbug.user.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.util.ReflectionTestUtils;

class GoogleLoginHandlerTest {

	private static final String SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

	private UserRepository userRepository;
	private JwtConfig jwtConfig;
	private GoogleLoginHandler handler;

	@BeforeEach
	void setUp() {
		userRepository = mock(UserRepository.class);
		jwtConfig = new JwtConfig(SECRET, 60_000);
		handler = new GoogleLoginHandler(userRepository, jwtConfig, new CookieUtil("localhost", false));
		ReflectionTestUtils.setField(handler, "frontendUrl", "https://localhost:3001");
	}

	private TestingAuthenticationToken googleLogin(String sub, String email, boolean emailVerified) {
		OidcIdToken idToken = new OidcIdToken("id-token", Instant.now(), Instant.now().plusSeconds(60),
			Map.of("sub", sub, "email", email, "email_verified", emailVerified, "name", "김하늘"));
		return new TestingAuthenticationToken(new DefaultOidcUser(List.of(), idToken), null);
	}

	@Test
	void 처음_로그인하면_사용자를_만들고_JWT_쿠키를_발급한다() throws Exception {
		when(userRepository.findByGoogleSub("sub-1")).thenReturn(Optional.empty());
		when(userRepository.save(any())).thenAnswer(inv -> {
			User u = inv.getArgument(0);
			ReflectionTestUtils.setField(u, "userId", 7L);
			return u;
		});
		var request = new MockHttpServletRequest();
		request.getSession(true);
		var response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(request, response, googleLogin("sub-1", "a@gmail.com", true));

		verify(userRepository).save(argThat(u -> u.getGoogleSub().equals("sub-1")
			&& u.getEmail().equals("a@gmail.com") && u.getRole().equals("ROLE_USER")));
		assertThat(response.getRedirectedUrl()).isEqualTo("https://localhost:3001/auth/callback");
		String setCookie = response.getHeader("Set-Cookie");
		assertThat(setCookie).startsWith("accessToken=").contains("HttpOnly").contains("SameSite=Lax");
		String token = setCookie.substring("accessToken=".length(), setCookie.indexOf(';'));
		assertThat(jwtConfig.parse(token)).contains(new JwtConfig.TokenClaims(7L, "ROLE_USER"));
		assertThat(request.getSession(false)).isNull(); // state/nonce 세션 정리
	}

	@Test
	void 기존_사용자는_역할을_유지하고_바뀐_이메일만_반영한다() throws Exception {
		User existing = User.builder().userId(3L).googleSub("sub-1").email("old@gmail.com").role("ROLE_ADMIN").build();
		when(userRepository.findByGoogleSub("sub-1")).thenReturn(Optional.of(existing));
		when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		var response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(new MockHttpServletRequest(), response, googleLogin("sub-1", "new@gmail.com", true));

		assertThat(existing.getEmail()).isEqualTo("new@gmail.com");
		String setCookie = response.getHeader("Set-Cookie");
		String token = setCookie.substring("accessToken=".length(), setCookie.indexOf(';'));
		assertThat(jwtConfig.parse(token)).contains(new JwtConfig.TokenClaims(3L, "ROLE_ADMIN"));
	}

	@Test
	void 이메일_미인증_계정은_거부한다() throws Exception {
		var response = new MockHttpServletResponse();

		handler.onAuthenticationSuccess(new MockHttpServletRequest(), response, googleLogin("sub-1", "a@gmail.com", false));

		assertThat(response.getRedirectedUrl()).isEqualTo("https://localhost:3001/auth?error=email_not_verified");
		assertThat(response.getHeader("Set-Cookie")).isNull();
		verify(userRepository, never()).save(any());
	}

	@Test
	void 위조되거나_만료된_토큰은_거부한다() {
		String token = jwtConfig.generateAccessToken(1L, "ROLE_USER");
		assertThat(jwtConfig.parse(token)).isPresent();
		assertThat(jwtConfig.parse(token.substring(0, token.length() - 2) + "xx")).isEmpty();
		assertThat(new JwtConfig(SECRET.replace('0', '9'), 60_000).parse(token)).isEmpty();
		assertThat(new JwtConfig(SECRET, -1_000).parse(new JwtConfig(SECRET, -1_000).generateAccessToken(1L, "ROLE_USER"))).isEmpty();
		assertThat(jwtConfig.parse("not-a-jwt")).isEmpty();
	}
}

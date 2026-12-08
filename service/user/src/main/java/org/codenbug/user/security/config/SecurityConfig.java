package org.codenbug.user.security.config;

import java.util.List;

import org.codenbug.user.security.filter.JwtAuthenticationFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import lombok.RequiredArgsConstructor;

/**
 * main-server, queue-server 공용 보안 설정.
 * - API 인증: 자체 JWT (JwtAuthenticationFilter), 세션 없음
 * - 로그인: 구글 OIDC. ClientRegistrationRepository가 있는 서버(main-server)에서만 켜진다.
 *   GET /oauth2/authorization/google → 구글 → GET /auth/google/callback (code 교환, ID 토큰 검증) → 성공 핸들러가 JWT 쿠키 발급
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final CorsProperties corsProperties;

	@Bean
	public SecurityFilterChain securityFilterChain(
		HttpSecurity http,
		ObjectProvider<ClientRegistrationRepository> clientRegistrations,
		ObjectProvider<AuthenticationSuccessHandler> loginSuccessHandler,
		ObjectProvider<AuthenticationFailureHandler> loginFailureHandler
	) throws Exception {
		http
			.csrf(AbstractHttpConfigurer::disable)
			.cors(cors -> cors.configurationSource(corsConfigurationSource()))
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			// 구글 로그인 왕복 동안의 state/nonce만 세션에 잠깐 저장되고, 인증 상태는 JWT로만 유지한다
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(authorize -> authorize
				.requestMatchers("/oauth2/**", "/auth/*/callback", "/admin/login").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/users/logout").permitAll()
				.requestMatchers("/actuator/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/events").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/events/categories").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/events/{id}/seats").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/events/recommend").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/events/{id}").permitAll()
				.requestMatchers(HttpMethod.PATCH, "/api/v1/events/view").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/events/{id}/tickets/waiting").permitAll()
				.requestMatchers("/api/v1/manager/**").permitAll()
				.requestMatchers("/webhook/**").permitAll()
				.requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
				.requestMatchers("/imgs/**").permitAll()
				.requestMatchers(HttpMethod.GET, "/api/v1/images/**").permitAll()
				.anyRequest().authenticated())
			.exceptionHandling(exceptionHandling -> exceptionHandling
				.authenticationEntryPoint((request, response, authException) -> {
					// 관리자 화면(서버 렌더링)은 로그인 안내 페이지로 보낸다
					if (request.getRequestURI().startsWith("/admin")) {
						response.sendRedirect("/admin/login");
						return;
					}
					writeJson(response, HttpStatus.UNAUTHORIZED, "401-UNAUTHORIZED", "인증 정보가 필요합니다.");
				})
				.accessDeniedHandler((request, response, accessDeniedException) ->
					writeJson(response, HttpStatus.FORBIDDEN, "403-FORBIDDEN", "접근 권한이 없습니다.")))
			.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

		if (clientRegistrations.getIfAvailable() != null) {
			http.oauth2Login(oauth2 -> oauth2
				.redirectionEndpoint(redirection -> redirection.baseUri("/auth/*/callback"))
				.successHandler(loginSuccessHandler.getObject())
				.failureHandler(loginFailureHandler.getObject()));
		}
		return http.build();
	}

	@Bean
	public CorsConfigurationSource corsConfigurationSource() {
		CorsConfiguration configuration = new CorsConfiguration();
		List<String> allowedOrigins = corsProperties.getAllowedOrigins();
		configuration.setAllowedOriginPatterns(allowedOrigins == null ? List.of() : allowedOrigins);
		configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With", "Accept", "Origin"));
		configuration.setAllowCredentials(true);
		configuration.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}

	private static void writeJson(jakarta.servlet.http.HttpServletResponse response, HttpStatus status, String code,
		String msg) throws java.io.IOException {
		response.setStatus(status.value());
		response.setContentType("application/json;charset=UTF-8");
		response.getWriter().write("{\"code\":\"" + code + "\",\"msg\":\"" + msg + "\"}");
	}
}

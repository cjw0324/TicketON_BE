package org.codenbug.user.security.filter;

import java.io.IOException;
import java.util.List;

import org.codenbug.common.util.CookieUtil;
import org.codenbug.common.util.JwtConfig;
import org.codenbug.user.security.principal.AuthUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Authorization: Bearer 헤더 또는 accessToken 쿠키의 JWT를 검증해 SecurityContext에 AuthUser를 넣는다.
 * 토큰이 없거나 무효면 비로그인으로 진행하고, 접근 제어는 SecurityConfig/@RoleRequired가 맡는다.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private final JwtConfig jwtConfig;
	private final CookieUtil cookieUtil;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws ServletException, IOException {
		String token = extractToken(request);
		if (token != null) {
			jwtConfig.parse(token).ifPresent(claims -> {
				AuthUser user = new AuthUser(claims.userId(), claims.role());
				SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
					user, null, List.of(new SimpleGrantedAuthority(claims.role()))));
			});
		}
		chain.doFilter(request, response);
	}

	private String extractToken(HttpServletRequest request) {
		String header = request.getHeader("Authorization");
		if (header != null && header.startsWith("Bearer ")) {
			return header.substring(7);
		}
		return cookieUtil.getAccessToken(request);
	}
}

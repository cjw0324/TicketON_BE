package org.codeNbug.mainserver.global.util;

import org.codenbug.user.security.exception.AuthenticationFailedException;
import org.codenbug.user.security.principal.AuthUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 현재 요청의 로그인 사용자 (JwtAuthenticationFilter가 넣은 AuthUser) */
public final class SecurityUtil {

	private SecurityUtil() {
	}

	public static Long getCurrentUserId() {
		return getCurrentAuthUser().userId();
	}

	public static AuthUser getCurrentAuthUser() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof AuthUser user)) {
			throw new AuthenticationFailedException("인증된 사용자를 찾을 수 없습니다.");
		}
		return user;
	}
}

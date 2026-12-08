package org.codenbug.user.security.principal;

import java.security.Principal;

/** 액세스 토큰에서 복원한 로그인 사용자 (DB 조회 없음) */
public record AuthUser(Long userId, String role) implements Principal {
	@Override
	public String getName() {
		return String.valueOf(userId);
	}
}

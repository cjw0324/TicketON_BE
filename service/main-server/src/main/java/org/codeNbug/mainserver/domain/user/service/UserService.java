package org.codeNbug.mainserver.domain.user.service;

import org.codeNbug.mainserver.domain.user.dto.request.UserUpdateRequest;
import org.codeNbug.mainserver.domain.user.dto.response.UserProfileResponse;
import org.codenbug.user.domain.user.entity.User;
import org.codenbug.user.domain.user.repository.UserRepository;
import org.codenbug.user.security.exception.AuthenticationFailedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserService {

	private final UserRepository userRepository;

	@Transactional(readOnly = true)
	public UserProfileResponse getProfile(Long userId) {
		return UserProfileResponse.fromEntity(find(userId));
	}

	@Transactional
	public UserProfileResponse updateProfile(Long userId, UserUpdateRequest request) {
		User user = find(userId);
		user.update(request.getName(), request.getAge(), request.getSex(), request.getPhoneNum(), request.getLocation());
		return UserProfileResponse.fromEntity(user);
	}

	private User find(Long userId) {
		// 토큰은 유효하지만 DB에서 지워진 사용자
		return userRepository.findById(userId)
			.orElseThrow(() -> new AuthenticationFailedException("사용자를 찾을 수 없습니다. 다시 로그인해 주세요."));
	}
}

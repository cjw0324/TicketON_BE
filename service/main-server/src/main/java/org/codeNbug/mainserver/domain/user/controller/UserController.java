package org.codeNbug.mainserver.domain.user.controller;

import org.codeNbug.mainserver.domain.purchase.dto.PurchaseHistoryDetailResponse;
import org.codeNbug.mainserver.domain.purchase.dto.PurchaseHistoryListResponse;
import org.codeNbug.mainserver.domain.purchase.service.PurchaseService;
import org.codeNbug.mainserver.domain.user.dto.request.UserUpdateRequest;
import org.codeNbug.mainserver.domain.user.dto.response.UserProfileResponse;
import org.codeNbug.mainserver.domain.user.service.UserService;
import org.codeNbug.mainserver.global.dto.RsData;
import org.codeNbug.mainserver.global.util.SecurityUtil;
import org.codenbug.common.util.CookieUtil;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 로그인한 사용자 본인 API. 로그인 자체는 구글 OIDC(/oauth2/authorization/google)로만 한다.
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

	private final UserService userService;
	private final PurchaseService purchaseService;
	private final CookieUtil cookieUtil;

	/** 액세스 토큰 쿠키 삭제 */
	@PostMapping("/logout")
	public ResponseEntity<RsData<Void>> logout(HttpServletResponse response) {
		cookieUtil.clearAccessToken(response);
		return ResponseEntity.ok(new RsData<>("200-SUCCESS", "로그아웃 성공"));
	}

	@GetMapping("/me")
	public ResponseEntity<RsData<UserProfileResponse>> getProfile() {
		UserProfileResponse profile = userService.getProfile(SecurityUtil.getCurrentUserId());
		return ResponseEntity.ok(new RsData<>("200-SUCCESS", "프로필 조회 성공", profile));
	}

	@PutMapping("/me")
	public ResponseEntity<RsData<UserProfileResponse>> updateProfile(@Valid @RequestBody UserUpdateRequest request) {
		UserProfileResponse profile = userService.updateProfile(SecurityUtil.getCurrentUserId(), request);
		return ResponseEntity.ok(new RsData<>("200-SUCCESS", "프로필 수정 성공", profile));
	}

	@GetMapping("/me/purchases")
	public ResponseEntity<RsData<PurchaseHistoryListResponse>> getPurchaseHistoryList(
		@RequestParam(defaultValue = "0") int page,
		@RequestParam(defaultValue = "10") int size) {
		Pageable pageable = PageRequest.of(page, size, Sort.by("purchaseDate").descending());
		PurchaseHistoryListResponse response =
			purchaseService.getPurchaseHistoryList(SecurityUtil.getCurrentUserId(), pageable);
		return ResponseEntity.ok(new RsData<>("200-SUCCESS", "구매 이력 조회 성공", response));
	}

	@GetMapping("/me/purchases/{purchaseId}")
	public ResponseEntity<RsData<PurchaseHistoryDetailResponse>> getPurchaseHistoryDetail(
		@PathVariable Long purchaseId) {
		PurchaseHistoryDetailResponse response =
			purchaseService.getPurchaseHistoryDetail(SecurityUtil.getCurrentUserId(), purchaseId);
		return ResponseEntity.ok(new RsData<>("200-SUCCESS", "구매 이력 상세 조회 성공", response));
	}
}

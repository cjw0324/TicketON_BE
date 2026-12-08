package org.codeNbug.mainserver.external.image.controller;

import org.codeNbug.mainserver.external.image.dto.ImageUploadResponse;
import org.codeNbug.mainserver.external.image.service.LocalImageStorageService;
import org.codeNbug.mainserver.global.dto.RsData;
import org.codenbug.user.domain.user.constant.UserRole;
import org.codenbug.user.security.annotation.RoleRequired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;

/**
 * 이미지 업로드. 저장된 파일은 GET /api/v1/images/{파일명} 으로 제공된다 (ImageResourceConfig).
 */
@RestController
@RequestMapping("/api/v1/images")
@RequiredArgsConstructor
public class ImageUploadController {
	private final LocalImageStorageService imageStorageService;

	@RoleRequired({UserRole.MANAGER, UserRole.ADMIN})
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<RsData<ImageUploadResponse>> upload(@RequestPart("file") MultipartFile file) {
		String url = imageStorageService.store(file);
		return ResponseEntity.ok(new RsData<>("200", "이미지 업로드 성공", new ImageUploadResponse(url)));
	}
}

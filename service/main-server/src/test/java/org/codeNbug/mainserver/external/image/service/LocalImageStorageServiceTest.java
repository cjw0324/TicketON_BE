package org.codeNbug.mainserver.external.image.service;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;

import org.codeNbug.mainserver.global.exception.globalException.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class LocalImageStorageServiceTest {

	private static final byte[] PNG = {(byte)0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};

	@Test
	void 이미지_시그니처로_형식을_판별한다() {
		assertThat(LocalImageStorageService.detectExtension(new byte[] {(byte)0xFF, (byte)0xD8, (byte)0xFF, 0})).isEqualTo("jpg");
		assertThat(LocalImageStorageService.detectExtension(PNG)).isEqualTo("png");
		assertThat(LocalImageStorageService.detectExtension("GIF89a...".getBytes())).isEqualTo("gif");
		assertThat(LocalImageStorageService.detectExtension("RIFF\0\0\0\0WEBPVP8 ".getBytes())).isEqualTo("webp");
		assertThat(LocalImageStorageService.detectExtension("\0\0\0\u001cftypavif\0\0\0\0".getBytes())).isEqualTo("avif");
		assertThat(LocalImageStorageService.detectExtension("\0\0\0\u0018ftypheic\0\0\0\0".getBytes())).isNull(); // HEIC는 브라우저 대부분이 표시 못 함
		assertThat(LocalImageStorageService.detectExtension("<svg onload=alert(1)>".getBytes())).isNull();
		assertThat(LocalImageStorageService.detectExtension(new byte[0])).isNull();
	}

	@Test
	void 저장하면_UUID_파일명과_공개_URL을_만든다(@TempDir Path dir) throws Exception {
		var service = new LocalImageStorageService(dir.toString(), "https://localhost:3001/");
		// 확장자를 속인 이름이어도 실제 내용 기준으로 저장
		String url = service.store(new MockMultipartFile("file", "evil.html", "text/html", PNG));

		assertThat(url).matches("https://localhost:3001/api/v1/images/[0-9a-f-]{36}\\.png");
		String fileName = url.substring(url.lastIndexOf('/') + 1);
		assertThat(Files.readAllBytes(dir.resolve(fileName))).isEqualTo(PNG);
	}

	@Test
	void 이미지가_아니면_거부한다(@TempDir Path dir) throws Exception {
		var service = new LocalImageStorageService(dir.toString(), "http://x");
		assertThatThrownBy(() -> service.store(new MockMultipartFile("file", "a.png", "image/png", "<html>".getBytes())))
			.isInstanceOf(BadRequestException.class);
		assertThatThrownBy(() -> service.store(new MockMultipartFile("file", "a.png", "image/png", new byte[0])))
			.isInstanceOf(BadRequestException.class);
		try (var files = Files.list(dir)) {
			assertThat(files).isEmpty();
		}
	}
}

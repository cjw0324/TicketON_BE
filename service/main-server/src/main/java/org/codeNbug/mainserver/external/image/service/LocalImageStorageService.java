package org.codeNbug.mainserver.external.image.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.UUID;

import org.codeNbug.mainserver.global.exception.globalException.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 업로드 이미지를 서버 로컬 디스크에 저장한다.
 * 파일명은 UUID로 새로 만들고, 확장자는 클라이언트가 보낸 이름이 아니라 실제 파일 내용(매직 바이트)으로 정한다.
 */
@lombok.extern.slf4j.Slf4j
@Service
public class LocalImageStorageService {

	public static final String URL_PATH = "/api/v1/images/";

	private final Path root;
	private final String publicBaseUrl;

	public LocalImageStorageService(
		@Value("${storage.local.dir}") String dir,
		@Value("${storage.local.public-base-url}") String publicBaseUrl
	) throws IOException {
		this.root = Paths.get(dir).toAbsolutePath().normalize();
		this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
		Files.createDirectories(root);
	}

	/** 저장 후 공개 URL을 돌려준다. */
	public String store(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new BadRequestException("업로드할 이미지가 없습니다.");
		}
		try {
			byte[] bytes = file.getBytes();
			String ext = detectExtension(bytes);
			if (ext == null) {
				log.warn("이미지 형식 거부: name={}, contentType={}, head={}", file.getOriginalFilename(), file.getContentType(),
					java.util.HexFormat.ofDelimiter(" ").formatHex(bytes, 0, Math.min(16, bytes.length)));
				throw new BadRequestException("JPG, PNG, WEBP, GIF, AVIF 이미지만 업로드할 수 있습니다. (확장자가 아닌 실제 파일 형식 기준)");
			}
			String fileName = UUID.randomUUID() + "." + ext;
			Files.write(root.resolve(fileName), bytes, StandardOpenOption.CREATE_NEW);
			return publicBaseUrl + URL_PATH + fileName;
		} catch (IOException e) {
			throw new UncheckedIOException("이미지를 저장하지 못했습니다.", e);
		}
	}

	public Path getRoot() {
		return root;
	}

	/** 파일 시그니처로 이미지 형식을 판별한다. 허용 형식이 아니면 null. */
	static String detectExtension(byte[] b) {
		if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) {
			return "jpg";
		}
		if (startsWith(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
			return "png";
		}
		if (startsWithAscii(b, 0, "GIF87a") || startsWithAscii(b, 0, "GIF89a")) {
			return "gif";
		}
		if (startsWithAscii(b, 0, "RIFF") && startsWithAscii(b, 8, "WEBP")) {
			return "webp";
		}
		// ISO BMFF 컨테이너: 4~7 바이트 "ftyp" 뒤의 브랜드가 avif(정지 이미지) 또는 avis(이미지 시퀀스)
		if (startsWithAscii(b, 4, "ftypavif") || startsWithAscii(b, 4, "ftypavis")) {
			return "avif";
		}
		return null;
	}

	private static boolean startsWith(byte[] b, int offset, int... sig) {
		if (b.length < offset + sig.length) {
			return false;
		}
		for (int i = 0; i < sig.length; i++) {
			if ((b[offset + i] & 0xFF) != sig[i]) {
				return false;
			}
		}
		return true;
	}

	private static boolean startsWithAscii(byte[] b, int offset, String s) {
		byte[] sig = s.getBytes(StandardCharsets.US_ASCII);
		return b.length >= offset + sig.length
			&& Arrays.equals(b, offset, offset + sig.length, sig, 0, sig.length);
	}
}

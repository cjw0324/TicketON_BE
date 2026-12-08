package org.codeNbug.mainserver.global.config;

import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

import org.codeNbug.mainserver.external.image.service.LocalImageStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 로컬에 저장된 업로드 이미지를 정적 리소스로 제공한다. 파일명이 UUID라 내용이 바뀌지 않으므로 오래 캐시한다. */
@Configuration
public class ImageResourceConfig implements WebMvcConfigurer {
	// 서비스 빈 대신 설정값을 직접 읽는다: @WebMvcTest 슬라이스에도 WebMvcConfigurer는 로드되기 때문
	@Value("${storage.local.dir}")
	private String dir;

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler(LocalImageStorageService.URL_PATH + "**")
			.addResourceLocations(Paths.get(dir).toAbsolutePath().normalize().toUri().toString())
			.setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());
	}
}

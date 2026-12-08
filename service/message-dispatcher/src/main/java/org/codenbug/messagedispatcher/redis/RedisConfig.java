package org.codenbug.messagedispatcher.redis;

/**
 * 대기열 Redis 키 (queue-server의 RedisConfig와 이름이 같아야 한다).
 * 모든 값은 평문 문자열이며 Spring Boot 기본 StringRedisTemplate으로 접근한다.
 */
public final class RedisConfig {

	// 대기열 ZSet: WAITING:{eventId}, member = userId, score = 등록 순번
	public static final String WAITING_QUEUE_KEY_NAME = "WAITING";
	// 마지막 폴링 시각 ZSet: WAITING_HEARTBEAT:{eventId}, member = userId, score = epoch ms
	public static final String WAITING_HEARTBEAT_KEY_NAME = "WAITING_HEARTBEAT";
	// eventId별 남은 입장 슬롯 Hash
	public static final String ENTRY_QUEUE_COUNT_KEY_NAME = "ENTRY_QUEUE_COUNT";
	// 승격된 사용자 Hash: userId → eventId (main-server가 결제 완료 시 삭제)
	public static final String ENTRY_TOKEN_STORAGE_KEY_NAME = "ENTRY_TOKEN";
	// 입장 토큰 발급 시각 ZSet: member = userId, score = epoch ms (만료 처리용)
	public static final String ENTRY_TOKEN_ISSUED_KEY_NAME = "ENTRY_TOKEN_ISSUED";

	private RedisConfig() {
	}
}

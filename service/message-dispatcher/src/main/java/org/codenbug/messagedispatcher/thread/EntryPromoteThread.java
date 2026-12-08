package org.codenbug.messagedispatcher.thread;

import static org.codenbug.messagedispatcher.redis.RedisConfig.*;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.codenbug.messagedispatcher.capacity.CapacityProperties;
import org.codenbug.messagedispatcher.capacity.MainServerCapacityMonitor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 매 1초: 메인 서버 부하 단계 확인 → 단계별 인원만큼 대기열(ZSet)에서 ENTRY_TOKEN(Hash)으로 승격.
 * 단일 인스턴스로 실행해야 한다 (k8s replicas: 1).
 */
@Slf4j
@Component
public class EntryPromoteThread {

	private static final RedisScript<Long> PROMOTE =
		RedisScript.of(new ClassPathResource("promote_waiting.lua"), Long.class);
	private static final RedisScript<Long> EXPIRE =
		RedisScript.of(new ClassPathResource("expire_entry_tokens.lua"), Long.class);

	private final StringRedisTemplate redisTemplate;
	private final MainServerCapacityMonitor capacityMonitor;
	private final CapacityProperties capacityProperties;

	// 이 시간 동안 폴링이 없으면 대기열에서 제거
	@Value("${queue.heartbeat-timeout:30s}")
	private Duration heartbeatTimeout;
	// 승격 후 이 시간 안에 결제를 끝내지 않으면 토큰 만료 + 슬롯 반환 (좌석 락 TTL 5분보다 길어야 함)
	@Value("${queue.entry-token-ttl:10m}")
	private Duration entryTokenTtl;

	public EntryPromoteThread(StringRedisTemplate redisTemplate, MainServerCapacityMonitor capacityMonitor,
		CapacityProperties capacityProperties) {
		this.redisTemplate = redisTemplate;
		this.capacityMonitor = capacityMonitor;
		this.capacityProperties = capacityProperties;
	}

	@Scheduled(fixedDelay = 1000)
	public void promote() {
		long now = System.currentTimeMillis();

		redisTemplate.execute(EXPIRE,
			List.of(ENTRY_TOKEN_ISSUED_KEY_NAME, ENTRY_TOKEN_STORAGE_KEY_NAME, ENTRY_QUEUE_COUNT_KEY_NAME),
			String.valueOf(now - entryTokenTtl.toMillis()));

		int level = capacityMonitor.currentLevel();
		int batchSize = capacityProperties.batchSizeOf(level);

		// shortcut: KEYS는 O(전체 키) — 이벤트 수가 많아지면 활성 이벤트 Set으로 교체
		Set<String> waitingKeys = redisTemplate.keys(WAITING_QUEUE_KEY_NAME + ":*");
		if (waitingKeys == null || waitingKeys.isEmpty()) {
			return;
		}
		// 승격 인원은 메인 서버 전체 여력이므로 활성 이벤트 수로 나눈다
		int perEvent = batchSize == 0 ? 0 : Math.ceilDiv(batchSize, waitingKeys.size());

		for (String key : waitingKeys) {
			String eventId = key.substring(key.indexOf(':') + 1);
			try {
				Long promoted = redisTemplate.execute(PROMOTE,
					List.of(key, WAITING_HEARTBEAT_KEY_NAME + ":" + eventId, ENTRY_QUEUE_COUNT_KEY_NAME,
						ENTRY_TOKEN_STORAGE_KEY_NAME, ENTRY_TOKEN_ISSUED_KEY_NAME),
					eventId, String.valueOf(perEvent), String.valueOf(now),
					String.valueOf(now - heartbeatTimeout.toMillis()));
				if (promoted != null && promoted > 0) {
					log.info("event {} — 단계 {}, 승격 {}명", eventId, level, promoted);
				}
			} catch (Exception e) {
				log.warn("event {} 승격 실패: {}", eventId, e.getMessage());
			}
		}
	}
}

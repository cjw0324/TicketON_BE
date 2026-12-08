package org.codeNbug.queueserver.waitingqueue.service;

import static org.codeNbug.queueserver.external.redis.RedisConfig.*;

import org.codeNbug.queueserver.waitingqueue.dto.WaitingStatusResponse;
import org.codeNbug.queueserver.waitingqueue.entity.Status;
import org.codenbug.user.security.exception.AuthenticationFailedException;
import org.codenbug.user.security.principal.AuthUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Polling 기반 대기열.
 * 상태는 모두 Redis에만 있으므로 어느 queue-server 인스턴스가 요청을 받아도 같은 결과를 낸다.
 * - 대기 중: WAITING:{eventId} ZSet에 존재
 * - 입장 가능: ENTRY_TOKEN Hash에 userId → eventId 로 존재 (승격은 message-dispatcher가 수행)
 */
@Service
public class WaitingQueueEntryService {

	private final StringRedisTemplate redisTemplate;
	private final ObjectMapper objectMapper;
	private final RestTemplate restTemplate = new RestTemplate();

	@Value("${custom.backend.url:http://localhost:9000}")
	private String url;

	public WaitingQueueEntryService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
		this.redisTemplate = redisTemplate;
		this.objectMapper = objectMapper;
	}

	/**
	 * 대기열 최초 등록. 이미 대기 중이거나 승격된 사용자는 순번을 유지한 채 현재 상태만 반환한다.
	 */
	public WaitingStatusResponse enter(Long eventId) throws JsonProcessingException {
		Long userId = getLoggedInUserId();
		String uid = userId.toString();
		String eid = eventId.toString();

		if (eid.equals(redisTemplate.opsForHash().get(ENTRY_TOKEN_STORAGE_KEY_NAME, uid))) {
			return status(eventId);
		}

		// 슬롯 수가 없을 때만 main-server에 좌석 수를 조회 (보통은 이벤트 등록 시 main-server가 초기화)
		if (!redisTemplate.opsForHash().hasKey(ENTRY_QUEUE_COUNT_KEY_NAME, eid)) {
			redisTemplate.opsForHash().putIfAbsent(ENTRY_QUEUE_COUNT_KEY_NAME, eid, String.valueOf(fetchSeatCount(eventId)));
		}

		String waitingKey = WAITING_QUEUE_KEY_NAME + ":" + eid;
		if (redisTemplate.opsForZSet().score(waitingKey, uid) == null) {
			Long idx = redisTemplate.opsForHash().increment(WAITING_QUEUE_IDX_KEY_NAME, eid, 1);
			// ZADD NX: 동시 중복 요청이 와도 처음 받은 순번만 남는다
			redisTemplate.opsForZSet().addIfAbsent(waitingKey, uid, idx);
		}
		return status(eventId);
	}

	/**
	 * 폴링. ENTRY_TOKEN에 있으면 IN_PROGRESS, ZSet에 있으면 순번, 둘 다 없으면 EXPIRED.
	 * 대기 중이면 heartbeat를 갱신한다 — 폴링이 끊긴 사용자는 message-dispatcher가 대기열에서 제거한다.
	 */
	public WaitingStatusResponse status(Long eventId) {
		Long userId = getLoggedInUserId();
		String uid = userId.toString();
		String eid = eventId.toString();

		Object token = redisTemplate.opsForHash().get(ENTRY_TOKEN_STORAGE_KEY_NAME, uid);
		if (eid.equals(token)) {
			return new WaitingStatusResponse(eventId, userId, Status.IN_PROGRESS, null, eid);
		}

		Long rank = redisTemplate.opsForZSet().rank(WAITING_QUEUE_KEY_NAME + ":" + eid, uid);
		if (rank == null) {
			return new WaitingStatusResponse(eventId, userId, Status.EXPIRED, null, null);
		}
		redisTemplate.opsForZSet()
			.add(WAITING_HEARTBEAT_KEY_NAME + ":" + eid, uid, System.currentTimeMillis());
		return new WaitingStatusResponse(eventId, userId, Status.IN_ENTRY, rank + 1, null);
	}

	private int fetchSeatCount(Long eventId) throws JsonProcessingException {
		ResponseEntity<String> res = restTemplate.getForEntity(url + "/api/v1/events/" + eventId, String.class);
		return objectMapper.readTree(res.getBody()).get("data").get("information").get("seatCount").asInt();
	}

	private Long getLoggedInUserId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

		if (authentication == null || !authentication.isAuthenticated()) {
			throw new AuthenticationFailedException("인증된 사용자를 찾을 수 없습니다.");
		}

		if (!(authentication.getPrincipal() instanceof AuthUser user)) {
			throw new AuthenticationFailedException("지원되지 않는 사용자 유형입니다.");
		}
		return user.userId();
	}
}

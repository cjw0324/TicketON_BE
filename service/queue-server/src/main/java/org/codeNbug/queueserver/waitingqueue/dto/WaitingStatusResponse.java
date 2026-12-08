package org.codeNbug.queueserver.waitingqueue.dto;

import org.codeNbug.queueserver.waitingqueue.entity.Status;

/**
 * 폴링 응답.
 * @param order IN_ENTRY일 때 남은 순번(1부터), 그 외 null
 * @param token IN_PROGRESS일 때 ENTRY_TOKEN 값, 그 외 null (실제 인증은 main-server가 userId로 ENTRY_TOKEN을 조회)
 */
public record WaitingStatusResponse(Long eventId, Long userId, Status status, Long order, String token) {
}

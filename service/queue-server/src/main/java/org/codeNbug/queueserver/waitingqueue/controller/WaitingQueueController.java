package org.codeNbug.queueserver.waitingqueue.controller;

import org.codeNbug.queueserver.waitingqueue.dto.WaitingStatusResponse;
import org.codeNbug.queueserver.waitingqueue.service.WaitingQueueEntryService;
import org.codenbug.user.domain.user.constant.UserRole;
import org.codenbug.user.security.annotation.RoleRequired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.core.JsonProcessingException;

@RestController
@RequestMapping("/api/v1")
public class WaitingQueueController {

	private final WaitingQueueEntryService waitingQueueEntryService;

	public WaitingQueueController(WaitingQueueEntryService waitingQueueEntryService) {
		this.waitingQueueEntryService = waitingQueueEntryService;
	}

	/**
	 * 행사 대기열에 등록한다. 이미 등록된 경우 기존 순번을 유지한다.
	 */
	@RoleRequired({UserRole.USER})
	@PostMapping("/events/{id}/tickets/waiting")
	public WaitingStatusResponse enter(@PathVariable("id") Long eventId) throws JsonProcessingException {
		return waitingQueueEntryService.enter(eventId);
	}

	/**
	 * 대기 상태 폴링. 클라이언트는 주기적으로 호출해 순번을 확인하고, IN_PROGRESS가 되면 메인 서버로 이동한다.
	 */
	@RoleRequired({UserRole.USER})
	@GetMapping("/events/{id}/tickets/waiting")
	public WaitingStatusResponse status(@PathVariable("id") Long eventId) {
		return waitingQueueEntryService.status(eventId);
	}
}

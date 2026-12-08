package org.codeNbug.queueserver.waitingqueue.entity;

public enum Status {
	// 대기열(ZSet)에서 순번을 기다리는 상태
	IN_ENTRY,
	// 승격되어 ENTRY_TOKEN(Hash)에 저장된 상태 — 메인 서버 입장 가능
	IN_PROGRESS,
	// 대기열에도 ENTRY_TOKEN에도 없는 상태 (폴링 중단으로 제거되었거나 입장 토큰 만료)
	EXPIRED,
}

package com.pikachew.dangUBI.domain.outbox.entity;

/**
 * outbox 행의 발행 상태. 이 저장소는 PENDING으로만 기록하고, 이후 상태는 DangUBI_Sync가 바꾼다.
 * PENDING에서 PUBLISHED·SKIPPED·FAILED 중 하나로 끝난다. 발행에 실패해 재시도할 동안은 PENDING으로 남는다.
 */
public enum OutboxStatus {

	/** 적재와 함께 기록됐고 아직 발행되지 않았다. 재시도 대기 중인 행도 여기 남는다. */
	PENDING,

	/** Sync가 발행을 마쳤다. */
	PUBLISHED,

	/** Sync가 처리할 필요가 없는 이벤트라 발행하지 않고 넘겼다. Sync만 기록한다. */
	SKIPPED,

	/** Sync가 재시도를 다 쓰고도 발행하지 못했다. last_error에 마지막 오류가 남는다. Sync만 기록한다. */
	FAILED

}

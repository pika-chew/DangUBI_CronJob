package com.pikachew.dangUBI.domain.outbox.entity;

/** outbox 이벤트 종류. */
public enum OutboxEventType {

	/** ingestJob이 trip을 처음 만들었다. 더 이상 기록하지 않고, 이미 남은 행을 읽을 수 있게 둔다. DangUBI_Sync는 SKIPPED로 넘긴다. */
	TRIP_STARTED,

	/** ingestJob이 trip을 종료했다. 더 이상 기록하지 않고, 이미 남은 행을 읽을 수 있게 둔다. DangUBI_Sync는 SKIPPED로 넘긴다. */
	TRIP_COMPLETED,

	/** scoreJob이 차량 하루 리포트를 남겼다. 값은 payload에 담는다. */
	VEHICLE_SCORE_REPORTED,

	/** scoreJob이 trip 하나의 개별 운전 이벤트를 driving_event에 남겼다. 이벤트가 없는 trip은 남기지 않는다. */
	TRIP_EVENTS_RECORDED,

	/** 사용자와 차량을 연결했다. DangUBI_Sync가 기록하고 이 저장소는 기록하지 않는다. */
	VEHICLE_LINKED

}

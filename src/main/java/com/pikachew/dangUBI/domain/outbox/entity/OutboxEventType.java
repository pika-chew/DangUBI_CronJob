package com.pikachew.dangUBI.domain.outbox.entity;

/** outbox 이벤트 종류. */
public enum OutboxEventType {

	/** trip을 처음 만들었다(IN_PROGRESS). ty=3이 먼저 와도 생성 이벤트가 먼저 남는다. */
	TRIP_STARTED,

	/** trip이 IN_PROGRESS에서 COMPLETED로 바뀌었다. 이미 종료된 trip의 ty=3을 다시 받으면 남기지 않는다. */
	TRIP_COMPLETED,

	/** scoreJob이 차량 하루 리포트를 남겼다. 값은 payload에 담는다. */
	VEHICLE_SCORE_REPORTED,

	/** scoreJob이 trip 하나의 개별 운전 이벤트를 driving_event에 남겼다. 이벤트가 없는 trip은 남기지 않는다. */
	TRIP_EVENTS_RECORDED,

	/** 사용자와 차량을 연결했다. DangUBI_Sync가 기록하고 이 저장소는 기록하지 않는다. */
	VEHICLE_LINKED

}

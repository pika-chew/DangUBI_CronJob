package com.pikachew.dangUBI.domain.outbox.entity;

/** outbox 이벤트가 가리키는 대상 종류. aggregate_id는 이 종류의 테이블 id다. */
public enum OutboxAggregateType {

	TRIP,

	/** vehicle_score_report. 리포트마다 이벤트가 하나라 차량이 아니라 리포트를 대상으로 한다 */
	VEHICLE_SCORE_REPORT,

	/** vehicle_link. DangUBI_Sync가 기록하고 이 저장소는 기록하지 않는다. 같은 outbox를 읽을 때 매핑되도록 둔다 */
	VEHICLE_LINK

}

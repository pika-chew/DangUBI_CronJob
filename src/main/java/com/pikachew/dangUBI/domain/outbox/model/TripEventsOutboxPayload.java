package com.pikachew.dangUBI.domain.outbox.model;

/**
 * TRIP_EVENTS_RECORDED의 outbox payload. 식별자만 담고, 이벤트 상세는 DangUBI_Sync가 driving_event에서 trip_id로 읽는다.
 *
 * @param eventCount 이 trip에 남긴 driving_event 행 수
 */
public record TripEventsOutboxPayload(
		Long tripId,
		String vehicleId,
		int eventCount
) {
}

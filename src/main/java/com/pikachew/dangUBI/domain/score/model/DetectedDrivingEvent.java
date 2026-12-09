package com.pikachew.dangUBI.domain.score.model;

import java.time.Instant;

import com.pikachew.dangUBI.domain.score.entity.DrivingEventType;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

/**
 * trip 하나에서 판정한 개별 운전 이벤트. 시각은 관측한 microtrip의 수집 시각이고, 실제 기동의 물리적 시작·종료 시각이 아니다.
 *
 * @param type           이벤트 묶음
 * @param firstMicrotrip 이벤트를 처음 관측한 microtrip
 * @param startedAt      첫 관측 microtrip의 수집 시각
 * @param endedAt        같은 묶음이 이어진 마지막 microtrip의 수집 시각
 * @param overspeedKm    과속거리 (km). OVERSPEED만 채우고 나머지는 0이다
 */
public record DetectedDrivingEvent(
		DrivingEventType type,
		TripMicrotrip firstMicrotrip,
		Instant startedAt,
		Instant endedAt,
		double overspeedKm
) {
}

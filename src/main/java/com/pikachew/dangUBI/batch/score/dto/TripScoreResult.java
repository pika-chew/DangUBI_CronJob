package com.pikachew.dangUBI.batch.score.dto;

import java.util.List;

import com.pikachew.dangUBI.domain.score.entity.DrivingEvent;
import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;

/**
 * scoreMetricStep의 Processor가 Writer로 넘기는 trip 하나의 결과. Writer가 같은 chunk 트랜잭션에서 함께 저장한다.
 *
 * @param metric 점수 지표
 * @param events 개별 운전 이벤트. 판정하지 않았거나 이벤트가 없으면 비어 있다
 */
public record TripScoreResult(
		TripScoreMetric metric,
		List<DrivingEvent> events
) {

	public TripScoreResult {
		events = List.copyOf(events);
	}

}

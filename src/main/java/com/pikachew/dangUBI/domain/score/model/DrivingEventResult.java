package com.pikachew.dangUBI.domain.score.model;

import java.util.List;
import java.util.Map;

/**
 * trip 하나의 이벤트 판정 결과.
 *
 * 야간 감점률은 설정으로 바뀔 수 있어, 감점률을 곱하지 않은 KST 시간대(0–23)별 원값으로 둔다.
 * 기동은 첫 주기의 시간대, 과속거리는 주기마다 그 주기의 시간대에 들어간다.
 * 개별 이벤트 목록은 같은 판정 규칙으로 만든다. 목록에서 다시 센 기동 횟수와 과속거리 합은 시간대별 원값의 합과 같다.
 *
 * @param countsByKstHour  이벤트가 있었던 시간대만 담는다
 * @param events           개별 이벤트. 시작 시각, 종류 순서다
 * @param unevaluatedCount em이 없어 평가하지 못한 microtrip 수
 */
public record DrivingEventResult(
		Map<Integer, DrivingEventCounts> countsByKstHour,
		List<DetectedDrivingEvent> events,
		int unevaluatedCount
) {

	public DrivingEventResult {
		countsByKstHour = Map.copyOf(countsByKstHour);
		events = List.copyOf(events);
	}

	public DrivingEventCounts total() {
		return countsByKstHour.values().stream()
				.reduce(new DrivingEventCounts(0, 0, 0, 0), DrivingEventCounts::plus);
	}

}

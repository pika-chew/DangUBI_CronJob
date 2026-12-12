package com.pikachew.dangUBI.domain.trip.entity;

/** trip 하나의 microtrip 연속성 검사 결과 (docs/microtrip-check-spec.md). */
public enum MicrotripCheckStatus {

	/**
	 * started_at부터 ended_at까지 2초 칸이 모두 정확히 한 번씩 채워졌다. 이 범위에 늦게 들어올 microtrip이 없으므로
	 * scoreJob이 settle-delay를 기다리지 않고 점수를 매긴다.
	 */
	VERIFIED,

	/** 빈 칸, 같은 시각 중복, 범위 밖이나 2초 칸에서 벗어난 microtrip 중 하나 이상이 있다. */
	MISMATCHED,

	/** started_at이나 ended_at이 없거나 ended_at이 started_at보다 앞서 기대 개수를 정할 수 없다. */
	UNVERIFIABLE

}

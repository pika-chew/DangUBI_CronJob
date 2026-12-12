package com.pikachew.dangUBI.domain.trip.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * trip 하나의 microtrip이 started_at부터 ended_at까지 2초 칸을 얼마나 채웠는지 (docs/microtrip-check-spec.md).
 * 칸은 started_at, started_at + 2초, …, ended_at - 2초다.
 *
 * started_at·ended_at으로 정하는 값(expectedCount, outOfRangeCount, offGridCount, gapCount, maxGapMs)은
 * {@link MicrotripCheckStatus#UNVERIFIABLE}이면 null이다.
 */
@Getter
@Embeddable
@EqualsAndHashCode
@ToString
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MicrotripCoverage {

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private MicrotripCheckStatus status;

	/** 칸 수 = (ended_at - started_at) / 2초 */
	private Integer expectedCount;

	/** 저장된 microtrip 수 */
	@Column(nullable = false)
	private int actualCount;

	/** 서로 다른 수집 시각 수. actualCount보다 작으면 같은 시각이 중복 저장됐다 */
	@Column(nullable = false)
	private int distinctCount;

	/** started_at 이상, ended_at 미만을 벗어난 microtrip 수 */
	private Integer outOfRangeCount;

	/** 범위 안이지만 started_at에서 2초의 배수만큼 떨어지지 않은 microtrip 수 */
	private Integer offGridCount;

	/** 이어지는 두 수집 시각(앞뒤 경계 포함) 사이가 누락 기준(gap-threshold) 이상인 곳의 수 */
	private Integer gapCount;

	/** 이어지는 두 수집 시각(앞뒤 경계 포함) 사이의 가장 큰 간격(ms). 빠짐없으면 2,000이다 */
	private Long maxGapMs;

	@Builder
	private MicrotripCoverage(MicrotripCheckStatus status, Integer expectedCount, int actualCount, int distinctCount,
			Integer outOfRangeCount, Integer offGridCount, Integer gapCount, Long maxGapMs) {
		this.status = status;
		this.expectedCount = expectedCount;
		this.actualCount = actualCount;
		this.distinctCount = distinctCount;
		this.outOfRangeCount = outOfRangeCount;
		this.offGridCount = offGridCount;
		this.gapCount = gapCount;
		this.maxGapMs = maxGapMs;
	}

}

package com.pikachew.dangUBI.batch.microtripcheck.dto;

import java.time.Instant;

import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;

/**
 * microtripCheckStep의 Processor가 Writer로 넘기는 trip 하나의 검사 결과.
 * 결과 행을 새로 만들지 이미 있는 행을 고칠지는 Writer가 chunk 단위로 한 번에 조회해 정한다.
 *
 * @param trip      검사한 trip
 * @param coverage  판정 결과
 * @param checkedAt 검사에 쓴 microtrip을 읽기 직전 시각
 */
public record MicrotripCheckResult(
		Trip trip,
		MicrotripCoverage coverage,
		Instant checkedAt
) {
}

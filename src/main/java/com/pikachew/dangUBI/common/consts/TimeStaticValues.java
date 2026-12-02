package com.pikachew.dangUBI.common.consts;

import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 서비스 전체의 날짜 기준. 저장 경로 날짜, targetDate, 야간 시간대, 리포트 날짜가 모두 이 시간대를 따른다. DB 시각은 UTC로 저장한다. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TimeStaticValues {

	public static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

	/**
	 * DB 시각 컬럼(TIMESTAMP(3))의 정밀도. PostgreSQL과 H2는 더 작은 단위를 버리지 않고 반올림해,
	 * 저장된 값이 실제 시각보다 늦어질 수 있다. 시각을 비교하는 컬럼은 이 단위로 잘라 저장한다.
	 */
	public static final ChronoUnit TIME_DB_PRECISION = ChronoUnit.MILLIS;

}

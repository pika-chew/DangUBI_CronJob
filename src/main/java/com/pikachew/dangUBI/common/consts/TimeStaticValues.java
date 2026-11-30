package com.pikachew.dangUBI.common.consts;

import java.time.ZoneId;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 서비스 전체의 날짜 기준. 저장 경로 날짜, targetDate, 야간 시간대, 리포트 날짜가 모두 이 시간대를 따른다. DB 시각은 UTC로 저장한다. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TimeStaticValues {

	public static final ZoneId SERVICE_ZONE = ZoneId.of("Asia/Seoul");

}

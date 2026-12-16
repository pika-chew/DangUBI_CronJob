package com.pikachew.dangUBI.common.consts;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** dailyJob 고정값. 하루 실행 순서는 docs/ingest-spec.md 8장. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DailyStaticValues {

	// Job 이름
	public static final String DAILY_JOB_NAME = "dailyJob";

	// Job 파라미터
	public static final String DAILY_TARGET_DATE_PARAM = BATCH_TARGET_DATE_PARAM;
	/** @StepScope 빈에 targetDate를 주입하는 표현식 */
	public static final String DAILY_TARGET_DATE_EXPRESSION = "#{jobParameters['" + DAILY_TARGET_DATE_PARAM + "']}";

	// 설정 (application.yaml)
	public static final String DAILY_PROPERTY_PREFIX = "ubi.batch.daily";

}

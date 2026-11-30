package com.pikachew.dangUBI.common.consts;

import java.util.Set;

import org.springframework.batch.core.BatchStatus;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** dailyJob 고정값. 하루 실행 순서는 docs/ingest-spec.md 8장. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class DailyStaticValues {

	// Job·Step 이름
	public static final String DAILY_JOB_NAME = "dailyJob";
	public static final String DAILY_REQUEUE_WAIT_STEP_NAME = "dailyRequeueWaitStep";

	// Job 파라미터
	/** reconcileStep·ingestFileStep이 읽는 키와 같아야 한다 (RECONCILE_TARGET_DATE_PARAM, INGEST_TARGET_DATE_PARAM) */
	public static final String DAILY_TARGET_DATE_PARAM = "targetDate";
	/** @StepScope 빈에 targetDate를 주입하는 표현식 */
	public static final String DAILY_TARGET_DATE_EXPRESSION = "#{jobParameters['" + DAILY_TARGET_DATE_PARAM + "']}";
	/** 같은 날짜의 몇 번째 실행인지. 끝난 날짜를 다시 띄우면 하나 올라간다 */
	public static final String DAILY_RUN_PARAM = "run";
	public static final long DAILY_FIRST_RUN = 1L;
	/** 마지막 실행이 이 상태면 같은 파라미터로 다시 띄울 수 없어(Spring Batch 규칙) run을 올린다. 그 밖의 상태는 이어서 처리한다 */
	public static final Set<BatchStatus> DAILY_FINISHED_STATUSES = Set.of(BatchStatus.COMPLETED, BatchStatus.ABANDONED);

	/** 복사되지 않은 키를 경고 로그에 남길 때 앞에서부터 찍는 개수 */
	public static final int DAILY_LOG_KEY_SAMPLE_SIZE = 10;

	// 설정 (application.yaml)
	public static final String DAILY_PROPERTY_PREFIX = "ubi.batch.daily";

}

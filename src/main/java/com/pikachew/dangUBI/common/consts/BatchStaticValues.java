package com.pikachew.dangUBI.common.consts;

import java.util.Set;

import org.springframework.batch.core.BatchStatus;
import org.springframework.boot.batch.autoconfigure.JobLauncherApplicationRunner;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 여러 Job이 같이 쓰는 실행 고정값. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BatchStaticValues {

	// 설정 (application.yaml)
	public static final String BATCH_JOB_ENABLED_PROPERTY = "spring.batch.job.enabled";

	/** 죽은 실행 정리는 Job을 띄우기 전에 끝나야 한다 */
	public static final int BATCH_STALE_EXECUTION_RECOVERY_ORDER = JobLauncherApplicationRunner.DEFAULT_ORDER - 1;

	// 날짜 단위 Job의 파라미터 (TargetDateRunIncrementer)
	/** 처리할 날짜(KST, yyyy-MM-dd). dailyJob이 개별 Job의 Step을 그대로 쓰므로 모든 날짜 단위 Job이 같은 키를 쓴다 */
	public static final String BATCH_TARGET_DATE_PARAM = "targetDate";
	/** 같은 날짜의 몇 번째 실행인지. 끝난 날짜를 다시 띄우면 하나 올라간다 */
	public static final String BATCH_RUN_PARAM = "run";
	public static final long BATCH_FIRST_RUN = 1L;
	/** 마지막 실행이 이 상태면 같은 파라미터로 다시 띄울 수 없어(Spring Batch 규칙) run을 올린다. 그 밖의 상태는 이어서 처리한다 */
	public static final Set<BatchStatus> BATCH_FINISHED_STATUSES = Set.of(BatchStatus.COMPLETED, BatchStatus.ABANDONED);

}

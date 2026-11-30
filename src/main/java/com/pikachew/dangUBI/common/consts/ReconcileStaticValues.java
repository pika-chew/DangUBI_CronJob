package com.pikachew.dangUBI.common.consts;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** reconcileJob 고정값 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ReconcileStaticValues {

	// Job·Step 이름
	public static final String RECONCILE_JOB_NAME = "reconcileJob";
	public static final String RECONCILE_STEP_NAME = "reconcileStep";

	// Job 파라미터
	public static final String RECONCILE_TARGET_DATE_PARAM = BATCH_TARGET_DATE_PARAM;
	/** @StepScope 빈에 targetDate를 주입하는 표현식 */
	public static final String RECONCILE_TARGET_DATE_EXPRESSION = "#{jobParameters['" + RECONCILE_TARGET_DATE_PARAM + "']}";

	// 설정 (application.yaml)
	public static final String RECONCILE_PROPERTY_PREFIX = "ubi.batch.reconcile";

}

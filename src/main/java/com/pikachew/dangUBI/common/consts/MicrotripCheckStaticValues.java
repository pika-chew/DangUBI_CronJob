package com.pikachew.dangUBI.common.consts;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** microtripCheckJob 고정값. 근거는 docs/microtrip-check-spec.md. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MicrotripCheckStaticValues {

	// Job·Step 이름
	public static final String MICROTRIP_CHECK_JOB_NAME = "microtripCheckJob";
	public static final String MICROTRIP_CHECK_STEP_NAME = "microtripCheckStep";

	// 설정 (application.yaml)
	public static final String MICROTRIP_CHECK_PROPERTY_PREFIX = "ubi.batch.microtrip-check";
	/** chunk 하나에 담는 trip 수 설정 */
	public static final String MICROTRIP_CHECK_CHUNK_SIZE_PROPERTY = "${ubi.batch.microtrip-check.chunk-size}";

}

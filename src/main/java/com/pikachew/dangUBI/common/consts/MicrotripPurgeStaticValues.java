package com.pikachew.dangUBI.common.consts;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** microtripPurgeJob 고정값. 근거는 docs/microtrip-purge-spec.md. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MicrotripPurgeStaticValues {

	// Job·Step 이름
	public static final String MICROTRIP_PURGE_JOB_NAME = "microtripPurgeJob";
	public static final String MICROTRIP_PURGE_STEP_NAME = "microtripPurgeStep";

	// 설정 (application.yaml)
	public static final String MICROTRIP_PURGE_PROPERTY_PREFIX = "ubi.batch.microtrip-purge";
	/** chunk 하나에 담는 trip 수 설정 */
	public static final String MICROTRIP_PURGE_CHUNK_SIZE_PROPERTY = "${ubi.batch.microtrip-purge.chunk-size}";

}

package com.pikachew.dangUBI.batch.microtripcheck.config;

import static com.pikachew.dangUBI.common.consts.MicrotripCheckStaticValues.MICROTRIP_CHECK_PROPERTY_PREFIX;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * microtripCheckJob 설정 (docs/microtrip-check-spec.md).
 *
 * @param chunkSize    chunk 하나에 담는 trip 수. Reader가 한 번에 읽는 trip id 수이기도 하다
 * @param gapThreshold 이어지는 두 수집 시각 사이가 이 이상이면 빈 구간 하나로 센다. VERIFIED 판정에는 쓰지 않는다
 */
@ConfigurationProperties(MICROTRIP_CHECK_PROPERTY_PREFIX)
public record MicrotripCheckProperties(
		int chunkSize,
		Duration gapThreshold
) {
}

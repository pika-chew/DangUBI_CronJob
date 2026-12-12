package com.pikachew.dangUBI.batch.microtrippurge.config;

import static com.pikachew.dangUBI.common.consts.MicrotripPurgeStaticValues.MICROTRIP_PURGE_PROPERTY_PREFIX;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * microtripPurgeJob 설정 (docs/microtrip-purge-spec.md).
 *
 * @param chunkSize chunk 하나에 담는 trip 수. Reader가 한 번에 읽는 trip id 수이기도 하다
 * @param retention 점수 지표를 만든 뒤 microtrip을 남겨 두는 기간. 이 기간이 지난 trip의 microtrip을 지운다
 */
@ConfigurationProperties(MICROTRIP_PURGE_PROPERTY_PREFIX)
public record MicrotripPurgeProperties(
		int chunkSize,
		Duration retention
) {
}

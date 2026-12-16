package com.pikachew.dangUBI.batch.daily.config;

import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_PROPERTY_PREFIX;

import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * dailyJob 설정 (docs/ingest-spec.md 8장).
 *
 * @param targetDate 처리할 날짜(KST). 비우면 실행 시각 기준 어제(KST)다. 로컬 시연·수동 실행용
 */
@ConfigurationProperties(DAILY_PROPERTY_PREFIX)
public record DailyProperties(
		LocalDate targetDate
) {
}

package com.pikachew.dangUBI.batch.ingest.config;

import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_PROPERTY_PREFIX;

import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * ingestJob 설정. chunk-size는 Step 빈이 @Value로 따로 읽는다.
 *
 * @param targetDate 처리할 날짜(KST). 비우면 실행 시각 기준 어제(KST)다
 */
@ConfigurationProperties(INGEST_PROPERTY_PREFIX)
public record IngestProperties(
		LocalDate targetDate
) {
}

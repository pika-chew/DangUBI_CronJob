package com.pikachew.dangUBI.batch.reconcile.config;

import static com.pikachew.dangUBI.common.consts.ReconcileStaticValues.RECONCILE_PROPERTY_PREFIX;

import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * reconcileJob 설정.
 *
 * @param targetDate 처리할 날짜(KST). 비우면 실행 시각 기준 어제(KST)다
 */
@ConfigurationProperties(RECONCILE_PROPERTY_PREFIX)
public record ReconcileProperties(
		LocalDate targetDate
) {
}

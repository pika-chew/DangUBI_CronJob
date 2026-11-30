package com.pikachew.dangUBI.batch.daily.config;

import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.TimeStaticValues.SERVICE_ZONE;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;

/** 단위 테스트: dailyJob의 targetDate = 어제(KST) */
class DailyTargetDateIncrementerTest {

	@Test
	void KST_03시에_띄우면_targetDate는_어제_KST다() {
		// KST 12/01 03:00 = UTC 11/30 18:00
		Clock clock = kstClock("2026-11-30T18:00:00Z");

		JobParameters next = new DailyTargetDateIncrementer(clock, null).getNext(new JobParameters());

		assertThat(next.getString(DAILY_TARGET_DATE_PARAM)).isEqualTo("2026-11-30");
	}

	@Test
	void KST_자정을_넘기면_날짜가_바뀐다() {
		// KST 11/30 23:59 = UTC 11/30 14:59, KST 12/01 00:00 = UTC 11/30 15:00
		assertThat(targetDateAt("2026-11-30T14:59:00Z")).isEqualTo("2026-11-29");
		assertThat(targetDateAt("2026-11-30T15:00:00Z")).isEqualTo("2026-11-30");
	}

	@Test
	void UTC로는_아직_전날이어도_KST_날짜로_정한다() {
		// UTC로는 11/30 18:00이라 어제(UTC)는 11/29지만 KST로는 12/01 03:00이라 어제(KST)는 11/30이다
		assertThat(targetDateAt("2026-11-30T18:00:00Z")).isEqualTo("2026-11-30");
	}

	@Test
	void 지정한_날짜가_있으면_그_날짜를_쓴다() {
		Clock clock = kstClock("2026-11-30T18:00:00Z");

		JobParameters next = new DailyTargetDateIncrementer(clock, LocalDate.parse("2026-11-20")).getNext(new JobParameters());

		assertThat(next.getString(DAILY_TARGET_DATE_PARAM)).isEqualTo("2026-11-20");
	}

	@Test
	void 이전_실행의_파라미터는_보지_않는다() {
		Clock clock = kstClock("2026-11-30T18:00:00Z");
		JobParameters previous = new JobParametersBuilder().addString(DAILY_TARGET_DATE_PARAM, "2026-01-01").toJobParameters();

		JobParameters next = new DailyTargetDateIncrementer(clock, null).getNext(previous);

		assertThat(next.getString(DAILY_TARGET_DATE_PARAM)).isEqualTo("2026-11-30");
		assertThat(next.parameters()).hasSize(1);
	}

	private static String targetDateAt(String instant) {
		return new DailyTargetDateIncrementer(kstClock(instant), null).getNext(new JobParameters())
				.getString(DAILY_TARGET_DATE_PARAM);
	}

	private static Clock kstClock(String instant) {
		return Clock.fixed(Instant.parse(instant), SERVICE_ZONE);
	}

}

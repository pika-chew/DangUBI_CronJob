package com.pikachew.dangUBI.domain.trip.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** 단위 테스트: 검사 결과 생성과 재검사 */
class TripMicrotripCheckTest {

	@Test
	void 검사_시각은_밀리초_아래를_잘라_남긴다() {
		TripMicrotripCheck check = TripMicrotripCheck.builder()
				.trip(Trip.builder().vehicleId("0DS614RB2TT925001").tid(1).build())
				.coverage(coverage(MicrotripCheckStatus.VERIFIED))
				.checkedAt(Instant.parse("2026-11-26T10:00:00.123789Z"))
				.build();

		assertThat(check.getCheckedAt()).isEqualTo(Instant.parse("2026-11-26T10:00:00.123Z"));
	}

	@Test
	void 재검사하면_결과와_검사_시각을_바꾼다() {
		TripMicrotripCheck check = TripMicrotripCheck.builder()
				.trip(Trip.builder().vehicleId("0DS614RB2TT925001").tid(1).build())
				.coverage(coverage(MicrotripCheckStatus.MISMATCHED))
				.checkedAt(Instant.parse("2026-11-26T10:00:00Z"))
				.build();

		check.recheck(coverage(MicrotripCheckStatus.VERIFIED), Instant.parse("2026-11-27T10:00:00.000900Z"));

		assertThat(check.getCoverage().getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
		assertThat(check.getCheckedAt()).isEqualTo(Instant.parse("2026-11-27T10:00:00Z"));
	}

	@Test
	void 처음_만들면_microtrip을_지운_시각이_없다() {
		TripMicrotripCheck check = TripMicrotripCheck.builder()
				.trip(Trip.builder().vehicleId("0DS614RB2TT925001").tid(1).build())
				.coverage(coverage(MicrotripCheckStatus.VERIFIED))
				.checkedAt(Instant.parse("2026-11-26T10:00:00Z"))
				.build();

		assertThat(check.getMicrotripPurgedAt()).isNull();
	}

	@Test
	void microtrip을_지운_시각은_밀리초_아래를_잘라_남기고_다시_지우면_새로_고친다() {
		TripMicrotripCheck check = TripMicrotripCheck.builder()
				.trip(Trip.builder().vehicleId("0DS614RB2TT925001").tid(1).build())
				.coverage(coverage(MicrotripCheckStatus.VERIFIED))
				.checkedAt(Instant.parse("2026-11-26T10:00:00Z"))
				.build();

		check.markMicrotripPurged(Instant.parse("2026-12-03T10:00:00.456999Z"));
		assertThat(check.getMicrotripPurgedAt()).isEqualTo(Instant.parse("2026-12-03T10:00:00.456Z"));

		check.markMicrotripPurged(Instant.parse("2026-12-05T10:00:00Z"));
		assertThat(check.getMicrotripPurgedAt()).isEqualTo(Instant.parse("2026-12-05T10:00:00Z"));
	}

	private static MicrotripCoverage coverage(MicrotripCheckStatus status) {
		return MicrotripCoverage.builder().status(status).expectedCount(3).actualCount(3).distinctCount(3)
				.outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L).build();
	}

}

package com.pikachew.dangUBI.domain.trip.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;

/** 단위 테스트: 2초 칸 채움 판정과 빈 구간 집계 */
class MicrotripCoveragePolicyTest {

	private static final Duration GAP_THRESHOLD = Duration.ofSeconds(4);
	private static final Instant START = Instant.parse("2026-11-25T01:00:00Z");

	@Test
	void 칸을_모두_한_번씩_채우면_VERIFIED다() {
		// 0초부터 8초까지: 칸은 0, 2, 4, 6초
		MicrotripCoverage coverage = evaluate(8, 0, 2, 4, 6);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
		assertThat(coverage.getExpectedCount()).isEqualTo(4);
		assertThat(coverage.getActualCount()).isEqualTo(4);
		assertThat(coverage.getGapCount()).isZero();
		assertThat(coverage.getMaxGapMs()).isEqualTo(2_000L);
	}

	@Test
	void 운영_데이터처럼_ended_at이_마지막_수집_시각_더하기_2초면_기대_개수는_길이_나누기_2초다() {
		List<Integer> seconds = new ArrayList<>();
		for (int second = 0; second < 1200; second += 2) {
			seconds.add(second);
		}

		MicrotripCoverage coverage = evaluate(1200, seconds.stream().mapToInt(Integer::intValue).toArray());

		assertThat(coverage.getExpectedCount()).isEqualTo(600);
		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
	}

	@Test
	void 수집_시각_순서와_상관없이_같은_결과다() {
		List<Instant> shuffled = new ArrayList<>(times(0, 2, 4, 6));
		Collections.reverse(shuffled);

		MicrotripCoverage coverage = MicrotripCoveragePolicy.evaluate(START, at(8), shuffled, GAP_THRESHOLD);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
	}

	@Test
	void 가운데_칸이_비면_MISMATCHED이고_빈_구간을_센다() {
		MicrotripCoverage coverage = evaluate(8, 0, 2, 6);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(coverage.getActualCount()).isEqualTo(3);
		assertThat(coverage.getGapCount()).isEqualTo(1);
		assertThat(coverage.getMaxGapMs()).isEqualTo(4_000L);
	}

	@Test
	void 앞_칸이나_뒤_칸이_비어도_빈_구간으로_센다() {
		MicrotripCoverage headMissing = evaluate(8, 2, 4, 6);
		MicrotripCoverage tailMissing = evaluate(8, 0, 2, 4);

		assertThat(headMissing.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(headMissing.getGapCount()).isEqualTo(1);
		assertThat(headMissing.getMaxGapMs()).isEqualTo(4_000L);
		assertThat(tailMissing.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(tailMissing.getGapCount()).isEqualTo(1);
		assertThat(tailMissing.getMaxGapMs()).isEqualTo(4_000L);
	}

	@Test
	void microtrip이_없으면_전체가_빈_구간_하나다() {
		MicrotripCoverage coverage = evaluate(8);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(coverage.getActualCount()).isZero();
		assertThat(coverage.getGapCount()).isEqualTo(1);
		assertThat(coverage.getMaxGapMs()).isEqualTo(10_000L);
	}

	@Test
	void 같은_시각이_중복_저장되면_개수가_맞아도_MISMATCHED다() {
		// 4초 칸이 비고 2초 칸이 두 번: 전체 개수는 4개로 맞지만 서로 다른 시각은 3개다
		MicrotripCoverage coverage = evaluate(8, 0, 2, 2, 6);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(coverage.getActualCount()).isEqualTo(4);
		assertThat(coverage.getDistinctCount()).isEqualTo(3);
	}

	@Test
	void 칸을_모두_채웠어도_같은_시각이_한_번_더_있으면_MISMATCHED다() {
		MicrotripCoverage coverage = evaluate(8, 0, 2, 4, 4, 6);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(coverage.getDistinctCount()).isEqualTo(4);
		assertThat(coverage.getActualCount()).isEqualTo(5);
	}

	@Test
	void 범위_밖_microtrip이_있으면_MISMATCHED다() {
		MicrotripCoverage before = evaluate(8, -2, 0, 2, 4, 6);
		// ended_at 시각 자체는 다음 칸이라 범위 밖이다
		MicrotripCoverage atEnd = evaluate(8, 0, 2, 4, 6, 8);

		assertThat(before.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(before.getOutOfRangeCount()).isEqualTo(1);
		assertThat(atEnd.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(atEnd.getOutOfRangeCount()).isEqualTo(1);
	}

	@Test
	void 개수와_중복과_범위가_맞아도_2초_칸에서_벗어나면_MISMATCHED다() {
		// 4초 칸이 비고 5초에 하나: 4개, 중복 없음, 범위 안이지만 4초 칸은 비어 있다
		MicrotripCoverage coverage = MicrotripCoveragePolicy.evaluate(START, at(8),
				List.of(at(0), at(2), START.plusMillis(5_000), at(6)), GAP_THRESHOLD);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(coverage.getActualCount()).isEqualTo(coverage.getExpectedCount());
		assertThat(coverage.getDistinctCount()).isEqualTo(coverage.getExpectedCount());
		assertThat(coverage.getOutOfRangeCount()).isZero();
		assertThat(coverage.getOffGridCount()).isEqualTo(1);
	}

	@Test
	void 길이가_2초의_배수가_아니면_MISMATCHED다() {
		MicrotripCoverage coverage = MicrotripCoveragePolicy.evaluate(START, START.plusMillis(7_000),
				times(0, 2, 4), GAP_THRESHOLD);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
	}

	@Test
	void 간격이_누락_기준보다_짧으면_빈_구간으로_세지_않는다() {
		MicrotripCoverage coverage = MicrotripCoveragePolicy.evaluate(START, at(8),
				List.of(at(0), at(2), START.plusMillis(5_000), at(6)), GAP_THRESHOLD);

		// 2초 → 5초 간격 3초는 누락 기준(4초)보다 짧다
		assertThat(coverage.getGapCount()).isZero();
		assertThat(coverage.getMaxGapMs()).isEqualTo(3_000L);
	}

	@Test
	void started_at이나_ended_at이_없으면_UNVERIFIABLE이고_기대_개수는_비운다() {
		MicrotripCoverage noStart = MicrotripCoveragePolicy.evaluate(null, at(8), times(0, 2), GAP_THRESHOLD);
		MicrotripCoverage noEnd = MicrotripCoveragePolicy.evaluate(START, null, times(0, 2, 2), GAP_THRESHOLD);

		assertThat(noStart.getStatus()).isEqualTo(MicrotripCheckStatus.UNVERIFIABLE);
		assertThat(noStart.getExpectedCount()).isNull();
		assertThat(noStart.getGapCount()).isNull();
		assertThat(noStart.getActualCount()).isEqualTo(2);
		assertThat(noEnd.getStatus()).isEqualTo(MicrotripCheckStatus.UNVERIFIABLE);
		assertThat(noEnd.getActualCount()).isEqualTo(3);
		assertThat(noEnd.getDistinctCount()).isEqualTo(2);
	}

	@Test
	void ended_at이_started_at보다_앞서면_UNVERIFIABLE이다() {
		MicrotripCoverage coverage = MicrotripCoveragePolicy.evaluate(at(8), START, times(0, 2), GAP_THRESHOLD);

		assertThat(coverage.getStatus()).isEqualTo(MicrotripCheckStatus.UNVERIFIABLE);
	}

	/** START부터 durationSeconds 길이의 trip을 seconds(START 기준 초)의 수집 시각으로 판정한다 */
	private static MicrotripCoverage evaluate(int durationSeconds, int... seconds) {
		return MicrotripCoveragePolicy.evaluate(START, at(durationSeconds), times(seconds), GAP_THRESHOLD);
	}

	private static List<Instant> times(int... seconds) {
		return Arrays.stream(seconds).mapToObj(MicrotripCoveragePolicyTest::at).toList();
	}

	private static Instant at(int seconds) {
		return START.plusSeconds(seconds);
	}

}

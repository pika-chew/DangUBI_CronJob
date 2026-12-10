package com.pikachew.dangUBI.domain.trip.policy;

import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_INTERVAL;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;

/**
 * trip 하나의 microtrip이 started_at부터 ended_at까지 2초 칸을 빠짐없이 한 번씩 채웠는지 판정한다 (docs/microtrip-check-spec.md).
 *
 * 칸은 started_at, started_at + 2초, …, ended_at - 2초이고, 칸 수는 (ended_at - started_at) / 2초다.
 * 아래가 모두 맞으면 모든 칸이 정확히 하나씩 채워진 것이라 VERIFIED다. 허용 오차는 두지 않는다.
 * VERIFIED는 점수를 앞당기는 근거라, 오차를 허용하면 그 trip에 데이터가 늦게 들어올 수 있기 때문이다.
 * 1. 길이(ended_at - started_at)가 2초의 배수
 * 2. 범위(started_at 이상, ended_at 미만) 밖 microtrip 0건. scoreJob은 범위와 상관없이 trip의 microtrip을 모두 읽는다
 * 3. 범위 안 microtrip이 모두 started_at에서 2초의 배수만큼 떨어짐
 * 4. 서로 다른 수집 시각 수 = 전체 수 = 칸 수
 *
 * 누락 기준(gapThreshold)은 판정에 쓰지 않고 gapCount를 세는 데만 쓴다. 나중에 알림이 이 값을 본다.
 */
public final class MicrotripCoveragePolicy {

	private MicrotripCoveragePolicy() {
	}

	/**
	 * @param startedAt    ty=3의 시작 시각. 없으면 UNVERIFIABLE
	 * @param endedAt      ty=3의 종료 시각. 없으면 UNVERIFIABLE
	 * @param collectedAts trip에 저장된 microtrip의 수집 시각. 순서는 상관없다
	 * @param gapThreshold 이어지는 두 수집 시각 사이가 이 이상이면 빈 구간 하나로 센다
	 */
	public static MicrotripCoverage evaluate(Instant startedAt, Instant endedAt, Collection<Instant> collectedAts,
			Duration gapThreshold) {
		List<Instant> sorted = collectedAts.stream().sorted().toList();
		int actualCount = sorted.size();
		int distinctCount = (int) sorted.stream().distinct().count();
		if (startedAt == null || endedAt == null || endedAt.isBefore(startedAt)) {
			return MicrotripCoverage.builder()
					.status(MicrotripCheckStatus.UNVERIFIABLE)
					.actualCount(actualCount)
					.distinctCount(distinctCount)
					.build();
		}

		long intervalMs = TRIP_MICROTRIP_INTERVAL.toMillis();
		long durationMs = Duration.between(startedAt, endedAt).toMillis();
		int expectedCount = (int) (durationMs / intervalMs);
		int outOfRangeCount = 0;
		int offGridCount = 0;
		int gapCount = 0;
		long maxGapMs = 0;
		// 첫 칸 바로 앞을 이전 시각으로 두면, 앞이 빈 경우도 사이 간격과 같은 방법으로 센다
		Instant previous = startedAt.minus(TRIP_MICROTRIP_INTERVAL);
		for (Instant collectedAt : sorted) {
			if (collectedAt.isBefore(startedAt) || !collectedAt.isBefore(endedAt)) {
				outOfRangeCount++;
				continue;
			}
			if (Duration.between(startedAt, collectedAt).toMillis() % intervalMs != 0) {
				offGridCount++;
			}
			long gapMs = Duration.between(previous, collectedAt).toMillis();
			gapCount += gapMs >= gapThreshold.toMillis() ? 1 : 0;
			maxGapMs = Math.max(maxGapMs, gapMs);
			previous = collectedAt;
		}
		// ended_at은 마지막 칸이 끝나는 시각이라, 마지막 수집 시각과의 간격도 빠짐없으면 2초다
		long tailGapMs = Duration.between(previous, endedAt).toMillis();
		gapCount += tailGapMs >= gapThreshold.toMillis() ? 1 : 0;
		maxGapMs = Math.max(maxGapMs, tailGapMs);

		boolean verified = durationMs % intervalMs == 0
				&& outOfRangeCount == 0
				&& offGridCount == 0
				&& actualCount == expectedCount
				&& distinctCount == expectedCount;
		return MicrotripCoverage.builder()
				.status(verified ? MicrotripCheckStatus.VERIFIED : MicrotripCheckStatus.MISMATCHED)
				.expectedCount(expectedCount)
				.actualCount(actualCount)
				.distinctCount(distinctCount)
				.outOfRangeCount(outOfRangeCount)
				.offGridCount(offGridCount)
				.gapCount(gapCount)
				.maxGapMs(maxGapMs)
				.build();
	}

}

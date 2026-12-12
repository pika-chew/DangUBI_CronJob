package com.pikachew.dangUBI.batch.score.reader;

import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.batch.score.config.ScoreProperties;
import com.pikachew.dangUBI.batch.score.dto.TripScoreResult;
import com.pikachew.dangUBI.batch.score.writer.TripScoreMetricWriter;
import com.pikachew.dangUBI.domain.score.entity.ScoreTally;
import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;
import com.pikachew.dangUBI.domain.score.repository.TripScoreMetricRepository;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

/**
 * DB 통합 테스트: 지표가 없고 적재가 끝난 COMPLETED trip만 id 순서로 페이지를 넘기며 읽고, Writer가 지표를 저장한다.
 * 적재가 끝난 trip은 대기 시간이 지났거나, microtrip 검사에서 VERIFIED를 받고 그 뒤에 새로 적재된 데이터가 없는 trip이다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ScoreTripReaderTest {

	@Autowired
	private TripScoreMetricRepository metricRepository;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private TripScoreMetricWriter writer;

	@Autowired
	private ScoreProperties scoreProperties;

	@Test
	void 지표가_없는_COMPLETED_trip만_페이지를_넘기며_id_순서로_읽는다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip first = completed(vehicleId, 1);
		tripRepository.save(Trip.builder().vehicleId(vehicleId).tid(2).build());
		Trip scored = completed(vehicleId, 3);
		metricRepository.save(metric(scored));
		Trip second = completed(vehicleId, 4);
		Trip third = completed(vehicleId, 5);
		tripRepository.flush();

		ScoreTripReader reader = reader(2, Duration.ZERO);

		assertThat(readAll(reader)).containsExactly(first.getId(), second.getId(), third.getId());
	}

	@Test
	void Writer가_저장한_trip은_다음_실행에서_읽지_않는다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip trip = completed(vehicleId, 1);

		writer.write(new Chunk<>(List.of(new TripScoreResult(metric(trip), List.of()))));
		metricRepository.flush();

		assertThat(metricRepository.count()).isEqualTo(1);
		assertThat(readAll(reader(10, Duration.ZERO))).isEmpty();
	}

	@Test
	void 마지막_적재_후_대기_시간이_지나지_않은_trip은_읽지_않는다() {
		String vehicleId = "0DS614RB2TT925001";
		completed(vehicleId, 1);
		tripRepository.flush();

		assertThat(readAll(reader(10, Duration.ofHours(24)))).isEmpty();
	}

	@Test
	void 늦게_들어온_microtrip으로_다시_적재된_trip은_대기_시간을_다시_기다린다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip trip = completed(vehicleId, 1);
		tripRepository.flush();
		// 기준을 1ms 앞으로 당겨, 이 뒤에 고친 trip은 같은 밀리초여도 기준보다 늦다
		ScoreTripReader startedBeforeLateIngest = reader(10, Duration.ofMillis(1));

		// 수집 범위 안쪽의 microtrip이 늦게 적재되어 ingestJob이 적재 시각을 다시 남긴 상황
		trip.recordIngestedAt(Instant.now());
		tripRepository.flush();

		assertThat(readAll(startedBeforeLateIngest)).isEmpty();
		assertThat(readAll(reader(10, Duration.ZERO))).containsExactly(trip.getId());
	}

	@Test
	void 적재_시각이_없는_trip은_읽지_않는다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip trip = Trip.builder().vehicleId(vehicleId).tid(1).build();
		trip.complete(trip(vehicleId, 1, "2026-11-25T00:00:00Z", "2026-11-25T00:20:00Z", 12_000));
		tripRepository.saveAndFlush(trip);

		assertThat(readAll(reader(10, Duration.ZERO))).isEmpty();
	}

	@Test
	void 검사에서_VERIFIED를_받고_그_뒤에_적재가_없으면_대기_시간을_기다리지_않는다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip verified = completed(vehicleId, 1);
		checkRepository.save(check(verified, MicrotripCheckStatus.VERIFIED, verified.getLastIngestedAt()));
		Trip mismatched = completed(vehicleId, 2);
		checkRepository.save(check(mismatched, MicrotripCheckStatus.MISMATCHED, mismatched.getLastIngestedAt()));
		Trip unverifiable = completed(vehicleId, 3);
		checkRepository.save(check(unverifiable, MicrotripCheckStatus.UNVERIFIABLE, unverifiable.getLastIngestedAt()));
		completed(vehicleId, 4);
		tripRepository.flush();

		assertThat(readAll(reader(10, Duration.ofHours(24)))).containsExactly(verified.getId());
	}

	@Test
	void VERIFIED를_받은_뒤에_새로_적재된_trip은_대기_시간을_다시_기다린다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip trip = completed(vehicleId, 1);
		checkRepository.save(check(trip, MicrotripCheckStatus.VERIFIED, trip.getLastIngestedAt().minusMillis(1)));
		tripRepository.flush();

		assertThat(readAll(reader(10, Duration.ofHours(24)))).isEmpty();
	}

	@Test
	void 이미_지표가_있는_trip은_VERIFIED를_받아도_다시_읽지_않는다() {
		String vehicleId = "0DS614RB2TT925001";
		Trip trip = completed(vehicleId, 1);
		metricRepository.save(metric(trip));
		checkRepository.save(check(trip, MicrotripCheckStatus.VERIFIED, trip.getLastIngestedAt()));
		tripRepository.flush();

		assertThat(readAll(reader(10, Duration.ZERO))).isEmpty();
	}

	private static TripMicrotripCheck check(Trip trip, MicrotripCheckStatus status, Instant checkedAt) {
		return TripMicrotripCheck.builder()
				.trip(trip)
				.coverage(MicrotripCoverage.builder().status(status).expectedCount(600).actualCount(600).distinctCount(600)
						.outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L).build())
				.checkedAt(checkedAt)
				.build();
	}

	private ScoreTripReader reader(int pageSize, Duration settleDelay) {
		return new ScoreTripReader(metricRepository, new ScoreProperties(scoreProperties.basis(), pageSize,
				scoreProperties.maneuverGap(), settleDelay, scoreProperties.weights(), scoreProperties.nightRates(),
				scoreProperties.bases()));
	}

	private Trip completed(String vehicleId, long tid) {
		Trip trip = Trip.builder().vehicleId(vehicleId).tid(tid).build();
		trip.complete(trip(vehicleId, tid, "2026-11-25T00:00:00Z", "2026-11-25T00:20:00Z", 12_000));
		trip.recordIngestedAt(Instant.now());
		return tripRepository.save(trip);
	}

	private static TripScoreMetric metric(Trip trip) {
		return TripScoreMetric.builder()
				.trip(trip)
				.vehicleId(trip.getVehicleId())
				.endedAt(Instant.parse("2026-11-25T00:20:00Z"))
				.tally(ScoreTally.builder().distanceM(12_000).build())
				.build();
	}

	private static List<Long> readAll(ScoreTripReader reader) {
		List<Long> ids = new ArrayList<>();
		for (Long id = reader.read(); id != null; id = reader.read()) {
			ids.add(id);
		}
		return ids;
	}

}

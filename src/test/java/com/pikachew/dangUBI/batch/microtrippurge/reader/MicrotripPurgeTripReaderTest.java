package com.pikachew.dangUBI.batch.microtrippurge.reader;

import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.batch.microtrippurge.config.MicrotripPurgeProperties;
import com.pikachew.dangUBI.domain.score.entity.ScoreTally;
import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;
import com.pikachew.dangUBI.domain.score.repository.TripScoreMetricRepository;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MicrotripPurgeTripReaderTest {

	private static final String VIN = "0DS614RB2TT925001";
	private static final Duration RETENTION = Duration.ofDays(7);
	private static final Instant LONG_AGO = Instant.now().minus(Duration.ofDays(10));

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private TripScoreMetricRepository metricRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void 점수를_매긴_지_보관_기간이_지나고_최신_검사가_있는_COMPLETED_trip만_페이지를_넘기며_id_순서로_읽는다() {
		Trip first = completed(1, LONG_AGO);
		scored(first, Instant.now().minus(Duration.ofDays(8)));
		checked(first, LONG_AGO, null);
		Trip notScored = completed(2, LONG_AGO);
		checked(notScored, LONG_AGO, null);
		Trip recentlyScored = completed(3, LONG_AGO);
		scored(recentlyScored, Instant.now().minus(Duration.ofDays(6)));
		checked(recentlyScored, LONG_AGO, null);
		Trip notChecked = completed(4, LONG_AGO);
		scored(notChecked, LONG_AGO);
		Trip staleCheck = completed(5, LONG_AGO.plusSeconds(1));
		scored(staleCheck, LONG_AGO);
		checked(staleCheck, LONG_AGO, null);
		Trip inProgress = tripRepository.save(Trip.builder().vehicleId(VIN).tid(6).build());
		scored(inProgress, LONG_AGO);
		checked(inProgress, LONG_AGO, null);
		Trip second = completed(7, LONG_AGO);
		scored(second, LONG_AGO);
		checked(second, LONG_AGO, null);
		tripRepository.flush();

		assertThat(readAll(reader(1))).containsExactly(first.getId(), second.getId());
	}

	@Test
	void 이미_지운_trip은_지운_뒤에_다시_적재된_경우에만_읽는다() {
		Trip purged = completed(1, LONG_AGO);
		scored(purged, LONG_AGO);
		checked(purged, LONG_AGO, LONG_AGO.plusSeconds(60));
		Trip reingested = completed(2, LONG_AGO.plusSeconds(120));
		scored(reingested, LONG_AGO);
		checked(reingested, LONG_AGO, LONG_AGO.plusSeconds(60));
		Trip purgedWithoutIngestedAt = completed(3, null);
		scored(purgedWithoutIngestedAt, LONG_AGO);
		checked(purgedWithoutIngestedAt, LONG_AGO, LONG_AGO.plusSeconds(60));
		tripRepository.flush();

		assertThat(readAll(reader(10))).containsExactly(reingested.getId());
	}

	@Test
	void 적재_시각이_없는_trip은_검사_결과가_있으면_읽는다() {
		Trip trip = completed(1, null);
		scored(trip, LONG_AGO);
		checked(trip, LONG_AGO, null);
		tripRepository.flush();

		assertThat(readAll(reader(10))).containsExactly(trip.getId());
	}

	private MicrotripPurgeTripReader reader(int pageSize) {
		return new MicrotripPurgeTripReader(checkRepository, new MicrotripPurgeProperties(pageSize, RETENTION));
	}

	private Trip completed(long tid, Instant ingestedAt) {
		Trip trip = Trip.builder().vehicleId(VIN).tid(tid).build();
		trip.complete(trip(VIN, tid, "2026-11-25T00:00:00Z", "2026-11-25T00:20:00Z", 12_000));
		if (ingestedAt != null) {
			trip.recordIngestedAt(ingestedAt);
		}
		return tripRepository.save(trip);
	}

	/** 지표 생성 시각은 Hibernate가 저장할 때 채우므로, 저장한 뒤 DB 값을 바꿔 과거에 만든 지표로 만든다 */
	private void scored(Trip trip, Instant scoredAt) {
		TripScoreMetric metric = metricRepository.saveAndFlush(TripScoreMetric.builder()
				.trip(trip)
				.vehicleId(VIN)
				.endedAt(Instant.parse("2026-11-25T00:20:00Z"))
				.tally(ScoreTally.builder().distanceM(12_000).build())
				.build());
		jdbcTemplate.update("update trip_score_metric set created_at = ? where id = ?", Timestamp.from(scoredAt), metric.getId());
	}

	private void checked(Trip trip, Instant checkedAt, Instant purgedAt) {
		TripMicrotripCheck check = TripMicrotripCheck.builder()
				.trip(trip)
				.coverage(MicrotripCoverage.builder().status(MicrotripCheckStatus.VERIFIED).expectedCount(600)
						.actualCount(600).distinctCount(600).outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L)
						.build())
				.checkedAt(checkedAt)
				.build();
		if (purgedAt != null) {
			check.markMicrotripPurged(purgedAt);
		}
		checkRepository.save(check);
	}

	private static List<Long> readAll(MicrotripPurgeTripReader reader) {
		List<Long> ids = new ArrayList<>();
		for (Long id = reader.read(); id != null; id = reader.read()) {
			ids.add(id);
		}
		return ids;
	}

}

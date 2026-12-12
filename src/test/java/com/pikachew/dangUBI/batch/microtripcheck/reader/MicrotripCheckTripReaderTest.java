package com.pikachew.dangUBI.batch.microtripcheck.reader;

import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.batch.microtripcheck.config.MicrotripCheckProperties;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

/** DB 통합 테스트: 결과가 없거나 검사 뒤 새로 적재된 COMPLETED trip만 id 순서로 페이지를 넘기며 읽는다 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MicrotripCheckTripReaderTest {

	private static final String VIN = "0DS614RB2TT925001";
	private static final Instant INGESTED_AT = Instant.parse("2026-11-26T10:00:00Z");

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private TripRepository tripRepository;

	@Test
	void 결과가_없는_COMPLETED_trip만_페이지를_넘기며_id_순서로_읽는다() {
		Trip first = completed(1, INGESTED_AT);
		tripRepository.save(Trip.builder().vehicleId(VIN).tid(2).build());
		Trip checked = completed(3, INGESTED_AT);
		checkRepository.save(check(checked, INGESTED_AT));
		Trip second = completed(4, INGESTED_AT);
		Trip third = completed(5, INGESTED_AT);
		tripRepository.flush();

		assertThat(readAll(reader(2))).containsExactly(first.getId(), second.getId(), third.getId());
	}

	@Test
	void 검사_뒤에_새로_적재된_trip은_다시_읽는다() {
		Trip stale = completed(1, INGESTED_AT.plusSeconds(1));
		checkRepository.save(check(stale, INGESTED_AT));
		Trip sameMillis = completed(2, INGESTED_AT);
		checkRepository.save(check(sameMillis, INGESTED_AT));
		tripRepository.flush();

		assertThat(readAll(reader(10))).containsExactly(stale.getId());
	}

	@Test
	void 적재_시각이_없는_trip은_결과가_없을_때만_읽는다() {
		Trip unchecked = completed(1, null);
		Trip checked = completed(2, null);
		checkRepository.save(check(checked, INGESTED_AT));
		tripRepository.flush();

		assertThat(readAll(reader(10))).containsExactly(unchecked.getId());
	}

	@Test
	void microtrip을_지운_trip은_그_뒤에_다시_적재돼도_읽지_않는다() {
		Trip purged = completed(1, INGESTED_AT.plusSeconds(60));
		TripMicrotripCheck check = check(purged, INGESTED_AT);
		check.markMicrotripPurged(INGESTED_AT.plusSeconds(30));
		checkRepository.save(check);
		Trip stale = completed(2, INGESTED_AT.plusSeconds(60));
		checkRepository.save(check(stale, INGESTED_AT));
		tripRepository.flush();

		assertThat(readAll(reader(10))).containsExactly(stale.getId());
	}

	private MicrotripCheckTripReader reader(int pageSize) {
		return new MicrotripCheckTripReader(checkRepository, new MicrotripCheckProperties(pageSize, Duration.ofSeconds(4)));
	}

	private Trip completed(long tid, Instant ingestedAt) {
		Trip trip = Trip.builder().vehicleId(VIN).tid(tid).build();
		trip.complete(trip(VIN, tid, "2026-11-25T00:00:00Z", "2026-11-25T00:20:00Z", 12_000));
		if (ingestedAt != null) {
			trip.recordIngestedAt(ingestedAt);
		}
		return tripRepository.save(trip);
	}

	private static TripMicrotripCheck check(Trip trip, Instant checkedAt) {
		return TripMicrotripCheck.builder()
				.trip(trip)
				.coverage(MicrotripCoverage.builder().status(MicrotripCheckStatus.VERIFIED).expectedCount(600)
						.actualCount(600).distinctCount(600).outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L)
						.build())
				.checkedAt(checkedAt)
				.build();
	}

	private static List<Long> readAll(MicrotripCheckTripReader reader) {
		List<Long> ids = new ArrayList<>();
		for (Long id = reader.read(); id != null; id = reader.read()) {
			ids.add(id);
		}
		return ids;
	}

}

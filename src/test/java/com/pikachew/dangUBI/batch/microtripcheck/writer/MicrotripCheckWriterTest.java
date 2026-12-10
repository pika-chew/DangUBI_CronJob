package com.pikachew.dangUBI.batch.microtripcheck.writer;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.batch.microtripcheck.dto.MicrotripCheckResult;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

import jakarta.persistence.EntityManager;

/** DB 통합 테스트: 처음 검사한 trip은 결과를 만들고, 다시 검사한 trip은 있던 결과를 고친다 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MicrotripCheckWriterTest {

	private static final String VIN = "0DS614RB2TT925001";

	@Autowired
	private MicrotripCheckWriter writer;

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 처음_검사한_trip은_결과를_만든다() {
		Trip trip = tripRepository.save(Trip.builder().vehicleId(VIN).tid(1).build());

		writer.write(new Chunk<>(List.of(result(trip, MicrotripCheckStatus.VERIFIED, "2026-11-26T10:00:00Z"))));
		entityManager.flush();
		entityManager.clear();

		TripMicrotripCheck saved = checkRepository.findAll().get(0);
		assertThat(saved.getTrip().getId()).isEqualTo(trip.getId());
		assertThat(saved.getCoverage().getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
	}

	@Test
	void 다시_검사한_trip은_있던_결과를_고치고_새로_만들지_않는다() {
		Trip rechecked = tripRepository.save(Trip.builder().vehicleId(VIN).tid(1).build());
		Trip fresh = tripRepository.save(Trip.builder().vehicleId(VIN).tid(2).build());
		writer.write(new Chunk<>(List.of(result(rechecked, MicrotripCheckStatus.MISMATCHED, "2026-11-26T10:00:00Z"))));
		entityManager.flush();
		entityManager.clear();

		writer.write(new Chunk<>(List.of(
				result(tripRepository.findById(rechecked.getId()).orElseThrow(), MicrotripCheckStatus.VERIFIED, "2026-11-27T10:00:00Z"),
				result(fresh, MicrotripCheckStatus.MISMATCHED, "2026-11-27T10:00:00Z"))));
		entityManager.flush();
		entityManager.clear();

		assertThat(checkRepository.count()).isEqualTo(2);
		TripMicrotripCheck updated = checkRepository.findByTripIn(List.of(tripRepository.getReferenceById(rechecked.getId())))
				.get(0);
		assertThat(updated.getCoverage().getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
		assertThat(updated.getCheckedAt()).isEqualTo(Instant.parse("2026-11-27T10:00:00Z"));
	}

	private static MicrotripCheckResult result(Trip trip, MicrotripCheckStatus status, String checkedAt) {
		MicrotripCoverage coverage = MicrotripCoverage.builder().status(status).expectedCount(3).actualCount(3)
				.distinctCount(3).outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L).build();
		return new MicrotripCheckResult(trip, coverage, Instant.parse(checkedAt));
	}

}

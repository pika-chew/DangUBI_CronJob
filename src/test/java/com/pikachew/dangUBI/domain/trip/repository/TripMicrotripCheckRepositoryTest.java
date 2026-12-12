package com.pikachew.dangUBI.domain.trip.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;

import jakarta.persistence.EntityManager;

/** DB 통합 테스트: 운영과 같은 DDL로 만든 trip_microtrip_check 테이블에 저장·조회한다 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TripMicrotripCheckRepositoryTest {

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 검사_결과를_저장하고_다시_읽는다() {
		Trip trip = savedTrip(1);
		MicrotripCoverage coverage = MicrotripCoverage.builder().status(MicrotripCheckStatus.MISMATCHED)
				.expectedCount(600).actualCount(598).distinctCount(598).outOfRangeCount(0).offGridCount(0)
				.gapCount(1).maxGapMs(6_000L).build();

		Long id = checkRepository.saveAndFlush(check(trip, coverage)).getId();
		entityManager.clear();

		TripMicrotripCheck found = checkRepository.findById(id).orElseThrow();
		assertThat(found.getCoverage()).isEqualTo(coverage);
		assertThat(found.getCheckedAt()).isEqualTo(Instant.parse("2026-11-26T10:00:00Z"));
		assertThat(found.getCreatedAt()).isNotNull();
	}

	@Test
	void 기대_개수를_정할_수_없는_결과는_빈_값으로_저장한다() {
		Trip trip = savedTrip(1);
		MicrotripCoverage coverage = MicrotripCoverage.builder().status(MicrotripCheckStatus.UNVERIFIABLE)
				.actualCount(3).distinctCount(3).build();

		Long id = checkRepository.saveAndFlush(check(trip, coverage)).getId();
		entityManager.clear();

		assertThat(checkRepository.findById(id).orElseThrow().getCoverage()).isEqualTo(coverage);
	}

	@Test
	void 같은_trip의_검사_결과는_두_번_저장되지_않는다() {
		Trip trip = savedTrip(1);
		checkRepository.saveAndFlush(check(trip, verified()));

		assertThatThrownBy(() -> checkRepository.saveAndFlush(check(trip, verified())))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	private Trip savedTrip(long tid) {
		return tripRepository.save(Trip.builder().vehicleId("0DS614RB2TT925001").tid(tid).build());
	}

	private static TripMicrotripCheck check(Trip trip, MicrotripCoverage coverage) {
		return TripMicrotripCheck.builder()
				.trip(trip)
				.coverage(coverage)
				.checkedAt(Instant.parse("2026-11-26T10:00:00Z"))
				.build();
	}

	private static MicrotripCoverage verified() {
		return MicrotripCoverage.builder().status(MicrotripCheckStatus.VERIFIED).expectedCount(3).actualCount(3)
				.distinctCount(3).outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L).build();
	}

}

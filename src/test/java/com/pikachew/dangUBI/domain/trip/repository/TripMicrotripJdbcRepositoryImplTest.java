package com.pikachew.dangUBI.domain.trip.repository;

import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_INSERT_BATCH_SIZE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.model.MicrotripSnapshot;
import com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures;

import jakarta.persistence.EntityManager;

/** DB 통합 테스트: H2에 운영과 같은 DDL로 테이블을 만들고 JDBC 조회·batch insert 결과를 확인한다 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TripMicrotripJdbcRepositoryImplTest {

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripRepository microtripRepository;

	@Autowired
	private EntityManager entityManager;

	private Trip trip;

	@BeforeEach
	void saveTrip() {
		trip = tripRepository.save(Trip.builder().vehicleId("vehicle-001").tid(354).build());
	}

	@Test
	void 넣은_값을_UTC_시각_그대로_다시_읽는다() {
		microtripRepository.insertAll(List.of(
				microtrip("m1", "2026-11-10T10:00:00.123Z", "2026-11-10T10:00:05Z", 80, (short) 3),
				microtrip("m2", "2026-11-10T10:00:02Z", null, null, null)));
		entityManager.clear();

		List<TripMicrotrip> saved = microtripRepository.findByTripOrderByCollectedAt(trip);

		assertThat(saved)
				.extracting(TripMicrotrip::getIdempotencyKey, TripMicrotrip::getCollectedAt, TripMicrotrip::getReceivedAt,
						TripMicrotrip::getSpeed, TripMicrotrip::getEventMask)
				.containsExactly(
						tuple("m1", Instant.parse("2026-11-10T10:00:00.123Z"), Instant.parse("2026-11-10T10:00:05Z"),
								80, (short) 3),
						tuple("m2", Instant.parse("2026-11-10T10:00:02Z"), null, null, null));
		assertThat(saved).allSatisfy(microtrip -> {
			assertThat(microtrip.getId()).isNotNull();
			assertThat(microtrip.getCreatedAt()).isNotNull();
			assertThat(microtrip.getUpdatedAt()).isNotNull();
		});
	}

	@Test
	void 같은_수집_시각과_idempotencyKey를_다시_넣으면_유니크_제약_위반으로_실패한다() {
		microtripRepository.insertAll(List.of(microtrip("m1", "2026-11-10T10:00:00Z", null, 10, null)));

		assertThatThrownBy(() -> microtripRepository.insertAll(
				List.of(microtrip("m1", "2026-11-10T10:00:00Z", null, 99, null))))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 저장된_microtrip의_idempotencyKey만_돌려준다() {
		microtripRepository.insertAll(List.of(
				microtrip("m1", "2026-11-10T10:00:00.123Z", null, 10, null),
				microtrip("m2", "2026-11-10T10:00:02Z", null, 20, null)));

		List<String> saved = microtripRepository.findSavedIdempotencyKeys(List.of(
				snapshot("m1", "2026-11-10T10:00:00.123Z"),
				snapshot("m3", "2026-11-10T10:00:04Z"),
				snapshot("m2", "2026-11-10T10:00:02Z")));

		assertThat(saved).containsExactlyInAnyOrder("m1", "m2");
	}

	@Test
	void 저장된_키_조회에_빈_목록을_주면_빈_목록을_돌려준다() {
		assertThat(microtripRepository.findSavedIdempotencyKeys(List.of())).isEmpty();
	}

	@Test
	void 한_번에_보내는_건수보다_많아도_모두_넣는다() {
		int count = TRIP_MICROTRIP_INSERT_BATCH_SIZE * 2 + 1;
		List<TripMicrotrip> microtrips = IntStream.range(0, count)
				.mapToObj(i -> microtrip("m" + i, "2026-11-10T10:00:00Z", null, i, null))
				.toList();

		microtripRepository.insertAll(microtrips);

		assertThat(microtripRepository.count()).isEqualTo(count);
	}

	@Test
	void 빈_목록이면_아무것도_넣지_않는다() {
		microtripRepository.insertAll(List.of());

		assertThat(microtripRepository.count()).isZero();
	}

	private static MicrotripSnapshot snapshot(String key, String collectedAt) {
		return TripSnapshotFixtures.microtrip("vehicle-001", 354, key, collectedAt);
	}

	private TripMicrotrip microtrip(String key, String collectedAt, String receivedAt, Integer speed, Short eventMask) {
		return TripMicrotrip.builder()
				.trip(trip)
				.idempotencyKey(key)
				.collectedAt(Instant.parse(collectedAt))
				.receivedAt(receivedAt == null ? null : Instant.parse(receivedAt))
				.speed(speed)
				.eventMask(eventMask)
				.build();
	}

}

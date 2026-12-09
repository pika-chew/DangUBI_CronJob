package com.pikachew.dangUBI.batch.score.writer;

import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.batch.score.dto.TripScoreResult;
import com.pikachew.dangUBI.domain.outbox.entity.Outbox;
import com.pikachew.dangUBI.domain.outbox.entity.OutboxAggregateType;
import com.pikachew.dangUBI.domain.outbox.entity.OutboxEventType;
import com.pikachew.dangUBI.domain.outbox.entity.OutboxStatus;
import com.pikachew.dangUBI.domain.outbox.model.TripEventsOutboxPayload;
import com.pikachew.dangUBI.domain.outbox.repository.OutboxRepository;
import com.pikachew.dangUBI.domain.score.entity.DrivingEvent;
import com.pikachew.dangUBI.domain.score.entity.DrivingEventType;
import com.pikachew.dangUBI.domain.score.entity.ScoreTally;
import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;
import com.pikachew.dangUBI.domain.score.repository.DrivingEventRepository;
import com.pikachew.dangUBI.domain.score.repository.TripScoreMetricRepository;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

import jakarta.persistence.EntityManager;
import tools.jackson.databind.json.JsonMapper;

/** DB 통합 테스트: trip 지표, 개별 운전 이벤트, TRIP_EVENTS_RECORDED outbox를 함께 저장한다. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TripScoreMetricWriterTest {

	private static final String VIN = "0DS614RB2TT925001";

	@Autowired
	private TripScoreMetricWriter writer;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripRepository microtripRepository;

	@Autowired
	private TripScoreMetricRepository metricRepository;

	@Autowired
	private DrivingEventRepository drivingEventRepository;

	@Autowired
	private OutboxRepository outboxRepository;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private EntityManager entityManager;

	private long tid;

	@Test
	void 지표와_이벤트와_trip당_outbox_한_행을_저장한다() {
		Trip trip = savedTrip();
		TripMicrotrip first = savedMicrotrip(trip, "2026-11-25T00:10:00Z");
		TripMicrotrip second = savedMicrotrip(trip, "2026-11-25T00:12:00Z");

		writer.write(new Chunk<>(List.of(new TripScoreResult(metric(trip), List.of(
				event(trip, DrivingEventType.BRAKE, first, 0),
				event(trip, DrivingEventType.OVERSPEED, second, 0.05))))));

		assertThat(metricRepository.count()).isEqualTo(1);
		assertThat(drivingEventRepository.findByTripOrderByStartedAtAscIdAsc(trip))
				.extracting(DrivingEvent::getEventType, DrivingEvent::getFirstMicrotrip, DrivingEvent::getVehicleId)
				.containsExactly(
						tuple(DrivingEventType.BRAKE, first, VIN),
						tuple(DrivingEventType.OVERSPEED, second, VIN));
		List<Outbox> outboxes = outboxRepository.findAllByAggregateTypeAndAggregateIdOrderById(OutboxAggregateType.TRIP, trip.getId());
		assertThat(outboxes).singleElement().satisfies(outbox -> {
			assertThat(outbox.getEventType()).isEqualTo(OutboxEventType.TRIP_EVENTS_RECORDED);
			assertThat(outbox.getStatus()).isEqualTo(OutboxStatus.PENDING);
			assertThat(jsonMapper.readValue(outbox.getPayload(), TripEventsOutboxPayload.class))
					.isEqualTo(new TripEventsOutboxPayload(trip.getId(), VIN, 2));
		});
	}

	@Test
	void 이벤트가_없는_trip은_지표만_저장하고_outbox를_남기지_않는다() {
		Trip trip = savedTrip();

		writer.write(new Chunk<>(List.of(new TripScoreResult(metric(trip), List.of()))));

		assertThat(metricRepository.count()).isEqualTo(1);
		assertThat(drivingEventRepository.count()).isZero();
		assertThat(outboxRepository.count()).isZero();
	}

	@Test
	void 같은_trip의_같은_이벤트는_두_번_저장되지_않는다() {
		Trip trip = savedTrip();
		TripMicrotrip first = savedMicrotrip(trip, "2026-11-25T00:10:00Z");
		drivingEventRepository.saveAndFlush(event(trip, DrivingEventType.ACCEL, first, 0));

		assertThatThrownBy(() -> drivingEventRepository.saveAndFlush(event(trip, DrivingEventType.ACCEL, first, 0)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 생성_시각이_채워진다() {
		Trip trip = savedTrip();
		DrivingEvent saved = drivingEventRepository.saveAndFlush(
				event(trip, DrivingEventType.TURN, savedMicrotrip(trip, "2026-11-25T00:10:00Z"), 0));
		entityManager.clear();

		assertThat(drivingEventRepository.findById(saved.getId()).orElseThrow().getCreatedAt()).isNotNull();
	}

	private Trip savedTrip() {
		Trip trip = Trip.builder().vehicleId(VIN).tid(++tid).build();
		trip.complete(trip(VIN, tid, "2026-11-25T00:00:00Z", "2026-11-25T00:20:00Z", 12_000));
		return tripRepository.save(trip);
	}

	private TripMicrotrip savedMicrotrip(Trip trip, String collectedAt) {
		return microtripRepository.save(TripMicrotrip.builder()
				.trip(trip)
				.idempotencyKey("mt-" + trip.getTid() + "-" + collectedAt)
				.collectedAt(Instant.parse(collectedAt))
				.speed(60)
				.eventMask((short) 0x10)
				.build());
	}

	private static TripScoreMetric metric(Trip trip) {
		return TripScoreMetric.builder()
				.trip(trip)
				.vehicleId(VIN)
				.endedAt(trip.getEndedAt())
				.tally(ScoreTally.builder().distanceM(12_000).build())
				.build();
	}

	private static DrivingEvent event(Trip trip, DrivingEventType type, TripMicrotrip first, double overspeedKm) {
		return DrivingEvent.builder()
				.trip(trip)
				.vehicleId(VIN)
				.eventType(type)
				.firstMicrotrip(first)
				.startedAt(first.getCollectedAt())
				.endedAt(first.getCollectedAt())
				.overspeedKm(overspeedKm)
				.build();
	}

}

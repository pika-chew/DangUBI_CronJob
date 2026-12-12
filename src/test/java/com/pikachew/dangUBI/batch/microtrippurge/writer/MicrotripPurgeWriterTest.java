package com.pikachew.dangUBI.batch.microtrippurge.writer;

import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.pikachew.dangUBI.domain.score.entity.DrivingEvent;
import com.pikachew.dangUBI.domain.score.entity.DrivingEventType;
import com.pikachew.dangUBI.domain.score.repository.DrivingEventRepository;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MicrotripPurgeWriterTest {

	private static final String VIN = "0DS614RB2TT925001";
	private static final Instant START = Instant.parse("2026-11-25T00:00:00Z");

	@Autowired
	private MicrotripPurgeWriter writer;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripRepository microtripRepository;

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private DrivingEventRepository drivingEventRepository;

	@Test
	void 운전_이벤트가_가리키지_않는_microtrip만_지우고_검사_결과에_지운_시각을_남긴다() {
		Trip target = completed(1);
		microtrip(target, 0);
		TripMicrotrip eventStart = microtrip(target, 2);
		microtrip(target, 4);
		drivingEventRepository.save(event(target, eventStart));
		TripMicrotripCheck targetCheck = checked(target);
		Trip other = completed(2);
		microtrip(other, 0);
		microtrip(other, 2);
		TripMicrotripCheck otherCheck = checked(other);
		tripRepository.flush();
		Instant before = Instant.now().minusMillis(1);

		writer.write(Chunk.of(target.getId()));

		assertThat(microtripRepository.findCollectedAtByTrip(target)).containsExactly(START.plusSeconds(2));
		assertThat(microtripRepository.findCollectedAtByTrip(other)).hasSize(2);
		assertThat(checkRepository.findById(targetCheck.getId()).orElseThrow().getMicrotripPurgedAt()).isAfter(before);
		assertThat(checkRepository.findById(otherCheck.getId()).orElseThrow().getMicrotripPurgedAt()).isNull();
	}

	private Trip completed(long tid) {
		Trip trip = Trip.builder().vehicleId(VIN).tid(tid).build();
		trip.complete(trip(VIN, tid, START.toString(), START.plusSeconds(6).toString(), 12_000));
		trip.recordIngestedAt(START);
		return tripRepository.save(trip);
	}

	private TripMicrotrip microtrip(Trip trip, int second) {
		return microtripRepository.save(TripMicrotrip.builder()
				.trip(trip)
				.idempotencyKey("mt-" + trip.getTid() + "-" + second)
				.collectedAt(START.plusSeconds(second))
				.speed(60)
				.eventMask((short) 0)
				.build());
	}

	private TripMicrotripCheck checked(Trip trip) {
		return checkRepository.save(TripMicrotripCheck.builder()
				.trip(trip)
				.coverage(MicrotripCoverage.builder().status(MicrotripCheckStatus.VERIFIED).expectedCount(3)
						.actualCount(3).distinctCount(3).outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L)
						.build())
				.checkedAt(START.plusSeconds(60))
				.build());
	}

	private static DrivingEvent event(Trip trip, TripMicrotrip first) {
		return DrivingEvent.builder()
				.trip(trip)
				.vehicleId(VIN)
				.eventType(DrivingEventType.BRAKE)
				.firstMicrotrip(first)
				.startedAt(first.getCollectedAt())
				.endedAt(first.getCollectedAt())
				.overspeedKm(0)
				.build();
	}

}

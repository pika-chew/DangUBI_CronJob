package com.pikachew.dangUBI.batch.microtripcheck.processor;

import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.pikachew.dangUBI.batch.microtripcheck.config.MicrotripCheckProperties;
import com.pikachew.dangUBI.batch.microtripcheck.dto.MicrotripCheckResult;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

/** 단위 테스트: trip의 시작·종료 시각과 microtrip 수집 시각으로 판정하고, 검사 시각을 남긴다 */
class MicrotripCheckProcessorTest {

	private static final String VIN = "0DS614RB2TT925001";

	private TripRepository tripRepository;
	private TripMicrotripRepository microtripRepository;
	private MicrotripCheckProcessor processor;

	@BeforeEach
	void setUp() {
		tripRepository = mock(TripRepository.class);
		microtripRepository = mock(TripMicrotripRepository.class);
		processor = new MicrotripCheckProcessor(tripRepository, microtripRepository,
				new MicrotripCheckProperties(100, Duration.ofSeconds(4)));
	}

	@Test
	void trip의_시작부터_종료까지_microtrip을_판정한다() {
		Trip trip = completedTrip("2026-11-25T01:00:00Z", "2026-11-25T01:00:06Z");
		given(tripRepository.findById(1L)).willReturn(Optional.of(trip));
		given(microtripRepository.findCollectedAtByTrip(trip)).willReturn(List.of(
				Instant.parse("2026-11-25T01:00:00Z"), Instant.parse("2026-11-25T01:00:02Z"), Instant.parse("2026-11-25T01:00:04Z")));
		Instant before = Instant.now();

		MicrotripCheckResult result = processor.process(1L);

		assertThat(result.trip()).isSameAs(trip);
		assertThat(result.coverage().getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
		assertThat(result.coverage().getExpectedCount()).isEqualTo(3);
		assertThat(result.checkedAt()).isBetween(before, Instant.now());
	}

	@Test
	void 빈_칸이_있으면_MISMATCHED로_넘긴다() {
		Trip trip = completedTrip("2026-11-25T01:00:00Z", "2026-11-25T01:00:06Z");
		given(tripRepository.findById(1L)).willReturn(Optional.of(trip));
		given(microtripRepository.findCollectedAtByTrip(trip)).willReturn(List.of(Instant.parse("2026-11-25T01:00:00Z")));

		MicrotripCheckResult result = processor.process(1L);

		assertThat(result.coverage().getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(result.coverage().getGapCount()).isEqualTo(1);
	}

	@Test
	void 읽는_사이에_사라진_trip은_거른다() {
		given(tripRepository.findById(1L)).willReturn(Optional.empty());

		assertThat(processor.process(1L)).isNull();
	}

	private static Trip completedTrip(String startedAt, String endedAt) {
		Trip trip = Trip.builder().vehicleId(VIN).tid(1).build();
		trip.complete(trip(VIN, 1, startedAt, endedAt, 12_000));
		return trip;
	}

}

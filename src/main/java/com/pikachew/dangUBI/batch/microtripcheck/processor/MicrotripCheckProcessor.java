package com.pikachew.dangUBI.batch.microtripcheck.processor;

import java.time.Instant;
import java.util.List;

import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.microtripcheck.config.MicrotripCheckProperties;
import com.pikachew.dangUBI.batch.microtripcheck.dto.MicrotripCheckResult;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.policy.MicrotripCoveragePolicy;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

import lombok.RequiredArgsConstructor;

/**
 * microtripCheckStep의 Processor: trip 하나의 microtrip 수집 시각으로 2초 칸을 빠짐없이 채웠는지 판정한다. 저장은 Writer가 한다.
 *
 * 검사 시각은 microtrip을 읽기 전에 잡는다. 이 시각 뒤에 적재된 데이터는 이번 검사에 들어가지 않았을 수 있으므로,
 * trip.lastIngestedAt이 검사 시각보다 늦으면 결과를 믿지 않고 다시 검사한다.
 */
@Component
@RequiredArgsConstructor
public class MicrotripCheckProcessor implements ItemProcessor<Long, MicrotripCheckResult> {

	private final TripRepository tripRepository;
	private final TripMicrotripRepository microtripRepository;
	private final MicrotripCheckProperties properties;

	@Override
	public MicrotripCheckResult process(Long tripId) {
		Trip trip = tripRepository.findById(tripId).orElse(null);
		if (trip == null) {
			return null;
		}
		Instant checkedAt = Instant.now();
		List<Instant> collectedAts = microtripRepository.findCollectedAtByTrip(trip);
		return new MicrotripCheckResult(trip,
				MicrotripCoveragePolicy.evaluate(trip.getStartedAt(), trip.getEndedAt(), collectedAts, properties.gapThreshold()),
				checkedAt);
	}

}

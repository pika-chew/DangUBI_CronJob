package com.pikachew.dangUBI.batch.microtripcheck.writer;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.microtripcheck.dto.MicrotripCheckResult;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * microtripCheckStep의 Writer: 처음 검사한 trip은 결과 행을 만들고, 다시 검사한 trip은 있던 행을 고친다.
 * 한 chunk가 한 트랜잭션이라, 실패하면 그 chunk의 결과는 하나도 남지 않고 다시 실행할 때 다시 검사된다.
 * 같은 trip의 결과가 두 번 생기는 것은 trip_microtrip_check.trip_id 유니크 제약이 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MicrotripCheckWriter implements ItemWriter<MicrotripCheckResult> {

	private final TripMicrotripCheckRepository checkRepository;

	@Override
	public void write(Chunk<? extends MicrotripCheckResult> chunk) {
		Map<Long, TripMicrotripCheck> existing = findExisting(chunk.getItems());
		List<TripMicrotripCheck> checks = chunk.getItems().stream()
				.map(result -> apply(existing.get(result.trip().getId()), result))
				.toList();
		checkRepository.saveAll(checks);
		Map<MicrotripCheckStatus, Long> statusCounts = checks.stream()
				.collect(Collectors.groupingBy(check -> check.getCoverage().getStatus(), Collectors.counting()));
		log.info("microtrip check chunk: trip {}건 검사 (새로 {}건, 재검사 {}건), 결과 {}",
				checks.size(), checks.size() - existing.size(), existing.size(), statusCounts);
	}

	/** chunk에 든 trip 중 이미 검사 결과가 있는 trip의 결과. trip id로 찾는다 */
	private Map<Long, TripMicrotripCheck> findExisting(List<? extends MicrotripCheckResult> results) {
		List<Trip> trips = results.stream().map(MicrotripCheckResult::trip).toList();
		return checkRepository.findByTripIn(trips).stream()
				.collect(Collectors.toMap(check -> check.getTrip().getId(), Function.identity()));
	}

	private static TripMicrotripCheck apply(TripMicrotripCheck existing, MicrotripCheckResult result) {
		if (existing == null) {
			return create(result);
		}
		existing.recheck(result.coverage(), result.checkedAt());
		return existing;
	}

	private static TripMicrotripCheck create(MicrotripCheckResult result) {
		return TripMicrotripCheck.builder()
				.trip(result.trip())
				.coverage(result.coverage())
				.checkedAt(result.checkedAt())
				.build();
	}

}

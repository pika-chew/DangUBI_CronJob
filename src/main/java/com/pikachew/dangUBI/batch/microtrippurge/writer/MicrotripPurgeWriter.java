package com.pikachew.dangUBI.batch.microtrippurge.writer;

import java.time.Instant;
import java.util.List;

import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * microtripPurgeStep의 Writer: chunk에 든 trip의 microtrip을 지우고, 검사 결과에 지운 시각을 남긴다.
 * 운전 이벤트가 첫 관측으로 가리키는 microtrip은 FK 때문에 남긴다.
 *
 * 삭제와 지운 시각은 한 chunk 트랜잭션이다. 실패하면 둘 다 남지 않아, 다시 실행할 때 같은 trip이 다시 잡힌다.
 * 지운 시각은 지우기 전에 잡는다. 그 뒤에 다시 적재된 데이터는 지운 시각보다 늦어 다음 실행에서 다시 지운다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MicrotripPurgeWriter implements ItemWriter<Long> {

	private final TripMicrotripRepository microtripRepository;
	private final TripMicrotripCheckRepository checkRepository;

	@Override
	public void write(Chunk<? extends Long> chunk) {
		List<Long> tripIds = List.copyOf(chunk.getItems());
		Instant purgedAt = Instant.now();
		int deleted = microtripRepository.deleteUnreferencedByTripIdIn(tripIds);
		List<TripMicrotripCheck> checks = checkRepository.findByTripIdIn(tripIds);
		checks.forEach(check -> check.markMicrotripPurged(purgedAt));
		checkRepository.saveAll(checks);
		log.info("microtrip purge chunk: trip {}건, microtrip {}건 삭제", tripIds.size(), deleted);
	}

}

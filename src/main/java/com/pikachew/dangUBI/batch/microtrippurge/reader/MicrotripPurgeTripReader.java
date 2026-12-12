package com.pikachew.dangUBI.batch.microtrippurge.reader;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.microtrippurge.config.MicrotripPurgeProperties;
import com.pikachew.dangUBI.domain.trip.entity.TripStatus;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;

/**
 * microtripPurgeStep의 Reader: microtrip을 지울 COMPLETED trip id를 id 순서로 넘긴다.
 * 점수 지표를 만든 지 retention이 지났고, 전체 데이터로 한 검사 결과가 남아 있는 trip이다 (docs/microtrip-purge-spec.md).
 *
 * 기준 시각(지금 - retention)은 Step을 시작할 때 한 번 정한다. 실행 중에 기준이 움직여 대상이 바뀌지 않게 하기 위해서다.
 * 페이지는 마지막으로 넘긴 id 다음부터(keyset) 읽는다. 중간에 죽은 뒤 다시 실행하면 커밋된 trip은 지운 시각이 남아 빠지고 남은 trip만 잡힌다.
 */
@Component
@StepScope
public class MicrotripPurgeTripReader implements ItemReader<Long> {

	private final TripMicrotripCheckRepository checkRepository;
	private final int pageSize;
	private final Instant scoredBefore;
	private final Deque<Long> page = new ArrayDeque<>();
	private long lastId;
	private boolean exhausted;

	public MicrotripPurgeTripReader(TripMicrotripCheckRepository checkRepository, MicrotripPurgeProperties properties) {
		this.checkRepository = checkRepository;
		this.pageSize = properties.chunkSize();
		this.scoredBefore = Instant.now().minus(properties.retention());
	}

	@Override
	public Long read() {
		if (page.isEmpty() && !exhausted) {
			page.addAll(checkRepository.findPurgeTargetTripIds(TripStatus.COMPLETED, lastId, scoredBefore, Limit.of(pageSize)));
			exhausted = page.size() < pageSize;
		}
		Long next = page.poll();
		if (next != null) {
			lastId = next;
		}
		return next;
	}

}

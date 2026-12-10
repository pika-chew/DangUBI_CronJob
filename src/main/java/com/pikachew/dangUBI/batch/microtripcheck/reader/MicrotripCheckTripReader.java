package com.pikachew.dangUBI.batch.microtripcheck.reader;

import java.util.ArrayDeque;
import java.util.Deque;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ItemReader;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.microtripcheck.config.MicrotripCheckProperties;
import com.pikachew.dangUBI.domain.trip.entity.TripStatus;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;

/**
 * microtripCheckStep의 Reader: 검사할 COMPLETED trip id를 id 순서로 넘긴다.
 * 검사할 trip은 결과가 없거나, 검사한 뒤에 새 데이터가 적재된 trip이다. 늦게 들어온 파일이 적재되면 다음 실행에서 다시 검사한다.
 *
 * 엔티티가 아니라 id를 넘긴다. 페이지를 읽은 트랜잭션과 처리하는 chunk 트랜잭션이 다를 수 있어,
 * 엔티티는 Processor가 chunk 안에서 다시 읽는다.
 * 페이지는 마지막으로 넘긴 id 다음부터(keyset) 읽는다. 중간에 죽은 뒤 다시 실행하면 커밋된 trip은 결과가 있어 빠지고 남은 trip만 잡힌다.
 */
@Component
@StepScope
public class MicrotripCheckTripReader implements ItemReader<Long> {

	private final TripMicrotripCheckRepository checkRepository;
	private final int pageSize;
	private final Deque<Long> page = new ArrayDeque<>();
	private long lastId;
	private boolean exhausted;

	public MicrotripCheckTripReader(TripMicrotripCheckRepository checkRepository, MicrotripCheckProperties properties) {
		this.checkRepository = checkRepository;
		this.pageSize = properties.chunkSize();
	}

	@Override
	public Long read() {
		if (page.isEmpty() && !exhausted) {
			page.addAll(checkRepository.findCheckTargetTripIds(TripStatus.COMPLETED, lastId, Limit.of(pageSize)));
			exhausted = page.size() < pageSize;
		}
		Long next = page.poll();
		if (next != null) {
			lastId = next;
		}
		return next;
	}

}

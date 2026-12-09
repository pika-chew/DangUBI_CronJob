package com.pikachew.dangUBI.batch.score.writer;

import java.util.List;

import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.score.dto.TripScoreResult;
import com.pikachew.dangUBI.domain.outbox.entity.Outbox;
import com.pikachew.dangUBI.domain.outbox.entity.OutboxAggregateType;
import com.pikachew.dangUBI.domain.outbox.entity.OutboxEventType;
import com.pikachew.dangUBI.domain.outbox.model.TripEventsOutboxPayload;
import com.pikachew.dangUBI.domain.outbox.repository.OutboxRepository;
import com.pikachew.dangUBI.domain.score.entity.DrivingEvent;
import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;
import com.pikachew.dangUBI.domain.score.repository.DrivingEventRepository;
import com.pikachew.dangUBI.domain.score.repository.TripScoreMetricRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * scoreMetricStep의 Writer: trip 지표, 개별 운전 이벤트, TRIP_EVENTS_RECORDED outbox를 같은 chunk 트랜잭션에서 저장한다.
 *
 * - 이벤트가 있는 trip만 outbox를 남긴다. 받는 쪽(DangUBI_Sync)이 할 일이 없는 행을 만들지 않는다.
 * - payload에는 식별자와 이벤트 수만 담고, 상세는 Sync가 driving_event에서 읽는다.
 * - chunk가 실패하면 셋 다 롤백되고, 지표가 없는 trip만 다시 읽으므로 다시 실행해도 같은 행이 두 번 남지 않는다.
 *   유니크 제약(trip_score_metric.trip_id, driving_event의 trip·종류·첫 microtrip, outbox의 대상·종류)이 한 번 더 막는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TripScoreMetricWriter implements ItemWriter<TripScoreResult> {

	private final TripScoreMetricRepository metricRepository;
	private final DrivingEventRepository drivingEventRepository;
	private final OutboxRepository outboxRepository;
	private final JsonMapper jsonMapper;

	@Override
	public void write(Chunk<? extends TripScoreResult> chunk) {
		metricRepository.saveAll(chunk.getItems().stream().map(TripScoreResult::metric).toList());
		int eventCount = 0;
		int outboxCount = 0;
		for (TripScoreResult result : chunk) {
			List<DrivingEvent> events = result.events();
			if (events.isEmpty()) {
				continue;
			}
			drivingEventRepository.saveAll(events);
			outboxRepository.save(outbox(result.metric(), events.size()));
			eventCount += events.size();
			outboxCount++;
		}
		log.info("score metric chunk: trip 지표 {}건, 운전 이벤트 {}건, outbox {}건 저장", chunk.size(), eventCount, outboxCount);
	}

	private Outbox outbox(TripScoreMetric metric, int eventCount) {
		Long tripId = metric.getTrip().getId();
		return Outbox.builder()
				.aggregateType(OutboxAggregateType.TRIP)
				.aggregateId(tripId)
				.eventType(OutboxEventType.TRIP_EVENTS_RECORDED)
				.payload(jsonMapper.writeValueAsString(new TripEventsOutboxPayload(tripId, metric.getVehicleId(), eventCount)))
				.build();
	}

}

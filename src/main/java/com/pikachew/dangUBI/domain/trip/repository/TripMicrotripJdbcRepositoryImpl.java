package com.pikachew.dangUBI.domain.trip.repository;

import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_INSERT_BATCH_SIZE;
import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_INSERT_SQL;
import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_SAVED_KEY_QUERY_DELIMITER;
import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_SAVED_KEY_QUERY_PAIR;
import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_SAVED_KEY_QUERY_PREFIX;
import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_SAVED_KEY_QUERY_SUFFIX;

import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;

import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.model.MicrotripSnapshot;

import lombok.RequiredArgsConstructor;

/**
 * 저장된 키 조회는 (collected_at, idempotency_key) 쌍의 IN 조건이라 유니크 인덱스를 그대로 탄다.
 * IDENTITY 키라 Hibernate가 insert를 묶지 못해 microtrip이 한 건씩 들어가던 것을 JDBC batch로 바꾼다.
 * PostgreSQL 드라이버의 reWriteBatchedInserts가 켜져 있으면 묶음 하나가 multi-row insert 한 문장이 된다.
 * 시각 컬럼은 타임존 없는 TIMESTAMP라 Hibernate 설정(jdbc.time_zone: UTC)과 같게 UTC LocalDateTime으로 넣는다.
 */
@RequiredArgsConstructor
public class TripMicrotripJdbcRepositoryImpl implements TripMicrotripJdbcRepository {

	private final JdbcTemplate jdbcTemplate;

	@Override
	public List<String> findSavedIdempotencyKeys(List<MicrotripSnapshot> microtrips) {
		if (microtrips.isEmpty()) {
			return List.of();
		}
		String sql = TRIP_MICROTRIP_SAVED_KEY_QUERY_PREFIX
				+ String.join(TRIP_MICROTRIP_SAVED_KEY_QUERY_DELIMITER,
						Collections.nCopies(microtrips.size(), TRIP_MICROTRIP_SAVED_KEY_QUERY_PAIR))
				+ TRIP_MICROTRIP_SAVED_KEY_QUERY_SUFFIX;
		Object[] params = microtrips.stream()
				.flatMap(microtrip -> Stream.of(toUtc(microtrip.collectedAt()), microtrip.idempotencyKey()))
				.toArray();
		return jdbcTemplate.queryForList(sql, String.class, params);
	}

	@Override
	public void insertAll(List<TripMicrotrip> microtrips) {
		if (microtrips.isEmpty()) {
			return;
		}
		LocalDateTime now = toUtc(Instant.now());
		jdbcTemplate.batchUpdate(TRIP_MICROTRIP_INSERT_SQL, microtrips, TRIP_MICROTRIP_INSERT_BATCH_SIZE,
				(statement, microtrip) -> {
					statement.setLong(1, microtrip.getTrip().getId());
					statement.setString(2, microtrip.getIdempotencyKey());
					statement.setObject(3, toUtc(microtrip.getCollectedAt()), Types.TIMESTAMP);
					statement.setObject(4, toUtc(microtrip.getReceivedAt()), Types.TIMESTAMP);
					statement.setObject(5, microtrip.getSpeed(), Types.INTEGER);
					statement.setObject(6, microtrip.getEventMask(), Types.SMALLINT);
					statement.setObject(7, now, Types.TIMESTAMP);
					statement.setObject(8, now, Types.TIMESTAMP);
				});
	}

	private static LocalDateTime toUtc(Instant instant) {
		return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

}

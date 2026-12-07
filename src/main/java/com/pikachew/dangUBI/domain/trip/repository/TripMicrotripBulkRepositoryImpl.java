package com.pikachew.dangUBI.domain.trip.repository;

import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_INSERT_BATCH_SIZE;
import static com.pikachew.dangUBI.common.consts.TripStaticValues.TRIP_MICROTRIP_INSERT_SQL;

import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

import lombok.RequiredArgsConstructor;

/**
 * IDENTITY 키라 Hibernate가 insert를 묶지 못해 microtrip이 한 건씩 들어가던 것을 JDBC batch로 바꾼다.
 * PostgreSQL 드라이버의 reWriteBatchedInserts가 켜져 있으면 묶음 하나가 multi-row insert 한 문장이 된다.
 * 시각 컬럼은 타임존 없는 TIMESTAMP라 Hibernate 설정(jdbc.time_zone: UTC)과 같게 UTC LocalDateTime으로 넣는다.
 */
@RequiredArgsConstructor
public class TripMicrotripBulkRepositoryImpl implements TripMicrotripBulkRepository {

	private final JdbcTemplate jdbcTemplate;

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

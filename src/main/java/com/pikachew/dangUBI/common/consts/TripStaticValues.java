package com.pikachew.dangUBI.common.consts;

import java.time.Duration;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** trip 도메인 고정값 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TripStaticValues {

	/**
	 * 단말기의 microtrip 전송 주기. 운영 데이터에서 started_at은 첫 microtrip 시각, ended_at은 마지막 microtrip 시각 + 이 주기다
	 * (docs/microtrip-check-spec.md).
	 */
	public static final Duration TRIP_MICROTRIP_INTERVAL = Duration.ofSeconds(2);

	/**
	 * microtrip 한 건을 넣는 SQL. JDBC batch로 여러 건을 묶어 보낸다.
	 * on conflict는 테스트 DB(H2)가 지원하지 않아 쓰지 않는다. 이미 저장된 키는 Writer가 넣기 전에 걸러낸다.
	 */
	public static final String TRIP_MICROTRIP_INSERT_SQL = """
			insert into trip_microtrip
			    (trip_id, idempotency_key, collected_at, received_at, speed, event_mask, created_at, updated_at)
			values (?, ?, ?, ?, ?, ?, ?, ?)""";

	/** 이미 저장된 microtrip 키 조회. PREFIX + PAIR를 DELIMITER로 이은 것 + SUFFIX로 쿼리 하나를 만든다 */
	public static final String TRIP_MICROTRIP_SAVED_KEY_QUERY_PREFIX =
			"select idempotency_key from trip_microtrip where (collected_at, idempotency_key) in (";
	public static final String TRIP_MICROTRIP_SAVED_KEY_QUERY_PAIR = "(?, ?)";
	public static final String TRIP_MICROTRIP_SAVED_KEY_QUERY_DELIMITER = ", ";
	public static final String TRIP_MICROTRIP_SAVED_KEY_QUERY_SUFFIX = ")";

	/** microtrip insert를 한 번에 DB로 보내는 최대 건수 */
	public static final int TRIP_MICROTRIP_INSERT_BATCH_SIZE = 1000;

}

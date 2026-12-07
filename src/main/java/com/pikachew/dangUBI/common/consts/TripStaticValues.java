package com.pikachew.dangUBI.common.consts;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** trip 도메인 고정값 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TripStaticValues {

	/**
	 * microtrip 한 건을 넣는 SQL. JDBC batch로 여러 건을 묶어 보낸다.
	 * on conflict는 테스트 DB(H2)가 지원하지 않아 쓰지 않는다. 중복 키는 Writer가 넣기 전에 걸러낸다.
	 */
	public static final String TRIP_MICROTRIP_INSERT_SQL = """
			insert into trip_microtrip
			    (trip_id, idempotency_key, collected_at, received_at, speed, event_mask, created_at, updated_at)
			values (?, ?, ?, ?, ?, ?, ?, ?)""";

	/** microtrip insert를 한 번에 DB로 보내는 최대 건수 */
	public static final int TRIP_MICROTRIP_INSERT_BATCH_SIZE = 1000;

}

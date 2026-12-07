package com.pikachew.dangUBI.domain.trip.repository;

import java.util.List;

import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

/** microtrip 대량 저장. JPA를 거치지 않고 JDBC batch insert로 넣는다 */
public interface TripMicrotripBulkRepository {

	/**
	 * 아직 저장하지 않은 microtrip을 한꺼번에 넣는다. 이미 있는 idempotencyKey가 섞이면 유니크 제약 위반으로 실패하므로
	 * 호출하는 쪽이 미리 걸러낸다.
	 * 넣은 행은 영속성 컨텍스트에 올라가지 않고, 넘긴 엔티티의 id·생성 시각도 채워지지 않는다.
	 * 엔티티의 trip은 이미 저장되어 id가 있어야 한다.
	 */
	void insertAll(List<TripMicrotrip> microtrips);

}

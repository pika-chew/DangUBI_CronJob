package com.pikachew.dangUBI.domain.trip.repository;

import java.util.List;

import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.model.MicrotripSnapshot;

/**
 * microtrip 대량 조회·저장. JPA를 거치지 않고 JDBC로 한다.
 * 중복 판단은 유니크 키 (collected_at, idempotency_key)로 한다. idempotencyKey는 clt를 포함한 해시라
 * 같은 키면 수집 시각도 같으므로 idempotencyKey 단독 판단과 결과가 같다.
 */
public interface TripMicrotripJdbcRepository {

	/** 주어진 microtrip 중 이미 저장된 것의 idempotencyKey만 돌려준다 */
	List<String> findSavedIdempotencyKeys(List<MicrotripSnapshot> microtrips);

	/**
	 * 아직 저장하지 않은 microtrip을 한꺼번에 넣는다. 이미 있는 (collectedAt, idempotencyKey)가 섞이면
	 * 유니크 제약 위반으로 실패하므로 호출하는 쪽이 미리 걸러낸다.
	 * 넣은 행은 영속성 컨텍스트에 올라가지 않고, 넘긴 엔티티의 id·생성 시각도 채워지지 않는다.
	 * 엔티티의 trip은 이미 저장되어 id가 있어야 한다.
	 */
	void insertAll(List<TripMicrotrip> microtrips);

}

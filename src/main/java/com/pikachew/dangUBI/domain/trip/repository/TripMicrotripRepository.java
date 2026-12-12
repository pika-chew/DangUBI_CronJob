package com.pikachew.dangUBI.domain.trip.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

public interface TripMicrotripRepository extends JpaRepository<TripMicrotrip, Long>, TripMicrotripJdbcRepository {

	List<TripMicrotrip> findByTripOrderByCollectedAt(Trip trip);

	/** trip에 저장된 microtrip의 수집 시각만. 엔티티를 만들지 않아 trip 하나에 수천 건이어도 가볍다 */
	@Query("select m.collectedAt from TripMicrotrip m where m.trip = :trip order by m.collectedAt")
	List<Instant> findCollectedAtByTrip(@Param("trip") Trip trip);

	/**
	 * 주어진 trip들의 microtrip 중 운전 이벤트가 첫 관측으로 가리키지 않는 행을 지우고, 지운 행 수를 돌려준다.
	 * driving_event.first_microtrip_id가 FK라 가리키는 행은 지울 수 없어 남긴다 (docs/microtrip-purge-spec.md).
	 */
	@Modifying
	@Query("""
			delete from TripMicrotrip m
			where m.trip.id in :tripIds
			  and not exists (select e.id from DrivingEvent e where e.trip = m.trip and e.firstMicrotrip = m)""")
	int deleteUnreferencedByTripIdIn(@Param("tripIds") Collection<Long> tripIds);

}

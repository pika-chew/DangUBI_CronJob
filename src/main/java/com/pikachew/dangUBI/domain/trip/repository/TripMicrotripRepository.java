package com.pikachew.dangUBI.domain.trip.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

public interface TripMicrotripRepository extends JpaRepository<TripMicrotrip, Long>, TripMicrotripJdbcRepository {

	List<TripMicrotrip> findByTripOrderByCollectedAt(Trip trip);

	/** trip에 저장된 microtrip의 수집 시각만. 엔티티를 만들지 않아 trip 하나에 수천 건이어도 가볍다 */
	@Query("select m.collectedAt from TripMicrotrip m where m.trip = :trip order by m.collectedAt")
	List<Instant> findCollectedAtByTrip(@Param("trip") Trip trip);

}

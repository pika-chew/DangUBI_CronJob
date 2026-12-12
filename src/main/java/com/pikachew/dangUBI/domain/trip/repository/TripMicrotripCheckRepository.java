package com.pikachew.dangUBI.domain.trip.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.entity.TripStatus;

public interface TripMicrotripCheckRepository extends JpaRepository<TripMicrotripCheck, Long> {

	/**
	 * 검사할 trip id를 afterId 다음부터 id 순서로: 검사 결과가 없거나, 검사한 뒤에 새 데이터가 적재된(checkedAt < lastIngestedAt) trip.
	 * 적재 시각이 없는 trip(적재 시각을 남기기 전에 만든 trip)은 결과가 있으면 다시 검사하지 않는다. 비교할 기준이 없어 매번 다시 잡히기 때문이다.
	 * microtrip을 지운 trip은 다시 검사하지 않는다. 지운 뒤 재적재로 일부만 다시 들어와도 결과를 그 일부로 덮어쓰지 않는다.
	 */
	@Query("""
			select t.id from Trip t
			where t.status = :status and t.id > :afterId
			  and not exists (select c.id from TripMicrotripCheck c
			                  where c.trip = t
			                    and (t.lastIngestedAt is null or c.checkedAt >= t.lastIngestedAt or c.microtripPurgedAt is not null))
			order by t.id""")
	List<Long> findCheckTargetTripIds(@Param("status") TripStatus status, @Param("afterId") long afterId, Limit limit);

	List<TripMicrotripCheck> findByTripIn(Collection<Trip> trips);

}

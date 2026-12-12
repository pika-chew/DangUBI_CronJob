package com.pikachew.dangUBI.domain.trip.repository;

import java.time.Instant;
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

	/**
	 * microtrip을 지울 trip id를 afterId 다음부터 id 순서로 (docs/microtrip-purge-spec.md). 아래를 모두 만족하는 trip이다.
	 * - 점수 지표가 scoredBefore 이전에 만들어졌다. 지표는 다시 계산하지 않으므로 그 뒤로 점수 계산은 microtrip을 읽지 않는다.
	 * - 검사 결과가 있다. 아직 지우지 않았으면 검사한 뒤에 새로 적재된 데이터가 없어야 한다(전체 데이터로 한 검사가 남아 있어야 한다).
	 *   이미 지웠으면 그 뒤에 다시 적재된 trip만 다시 잡는다. 재적재로 다시 들어온 행을 지우기 위해서다.
	 */
	@Query("""
			select t.id from Trip t
			where t.status = :status and t.id > :afterId
			  and exists (select m.id from TripScoreMetric m where m.trip = t and m.createdAt < :scoredBefore)
			  and exists (select c.id from TripMicrotripCheck c
			              where c.trip = t
			                and ((c.microtripPurgedAt is null and (t.lastIngestedAt is null or c.checkedAt >= t.lastIngestedAt))
			                     or c.microtripPurgedAt < t.lastIngestedAt))
			order by t.id""")
	List<Long> findPurgeTargetTripIds(@Param("status") TripStatus status, @Param("afterId") long afterId,
			@Param("scoredBefore") Instant scoredBefore, Limit limit);

	List<TripMicrotripCheck> findByTripIn(Collection<Trip> trips);

	List<TripMicrotripCheck> findByTripIdIn(Collection<Long> tripIds);

}

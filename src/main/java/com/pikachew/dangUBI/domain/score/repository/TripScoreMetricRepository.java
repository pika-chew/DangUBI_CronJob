package com.pikachew.dangUBI.domain.score.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.TripStatus;

public interface TripScoreMetricRepository extends JpaRepository<TripScoreMetric, Long> {

	/**
	 * 아직 지표가 없는 trip 중 적재가 끝났다고 볼 수 있는 trip id를 afterId 다음부터 id 순서로. 둘 중 하나면 끝난 것으로 본다.
	 * - settledBefore 이전에 마지막으로 적재됐다. ingestJob이 새 microtrip·ty=3을 받은 trip마다 lastIngestedAt을 남기므로, 최근에 적재된 trip은 기다린다.
	 * - microtrip 검사 결과가 verified이고, 검사한 뒤에 새로 적재된 데이터가 없다(checkedAt >= lastIngestedAt).
	 *   2초 칸이 모두 채워진 trip은 더 들어올 microtrip이 없어 기다리지 않는다 (docs/microtrip-check-spec.md).
	 * 처리한 trip은 지표가 생겨 다음 조회에서 빠진다. 이미 지표가 있는 trip은 검사 결과와 상관없이 다시 잡히지 않는다.
	 */
	@Query("""
			select t.id from Trip t
			where t.status = :status and t.id > :afterId
			  and (t.lastIngestedAt <= :settledBefore
			       or exists (select c.id from TripMicrotripCheck c
			                  where c.trip = t and c.coverage.status = :verified and c.checkedAt >= t.lastIngestedAt))
			  and not exists (select m.id from TripScoreMetric m where m.trip = t)
			order by t.id""")
	List<Long> findUnscoredTripIds(@Param("status") TripStatus status, @Param("verified") MicrotripCheckStatus verified,
			@Param("afterId") long afterId, @Param("settledBefore") Instant settledBefore, Limit limit);

	/**
	 * 아직 지표를 리포트에 담지 않은 차량(VIN)을 afterVehicleId 다음부터 VIN 순서로.
	 * 비교와 정렬은 DB가 한다(PostgreSQL 기본 정렬 규칙에서도 대소문자가 다른 VIN은 다른 값이다).
	 */
	@Query("""
			select distinct m.vehicleId from TripScoreMetric m
			where m.report is null and m.vehicleId > :afterVehicleId
			order by m.vehicleId""")
	List<String> findUnreportedVehicleIds(@Param("afterVehicleId") String afterVehicleId, Limit limit);

	/** 아직 구간에 묶이지 않은 지표를 쌓는 순서(종료 시각, id)대로 */
	List<TripScoreMetric> findByVehicleIdAndSegmentIsNullOrderByEndedAtAscIdAsc(String vehicleId);

	/** 아직 리포트에 담기지 않은 지표 */
	List<TripScoreMetric> findByVehicleIdAndReportIsNullOrderByEndedAtAscIdAsc(String vehicleId);

}

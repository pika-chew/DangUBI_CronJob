package com.pikachew.dangUBI.domain.score.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pikachew.dangUBI.domain.score.entity.DrivingEvent;
import com.pikachew.dangUBI.domain.trip.entity.Trip;

public interface DrivingEventRepository extends JpaRepository<DrivingEvent, Long> {

	/** 한 trip의 이벤트를 시작 시각 순서대로 */
	List<DrivingEvent> findByTripOrderByStartedAtAscIdAsc(Trip trip);

}

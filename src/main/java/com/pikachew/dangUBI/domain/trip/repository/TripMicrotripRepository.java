package com.pikachew.dangUBI.domain.trip.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

public interface TripMicrotripRepository extends JpaRepository<TripMicrotrip, Long>, TripMicrotripJdbcRepository {

	List<TripMicrotrip> findByTripOrderByCollectedAt(Trip trip);

}

package com.pikachew.dangUBI.domain.score.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * trip 하나에서 판정한 개별 운전 이벤트 (docs/score-spec.md 4장). 지표와 같은 chunk 트랜잭션에서 한 번만 만들고 바꾸지 않는다.
 * 바꾸지 않으므로 수정 시각이 없어 BaseTimeEntity를 상속하지 않는다.
 *
 * startedAt·endedAt은 이벤트를 처음·마지막으로 관측한 microtrip의 수집 시각이고, 실제 기동의 물리적 시작·종료 시각이 아니다.
 * 같은 trip을 다시 처리해도 (trip, eventType, firstMicrotrip)이 같으면 두 번 남지 않는다.
 */
@Getter
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_driving_event_trip_id_event_type_first_microtrip_id",
		columnNames = {"trip_id", "event_type", "first_microtrip_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DrivingEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "trip_id", nullable = false)
	private Trip trip;

	/** 차량 식별자 (VIN). Sync가 차량별로 읽는다 */
	@Column(nullable = false, length = 64)
	private String vehicleId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private DrivingEventType eventType;

	/** 이벤트를 처음 관측한 microtrip */
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "first_microtrip_id", nullable = false)
	private TripMicrotrip firstMicrotrip;

	@Column(nullable = false)
	private Instant startedAt;

	@Column(nullable = false)
	private Instant endedAt;

	/** 과속거리 (km). OVERSPEED만 채우고 나머지는 0이다 */
	@Column(nullable = false)
	private double overspeedKm;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Builder
	private DrivingEvent(Trip trip, String vehicleId, DrivingEventType eventType, TripMicrotrip firstMicrotrip,
			Instant startedAt, Instant endedAt, double overspeedKm) {
		this.trip = trip;
		this.vehicleId = vehicleId;
		this.eventType = eventType;
		this.firstMicrotrip = firstMicrotrip;
		this.startedAt = startedAt;
		this.endedAt = endedAt;
		this.overspeedKm = overspeedKm;
	}

}

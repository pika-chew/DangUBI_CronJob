package com.pikachew.dangUBI.domain.trip.entity;

import static com.pikachew.dangUBI.common.consts.TimeStaticValues.TIME_DB_PRECISION;

import java.time.Instant;

import com.pikachew.dangUBI.domain.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 종료된 trip 하나의 microtrip 연속성 검사 결과. trip마다 한 행이다 (docs/microtrip-check-spec.md).
 *
 * 검사 뒤에 새 microtrip이나 ty=3이 적재되면 checkedAt이 trip.lastIngestedAt보다 앞서게 되어
 * 다음 실행이 {@link #recheck}로 같은 행을 고친다.
 */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TripMicrotripCheck extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "trip_id", nullable = false, unique = true)
	private Trip trip;

	@Embedded
	private MicrotripCoverage coverage;

	/**
	 * 검사에 쓴 microtrip을 읽기 직전 시각. trip.lastIngestedAt과 비교해 이 결과가 아직 유효한지 정한다.
	 * 밀리초 아래를 잘라 남긴다. DB가 반올림하면 저장된 값이 실제보다 늦어져, 그 사이에 적재된 데이터를 본 것으로 잘못 보일 수 있다.
	 */
	@Column(nullable = false)
	private Instant checkedAt;

	/**
	 * microtripPurgeJob이 이 trip의 microtrip을 지운 시각 (docs/microtrip-purge-spec.md). 지우지 않았으면 null이다.
	 * 지운 trip은 다시 검사하지 않는다. 그 뒤에 재적재로 일부만 다시 들어와도 검사 결과를 그 일부로 덮어쓰지 않기 위해서다.
	 */
	private Instant microtripPurgedAt;

	@Builder
	private TripMicrotripCheck(Trip trip, MicrotripCoverage coverage, Instant checkedAt) {
		this.trip = trip;
		this.coverage = coverage;
		this.checkedAt = checkedAt.truncatedTo(TIME_DB_PRECISION);
	}

	/** 새로 적재된 데이터로 다시 검사한 결과로 바꾼다 */
	public void recheck(MicrotripCoverage coverage, Instant checkedAt) {
		this.coverage = coverage;
		this.checkedAt = checkedAt.truncatedTo(TIME_DB_PRECISION);
	}

	/**
	 * microtrip을 지운 시각을 남긴다. 지운 뒤 다시 적재된 trip을 또 지우면 시각을 새로 고친다.
	 * 밀리초 아래를 잘라 남긴다. DB가 반올림하면 저장된 값이 실제보다 늦어져, 그 사이에 다시 적재된 데이터를 지운 것으로 잘못 보일 수 있다.
	 */
	public void markMicrotripPurged(Instant purgedAt) {
		this.microtripPurgedAt = purgedAt.truncatedTo(TIME_DB_PRECISION);
	}

}

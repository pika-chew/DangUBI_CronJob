package com.pikachew.dangUBI.batch.microtrippurge;

import static com.pikachew.dangUBI.common.consts.MicrotripPurgeStaticValues.MICROTRIP_PURGE_JOB_NAME;
import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willCallRealMethod;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.test.JobOperatorTestUtils;
import org.springframework.batch.test.JobRepositoryTestUtils;
import org.springframework.batch.test.context.SpringBatchTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.pikachew.dangUBI.batch.microtrippurge.writer.MicrotripPurgeWriter;
import com.pikachew.dangUBI.domain.score.entity.DrivingEvent;
import com.pikachew.dangUBI.domain.score.entity.DrivingEventType;
import com.pikachew.dangUBI.domain.score.entity.ScoreTally;
import com.pikachew.dangUBI.domain.score.entity.TripScoreMetric;
import com.pikachew.dangUBI.domain.score.repository.DrivingEventRepository;
import com.pikachew.dangUBI.domain.score.repository.TripScoreMetricRepository;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCoverage;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

/**
 * Job 통합 테스트: H2 위에서 microtripPurgeJob 전체를 실행한다. 적재·검사·점수는 Repository로 직접 넣는다.
 * 테스트 프로필은 chunk 하나가 trip 하나이고 retention은 운영과 같은 7일이다.
 */
@SpringBatchTest
@SpringBootTest
@ActiveProfiles("test")
class MicrotripPurgeJobTest {

	private static final String VIN = "0DS614RB2TT925001";
	private static final Instant START = Instant.parse("2026-11-25T01:00:00Z");

	@Autowired
	private JobOperatorTestUtils jobOperatorTestUtils;

	@Autowired
	private JobRepositoryTestUtils jobRepositoryTestUtils;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripRepository microtripRepository;

	@Autowired
	private TripMicrotripCheckRepository checkRepository;

	@Autowired
	private TripScoreMetricRepository metricRepository;

	@Autowired
	private DrivingEventRepository drivingEventRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoSpyBean
	private MicrotripPurgeWriter writer;

	@Autowired
	@Qualifier(MICROTRIP_PURGE_JOB_NAME)
	private Job microtripPurgeJob;

	private long tid;

	/** Job이 여러 개면 JobOperatorTestUtils가 Job을 고르지 않으므로 직접 지정한다 */
	@BeforeEach
	void setUpJob() {
		jobOperatorTestUtils.setJob(microtripPurgeJob);
	}

	@AfterEach
	void cleanUp() {
		jobRepositoryTestUtils.removeJobExecutions();
		drivingEventRepository.deleteAllInBatch();
		metricRepository.deleteAllInBatch();
		checkRepository.deleteAllInBatch();
		microtripRepository.deleteAllInBatch();
		tripRepository.deleteAllInBatch();
	}

	@Test
	void 점수를_매긴_지_보관_기간이_지난_trip의_microtrip만_지우고_COMPLETED로_끝난다() throws Exception {
		Trip old = scoredTrip(Duration.ofDays(8));
		Trip recent = scoredTrip(Duration.ofDays(1));

		JobExecution execution = jobOperatorTestUtils.startJob();

		assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(execution.getStepExecutions().iterator().next().getWriteCount()).isEqualTo(1);
		// 운전 이벤트가 첫 관측으로 가리키는 2초 microtrip만 남는다
		assertThat(microtripRepository.findCollectedAtByTrip(old)).containsExactly(START.plusSeconds(2));
		assertThat(microtripRepository.findCollectedAtByTrip(recent)).hasSize(3);
		assertThat(purgedAt(old)).isNotNull();
		assertThat(purgedAt(recent)).isNull();
	}

	@Test
	void 지운_뒤_다시_적재되면_다음_실행에서_다시_지우고_그_전에는_다시_잡지_않는다() throws Exception {
		Trip old = scoredTrip(Duration.ofDays(8));
		jobOperatorTestUtils.startJob();
		Instant firstPurgedAt = purgedAt(old);

		JobExecution nothingNew = jobOperatorTestUtils.startJob();
		assertThat(nothingNew.getStepExecutions().iterator().next().getWriteCount()).isZero();

		// 같은 날짜를 다시 적재해 지운 microtrip이 다시 들어온 상황
		saveMicrotrip(old, 0);
		saveMicrotrip(old, 4);
		old.recordIngestedAt(Instant.now().plusMillis(5));
		tripRepository.save(old);
		JobExecution rerun = jobOperatorTestUtils.startJob();

		assertThat(rerun.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(rerun.getStepExecutions().iterator().next().getWriteCount()).isEqualTo(1);
		assertThat(microtripRepository.findCollectedAtByTrip(old)).containsExactly(START.plusSeconds(2));
		assertThat(purgedAt(old)).isAfter(firstPurgedAt);
	}

	@Test
	void 중간에_실패하면_다시_실행할_때_지운_trip은_건너뛰고_남은_trip만_지운다() throws Exception {
		Trip first = scoredTrip(Duration.ofDays(8));
		Trip second = scoredTrip(Duration.ofDays(8));
		willCallRealMethod()
				.willThrow(new IllegalStateException("DB 연결 끊김"))
				.willCallRealMethod()
				.given(writer).write(any());

		JobExecution failed = jobOperatorTestUtils.startJob();
		Instant firstPurgedAt = purgedAt(first);
		assertThat(purgedAt(second)).isNull();
		assertThat(microtripRepository.findCollectedAtByTrip(second)).hasSize(3);
		JobExecution rerun = jobOperatorTestUtils.startJob();

		assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(rerun.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(rerun.getStepExecutions().iterator().next().getWriteCount()).isEqualTo(1);
		assertThat(purgedAt(first)).isEqualTo(firstPurgedAt);
		assertThat(microtripRepository.findCollectedAtByTrip(second)).containsExactly(START.plusSeconds(2));
	}

	/**
	 * START부터 6초 길이(0, 2, 4초 microtrip)의 종료된 trip. 검사 결과가 있고, scoredAgo 전에 지표를 만들었으며,
	 * 2초 microtrip을 첫 관측으로 가리키는 운전 이벤트가 하나 있다
	 */
	private Trip scoredTrip(Duration scoredAgo) {
		Trip trip = Trip.builder().vehicleId(VIN).tid(++tid).build();
		trip.complete(trip(VIN, tid, START.toString(), START.plusSeconds(6).toString(), 12_000));
		trip.recordIngestedAt(START.plusSeconds(60));
		tripRepository.save(trip);
		saveMicrotrip(trip, 0);
		TripMicrotrip eventStart = saveMicrotrip(trip, 2);
		saveMicrotrip(trip, 4);
		checkRepository.save(TripMicrotripCheck.builder()
				.trip(trip)
				.coverage(MicrotripCoverage.builder().status(MicrotripCheckStatus.VERIFIED).expectedCount(3)
						.actualCount(3).distinctCount(3).outOfRangeCount(0).offGridCount(0).gapCount(0).maxGapMs(2_000L)
						.build())
				.checkedAt(START.plusSeconds(120))
				.build());
		TripScoreMetric metric = metricRepository.save(TripScoreMetric.builder()
				.trip(trip)
				.vehicleId(VIN)
				.endedAt(trip.getEndedAt())
				.tally(ScoreTally.builder().distanceM(12_000).build())
				.build());
		jdbcTemplate.update("update trip_score_metric set created_at = ? where id = ?",
				Timestamp.from(Instant.now().minus(scoredAgo)), metric.getId());
		drivingEventRepository.save(DrivingEvent.builder()
				.trip(trip)
				.vehicleId(VIN)
				.eventType(DrivingEventType.BRAKE)
				.firstMicrotrip(eventStart)
				.startedAt(eventStart.getCollectedAt())
				.endedAt(eventStart.getCollectedAt())
				.overspeedKm(0)
				.build());
		return trip;
	}

	private TripMicrotrip saveMicrotrip(Trip trip, int second) {
		return microtripRepository.save(TripMicrotrip.builder()
				.trip(trip)
				.idempotencyKey("mt-" + trip.getTid() + "-" + second)
				.collectedAt(START.plusSeconds(second))
				.speed(60)
				.eventMask((short) 0)
				.build());
	}

	private Instant purgedAt(Trip trip) {
		return checkRepository.findByTripIdIn(List.of(trip.getId())).get(0).getMicrotripPurgedAt();
	}

}

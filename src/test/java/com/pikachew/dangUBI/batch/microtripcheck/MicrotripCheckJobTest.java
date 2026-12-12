package com.pikachew.dangUBI.batch.microtripcheck;

import static com.pikachew.dangUBI.common.consts.MicrotripCheckStaticValues.MICROTRIP_CHECK_JOB_NAME;
import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willCallRealMethod;

import java.time.Instant;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.pikachew.dangUBI.batch.microtripcheck.writer.MicrotripCheckWriter;
import com.pikachew.dangUBI.domain.trip.entity.MicrotripCheckStatus;
import com.pikachew.dangUBI.domain.trip.entity.Trip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotripCheck;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripCheckRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;

/**
 * Job 통합 테스트: H2 위에서 microtripCheckJob 전체를 실행한다. 적재는 ingestJob 대신 Repository로 직접 넣는다.
 * 테스트 프로필은 chunk 하나가 trip 하나라, 중간 실패 뒤 이어 처리를 확인할 수 있다.
 */
@SpringBatchTest
@SpringBootTest
@ActiveProfiles("test")
class MicrotripCheckJobTest {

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

	@MockitoSpyBean
	private MicrotripCheckWriter writer;

	@Autowired
	@Qualifier(MICROTRIP_CHECK_JOB_NAME)
	private Job microtripCheckJob;

	private long tid;

	/** Job이 여러 개면 JobOperatorTestUtils가 Job을 고르지 않으므로 직접 지정한다 */
	@BeforeEach
	void setUpJob() {
		jobOperatorTestUtils.setJob(microtripCheckJob);
	}

	@AfterEach
	void cleanUp() {
		jobRepositoryTestUtils.removeJobExecutions();
		checkRepository.deleteAllInBatch();
		microtripRepository.deleteAllInBatch();
		tripRepository.deleteAllInBatch();
	}

	@Test
	void 종료된_trip마다_검사_결과를_남기고_COMPLETED로_끝난다() throws Exception {
		Trip complete = completedTrip(0, 2, 4);
		Trip missing = completedTrip(0, 4);
		Trip inProgress = tripRepository.save(Trip.builder().vehicleId(VIN).tid(++tid).build());

		JobExecution execution = jobOperatorTestUtils.startJob();

		assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		Map<Long, TripMicrotripCheck> checks = checksByTripId();
		assertThat(checks).containsOnlyKeys(complete.getId(), missing.getId());
		assertThat(checks).doesNotContainKey(inProgress.getId());
		assertThat(checks.get(complete.getId()).getCoverage().getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
		assertThat(checks.get(missing.getId()).getCoverage().getStatus()).isEqualTo(MicrotripCheckStatus.MISMATCHED);
		assertThat(checks.get(missing.getId()).getCoverage().getGapCount()).isEqualTo(1);
	}

	@Test
	void 다시_실행하면_검사_뒤에_새로_적재된_trip만_다시_검사한다() throws Exception {
		Trip complete = completedTrip(0, 2, 4);
		Trip missing = completedTrip(0, 4);
		jobOperatorTestUtils.startJob();
		Instant firstCheckedAt = checksByTripId().get(complete.getId()).getCheckedAt();

		// 빠졌던 2초 microtrip이 늦게 복사되어 적재된 상황
		saveMicrotrip(missing, 2);
		missing.recordIngestedAt(Instant.now());
		tripRepository.save(missing);
		JobExecution second = jobOperatorTestUtils.startJob();

		assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		Map<Long, TripMicrotripCheck> checks = checksByTripId();
		assertThat(checks).hasSize(2);
		assertThat(checks.get(missing.getId()).getCoverage().getStatus()).isEqualTo(MicrotripCheckStatus.VERIFIED);
		assertThat(checks.get(complete.getId()).getCheckedAt()).isEqualTo(firstCheckedAt);
		assertThat(second.getStepExecutions().iterator().next().getWriteCount()).isEqualTo(1);
	}

	@Test
	void 중간에_실패하면_다시_실행할_때_커밋된_trip은_건너뛰고_남은_trip만_검사한다() throws Exception {
		Trip first = completedTrip(0, 2, 4);
		Trip second = completedTrip(0, 2, 4);
		willCallRealMethod()
				.willThrow(new IllegalStateException("DB 연결 끊김"))
				.willCallRealMethod()
				.given(writer).write(any());

		JobExecution failed = jobOperatorTestUtils.startJob();
		Instant firstCheckedAt = checksByTripId().get(first.getId()).getCheckedAt();
		JobExecution rerun = jobOperatorTestUtils.startJob();

		assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(rerun.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(rerun.getStepExecutions().iterator().next().getWriteCount()).isEqualTo(1);
		Map<Long, TripMicrotripCheck> checks = checksByTripId();
		assertThat(checks).containsOnlyKeys(first.getId(), second.getId());
		assertThat(checks.get(first.getId()).getCheckedAt()).isEqualTo(firstCheckedAt);
	}

	/** START부터 6초 길이(칸 0, 2, 4초)의 종료된 trip. seconds는 저장할 microtrip의 START 기준 초 */
	private Trip completedTrip(int... seconds) {
		Trip trip = Trip.builder().vehicleId(VIN).tid(++tid).build();
		trip.complete(trip(VIN, tid, START.toString(), START.plusSeconds(6).toString(), 12_000));
		trip.recordIngestedAt(Instant.now());
		tripRepository.save(trip);
		for (int second : seconds) {
			saveMicrotrip(trip, second);
		}
		return trip;
	}

	private void saveMicrotrip(Trip trip, int second) {
		microtripRepository.save(TripMicrotrip.builder()
				.trip(trip)
				.idempotencyKey("mt-" + trip.getTid() + "-" + second)
				.collectedAt(START.plusSeconds(second))
				.speed(60)
				.eventMask((short) 0)
				.build());
	}

	private Map<Long, TripMicrotripCheck> checksByTripId() {
		return checkRepository.findAll().stream()
				.collect(Collectors.toMap(check -> check.getTrip().getId(), Function.identity()));
	}

}

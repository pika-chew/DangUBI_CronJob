package com.pikachew.dangUBI.batch.ingest;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_JOB_NAME;
import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.microtrip;
import static com.pikachew.dangUBI.domain.trip.model.TripSnapshotFixtures.trip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.test.JobOperatorTestUtils;
import org.springframework.batch.test.JobRepositoryTestUtils;
import org.springframework.batch.test.context.SpringBatchTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.pikachew.dangUBI.batch.ingest.dto.ParsedTelemetryFile;
import com.pikachew.dangUBI.batch.ingest.port.TelemetryFileReader;
import com.pikachew.dangUBI.common.consts.IngestStaticValues;
import com.pikachew.dangUBI.common.exception.ErrorStatus;
import com.pikachew.dangUBI.common.exception.GeneralException;
import com.pikachew.dangUBI.domain.outbox.entity.Outbox;
import com.pikachew.dangUBI.domain.outbox.entity.OutboxEventType;
import com.pikachew.dangUBI.domain.outbox.repository.OutboxRepository;
import com.pikachew.dangUBI.domain.trip.entity.TripStatus;
import com.pikachew.dangUBI.domain.trip.repository.TripMicrotripRepository;
import com.pikachew.dangUBI.domain.trip.repository.TripRepository;
import com.pikachew.dangUBI.infra.swift.TelemetryFileFormatException;

/**
 * Job 통합 테스트: H2 위에서 ingestJob 전체를 실행한다. Swift(포트)는 Mock으로 바꾼다.
 * 테스트 프로필은 chunk 크기가 1이라 파일 하나마다 커밋된다. targetDate는 --ubi.batch.ingest.target-date로 고정한다.
 */
@SpringBatchTest
@SpringBootTest(properties = "ubi.batch.ingest.target-date=2026-11-10")
@ActiveProfiles("test")
class IngestJobTest {

	private static final String DATE = "2026-11-10";
	private static final String FILE_A = "firehose/processed/year=2026/month=11/day=10/hour=03/a.jsonl.gz";
	private static final String FILE_B = "firehose/processed/year=2026/month=11/day=10/hour=04/b.jsonl.gz";

	@Autowired
	private JobOperatorTestUtils jobOperatorTestUtils;

	@Autowired
	private JobRepositoryTestUtils jobRepositoryTestUtils;

	@Autowired
	private TripRepository tripRepository;

	@Autowired
	private TripMicrotripRepository microtripRepository;

	@Autowired
	private OutboxRepository outboxRepository;

	@MockitoBean
	private TelemetryFileReader telemetryFileReader;

	@Autowired
	@Qualifier(INGEST_JOB_NAME)
	private Job ingestJob;

	/** Job이 여러 개면 JobOperatorTestUtils가 Job을 고르지 않으므로 직접 지정한다 */
	@BeforeEach
	void setUpJob() {
		jobOperatorTestUtils.setJob(ingestJob);
	}

	@AfterEach
	void cleanUp() {
		jobRepositoryTestUtils.removeJobExecutions();
		outboxRepository.deleteAllInBatch();
		microtripRepository.deleteAllInBatch();
		tripRepository.deleteAllInBatch();
	}

	@Test
	void 하루치_파일을_적재하고_COMPLETED로_끝난다() throws Exception {
		givenTwoFiles();

		JobExecution execution = jobOperatorTestUtils.startJob();

		assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(execution.getJobParameters().getString(BATCH_TARGET_DATE_PARAM)).isEqualTo(DATE);
		assertThat(execution.getJobParameters().getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
		StepExecution step = execution.getStepExecutions().iterator().next();
		assertThat(step.getStepName()).isEqualTo(IngestStaticValues.INGEST_FILE_STEP_NAME);
		assertThat(step.getReadCount()).isEqualTo(2);
		assertThat(step.getWriteCount()).isEqualTo(2);
		assertThat(microtripRepository.count()).isEqualTo(1);
		assertThat(tripRepository.findByVehicleIdAndTid("vehicle-001", 354).orElseThrow().getStatus())
				.isEqualTo(TripStatus.COMPLETED);
		assertThat(outboxRepository.findAll()).extracting(Outbox::getEventType)
				.containsExactlyInAnyOrder(OutboxEventType.TRIP_STARTED, OutboxEventType.TRIP_COMPLETED);
	}

	@Test
	void 완료된_날짜를_다시_띄우면_새_실행으로_처음부터_적재하고_결과는_같다() throws Exception {
		givenTwoFiles();
		JobExecution first = jobOperatorTestUtils.startJob();

		JobExecution rerun = jobOperatorTestUtils.startJob();

		assertThat(rerun.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(rerun.getJobInstanceId()).isNotEqualTo(first.getJobInstanceId());
		assertThat(rerun.getJobParameters().getLong(BATCH_RUN_PARAM)).isEqualTo(2L);
		verify(telemetryFileReader, times(2)).read(FILE_A);
		assertThat(tripRepository.count()).isEqualTo(1);
		assertThat(microtripRepository.count()).isEqualTo(1);
		assertThat(outboxRepository.count()).isEqualTo(2);
	}

	@Test
	void 파일을_읽을_수_없으면_FAILED로_끝난다() throws Exception {
		given(telemetryFileReader.listFiles(LocalDate.parse(DATE))).willReturn(List.of(FILE_A));
		given(telemetryFileReader.read(FILE_A)).willThrow(brokenFile(FILE_A));

		JobExecution execution = jobOperatorTestUtils.startJob();

		assertThat(execution.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(execution.getAllFailureExceptions()).anyMatch(IngestJobTest::causedByUnreadableFile);
	}

	/** Spring Batch 6은 Step 예외를 FatalStepExecutionException으로 감싸므로 원인을 따라가며 찾는다 */
	private static boolean causedByUnreadableFile(Throwable thrown) {
		for (Throwable e = thrown; e != null; e = e.getCause()) {
			if (e instanceof GeneralException general && general.getCode() == ErrorStatus.INGEST_FILE_UNREADABLE) {
				return true;
			}
		}
		return false;
	}

	@Test
	void 실패한_실행을_다시_돌리면_멈춘_파일부터_이어서_처리한다() throws Exception {
		given(telemetryFileReader.listFiles(LocalDate.parse(DATE))).willReturn(List.of(FILE_A, FILE_B));
		given(telemetryFileReader.read(FILE_A)).willReturn(fileA());
		given(telemetryFileReader.read(FILE_B)).willThrow(brokenFile(FILE_B)).willReturn(fileB());

		JobExecution failed = jobOperatorTestUtils.startJob();
		JobExecution restarted = jobOperatorTestUtils.startJob();

		assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(restarted.getJobInstanceId()).isEqualTo(failed.getJobInstanceId());
		verify(telemetryFileReader, times(1)).read(FILE_A);
		verify(telemetryFileReader, times(2)).read(FILE_B);
		assertThat(tripRepository.findByVehicleIdAndTid("vehicle-001", 354).orElseThrow().getStatus())
				.isEqualTo(TripStatus.COMPLETED);
	}

	private void givenTwoFiles() {
		given(telemetryFileReader.listFiles(LocalDate.parse(DATE))).willReturn(List.of(FILE_A, FILE_B));
		given(telemetryFileReader.read(FILE_A)).willReturn(fileA());
		given(telemetryFileReader.read(FILE_B)).willReturn(fileB());
	}

	private static ParsedTelemetryFile fileA() {
		return new ParsedTelemetryFile(FILE_A, List.of(),
				List.of(microtrip("vehicle-001", 354, "m1", "2026-11-10T10:30:00Z")), 0);
	}

	private static ParsedTelemetryFile fileB() {
		return new ParsedTelemetryFile(FILE_B,
				List.of(trip("vehicle-001", 354, "2026-11-10T10:00:00Z", "2026-11-10T11:00:00Z", 30000)), List.of(), 0);
	}

	private static TelemetryFileFormatException brokenFile(String key) {
		return new TelemetryFileFormatException("gz 파일을 읽지 못했습니다: " + key, new IOException("bad gzip"));
	}

}

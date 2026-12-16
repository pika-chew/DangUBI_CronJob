package com.pikachew.dangUBI.batch.reconcile;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.ReconcileStaticValues.RECONCILE_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.ReconcileStaticValues.RECONCILE_STEP_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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

import com.pikachew.dangUBI.batch.reconcile.port.ObjectRef;
import com.pikachew.dangUBI.batch.reconcile.port.RawObjectStore;
import com.pikachew.dangUBI.batch.reconcile.port.SourceObjectStore;

/**
 * Job 통합 테스트: H2 메타 테이블 위에서 reconcileJob 전체를 실행한다. 외부 저장소는 Mock으로 바꾼다.
 * targetDate는 --ubi.batch.reconcile.target-date로 고정한다.
 */
@SpringBatchTest
@SpringBootTest(properties = "ubi.batch.reconcile.target-date=2026-11-08")
@ActiveProfiles("test")
class ReconcileJobTest {

	private static final LocalDate TARGET_DATE = LocalDate.parse("2026-11-08");

	@Autowired
	private JobOperatorTestUtils jobOperatorTestUtils;

	@Autowired
	private JobRepositoryTestUtils jobRepositoryTestUtils;

	@MockitoBean
	private SourceObjectStore sourceObjectStore;

	@MockitoBean
	private RawObjectStore rawObjectStore;

	@Autowired
	@Qualifier(RECONCILE_JOB_NAME)
	private Job reconcileJob;

	/** Job이 여러 개면 JobOperatorTestUtils가 Job을 고르지 않으므로 직접 지정한다 */
	@BeforeEach
	void setUpJob() {
		jobOperatorTestUtils.setJob(reconcileJob);
	}

	@AfterEach
	void cleanUp() {
		jobRepositoryTestUtils.removeJobExecutions();
	}

	@Test
	void 누락_객체를_Swift로_복사하고_COMPLETED로_끝난다() throws Exception {
		given(sourceObjectStore.listObjects(TARGET_DATE)).willReturn(objects("a", "b", "c"));
		given(rawObjectStore.listObjects(TARGET_DATE)).willReturn(objects("a"));

		JobExecution execution = jobOperatorTestUtils.startJob();

		assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(execution.getJobParameters().getString(BATCH_TARGET_DATE_PARAM)).isEqualTo("2026-11-08");
		assertThat(execution.getJobParameters().getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
		verify(rawObjectStore).write(eq(object("b")), any());
		verify(rawObjectStore).write(eq(object("c")), any());
		StepExecution step = execution.getStepExecutions().iterator().next();
		assertThat(step.getStepName()).isEqualTo(RECONCILE_STEP_NAME);
		assertThat(step.getFilterCount()).isEqualTo(1);
		assertThat(step.getWriteCount()).isEqualTo(2);
	}

	@Test
	void 저장소_조회가_실패하면_FAILED로_끝난다() throws Exception {
		given(sourceObjectStore.listObjects(TARGET_DATE)).willThrow(new IllegalStateException("S3 접속 실패"));

		JobExecution execution = jobOperatorTestUtils.startJob();

		assertThat(execution.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(execution.getAllFailureExceptions()).anyMatch(e -> e.getMessage().contains("S3 접속 실패"));
	}

	@Test
	void 일부_객체를_복사하지_못하면_FAILED로_끝나고_다시_띄우면_남은_객체만_복사한다() throws Exception {
		given(sourceObjectStore.listObjects(TARGET_DATE)).willReturn(objects("a", "b"));
		given(rawObjectStore.listObjects(TARGET_DATE)).willReturn(objects(), objects("a"));
		willThrow(new IllegalStateException("Swift 503")).willDoNothing()
				.given(rawObjectStore).write(eq(object("b")), any());

		JobExecution failed = jobOperatorTestUtils.startJob();
		JobExecution restarted = jobOperatorTestUtils.startJob();

		assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(restarted.getJobInstanceId()).isEqualTo(failed.getJobInstanceId());
		verify(rawObjectStore, times(1)).write(eq(object("a")), any());
		verify(rawObjectStore, times(2)).write(eq(object("b")), any());
	}

	@Test
	void 완료된_날짜를_다시_띄우면_새_실행으로_다시_비교한다() throws Exception {
		given(sourceObjectStore.listObjects(TARGET_DATE)).willReturn(objects("a", "b"));
		given(rawObjectStore.listObjects(TARGET_DATE)).willReturn(objects("a"));

		JobExecution first = jobOperatorTestUtils.startJob();
		JobExecution second = jobOperatorTestUtils.startJob();

		assertThat(second.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(second.getJobInstanceId()).isNotEqualTo(first.getJobInstanceId());
		assertThat(second.getJobParameters().getLong(BATCH_RUN_PARAM)).isEqualTo(2L);
		verify(rawObjectStore, times(2)).write(eq(object("b")), any());
	}

	@Test
	void 실패한_날짜를_다시_띄우면_같은_실행으로_다시_시도한다() throws Exception {
		given(sourceObjectStore.listObjects(TARGET_DATE))
				.willThrow(new IllegalStateException("S3 접속 실패"))
				.willReturn(objects("a"));
		given(rawObjectStore.listObjects(TARGET_DATE)).willReturn(objects("a"));

		JobExecution failed = jobOperatorTestUtils.startJob();
		JobExecution restarted = jobOperatorTestUtils.startJob();

		assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
		assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
		assertThat(restarted.getJobInstanceId()).isEqualTo(failed.getJobInstanceId());
		assertThat(restarted.getJobParameters().getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
	}

	private static ObjectRef object(String key) {
		return new ObjectRef(key, 1L);
	}

	private static List<ObjectRef> objects(String... keys) {
		return java.util.Arrays.stream(keys).map(ReconcileJobTest::object).toList();
	}

}

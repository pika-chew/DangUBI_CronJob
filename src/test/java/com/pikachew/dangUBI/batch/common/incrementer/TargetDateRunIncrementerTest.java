package com.pikachew.dangUBI.batch.common.incrementer;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.TimeStaticValues.SERVICE_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.repository.JobRepository;

/** 단위 테스트: targetDate = 어제(KST), run = 그 Job·날짜의 마지막 실행 상태로 정한다 */
class TargetDateRunIncrementerTest {

	private static final String JOB_NAME = "someJob";
	/** KST 12/01 03:00 = UTC 11/30 18:00 */
	private static final String KST_DEC_1_3AM = "2026-11-30T18:00:00Z";
	private static final LocalDate TARGET_DATE = LocalDate.parse("2026-11-30");

	private final JobRepository jobRepository = mock(JobRepository.class);

	@Test
	void KST_03시에_띄우면_targetDate는_어제_KST다() {
		assertThat(targetDateAt(KST_DEC_1_3AM)).isEqualTo("2026-11-30");
	}

	@Test
	void KST_자정을_넘기면_날짜가_바뀐다() {
		// KST 11/30 23:59 = UTC 11/30 14:59, KST 12/01 00:00 = UTC 11/30 15:00
		assertThat(targetDateAt("2026-11-30T14:59:00Z")).isEqualTo("2026-11-29");
		assertThat(targetDateAt("2026-11-30T15:00:00Z")).isEqualTo("2026-11-30");
	}

	@Test
	void UTC로는_아직_전날이어도_KST_날짜로_정한다() {
		// UTC로는 11/30 18:00이라 어제(UTC)는 11/29지만 KST로는 12/01 03:00이라 어제(KST)는 11/30이다
		assertThat(targetDateAt(KST_DEC_1_3AM)).isEqualTo("2026-11-30");
	}

	@Test
	void 지정한_날짜가_있으면_그_날짜를_쓴다() {
		JobParameters next = new TargetDateRunIncrementer(JOB_NAME, kstClock(KST_DEC_1_3AM), LocalDate.parse("2026-11-20"), jobRepository)
				.getNext(new JobParameters());

		assertThat(next.getString(BATCH_TARGET_DATE_PARAM)).isEqualTo("2026-11-20");
	}

	@Test
	void 이전에_돈_다른_날짜의_파라미터는_보지_않는다() {
		JobParameters previous = new JobParametersBuilder()
				.addString(BATCH_TARGET_DATE_PARAM, "2026-01-01")
				.addLong(BATCH_RUN_PARAM, 5L)
				.toJobParameters();

		JobParameters next = incrementer().getNext(previous);

		assertThat(next.getString(BATCH_TARGET_DATE_PARAM)).isEqualTo("2026-11-30");
		assertThat(next.getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
		assertThat(next.parameters()).hasSize(2);
	}

	@Test
	void 처음_도는_날짜는_run_1이다() {
		assertThat(incrementer().getNext(new JobParameters()).getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
	}

	@Test
	void 완료된_날짜를_다시_띄우면_run을_올린다() {
		givenLastStatus(JOB_NAME, 1L, BatchStatus.COMPLETED);
		givenLastStatus(JOB_NAME, 2L, BatchStatus.COMPLETED);

		assertThat(incrementer().getNext(new JobParameters()).getLong(BATCH_RUN_PARAM)).isEqualTo(3L);
	}

	@Test
	void ABANDONED로_끝난_날짜도_run을_올린다() {
		givenLastStatus(JOB_NAME, 1L, BatchStatus.ABANDONED);

		assertThat(incrementer().getNext(new JobParameters()).getLong(BATCH_RUN_PARAM)).isEqualTo(2L);
	}

	@Test
	void 마지막_실행이_실패했으면_같은_run으로_이어서_처리한다() {
		givenLastStatus(JOB_NAME, 1L, BatchStatus.COMPLETED);
		givenLastStatus(JOB_NAME, 2L, BatchStatus.FAILED);

		assertThat(incrementer().getNext(new JobParameters()).getLong(BATCH_RUN_PARAM)).isEqualTo(2L);
	}

	@Test
	void 마지막_실행이_중단됐으면_같은_run으로_이어서_처리한다() {
		givenLastStatus(JOB_NAME, 1L, BatchStatus.STOPPED);

		assertThat(incrementer().getNext(new JobParameters()).getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
	}

	@Test
	void 다른_Job의_실행_기록은_보지_않는다() {
		givenLastStatus("otherJob", 1L, BatchStatus.COMPLETED);

		assertThat(incrementer().getNext(new JobParameters()).getLong(BATCH_RUN_PARAM)).isEqualTo(1L);
	}

	private void givenLastStatus(String jobName, long run, BatchStatus status) {
		JobExecution execution = mock(JobExecution.class);
		given(execution.getStatus()).willReturn(status);
		// JobParameter.equals는 이름만 비교하므로 값으로 맞춘다
		given(jobRepository.getLastJobExecution(eq(jobName), argThat(parameters ->
				TARGET_DATE.toString().equals(parameters.getString(BATCH_TARGET_DATE_PARAM))
						&& Long.valueOf(run).equals(parameters.getLong(BATCH_RUN_PARAM)))))
				.willReturn(execution);
	}

	private TargetDateRunIncrementer incrementer() {
		return new TargetDateRunIncrementer(JOB_NAME, kstClock(KST_DEC_1_3AM), null, jobRepository);
	}

	private String targetDateAt(String instant) {
		return new TargetDateRunIncrementer(JOB_NAME, kstClock(instant), null, jobRepository).getNext(new JobParameters())
				.getString(BATCH_TARGET_DATE_PARAM);
	}

	private static Clock kstClock(String instant) {
		return Clock.fixed(Instant.parse(instant), SERVICE_ZONE);
	}

}

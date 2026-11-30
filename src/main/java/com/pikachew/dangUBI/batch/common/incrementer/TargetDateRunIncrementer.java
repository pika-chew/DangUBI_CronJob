package com.pikachew.dangUBI.batch.common.incrementer;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_FINISHED_STATUSES;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_FIRST_RUN;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.job.parameters.JobParametersIncrementer;
import org.springframework.batch.core.repository.JobRepository;

/**
 * 날짜 단위 Job(dailyJob, reconcileJob, ingestJob)에 targetDate와 run을 붙인다.
 * targetDate는 지정한 날짜가 있으면 그 날짜, 없으면 어제(clock의 시간대, 운영은 KST)다.
 * incrementer가 있는 Job은 Spring Batch가 명령줄 파라미터를 버리므로, 날짜는 설정값(--ubi.batch.{job}.target-date)으로 받는다.
 *
 * run은 그 Job·날짜의 마지막 실행을 보고 정한다.
 * - 처음 도는 날짜: run=1
 * - 마지막 실행이 실패·중단: 같은 run이라 같은 실행 단위(JobInstance)를 실패한 Step부터 이어서 처리한다
 * - 마지막 실행이 완료: run을 올려 처음부터 다시 처리한다. 적재·점수는 다시 돌려도 중복으로 쌓이지 않는다
 * 마지막으로 돈 다른 날짜의 파라미터는 보지 않는다.
 */
public class TargetDateRunIncrementer implements JobParametersIncrementer {

	private final String jobName;
	private final Clock clock;
	private final LocalDate fixedTargetDate;
	private final JobRepository jobRepository;

	public TargetDateRunIncrementer(String jobName, Clock clock, LocalDate fixedTargetDate, JobRepository jobRepository) {
		this.jobName = jobName;
		this.clock = clock;
		this.fixedTargetDate = fixedTargetDate;
		this.jobRepository = jobRepository;
	}

	@Override
	public JobParameters getNext(JobParameters parameters) {
		LocalDate targetDate = fixedTargetDate != null ? fixedTargetDate : LocalDate.now(clock).minusDays(1);
		long run = BATCH_FIRST_RUN;
		while (isFinished(parametersOf(targetDate, run))) {
			run++;
		}
		return parametersOf(targetDate, run);
	}

	private boolean isFinished(JobParameters parameters) {
		JobExecution lastExecution = jobRepository.getLastJobExecution(jobName, parameters);
		return lastExecution != null && BATCH_FINISHED_STATUSES.contains(lastExecution.getStatus());
	}

	private static JobParameters parametersOf(LocalDate targetDate, long run) {
		return new JobParametersBuilder()
				.addString(BATCH_TARGET_DATE_PARAM, targetDate.toString())
				.addLong(BATCH_RUN_PARAM, run)
				.toJobParameters();
	}

}

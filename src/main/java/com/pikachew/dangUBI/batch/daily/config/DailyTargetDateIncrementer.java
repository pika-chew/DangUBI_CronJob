package com.pikachew.dangUBI.batch.daily.config;

import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_FINISHED_STATUSES;
import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_FIRST_RUN;
import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_TARGET_DATE_PARAM;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.job.parameters.JobParametersIncrementer;
import org.springframework.batch.core.repository.JobRepository;

/**
 * dailyJob을 파라미터 없이 띄우면 targetDate = 어제(clock의 시간대, 운영은 KST)와 run을 붙인다. 지정한 날짜가 있으면 그 날짜를 쓴다.
 *
 * run은 그 날짜의 마지막 실행을 보고 정한다.
 * - 처음 도는 날짜: run=1
 * - 마지막 실행이 실패·중단: 같은 run이라 같은 실행 단위(JobInstance)를 실패한 Step부터 이어서 처리한다
 * - 마지막 실행이 완료: run을 올려 처음부터 다시 처리한다. 적재·점수는 다시 돌려도 중복으로 쌓이지 않는다
 * 마지막으로 돈 다른 날짜의 파라미터는 보지 않는다.
 */
public class DailyTargetDateIncrementer implements JobParametersIncrementer {

	private final Clock clock;
	private final LocalDate fixedTargetDate;
	private final JobRepository jobRepository;

	public DailyTargetDateIncrementer(Clock clock, LocalDate fixedTargetDate, JobRepository jobRepository) {
		this.clock = clock;
		this.fixedTargetDate = fixedTargetDate;
		this.jobRepository = jobRepository;
	}

	@Override
	public JobParameters getNext(JobParameters parameters) {
		LocalDate targetDate = fixedTargetDate != null ? fixedTargetDate : LocalDate.now(clock).minusDays(1);
		long run = DAILY_FIRST_RUN;
		while (isFinished(parametersOf(targetDate, run))) {
			run++;
		}
		return parametersOf(targetDate, run);
	}

	private boolean isFinished(JobParameters parameters) {
		JobExecution lastExecution = jobRepository.getLastJobExecution(DAILY_JOB_NAME, parameters);
		return lastExecution != null && DAILY_FINISHED_STATUSES.contains(lastExecution.getStatus());
	}

	private static JobParameters parametersOf(LocalDate targetDate, long run) {
		return new JobParametersBuilder()
				.addString(DAILY_TARGET_DATE_PARAM, targetDate.toString())
				.addLong(DAILY_RUN_PARAM, run)
				.toJobParameters();
	}

}

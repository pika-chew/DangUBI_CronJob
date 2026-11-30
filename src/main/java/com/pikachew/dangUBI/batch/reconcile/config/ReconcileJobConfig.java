package com.pikachew.dangUBI.batch.reconcile.config;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.ReconcileStaticValues.RECONCILE_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.ReconcileStaticValues.RECONCILE_STEP_NAME;
import static com.pikachew.dangUBI.common.consts.TimeStaticValues.SERVICE_ZONE;

import java.time.Clock;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.DefaultJobParametersValidator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import com.pikachew.dangUBI.batch.common.incrementer.TargetDateRunIncrementer;
import com.pikachew.dangUBI.batch.reconcile.tasklet.ReconcileTasklet;

/**
 * reconcileJob: targetDate의 S3 원본 목록과 Swift 목록을 비교해, Swift에 없는 객체를 SQS로 다시 넣는다. 직접 복사하지 않는다.
 *
 * 실행: --spring.batch.job.name=reconcileJob --ubi.batch.reconcile.target-date=2026-11-08
 * 날짜를 주지 않으면 어제(KST)다. TargetDateRunIncrementer가 targetDate와 run(같은 날짜의 몇 번째 실행인지)을 붙인다.
 * 실패한 날짜를 다시 띄우면 이어서, 완료된 날짜를 다시 띄우면 run이 올라가 처음부터 다시 처리한다.
 */
@Configuration
@EnableConfigurationProperties(ReconcileProperties.class)
public class ReconcileJobConfig {

	@Bean(RECONCILE_JOB_NAME)
	public Job reconcileJob(JobRepository jobRepository, ReconcileProperties reconcileProperties, Step reconcileStep) {
		return new JobBuilder(RECONCILE_JOB_NAME, jobRepository)
				.incrementer(new TargetDateRunIncrementer(RECONCILE_JOB_NAME, Clock.system(SERVICE_ZONE), reconcileProperties.targetDate(), jobRepository))
				.validator(new DefaultJobParametersValidator(new String[] {BATCH_TARGET_DATE_PARAM, BATCH_RUN_PARAM}, new String[0]))
				.start(reconcileStep)
				.build();
	}

	@Bean(RECONCILE_STEP_NAME)
	public Step reconcileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
			ReconcileTasklet reconcileTasklet) {
		return new StepBuilder(RECONCILE_STEP_NAME, jobRepository)
				.tasklet(reconcileTasklet, transactionManager)
				.build();
	}

}

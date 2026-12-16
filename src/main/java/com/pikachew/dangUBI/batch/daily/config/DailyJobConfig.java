package com.pikachew.dangUBI.batch.daily.config;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.DailyStaticValues.DAILY_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.TimeStaticValues.SERVICE_ZONE;

import java.time.Clock;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.flow.FlowExecutionStatus;
import org.springframework.batch.core.job.parameters.DefaultJobParametersValidator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.pikachew.dangUBI.batch.common.incrementer.TargetDateRunIncrementer;
import com.pikachew.dangUBI.batch.daily.decider.DailyResultDecider;

/**
 * dailyJob: 어제(KST) 하루치를 reconcile → ingest → microtrip 검사 → score → microtrip 삭제 순서로 처리한다
 * (docs/ingest-spec.md 8장).
 *
 * 실행: --spring.batch.job.name=dailyJob   (매일 KST 03:00, K8s CronJob)
 * 파라미터는 받지 않는다. TargetDateRunIncrementer가 targetDate = 어제(KST)와 run(같은 날짜의 몇 번째 실행인지)을 붙인다.
 * 특정 날짜를 돌리려면 --ubi.batch.daily.target-date=2026-11-20을 주거나 개별 Job(reconcileJob, ingestJob, scoreJob)을 쓴다.
 * 이미 완료된 날짜를 다시 띄우면 run이 올라가 처음부터 다시 처리한다.
 *
 * 1. reconcileStep: S3와 Swift를 비교해 Swift에 없는 파일을 S3에서 직접 복사한다. 복사가 끝나야 Step이 끝나므로 2는 따로 기다리지 않는다.
 *    S3 조회·복사가 실패해도 있는 Swift 파일은 적재하도록 다음 Step으로 넘어간다
 * 2. ingestFileStep: Swift 파일을 PostgreSQL에 적재한다
 * 3. microtripCheckStep: 종료된 trip의 microtrip이 2초 간격으로 빠짐없이 들어왔는지 검사한다. VERIFIED인 trip은 4에서 settle-delay를 기다리지 않는다.
 *    실패해도 점수를 앞당기지 못할 뿐 24시간 대기 경로는 그대로라 다음 Step으로 넘어간다
 * 4. scoreMetricStep → scoreReportStep: 점수 지표와 하루 리포트·outbox 이벤트를 남긴다
 * 5. microtripPurgeStep: 점수를 매긴 지 retention이 지난 trip의 microtrip을 지운다 (docs/microtrip-purge-spec.md)
 * 2, 4, 5가 실패하면 Job을 멈춘다. 같은 날짜로 다시 띄우면 실패한 Step부터 이어서 처리한다.
 * 1, 3이 실패했으면 끝까지 실행한 뒤 Job을 FAILED로 끝낸다 (DailyResultDecider). 이때 실패한 Step은 ABANDONED가 되어
 * 같은 날짜로 다시 띄워도 다시 돌지 않는다. 복사는 reconcileJob을, 검사는 microtripCheckJob을 따로 돌린다.
 *
 * Step은 각 개별 Job의 빈을 그대로 쓴다. targetDate 파라미터 키가 같아 그대로 동작한다.
 */
@Configuration
@EnableConfigurationProperties(DailyProperties.class)
public class DailyJobConfig {

	@Bean(DAILY_JOB_NAME)
	public Job dailyJob(JobRepository jobRepository, DailyProperties dailyProperties, Step reconcileStep,
			Step ingestFileStep, Step microtripCheckStep, Step scoreMetricStep, Step scoreReportStep,
			Step microtripPurgeStep) {
		DailyResultDecider resultDecider = new DailyResultDecider();
		return new JobBuilder(DAILY_JOB_NAME, jobRepository)
				.incrementer(new TargetDateRunIncrementer(DAILY_JOB_NAME, Clock.system(SERVICE_ZONE), dailyProperties.targetDate(), jobRepository))
				.validator(new DefaultJobParametersValidator(new String[] {BATCH_TARGET_DATE_PARAM, BATCH_RUN_PARAM}, new String[0]))
				.start(reconcileStep).on("*").to(ingestFileStep)
				.from(ingestFileStep).next(microtripCheckStep)
				.from(microtripCheckStep).on("*").to(scoreMetricStep)
				.from(scoreMetricStep).next(scoreReportStep)
				.next(microtripPurgeStep)
				.next(resultDecider).on(FlowExecutionStatus.FAILED.getName()).fail()
				.from(resultDecider).on("*").end()
				.end()
				.build();
	}

}

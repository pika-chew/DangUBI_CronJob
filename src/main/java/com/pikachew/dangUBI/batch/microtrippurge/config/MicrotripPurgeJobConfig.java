package com.pikachew.dangUBI.batch.microtrippurge.config;

import static com.pikachew.dangUBI.common.consts.MicrotripPurgeStaticValues.MICROTRIP_PURGE_CHUNK_SIZE_PROPERTY;
import static com.pikachew.dangUBI.common.consts.MicrotripPurgeStaticValues.MICROTRIP_PURGE_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.MicrotripPurgeStaticValues.MICROTRIP_PURGE_STEP_NAME;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.RunIdIncrementer;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import com.pikachew.dangUBI.batch.microtrippurge.reader.MicrotripPurgeTripReader;
import com.pikachew.dangUBI.batch.microtrippurge.writer.MicrotripPurgeWriter;

/**
 * microtripPurgeJob: 점수를 매긴 지 retention이 지난 trip의 microtrip을 지운다 (docs/microtrip-purge-spec.md).
 *
 * 실행: --spring.batch.job.name=microtripPurgeJob
 * Job 파라미터는 받지 않는다. RunIdIncrementer가 run.id를 붙여 매번 새 실행을 만든다.
 * 운영에서는 dailyJob이 마지막 Step으로 돈다. 단독 실행은 처음 배포할 때 쌓인 trip을 한꺼번에 지우거나,
 * dailyJob에서 삭제가 실패한 날 다시 돌릴 때 쓴다. dailyJob과 같은 시각에 함께 돌리지 않는다.
 *
 * microtripPurgeStep (chunk = trip): 지운 trip은 지운 시각이 남아 다시 잡히지 않으므로, 실패 뒤 다시 실행하면 남은 trip만 처리한다.
 */
@Configuration
@EnableConfigurationProperties(MicrotripPurgeProperties.class)
public class MicrotripPurgeJobConfig {

	@Bean(MICROTRIP_PURGE_JOB_NAME)
	public Job microtripPurgeJob(JobRepository jobRepository, Step microtripPurgeStep) {
		return new JobBuilder(MICROTRIP_PURGE_JOB_NAME, jobRepository)
				.incrementer(new RunIdIncrementer())
				.start(microtripPurgeStep)
				.build();
	}

	@Bean(MICROTRIP_PURGE_STEP_NAME)
	public Step microtripPurgeStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
			MicrotripPurgeTripReader microtripPurgeTripReader, MicrotripPurgeWriter microtripPurgeWriter,
			@Value(MICROTRIP_PURGE_CHUNK_SIZE_PROPERTY) int chunkSize) {
		return new StepBuilder(MICROTRIP_PURGE_STEP_NAME, jobRepository)
				.<Long, Long>chunk(chunkSize)
				.transactionManager(transactionManager)
				.reader(microtripPurgeTripReader)
				.writer(microtripPurgeWriter)
				.build();
	}

}

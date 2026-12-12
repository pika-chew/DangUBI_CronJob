package com.pikachew.dangUBI.batch.microtripcheck.config;

import static com.pikachew.dangUBI.common.consts.MicrotripCheckStaticValues.MICROTRIP_CHECK_CHUNK_SIZE_PROPERTY;
import static com.pikachew.dangUBI.common.consts.MicrotripCheckStaticValues.MICROTRIP_CHECK_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.MicrotripCheckStaticValues.MICROTRIP_CHECK_STEP_NAME;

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

import com.pikachew.dangUBI.batch.microtripcheck.dto.MicrotripCheckResult;
import com.pikachew.dangUBI.batch.microtripcheck.processor.MicrotripCheckProcessor;
import com.pikachew.dangUBI.batch.microtripcheck.reader.MicrotripCheckTripReader;
import com.pikachew.dangUBI.batch.microtripcheck.writer.MicrotripCheckWriter;

/**
 * microtripCheckJob: 종료된 trip의 microtrip이 2초 간격으로 빠짐없이 들어왔는지 검사해 trip_microtrip_check에 남긴다
 * (docs/microtrip-check-spec.md).
 *
 * 실행: --spring.batch.job.name=microtripCheckJob
 * Job 파라미터는 받지 않는다. RunIdIncrementer가 run.id를 붙여 매번 새 실행을 만든다.
 * 운영에서는 dailyJob이 ingest와 score 사이에 이 Step을 돈다. 단독 실행은 처음 배포할 때 과거 trip을 한 번 검사하거나,
 * dailyJob에서 검사가 실패한 날 다시 돌릴 때 쓴다. dailyJob과 같은 시각에 함께 돌리지 않는다(같은 trip 결과를 동시에 만들면 유니크 충돌).
 *
 * microtripCheckStep (chunk = trip): 결과가 없거나 검사 뒤 새 데이터가 적재된 COMPLETED trip을 검사한다.
 * 검사한 trip은 결과가 생겨 다시 잡히지 않으므로, 실패 뒤 다시 실행하면 남은 trip만 처리한다.
 */
@Configuration
@EnableConfigurationProperties(MicrotripCheckProperties.class)
public class MicrotripCheckJobConfig {

	@Bean(MICROTRIP_CHECK_JOB_NAME)
	public Job microtripCheckJob(JobRepository jobRepository, Step microtripCheckStep) {
		return new JobBuilder(MICROTRIP_CHECK_JOB_NAME, jobRepository)
				.incrementer(new RunIdIncrementer())
				.start(microtripCheckStep)
				.build();
	}

	@Bean(MICROTRIP_CHECK_STEP_NAME)
	public Step microtripCheckStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
			MicrotripCheckTripReader microtripCheckTripReader, MicrotripCheckProcessor microtripCheckProcessor,
			MicrotripCheckWriter microtripCheckWriter, @Value(MICROTRIP_CHECK_CHUNK_SIZE_PROPERTY) int chunkSize) {
		return new StepBuilder(MICROTRIP_CHECK_STEP_NAME, jobRepository)
				.<Long, MicrotripCheckResult>chunk(chunkSize)
				.transactionManager(transactionManager)
				.reader(microtripCheckTripReader)
				.processor(microtripCheckProcessor)
				.writer(microtripCheckWriter)
				.build();
	}

}

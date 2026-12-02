package com.pikachew.dangUBI.batch.ingest.config;

import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_RUN_PARAM;
import static com.pikachew.dangUBI.common.consts.BatchStaticValues.BATCH_TARGET_DATE_PARAM;
import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_CHUNK_SIZE_PROPERTY;
import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_FILE_STEP_NAME;
import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_JOB_NAME;
import static com.pikachew.dangUBI.common.consts.TimeStaticValues.SERVICE_ZONE;

import java.time.Clock;

import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.DefaultJobParametersValidator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import com.pikachew.dangUBI.batch.common.incrementer.TargetDateRunIncrementer;
import com.pikachew.dangUBI.batch.ingest.dto.ParsedTelemetryFile;
import com.pikachew.dangUBI.batch.ingest.processor.IngestFileProcessor;
import com.pikachew.dangUBI.batch.ingest.reader.IngestFileReader;
import com.pikachew.dangUBI.batch.ingest.writer.IngestFileWriter;

/**
 * ingestJob: targetDate(KST) 하루치 Swift 수집 파일을 PostgreSQL에 적재한다 (docs/ingest-spec.md 6장).
 *
 * 실행: --spring.batch.job.name=ingestJob --ubi.batch.ingest.target-date=2026-11-10
 * 날짜를 주지 않으면 어제(KST)다. TargetDateRunIncrementer가 targetDate와 run(같은 날짜의 몇 번째 실행인지)을 붙인다.
 * chunk 하나 = 파일 ubi.batch.ingest.chunk-size개. chunk마다 커밋되고, 실패한 날짜를 다시 띄우면 커밋된 파일 다음부터 이어서 처리한다.
 * 완료된 날짜를 다시 띄우면 run이 올라가 처음부터 다시 적재한다. 이미 넣은 레코드는 idempotencyKey로 걸러진다.
 *
 * ============================================================================================
 * [MEMORY RISK] 처리한 데이터는 별도 저장소 없이 chunk가 커밋될 때까지 JVM 힙에만 있다
 * ============================================================================================
 * - chunk 하나의 최대 메모리 ≈ (가장 큰 파일의 Snapshot 전부 × chunk-size) + (그 chunk에서 저장한 엔티티 전부).
 * - chunk-size가 메모리 사용량을 정하는 가장 큰 손잡이다. 장애 테스트는 운영 최대 파일 크기 기준으로 chunk-size를 정한다.
 * - 위험 지점은 [MEMORY RISK] 주석으로 표시했다: TelemetryJsonlParser, IngestFileWriter, IngestFileReader.
 */
@Configuration
@EnableConfigurationProperties(IngestProperties.class)
public class IngestJobConfig {

	@Bean(INGEST_JOB_NAME)
	public Job ingestJob(JobRepository jobRepository, IngestProperties ingestProperties, Step ingestFileStep) {
		return new JobBuilder(INGEST_JOB_NAME, jobRepository)
				.incrementer(new TargetDateRunIncrementer(INGEST_JOB_NAME, Clock.system(SERVICE_ZONE), ingestProperties.targetDate(), jobRepository))
				.validator(new DefaultJobParametersValidator(new String[] {BATCH_TARGET_DATE_PARAM, BATCH_RUN_PARAM}, new String[0]))
				.start(ingestFileStep)
				.build();
	}

	@Bean(INGEST_FILE_STEP_NAME)
	public Step ingestFileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
			IngestFileReader ingestFileReader, IngestFileProcessor ingestFileProcessor,
			IngestFileWriter ingestFileWriter, @Value(INGEST_CHUNK_SIZE_PROPERTY) int chunkSize) {
		return new StepBuilder(INGEST_FILE_STEP_NAME, jobRepository)
				.<String, ParsedTelemetryFile>chunk(chunkSize)
				.transactionManager(transactionManager)
				.reader(ingestFileReader)
				.processor(ingestFileProcessor)
				.writer(ingestFileWriter)
				.build();
	}

}

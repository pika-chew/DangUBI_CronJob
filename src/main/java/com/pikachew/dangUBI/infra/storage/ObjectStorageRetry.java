package com.pikachew.dangUBI.infra.storage;

import static com.pikachew.dangUBI.common.consts.ObjectStorageStaticValues.OBJECT_STORAGE_RETRY_BASE_DELAY;
import static com.pikachew.dangUBI.common.consts.ObjectStorageStaticValues.OBJECT_STORAGE_RETRY_MAX_ATTEMPTS;
import static com.pikachew.dangUBI.common.consts.ObjectStorageStaticValues.OBJECT_STORAGE_RETRY_MAX_BACKOFF;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import software.amazon.awssdk.awscore.retry.AwsRetryStrategy;
import software.amazon.awssdk.retries.api.BackoffStrategy;
import software.amazon.awssdk.retries.api.RetryStrategy;

/**
 * S3 원본 버킷과 Swift(s3api) 클라이언트가 같이 쓰는 재시도 설정.
 * SDK 기본값(3회, 수 초 안에 끝남)으로는 2026-12-16 새벽처럼 네트워크가 몇 초 끊기면 재시도가 모두 실패해 Step이 실패했다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ObjectStorageRetry {

	public static RetryStrategy strategy() {
		BackoffStrategy backoff = BackoffStrategy.exponentialDelayHalfJitter(
				OBJECT_STORAGE_RETRY_BASE_DELAY, OBJECT_STORAGE_RETRY_MAX_BACKOFF);
		return AwsRetryStrategy.standardRetryStrategy().toBuilder()
				.maxAttempts(OBJECT_STORAGE_RETRY_MAX_ATTEMPTS)
				.backoffStrategy(backoff)
				.throttlingBackoffStrategy(backoff)
				.build();
	}

}

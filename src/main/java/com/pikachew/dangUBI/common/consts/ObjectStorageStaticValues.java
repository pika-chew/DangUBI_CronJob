package com.pikachew.dangUBI.common.consts;

import java.time.Duration;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** S3 호환 객체 저장소(S3 원본 버킷, Swift s3api) 접근 관련 고정값 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ObjectStorageStaticValues {

	/** 키의 경로 구분자. 이 문자로 끝나는 키는 폴더 표시 객체라 목록에서 뺀다 */
	public static final String OBJECT_STORAGE_KEY_DELIMITER = "/";

	/**
	 * 요청 하나의 최대 시도 횟수(첫 시도 포함). 시도 사이 대기는 약 1→2→4→8→16→20→20초로, 합쳐서 최대 약 70초다.
	 * 네트워크가 수 초 끊겨도(DNS 실패 포함, JVM은 DNS 실패를 기본 10초 캐시한다) Step이 실패하지 않게 넉넉히 둔다.
	 */
	public static final int OBJECT_STORAGE_RETRY_MAX_ATTEMPTS = 8;
	public static final Duration OBJECT_STORAGE_RETRY_BASE_DELAY = Duration.ofSeconds(1);
	public static final Duration OBJECT_STORAGE_RETRY_MAX_BACKOFF = Duration.ofSeconds(20);

	/** 객체를 쓸 때의 Content-Type. 수집 파일(gz)을 해석하지 않고 바이트 그대로 옮긴다 */
	public static final String OBJECT_STORAGE_CONTENT_TYPE = "application/octet-stream";

	// S3 원본 버킷 (AWS)
	public static final String S3_PROPERTY_PREFIX = "ubi.s3";
	public static final String S3_SOURCE_CLIENT_BEAN = "sourceS3Client";

	// Swift (s3api)
	public static final String SWIFT_PROPERTY_PREFIX = "ubi.swift";
	public static final String SWIFT_S3_CLIENT_BEAN = "swiftS3Client";

}

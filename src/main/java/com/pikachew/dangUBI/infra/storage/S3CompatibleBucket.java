package com.pikachew.dangUBI.infra.storage;

import static com.pikachew.dangUBI.common.consts.ObjectStorageStaticValues.OBJECT_STORAGE_CONTENT_TYPE;
import static com.pikachew.dangUBI.common.consts.ObjectStorageStaticValues.OBJECT_STORAGE_KEY_DELIMITER;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.ContentStreamProvider;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/** S3 API로 버킷 하나를 읽고 쓴다. AWS S3 원본 버킷과 Swift(s3api) 컨테이너가 같이 쓴다 */
public class S3CompatibleBucket {

	private final S3Client s3Client;
	private final String bucket;

	public S3CompatibleBucket(S3Client s3Client, String bucket) {
		this.s3Client = s3Client;
		this.bucket = bucket;
	}

	/**
	 * prefix 아래 객체 전부. ListObjectsV2 페이지(최대 1000건)를 끝까지 넘기며 모은다.
	 * 폴더 표시 객체('/'로 끝나는 키)는 뺀다. 순서는 저장소가 돌려준 순서(키 순서)다.
	 *
	 * [MEMORY RISK] 하루치 목록 전체를 메모리에 올린다. 키와 크기만이라 보통은 작다.
	 */
	public List<StorageObject> list(String prefix) {
		List<StorageObject> objects = new ArrayList<>();
		ListObjectsV2Request.Builder request = ListObjectsV2Request.builder().bucket(bucket).prefix(prefix);
		try {
			ListObjectsV2Response response;
			do {
				response = s3Client.listObjectsV2(request.build());
				response.contents().stream()
						.filter(object -> !object.key().endsWith(OBJECT_STORAGE_KEY_DELIMITER))
						.map(object -> new StorageObject(object.key(), object.size()))
						.forEach(objects::add);
				request.continuationToken(response.nextContinuationToken());
			} while (Boolean.TRUE.equals(response.isTruncated()));
		} catch (SdkException e) {
			throw new ObjectStorageException("객체 목록을 읽지 못했습니다: " + bucket + "/" + prefix, e);
		}
		return objects;
	}

	/** 객체 내용을 연다. 호출한 쪽이 닫는다 */
	public InputStream open(String key) {
		try {
			return s3Client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
		} catch (SdkException e) {
			throw new ObjectStorageException("객체를 열지 못했습니다: " + bucket + "/" + key, e);
		}
	}

	/**
	 * 객체를 쓴다. 이미 있으면 덮어쓴다. PUT은 끝까지 성공해야 객체가 생기므로 실패해도 반쯤 쓴 객체가 남지 않는다.
	 *
	 * SDK가 재시도할 때마다 content를 다시 불러 처음부터 보낸다. 스트림 하나를 넘기면 재시도 때 되감지 못해 실패하기 때문이다.
	 * 연 스트림은 SDK가 닫는지 보장되지 않아 여기서 모두 닫는다.
	 */
	public void put(String key, long size, Supplier<InputStream> content) {
		List<InputStream> opened = new ArrayList<>();
		ContentStreamProvider provider = () -> {
			InputStream in = content.get();
			opened.add(in);
			return in;
		};
		try {
			s3Client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).build(),
					RequestBody.fromContentProvider(provider, size, OBJECT_STORAGE_CONTENT_TYPE));
		} catch (SdkException e) {
			throw new ObjectStorageException("객체를 쓰지 못했습니다: " + bucket + "/" + key, e);
		} finally {
			opened.forEach(S3CompatibleBucket::closeQuietly);
		}
	}

	private static void closeQuietly(InputStream in) {
		try {
			in.close();
		} catch (IOException ignored) {
			// 이미 다 보냈거나 실패를 던진 뒤라 닫기 실패는 결과에 영향이 없다
		}
	}

}

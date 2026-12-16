package com.pikachew.dangUBI.batch.reconcile.port;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

/**
 * 수집 워커가 S3에서 옮겨 온 원본 보관소(OpenStack Swift). reconcile이 빠진 객체를 직접 써 넣기도 한다. 구현체는 infra.swift.
 *
 * Swift가 S3 호환 API(s3api)를 지원하는지 아직 정해지지 않았으므로 특정 SDK 타입을 노출하지 않는다.
 */
public interface RawObjectStore {

	/** 해당 날짜의 원본 객체 목록. */
	List<ObjectRef> listObjects(LocalDate targetDate);

	/**
	 * 객체를 같은 키로 쓴다. 이미 있으면 덮어쓴다. 쓰다 실패해도 빈 객체나 반쯤 쓴 객체가 남지 않는다.
	 *
	 * @param object  쓸 키와 바이트 크기
	 * @param content 내용을 새로 여는 함수. 재시도할 때마다 다시 부르므로 부를 때마다 처음부터 읽는 새 스트림을 돌려줘야 한다. 연 스트림은 구현체가 닫는다
	 */
	void write(ObjectRef object, Supplier<InputStream> content);

}

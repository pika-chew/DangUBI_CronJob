package com.pikachew.dangUBI.batch.ingest.reader;

import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_READER_LAST_KEY;
import static com.pikachew.dangUBI.common.consts.IngestStaticValues.INGEST_TARGET_DATE_EXPRESSION;

import java.time.LocalDate;
import java.util.Iterator;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ExecutionContext;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.ingest.port.TelemetryFileReader;

import lombok.extern.slf4j.Slf4j;

/**
 * ingestJob의 Reader: targetDate(KST) 하루치 수집 파일 키를 키 순서로 하나씩 넘긴다.
 *
 * 몇 번째까지 읽었는지가 아니라 마지막으로 넘긴 키를 실행 기록에 남긴다. 실패한 실행을 다시 돌리면 그 키 다음부터 읽는다.
 * 그사이 앞쪽에 늦게 들어온 파일은 이어 읽기에서 빠지므로 완료된 뒤 같은 날짜로 다시 띄워 적재한다 (docs/ingest-spec.md 6장).
 *
 * [MEMORY RISK] open()에서 하루치 파일 키 목록 전체를 메모리에 올린다. 키(문자열)만이라 보통은 작지만,
 * 하루 파일 수가 수십만 개로 늘면 확인한다. Swift 목록 조회(페이지 넘김)도 같은 크기만큼 메모리를 쓴다.
 */
@Slf4j
@Component
@StepScope
public class IngestFileReader implements ItemStreamReader<String> {

	private final TelemetryFileReader telemetryFileReader;
	private final LocalDate targetDate;

	private Iterator<String> keys;
	private String lastKey;

	public IngestFileReader(TelemetryFileReader telemetryFileReader,
			@Value(INGEST_TARGET_DATE_EXPRESSION) String targetDate) {
		this.telemetryFileReader = telemetryFileReader;
		this.targetDate = LocalDate.parse(targetDate);
	}

	@Override
	public void open(ExecutionContext executionContext) {
		lastKey = executionContext.containsKey(INGEST_READER_LAST_KEY) ? executionContext.getString(INGEST_READER_LAST_KEY) : null;
		keys = telemetryFileReader.listFiles(targetDate).stream()
				.filter(key -> lastKey == null || key.compareTo(lastKey) > 0)
				.iterator();
		log.info("ingest {}: 읽기 시작 (이어 읽기 기준 키: {})", targetDate, lastKey);
	}

	@Override
	public String read() {
		if (!keys.hasNext()) {
			return null;
		}
		lastKey = keys.next();
		return lastKey;
	}

	@Override
	public void update(ExecutionContext executionContext) {
		if (lastKey != null) {
			executionContext.putString(INGEST_READER_LAST_KEY, lastKey);
		}
	}

}

package com.pikachew.dangUBI.batch.reconcile.tasklet;

import static com.pikachew.dangUBI.common.consts.ReconcileStaticValues.RECONCILE_TARGET_DATE_EXPRESSION;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.scope.context.ChunkContext;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pikachew.dangUBI.batch.reconcile.port.ObjectRef;
import com.pikachew.dangUBI.batch.reconcile.port.RawObjectStore;
import com.pikachew.dangUBI.batch.reconcile.port.SourceObjectStore;
import com.pikachew.dangUBI.common.exception.ErrorStatus;
import com.pikachew.dangUBI.common.exception.GeneralException;

import lombok.extern.slf4j.Slf4j;

/**
 * S3 목록과 Swift 목록을 비교해 Swift에 없는 객체를 S3에서 Swift로 직접 복사한다. 목록 비교는 한 번에 끝나는 작업이라 Tasklet으로 둔다.
 *
 * 수집 워커에 다시 맡기지 않고 직접 복사한다. 수집 워커는 같은 키로 복사만 하므로 결과가 같고,
 * Step이 끝나면 복사도 끝나 있어 dailyJob이 적재 전에 따로 기다리지 않아도 된다.
 *
 * 비교 기준은 객체 키다. S3와 Swift가 같은 키를 쓴다 (docs/ingest-spec.md 2장).
 * 한 객체 복사가 실패해도 나머지는 끝까지 복사하고, 마지막에 Step을 실패시킨다.
 * 다시 실행하면 목록을 새로 비교해 남은 객체만 복사한다. 이미 복사한 객체가 다시 잡혀도 덮어쓰기라 결과가 같다.
 * StepExecution 기록: filterCount = 이미 Swift에 있는 객체 수, writeCount = 복사한 건수, processSkipCount = 복사하지 못한 건수.
 *
 * TODO: 크기까지 비교할지 정한다. 키는 있지만 크기가 다르면(업로드 중 끊김) 누락으로 볼지.
 * TODO: 하루 객체 수가 많아 두 목록을 메모리에 올리기 어려우면, 키 순서로 정렬된 두 목록을 병합하며 비교하는 방식으로 바꾼다.
 * TODO: 누락이 많아 순서대로 복사하기에 느리면 동시 개수에 상한을 둔 병렬 복사로 바꾼다. 걸린 시간은 로그로 남긴다.
 */
@Slf4j
@Component
@StepScope
public class ReconcileTasklet implements Tasklet {

	private final SourceObjectStore sourceObjectStore;
	private final RawObjectStore rawObjectStore;
	private final LocalDate targetDate;

	public ReconcileTasklet(SourceObjectStore sourceObjectStore, RawObjectStore rawObjectStore,
			@Value(RECONCILE_TARGET_DATE_EXPRESSION) String targetDate) {
		this.sourceObjectStore = sourceObjectStore;
		this.rawObjectStore = rawObjectStore;
		this.targetDate = LocalDate.parse(targetDate);
	}

	@Override
	public RepeatStatus execute(StepContribution contribution, ChunkContext chunkContext) {
		List<ObjectRef> sourceObjects = sourceObjectStore.listObjects(targetDate);
		List<ObjectRef> rawObjects = rawObjectStore.listObjects(targetDate);

		List<ObjectRef> missing = findMissing(sourceObjects, rawObjects);
		log.info("reconcile {}: S3 {}건, Swift {}건, 누락 {}건",
				targetDate, sourceObjects.size(), rawObjects.size(), missing.size());
		contribution.incrementFilterCount(sourceObjects.size() - missing.size());

		long startedAt = System.nanoTime();
		List<ObjectRef> failed = new ArrayList<>();
		for (ObjectRef object : missing) {
			if (copy(object)) {
				contribution.incrementWriteCount(1);
			} else {
				failed.add(object);
				contribution.incrementProcessSkipCount();
			}
		}
		Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);

		if (!failed.isEmpty()) {
			log.warn("reconcile {}: 누락 {}건 중 {}건을 복사하지 못함 ({} 걸림). 같은 날짜로 다시 실행하면 남은 객체만 복사함",
					targetDate, missing.size(), failed.size(), elapsed);
			throw new GeneralException(ErrorStatus.RECONCILE_COPY_INCOMPLETE);
		}
		log.info("reconcile {}: Swift로 {}건 복사 ({} 걸림)", targetDate, missing.size(), elapsed);
		return RepeatStatus.FINISHED;
	}

	/** 실패해도 다른 객체는 계속 복사하도록 예외를 삼키고 결과만 돌려준다 */
	private boolean copy(ObjectRef object) {
		try {
			rawObjectStore.write(object, () -> sourceObjectStore.open(object.key()));
			return true;
		} catch (RuntimeException e) {
			log.warn("reconcile {}: 복사 실패 {}", targetDate, object.key(), e);
			return false;
		}
	}

	/** S3에는 있고 Swift에는 없는 객체를 키 순서로 돌려준다. */
	public static List<ObjectRef> findMissing(List<ObjectRef> sourceObjects, List<ObjectRef> rawObjects) {
		Set<String> rawKeys = rawObjects.stream()
				.map(ObjectRef::key)
				.collect(Collectors.toSet());
		return sourceObjects.stream()
				.filter(source -> !rawKeys.contains(source.key()))
				.sorted(Comparator.comparing(ObjectRef::key))
				.toList();
	}

}

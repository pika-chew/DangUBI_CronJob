package com.pikachew.dangUBI.batch.reconcile.tasklet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.batch.test.MetaDataInstanceFactory;

import com.pikachew.dangUBI.batch.reconcile.port.ObjectRef;
import com.pikachew.dangUBI.batch.reconcile.port.RawObjectStore;
import com.pikachew.dangUBI.batch.reconcile.port.SourceObjectStore;
import com.pikachew.dangUBI.common.exception.ErrorStatus;
import com.pikachew.dangUBI.common.exception.GeneralException;

/** 단위 테스트: 스프링 컨텍스트·DB 없이 Mock 저장소로 Tasklet만 검증한다. */
class ReconcileTaskletTest {

	private static final String TARGET_DATE = "2026-11-08";

	private final SourceObjectStore sourceObjectStore = mock(SourceObjectStore.class);
	private final RawObjectStore rawObjectStore = mock(RawObjectStore.class);
	private final ReconcileTasklet tasklet = new ReconcileTasklet(sourceObjectStore, rawObjectStore, TARGET_DATE);

	@Test
	void Swift에_없는_객체만_Swift로_복사한다() {
		given(sourceObjectStore.listObjects(any())).willReturn(objects("a", "b", "c"));
		given(rawObjectStore.listObjects(any())).willReturn(objects("a", "c"));
		StepExecution stepExecution = MetaDataInstanceFactory.createStepExecution();
		StepContribution contribution = stepExecution.createStepContribution();

		RepeatStatus status = tasklet.execute(contribution, null);
		stepExecution.apply(contribution);

		assertThat(status).isEqualTo(RepeatStatus.FINISHED);
		verify(rawObjectStore).write(eq(object("b")), any());
		verify(rawObjectStore, never()).write(eq(object("a")), any());
		verify(rawObjectStore, never()).write(eq(object("c")), any());
		assertThat(stepExecution.getFilterCount()).isEqualTo(2);
		assertThat(stepExecution.getWriteCount()).isEqualTo(1);
	}

	@Test
	void 복사할_내용은_S3에서_같은_키로_연다() throws Exception {
		given(sourceObjectStore.listObjects(any())).willReturn(objects("b"));
		given(rawObjectStore.listObjects(any())).willReturn(objects());
		InputStream content = new ByteArrayInputStream(new byte[] {1});
		given(sourceObjectStore.open("b")).willReturn(content);

		tasklet.execute(MetaDataInstanceFactory.createStepExecution().createStepContribution(), null);

		@SuppressWarnings("unchecked")
		ArgumentCaptor<Supplier<InputStream>> opener = ArgumentCaptor.forClass(Supplier.class);
		verify(rawObjectStore).write(eq(object("b")), opener.capture());
		assertThat(opener.getValue().get()).isSameAs(content);
	}

	@Test
	void 누락이_없으면_복사하지_않는다() {
		given(sourceObjectStore.listObjects(any())).willReturn(objects("a", "b"));
		given(rawObjectStore.listObjects(any())).willReturn(objects("a", "b"));

		tasklet.execute(MetaDataInstanceFactory.createStepExecution().createStepContribution(), null);

		verify(rawObjectStore, never()).write(any(), any());
	}

	@Test
	void Swift에만_있는_객체는_무시한다() {
		given(sourceObjectStore.listObjects(any())).willReturn(objects("a"));
		given(rawObjectStore.listObjects(any())).willReturn(objects("a", "extra"));

		tasklet.execute(MetaDataInstanceFactory.createStepExecution().createStepContribution(), null);

		verify(rawObjectStore, never()).write(any(), any());
	}

	@Test
	void 한_객체_복사가_실패해도_나머지를_복사한_뒤_실패한다() {
		given(sourceObjectStore.listObjects(any())).willReturn(objects("a", "b", "c"));
		given(rawObjectStore.listObjects(any())).willReturn(objects());
		willThrow(new IllegalStateException("Swift 503")).given(rawObjectStore).write(eq(object("a")), any());
		StepExecution stepExecution = MetaDataInstanceFactory.createStepExecution();
		StepContribution contribution = stepExecution.createStepContribution();

		assertThatThrownBy(() -> tasklet.execute(contribution, null))
				.isInstanceOf(GeneralException.class)
				.extracting(e -> ((GeneralException) e).getCode())
				.isEqualTo(ErrorStatus.RECONCILE_COPY_INCOMPLETE);
		stepExecution.apply(contribution);

		verify(rawObjectStore).write(eq(object("b")), any());
		verify(rawObjectStore).write(eq(object("c")), any());
		assertThat(stepExecution.getWriteCount()).isEqualTo(2);
		assertThat(stepExecution.getProcessSkipCount()).isEqualTo(1);
	}

	@Test
	void 누락_목록은_키_순서로_정렬된다() {
		List<ObjectRef> missing = ReconcileTasklet.findMissing(objects("c", "a", "b"), objects());

		assertThat(missing).extracting(ObjectRef::key).containsExactly("a", "b", "c");
	}

	@Test
	void 저장소에는_targetDate를_그대로_넘긴다() {
		tasklet.execute(MetaDataInstanceFactory.createStepExecution().createStepContribution(), null);

		verify(sourceObjectStore).listObjects(LocalDate.parse(TARGET_DATE));
		verify(rawObjectStore).listObjects(LocalDate.parse(TARGET_DATE));
	}

	private static ObjectRef object(String key) {
		return new ObjectRef(key, 1L);
	}

	private static List<ObjectRef> objects(String... keys) {
		return Arrays.stream(keys).map(ReconcileTaskletTest::object).toList();
	}

}

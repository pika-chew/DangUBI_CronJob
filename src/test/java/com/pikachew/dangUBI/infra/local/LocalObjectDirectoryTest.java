package com.pikachew.dangUBI.infra.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 단위 테스트: 로컬 디렉터리를 버킷처럼 다루는 클래스. 임시 디렉터리를 루트로 쓴다 */
class LocalObjectDirectoryTest {

	@TempDir
	private Path root;

	private LocalObjectDirectory directory;

	@BeforeEach
	void setUp() {
		directory = new LocalObjectDirectory(root);
	}

	@Test
	void prefix_아래_파일을_슬래시로_이은_키와_크기로_돌려준다() throws IOException {
		write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", "abc");
		write("firehose/processed/year=2026/month=11/day=08/hour=14/b.jsonl.gz", "hello");
		write("firehose/processed/year=2026/month=11/day=09/hour=00/c.jsonl.gz", "x");

		List<LocalObject> objects = directory.list("firehose/processed/year=2026/month=11/day=08/");

		assertThat(objects).containsExactlyInAnyOrder(
				new LocalObject("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", 3),
				new LocalObject("firehose/processed/year=2026/month=11/day=08/hour=14/b.jsonl.gz", 5));
	}

	@Test
	void prefix가_디렉터리_중간에서_끝나도_이름_앞부분으로_거른다() throws IOException {
		write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", "a");
		write("firehose/processed/year=2026/month=11/day=08/hour=03/b.jsonl.gz", "b");

		List<LocalObject> objects = directory.list("firehose/processed/year=2026/month=11/day=08/hour=03/a");

		assertThat(objects).extracting(LocalObject::key)
				.containsExactly("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz");
	}

	@Test
	void prefix_디렉터리가_없으면_빈_목록을_돌려준다() {
		assertThat(directory.list("firehose/processed/year=2026/month=11/day=08/")).isEmpty();
	}

	@Test
	void 키로_파일_내용을_연다() throws IOException {
		write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", "content");

		try (InputStream in = directory.open("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz")) {
			assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("content");
		}
	}

	@Test
	void 없는_파일을_열면_LocalStorageException을_던진다() {
		assertThatThrownBy(() -> directory.open("firehose/processed/year=2026/month=11/day=08/hour=03/none.jsonl.gz"))
				.isInstanceOf(LocalStorageException.class);
	}

	@Test
	void 루트_밖을_가리키는_키는_거부한다() throws IOException {
		Path inner = root.resolve("bucket");
		Files.createDirectories(inner);
		write("secret.txt", "secret");
		LocalObjectDirectory bucket = new LocalObjectDirectory(inner);

		assertThatThrownBy(() -> bucket.open("../secret.txt"))
				.isInstanceOf(LocalStorageException.class);
		assertThatThrownBy(() -> bucket.list("../"))
				.isInstanceOf(LocalStorageException.class);
	}

	private void write(String relativePath, String content) throws IOException {
		Path file = root.resolve(relativePath);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}

	@Test
	void 없는_디렉터리를_만들며_키_위치에_파일을_쓴다() throws IOException {
		directory.write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", () -> stream("content"));

		assertThat(Files.readString(root.resolve("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz")))
				.isEqualTo("content");
	}

	@Test
	void 이미_있는_파일은_덮어쓴다() throws IOException {
		write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", "old");

		directory.write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", () -> stream("new"));

		assertThat(Files.readString(root.resolve("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz")))
				.isEqualTo("new");
	}

	@Test
	void 쓰다_실패하면_파일도_임시_파일도_남기지_않는다() {
		InputStream broken = new InputStream() {
			@Override
			public int read() throws IOException {
				throw new IOException("끊김");
			}
		};

		assertThatThrownBy(() -> directory.write("firehose/processed/year=2026/month=11/day=08/hour=03/a.jsonl.gz", () -> broken))
				.isInstanceOf(LocalStorageException.class);
		assertThat(directory.list("firehose/")).isEmpty();
	}

	@Test
	void 루트_밖을_가리키는_키로는_쓰지_않는다() {
		assertThatThrownBy(() -> directory.write("../escape.jsonl.gz", () -> stream("x")))
				.isInstanceOf(LocalStorageException.class);
	}

	private static InputStream stream(String content) {
		return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
	}

}

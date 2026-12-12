# DangUBI CronJob

UBI 배치 애플리케이션 (Spring Boot 4.1 / Spring Batch 6 / Java 17 / PostgreSQL).
이미지 하나에 모든 Job을 넣고, 실행할 Job은 `--spring.batch.job.name` 인자로 고른다.

## 로컬 실행

```sh
docker compose up -d --wait   # 로컬 PostgreSQL 17 (localhost:5432, db/user/password: ubi)
./gradlew bootJar

java -jar build/libs/dangUBI-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=local \
  --spring.batch.job.name=ingestJob \
  --ubi.batch.ingest.target-date=2026-11-10
```

- `local` 프로필은 테이블을 자동으로 만든다.
  - Spring Batch 메타 테이블(`BATCH_*`): `spring.batch.jdbc.initialize-schema=always`
  - 업무 테이블(`trip`, `trip_microtrip`, `trip_microtrip_check`, `outbox`, 점수 테이블, DangUBI_Sync 전용 테이블): `src/main/resources/db/trip-schema-postgresql.sql`
- 운영은 둘 다 앱이 자동으로 만들지 않는다. `db/trip-schema-postgresql.sql`은 GitOps의 db-init Job이 Argo CD PreSync마다 실행한다(여러 번 실행해도 안전하다). `spring-batch-core` jar 안의 `org/springframework/batch/core/schema-postgresql.sql`은 미리 앱 계정으로 실행해 둔다. 테이블 주인이 앱 계정이어야 배치가 읽고 쓸 수 있다.
- 날짜 단위 Job(dailyJob, reconcileJob, ingestJob)은 날짜를 설정값 `--ubi.batch.{daily|reconcile|ingest}.target-date=yyyy-MM-dd`로 받는다. 비우면 어제(KST)다. Job 파라미터(`targetDate`, `run`)는 Job이 붙이며, 명령줄 `key=value` 파라미터는 Spring Batch가 버린다.
- 같은 날짜를 다시 띄우면 실패한 실행은 이어서, 완료된 실행은 `run`을 올려 처음부터 다시 처리한다. 다시 처리해도 결과는 중복되지 않는다.
- 날짜는 모두 KST 기준이다(경로 날짜, `targetDate`). DB 시각 컬럼은 UTC로 저장한다.
- 실행 중에 프로세스가 죽으면(kill, OOM, 파드 축출) 실행이 STARTED로 남는다. 다음에 같은 Job을 띄우면 남은 실행을 먼저 FAILED로 정리하고 이어서 재시작한다(`StaleJobExecutionRecoveryRunner`). 같은 Job을 동시에 두 개 띄우지 않는다는 전제다.
- 종료 코드: 성공 0, 실패 1.

## Job 목록

| Job | 파라미터 | 설명 |
| --- | --- | --- |
| `dailyJob` | `--ubi.batch.daily.target-date` (선택) | 운영에서 매일 KST 03:00에 도는 하루 파이프라인. reconcile → 복사 대기 → ingest → microtrip 검사 → score → microtrip 삭제. 실패한 날짜는 다시 띄우면 실패한 Step부터 이어서, 완료된 날짜는 처음부터 다시 처리한다. |
| `reconcileJob` | `--ubi.batch.reconcile.target-date` (선택) | S3 원본 목록과 Swift 목록을 키로 비교해 Swift에 없는 객체를 SQS로 재큐잉한다. 직접 복사하지 않는다 |
| `ingestJob` | `--ubi.batch.ingest.target-date` (선택) | Swift에 저장된 그날 수집 파일(gz JSONL)을 읽어 trip·microtrip을 PostgreSQL에 적재한다. 실패한 날짜는 다시 띄우면 멈춘 파일 다음부터 이어서, 완료된 날짜는 처음부터 다시 적재한다. 다시 적재해도 중복으로 쌓이지 않는다 |
| `microtripCheckJob` | 없음 | 종료된 trip의 microtrip이 2초 간격으로 빠짐없이 들어왔는지 검사해 `trip_microtrip_check`에 남긴다. 빠짐없는 trip은 scoreJob이 24시간을 기다리지 않는다. 처음 배포할 때 과거 trip을 한 번 검사하거나, dailyJob에서 검사가 실패한 날 다시 돌릴 때 쓴다. 규칙은 [docs/microtrip-check-spec.md](docs/microtrip-check-spec.md) |
| `microtripPurgeJob` | 없음 | 점수를 매긴 지 7일이 지난 trip의 microtrip을 지운다. 운전 이벤트가 가리키는 행은 남긴다. 처음 배포할 때 쌓인 trip을 한 번 지우거나, dailyJob에서 삭제가 실패한 날 다시 돌릴 때 쓴다. 규칙은 [docs/microtrip-purge-spec.md](docs/microtrip-purge-spec.md) |

저장 경로, 파일 형식, 적재 규칙은 [docs/ingest-spec.md](docs/ingest-spec.md)에 있다.

S3·Swift·SQS 구현체(`infra/`)는 아직 껍데기라 실제로 실행하면 `UnsupportedOperationException`으로 실패한다. 동작은 테스트(H2 + Mock)로 확인한다.

## 설정

| 키 | 기본값 | 설명 |
| --- | --- | --- |
| `ubi.batch.ingest.chunk-size` | 10 | ingestJob chunk 하나에 담는 수집 파일 수. chunk마다 커밋된다 |
| `ubi.batch.microtrip-check.chunk-size` | 100 | microtripCheckJob chunk 하나에 담는 trip 수 |
| `ubi.batch.microtrip-check.gap-threshold` | 4s | 이웃한 두 수집 시각 사이가 이 이상이면 빈 구간 하나로 센다. VERIFIED 판정에는 쓰지 않는다 |
| `ubi.batch.microtrip-purge.chunk-size` | 100 | microtripPurgeJob chunk 하나에 담는 trip 수 |
| `ubi.batch.microtrip-purge.retention` | 7d | 점수 지표를 만든 뒤 microtrip을 남겨 두는 기간 |

## 운영 환경 변수

| 이름 | 설명 |
| --- | --- |
| `SPRING_DATASOURCE_URL` | 예: `jdbc:postgresql://<host>:5432/ubi` |
| `SPRING_DATASOURCE_USERNAME` | Vault → Secret |
| `SPRING_DATASOURCE_PASSWORD` | Vault → Secret |

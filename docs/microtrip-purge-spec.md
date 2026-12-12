# microtrip 삭제 스펙

점수를 매긴 지 `retention`(7일)이 지난 trip의 microtrip을 `trip_microtrip`에서 지운다. microtrip은 테이블에서 가장 많이 쌓이는 행이고, 점수를 매긴 뒤에는 읽는 곳이 없다.

## 1. 지워도 되는 이유

| 읽는 곳 | 하는 일 | 점수를 매긴 뒤에도 필요한가 |
| --- | --- | --- |
| scoreJob `TripScoreMetricProcessor` | 이벤트 판정, 지표·`driving_event` 생성 | 아니다. 지표가 없는 trip만 처리하고 다시 계산하지 않는다 (score-spec.md) |
| microtripCheckJob `MicrotripCheckProcessor` | 2초 칸 검사 | 검사 뒤에 새 데이터가 적재될 때만 필요하다. 지운 trip은 다시 검사하지 않는다 (3장) |
| ingestJob `IngestFileWriter` | 멱등 키로 이미 있는 행 거르기 | 지운 행은 재적재하면 다시 들어온다. 다음 실행에서 다시 지운다 (3장) |
| `driving_event.first_microtrip_id` | FK, 유니크 키의 일부 | 가리키는 행은 지울 수 없다. 남긴다 |
| DangUBI_Sync | `driving_event`, `trip`만 읽는다 | 읽지 않는다. `first_microtrip_id`도 DynamoDB로 보내지 않는다 |

원본은 Swift에 남는다(ingest-spec.md 1장). 지운 뒤에 microtrip이 다시 필요하면 Swift에서 다시 적재한다.

## 2. 대상

아래를 모두 만족하는 trip의 microtrip 중, `driving_event`가 첫 관측으로 가리키지 않는 행을 지운다.

1. `trip.status = COMPLETED`다. `IN_PROGRESS` trip은 ty=3이 오면 점수 계산에 microtrip이 필요하다.
2. `trip_score_metric`이 있고, 만든 지 `retention`이 지났다.
3. `trip_microtrip_check`가 있다. 그리고 둘 중 하나다.
   - 아직 지우지 않았고, 검사한 뒤에 새로 적재된 데이터가 없다(`checked_at >= last_ingested_at`, 또는 `last_ingested_at`이 없다). 지운 뒤에는 검사를 다시 할 수 없으므로, 전체 데이터로 한 검사 결과가 남아 있어야 한다.
   - 이미 지웠고, 그 뒤에 다시 적재됐다(`microtrip_purged_at < last_ingested_at`).

검사 상태(VERIFIED, MISMATCHED, UNVERIFIABLE)는 따지지 않는다. 검사 결과 행과 집계값(`gap_count`, `max_gap_ms`)은 그대로 남는다.

## 3. 지운 뒤 다시 적재되면

같은 날짜의 dailyJob·ingestJob을 다시 돌리거나 늦은 파일을 다시 적재하면, 지운 microtrip이 멱등 키 검사를 통과해 다시 들어온다.

- 지울 때 `trip_microtrip_check.microtrip_purged_at`에 시각을 남긴다.
- microtripCheckJob은 `microtrip_purged_at`이 있는 trip을 다시 검사하지 않는다. 자정을 넘긴 trip은 하루치만 다시 들어올 수 있어, 다시 검사하면 VERIFIED가 MISMATCHED로 잘못 덮어써지기 때문이다.
- scoreJob은 이미 지표가 있어 다시 계산하지 않는다.
- microtripPurgeJob은 `last_ingested_at`이 `microtrip_purged_at`보다 늦은 trip을 다시 잡아 지우고 시각을 새로 고친다.

## 4. 실행

```bash
--spring.batch.job.name=microtripPurgeJob
```

- 운영에서는 dailyJob이 `scoreReportStep` 다음 마지막 Step으로 `microtripPurgeStep`을 돈다 (ingest-spec.md 8장).
- 단독 Job은 Job 파라미터를 받지 않는다. `RunIdIncrementer`가 매번 새 실행을 만든다.
- chunk 하나가 trip `chunk-size`개이고 chunk마다 커밋한다. 삭제와 `microtrip_purged_at`은 같은 트랜잭션이다. 중간에 죽은 뒤 다시 실행하면 커밋된 trip은 지운 시각이 남아 빠지고 남은 trip만 잡힌다.
- 기준 시각(지금 - `retention`)은 Step을 시작할 때 한 번 정한다.
- 삭제는 trip id 목록으로 한 번에 한다. `driving_event`의 `(trip_id, event_type, first_microtrip_id)` 유니크 인덱스로 남길 행을 찾는다.
- PostgreSQL은 지우는 행마다 `fk_driving_event_first_microtrip`을 확인한다. 이 확인이 테이블 전체를 읽지 않도록 `idx_driving_event_first_microtrip_id`를 둔다.

### dailyJob에서 실패하면

- 실패하는 경우는 DB 장애, 쿼리 타임아웃, 코드 버그 정도다. 점수와 리포트는 이미 끝난 뒤다.
- Job은 FAILED로 멈춘다(종료 코드 1). 같은 날짜로 다시 띄우면 `microtripPurgeStep`부터 이어서 처리한다.
- dailyJob과 `microtripPurgeJob`을 같은 시각에 함께 돌리지 않는다. 적재와 삭제가 겹치면 지운 시각보다 먼저 적재된 행이 남을 수 있다.

### 처음 배포할 때

1. db-init이 `trip_microtrip_check.microtrip_purged_at` 컬럼과 `idx_driving_event_first_microtrip_id` 인덱스를 만들었는지 확인한다. db-init은 실패해도 다음으로 넘어가므로(`continue-on-error`) 컬럼이 없으면 검사 Step과 삭제 Step이 실패한다.
2. 쌓인 trip이 많으면 첫 삭제가 오래 걸리고 WAL이 많이 생긴다. 다음 dailyJob(KST 03:00) 전에 `microtripPurgeJob`을 한 번 단독으로 돌려 둔다. microtripCheckJob을 먼저 돌려 과거 trip의 검사 결과를 만든 뒤에 돌린다. 검사 결과가 없는 trip은 지우지 않는다.
3. 지운 뒤 디스크 공간은 PostgreSQL autovacuum이 재사용할 수 있게 표시할 뿐 줄어들지 않는다. 줄여야 하면 따로 정한다.

## 5. 설정값

`application.yaml`의 `ubi.batch.microtrip-purge`에 둔다.

| 키 | 값 | 뜻 |
| --- | --- | --- |
| `chunk-size` | 100 (테스트 프로필은 1) | chunk 하나의 trip 수. 한 시간 운행 trip은 microtrip 약 1,800건이다 |
| `retention` | 7d | 점수 지표를 만든 뒤 microtrip을 남겨 두는 기간 |

## 6. 미정

| # | 항목 | 지금 |
| --- | --- | --- |
| 1 | 과속 구간 경계 (DangUBI_Sync 미정 5번) | 규칙이 바뀌면 `driving_event`를 다시 만들어야 한다. `retention`이 지난 trip은 Swift에서 다시 적재해야 한다. 규칙이 정해질 때까지 `retention`을 늘릴 수 있다 |
| 2 | ty=3이 오지 않은 `IN_PROGRESS` trip | 대상에서 뺐다. 시간 초과로 닫는 정책을 정한 뒤 다룬다 |
| 3 | 디스크 공간 회수 | 지운 공간은 재사용만 된다. `VACUUM FULL`·`pg_repack`이 필요한지는 운영에서 테이블 크기를 보고 정한다 |

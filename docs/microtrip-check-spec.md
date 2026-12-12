# microtrip 연속성 검사 스펙

종료된 trip의 microtrip이 2초 간격으로 빠짐없이 들어왔는지 검사하고, 결과를 `trip_microtrip_check`에 남긴다.
빠짐없이 들어온 trip(VERIFIED)은 scoreJob이 `settle-delay`(24시간)를 기다리지 않고 점수를 매긴다.

## 1. 원칙

- **판정은 엄격하게 한다.** VERIFIED는 점수를 앞당기는 근거다. 오차를 허용하면 그 trip에 데이터가 늦게 들어올 수 있어 근거가 무너진다. 그래서 VERIFIED 판정에는 허용 오차를 두지 않는다.
- **누락 기준은 기록에만 쓴다.** "4초 이상 비면 누락" 같은 기준(`gap-threshold`)은 `gap_count`를 세는 데만 쓰고, 판정에는 쓰지 않는다. 나중에 알림이 이 값을 본다.
- **누락이 있어도 점수에서 빼지 않는다.** MISMATCHED trip도 지금처럼 `settle-delay`가 지나면 점수를 매긴다. 조용히 빼면 오히려 추적하기 어렵다. 검사 결과로 표시만 해 둔다.
- **다시 실행해도 결과가 같다.** 결과가 있고 그 뒤에 새로 적재된 데이터가 없는 trip은 다시 검사하지 않는다.

## 2. 판정

trip의 `started_at`(ty=3 `stt`)부터 `ended_at`(ty=3 `edt`)까지를 2초 칸으로 나눈다.

- 칸은 `started_at`, `started_at + 2초`, …, `ended_at - 2초`이고, 칸 수(기대 개수)는 `(ended_at - started_at) / 2초`다.
- 운영 표본(COMPLETED trip 1,000개)에서 `started_at`은 모두 첫 microtrip 시각, `ended_at`은 모두 마지막 microtrip 시각 + 2초였다. 즉 `ended_at`은 마지막 주기가 끝나는 시각이다. 기대 개수에 1을 더하면 모든 trip이 누락으로 잡힌다.

| 상태 | 조건 |
| --- | --- |
| `VERIFIED` | 아래 네 가지를 모두 만족한다 |
| `MISMATCHED` | `started_at`·`ended_at`은 있지만 아래 중 하나라도 어긋난다 |
| `UNVERIFIABLE` | `started_at`이나 `ended_at`이 없거나, `ended_at`이 `started_at`보다 앞서 칸을 정할 수 없다 |

VERIFIED 조건:

1. 길이(`ended_at - started_at`)가 2초의 배수다.
2. 범위(`started_at` 이상, `ended_at` 미만) 밖 microtrip이 0건이다. scoreJob은 범위와 상관없이 trip에 딸린 microtrip을 모두 읽기 때문이다.
3. 범위 안 microtrip이 모두 `started_at`에서 2초의 배수만큼 떨어져 있다.
4. 서로 다른 수집 시각 수 = 전체 수 = 칸 수다.

네 가지가 맞으면 모든 칸이 정확히 하나씩 채워진 것이다. 3번이 없으면 예를 들어 0, 2, **5**, 6초(8초 길이)처럼 개수·중복·범위는 맞는데 4초 칸이 빈 trip을 VERIFIED로 잘못 볼 수 있다.
4번에서 서로 다른 수집 시각 수를 따로 보는 이유는, 같은 시각의 행이 두 번 저장될 수 있어서다. 멱등 키(`idempotencyKey`)는 Lambda가 생성 시각과 메시지 값으로 만든다. 그래서 같은 메시지가 다시 오면 다른 키가 될 수 있고, `(collected_at, idempotency_key)` 유니크로 막지 못한다.

## 3. 빈 구간 집계

`started_at - 2초`, 범위 안 수집 시각들(시각 순), `ended_at`을 차례로 이어, 이웃한 두 시각의 간격을 본다. 빠짐없으면 간격은 모두 2초다.

- `max_gap_ms`: 가장 큰 간격. 빠짐없으면 2,000이다.
- `gap_count`: 간격이 `gap-threshold`(4초) 이상인 곳의 수. 앞이나 뒤가 빈 경우도 한 곳으로 센다. microtrip이 하나도 없으면 전체가 한 곳이다.
- `UNVERIFIABLE`이면 기대 개수와 이 값들을 모두 NULL로 둔다.

## 4. 검사 대상과 재검사

- 대상은 `COMPLETED` trip 전체다. 이미 점수를 매긴 trip도 검사한다. 정합성을 확인하려는 목적이라서다.
- 결과가 없거나, 검사한 뒤에 새 데이터가 적재된(`checked_at < trip.last_ingested_at`) trip을 검사한다. 늦게 복사된 파일이 적재되면 다음 실행에서 자연스럽게 다시 검사한다.
- 다시 검사하면 같은 행을 고친다(`trip_id` 유니크).
- microtripPurgeJob이 microtrip을 지운 trip(`microtrip_purged_at`이 있음)은 그 뒤에 다시 적재돼도 다시 검사하지 않는다. 재적재로 일부만 다시 들어오면 결과를 그 일부로 잘못 덮어쓰기 때문이다 (microtrip-purge-spec.md 3장).
- `last_ingested_at`이 없는 trip(이 컬럼이 생기기 전에 만든 trip)은 결과가 없을 때 한 번만 검사한다. 비교할 기준이 없어 매번 다시 잡히기 때문이다.
- `checked_at`은 microtrip을 읽기 직전 시각을 밀리초 아래를 잘라 남긴다. 그 뒤에 적재된 데이터는 이번 검사에 들어가지 않았을 수 있으므로 `last_ingested_at`이 더 늦으면 결과를 믿지 않는다.

## 5. 점수를 앞당기는 조건

scoreJob은 아직 지표가 없는 `COMPLETED` trip 중 아래 둘 중 하나면 점수를 매긴다 (score-spec.md 8장).

- 마지막으로 적재된 뒤 `settle-delay`(24시간)가 지났다. 지금까지와 같다.
- 검사 결과가 `VERIFIED`이고, 검사한 뒤에 새로 적재된 데이터가 없다(`checked_at >= last_ingested_at`).

모든 칸이 채워진 trip에 늦게 들어올 수 있는 microtrip은 이미 있는 칸의 중복뿐이다. 점수를 먼저 매겼다면 그 뒤에 온 중복은 점수에 들어가지 않는다(지표는 다시 계산하지 않는다). 중복이 점수 전에 오면 4번 조건이 깨져 MISMATCHED가 되고, 24시간 대기로 돌아간다.

- 이미 지표가 있는 trip은 검사 결과와 상관없이 다시 점수를 매기지 않는다. 늦은 파일로 재검사돼도 결과 행만 바뀐다. 그래서 "점수 계산 이후에 데이터가 바뀐 trip"은 `checked_at`이 지표 생성 시각보다 늦은 결과로 찾을 수 있다.
- dailyJob 안에서 ingest → 검사 → score 순서로 돌아, VERIFIED trip은 적재된 날 실행에서 바로 점수가 매겨진다. 운행이 끝난 뒤 리포트에 들어가기까지 약 3–27시간이다(MISMATCHED·UNVERIFIABLE은 지금처럼 약 27–51시간).

## 6. 실행

```bash
--spring.batch.job.name=microtripCheckJob
```

- 운영에서는 dailyJob이 `ingestFileStep`과 `scoreMetricStep` 사이에 `microtripCheckStep`을 돈다 (ingest-spec.md 8장).
- 단독 Job은 Job 파라미터를 받지 않는다. `RunIdIncrementer`가 매번 새 실행을 만든다.
- chunk 하나가 trip `chunk-size`개이고 chunk마다 커밋한다. 중간에 죽은 뒤 다시 실행하면 커밋된 trip은 결과가 있어 빠지고 남은 trip만 검사한다.
- trip마다 microtrip 수집 시각만 읽어(`trip_id, collected_at` 인덱스) 메모리에서 판정한다. DB에서 정렬이 들어간 `LAG` 쿼리를 쓰지 않는다. 2초 칸 조건(3번)은 집계 쿼리로 확인할 수 없어 행마다 봐야 하기 때문이다.
- 실행 시간은 Spring Batch 메타 테이블(`BATCH_STEP_EXECUTION`의 시작·종료 시각, `WRITE_COUNT`)로 확인한다.

### dailyJob에서 실패하면

- 검사는 외부 시스템을 부르지 않고 데이터가 이상해도 예외를 던지지 않는다(MISMATCHED·UNVERIFIABLE로 남긴다). 실패하는 경우는 DB 장애, 쿼리 타임아웃, 코드 버그 정도다.
- 검사가 실패해도 score로 넘어간다. 검사가 실패한 날은 점수를 앞당기지 못할 뿐, 24시간 대기 경로는 그대로 동작한다. Job은 끝까지 돈 뒤 FAILED로 끝난다(종료 코드 1).
- 실패한 검사 Step은 ABANDONED가 되어 같은 날짜로 dailyJob을 다시 띄워도 다시 돌지 않는다. `microtripCheckJob`을 따로 돌린다.
- dailyJob과 `microtripCheckJob`을 같은 시각에 함께 돌리지 않는다. 같은 trip의 결과를 동시에 처음 만들면 유니크 충돌로 실패한다.

### 처음 배포할 때

1. db-init이 `trip_microtrip_check` 테이블을 만들었는지 확인한다. db-init은 실패해도 다음으로 넘어가므로(`continue-on-error`) 테이블이 없으면 검사 Step이 실패한다.
2. 다음 dailyJob(KST 03:00) 전에 `microtripCheckJob`을 한 번 단독으로 돌려 과거 trip을 모두 검사해 둔다. 그대로 두면 첫 dailyJob이 과거 trip 전체를 검사하느라 길어진다.

## 7. 설정값

`application.yaml`의 `ubi.batch.microtrip-check`에 둔다.

| 키 | 값 | 뜻 |
| --- | --- | --- |
| `chunk-size` | 100 (테스트 프로필은 1) | chunk 하나의 trip 수 |
| `gap-threshold` | 4s | 이웃한 두 수집 시각 사이가 이 이상이면 빈 구간 하나로 센다. 판정에는 쓰지 않는다 |

전송 주기 2초는 단말 규격이라 설정이 아니라 고정값(`TripStaticValues.TRIP_MICROTRIP_INTERVAL`)이다.

## 8. 테이블

컬럼 상세는 엔티티(`domain/trip/entity/TripMicrotripCheck`, `MicrotripCoverage`)와 `src/main/resources/db/trip-schema-postgresql.sql`을 기준으로 한다.

| 표 | 키 | 내용 |
| --- | --- | --- |
| `trip_microtrip_check` | `trip_id` 유니크 | 상태, 기대·전체·서로 다른 시각 개수, 범위 밖·2초 칸 밖 개수, 빈 구간 수, 최대 간격, 검사 시각, microtrip을 지운 시각 |

## 9. 미정

| # | 항목 | 지금 |
| --- | --- | --- |
| 1 | 누락 알림(Slack) | 보내지 않는다. Alertmanager를 쓸지 정한 뒤 `gap_count > 0`인 결과를 대상으로 붙인다. 알림을 다시 보낼 수 있게 할지(`alerted_at`)도 그때 정한다 |
| 2 | 하루 치 실행 시간 | 운영에서 첫 실행 뒤 `BATCH_STEP_EXECUTION`으로 확인한다. 방금 적재된 행은 인덱스만으로 읽지 못해 테이블을 직접 읽는다 |
| 3 | `ended_at` 의미 | 운영 표본 기준(마지막 수집 시각 + 2초)으로 구현했다. 단말 규격 문서로 한 번 더 확인한다 |
| 4 | 같은 시각 중복 저장 | 멱등 키가 생성 시각을 포함해 다시 온 메시지를 막지 못할 수 있다. 24시간 대기 경로에서는 그 사이에 들어온 중복이 점수에 두 번 세질 수 있다. 이 검사와는 별개의 기존 문제다 |

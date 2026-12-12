# UBI 수집 데이터 저장·적재 스펙

S3 → Swift → PostgreSQL로 이어지는 수집 데이터의 저장 경로, 파일 형식, 적재 규칙을 정한다.
이 문서가 기준이고, Firehose 설정·수집 워커·배치(reconcileJob, ingestJob)는 이 문서를 따른다.

## 1. 원칙

- **저장은 날짜로, trip은 DB에서 나눈다.** S3·Swift 경로는 날짜(KST)로만 나눈다. 레코드마다 `vehicleId`와 `tid`가 들어 있으므로 trip 분리는 적재할 때 `(vehicleId, tid)`로 한다.
- **하루의 기준은 KST다.** 경로 날짜, Job 파라미터 `targetDate`, 실행 시각, 야간 시간대, 리포트 날짜 모두 KST(Asia/Seoul)로 맞춘다.
- **DB 시각은 UTC로 저장한다.** 시점(`Instant`)이라 날짜 기준과 따로 간다. 화면에 보일 때 KST로 바꾼다.
- **S3 키와 Swift 키는 같다.** 키 변환 규칙을 두지 않는다.
- **원본은 Swift에 남는다.** DB에는 해석한 값만 넣는다. 해석 규칙이 바뀌면 Swift에서 다시 적재한다.

## 2. 저장 경로

```
s3://{bucket}/firehose/processed/year={yyyy}/month={MM}/day={dd}/hour={HH}/{파일 이름}.jsonl.gz
swift://{container}/firehose/processed/year={yyyy}/month={MM}/day={dd}/hour={HH}/{파일 이름}.jsonl.gz   ← S3 키 그대로
```

- `year={yyyy}/month={MM}/day={dd}/hour={HH}`는 Firehose가 레코드를 받은 시각(KST)이다. 단말기 시각(`clt`, `stt` 등)과 다를 수 있다.
- 한 파일에 ty=3(trip)과 ty=4(microtrip)가 섞여 있을 수 있다. 차량·trip별로 파일을 나누지 않는다.
- 버킷·컨테이너 이름은 환경 설정으로 주입하고 코드에 넣지 않는다.

### 이전 구조에서 바꾼 이유

이전 구조는 `vehicleId=…/tid=…/ty=…/` 동적 파티셔닝이었다. 이 구조에는 세 가지 문제가 있었다.

- 경로가 차량으로 시작해서 날짜로 목록을 뽑을 수 없었다. 그래서 reconcileJob과 ingestJob이 매번 전체 목록을 읽어야 했다.
- 운행 중인 차량마다 파티션이 열려서 Firehose의 동시 파티션 한도에 닿을 수 있었다.
- 작은 파일이 많이 생겼다.

trip 분리는 DB에서 하므로 경로로 나눌 이득이 없다.

## 3. Firehose 설정

| 항목 | 값 |
| --- | --- |
| Dynamic partitioning | 끔 |
| S3 bucket prefix | `firehose/processed/year=!{timestamp:yyyy}/month=!{timestamp:MM}/day=!{timestamp:dd}/hour=!{timestamp:HH}/` |
| S3 bucket prefix 시간대 (Time zone) | `Asia/Seoul`. 기본값은 UTC이므로 꼭 바꾼다 |
| S3 bucket error output prefix | `firehose/errors/!{firehose:error-output-type}/!{timestamp:yyyy/MM/dd/HH}/` |
| Compression | GZIP |
| File extension format | `.jsonl.gz` |
| New line delimiter | 켬 (레코드 한 건 = 한 줄) |

- 에러 출력은 `firehose/processed/` 밖에 두어 배치가 읽지 않게 한다.

## 4. 수집 워커 (S3 → Swift)

- S3 `ObjectCreated` 이벤트(SQS)를 받아 같은 키로 Swift에 복사한다. 메시지 형식은 S3 이벤트 알림 그대로다.
- 이벤트의 키는 URL 인코딩되어 있으므로 디코딩해서 쓴다.
- 같은 키를 여러 번 복사해도 결과가 같아야 한다(덮어쓰기). reconcileJob이 재큐잉하면 같은 키가 다시 온다.

## 5. 레코드 형식 (JSONL 한 줄)

```json
{"vehicleId":"vehicle-001","ts":1793575800100,"ty":4,"schemaVersion":1,"idempotencyKey":"…","pld":{…}}
```

| 필드 | 설명 |
| --- | --- |
| `vehicleId` | 차량 ID |
| `ts` | Lambda가 받은 시각 (epoch ms, UTC) |
| `ty` | 3 = trip(운행 종료 후 1회), 4 = microtrip(운행 중 주기 전송) |
| `schemaVersion` | 지금은 1만 받는다 |
| `idempotencyKey` | Lambda가 만드는 레코드 식별자. 같은 키는 한 번만 적재한다 |
| `pld` | ty별 본문. 필드 목록은 단말기 메시지 규격(Trip / OBD Microtrip)을 따른다 |

## 6. 적재 규칙 (ingestJob)

### 실행

- 실행: `--spring.batch.job.name=ingestJob --ubi.batch.ingest.target-date=yyyy-MM-dd` (KST, 비우면 어제)
- 파라미터: `targetDate`, `run`. Job이 붙인다(8장의 `run` 규칙과 같다). 명령줄 `key=value` 파라미터는 Spring Batch가 버린다.
- `firehose/processed/year={yyyy}/month={MM}/day={dd}/`(targetDate) 아래 `.gz` 파일을 키 순서로 읽는다.
- 실패한 날짜를 같은 날짜로 다시 띄우면 멈춘 곳부터 이어서 처리한다.
- 실행 중에 프로세스가 죽어 STARTED로 남은 실행도 같다. 다시 띄우면 Job을 시작하기 전에 남은 실행을 FAILED로 정리하고, 마지막으로 커밋된 chunk 다음부터 이어서 처리한다.
- 이미 COMPLETED된 날짜를 다시 띄우면 `run`이 올라가 처음부터 다시 적재한다.
- 다시 적재해도 결과가 같다. 이미 넣은 레코드는 `idempotencyKey`로 걸러진다.

### 줄 해석

- 키 필드(`vehicleId`, `idempotencyKey`, `ty`, `schemaVersion`, `pld.tid`, microtrip의 `pld.clt`)가 없거나 형식이 틀리면 그 줄을 버린다.
- 지원하지 않는 `ty`·`schemaVersion`인 줄도 버린다.
- 그 밖의 필드는 형식이 틀리면 그 필드만 null로 둔다.
- 문서상 필수(M)인 필드도 실제로 빠질 수 있어 null을 허용한다.
- 숫자 필드는 JSON 숫자와 숫자 문자열을 모두 받는다. 값은 원본 Int 그대로 두고 단위·스케일은 바꾸지 않는다.
- 예외로 측정값(microtrip의 `sp`, trip의 `dis`·`hsts`·`mesp`·`dtvt`)은 Lambda가 소수(`42.392873068822745`)로 보낸다. 반올림해 정수로 저장한다. 점수 계산은 임계값 비교라 소수점 아래를 쓰지 않는다.
- `tid`는 int 범위를 넘는 값(`30836460003626`)이 와서 BIGINT로 저장한다.
- `em`은 이벤트 비트마스크다. Lambda는 JSON 숫자(10진)로 보낸다(`128` = 과속). 문자열로 오면 16진으로 읽는다(`"28"` = 0x28 = 급유턴 + 급가속). 비트 정의(bit7 = 과속 포함)는 [score-spec.md](score-spec.md) 2장을 따른다.
- trip(ty=3)은 Lambda가 보내는 요약 필드 `stt`, `edt`, `dis`(운행 누적 주행거리, m), `hsts`, `mesp`, `dtvt`만 읽어 저장한다.
- microtrip은 점수 계산에 쓰는 `clt`, `sp`, `em`만 읽어 저장한다. 나머지 필드(`lat`, `lon`, `xyz`, `vv` 등)는 Swift 원본에만 남는다. 다시 필요해지면 컬럼을 추가하고 Swift에서 다시 적재한다.
- `usm`(휴대폰 번호)은 개인정보라 저장하지 않는다.
- gz가 깨진 파일은 Job을 실패시킨다. 원인을 확인한 뒤 다시 실행한다.

### trip 정제

- trip 키는 `(vehicleId, tid)`다.
- microtrip이 먼저 오면 trip을 `IN_PROGRESS`로 만든다. 그리고 `clt`의 최소값·최대값을 `first_collected_at`, `last_collected_at`에 반영한다.
- ty=3이 오면 trip을 `COMPLETED`로 바꾸고 요약값을 채운다.
- 새 microtrip이나 ty=3을 받은 trip에는 그 chunk의 적재 시각을 `last_ingested_at`에 남긴다. scoreJob은 이 시각부터 settle-delay를 기다린다(score-spec.md 8장). 이미 저장된 microtrip만 다시 오면 바꾸지 않는다.
- 두 메시지는 서로의 컬럼을 건드리지 않는다. status는 `IN_PROGRESS` → `COMPLETED`로만 바뀐다. 그래서 순서와 상관없이 결과가 같다.
- 자정을 넘긴 trip은 이틀치 Job에 나뉘어 들어와도 같은 행으로 합쳐진다.
- TODO: ty=3이 오지 않는 trip을 시간 초과로 닫는 정책.

## 7. 테이블

컬럼 상세는 엔티티(`domain/trip/entity`)와 `src/main/resources/db/trip-schema-postgresql.sql`을 기준으로 한다. 시각은 UTC `TIMESTAMP(3)`이다.

| 표 | 키 | 내용 |
| --- | --- | --- |
| `trip` | `(vehicle_id, tid)` 유니크 | 상태, ty=3 요약값(시작·종료 시각, 주행거리, 최고·평균 속도, 주행 시간), microtrip 수집 시각 범위, 마지막 적재 시각 |
| `trip_microtrip` | `(collected_at, idempotency_key)` 유니크. 키가 clt를 포함한 해시라 키 단독 유니크와 같고, 수집 시각으로 시작해 적재가 인덱스의 그날 구간만 건드린다 | microtrip 한 건의 수집 시각(`clt`), 속도(`sp`), 이벤트 비트(`em`). 인덱스 `(trip_id, collected_at)` |
| `outbox` | `(aggregate_type, aggregate_id, event_type)` 유니크 | 업무 데이터와 같은 트랜잭션에서 남기는 발행 대기 이벤트. 인덱스 `(status, id)`. 상세는 아래 |

scoreJob이 만드는 테이블(`trip_score_metric`, `driving_event` 등)은 score-spec.md 10장에 있다. DangUBI_Sync만 읽고 쓰는 `app_user`, `vehicle_public_id`, `vehicle_link`, `user_event_inbox`도 같은 schema 파일에 DDL만 둔다(score-spec.md 10장).

### outbox

이 저장소와 DangUBI_Sync가 같이 쓰는 이벤트 테이블이다. 이 저장소는 업무 데이터와 같은 chunk 트랜잭션에서 `PENDING` 행을 남기고, Sync가 `PENDING` 행을 `id` 순서로 읽어 발행한 뒤 상태를 바꾼다.

| 컬럼 | 내용 |
| --- | --- |
| `status` | `PENDING`(발행 대기, 재시도 대기 포함), `PUBLISHED`(발행 완료), `SKIPPED`(Sync가 처리할 필요 없어 넘김), `FAILED`(재시도를 다 써도 실패). `SKIPPED`·`FAILED`는 Sync만 기록한다 |
| `attempt_count` | Sync의 발행 시도 횟수. 이 저장소는 0으로 남긴다 |
| `next_attempt_at` | Sync가 다음에 시도할 시각. 첫 시도 전에는 NULL |
| `last_error` | Sync의 마지막 실패 이유 (최대 512자) |

| aggregate_type / event_type | 기록하는 쪽 | 내용 |
| --- | --- | --- |
| `TRIP` / `TRIP_EVENTS_RECORDED` | scoreJob | trip 하나의 개별 운전 이벤트를 `driving_event`에 남겼다 (score-spec.md 4·8장) |
| `VEHICLE_SCORE_REPORT` / `VEHICLE_SCORE_REPORTED` | scoreJob | 차량 하루 리포트를 남겼다 (score-spec.md 7장) |
| `VEHICLE_LINK` / `VEHICLE_LINKED` | DangUBI_Sync | 사용자와 차량을 연결했다 |
| `TRIP` / `TRIP_STARTED`, `TRIP_COMPLETED` | 없음 (기록 중단) | 예전 ingestJob이 남긴 행. 새로 기록하지 않는다. Sync는 `SKIPPED`로 넘긴다 |

- ingestJob은 outbox를 남기지 않는다. 고객 조회 모델에 필요한 이벤트는 scoreJob이 남긴다.
- 운영 DB에 이미 있는 outbox에는 `ALTER TABLE outbox ADD COLUMN IF NOT EXISTS`로 재시도 컬럼을 더한다. 기존 행은 `attempt_count=0`, 나머지 NULL이 된다. `status`는 `VARCHAR`라 새 상태값에 DDL이 필요 없다.

"어디까지 읽었나"는 Spring Batch 실행 기록(`targetDate`별 JobInstance)으로 관리한다. 파일별 처리 기록 표는 두지 않는다.

## 8. 하루 실행 순서 (KST)

매일 **KST 03:00**에 `dailyJob` 하나를 실행한다. 파라미터 없이 띄우면 `targetDate` = 어제(KST) = D다.
예를 들어 KST 12-01 03:00 실행은 11-30을 처리한다. D가 끝난 지 3시간 뒤라 Firehose 버퍼와 Swift 복사가 끝나 있다. 늦게 복사된 파일은 1–2단계가 재큐잉하고 기다린다.

| 순서 | Step | 내용 |
| --- | --- | --- |
| 1 | `reconcileStep` | S3와 Swift의 D일 목록을 비교해 Swift에 없는 파일을 재큐잉한다 |
| 2 | `dailyRequeueWaitStep` | S3와 Swift를 다시 비교해, Swift에 없는 파일이 없어질 때까지 기다린다. `requeue-wait-timeout`(30분)이 지나면 있는 파일로 진행한다. 기다릴 키를 Job 실행 기록에 넘기지 않고 목록을 직접 비교해, 누락이 많은 날에도 메타 테이블에 큰 값을 쓰지 않는다 |
| 3 | `ingestFileStep` | D일 Swift 파일을 PostgreSQL에 적재한다 |
| 4 | `microtripCheckStep` | 검사 결과가 없거나 검사 뒤 새로 적재된 `COMPLETED` trip의 microtrip이 2초 간격으로 빠짐없이 들어왔는지 검사한다 (microtrip-check-spec.md) |
| 5 | `scoreMetricStep` → `scoreReportStep` | 적재 후 24시간이 지났거나 4에서 VERIFIED를 받은 trip의 점수 지표와 차량 리포트·outbox 이벤트를 남긴다 (score-spec.md 8장) |
| 6 | `microtripPurgeStep` | 점수를 매긴 지 7일이 지난 trip의 microtrip을 지운다 (microtrip-purge-spec.md) |

- 실행 단위(JobInstance)는 `targetDate`와 `run`(같은 날짜의 몇 번째 실행인지)으로 정한다. `run`은 Job이 붙이고, 그 날짜의 마지막 실행 상태로 정한다.
  - 처음 도는 날짜는 `run=1`이다.
  - 마지막 실행이 실패·중단이면 같은 `run`으로 띄워 실패한 Step부터 이어서 처리한다. 프로세스가 죽어 STARTED로 남은 실행도 먼저 FAILED로 정리한 뒤 이어서 처리한다.
  - 마지막 실행이 완료(COMPLETED, ABANDONED)면 `run`을 올려 처음부터 다시 처리한다. 적재는 `idempotencyKey`로, 점수는 아직 지표가 없는 trip만 잡아 중복으로 쌓이지 않는다.
- 3, 5, 6이 실패하면 Job을 멈춘다. 같은 날짜로 다시 띄우면 실패한 Step부터 이어서 처리한다.
- 4가 실패하면 점수를 앞당기지 못할 뿐 24시간 대기 경로는 그대로라, 5를 그대로 진행하고 Job은 FAILED로 끝난다. 실패한 검사 Step은 ABANDONED가 되어 같은 날짜로 다시 띄워도 다시 돌지 않으므로 `microtripCheckJob`을 따로 돌린다.
- 1–2가 실패하면(재큐잉 일부 실패, S3 조회 실패 등) 뒤 Step은 그대로 진행해 Swift에 있는 파일을 적재하고, Job은 FAILED로 끝난다. 종료 코드가 0이 아니라 K8s CronJob 실패 알림으로 알 수 있다. 이때 실패한 Step은 ABANDONED가 되어 같은 날짜로 다시 띄워도 다시 돌지 않으므로, 재큐잉은 `reconcileJob`을 `--ubi.batch.reconcile.target-date=D`로 따로 돌린다.
- 대기 시간 안에 복사되지 않은 파일은 경고 로그에 건수와 앞부분 10개 키가 남는다. 복사된 뒤 `dailyJob`이나 `ingestJob`을 같은 날짜(`--ubi.batch.{daily|ingest}.target-date=D`)로 다시 띄운다. 자동 재검토 Job은 아직 없다.
- 특정 날짜를 돌릴 때는 `--ubi.batch.daily.target-date=2026-11-20`을 주거나 개별 Job(`reconcileJob`, `ingestJob`, `microtripCheckJob`, `scoreJob`, `microtripPurgeJob`)을 쓴다. 개별 Job은 수동 재실행용으로 남겨 둔다.
- dailyJob과 개별 Job을 같은 시각에 함께 돌리지 않는다. 같은 trip을 동시에 처음 만들면 유니크 충돌로 실패한다(IngestFileWriter TODO).

### K8s CronJob (GitOps 레포)

CronJob 매니페스트는 DangUBI_GitOps 레포에 있다. 기존 `reconcileJob`·`ingestJob` CronJob을 내리고 아래 하나로 바꾼다. env·Secret·imagePullSecret은 기존 CronJob과 같게 둔다.

```yaml
apiVersion: batch/v1
kind: CronJob
metadata:
  name: dangubi-daily
spec:
  schedule: "0 3 * * *"
  timeZone: "Asia/Seoul"
  concurrencyPolicy: Forbid        # 전날 실행이 길어져도 겹치지 않게. STARTED로 남은 실행을 자동 정리하는 전제다
  startingDeadlineSeconds: 3600
  jobTemplate:
    spec:
      backoffLimit: 0              # 재시도는 같은 날짜로 수동 실행 (실패한 Step부터 이어서 처리)
      template:
        spec:
          restartPolicy: Never
          containers:
            - name: dangubi-cronjob
              image: dangubi-cronjob   # kustomization.yaml images 항목의 name
              args: ["--spring.batch.job.name=dailyJob"]
```

### UTC → KST 전환 (2026-11, 한 번만)

이전에는 경로 날짜와 `targetDate`가 UTC였다. 운영 기록상 UTC 11-28 폴더까지 처리했다.

1. Firehose의 S3 bucket prefix 시간대를 `Asia/Seoul`로 바꾼다 (3장). 바꾼 시각부터 새 파일은 KST 날짜·시각 폴더에 쌓인다.
2. KST 날짜 기준 dailyJob이 든 이미지를 배포한다. CronJob 스케줄(KST 03:00)은 그대로 둔다.
3. 남은 UTC 폴더를 수동으로 처리한다. CronJob 실행 시각(KST 03:00)과 겹치지 않게 돌린다.
   - `day=11-29`: 자동 실행이 고르지 않는 날짜라 `--spring.batch.job.name=dailyJob --ubi.batch.daily.target-date=2026-11-29`로 한 번 돌린다.
   - 11-29부터 배포 뒤 첫 자동 실행이 고르는 날짜 사이에 처리되지 않은 날짜가 있으면 그 날짜도 같은 방법으로 돌린다.
4. 1번은 2번보다 먼저 한다. 2번이 먼저 나가면 KST 03:00 실행이 아직 UTC로 쓰이는 폴더를 읽어 그 뒤에 들어오는 파일을 놓친다. 그렇게 됐으면 1번을 끝낸 뒤 그 날짜를 다시 띄운다. 완료된 날짜는 `run`이 올라가 다시 처리한다.

전환한 날 폴더 하나에는 전환 전 UTC 시각 폴더(`hour=00` 등)와 전환 후 KST 시각 폴더가 섞인다. 시각 폴더 이름이 겹치지 않고, 레코드마다 한 폴더에만 들어가므로 빠지거나 두 번 들어가는 파일은 없다. 그 시점에 KST 하루와 폴더가 정확히 맞지는 않지만, 점수는 날짜가 아니라 trip 단위로 계산하므로 결과는 같다.

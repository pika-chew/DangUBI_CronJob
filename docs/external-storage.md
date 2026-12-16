# 외부 저장소 연동 (운영, prod 프로필)

reconcileJob과 ingestJob이 쓰는 외부 시스템과 접속 설정. local 프로필은 [local-run.md](local-run.md)를 본다.

| 대상 | 쓰는 Job | 구현체 | 접근 방식 |
| --- | --- | --- | --- |
| AWS S3 원본 버킷 | reconcile | `S3SourceObjectStore` | AWS SDK v2 S3 |
| Swift 컨테이너 | reconcile, ingest | `SwiftClientImpl` | AWS SDK v2 S3 → Swift proxy의 s3api |

S3와 Swift는 같은 키를 쓰고(ingest-spec.md 2장), 목록 조회·내용 열기·쓰기는 `S3CompatibleBucket` 하나로 한다.
reconcile은 Swift에 없는 파일을 S3에서 읽어 같은 키로 Swift에 직접 쓴다. 메모리에 올리지 않고 스트림으로 옮긴다.

## 재시도

S3와 Swift 클라이언트는 요청 하나를 최대 8번 시도한다(`ObjectStorageRetry`). 시도 사이 대기는 1초에서 시작해 두 배씩 늘고 최대 20초라, 합쳐서 최대 약 70초를 버틴다.
SDK 기본값(3번, 수 초 안에 끝남)으로는 2026-12-16 새벽처럼 네트워크가 몇 초 끊긴 동안 재시도가 모두 실패해 Step이 실패했다.
JVM은 DNS 실패를 기본 10초 캐시하지만, 뒤쪽 시도는 캐시가 풀린 뒤에 나가므로 따로 끄지 않아도 된다.

Swift에 쓸 때는 재시도마다 S3에서 내용을 처음부터 다시 연다. 스트림 하나를 넘기면 재시도 때 되감지 못하기 때문이다.

## 환경 변수

설정 파일은 `application-prod.yaml`이다. 비어 있으면 앱이 뜰 때 실패한다.

| 환경 변수 | 설정 키 | 설명 |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | | `prod` |
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` | 예: `jdbc:postgresql://<host>:5432/ubi` |
| `SPRING_DATASOURCE_USERNAME` | `spring.datasource.username` | |
| `SPRING_DATASOURCE_PASSWORD` | `spring.datasource.password` | |
| `S3_SOURCE_BUCKET` | `ubi.s3.bucket` | Firehose가 쓰는 원본 버킷 |
| `AWS_REGION` | `ubi.s3.region` | 원본 버킷 리전. 예: `ap-northeast-2` |
| `AWS_ACCESS_KEY_ID` | (SDK가 직접 읽음) | IAM 사용자 액세스 키 |
| `AWS_SECRET_ACCESS_KEY` | (SDK가 직접 읽음) | IAM 사용자 시크릿 키 |
| `SWIFT_ENDPOINT` | `ubi.swift.endpoint` | Swift proxy의 s3api 주소 |
| `SWIFT_CONTAINER` | `ubi.swift.container` | 수집 파일 컨테이너 |
| `SWIFT_ACCESS_KEY` | `ubi.swift.access-key` | Keystone EC2 credentials access |
| `SWIFT_SECRET_KEY` | `ubi.swift.secret-key` | Keystone EC2 credentials secret |
| `SWIFT_REGION` | `ubi.swift.region` | 서명용 리전. s3api `location` 설정과 맞춘다. 기본 `us-east-1` |

## 인증

- **AWS (S3)**: IAM 사용자의 액세스 키를 Vault → K8s Secret → 환경 변수 `AWS_ACCESS_KEY_ID`·`AWS_SECRET_ACCESS_KEY`로 넣는다.
  키는 설정 파일에 두지 않고 AWS SDK 기본 체인이 환경 변수에서 읽는다.
  필요한 권한: 원본 버킷 `s3:ListBucket`, `s3:GetObject`.
  IRSA 같은 웹 아이덴티티 방식으로 바꾸려면 `software.amazon.awssdk:sts` 의존성을 추가해야 한다(없으면 SDK가 그 단계를 건너뛴다).
- **Swift**: s3api는 S3 서명(SigV4)을 Keystone EC2 credentials로 검증한다. 배치용 사용자·프로젝트로 한 번 만든다.

  ```bash
  openstack ec2 credentials create --project <프로젝트> --user <사용자>
  ```

  reconcile이 빠진 파일을 써 넣으므로 해당 컨테이너 읽기·쓰기 권한을 준다.

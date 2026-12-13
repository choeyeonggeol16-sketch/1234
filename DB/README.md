# RKern 테스트 DB 적용 순서

[da44cfe](https://github.com/choeyeonggeol16-sketch/1234/commit/da44cfe6f11a7cea964b66a5a443243682921c2a) 소스에 기존 게임 DB를 연결할 때 사용한다. **12월 13일 누적본 `34e2d5b`의 이관을 이미 마쳤다면 추가 SQL은 0개다.** 빈 DB를 만드는 설치 파일이나 실제 계정·캐릭터 데이터는 들어 있지 않다.

## 먼저 검사

1. 게임 서버와 DB에 쓰는 작업을 중지한다. 원본을 백업한 뒤 **테스트용 복사본**을 선택한다. 새 연결에서 자동 커밋과 외래키 검사를 켜고 오류 발생 시 실행을 중단하도록 설정한다.
2. [00_check.sql](00_check.sql)만 먼저 한 연결에서 파일 전체를 실행한다. 데이터와 스키마를 변경하지 않는다. 결과의 `selected_db`가 테스트 DB와 같은지 확인한다.
3. 아래 결과에 맞춰 진행한다. 폴더 전체를 한꺼번에 실행하지 않는다.

| 결과 | 할 일 |
|---|---|
| 전부 `READY` | DB 작업을 건너뛴다. |
| `APPLY` | `run_file`에 나온 파일만 표에 적힌 순서로 하나씩 실행한다. 각 파일의 마지막 `migration_status`가 `READY`인지 확인하고 `00_check.sql`을 다시 실행한다. |
| 하나라도 `BLOCKED` 또는 SQL 오류 | 중지한다. `detail`에서 누락된 테이블, 자료형, 충돌, 미정산 입찰 등을 확인한다. 검사에서 차단되면 실행 파일명이 표시되지 않는다. |

최종 검사에서 7행 모두 `READY`일 때 테스트 서버를 시작한다. 이 검사는 아래 이관 항목과 기본 거래 테이블·키를 확인한다. 다른 버전의 전체 DB 호환성이나 서버 기동을 보증하지 않는다.

## 구형 DB에서 필요한 경우만 적용

| 순서 | 파일 | 적용 범위 |
|---|---|---|
| 1 | [legacy/01_table_names.sql](legacy/01_table_names.sql) | 구버전에서 쓰던 진행 데이터 테이블 10종 중 필요한 이름만 변경한다. 구·신 테이블이 함께 있으면 병합하지 않고 중단한다. |
| 2 | [legacy/02_transform_cards.sql](legacy/02_transform_cards.sql) | 구형 카드 93열을 갖춘 DB에서만 새 테이블을 만들고 수량을 대조한다. 원본 열을 유지하고 기존 대상 테이블을 덮어쓰지 않는다. |
| 3 | [migrate_auction_identity.sql](migrate_auction_identity.sql) | 아지트 경매 식별자와 시작가를 추가한다. 미정산 입찰이 있으면 구버전에서 먼저 정산한다. |
| 4 | [migrate_castle_siege_recovery.sql](migrate_castle_siege_recovery.sql) | 기존 공성이 끝난 뒤 공성 상태와 종료 시각 열을 추가한다. |
| 5 | [migrate_companion_training_cycle.sql](migrate_companion_training_cycle.sql) | 펫 훈련 시각과 초기화 기록을 추가한다. |
| 6 | [migrate_post_identity.sql](migrate_post_identity.sql) | 우편의 캐릭터 ID, 인덱스와 외래키를 추가한다. 소유자를 확인하지 못한 편지는 보존하며 `quarantined_count`로 집계한다. |

`legacy/02`는 최초 테스트 이관용이다. 복사 후 새 서버는 `account_transform_card`에만 쓴다. 게임에서 수량이 바뀌면 보존한 구형 열과 달라져 다시 검사할 때 차단될 수 있다. 구형 값으로 재복사하지 않는다. DDL은 일부만 반영될 수 있으므로 실패한 경우 기존 서버로 돌아갈 때는 소스와 DB 백업을 함께 복원한다.

MariaDB 11.8.9의 가상 데이터로 구형 DB 이관, 재실행, 최신 형식 건너뛰기 및 충돌 차단을 검증했다. 실제 게임 DB나 MySQL 서버에서는 실행하지 않았다.

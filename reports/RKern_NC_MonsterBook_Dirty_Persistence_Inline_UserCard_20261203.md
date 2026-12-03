# RKern NC 방식 몬스터 도감 변경분 저장 및 UserCard 경량화 — 무회귀 구현 지시서

- 작성일: 2026-12-03 KST
- 기준: [RKern focus-wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [Open_LU4_L2OFF 복원 소스](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e). 작성 직전 브랜치 HEAD, 일반/주간 보상 receipt 및 CriteriaProgress 코덱 재확인.
- 범위: 몬스터 도감의 DB 저장 비용 및 카드 상주 객체 절감만. 도감 기능/밸런스, 보상, 주간 덱, 게임 사망 처리, 네트워크, CacheD 공통 코어를 재설계하지 않는다.
- 상태: 정적 소스 분석 및 구현 지시서. 생산 코드 변경 및 실제 컴파일/DB/인게임/성능 시험은 아직 수행하지 않았다.
- 최우선 요구: **기존 도감이 작동하지 않거나 진행도·보상·주간 초기화에 버그가 발생하면 절대 적용하지 않는다. 성능보다 동작 등가성과 경제 데이터 안전성을 우선한다. 구현자는 반드시 독립적인 실제 검증을 직접 수행하고 결과를 제출한다.** 하나라도 실패하면 수정 후 재검증하거나 해당 최적화를 제외한다. 무결함 보장을 주장하는 대신 아래 배포 승인 조건을 충족해야 한다.

## 1. 실제 NC 구조

[MonsterBook.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonsterBook.h)의 MonsterBook::UserCard는 다음의 인라인 값 타입을 가진다.

```cpp
bool m_bNeedSendToClient;
bool m_bNeedUpdateToDB;
int m_nLevel;
int m_nKillCount;
```

NC UserMonsterBook::BookData는 400개의 UserCard 배열을 보유하고, 클라이언트 전송 여부와 DB 저장 여부를 구분한다. [MonsterBook.cpp L578](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonsterBook.cpp#L578)에서 변경 플래그를 설정하며, [_PrepareUpdateMonsterBookDB L832](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonsterBook.cpp#L832)는 1~399번 카드의 DB dirty 상태를 검사하여 변경 카드의 ID/단계/처치 횟수를 조립한다. [UpdateMonsterBookToDB L867](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonsterBook.cpp#L867)는 필요할 때 해당 User DBID와 변경 카드 데이터를 CacheD로 전송한다.

가져올 원칙은 (1) 카드 데이터의 인라인 primitive 표현, (2) 클라이언트 dirty와 영속 dirty 분리, (3) 변경분만 영속 처리하는 책임 구조다. NC의 고정 400슬롯, dirty 플래그 선행 제거, 단계 수, 정수 폭 및 패킷을 그대로 복제하지 않는다. RKern은 L1의 기존 3단계 도감, uint64 quantity 및 일반/주간 보상 receipt를 보존해야 한다.

## 2. RKern 실제 확인된 경로

- [UserCard.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserCard.java): 카드별 단계와 presence 플래그를 저장하면서 별도 CriteriaProgress 객체에 ID/long quantity 및 presence를 보유한다.
- [CriteriaProgress.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/MonsterBook/CriteriaProgress.java): uint32 criteria ID, uint64 quantity의 protobuf 서브메시지 코덱이다. DB 외 클라이언트 패킷도 사용하므로 클래스 자체 삭제 여부는 호출 그래프 확인 후 결정한다.
- [UserMonsterBook.java L135~175](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserMonsterBook.java#L135): save()가 전체 progress/achievement의 키 배열 생성 및 정렬, 전량 직렬화와 BLOB byte[] 생성을 수행한다.
- [UserMonsterBook.java L244~309](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserMonsterBook.java#L244): 이미 m_DirtyCriteria/m_DirtyAchievements를 이용한 클라이언트 알림 병합이 있다. 일반 카드 증가 시 클라이언트 dirty를 설정하고 완료 시 m_NeedCompletionSave를 설정한다. 이미 있는 처리기를 중복 도입하지 않는다.
- [UserMonsterBookDB.java L56~105](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserMonsterBookDB.java#L56): 로그아웃 저장은 전체 BLOB snapshot을 만들며, pending reward 시 일반 저장을 보류/거절한다. synchronized(bqs) 내부에서 snapshot 캡처와 기존 CacheD FIFO 제출을 순서대로 처리한다.
- [UserMonsterBookDB.java L202~253](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserMonsterBookDB.java#L202): DB 저장 과정에서 incoming BLOB decode, INSERT, 기존 row lock/read/decode, 주간 버전 및 보상 보존 확인, UPDATE, COMMIT 수행. 새 데이터로 기존 주간 보상 상태를 덮어쓰지 않기 위한 필수 안전 장치가 있으므로 단순히 제거하면 안 된다.
- [UserMonsterBookDB.java L107~182](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserMonsterBookDB.java#L107): 일반 도감 보상은 아이템 지급과 동일 receipt에 완료 단계 및 수령 상태를 영속화한다. 첫 보상 row 생성, DB preimage 검증, 이미 지급 여부 확인, 다른 카드 및 주간 덱 보존을 수행한다. 주간 보상은 덱 version 및 completed 상태를 검증한다.
- [UserMonsterBook.java L312~379](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/monsterbook/UserMonsterBook.java#L312): BeginReward는 reservation만 수행하고 별도 스냅샷을 선행 제출하지 않는다. CompleteReward는 COMMIT 후 owner replay에서 수령 플래그/단계를 갱신한다. resetProgress는 pending reward를 거부하고 두 인덱스를 함께 제거한다.

## 3. 작업 A — UserCard 인라인화 (우선 적용, 저장 스키마 변경 금지)

- 기존 UserCard에 criteriaId(int), quantity(long), achievementLevel(int), 필요한 presence/dirty flags를 직접 저장한다. 기존 UserCard 객체 및 도감 인덱스를 사용하여 카드마다 별도 CriteriaProgress 객체가 상주하지 않도록 한다.
- 기존 DB BLOB protobuf 구조는 완전히 보존한다. UserCard field 1의 uint32 단계, field 2의 중첩 CriteriaProgress 메시지, 내부 field 1 ID와 field 2 uint64 quantity 및 모든 presence 상태를 그대로 인코딩/디코딩한다. absent와 명시적 0의 차이, 기존 데이터의 필드 순서 및 알 수 없는 필드 처리 정책, 중첩 빈 메시지 등을 검증한다.
- quantity를 NC int와 맞추기 위해 좁히지 않는다. 현재 long 및 uint64 직렬화 의미 유지. 기존 단계 0~2 진행, 완료/포화, 수령 후 단계 전환 로직 그대로 유지한다.
- get_progress() 등 기존 CriteriaProgress 반환 API의 모든 사용처를 검색한다. 실제 도메인 hot path를 primitive 조회로 전환하고, 호환용으로 매 호출마다 새 CriteriaProgress를 만들어 객체 생성 비용을 되살리지 않는다. 클라이언트 코덱에서 필요하면 기존 클래스를 그대로 둔다. 외부 API 변경은 모든 호출부를 동시에 검증한다.
- 실제 누적 도감 카드만 저장하는 현재 sparse 구조를 우선 유지. NC 고정 400슬롯 배열을 PC마다 할당하거나 새 wrapper/클래스/락을 추가하지 않는다. 작은 primitive packed representation이나 flat array는 별도 실측으로 우수할 때만 검토한다.
- 생산 수정은 UserCard, UserMonsterBook 및 필요한 도감 직접 호출부/코덱으로 제한한다. 기존 클래스 이름을 유지한다.

## 4. 작업 B — 클라이언트 dirty와 DB dirty 분리 및 저장 비용 절감

### B1. 안전한 BLOB 호환 경로 (우선 검증)

- 기존 tb_mbook_characterinfo 및 BLOB 포맷을 유지한다. 저장이 필요한 변경인지 별도 DB dirty/revision으로 관리하고, 실제 변경이 없는 저장/재직렬화/UPSERT는 안전성이 입증되는 경우에만 생략한다.
- 클라이언트 dirty 제거 또는 패킷 송신 성공과 DB dirty의 수명은 무관해야 한다. 일반 kill 증가(완료 전에도 포함), 완료, 단계 상승, 일반 보상, 주간 진행/덱 변경/수령, GM 수정/reset, 최초 row 필요 상태, 로그인 복구/리로드 등 모든 영속 변경 경로를 전수 조사한다. 기존에 로그아웃까지 저장을 미루던 일반 kill을 매 킬 SQL로 바꾸지 않는다.
- 기존 저장 시점/완료 보존/로그아웃 의미 및 실패 시 재시도를 유지. 기존 Queue/CacheD ordered retry가 immutable 캡처를 확실히 소유한다면 해당 admission 계약을 활용할 수 있다. durable 책임이 없는 일반 admission이나 패킷 전송 성공만으로 dirty를 지우지 않는다. 새 revision의 변경이 이전 작업 완료에 의해 지워지지 않도록 한다.
- 동일 소유자/세션/generation과 DB FIFO를 유지. pending reward 보류, 첫 row INSERT, lockSnapshot, 주간 version 및 preserveWeeklyClaims를 유지한다. 기존 저장 이미지의 뒤늦은 쓰기로 지급 완료 상태를 되돌리지 않는다.
- 이미 있는 snapshot/retry 순서 보장을 깨뜨리지 않는 범위에서 변경분 캡처, 동일 이미지 생략, 임시 객체/키 정렬 비용 절감을 먼저 적용한다. BLOB 저장 자체가 여전히 전체 UPDATE라면 NC처럼 카드별 SQL 저장이 완료되었다고 보고하지 않는다.
- resetProgress/GM 초기화는 단순 증가 delta와 다르다. 삭제/tombstone 및 세대 구분을 필요시 명시한다. 단순 max(quantity) 병합은 정상 단계 변화와 초기화를 복구할 수 없으므로 금지한다.

### B2. 카드별 저장 전환은 별도 후보 — 무조건 도입 금지

NC처럼 진짜 dirty card만 DB에 저장하는 방식은 현재 단일 BLOB 스키마와 다르다. DB row lock 내 변경분 patch/merge 또는 별도 카드별 정규화 저장의 비용, 이관, 일관성, 복구를 독립 비교한다. 사용자가 승인한 이번 범위에서는 우선 기존 BLOB 스키마를 보존하며, 신규 테이블/대규모 migration은 필요성과 호환성 검증 및 별도 승인 없이 수행하지 않는다.

카드별 병합을 도입하려면 기존 일반/주간 receipt가 읽는 동일 authoritative 상태를 유지하고, 독립된 이중 원본이나 BLOB/카드 테이블 비원자 이중 쓰기를 만들지 않는다. 일반 카드·업적·주간 덱의 상호 관계, reset, 구버전 로그인, 백업 복구, 롤백 및 혼용 기간을 검증해야 한다. 이득이 없거나 위험이 있으면 B1까지만 적용한다.

## 5. 반드시 보존할 기능 및 실행 순서

- 몬스터 사망/파티 기여/모든 기존 처치 기록 경로와 몬스터별 criteria 매핑, 단계별 목표 처치수, 포화 후 증가 중단, 완료 표시.
- 일반 도감 단계별 보상 및 보상 수령 플래그/시간, 기존 EXP·아이템·재화·능력치 보상, 중복 보상 제한.
- 주간 덱 생성/진행/완료/수령/버전/교체/초기화. 기존 주간 보상과 일반 도감 데이터가 서로 덮어쓰지 않도록 유지.
- 기존 GM 도감 수정/초기화, 일반 및 주간 UI, 최초 접속/재접속, 전체 배치 및 변경 알림 패킷.
- 변경 progress 알림이 achievement 완료 알림보다 먼저 전송되는 기존 순서. 클라이언트 backpressure/전송 실패 시 dirty 보존.
- 기존 CacheD receipt reservation→SQL 검증 및 보상 원자 COMMIT→owner replay 순서. 별도의 DB job을 reward 예약 전에 추가해 receipt admission을 막지 않는다.
- 일반 snapshot과 보상 트랜잭션을 섞어 저장하지 않는다. 아이템 지급과 수령 플래그를 별개 트랜잭션으로 분리하지 않는다. 기존 lock order, 세션 소유권, pending reward 및 stale generation 방어 유지.
- 새 워커·스레드·큐·전역 락 금지. 기존 User timer, CIO, CacheD만 사용.

## 6. 구현자 필수 독립 검증 — 테스트를 작성만 하지 말고 실제 실행

### 6.1 기준 확보 및 기존 데이터 호환

1. 실제 최신 누적 SRC/커밋/ZIP SHA256을 확보하고 기존 도감 관련 변경 및 테스트를 조사한다. 이전 보고서의 도감 리팩토링을 되돌리지 않는다.
2. 기존 생산 코드에서 정상 테스트 fixture를 생성하고 실제 기존 DB BLOB 표본(민감정보 제외)을 확보한다. 구 BLOB→신 코드 로딩→재저장, 신 BLOB→구 코드 로딩을 비교한다. 저장 형식의 바이트 등가 또는 기존 파서와 완전한 의미 등가를 검증하며 실제로 요구되는 바이트 호환은 보존한다.
3. 빈 도감, ID/quantity/level presence, 중첩 메시지 0/누락/빈 값, 최대 유효 ID와 long 범위, 중복 및 알 수 없는 필드 등 현재 파서 정책을 테스트한다. malformed/손상 데이터를 조용히 초기화하거나 저장하여 기존 기록을 잃지 않는다.

### 6.2 게임 기능 및 패킷 검증

4. 단독·파티·보스·기존 펫/서먼/기타 처치 인정 경로, 동일 몬스터 다중 criteria, 조건 불충족, 포화, 각 단계 직전/정확히 달성/이후를 원본과 비교한다.
5. 일반 3단계 보상의 완료 및 수령, 중복 클릭, 미완료 보상 요청, 인벤토리 부족/지급 실패, 모든 기존 보상 종류의 결과를 실제 생산 메서드와 실제 클라이언트로 검증한다.
6. 주간 덱 생성·진행·완료·수령·주간 전환, 일반 도감과 주간 덱 동시 변경, GM 수정/reset 및 로그아웃/재접속/재시작을 확인한다.
7. 최초 전체 도감 패킷, 일반 진행/완료 변경 알림, 일반·주간 보상 응답 및 UI 갱신의 기존/신규 wire bytes와 순서 비교. UI 열기/닫기/다시 열기, 전송 실패 및 backlog 복구. 실제 클라이언트로 도감 창을 열고 진행 및 보상을 확인한다.

### 6.3 DB 및 동시성 검증 (실제 MySQL 필수)

8. 신규 캐릭터 첫 row 및 첫 일반 보상, 기존 row의 일반/주간 보상, 복수 카드 동시 변경, 정상 저장, 깨끗한 상태 저장 생략, 재접속/종료 flush를 실제 SQL로 확인한다.
9. 일반 save와 일반/주간 reward 경합, 보상 COMMIT 직전/직후/owner replay 전후 사냥, pending reward 중 logout, reset 및 rollover 동시 실행, DB 작업 순서 역전 시도, 동일 캐릭터 세션 교체 및 stale callback을 재현한다.
10. SQL 실패/rollback, 제출 거부, DB 재접속/재시도, ACK 유실/중복 처리, COMMIT 후 process crash 및 재시작을 시험한다. 보상 중복/소실, 단계 회귀, 진행도 유실, 이미 지급된 주간 덱 재활성화, 오래된 save로 reset 덮어쓰기 등이 하나라도 발생하면 불합격.
11. 변경이 없는 경우 DB 작업 감소, 새 변경이 도중에 발생했을 때 dirty 보존, 일반 progress가 재접속 후 유지되는지, DB snapshot/receipt가 서로를 막아 보상 기능이 정지하지 않는지 확인한다. 모의 테스트만으로 실제 MySQL 검증 완료 처리하지 않는다.

### 6.4 성능 및 배포 승인

12. Java 21 전체 의존성 컴파일, 기존 회귀(도감/receipt/CacheD/로그인/패킷) 및 신규 실제 생산 코드 회귀를 반드시 실행한다. 단순 구문 검사나 stub만으로 완료 처리하지 않는다.
13. A(기존), B(UserCard 인라인), C(안전한 dirty 저장), 필요 시 D(별도 승인된 카드별 저장)를 동일 조건으로 독립 A/B 측정한다. 0/1/다수 활성 카드, 완료 전 사냥, 집중 완료/보상, 주간 전환 및 5,000 PC/50,000 NPC 합성 부하. JFR allocation/op, 카드별 retained heap, 직렬화 CPU, 저장 BLOB 바이트, SQL 횟수/DB CPU/CacheD backlog, p99 및 lock contention 측정. 실제 운영 부하라고 주장하지 않는다.
14. 실행 명령, JDK/DB 버전, fixture/seed, 반복/워밍업, raw 결과 및 실패 사례 제출. 테스트 기대값을 임의로 바꾸거나 실패 테스트를 삭제하지 않는다. 성능 개선이 없거나 기존 동작과 차이가 있으면 해당 후보를 제외한다.
15. **최종 적용 게이트:** 실제 컴파일/회귀/DB 장애/인게임 도감 동작 검증에서 실패가 없어야 한다. 실제 클라이언트/DB 환경이 없다면 미검증 상태로 보고하고 운영 배포 완료로 간주하지 않는다. 구현은 독립 단계별로 적용하여 문제 시 해당 단계만 롤백할 수 있게 하고 기존 도감 데이터와 이전 사용자 수정을 보존한다.

## 결론

먼저 UserCard의 CriteriaProgress 상주 객체를 제거하되 BLOB/패킷을 유지한다. 다음으로 기존 DB 저장 책임 및 dirty 수명을 확인하여 안전하게 불필요한 저장만 줄인다. 실제 카드별 저장 전환은 기존 데이터 호환 및 receipt 무결성을 입증한 별도 작업으로 취급한다. **도감이 정상 작동하는 것이 절대적인 적용 조건이다.**

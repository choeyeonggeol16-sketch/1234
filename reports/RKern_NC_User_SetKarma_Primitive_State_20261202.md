# RKern / NC User::SetKarma — 카르마 상주 객체 제거

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인).
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e.
- 목표: PC마다 상주하는 L1Karma 객체를 제거하고 NC처럼 캐릭터 내부 primitive 필드로 관리한다. 우호도 공식, CacheD 저장 및 receipt 원자성은 유지한다.
- 범위: 리니지1 우호도 저장·조회·변경 및 해당 참조부. 핑크네임/PK 정책, 영구 스텟 계산, 네트워크, DB 스키마 변경 금지.
- 상태: 구현 및 검증 지시 보고서. 이번 커밋은 production 수정이 아니다.

## 1. NC 실제 구현

- [SharedFactory.h 496~502](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/SharedFactory.h#L496-L502): 캐릭터 공유 데이터에 std::int32_t m_nKarma를 직접 보관한다.
- [User.cpp 3599~3620](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L3599-L3620): User::SetKarma가 m_data->m_nKarma를 직접 갱신하고 관련 변경 bit 및 후속 처리를 수행한다.
- [User.cpp 16550~16666](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L16550-L16666): IncreaseKarmaByKillingChao, DecreaseKarma 등의 호출에서 기존 User lock을 사용하고 ChangeKarmaByDelta를 호출한다. ChangeKarmaByDelta의 실제 정의는 이번 조사에서 확인하지 못했으므로 내부 구현까지 동일하다고 주장하지 않는다.
- 가져올 것은 캐릭터의 직접 정수 필드와 상태 변경 역할이다. L2 Karma(평판/PK 관련)와 L1 우호도 규칙은 다르므로 NC의 수치, 핑크네임 연동, PK 벌점, 장비 해제, 패킷 및 범위를 이식하지 않는다.

## 2. 최신 RKern 실제 구현

- [L1PcInstance.java 789~790](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L789-L790): private final L1Karma _karma = new L1Karma(); 및 characterReceiptRevision.
- [L1Karma.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Karma.java): 개별 인스턴스에 volatile int _karma만 저장한다. KARMA_POINT 배열과 IntRange는 static 공유 데이터다. get/set/add/getLevel/getPercent가 해당 값에 대한 연산을 수행한다.
- [L1PcInstance.java 4318~4362](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L4318-L4362): getKarma/setKarma/addKarma와 captureKarmaForSave, applyKarmaReceipt, publishPermanentStatRevision 등이 존재한다. _karma monitor는 카르마 변경뿐 아니라 characterReceiptRevision과 일관된 저장 snapshot 및 CacheD revision 게시 순서를 보호한다.
- [L1PcInstance.java 5575~5624](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L5575-L5624): publishStatInvestment는 기존 lockUserState() 안에서 영구 스텟을 적용하고 publishPermanentStatRevision을 호출한다. 따라서 _karma monitor를 단순 삭제하거나 다른 lock으로 임의 대체할 수 없다.
- [CacheD.java 1875~1920](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/storage/CacheD.java#L1875-L1920): publishCharacterReceiptRevision은 sessionEpoch와 revision 순서를 확인하며, 캐릭터 저장 snapshot의 revision 검증 경로가 존재한다.
- PC 5,000개가 생성되어 있으면 L1Karma 상주 인스턴스 5,000개가 존재한다. 인스턴스 제거의 실제 heap 절감량은 객체 정렬 및 PC 레이아웃을 포함해 실측한다.

## 3. 구현 지시 — NC 명칭 및 최소 상태

1. 기존 L1PcInstance(User 역할)에 volatile int m_nKarma 등 직접 primitive 상태를 둔다. GetKarma(), SetKarma(), ChangeKarmaByDelta() 등 NC 역할에 맞는 명칭을 적용한다. GetKarmaLevel(), GetKarmaPercent(), ClampKarma 등 L1 고유 계산은 적절한 static/instance 메서드로 통합한다. 계산만 수행하는 중복 클래스나 PC별 wrapper를 새로 만들지 않는다.
2. 기존 상한/하한 ±15,500,000, 단계 기준 10,000/20,000/100,000/500,000/1,500,000/3,000,000/5,000,000/10,000,000/15,500,000, ±8단계, 부호와 정수 나눗셈/반올림을 정확히 보존한다. getPercent의 계산은 동일한 karma 읽기에서 level과 percent를 구하도록 하여 동시 변경에 따른 불일치를 막는 방안을 검증한다. 기존 add의 int overflow 의미를 무단 변경하지 않는다. 오류 개선이 필요하면 원본 재현과 변경 근거를 별도로 보고한다.
3. _karma monitor가 보호하는 카르마 및 characterReceiptRevision의 atomic snapshot, mutation, receipt 적용, 영구 스텟 revision 증가 및 CacheD publication 순서를 보존한다. getKarma의 현재 volatile 가시성도 유지한다.
4. 기존 User 소유 락(CYieldLock/userStateLock) 재사용 또는 기존 소유 실행 구조에서 primitive packed state/CAS 후보를 비교한다. 단순 volatile read-modify-write, revision 분리 갱신, 무검증 synchronized(this), 신규 전용 lock 객체 생성은 금지한다. 기존 lock의 재진입 가능성, lockUserState 보유 호출, _karma→CacheD lock 순서와 반대 방향 경로, 저장 snapshot 호출 위치를 전체 확인한다. 현재 publishStatInvestment는 userStateLock 보유 상태에서 revision 게시를 호출하므로 비재진입 락 재획득을 발생시키면 안 된다.
5. primitive packed state를 고려하더라도 기존 revision의 wrap 비교, sessionEpoch, CacheD admission 및 revision 게시 순서, 실패/재시도 경계를 보존해야 한다. CAS만 적용하면 CacheD의 오래된 snapshot 저장까지 자동으로 안전해진다고 판단하지 않는다. 확실하게 검증된 기존 락/serializer 재사용 방식만 채택한다. 안전한 대체가 확인되지 않으면 monitor 제거를 강제하지 않고 blocker로 보고한다.
6. captureKarmaForSave(), applyKarmaReceipt(), publishPermanentStatRevision(), 캐릭터 저장 snapshot 생성, 로그인 DB restore, NPC 우호도 지급/차감 및 아이템 교환/제작 receipt 등 전체 참조를 최신 SRC에서 전수 조사한다. L1Karma.clamp 등 static 호출도 빠짐없이 변경한다. 실제 필드/메서드 override와 부모 클래스 계약, script 및 persistence 호출을 확인한다.
7. 원래 카르마 변화가 즉시 반영되는 타이밍, 패킷/보상/퀘스트 조건 및 CacheD 트랜잭션의 기존 동작은 유지한다. 별도 timer/worker/queue/lock/class를 도입하지 않는다. 모든 인스턴스 사용과 static 호출이 정리되면 L1Karma.java를 제거한다. 다른 기능이 사용하는 IntRange 및 공통 락은 건드리지 않는다.

## 4. 작업자가 수정 후 직접 검증

- 실제 최신 전체 SRC를 내려받아 L1Karma, _karma, get/set/addKarma, getKarmaLevel/getKarmaPercent, clamp, captureKarmaForSave, applyKarmaReceipt, publishPermanentStatRevision 및 characterReceiptRevision 전수 검색. Java 21 전체 의존성 타입 컴파일.
- 원본·개선 생산 메서드 직접 실행. 0, ±1, 각 단계 경계 전후, ±15,500,000, 최대/최소 int 입력, 큰 양수/음수 delta, 부호 전환 및 연속 변화에 대한 값/단계/퍼센트를 비교한다. 실제 허용 범위 전체를 순회하는 등가성 테스트를 수행할 수 있으면 적용한다.
- 단일 PC에 대한 동시 add/set/read, receipt 적용과 일반 사냥 보상, getLevel/getPercent 조회 경쟁, 캡처 snapshot과 영구 스텟 투자 revision 증가, 서로 다른 session의 저장 경합을 검증한다.
- CacheD의 실제 receipt/character save 경로, 오래된 revision snapshot, 실패·재시도, ACK loss/replay, 동시 저장, 로그아웃/재접속/서버 재시작. 카르마 유실·중복·오래된 값 덮어쓰기, 스텟 revision 유실, 교착 및 lock 재진입 오류가 없어야 한다.
- 기존 리니지1 우호도 지급 NPC/몬스터, 카르마별 제한·상점/교환/퀘스트 및 UI 표시를 실제 확인한다. 전체 호출부와 가능한 회귀 테스트를 직접 실행하고 MySQL/인게임 환경이 없으면 미검증 항목을 명시한다.
- 동일 JDK21 환경 원본/개선 A/B 최소 5회. PC 1/100/1024/5000, 객체 수, JOL/heap dump retained memory, 카르마 변경 CPU/op 및 snapshot 경합, p99 및 GC 비교. 5000개 객체 제거가 전체 서버 성능의 대폭 개선을 보장하지 않으며 실제 측정으로 평가한다.
- 기존 동작 및 CacheD 안전성이 검증된 최소 비용 경로만 기본 구성으로 채택한다. 실제 변경 파일, 적용 commit, 실행 명령/테스트 결과, 실측 및 미검증 범위를 제출한다. 검증 계획만 작성하고 검증 완료로 보고하지 않는다.

이번 커밋은 보고서 등록만 완료한다. 최신 전체 SRC의 참조부 전수 검사, production 수정, 전체 타입 컴파일, 실제 MySQL/인게임 및 성능 검증은 아직 실시하지 않았다.

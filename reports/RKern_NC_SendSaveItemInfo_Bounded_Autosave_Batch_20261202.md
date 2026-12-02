# RKern / NC CDB::SendSaveItemInfo — CacheD 인벤토리 자동 저장 일괄 등록

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e
- 목표: 변경 아이템만 저장하는 현행 정책을 유지하면서 CacheD 공통 lock의 반복 진입과 저장 요청 등록 비용을 줄인다. 5,000 동접 단일 서버의 저장 지연 및 게임 로직 경합 개선.
- 범위: 주기적 인벤토리 자동 저장 admission/capture 경로. 기존 개별 즉시 저장, 거래·창고·receipt, 삭제·생성, 로그아웃 flush, SQL 실행과 영속성 정책은 기존 의미를 유지한다.
- 이번 커밋은 구현/검증 지시 보고서이며 실제 production 수정 및 테스트를 완료한 것은 아니다.

## 1. 실제 소스 대조

### NC

[DB.cpp 645~750 — CDB::SendSaveItemInfo](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L645-L750)

- CPacketHelperEx<20480> itemPacket을 준비한다.
- 활성 User인지 검사한 후 inventory read guard 아래 GetFirst()/Next()로 순회하며 CItemFactory 조회 및 CItemAssemblerSendToCacheD::AssembleItemInfo로 저장 데이터를 모은다.
- read guard 해제 후 CacheD로 저장 요청을 전달하는 구조다. 원본의 순회 상한과 전체 아이템 스냅샷 정책을 RKern에 그대로 이식할 필요는 없다.
- [User.cpp 906~929](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L906-L929)에서 주기적으로 db.SendSaveItemInfo(this)를 호출한다.

NC에서 가져올 것은 여러 아이템의 저장 요청을 묶어서 전달하는 역할이다. NC의 버퍼 크기, 전체 인벤토리 순회, 락 구현, DB 프로토콜을 복제하지 않는다. 아래 bounded admission은 RKern의 CacheD와 receipt 구조에 맞춘 적용 설계다.

### RKern

- [L1PcInstance.java 3599~3617](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3599-L3617): saveInventoryIfReady()가 autosaveCandidates()를 순회하면서 saveDirtyItemIfReady()를 아이템별로 호출한다. 일시적인 거부는 다음 저장 시 재시도하고 RuntimeException은 첫 실패를 기록한 후 나머지 후보도 처리한다.
- [CItemList.java 50~105](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/CItemList.java#L50-L105): PersistenceCandidates는 이미 primitive ID 기반 dirty 후보 인덱스와 revision을 보유한다. dirtyPersistenceCandidates()는 후보 배열을 반환하고, hasMissedPersistenceChange()는 revision과 실제 아이템 소유 관계를 검증해 clean 후보만 제거하거나 누락을 복구한다.
- [CUserInventory.java 715~735](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L715-L735): dirty 후보 스냅샷, recording columns 검사, AUDIT_PERSISTENCE 전체 확인, inventory membership 검사 및 ALL_ITEM_SAVE_COLUMNS 기반 제출. full dirty image는 먼저 제출된 SQL이 in-flight일 때 값이 이전 상태로 돌아오는 reversion을 보존하는 데 필요하다.
- [CacheD.java 2081~2115](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/storage/CacheD.java#L2081-L2115): saveItemIfReady()는 아이템마다 공통 synchronized(lock)에 들어가 owner, 삭제, 활성 CUser, sessionEpoch, pendingOwnerReplay, persistence fence를 검사하고 captureItemSave() 실행.
- captureItemSave()는 CItem.mergeQueued()로 기존 저장을 병합하고, 필요 시 ItemSnapshot.capture/CItem 등록, pending owner index, ready resource reindex, enqueueNext(COALESCE_NANOS), signalReadyChange를 수행한다.
- [CIOThreadCallback.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java): UserTimerTask.saveOnWorker()는 기존 CCharacterSaveService에서 autosave를 수행하며 세션별 savePending, autoSaveLifecycleLock, deadline jitter 및 retry를 이미 관리한다.

따라서 변경 아이템 추적/병합/비동기 worker는 이미 구현되어 있다. 개선 목표는 DB 쿼리 자체가 아니라 **주기 저장 후보의 공통 CacheD lock 진입 및 반복 admission 비용 감소**다.

## 2. 구현 지시 및 NC 명칭

1. 기존 L1PcInstance.saveInventoryIfReady() → CUserInventory → CacheD 경로에서 자동 저장 전용 일괄 등록을 구현한다. 명칭은 NC 역할에 맞춰 SendSaveItemInfo 또는 기존 saveItemIfReady 계열의 일괄 API로 정리한다. 기존 CDB, CacheD, CItem, CUserInventory를 재사용하고 중복 관리자/신규 스레드/큐/락을 만들지 않는다. 사용자가 직접 추가 JVM 옵션을 바꾸게 하지 않는다.
2. 기존 dirtyPersistenceCandidates 스냅샷을 기반으로 실제 저장 대상만 추린다. 변경 없음, inventory에서 이동/삭제된 아이템, AUDIT_PERSISTENCE의 전체 확인/진단 로그, revision 기반 clean 후보 제거, mutable Timestamp의 추적 의미를 그대로 유지한다. 빈 배열일 때 CacheD lock을 잡지 않는다.
3. 기존 후보 배열을 제자리 compact하는 방법 또는 기존 배열과 시작/끝 index를 전달하는 방법을 우선 검토한다. 아이템별 wrapper/record, 신규 List/Map/박싱/람다 생성 금지. 새로운 스냅샷 복사와 per-PC 장수명 배열 추가는 실측 이득이 증명되기 전 채택하지 않는다. 일반 개별 저장 경로는 유지한다.
4. CacheD 공통 lock을 일정 개수의 아이템 묶음마다 한 번 잡고 동일한 owner/session의 저장 admission을 수행한다. 동일 session의 공통 조건은 lock 내 안정성이 증명된 경우만 한 번 확인한다. 아이템별 소유권, 삭제, ID/인스턴스, item._cha/session, pending state 및 cache capacity는 생략하지 않는다. lock 내부에서 재진입할 수 있는 새 콜백을 추가하지 않는다.
5. 후보 전처리와 CacheD 내부 검사 사이의 경쟁을 검토한다. inventory membership 및 revision/dirty 검사와 capture 시점 사이에 수량 변경, 거래, 삭제, 재접속 등이 발생할 수 있다. 기존 소유권/epoch/fence를 동등하게 유지하고 기존 ItemSnapshot 캡처 의미를 보존한다. 미리 lock 밖에서 snapshot을 만들어 기존의 더 최신 이미지를 덮어쓰는 구현을 금지한다.
6. 공통 lock 내에서 기존 CItem.mergeQueued/capture/ready.reindexResources/enqueueNext 경로를 재사용한다. signalReadyChange 병합은 기존 ready queue의 wakeup/earliest deadline/reentrancy 정확성이 증명될 때만 한다. 단순히 lock 횟수를 줄이려고 기존 lock 범위 안에 inventory monitor, DB I/O, worker 완료 대기, 패킷 전송, 게임 콜백을 추가하지 않는다. lock order를 감사한다.
7. 제한된 chunk 크기(예: 8/16/32/64)는 실험 후보이며 지정된 최종 값이 아니다. 실제 동시 저장·거래·창고·사냥 경합에서 처리량, lock 점유/대기 및 p99를 측정하여 채택한다. 최대 인벤토리 전체를 하나의 장시간 임계구역에 넣지 않는다. 하나의 전역 lock에서 5,000 사용자를 동시에 처리하는 비용을 기준으로 판단한다.
8. 기존 per-item 반환 의미를 보존한다. 이미 다른 owner로 이동/삭제되어 skip하는 경우 true; 현재 세션의 persistence fence, replay, CacheD 닫힘/포화 등 원본의 defer는 false. 한 아이템이 예외를 일으켜도 원본과 같은 나머지 후보 처리 및 첫 실패 보고를 유지한다. 부분 admission 성공 시 수락된 저장을 취소/이중 실행하지 않는다. 재시도는 기존 dirty 추적 및 UserTimerTask의 저장 스케줄을 이용한다.
9. 자동 저장 admission 수락은 MySQL COMMIT 성공이 아니다. dirty clear는 기존 ACK/version 규칙만 따른다. batching으로 DB 트랜잭션을 합치거나 receipt 순서를 바꾸지 않는다. 별도 atomic 거래와 묶음 admission을 혼동하지 않는다. 기존 DB worker, SQL, resource ordering, owner FIFO, receipt replay, logout flush 및 재접속 세션 barrier 유지.

## 3. 필수 안전성 검증

원본/개선 실제 Java production 메서드와 최신 전체 SRC의 호출부를 기준으로 다음을 직접 실행한다.

- 후보 0/1/2/8/16/32/64/180개, clean/dirty 혼합, mutable Timestamp, AUDIT_PERSISTENCE on/off, 누락 dirty 후보 복구, 동일 아이템의 반복 수정, identity 교체, 삭제 및 이동.
- batch 직전·처리 중 수량/강화/내구/장착/충전/기간 변경. SQL in-flight 중 A→B→A reversion. 이전 ACK가 더 최신 변경을 지우지 않아야 한다.
- CacheD 포화/중간 admission 거절, 첫 아이템 또는 중간 아이템 예외, 일부만 성공, 재시도, worker 예외. 기존 firstFailure 및 ready 반환과 동일해야 한다.
- 같은 캐릭터 저장과 거래/개인상점/창고 입출고/아이템 지급·삭제/강화/소비/기간 만료/receipt 정산의 경쟁. owner 변경 및 sessionEpoch 교체, ACK 지연/손실, COMMIT 실패 또는 결과 불명, receipt replay/fence, 로그아웃 flush, 재접속, 서버 재시작. 이미 확정된 아이템, 수량, 재화, 장착 상태 및 SQL 최종 결과가 정확히 일치해야 한다.
- 기존 CacheD resource lane 및 순서, snapshot revision, dirty candidate, ACK clear, ready queue wakeup, deadline, barrier를 검증한다. deadlock, lost update, 중복 생성/삭제, stale snapshot 덮어쓰기, 소유권 역전, 무한 재시도 0건.
- 기존 전체 Java 21 의존성 타입 컴파일 및 CacheD 회귀/receipt/창고/거래/아이템 테스트 재실행. 실제 MySQL 환경에서 저장/장애/복구 검증까지 시행하고, 환경이 없으면 그 부분은 미검증으로 명시한다.

## 4. 성능 A/B 및 채택 기준

- 원본 per-item admission과 후보 chunk 크기별 비교, 같은 JDK21·동일 머신·동일 workload, warmup 이후 최소 5회 이상.
- 1/100/1024/5000 활성 PC, 실제 저장 주기 및 jitter, 다양한 dirty 비율과 인벤토리 크기, 동시에 저장하는 PC 수, 전투/소비/거래/창고 혼합 부하.
- 측정: 공통 lock 획득 횟수, hold/wait p50/p95/p99/최대, admission CPU/op, allocation/op, throughput, ready queue depth, DB commit latency, receipt/거래 처리 p99, 게임 owner 지연, GC/retained heap. 작업량이 같은지 확인하고 실제 SQL 및 CacheD 최종 상태 동등성을 검증한다.
- 이론적으로 dirty 32개를 chunk 16개씩 처리하면 기존 32회 CacheD lock 진입이 2회로 줄어드는 후보가 된다. 이는 횟수 예시이며 실제 속도 개선 측정값이 아니다. lock 보유 시간 증가로 다른 플레이어의 경제 작업 지연이 악화하면 해당 구성을 채택하지 않는다.
- 안전성·동등성 및 유의미한 성능 개선이 모두 확인된 경로만 기본 실행으로 반영한다. 사용자가 수동으로 실험 옵션을 설정할 필요 없이 안전한 기본 구성을 제공한다.
- 작업자는 최신 소스 적용 commit, 실제 변경 파일, 원본/개선 비교, 실행한 테스트 명령/결과, 실측 수치, 미검증 항목을 제출한다. 테스트 계획만 작성하거나 실행하지 않은 테스트를 통과했다고 보고하지 않는다.

이번 작업은 보고서 등록이다. 실제 production 수정, 전체 타입 컴파일, MySQL 통합 검증, 5,000 PC 부하 실측은 아직 실시하지 않았다.

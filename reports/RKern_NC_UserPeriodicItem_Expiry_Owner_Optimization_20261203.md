# RKern — NC User 기간제 아이템 만료 관리 경량화 (CPeriodicItem)

- 작성일: 2026-12-03 KST
- 소스 기준: [RKern Focus Wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [NC Open_LU4_L2OFF 복원 소스 abbb2e5f474d40cf12539a8e97fddc52474ed95e](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 작성 직전 Focus Wave 및 CGeoData 브랜치 HEAD를 재확인했다. CGeoData HEAD 0a493728a45c53c2043f54bb223184c7b8b88053에서는 동일 경로의 CInventoryExpiry.java 조회가 실패했다. 구현 전에 실제 최신 배포 SRC 및 모든 최신 변경의 통합 여부를 확인할 것.
- 목표: 아이템별 상주 만료 작업 객체, 중복 전역/세션 인덱스, 전역 Heap monitor 및 만료 시 cross-shard 재게시를 줄인다. 기존 CIO 소유 샤드와 타이밍 휠만 활용한다.
- 범위: 기간제 아이템 등록·만료·취소·재시도·세션 수명 및 관련 직접 호출부. 아이템 사용 정책, 장비 연료 시간, reuse delay, DB 스키마, 전투, 일반 네트워크는 변경하지 않는다.
- 상태: 소스 비교 및 구현 지시서. 이번 보고서에서는 생산 코드 변경, 통합 실행 및 성능 측정을 하지 않았다.
- **최우선 적용 조건: 기존 게임 동작, 만료 시각 및 데이터 확정성이 완전히 보존되어야 한다. 구현 담당자는 아래 테스트를 실제 최신 SRC로 독립 실행해야 하며, 실패·핵심 미검증·성능 악화 시 적용 금지.**

## 1. NC에서 확인된 구조

| 확인된 원본 명칭 | 확인 사실 |
|---|---|
| [User::PeriodicItemData, UserPeriodicItemMapDataType, UserPeriodicItemMapType](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.h#L1031-L1049) | DB 아이템 ID를 키로 삼는 std::map. 값은 itemClassId와 expireTime으로 구성된다. |
| [User::m_periodicItemMap / m_PeriodicItemLock](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.h#L3878-L3885) | 기간제 상태와 보호 락이 User 내부에 존재하며 기간제 외형 변환 상태는 별도로 관리한다. |
| [User::OnGetPeriodicItem / OnLoadPeriodicItemInfo / CheckPeriodicItemOnTick / OnPeriodicItemDestroyed](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.h#L1809-L1822) | 획득, 초기 로드, 검사, 삭제의 User 소유 인터페이스가 선언되어 있다. |
| [User.cpp 주기 실행부](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L1068-L1075) | 기존 유저 tick에서 m_nTickCount % 15 == 0일 때 CheckPeriodicItemOnTick 및 기간제 외형 관련 검사를 호출한다. 장비 duration 감소는 별도 조건이다. |
| [User::GetPeriodLeft](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L19428-L19435) | User 내부 기간제 map에서 DB ID를 조회하고 남은 시간을 산출한다. |

NC의 실제 이관 대상은 User가 자기 기간제 상태를 소유하고 기존 유저 타이머에서 처리하는 원칙이다. NC의 std::map 노드, CYieldLock, 32비트 시간, tick 간격 및 장비 duration 규칙을 그대로 Java에 복제하지 않는다. CPeriodicItem은 RKern에 제안하는 관리 클래스 이름이며, NC에 동명의 클래스가 있다는 의미가 아니다. 아래 primitive 배열/최소 deadline 방식은 RKern의 CIO 구조에 맞춘 적응안이다.

## 2. 현재 RKern 문제 및 유지해야 할 안전장치

기준 파일: [CInventoryExpiry.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/scheduler/CInventoryExpiry.java).

- L37~43: 전역 IndexedExpiryHeap, 세션별 중첩 ConcurrentHashMap<L1PcInstance, ConcurrentHashMap<Integer, ExpiryTask>>, 전체 scheduled ConcurrentHashMap<Integer, ExpiryTask>를 유지한다. 동일 논리 등록이 세 구조에 들어간다. map key 박싱, map 노드 및 세션별 map 자체의 비용이 발생할 수 있다.
- L125~181: 등록/교체/삭제 시 중복 인덱스를 변경한다. 동일 상태 재등록의 기존 작업 재사용, PC monitor의 로그아웃 admission barrier, stop admission 및 activeRegistrations 방어는 의도적인 안전장치다.
- L191~247: 취소, 로그아웃 및 재시도에서 두 인덱스와 Heap을 관리한다. retryExpiry는 새 ExpiryTask를 만들고 교체한다.
- L94~106, L249~271: 기존 CIO 서버 타이머가 Heap에서 한 번에 최대 32개를 꺼내 completeWarehouseMove로 사용자 소유 샤드에 보낸다. 별도 전용 스레드는 이미 없다.
- L273~365: 세션 stamp, 현재 소유 인벤토리의 정확한 아이템 객체 identity, 현재 절대 만료 시각, 예약 획득 후 재검사, 일반 만료 삭제와 재시도를 수행한다.
- L367~404: MERIN_CONTRACT / KILLTON_CONTRACT의 소모와 피리 지급, 80500 보스 열쇠의 보조 SQL 삭제는 L1InventoryTransaction 및 CacheD receipt로 원자 처리한다. commit 후 알림, failure 재시도, ambiguous COMMIT 격리 의미를 유지해야 한다.
- L406~429: 기존 특수 메시지 및 만료된 인형 해제/아이콘 갱신을 유지한다.
- L431~540: Heap 삽입·제거·poll·nextDelayMs가 전역 monitor를 공유한다. 작업에는 PC 및 item 참조, expiryTime/endTime, sessionStamp, heapIndex 등이 상주한다.

직접 호출부 확인:
- [L1PcInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L1046): 로그인 등록; L1802 및 L1931의 unregister를 포함해 모든 종료 경로를 보존할 것.
- [CUserInventory.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L182): receipt image 갱신 및 기존 만료 취소/재등록, L131/L243/L519/L825의 관련 호출.
- [L1ItemInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L700-L720): 기존 ItemTime과 HasEndTime/GetEndTimeValue/SetEndTimeValue를 존중할 것. 저장 정밀도 및 null 의미 유지.
- [CIOThreadCallback.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L261): 기존 owner completion. L531~583의 타이머 진입 API 및 L2176의 UserTimerTask 재등록 경로를 검토해 올바른 기존 API를 재사용한다.

## 3. 구현 지시

### A. User 소유 기간제 상태

1. 관리 클래스는 CPeriodicItem을 제안하며 NC의 의미에 맞게 User 측 진입부는 OnGetPeriodicItem, OnLoadPeriodicItemInfo, CheckPeriodicItemOnTick, OnPeriodicItemDestroyed를 검토한다. 기존 register/scheduleItem/cancelItem/unregister의 실제 호출 계약을 조사하고 모든 호출부를 이관한다. 단순 위임/중복 클래스는 남기지 않되 public API 호환이 필요한 이유가 있으면 명시한다.
2. 기간제 아이템이 없는 User에는 별도의 배열, map, timer/task를 만들지 않는다. 필요 시 소형 flat primitive 배열(아이템 식별자, deadline, retry 상태 등)과 정확한 item identity 검증에 필요한 최소 참조만 지연 할당한다. 단순 objectId만으로 동일 객체/세션이라고 가정하지 않는다.
3. item ID lookup은 실제 기간제 수량 분포를 측정한다. 소수에는 작은 배열의 선형 탐색, 큰 경우 검증된 compact index 등 필요에 따라 선택한다. 무조건 고정 대용량 배열, per-item 박싱/노드/타이머 객체, 모든 일반 아이템 필드 증설을 금지한다. 비워진 상태 및 과도하게 성장한 배열의 안전한 반환/축소 정책을 검토하고 churn과 메모리 이득을 비교한다.
4. 절대 만료 시각과 retry-not-before는 별개로 유지한다. 기존 wall clock, ItemTime 전체 정밀도, 초기 최소 1000ms 및 retry 2000/5000ms의 실행 계약을 조사하고 변경하지 않는다. NC의 15 tick 간격으로 바꾸지 않는다. wall clock 역행/전진과 예약 deadline 계산을 검증한다.
5. 단일 소유 샤드에서 등록, 취소, 상태 변경 및 검사 실행을 우선한다. 다른 스레드에서 호출되면 기존 CIO owner admission/completion을 통해 전달한다. 비동기 변환으로 기존 동기 호출의 성공/실패, 순서, 인벤토리 commit publication 의미가 달라져서는 안 된다. 기존 lock/receipt를 보유한 호출부에서 owner 대기를 추가하여 deadlock을 일으키지 않는다.

### B. 가장 가까운 deadline을 기존 CIO에서 실행

1. User당 논리적으로 하나의 활성 기간제 만료 타이머만 관리한다. 다음 가장 가까운 deadline에서 해당 User의 만료 대상만 처리하고 다음 deadline을 산출한다. 빈 상태에서는 예약을 제거한다. 기존 User timer/CIO wheel에서 필요한 정밀도 및 취소/재등록을 지원하는지 먼저 검증한다. 지원 불가 시 기존 메커니즘을 유지하거나 동등한 최소 변경을 검토한다.
2. per-user 처리량 제한과 샤드별 공정성을 둔다. 기존 32개 bounded dispatch의 보호 목적을 보존하고 대량 동시 만료가 CIO 게임 처리/패킷 처리를 독점하지 않도록 한다. 새로운 worker, 스레드, executor, 중복 queue 또는 별도 timing wheel은 만들지 않는다.
3. 여러 deadline 갱신 시 기존 wheel task가 중복으로 쌓이지 않도록 기존 취소/재사용 규약을 활용한다. 타이머 generation, 세션 stamp, 등록 identity, 현재 owner를 확인하고 stale callback을 무해하게 처리한다. cancel 후 실제 stale wheel entry의 retained heap 및 queue depth도 측정한다.
4. 처리·재시도 중인 아이템은 새 등록으로 잘못 대체하거나 중복 삭제하지 않도록 상태를 구분한다. commit pending 아이템은 결과 확정 전 재실행하지 않는다. 이미 큐에서 꺼낸 동일 deadline의 재등록, deadline 교체, 아이템 소유권 변화, ACK 지연에서 이전 작업이 새 상태를 제거하지 못하게 한다.
5. 전역 scheduled map 및 byPc 중첩 map, IndexedExpiryHeap monitor는 동일 ID 충돌, 세션 간 이전, start/stop, 모든 취소·재시도·수명 및 조회 계약을 검증한 이후에만 제거한다. 기존 구조의 안전성 보완을 이유로 전역 락이나 상주 객체를 덧붙여서는 안 된다. 전역 인덱스가 실제로 필요한 경로가 있다면 근거와 비용을 보고하고 부분 유지 여부를 결정한다.

### C. 기존 만료 실행 및 CacheD 계약

- 기존 processExpiry, validateExpiryUnderReservation, processAtomicSpecialExpiry, cleanupExpiredDoll의 게임/DB 의미를 보존한다. 초기에는 scheduling/index 변경과 실제 만료 실행을 분리하여 회귀 범위를 최소화한다.
- 만료 직전에 세션, current owner, 동일 item 객체, 유효한 현재 deadline, 거래/장비 변경 예약 상태를 재검사한다. 일반 삭제와 특수 receipt 경로를 임의 통합하지 않는다.
- 계약서 소모+피리 지급, 80500 item_key_boss 삭제, COMMIT 성공 후 메시지, 인형 정리, 실패와 재시도, 확정 불명 상태 격리, DB 재시작/재접속 의미 유지. SQL/DDL 및 기존 저장 데이터 변경 금지.
- 창고·거래·상점·드랍·아이템 합치기/분할·삭제·receipt rollback 및 세션 변경 경로를 전수 조사한다. 등록 누락, 유령 등록, 중복 만료, 이전 소유자의 callback에 의한 삭제를 허용하지 않는다.
- 무인상점, disconnect/logout, 로그인 복구, shutdown/restart에서 기존 admission/cleanup 장벽을 유지한다. 종료 시 오래된 PC/item에 대한 strong reference를 제거하되 in-flight receipt의 수명은 보존한다.

## 4. 필수 독립 검증 — 구현 담당자 실행

1. **기준 고정/전체 컴파일:** 최신 통합 SRC의 commit SHA, Java 21 실제 전체 의존성 컴파일, 변경 파일과 기존 모든 호출부 목록 기록. 기존 테스트를 그대로 실행하고 새 회귀 테스트를 별도 추가한다.
2. **시간 등가성:** 기간제 없음, 1개/다수, 이미 만료된 로그인 아이템, 만료 직전/정확한 만료/직후, 동일 deadline, 연장/단축/NULL 해제, 동일 상태 재등록, clock 역행/전진, 2038 이후, 정밀도 경계, 긴 deadline/overflow, 1000/2000/5000ms 및 기존 retry 정책. 원본/수정본에서 가상 시계와 같은 입력으로 삭제 순서 및 deadline/허용 지연을 비교한다. 기존 실제 보장 범위를 넘어서는 시간 차이는 허용하지 않는다.
3. **인벤토리·수명 경쟁:** 로그인/로그아웃/강제 종료/무인상점, 동일 DB ID 또는 objectId 재사용, 다른 sessionStamp의 재접속, A→B 거래와 창고 이동, 장착/해제, 삭제/재생성, 분할/합치기, receipt 교체/rollback, 등록과 cancel/stop의 동시 실행, owner admission 실패, 타이머 rearm 실패, stale callback. 실제 인벤토리와 등록 identity가 항상 일치하는지 검증한다.
4. **특수 만료 및 DB 실검증:** 일반 아이템 삭제, MERIN/KILLTON 계약서 각각 피리 정확히 1회 지급, 80500 보조 row 정확히 1회 삭제, 3000048 메시지, 30022~30025 인형 해제/아이콘, 인벤토리 가득 참, DB 오류, ACK 유실·지연·중복, COMMIT 모호성, 서버 재시작 복구. 실제 MySQL/CacheD 및 인게임에서 원본과 결과·알림·장비 상태를 비교한다. 지급 누락/복사/중복 삭제/저장 누락 0건.
5. **스케줄/동시성:** 같은 User에 대량 만료, 여러 User의 동일 시각 만료, deadline 갱신 폭주, 타이머 실행 중 logout, 오래된 callback과 새 로그인 경합. 동일 아이템의 in-flight 중복 실행 0건, 재시도 누락 0건, 논리 타이머 User당 최대 1개, 실제 stale 예약 증가가 유계인지 확인한다. 기존 CIO 게임 실행이 밀리거나 교착/장기 블로킹하지 않는지 검증한다.
6. **성능 A/B:** 동일 JDK21/JVM 옵션, 동일 PC 수/아이템 분포/거래·재접속 패턴으로 원본과 비교한다. 0%, 소수, 다수의 기간제 보유 User 및 1,000/5,000 세션, 5만/10만 기간제 아이템 스트레스 시나리오(실측 운영 데이터와 구분), 대량 동시 만료, 장시간 soak를 포함한다. JOL/heap histogram/retained heap, ExpiryTask·map node·Integer allocation, JFR allocation/monitor contention, GC, CIO backlog, timer 수/만료 지연 p50/p95/p99/max, SQL 횟수, 게임 처리 CPU/지연을 기록한다. 동일 부하 최소 5회 반복 후 중앙값 및 worst case를 비교한다. 소형 배열 방식이 대량 보유 User에서 느려지는 경우 그 구간을 별도 분석한다.
7. **합격 기준:** 기능/DB/동시성 회귀 0건, 기존 만료 계약과 게임 응답성 유지, 실제 메모리·할당 또는 락 경쟁 개선이 확인되어야 한다. 손해가 생기는 구성은 채택하지 않는다. 보고서에서 실제 수행한 테스트와 미수행 항목을 분리해 제출한다. **구현 성공만으로 검증 완료라고 보고하지 않는다.**

## 5. 예상 효과 및 제한

현재 기간제 아이템 수 N, 기간제 아이템 보유 User 수 U에 대해, 목표는 아이템별 작업/중복 인덱스 구조에서 User별 하나의 논리 timer 및 compact 상태로 전환하는 것이다. 아이템별 만료 정보 자체는 N에 비례해 필요하며 모든 등록 데이터를 없애는 것이 아니다. N이 U보다 큰 운영 데이터에서 중복 상주 객체/인덱스 비용과 전역 monitor 경쟁 감소를 기대한다. 새로운 배열 및 wheel entry까지 포함한 전체 retained heap과 실제 CPU/지연 측정 없이 절감량을 확정하지 않는다.

이번 커밋은 보고서 파일만 추가한다. NC의 실제 코드로 확인된 User 소유 및 기존 tick 호출 구조와 RKern 제안 설계를 구분했고, 기존 기능과 데이터 안전성 보존 및 독립 검증을 적용 전 필수 조건으로 한다.

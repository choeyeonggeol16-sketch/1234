# RKern — NC CNpcMaker / CNpcSpawnDefine 단일 스폰 슬롯 경량화 및 리스폰 탐색 최적화

- 작성일: 2026-12-03 KST
- 분석 기준: [RKern Focus Wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [NC Open_LU4_L2OFF 복원 소스 abbb2e5f474d40cf12539a8e97fddc52474ed95e](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- Focus Wave HEAD 및 CNpcMaker.java를 작성 직전 재확인했다. CGeoData 브랜치의 동일 파일 경로는 조회 실패. 구현자는 실제 최신 통합 배포 SRC 및 최신 변경 반영 여부를 먼저 확인한다.
- 목표: 단일 개체 Maker의 상주 배열 객체와 대규모 복수 개체 Maker에서 발생하는 불필요한 슬롯 순회를 줄인다.
- 범위: CNpcMaker 및 직접 관련 스폰 등록/삭제/타이머 호출부. 기존 CIO 소유 샤드, 타이밍 휠, 스폰 규칙, NPC AI/전투/이동/드랍 및 DB 계약을 유지한다.
- 상태: 실제 소스 비교 및 구현 지시서. 생산 소스 수정, 전체 컴파일, 실제 성능/인게임 검증은 수행하지 않았다.
- **절대 적용 조건: 몬스터 생성 누락·중복 생성·리스폰 지연/순서 회귀·기존 NPC 삭제/재사용 오류 0건. 구현 담당자는 아래 독립 검증 및 실제 성능 A/B를 실시한다. 핵심 검증 미완료 또는 손해가 발생하는 구현은 운영에 적용하지 않는다.**

## 1. NC에서 확인된 구조

| NC 실제 클래스/메서드 | 확인 사실 |
|---|---|
| [CNpcMaker / CNpcSpawnDefine](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcMaker.h#L205-L229) | spawn definition에 respawn 시간, 위치 정의 벡터 및 m_nCreated 카운터를 둔다. |
| [CNpcMaker의 정의 목록과 생성 수](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcMaker.h#L490-L502) | m_NpcSpawnDefines 및 m_nCreatedNPC로 Maker 수준의 개체 수를 관리한다. |
| [CNpcSpawnDefine::DecCount](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcSpawnDefine.cpp#L85-L86), [IncCount](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcSpawnDefine.cpp#L140) | m_nCreated를 원자적으로 증감한다. |
| [CNpcSpawnDefine::OnNpcDeleted](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcSpawnDefine.cpp#L434-L463) | Maker에 삭제를 통보하고 count를 감소시킨다. 보스/비활성/삭제 시 별도 생성 등의 분기와 최대 생성 수를 확인한 후 조건에 따라 AddTimer를 등록한다. |
| [CNpcSpawnDefine::TimerExpired](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcSpawnDefine.cpp#L206-L209) | 타이머 만료 시 SpawnNpc(false)를 호출한다. |
| [CNpcSpawnDefine::GenerateSpawnPos](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NpcSpawnDefine.cpp#L228) | 스폰 정의의 위치 선택 및 확률 처리 경로가 존재한다. |

확인된 NC 구조에서 가져올 원칙은 생성 정의의 소유 상태, population counter와 삭제 이벤트에 따른 타이머 등록이다. RKern의 개별 spawn slot, L1 홈 위치 보존 및 CIO mailbox는 서로 다른 실행 계약이므로 제거하지 않는다. 단일 슬롯 primitive 내장 및 대기 슬롯 bitmap은 Java에 맞춘 제안이며 NC 원본에 동일 자료구조가 존재한다고 주장하지 않는다.

## 2. RKern 현재 구조 및 비용

기준: [CNpcMaker.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/CNpcMaker.java).

- L67~132: owner-only slot state/deadline/objectId, 외부 producer가 publish하는 primitive decay mailbox, population counters 및 타이머 generation이 이미 존재한다.
- L325~343: init()에서 _maximumCount+1 크기로 byte[] _spawnSlotState, long[] _respawnAtMs, int[] _respawnObjectId, long[] _decayMailbox, long[] _decayAtMs를 항상 생성한다. 슬롯 0은 사용하지 않는다. SPAWN_HOME_POINT 조건 충족 시 _homeX/_homeY int[]도 생성한다.
- L348~377: 초기 생성 성공 시 ACTIVE, 실패 시 WAIT_RESPAWN으로 진입하며 실패 슬롯은 기존 CIO owner를 wake한다.
- L430~433, L490~493: 홈 위치의 저장 및 이후 스폰에서 재사용하는 분기가 있다. 기존 좌표/통행/점유/랜덤 선택 및 홈 설정은 유지해야 한다.
- L313~319, L581~635: executeSpawnTask에서 decay 시각을 기록하고 mailbox를 publish한다. producer는 ACTIVE를 acquire-read하고 EMPTY→CLAIMED CAS 후 시각 저장 및 READY(objectId+2) release-store를 수행한다. objectId=0도 기존 encoding에서 유효하다.
- L646~700: npcMakerDrainDecayEvents는 전체 슬롯을 검사한다. READY인 ACTIVE 슬롯만 WAIT_RESPAWN으로 바꾸며 deadline/objectId 및 population을 갱신하고 mailbox를 비운다.
- L716~739: npcMakerNextDeadlineMs는 모든 슬롯의 WAIT_RESPAWN과 deadline을 검색한다.
- L743~842: npcMakerStep은 scanFrom을 이용해 오름차순 슬롯 탐색, 최대 32개 due slot 처리, 재시도, 다음 deadline 재검색을 수행한다. 이미 단일 호출 안에서 불필요한 재시작 탐색을 일부 피하고 있으므로 이를 반영해 비교한다.
- L845~875: 예외 복구에서 SPAWNING→WAIT_RESPAWN 복구 및 다음 deadline 검색을 한다.
- L892~979: TimerExpired의 wake coalescing/generation stale 차단, drain→step→AddTimer 순서와 기존 CIO wheel 사용이 존재한다. 새 타이머 실행기를 만들 필요가 없다.
- [CIOThreadCallback.java L3077~3145](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L3077-L3145): 기존 wakeNpcMaker, activateNpcMaker, scheduleNpcMakerTimer는 Maker별 고정 owner와 기존 timer admission을 사용한다.

예: 단일 개체 Maker 10,000개가 실제 존재한다면 5개 필수 배열만 50,000개가 생성된다. 이는 가정 예시이며 현재 DB의 Maker 분포 및 실제 retained heap을 확인하지 않았다. 배열 header/정렬, Maker 자체 필드 증가, 기존 멀티 슬롯 구조까지 포함하여 순절감량을 측정해야 한다.

## 3. A단계 — 단일 개체 Maker 경량화 (우선 검증)

1. 실제 배포 spawn 데이터와 런타임의 _maximumCount 분포(0, 1, 2, 소형/대형 그룹)를 수집한다. 초기화 이후 count 변경, reload, 인스턴스 스폰, subclass 및 특수 생성 경로가 있는지 먼저 전수 조사한다. 단일 슬롯 전용 경로는 _maximumCount==1이 안전하게 유지되는 경우에만 사용한다.
2. 단일 슬롯은 state, respawnAtMs, respawnObjectId, decayMailbox, decayAtMs를 primitive 필드로 직접 표현하는 후보를 구현한다. 기존 spawnNumber=1의 외부 의미는 바꾸지 않는다. 홈 좌표가 필요한 경우 기존 설정 조건에서 primitive 표현을 비교한다. 0-slot 및 다중 slot은 별도로 안전 처리한다.
3. producer/owner 사이에 기존과 동일한 acquire/release 및 CAS publication을 유지한다. VarHandle 또는 기존 field updater로 EMPTY→CLAIMED→READY, 시각 payload 공개, owner commit 후 EMPTY 순서를 구현하고 다중 producer가 덮어쓰지 않게 한다. plain field 읽기/쓰기나 단순 volatile 치환만으로 multi-field 원자성이 확보된다고 가정하지 않는다.
4. 새 클래스, per-slot 객체, wrapper, lock, worker, queue를 추가하지 않는다. 단일 슬롯 필드 추가가 전체 Maker shallow size를 증가시킬 수 있으므로 기존 필드 재사용/합리적인 내부 표현을 비교하고 실제 Maker 분포에서 총비용이 개선된 구성만 채택한다. 무리한 bit packing으로 시간 범위, objectId 전체 비트, generation 또는 sentinel을 손상시키지 않는다.
5. 다중 개체 Maker는 우선 기존 5개 배열과 기존 실행 경로를 유지한다. 단일 최적화와 다중 슬롯 탐색 최적화를 같은 변경으로 강제하지 않는다.
6. init(), executeSpawnTask(), npcMakerPublishDecay(), npcMakerDrainDecayEvents(), npcMakerNextDeadlineMs(), npcMakerStep(), npcMakerRecover(), TimerExpired(), 홈 좌표, count 조회와 실제 모든 호출부를 확인한다. 중복 실행 구조를 남기지 않되 공통 의미가 달라지지 않도록 기존 동작을 하나의 계약으로 유지한다.

## 4. B단계 — 다중 슬롯의 sparse pending 탐색 (별도 성능 실험)

1. 실제 큰 Maker에서 decay drain, next-deadline 계산, due scan의 시간과 검사 슬롯 수를 먼저 측정한다. 이미 충분히 작은 Maker는 기존 배열/scan 유지.
2. 대형 Maker에서 READY mailbox 및 WAIT_RESPAWN 슬롯만 방문할 수 있도록 primitive bitset 또는 기존 상태 기반 sparse 탐색을 검토한다. 별도 전역 큐/힙/스레드/타이밍 휠을 추가하지 않는다. 최대 슬롯이 64 이하라면 long mask 후보도 가능하지만 실제 비용 측정으로 결정한다.
3. WAIT_RESPAWN bit는 owner-only로 관리 가능하다. READY bit의 producer→owner publish는 기존 mailbox와 별도 race가 생길 수 있다. 반드시 READY payload 공개와 notification 순서를 설계하고, owner가 bit를 비울 때 새 producer의 bit를 잃지 않도록 한다. CLAIMED는 drain하지 않고 READY publish 이후 wake가 보장되어야 한다. 구현이 복잡하거나 메모리/CPU 비용이 증가하면 기존 mailbox scan을 유지한다.
4. _pendingRespawnCount==0 fast path는 해당 count가 초기화/실패/예외 복구/재입장 경로와 항상 일치하는지 검증한 후에만 사용한다. 기존 npcMakerRecover의 보정 계약을 우선 확인한다. deadline 최소값 캐시는 변경/취소/재시도/처리 중 새 이벤트에 대해 항상 재계산되어야 한다.
5. 기존 due slot 오름차순, calcRespawnDelay 호출 순서, RNG 사용 순서, 32개 budget, 현재 시각 갱신 및 다음 tick yield를 보존한다. deadline 기준으로 무조건 정렬하거나 임의 swap-remove를 수행하지 않는다. 위치 선택과 실패/재시도 순서까지 동일해야 한다.
6. 예외 시 복구 full scan은 정상 hot path와 분리해 유지할 수 있다. 소유 상태가 모호해지거나 복구 누락이 발생할 수 있는 변경은 금지한다.

## 5. 필수 안정성 조건

- 기존 ACTIVE / WAIT_RESPAWN / SPAWNING / EMPTY 상태 전이, 초기 실패의 1000ms retry, respawn delay/random 범위 및 기존 죽음/삭제 시점 기준을 유지한다.
- 동일 slot의 동시 decay, old.deleteMe() 중 callback, 새 NPC 활성화 후 늦은 이전 NPC callback, objectId 재사용, objectId=0, duplicate delivery를 각각 검증한다. 현재 코드의 mailbox CAS와 ACTIVE 판정만으로 모든 세대 교체 race가 안전하다고 가정하지 않는다. 실제 호출 경로 및 개체 identity/세대 보호를 확인하고 문제가 재현되면 별도로 근거 및 최소 수정안을 보고한다.
- 한 번의 유효한 NPC 삭제/decay가 정확히 한 번의 population 감소와 리스폰으로 이어져야 한다. 예외나 stale callback이 신규 NPC를 재삭제하거나 새로운 예약을 취소해서는 안 된다.
- CWorld 등록/제거, 기존 NPC objectId 처리, 스폰 위치 검증, TileOccupancy, 맵 인스턴스, 홈 좌표, 랜덤 스폰 및 특수 NPC 정책을 유지한다. 스폰 성공/실패의 정의 및 기존 초기 스폰 결과가 변하면 안 된다.
- 기존 CIO timer generation, wake queued CAS, owner admission 실패, shutdown 및 stop/reload 경로를 보존한다. generation 변경으로 실제 wheel stale node가 남는 경우는 별도로 계측하며 이번 최적화에서 공통 CIO 구조를 임의 변경하지 않는다.
- 클래스 이름은 기존 NC와 동일한 CNpcMaker를 유지한다. NC의 CNpcSpawnDefine 이름을 추가로 맞추기 위해 불필요한 클래스 분리나 구조 변경을 하지 않는다.

## 6. 필수 독립 검증 — 구현 담당자가 직접 실행

1. **기준 고정:** 실제 최신 통합 SRC SHA/ZIP SHA256, spawn 설정 및 DB 스폰 개수 분포 기록. 모든 직접 호출부/서브클래스/특수 스폰 경로 검색. JDK21 전체 의존성 컴파일 및 기존 테스트 수행.
2. **단일 슬롯 A/B:** 최대 개수 0/1/2, 초기 성공/실패, 기존/새 objectId, 정상 decay, 중복 decay, 1초 retry, 실패 후 회복, 예외 before/after spawn, 홈 설정 on/off, 정규/범위/고정 스폰 및 각 맵 경계. 가상 monotonic clock과 고정 난수 입력으로 원본·변경본의 호출/상태/좌표/리스폰 deadline과 개체 수를 비교한다.
3. **다중 슬롯 A/B:** 2/8/32/33/64/65/128 이상 및 실제 최대 그룹. sparse/dense READY 및 WAIT, 동일 deadline, 처리 순서, 32 budget 및 next wake, 초기 대량 실패/일부 재시도, 늦은 이벤트와 예외 복구를 비교한다. bitmap word 경계와 마지막 슬롯, 슬롯 0 미사용을 검증한다.
4. **동시성 및 수명:** 여러 producer와 owner 동시 실행, CLAIMED 중 preemption, READY publish 직전/직후 drain, mailbox clear와 재publish, lost wake/중복 wake, TimerExpired stale generation, 소유 실행 종료/재개, 큐/타이머 admission 거부, 동일 slot의 이전 세대 callback 및 ID 재사용. deterministic interleaving과 장시간 stress를 수행한다. stale 이벤트 오처리, 누락/중복, 데이터 경쟁, 교착 0건.
5. **실전 동작:** 실제 DB spawn 설정으로 부팅, 생성 실패 후 복구, 여러 유저의 반복 사냥, 몬스터 사망/시체 decay/리스폰, 보스/그룹/NPC 및 인스턴스맵 생성·삭제, 재시작/리로드, 홈 위치 및 통행·점유를 검증한다. 기존 몬스터 population, CWorld registry 및 슬롯 상태를 교차 검사한다. 장시간 플레이에서 NPC 개체 수가 줄어들거나 늘어나는 현상 0건.
6. **메모리 A/B:** 동일 JVM/GC/하드웨어/실제 스폰 데이터로 JOL, heap histogram, retained heap, Maker 객체 및 각 배열 객체 수/바이트, startup allocation 및 GC 측정. 단일 Maker 1만 개, NPC 총 5만/10만 개 등 별도 스트레스와 실제 분포를 구분한다. 필드 증가를 포함한 전체 retained heap 기준으로 판단한다.
7. **CPU A/B:** 단일 슬롯 변경(A), 다중 슬롯 탐색 변경(B), A+B를 각각 원본과 비교한다. sparse/dense decay 및 대량 동시 리스폰에서 slot 검사 수, timer/wake/stale 등록 수, allocation, CPU/처리당 시간, CIO queue backlog 및 p95/p99/max 리스폰 지연, 게임 tick/패킷 지연을 측정한다. 동접 1,000/5,000 및 5만 NPC 시나리오의 장시간 부하와 동일 조건 최소 5회 반복을 요구한다.
8. **채택 조건:** 기능·동시성·실전 회귀 0건, 기존 리스폰 순서/타이밍 및 게임 응답성 유지, 총 메모리 또는 CPU 실측 개선을 입증한 단계만 채택한다. A가 성공하고 B가 실패하면 A만 채택한다. 미수행 테스트는 명시하며 핵심 미검증 상태에서 검증 완료라고 보고하지 않는다.

## 7. 예상 효과 및 제한

단일 Maker 비율이 높을수록 배열 객체 및 사용하지 않는 슬롯 0의 메모리를 줄일 수 있다. 대형 Maker에서 대부분이 ACTIVE이고 소수만 대기 중이라면 sparse 탐색이 유리할 수 있다. 작은 Maker나 대기 슬롯이 많은 상황에서는 기존 연속 배열 순회가 더 빠를 수 있다. 실제 운영 분포와 Java 객체 레이아웃을 측정하기 전에는 절감량 및 성능 증가를 확정하지 않는다.

이번 커밋은 보고서만 추가한다. 생산 소스 수정 및 성능/인게임 검증은 구현 단계에서 수행한다.

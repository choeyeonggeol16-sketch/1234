# RKern CContributeData / CWorldTrap 메모리·할당 최적화 구현 지시서

- 작성일: 2026-12-03 KST
- 확인 기준: [focus-wave 누적 SRC c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86). 보고서 작성 직전 해당 브랜치 HEAD 및 주요 생산 파일 재확인.
- 범위: 사용자 요청의 1번 CContributeData, 3번 CWorldTrap만. L1Magic 및 다른 전투/네트워크/DB/AI 리팩토링 제외.
- 목적: 일반 사냥에서 반복 생성되는 배열을 없애고, 함정의 상주 객체와 GM 전용 관찰자 컬렉션을 줄인다.
- 상태: 생산 코드 정적 분석 완료. 구현 및 JDK21 통합 컴파일, JFR/힙 실측, 인게임 검증은 아직 미실행. 본 커밋은 보고서만 추가한다.
- 구현 전 실제 최신 배포 SRC/커밋 및 ZIP SHA256을 기록하고 이미 적용된 변경을 확인한다. focus-wave와 cgeodata 계열의 이력이 다르므로 과거 소스 전체 덮어쓰기 금지.

## 1. CContributeData — 몬스터 사망 기여도 및 드롭 권한의 배열 할당 절감

### 1.1 확인된 코드

[CContributeData.java L36~100](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/item/drop/CContributeData.java#L36)의 Distribute()는 snapshot.GetCount()가 0이 아니면 다음 네 배열을 먼저 생성한다.

```java
int[] routeIds = new int[n];
final long[] groups = new long[n], totals = new long[n];
int[] allowed = new int[n];
```

allowed가 부족하면 추가 확장하고, 성공 결과 생성 시 allowed 및 routeIds를 각각 Arrays.copyOf()한다. 따라서 유효한 단독 기여자 하나가 있는 전형적인 성공 경로에서도 소스상 배열 생성 표현식 6회가 실행된다. 이는 Distribute 내부만 센 것이며 HateInfoList.CopySnapshot 등 외부 할당을 포함하지 않는다. 실제 JVM allocation/op는 아직 측정하지 않았다.

[L1MonsterInstance.java L1098](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L1098)에서 사망 드롭 준비 중 Distribute(..., true)를 호출하고, TrySettlePartyDrop에서 receipt 기반 파티 정산으로 넘길 수 있다. [L1NpcInstance.java L1380~1435](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L1380)의 DropItemOnDying은 마지막에 FinishRouting()으로 임시 PC 참조와 routeContributors 배열을 해제한다. 바닥에 떨어진 아이템의 기여도 권한은 이 이후에도 유지되어야 한다.

### 1.2 NC 비교 근거

NC [CContributeData.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CContributeData.h), [Object.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Object.cpp)는 개인/파티 등 기여도를 분리하고 최대 기여자 및 주워갈 권한을 CContributeData로 관리한다. 복원본에는 std::map 등도 존재한다. RKern의 클래스 명칭과 권한 책임은 이미 NC 방향으로 정리되어 있다. 아래 단독 기여자 primitive 최적화는 Java/RKern의 개선안이며 NC가 동일한 배열 없는 fast path를 사용한다고 주장하지 않는다.

### 1.3 구현 방향

- 클래스 이름 CContributeData 및 기존 외부 API 유지. 독립적인 새 스레드, 워커, 큐, 전역 락, 상주 NPC별 scratch 객체 추가 금지.
- 우선 단일 snapshot 기여자이며 실제 파티 권한을 확장할 필요가 없는 경우를 검토한다. route contributor와 ground permission contributor는 서로 다른 집합이므로 단일 필드 하나로 무조건 통합하지 않는다. greatestContributor의 long 표현(개인 unsigned ID, 파티 음수 loot identity)을 유지한다.
- route 및 ground permission 집합의 크기 0/1을 primitive ID와 명확한 존재 상태로 저장하고, 2개 이상이 실제 필요할 때만 배열 사용. 유효한 object ID/sentinel 범위를 먼저 검증한다. 단독 경로에서는 groups/totals 등 집계용 배열도 만들지 않는 것이 목표다. 무효 기여자는 기존 null 반환/route-only 결과와 동일하게 처리.
- snapshot n=1이어도 공격자가 파티원이라면 여러 명의 allowed 권한이 발생할 수 있다. 일반 경로로 처리하거나 검증된 소수 인라인 표현을 사용하되 파티 권한을 누락하지 않는다. 다수 snapshot이 동일 owner/party에 합쳐질 경우의 추가 최적화는 먼저 등가성과 성능을 입증한 뒤 적용.
- 실제 일반 경로에는 기존 maxHate 최초 동률 선택, damage 기반 최대 기여 그룹의 동률 정렬, 거리/맵/소유자 판정, 중복 제거 및 정렬된 contributor 집합을 보존. PC가 아닌 펫/서먼/컴패니언의 route 및 ground owner 해석 차이와 AUTO_LOOT == 0 예외를 그대로 둔다.
- route candidate는 positive hate, 범위/맵 등 조건으로 결정되고 ground permission은 includeDamage, positive temp, owner eligibility 등의 별도 조건으로 계산된다. 한 조건을 다른 조건으로 대체하지 않는다.
- TrySettlePartyDrop 등 지연 정산에서 snapshot이 재사용될 수 있으므로 최종 CContributeData의 보관 데이터는 불변/독립적이어야 한다. ThreadLocal 공유 배열을 결과로 넘기거나 풀에 반환된 버퍼를 붙잡는 설계 금지. FinishRouting() 이후에는 routePrimaryOwner 및 route ID 조회가 기존대로 퇴역하고 ground 권한은 보존.
- StartDropPeriod(), TryPickItem(), PickableIn5Sec(), PickableIn15Sec()의 시간, 경계 비교, 보스 extension(300초)과 현재 파티 기준 권한 판단을 바꾸지 않는다. 기존 동시성 공개/락을 근거 없이 제거하지 않는다.
- 실제 호출 그래프에서 필요한 범위만 수정. 우선 생산 파일 CContributeData.java 단독 변경을 목표로 하고 불가피할 때만 호출부 최소 수정. 기여도 기록/HateInfoList 자체나 아이템 정산 로직은 이번 범위에서 별도 재설계하지 않는다.

### 1.4 독립 테스트 (필수)

1. 기존/수정 실제 Distribute 및 조회 메서드를 동일 입력으로 비교. n=0/1/2/다수, null actor, hate/temp 0 및 음수, includeDamage 양쪽, PC/펫/서먼/컴패니언, 소유자 없음, AUTO_LOOT 설정, 범위 안/밖, 다른 맵, 유효하지 않은 그룹, 중복 ID를 포함.
2. 단독 유저, 단독 파티원+근처 파티원 다수, 파티 탈퇴/변경, 서로 다른 파티, 개인과 파티의 최대 기여도 동률, maxHate 동률, route-only/ground-only/둘 다/둘 다 없음. 원래 결과의 owner, route membership, ground membership, permission 모두 비교.
3. 보스/일반 몬스터의 드롭 시작 이전, 정확히 5초/15초 및 직전·직후, 보스 300초 extension, 시간 wrap 경계, 반복 StartDropPeriod. FinishRouting 전후 route 참조 및 ground 권한 확인.
4. 실제 사망 처리와 파티 분배/자동루팅/바닥 드롭의 호출 순서, delayed receipt/ACK 유실·중복·실패, NPC 재사용과 사망 generation, 여러 동시 사망의 데이터 독립성 확인. 지급 수량/소유권/중복 지급 등 경제 무결성 보존.
5. JDK21에서 동일 조건의 A/B 측정: 단독 사냥, 2~8인 파티, 대규모 보스 기여도. allocation/op(배열 수 및 바이트), CPU/op, p99, GC 및 드롭 데이터 retained heap 기록. 단독 유효 경로에서 불필요한 배열 할당 감소를 실제로 입증하고 다수 경로 회귀를 검사. 개선 수치를 측정 전 확정하지 않는다.

## 2. CWorldTrap — 위치 객체 인라인화 및 GM 관찰자 지연 생성

### 2.1 확인된 코드

[CWorldTrap.java L42~50](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/trap/CWorldTrap.java#L42)에 모든 함정 인스턴스마다 다음 객체가 즉시 생성된다.

```java
private final Point _baseLoc = new Point();
private final Point _rndPt = new Point();
private final Set<L1PcInstance> _knownPlayers =
    Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
```

일반적인 JDK 구현상 Point 2개, WeakHashMap 및 내부 테이블/Set 뷰/래퍼 등 여러 객체가 상주할 수 있다. 정확한 retained bytes는 대상 JDK21의 object layout/JOL 또는 heap dump로 측정해야 한다. 실제 관찰자 등록은 [onPerceive L145](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/trap/CWorldTrap.java#L145)의 GMSTATUS_SHOWTRAPS 조건을 통과하고 SC_Trap 전송에 성공할 때만 수행한다. clearViewers()는 관찰자 집합을 복사하고 초기화한 뒤 락 밖에서 removeKnownObject/SC_RemoveObject를 실행한다.

### 2.2 NC 비교 근거

NC [Trap.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.h), [Trap.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.cpp)에 CWorldTrapInfo와 CWorldTrap, CWorldTrapDB가 분리되어 있다. CWorldTrapInfo는 FVector 위치 등 정의를 직접 보유하고 CWorldTrap은 해당 정보 참조 및 진입 creature ID 집합을 가진다. NC의 creature-in-trap 집합은 RKern의 GM 관찰자 집합과 의미가 다르다. 따라서 NC의 정적 정의와 실행 상태 분리 및 값 타입 표현을 참고하되 NC 구조 전체를 그대로 복제하지 않는다.

### 2.3 구현 방향

- 클래스 이름 CWorldTrap, CWorldTrapDB, CTrap 유지.
- _baseLoc 및 _rndPt를 final int baseX/baseY, radiusX/radiusY 등 primitive 필드로 치환하는 것을 우선 검토한다. 두 생성자 모두 기존 값(기본형 trap base의 0 좌표/반경 포함)과 동작을 보존. 전달 받은 loc/rndPt의 값 복사 의미를 유지.
- randomTile()의 최대 50회 시도, 난수 호출 순서/범위/부호, 반경 0일 때 반환값 -1L, map.isInMap/isPassable 조건, 실패 시 원래 위치 유지 및 resetPublishedLocation의 relocateTrap 동작을 그대로 보존. 현재 위치와 원래 배치 중심을 혼동하지 않는다.
- GM 관찰자가 없는 동안 viewer collection은 null/미생성 상태. GMSTATUS_SHOWTRAPS 및 isEnable/knownsObject 조건을 통과하고 실제 관찰을 등록하는 경로에서만 생성한다. clearViewers 후 빈 컬렉션을 퇴역할 수 있는지 검토한다.
- 기존 WeakHashMap 기반 약한 참조 의미를 보존하여 함정이 로그아웃 PC와 인벤토리를 장기간 강하게 보유하지 않도록 한다. 단순 HashSet<L1PcInstance> 치환 금지. SmartID/session 기반 primitive 집합을 도입하려면 객체 재사용·세션 교체·정리 경로가 등가임을 별도로 증명해야 하므로 우선 최소 변경 방식을 선택한다.
- 컬렉션을 lazy/null로 바꾸면서 기존 synchronized(_knownPlayers)의 고정 모니터가 사라질 수 있다. 같은 함정에서 생성/등록/분리/clear가 서로 다른 락으로 보호되지 않도록 기존 소유권/락을 먼저 조사하고 안정적인 단일 동기화 기준을 사용한다. 새 전역 락, 새 per-trap lock 객체를 무조건 추가하지 않는다. this 모니터를 사용하는 경우 기존 잠금 순서와 교착 여부 확인.
- clearViewers의 분리/복사, disable/enable 및 onPerceive 경쟁 시 새 관찰자의 상태를 이전 clear가 삭제하거나 잘못된 remove 패킷을 보내지 않도록 현재 동작 및 race를 검증. SC_Trap 성공, known object 등록 및 viewer 등록의 순서를 유지. 전송 실패 시 새 viewer를 잘못 등록하지 않는다. 현재 코드의 잠금/전송 배치를 이유 없이 변경하지 않는다.
- CWorldTrapDB의 리로드/retireTerrain 및 맵 재사용 시 기존 trap의 관찰자 정리, 제거 패킷, 월드 등록/해제를 보존. 일반 함정 발동·스폰·트랩 AI/스킬 효과는 변경 범위 아님.
- 기본적으로 CWorldTrap.java만 수정한다. CWorldTrapDB 또는 호출부 수정이 반드시 필요하면 이유를 기록하고 범위를 최소화한다.

### 2.4 독립 테스트 (필수)

1. 고정/랜덤 반경 0/1/다수, trap base와 실제 trap, 전달 Point 변경, 지도 경계·불통행 타일·50회 실패·재배치, 복제 맵. 고정 seed로 기존/수정 난수 호출 수·좌표·반환값 및 등록 위치 비교.
2. 일반 유저와 GM, GMSTATUS_SHOWTRAPS 없음/있음/해제, disabled trap, 중복 onPerceive, SC_Trap 전송 성공/실패. 일반 유저만 존재하는 동안 viewer 컬렉션 미생성을 실제 검증.
3. GM 1명/여러 명, clearViewers 반복, disable/enable, observer 등록/clear 경쟁, GM 로그아웃 및 재접속, object ID 재사용, 지도 리로드/retireTerrain. 관찰자 누락·중복, stale remove/known object 불일치 및 deadlock 검사.
4. WeakReference 기반 도달성 검사 또는 heap dump로 trap이 로그아웃 PC를 강하게 유지하지 않는지 확인. GC에 비결정적인 단일 시간 제한 테스트만으로 안전성을 단정하지 않는다.
5. 동일 JDK21/VM 옵션에서 실제 CWorldTrap 생성 수 기준 before/after shallow+retained heap, Point/WeakHashMap/래퍼 개수, GM 없는 경우 및 GM 관찰 중/clear 후 메모리를 측정. trap 생성/relocation/관찰/clear 처리량과 락 경쟁도 측정. 절감 바이트 추정값은 실측 결과와 구분.

## 3. 완료 조건

- 두 최적화를 서로 독립적으로 테스트하고 최신 누적 SRC에 검증된 변경만 반영한다. 이번 작업에서 L1Magic, CIO/네트워크 코어, CacheD 공통 영속화, NPC AI, 기존 스킬 및 드롭 밸런스 변경 금지.
- Java21 전체 의존성 컴파일, 기존 테스트 및 신규 실제 생산 코드 회귀를 반드시 직접 실행한다. 테스트 작성만 하고 통과했다고 보고하지 않는다.
- 5,000 PC/50,000 NPC는 목표 합성 부하 규모로 사용 가능하나 운영 실측 동접으로 기재하지 않는다. 사망 처리 부하와 실제 배치된 함정 수를 별도로 기록하고 JFR/heap/벤치마크 측정 환경·워밍업·반복·raw 결과 제출.
- 기존/수정 결과가 다른 사례가 나오면 원인과 기존 정책을 확인하고 임의로 기대값을 변경하지 않는다. 성능 개선이 작거나 메모리/락 비용이 증가하면 해당 후보는 재검토.
- 기준 커밋, 변경 생산 파일, 테스트 명령과 통과/실패, 실측 성능, 실제 MySQL/CacheD 장애·인게임 미검증 범위를 보고한다.

## 4. 주요 소스 위치

- [RKern CContributeData.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/item/drop/CContributeData.java)
- [RKern L1MonsterInstance.java — TrySettlePartyDrop](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L853)
- [RKern L1MonsterInstance.java — Distribute](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L1098)
- [RKern L1NpcInstance.java — DropItemOnDying](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L1380)
- [RKern CWorldTrap.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/trap/CWorldTrap.java)
- [RKern CWorldTrapDB.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/trap/CWorldTrapDB.java)
- [NC CContributeData.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CContributeData.h)
- [NC Object.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Object.cpp)
- [NC Trap.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.h)
- [NC Trap.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.cpp)

결론: 단독 사냥의 사망당 불필요한 배열과 일반 운영 중 사용하지 않는 함정 관찰자 객체를 줄이는 두 작업이다. 실제 게임 동작과 드롭 권한, 세션 수명 및 트랜잭션을 보존하는 범위에서만 적용한다.

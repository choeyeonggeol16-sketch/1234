# RKern — NC CInventory 기반 CItemList 검색 인덱스 상주 메모리 및 갱신 비용 최적화

- 작성일: 2026-12-03 KST
- 분석 기준: [RKern Focus Wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [NC Open_LU4_L2OFF 복원 소스 abbb2e5f474d40cf12539a8e97fddc52474ed95e](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 작성 직전 Focus Wave HEAD와 CItemList.java를 재확인했다. 해당 파일의 CGeoData 브랜치 조회는 실패했다. 구현자는 실제 최신 통합 배포 SRC를 확보하고 관련 보고서의 이미 반영된 변경을 보존한다.
- 목적: 자주 사용되는 검색 인덱스의 성능은 유지하면서 저빈도 인덱스, 성장 후 유휴 용량, 중복 키의 컨테이너 및 아이템 추가/삭제의 갱신 비용을 줄인다.
- 범위: CItemList의 검색 인덱스와 직접 호출부. 기존 intrusive 연결 리스트, 게임 아이템 선택 순서, 아이템 상태, CacheD 영속성, 거래 원자성, 일반 네트워크와 NPC 로직을 변경하지 않는다.
- 상태: 소스 대조 및 구현 지시서. 생산 코드 수정, 성능 실측, 전체 컴파일은 미수행.
- **적용 조건: 기존 동작과 데이터 안전성에 회귀가 없어야 하며, 아래 독립 검증과 실제 부하 A/B를 모두 수행한다. 기능이 동일하더라도 기존 핵심 검색 또는 게임 처리 성능이 악화되는 구성은 채택하지 않는다.**

## 1. NC에서 확인된 구조

| 실제 명칭 및 코드 | 확인 사실 |
|---|---|
| [CInventory / GetFirstIndex / GetFirst](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InventoryServer.cpp#L246-L257) | CSharedCreatureData의 m_nInventoryIndex에서 기존 아이템 연결 구조의 시작점을 얻는다. |
| [CInventory::GetItemAmount](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InventoryServer.cpp#L451-L485) | read guard에서 기존 연결 구조를 탐색하고 클래스/강화/variation 조건을 평가한다. |
| [CInventory::GetByServerID](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InventoryServer.cpp#L720-L735) | 해당 인벤토리의 연결 구조에서 ID를 찾고 ItemSmartIdManager로 객체를 얻는다. |
| [CInventory::GetFirstItemBy](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InventoryServer.cpp#L801-L820) | 기존 연결 구조를 따라 predicate와 일치하는 첫 아이템을 반환한다. |
| [CInventory::GetFirstItemByClassID / GetNextItemByClassID](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InventoryServer.cpp#L996-L1025) | 클래스 ID 및 조건을 결합한 functor 검색과 이어지는 순회를 사용한다. |
| [CInventory 선언](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Inventory.h#L173-L288) | 검색/변경 인터페이스 및 별도의 MapChangedItems, 슬롯 관리 상태가 존재한다. |

확인한 NC 검색 경로는 RKern과 같은 7종류의 per-inventory 검색 HashMap을 구축하지 않는다. 다만 NC 전체에 인덱스가 없다는 의미는 아니다. NC의 연결 구조 활용 원칙을 참고하되, 이미 구축한 RKern의 고빈도 인덱스를 무조건 제거하거나 모든 검색을 선형으로 되돌리지 않는다. NC 탐색 깊이 제한, C++ functor 객체, read/write lock을 L1 Java에 그대로 이식하지 않는다.

## 2. 현재 RKern 실제 코드

기준 파일: [CItemList.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/CItemList.java).

- L30~48: 기존 아이템 필드의 intrusive 연결 구조와 membership snapshot을 사용한다. 이 구조는 유지한다.
- L113~140: INDEX_MIN_SIZE=8, ItemKey 7개(CLASS/TEMPLATE/DESCRIPTION/BLESS/TYPE/KIND/OBJECT), 지연 생성되는 ItemIndex[]가 있다.
- L142~188: 각 ItemIndex는 TIntObjectHashMap<Object>를 보유한다. BLESS 초기 용량 1, TYPE/KIND 초기 용량 8, 나머지는 당시 아이템 수에 맞춰 생성한다. 단일 키에 한 아이템이면 직접 참조, 여러 아이템이면 Multiple 레코드와 ArrayList를 만든다. BLESS는 템플릿 bless==2만 인덱싱한다. 두 개에서 하나로 감소하면 직접 참조로 복귀한다.
- L196~212: 해당 키 인덱스가 없을 때만 size<8인 경우 직접 탐색하고, 그 외에는 연결 리스트 전체에서 인덱스를 만든다. 한번 구축된 인덱스는 이후 size<8이어도 사용한다.
- L214~249: 클래스/템플릿/설명/축복/종류 및 객체 ID 변경 시 인덱스를 갱신하고 일부 외부 변경 race에서 무효화한다.
- L405~429 및 L484~509: 추가/삭제마다 현재 만들어진 모든 검색 인덱스를 갱신한다. unlink에서 size==0일 때 전체 검색 인덱스를 해제한다. clear, shuffle, 무효화 경로도 존재하지만 일반적인 비어 있지 않은 작은 인벤토리로 감소했을 때 검색 인덱스를 반환하는 명시적 정책은 없다.
- L565 및 L606~650: 등록된 아이템의 GetByServerID는 기존 CWorld 직접 조회와 Have(item) 소유권 검증을 우선한다. 미등록/receipt/detached load 행은 OBJECT 인덱스 fallback을 사용한다. 현재 직접 조회 최적화를 유지한다.
- L650~674: 템플릿 ID와 실제 item ID가 달라질 수 있으므로 distinctTemplateClasses에 따라 CLASS/TEMPLATE를 선택한다. 탄약 첫 선택 캐시도 같은 구분을 사용한다.
- L777~895: 설명 ID, 여러 클래스/종류/객체 ID 조회, 저주받은 템플릿 조회, light radius, 제작 재료 집계 등 직접 사용자들이 있다. 다중 키 검색은 TIntHashSet/ArrayList/정렬/결과 배열을 사용할 수 있다.
- L50~111: 영속 dirty candidate의 UserInventoryState.rows는 위 검색 인덱스와 별개다. 이번 변경에서 삭제/혼합하거나 기존 저장 revision 의미를 변경하지 않는다.

핵심 비용은 인덱스의 유휴 상주 용량, 여러 인덱스의 중복 참조/컨테이너 및 갱신 작업이다. 실제 Trove 버전의 내부 배열 축소/rehash 정책과 메모리 절감량은 측정 전 확정하지 않는다.

## 3. 구현 지시

### A. 인덱스별 유지 정책을 분리

| 키 | 구현 후보 |
|---|---|
| CLASS | 기존 고빈도 인덱스 우선 유지. 최초 구축, 소형 인벤토리 복귀, 동일 키 다수 아이템의 검색/갱신 성능 검증. |
| TEMPLATE | CLASS와 의미가 동일한 인벤토리에서는 기존 재사용 정책 유지. 실제 클래스/템플릿 ID가 분리된 경우만 독립 인덱스 필요성을 검토. distinctTemplateClasses를 임의 초기화하지 않는다. |
| OBJECT | 이미 존재하는 GetRegisteredItemByServerID의 CWorld lookup+Have 검증 유지. 미등록 객체 및 다중 ID 선택의 정확한 fallback을 남긴다. 정상 등록 아이템을 이유로 중복 OBJECT 인덱스를 강제 생성하지 않도록 후보 비교. |
| DESCRIPTION | 설명 ID 검색/제작의 실제 빈도와 후보 규모로 판단. 자주 사용하는 인벤토리에는 유지하고 저빈도는 직접 탐색 후보를 비교. |
| BLESS | 실제 지원 키가 템플릿 bless==2인 점을 이용해 기존 직접 참조/소형 후보 구조 또는 연결 구조 탐색과 비교. 인스턴스 bless와 혼동 금지. |
| TYPE/KIND | 적은 종류의 키 범위에서 고정 배열/compact bucket/직접 탐색을 비교한다. 실제 데이터 범위 밖의 값도 보존하고 넓은 고정 배열을 무조건 만들지 않는다. |

- 기존 CInventory/CItemList 및 실제 NC 메서드 명칭 GetFirstItemByClassID, GetByServerID, GetItemAmount 등에 맞춘다. 별도 신규 관리 클래스나 우회 호출 계층은 필요하지 않다.
- 초기부터 새로운 인덱스를 추가하거나 모든 인벤토리마다 카운터/시간/타이머/락 객체를 만들지 않는다. 정책은 기존 인덱스의 실제 사용과 인벤토리 종류/크기를 활용한다.
- 일반 유저/창고/NPC/바닥 인벤토리의 수명 및 접근 패턴이 다르므로 동일 정책을 강제하지 않는다. 기존 고빈도 경로의 lookup을 보호한다.

### B. 감소 및 과다 성장 용량 반환

1. 현재 size가 작은 상태로 충분히 감소하면 기존 list monitor 안에서 해당 검색 인덱스를 해제하고 직접 연결 구조 검색으로 복귀하는 후보를 구현한다. 예시로 생성 8/해제 4 등의 hysteresis를 A/B 비교하되 숫자를 확정값으로 강제하지 않는다. 7↔8과 같이 경계에서 반복 생성/폐기되는 churn을 방지한다.
2. 큰 인벤토리에서 대량 제거 후 남은 아이템 수가 상당할 때는 실제 Trove 구현의 shrink 및 compact 정책을 측정해 기존 자동 반환이 충분한지 확인한다. 추가 trim/rebuild는 필요성이 증명된 경우에만 적용한다. 매 삭제마다 전체 인덱스 재구축 금지.
3. 모든 ItemIndex가 없어지면 indexes 배열도 반환할 수 있게 검토한다. active lookup/iterator 및 반환 스냅샷의 참조 안전성은 유지한다.
4. 장기간 유지되는 컨테이너의 고수위 메모리만이 아니라 rebuild allocation, GC, list monitor 점유 및 CPU를 함께 비교한다. 메모리를 아끼려다 연속 아이템 획득/소모가 느려지는 방식은 금지한다.

### C. 중복 키 저장 및 다중 조회

- 기존 unique key 직접 item 참조는 유지한다. 동일 키가 2개 이상일 때 Multiple+ArrayList를 소형 item 참조 배열 또는 다른 기존 내부 compact 표현과 비교한다. 별도 per-item 링크를 무조건 추가하지 않는다. 실제 중복 키 분포 및 삽입/삭제 비용으로 결정한다.
- 기존 inventoryOrder에 따른 첫 아이템, 중복 키 순서, shuffle 결과, 다중 키 결과 정렬 및 dedup을 그대로 유지한다. 순서가 필요한 bucket을 swap-remove로 임의 변경하지 않는다.
- selectKeys의 임시 집합/결과 목록은 실제 호출 빈도가 높은 경우에 한해 작은 키 개수 fast path 등으로 감소시킬 수 있다. 기존 결과 배열이 호출자에게 독립적으로 전달되는 계약을 깨거나 공유 scratch가 재진입/동시 호출에서 덮어쓰이게 하지 않는다.
- 필요 이상의 snapshot/정렬/검색을 제거하되 필터가 mutable item 상태를 평가하는 시점과 순서는 보존한다. mutable predicate를 두 번 평가해 결과를 다르게 만들지 않는다.

### D. 소유권 및 영속 안전성

- 기존 inventoryLinkOwner/OWNER CAS, intrusive 링크, size, inventoryOrder, snapshot publication과 list monitor 규약을 그대로 유지한다. CWorld 직접 조회가 실패했다고 해당 ID가 인벤토리에 없다고 판단하면 안 된다.
- 아이템 ID, template, description, template bless/type/kind 변경 및 detached setter 경쟁 시 갱신/무효화를 전수 검증한다. distinctTemplateClasses와 첫 탄약 캐시의 기존 무효화 계약을 보존한다.
- claim/replaceDetached/addAll/Pop/clear/serialization/shuffle의 호출과 순서, 실패 rollback 유지. 잘못된 객체를 반환하여 거래·강화·제작에서 다른 아이템이 소모되는 일은 없어야 한다.
- existing monitor 밖으로 임의로 mutable 링크를 노출하거나 monitor 안에서 외부 callback/SQL/패킷 송신을 수행하지 않는다. 새 lock/worker/queue 금지.
- dirty candidate rows, revision, LastStatus, CacheD receipt, 장비/기간제 아이템 상태 및 DB 스키마를 변경하지 않는다. 이전 dirty inventory, item time, periodic item, 탄약 및 set item 최적화와 중복 적용 금지.

## 4. 필수 독립 검증 — 구현 담당자 실행

1. **기준 고정:** 실제 최신 통합 SRC와 Git SHA/ZIP SHA256 확인. CItemList의 전 호출부 및 기존 반영 사항 조사. Java 21 실제 전체 의존성 컴파일, 기존 회귀 및 변경 전후 비교.
2. **검색 등가성:** 모든 ItemKey, 미존재 키, 동일 키 1/2/다수, 같은 ID 및 다른 template ID, description 중복, template/instance bless 차이, type/kind 경계 및 예외 값, 수량 0/음수 등 기존 처리, 장착/비장착 필터, 강화 조건, 제작 재료, 첫 탄약, 광원, 다중 ID/중복 ID 요청을 비교한다. 반환 객체 identity, 첫 선택, 순서, 배열 결과, null/empty 및 수량이 모두 동일해야 한다.
3. **용량 및 수명:** 인벤토리 size 0~16 전 구간, 생성/해제 threshold 반복, 대량 증감(실제 최대 용량과 별도 stress 포함), 여러 키 인덱스 구축 후 소형 복귀, clear/재사용/shuffle, 창고 및 바닥 인벤토리 생성·정리. 인덱스 반환 후 조회 및 재구축에서 누락/stale 참조가 없어야 한다. 실제 Trove 구현의 capacity/rehash/compact를 확인한다.
4. **동시성:** 조회와 추가/삭제/소유권 이전, template/객체 ID 변경, detached setter/claim publication, registry 등록 전후, 객체 ID 재사용, login 교체, snapshot 순회 중 삭제/추가, replaceDetached 실패/rollback. 재현 가능한 deterministic test 및 다중 스레드 stress를 실행한다. 잘못된 owner/item 반환, 중복 링크, 교착, iterator 오염 0건.
5. **거래/영속 통합:** 실제 MySQL/CacheD에서 일반 소모/강화/제작/거래/창고 이동/개인상점/상점 판매, receipt preimage/commit/rollback/ACK 유실·재접속·재시작을 비교한다. 잘못된 선택, 아이템 복사/유실/중복 소모, dirty 후보 누락 및 저장 차이 0건. 기존 패킷과 게임 효과를 인게임에서 비교한다.
6. **A/B 벤치마크:** 동일 Java 21/JVM/GC/하드웨어/소스 기준. 실제 인벤토리 크기/키 중복 분포 및 검색·추가·삭제 비율을 먼저 계측한다. 작은 NPC/바닥 인벤토리, 일반 유저, 대형 창고, 많은 종류별 검색, 잦은 획득·소모와 대량 이동, threshold 왕복, 높은 중복 키를 포함한다. 1,000/5,000 세션과 총 10만/100만 아이템의 별도 stress(실제 지원 용량/운영 분포와 구분), 장시간 soak를 수행한다. 동일 부하 최소 5회 반복, 중앙값 및 worst case 기록.
7. **필수 측정치:** JOL/heap histogram/retained heap(검색 인덱스 수, backing 배열 용량, Multiple/ArrayList 객체 수), JFR allocation/GC/monitor contention, 인덱스 build/rebuild 빈도 및 시간, 개별 검색/추가/삭제 ns/op, 전체 게임 CPU/처리량 및 p95/p99 지연, DB/저장 오류. 검색 속도와 mutation 비용을 각각 보고한다. 저빈도 키의 직접 탐색 전환이 고부하에서 비용을 증가시키면 유지하도록 재조정한다.
8. **합격 기준:** 기존 검색 결과와 게임/DB/동시성 회귀 0건, 고빈도 검색과 전체 게임 처리 성능의 의미 있는 하락 없음, retained heap 또는 실제 CPU/할당 절감이 입증된 구성만 채택한다. 미수행 테스트와 실측 한계를 명시하고 핵심 검증 미통과 시 운영에 적용하지 않는다.

## 5. 예상 효과와 제한

인덱스가 많이 만들어진 뒤 아이템이 감소하는 인벤토리, 중복 키가 많은 인벤토리에서 불필요한 상주 배열·컨테이너·참조 및 mutation 갱신을 줄일 가능성이 있다. 이미 인덱스를 거의 만들지 않는 작은 인벤토리에는 이득이 작다. 현재 방식이 더 빠른 검색은 유지한다. NC와 동일한 구조라고 과장하지 않고, 실제 NC의 기존 연결 구조 검색을 참고한 Java 적응안으로 진행한다.

이번 커밋은 보고서 한 개만 추가한다. 생산 소스 변경/성능 측정/전체 검증은 수행하지 않았다.

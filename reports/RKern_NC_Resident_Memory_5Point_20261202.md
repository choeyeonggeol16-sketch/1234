# RKern / NC 구조 대조: 상주 메모리 5개 개선 작업 지시서

작성일: 2026-12-02 (KST)

## 기준 및 범위

- RKern: `rkern/npc-hate-memory-20261202`, [478294e](https://github.com/choeyeonggeol16-sketch/1234/commit/478294e11cbdfed590a511195404f0cacef7c067). 기존 b71fbe1의 스폰 생성 전 위치 검증을 포함하고 그 위에 장비 카운트다운 통합 커밋이 1개 추가된 상태.
- NC 참조: Open_LU4_L2OFF 복원 소스 [abbb2e5](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e). 공개 복원 소스에서 확인한 구조와 RKern 전용 최적화 제안을 구분한다.
- 이미 처리된 HateInfoList, NPC 인벤토리 지연 생성, 이동 기록 경량화, 컴패니언 회복, 장비 타이머, 스폰 위치 검증은 다시 수정하지 않는다. 누수 추적은 이번 범위에서 제외. 소유권 항목은 상주 강한 참조 구조 개선이며 실제 메모리 누수 확정 판정이 아니다.
- 기존 게임 동작과 CIO/소유 실행 구조, CacheD 저장·영수증·롤백, 월드 SmartID 및 AOI 정합성을 유지한다. 신규 워커/큐, 전역 락, 주기 청소 작업, 불필요한 데이터 래퍼를 추가하지 않는다.
- 이 문서는 정적 소스 대조를 기반으로 한 구현 지시서다. 생산 Java 수정, 전체 저장소 호출부 완전 열거, JDK21 전체 컴파일, JOL/힙 실측, 인게임 검증은 아직 수행하지 않았다. 구현 시 고정 기준 SHA가 아니라 작업 브랜치의 실제 최신 소스에서 변경 여부를 재확인한다.

## P1. 동적 NPC 상점 필드를 L1NpcShopInstance로 이동 — 먼저 적용 가능한 항목

### 확인한 코드
[L1NpcInstance.java L2783–2886](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L2783-L2886): 모든 NPC가 volatile 판매/매입 리스트 참조 2개와 상점 이름 참조 1개를 보유한다. 리스트 자체는 이미 필요 시 생성되므로 모든 NPC에 리스트 객체 2개가 생긴다는 의미는 아니다.

[NpcShopManager.java L224–245, L262–314](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/shop/NpcShopManager.java#L224-L314): spawnOne에서 CObjectDB.CreateNPC 결과를 기존 L1NpcShopInstance로 캐스팅하며, refillOne 역시 이 타입만 허용한다. 따라서 동적 상점 데이터를 소유할 기존 클래스가 이미 있다. [L1NpcShopInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1NpcShopInstance.java)는 현재 _state만 별도로 가진다.

[L1Character.java L2569–2573](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/L1Character.java#L2569-L2573): disposeShopInfo 기본 no-op, getSellings/getPurchasings 기본 null. [L1PcInstance.java L2154–2161](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L2154-L2161)는 개인상점 상태를 별도 구현한다. [DynamicShopStorage.java L146–220](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/shop/dynamic/DynamicShopStorage.java#L146-L220)는 L1Character 다형성과 NPC 목록을 사용한다.

### 작업 지시
1. _sellings, _purchasings, _shopName 및 실제 동적 상점 전용 find/update/set/add/dispose/get 메서드를 기존 L1NpcShopInstance로 이동. 기존 필드의 volatile 의미, null/빈 리스트 구분, 리필의 전체 리스트 교체, 매입/판매 재고 업데이트 순서 보존.
2. 일반 NPC의 getSellings/getPurchasings/disposeShopInfo는 L1Character의 기본 계약을 이용. 다른 상점 전용 호출은 전체 소스 검색 후 동적 상점 타입을 명확히 검증하고 호출. NpcShopView, NpcShopManager, NpcShopSettlement, DynamicShopStorage, 패킷/HTML 상점 진입 및 로그아웃/삭제 경로를 확인한다.
3. 이미 존재하는 L1MerchantInstance/일반 상인, 캐시 상점 및 PC 개인상점의 별도 거래 경로에는 변경하지 않는다. _spawned 목록이나 DB 메서드 시그니처의 변경은 타입 검증에 필요한 최소 범위에서만 시행. 별도 ShopData 객체 생성 금지.
4. 일반 몬스터에서 필드 3개를 제거한 실제 shallow size가 줄었는지 JOL로 확인. 압축 참조 4B 가정 시 필드 합 12B, 5만 NPC 기준 약 0.6MB 원시 필드 합(실제 정렬에 따라 다름).

### 합격 조건
동적 상점 생성/리필/판매/매입/품절/삭제/재생성, 동시에 거래와 리필, DB 재시도 후 재고 일치. 일반 상인·캐시 상점·PC 개인상점 무변경. 일반 몬스터에 상점 리스트/상점 이름 인스턴스 필드 없음.

## P2. CDesirePQ 단일 욕구 인라인화 — NPC 배열 3개 절감

### 확인한 코드
[CDesirePQ.java L64–147](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/npc/ai/CDesirePQ.java#L64-L147): 객체 생성 시 states byte[4], targetIds int[4], values float[4]가 즉시 생성된다. 생성자는 PS_MOVE_AROUND(5)를 1개 넣는다. PQ 자체는 ensure에서 지연 생성되고 clear에서 제거된다. boosted, attackPayload, skill payload는 이미 필요 시 할당.

[NC DesirePQ.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/DesirePQ.h#L19-L80), [DesirePQ.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/DesirePQ.cpp#L52-L155): vector 기반 priority queue 및 독립 absolute desire를 확인했다. 아래 단일 슬롯 최적화는 Java 배열 헤더 절감을 위한 RKern 적응이며 NC가 동일 인라인 구조를 사용했다는 주장이 아니다.

### 작업 지시
1. 평범한 단일 욕구는 primitive state/target/value와 필요한 플래그를 PQ 내부에 직접 저장한다. size=0/1일 때 기본 배열 미할당. 두 번째 서로 다른 일반 키가 들어오거나 단일 욕구가 현재 인라인에서 지원하지 않는 특수 attack/skill payload를 필요로 할 때 기존 heap으로 승격. 기존 배열 초기 용량 4와 증설 정책 유지.
2. 기존 저장소를 바꾸는 모든 경로를 검토: addValue/addSkillValue, findKey/findSkillKey, putAttackPayload, activateTop/findTopRunnableIndex, makeHeapIfDirty/siftDown/swapSkillPayload, pruneHardInvalidAttackTargets, decay, addMoveAround, removeKey/removeAll/removeAt, randomize, ensureCapacity, boostExecutedAttack. [addValue L1101–1152](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/npc/ai/CDesirePQ.java#L1101-L1152), [removeAt·ensureCapacity L1669–1778](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/npc/ai/CDesirePQ.java#L1669-L1778).
3. 승격 시 기존 단일 원소의 state/target/value/boost/선택 키를 복사하고, 특수 payload와 ordinary heap의 인덱스 정합성을 유지. 초기에는 한 번 승격한 PQ를 clear/소멸까지 유지해 왕복 할당을 방지한다. 재축소는 별도 측정 결과가 유리할 때만 검토. 승격된 모든 PQ에 추가 필드 비용이 생기므로 단일 욕구 비율과 실제 총 heap 감소를 측정한다.
4. -1.0f immediate 슬롯의 독립 우선순위, 0값 공격, 중복 키 누적·포화, 동점 선택 순서, 5초 decay, boost, skill ID를 포함한 키, blocked ATTACK과 랜덤워크 fallback, 예약 반환 유지. DesirePqSize=50은 hard cap이 아니므로 50 초과도 보존. 랜덤워크 3~6칸/6초 휴식, 길막 시 타겟 선택·공격 전환을 변경하지 않는다.
5. 기존 샤드 실행 경계 유지. per-tick 할당, 추가 락, 욕구마다 객체 생성 금지.

### 기대 효과 및 합격 조건
일반 64-bit HotSpot 압축 클래스 포인터/참조, 8B 정렬 가정: byte[4] 24B + int[4] 32B + float[4] 32B = 88B. 인라인 필드 증가분을 차감해야 한다. 5만 PQ가 모두 미승격이라면 제거 배열 총 4.4MB(순절감은 이보다 작음); 실제 이득은 생성·승격 비율, 추가 필드 및 레이아웃 실측에 따름. 미승격 PQ에는 배열 3개가 없어야 한다.
원본/수정 동일 이벤트 시퀀스로 빈 큐, 단일/복수, immediate, 중복 공격, skill payload, boost/decay, 동점, 50초과, remove/reset, 길막·이동·사망/부활의 선택 결과와 부수 효과를 비교. 충분한 반복 부하에서 AI tick CPU 및 할당률 악화가 없는 경우만 채택.

## P3. 아이템 소유권을 ID 기반으로 전환 — 권한/트랜잭션 별도 검증

### 확인한 코드
[NC Item.h L420–428](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.h#L420-L428): CItem의 m_ContributeDataID는 CSmartID, m_ItemOwnerId는 int32_t다. [Item.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L1250-L1365)에서 소유 ID 초기화 및 기여 데이터가 사용되는 경로를 확인했다.

[RKern L1ItemInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L1578-L1631): _itemOwner는 volatile PC 참조이며 기간 만료 시 반환만 null로 한다. _itemOwnerUntilNs=0은 무기한, startItemOwnerTimer는 10초. SetContributeData는 기존 소유권을 지우고, setItemOwner/startItemOwnerTimer는 기여 데이터를 지운다. _bonusitemOwner와 공개 _cha도 PC 참조. _owner는 이 클래스 내부에서 선언만 확인됨(L1035).

[CContributeData.java](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/item/drop/CContributeData.java): 현재 기여도는 이미 ID 배열을 사용하고, synchronous routing 중의 primary PC 참조는 종료 시 제거한다. 기존 구현을 다시 만들지 않는다.

실제 호출:
- [플레이어 CGetItemAction L252–264](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/character/action/CGetItemAction.java#L252-L264): 기여도 확인 후 owner ID 비교, 다른 소유자이면 현재 owner의 파티 멤버십 확인, 불허 메시지 623.
- [NPC CGetItemAction L525–540](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/npc/ai/action/CGetItemAction.java#L525-L540): 컴패니언 주인 ID와 아이템 소유자 ID 비교. 소유자 null이면 허용.
- [CUserInventory L413–424, L461–478](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L413-L478): _cha는 DB 복원/인벤토리 삽입 전 소유자 설정과 실패 시 이전 상태 복구에 실제 사용됨.
- [CInventory.java](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/inventory/CInventory.java#L887-L910): 이동·기여도 해제·_cha 초기화·좌표 롤백과 연관됨.
- [CWorld.java L188–202](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/CWorld.java#L188-L202): 이미 smartIdOf/findObjectBySmartId 존재. [L1PcInstance L626–635](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L626-L635): 실제 거래 세션은 socket + session stamp를 검사한다.

### 작업 지시
1. _itemOwner는 ID 중심 권한 상태로 전환. ID 0과 기간 만료를 명확히 구분하고, 플레이어/컴패니언 줍기, SameGroundLootRights, 기여도 전환, 드롭/획득/스택 병합의 모든 호출을 수정. 소유권 활성 여부는 온라인 객체 조회 성공 여부와 별개로 판단한다. 조회 실패나 재로그인/ID 재사용 때문에 보호된 아이템이 즉시 아무에게나 개방되면 안 된다.
2. 기존 직접 참조는 특정 객체 세대까지 구분한다는 점을 고려. 단순 int ID가 기존 의미를 유지하는 호출에만 사용하고 세대 구분이 필요한 곳은 기존 CWorld SmartID 또는 검증된 session stamp를 사용. 오프라인 소유자의 파티 권한과 재로그인 동작은 원본 대비 확인; 소유자 부재 처리 정책을 임의로 변경하지 않는다. 불확실하면 그 경로의 전환은 보류하고 명시한다.
3. owner ID와 deadline, contributeData가 다른 시점의 상태로 관측되지 않도록 기존 아이템 소유 실행/전송 경계 안에서 일관되게 전환. 무기한 권한, 10초 만료, 만료 직후 재할당 경쟁을 검사. 새 아이템별 락·타이머·청소 큐·권한 객체 생성 금지.
4. _bonusitemOwner, _cha, _owner는 서로 다른 역할로 취급. 공개 _cha의 필드 읽기/대입 전부 검색(복원, 영수증 재적용, 아이템 사용, 거래/창고/펫/상점). 아이템 소유자 접근을 기존 소유 인벤토리/검증된 ID 접근으로 옮기되 CacheD 성공·실패·재시도·롤백에서 원래 값을 복구한다. _bonusitemOwner 역시 사용처별 이벤트 대상·재접속 의미 확인 후 ID로 이동. 반사/직렬화까지 확인해 사용되지 않는 _owner만 제거.
5. ID를 해석할 때 실제 요청 PC와 현재 소유 인벤토리 아이템 동일성/세션 확인을 생략하지 않는다. 매 아이템 처리마다 불필요한 월드 조회를 추가하지 말고 이미 전달되는 actor를 우선 사용한다. int ID가 4B 참조를 대체하면 shallow size 감소가 없을 수 있으며, long SmartID는 오히려 증가할 수 있다. 참조 그래프와 CPU를 함께 비교한다.

### 합격 조건
일반/파티/컴패니언 루팅, 10초 전후·무기한 소유, 동일 ID 재등록, 로그아웃/재로그인, 파티 해체/탈퇴, 기여도와 레거시 소유권 교체, 소유권 다른 스택 병합 금지, 바닥/인벤토리/창고 왕복, 거래 성공/실패, CacheD ACK 유실/재시도/롤백, 영수증 재적용의 아이템·재화 보존. 기존 기여도 처리를 변경하지 않는다. 기존 direct-reference 의미를 입증하지 못한 필드는 강제 ID 전환 금지.

## P4. L1Object 위치 객체 지연 생성 — 대량 아이템에서 가장 큰 잠재 절감

### 확인한 코드
[L1Object.java L216–372](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/L1Object.java#L216-L372): 모든 L1Object가 new L1Location() 생성. L1ItemInstance도 이 클래스를 상속. getLocation()은 원본 mutable 객체를 반환하므로 공유 mutable 빈 위치 객체로 대체하거나 매 getter마다 새로운 복사본을 반환하면 동작이 달라진다. 클러스터 공개 좌표/terrain은 별도 필드이며 둘의 정합성이 필요.
[L1Location.java L30–101](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/L1Location.java#L30-L101)와 [L1Map.java](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/map/L1Map.java#L179-L181): 기본 위치의 null map은 이미 공유 singleton. 따라서 위치 객체 하나 절감으로 산정해야 한다.
[CInventory.java L368–380](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/inventory/CInventory.java#L368-L380), [L450–476](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/inventory/CInventory.java#L450-L476): 일반 인벤토리 추가 및 거래 입고에서도 item.setX/Y/Map을 호출한다. 이 호출을 그대로 두고 L1Object만 지연 생성하면 인벤토리 아이템이 결국 위치를 할당한다. [CInventory.java L887–1041](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/inventory/CInventory.java#L887-L1041)는 ground 이동·이전 좌표 복구도 수행한다.
[L1GroundInventory.java](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/inventory/L1GroundInventory.java#L31-L46): 실제 공개되는 객체는 타일 버킷이 아닌 아이템이며 좌표/AOI 동일성 검사가 있다.

### 작업 지시
1. 인벤토리/창고에 보관된 아이템이 실제로 좌표를 읽거나 변경하는지 모든 호출부 확인. 불필요한 기본값 좌표 기록만 제거하고 실제 의미가 있는 좌표(월드 아이템, 가구, 던지기/이동/드롭, 롤백)는 유지. CInventory의 공통 루틴을 단순 삭제하지 않는다.
2. 우선 L1ItemInstance에만 좌표 지연 생성이 적용되도록 기존 L1Object 생성 경로를 최소 변경하는 방안을 검토(예: 기존 생성자 기본 eager 유지, item만 lazy). 일반 PC/NPC의 movement hot path에 일괄적으로 새로운 락/할당을 유발하지 않는다. 위치 미생성 상태의 scalar getter는 기존 (0,0,null-map) 기본값과 예외 계약을 유지하며, getLocation()과 실제 좌표 write는 필요할 때 정확히 한 개의 mutable 위치를 생성. 공개 전에 위치 확정 및 안전한 게시를 보장.
3. 인벤토리→ground 시 item에 실제 좌표를 설정한 뒤 월드 등록/공개. ground→인벤토리 시 좌표를 버릴 수 있는지는 외부 참조/현재 이동 스냅샷/롤백/직렬화와 기존 scalar 좌표 동작을 확인한 후 결정한다. getLocation()이 이미 외부로 탈출한 경우 참조 동일성 파괴 금지. 먼저 never-ground 아이템의 위치 미할당만 달성해도 유효하다.
4. 아이템 위치 읽기 시점과 스마트 ID, clusterPosition, clusterTerrain, map instance identity, AOI 입·퇴장 순서 보존. 좌표가 필요한 아이템의 초기화 경쟁 방지에는 기존 소유권 경계 사용. shared mutable L1Location, 반복 임시 객체, 전역 락, 위치별 별도 wrapper 금지.

### 기대 효과 및 합격 조건
압축 참조/8B 정렬에서 L1Location이 24B라고 가정하면 위치 객체가 실제로 생략된 아이템 100만 개당 24MB(약 22.9MiB). 모든 아이템이 미할당이라는 보장은 없다. JOL 및 힙 인스턴스 수로 검증.
신규/DB복원/상점 구입/창고·거래 이동/수량 분할·병합, 드롭/줍기/가구/월드 공개, teleport/map instance 변경, 실패 롤백, getLocation() 직접 변경의 기존 결과 동일. 미공개 아이템의 위치 객체 수와 NPC 이동 처리량을 비교. 위치 지연 생성만 넣고 CInventory의 무의미한 위치 할당을 그대로 유지하는 패치는 목표 미달.

## P5. NPC 템플릿 데이터 중복 제거 — 실제 변경 가능한 필드 예외 처리

### 확인한 코드
[NC NPC.cpp L1079, L1170, L1936, L2048, L2516](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/NPC.cpp#L1170): CNPC가 m_pClassConst를 공유 복사하고 회복·속도·드롭 정의 등을 직접 참조. [NPC.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/NPC.h#L500)에서 CNPCClassConst 포인터 확인.
[RKern L1NpcInstance.java L424–488](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L424-L488): _npcTemplate을 이미 공유하나 nameId, 세 가지 aggro flag, lightSize는 초기화 시 복사. [L1869–1953](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L1869-L1953)에는 setter/getter가 남아 있다.
**제거 전 반드시 처리해야 할 예외:** [L1MonsterInstance.java L127–136](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L127-L136)의 도플갱어는 플레이어 이름을 setNameId로 복제한다. L1CompanionInstance L305와 L1SummonInstance L84/L148은 광원 크기 setter를 호출하며 특히 summon은 대상의 값을 복사한다. 무조건 템플릿 참조로 바꾸면 이름/광원이 바뀔 수 있다. [L1NpcInstance L728](https://github.com/choeyeonggeol16-sketch/1234/blob/478294e11cbdfed590a511195404f0cacef7c067/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L728)에는 이미 템플릿의 투명 인식 flag를 직접 읽는 분기도 있다.

### 작업 지시
1. 먼저 setAgro/setAgrocoi/setAgrososc의 전체 호출부와 override, 변신/재스폰/스크립트/GM 변경, DB 템플릿 reload 정책 조사. 초기화 외에 런타임 변경이 없는 flag만 getter를 템플릿 직접 참조로 변경하고 해당 필드 및 복사 제거. 템플릿 reload 중 기존 NPC에 값이 바뀌는 동작을 임의로 새로 도입하지 않는다.
2. 런타임 override가 필요한 nameId/lightSize는 삭제 대상이 아닌 별도 검토 대상. 기존 예외 클래스에 안전하게 한정할 수 있으면 그 클래스 또는 기존 런타임 상태에만 두고 기본값은 템플릿 직접 조회. 분리 구조가 오히려 모든 NPC에 새 객체/참조를 추가하거나 크기 감소가 없다면 현 상태 유지. null/빈 이름과 광원 0 override의 의미를 잃지 않는다.
3. CopyFrom, 변신/도플갱어 복원, 소환·컴패니언 생성, NPC 패킷 이름/광원, 선공/투명/변신 인식, 템플릿 reload 및 월드 NPC 이름 인덱스 CWorld.npcIdentityChanged 호출을 검증한다. 이름 ID만을 최적화하면서 표시 이름·이름 인덱스 동작을 바꾸지 않는다.
4. HP/MP, 랜덤 스탯, 경험치, 공격 보너스, sprite 등 실제 인스턴스 상태는 템플릿으로 치환하지 않는다. 필요하면 기존 flag 공간 활용을 측정하되 의미 보존이 우선이다.

### 합격 조건
기본 NPC와 도플갱어, 변신 NPC, 컴패니언/소환수, 생성/부활/템플릿 교체에서 이름/광원/선공/타겟 판정 일치. 템플릿에 대한 인스턴스 write 금지. 단순 필드 합은 압축 참조 가정 시 nameId 4B+3 boolean+lightSize 4B=11B이나 실제 삭제 대상 및 정렬에 따른 절감량은 JOL로 결정한다. 5만 NPC 기준 shallow size가 실측 8~16B 감소할 때만 0.4~0.8MB 절감으로 보고.

## 권장 작업 순서와 공통 검증

| 순서 | 항목 | 근거 |
|---|---|---|
| 1 | P1 상점 필드 분리 | 기존 전용 클래스 확인, 비교적 좁은 변경 |
| 2 | P2 욕구 배열 단일 슬롯 | NPC당 배열 헤더 제거, 기존 AI 회귀 필수 |
| 3 | P3 아이템 소유권 ID | 소유권과 CacheD 거래·롤백을 별도 검증 |
| 4 | P4 위치 지연 생성 | 잠재 절감량 큼, 공통 좌표 호출 제거 및 AOI 검증 필요 |
| 5 | P5 템플릿 중복 필드 | 안전한 불변 필드만 선별, 실제 override 유지 |

각 단계는 독립적으로 구현/검증한다. 동일 JDK21 옵션, 압축 참조·클래스 포인터와 object alignment 확인 후 JOL ClassLayout 및 인스턴스 히스토그램/힙 비교. 5만 몬스터(미활성·랜덤워크·전투 혼합) 및 대량 아이템(실제 ground 비율 포함)의 retained heap, 객체/배열 수, JFR 할당률, GC 후 heap, AI tick/아이템 처리 CPU, p99를 기준 전후 동일 조건으로 측정한다. Java 전체 의존성 빌드 및 해당 생산 코드 기반 회귀 테스트, CacheD/DB 경계와 인게임 검증을 구분하여 보고한다. 기준에서 실제 이득이 없거나 안전성·처리량이 악화된 항목은 강제 적용하지 않는다.

최종 제출: 실제 변경 파일 목록, 원본/수정 비교, 테스트 결과, 실측 절감량, 미검증 항목. 이 보고서 자체는 코드 패치가 아니다.

# RKern / NC CreateOrAddItem — 중첩 아이템 병합 시 임시 객체 할당 제거

- 작성일: 2026-12-02 KST
- RKern 확인 기준: b71fbe106ca1f92ca7a914cde50af0312578a993
- NC 비교 기준: luannbr/Open_LU4_L2OFF@abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 범위: CInventory.CreateOrAddItem(int id, int count, ...)의 일반 중첩 아이템 생성 경로. 기존 스택에 합쳐질 경우 신규 L1ItemInstance와 그 내부 L1Location 할당을 제거한다. 신규 행이 필요할 때에만 객체를 생성한다.
- 상태: 설계 및 검증 지시서. production 코드는 이번 보고서에서 변경하지 않는다.

## 1. 실제 코드 대조

### RKern

- [CInventory.java 244~288](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/inventory/CInventory.java#L244-L288): 수량 및 template 조회 후 stackable이면 new L1ItemInstance(template,count)를 무조건 실행하고 AddItemToInventory(...,localNew=true)로 진입한다.
- [CInventory.java 368~421](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/inventory/CInventory.java#L368-L421): 기존 유효성 검사, 위치 초기화, 충전량, 시간제/연료, 축복 및 식별 상태를 초기화한 뒤 findMergeItem을 실행한다. 병합 가능하면 changeStackCount(target,count) 및 반환. 신규 ID 할당과 월드 등록은 이미 병합 실패 이후에만 실행한다.
- [L1ItemInstance.java 236~250](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L236-L250): 새 객체 초기화 및 template/count 설정.
- [L1Object.java 216~220](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/L1Object.java#L216-L220): 상속된 L1Location 객체도 생성한다.
- [CItemList.java 660~673](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/CItemList.java#L660-L673): 이미 class ID 기반 candidate 조회 및 호환성 검사로 임시 목록 할당 없이 첫 번째 병합 대상을 반환한다. 기존 인덱스를 재사용한다.
- [CInventory.java 1124~1146](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/inventory/CInventory.java#L1124-L1146): 일반 inventory와 ground의 병합 규칙이 다르다.

### NC

- [InventoryServer.cpp 3044~3084](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InventoryServer.cpp#L3044-L3084): CInventory::CreateOrAddItem(databaseId,itemClassId,amount)에서 GetByDBID(databaseId) 먼저 실행. 기존 CItem이 존재하면 AddAmount(amount)로 수량 갱신. 없는 경우에만 g_ObjectDB.CreateItem(itemClassId)를 실행한다.
- [Item.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp): 아이템 자체의 수량/속성/생명주기 관리.

NC에서 확인한 경로는 DB ID 기반의 기존 행 업데이트다. L1의 신규 보상 class ID/속성 기반 병합과 동일한 조건이라고 주장하지 않는다. 가져올 것은 **기존 행을 먼저 조회하고 필요한 경우에만 실제 아이템을 생성하는 실행 순서**다.

## 2. 구현 방침

### NC 역할 및 명칭 유지

CInventory.CreateOrAddItem, CItemList, CObjectDB, CItem 역할 및 AddAmount 계열 이름을 우선 사용한다. 기존 RKern CInventory와 CItemList는 이미 이 역할을 가진다. 별도의 ItemMergeManager, StackKey 객체, 임시 L1ItemInstance 풀, ThreadLocal 아이템, per-item map/record/래퍼, 신규 락/큐/스레드를 만들지 않는다. L1ItemInstance의 전역 이름 변경은 이번 좁은 최적화에 필수적이지 않으므로 하지 않는다.

### 단계 A: 일반 신규 스택만 무할당 fast path

1. 기존 synchronized CreateOrAddItem overload 경계, rejectPendingItemTransfer, count 범위, CObjectDB.GetItem(id), CUserInventory의 class ID 합계 제한을 그대로 유지한다. 기존 유효성 검사 순서를 바꿔 예외/반환 의미를 바꾸지 않는다.
2. stackable이고 일반 신규 생성이며 아래 초기화 조건이 정확히 표현되는 경우에만 새 객체 없이 후보를 찾는다. 우선 CUserInventory 등 일반 inventory 중 안전성이 확인된 경로로 제한한다. L1GroundInventory, warehouse replay, 특수 charge merge, 기존 실물 아이템 이동, receipt-guarded creation 등 다른 역할의 경로에 무조건 확장하지 않는다.
3. 기존 CItemList.GetMergeableStack의 primitive class ID 인덱스와 candidate 순회 방식을 재사용한다. template, 초기화된 축복/식별/충전량/remainingTime 등 필요한 값은 local primitive 또는 기존 template 참조로 전달한다. 별도 키 객체나 새 컬렉션을 만들지 않는다. 같은 class ID 후보가 여러 개면 원래와 동일한 순서 및 첫 호환 스택 선택 규칙을 유지한다.
4. 기존 병합 성공 시 changeStackCount(target,count)를 그대로 사용한다. CItem.AddAmount와 같은 역할이라고 해서 단순 setCount/AddAmount로 대체하면 안 된다. 기존 count cache, CItemList 무게 캐시, persistence dirty 상태, updateItem 패킷/CacheD admission, 실패 rollback이 연결되어 있다.
5. 병합 후보가 없거나 특수 초기화가 필요한 경우에만 기존 new L1ItemInstance(template,count) → AddItemToInventory 경로로 진행한다. 중복 ID 생성/월드 등록을 추가하지 않는다. 병합 실패/신규 행에서 기존 검색이 반복되는 부분은 정확한 사전검사가 보장되는 경우에만 후속 정리한다.
6. 임시 객체 할당 제거 외의 게임 동작 변경 금지. 원본이 첫 호환 대상의 수량 초과 시 예외를 발생시키는 경우 다른 스택으로 넘겨 결과를 바꾸지 않는다.

## 3. 병합 조건 — 반드시 원본과 동등

[L1ItemInstance.CanMergeStack 348~360](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L348-L360)은 다음을 모두 비교한다.

- 동일 item ID, 양쪽 stackable, 장착되지 않음.
- 식별, 내구도, 열쇠 ID, 강화, 축복, 속성 강화, 특수 강화.
- chargeCount, remainingTime, bless_level, bless_level2, item_level, package 여부.
- endTime, lastUsed, Hotel_Town의 null/값 동등성.
- CItemList 쪽의 양수 수량, incoming identity 제외, 원래 후보 순서.

신규 일반 스택의 실제 비교값은 **생성자 기본값이 아니라 AddItemToInventory 초기화가 끝난 시점의 값**이다. 특히 아래를 반드시 보존한다.

- 일반 생성 경로는 식별 인수와 관계없이 병합 직전에 setIdentified(true)로 설정한다. 기존 overload의 다소 특이한 의미를 이번에 고치지 않는다.
- ordinary 신규 stackable 경로의 withEnchant 인수는 기존 구현상 강화 레벨을 적용하지 않는다. 기본값 0을 그대로 비교해야 한다. 비중첩 경로는 다른 처리이므로 변경하지 않는다.
- 축복은 template.getBless()가 적용된다.
- GetInitialChargeCount(classId)는 20383이면 50, 아니면 template.getMaxChargeCount()를 반환한다.
- 광원은 template.getLightFuel(), 그 외는 template.getMaxUseTime()을 remainingTime으로 설정한다.
- endTime과 lastUsed는 신규 기본값 null이지만, InitializeNewItemLifetimeAndFuel의 특별 만료 초기화가 적용되면 달라진다.
- [L1ItemInstance.java 622~766](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L622-L766)의 특별 ID/Config/시간 계산은 모두 확인한다. SetDeleteTime은 60000L*minute, SetDeleteTime1은 20000L*minute을 사용한다. 현재 구현을 임의 교정하지 않는다. 시간이 붙는 아이템은 첫 단계 fast path에서 제외하고 기존 초기화/정확한 Timestamp 비교 유지. 제외 판정은 기존 만료 정의와 중복 불일치가 생기지 않도록 공통화 가능 여부를 검토한다.
- Warehouse.chargeMergeItem(id)는 별도 병합 정책이며 GameRandom.nextInt(5) 호출과 충전량 차감 순서가 존재한다. 일반 스택으로 취급하지 않는다. 특수 경로를 무할당으로 바꾸는 것은 별도 증명 후 진행한다.

## 4. 트랜잭션 및 동시성 제한

- [CInventory.java 319~337](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/inventory/CInventory.java#L319-L337) changeStackCount의 count cache 및 updateItem 실패 복구를 보존한다.
- [CInventory.java 423~448](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/inventory/CInventory.java#L423-L448): 진행 중인 CacheD transfer gate, equipment scope, replay 예외 및 incoming 유효성 정책 유지. 새 fast path에서도 기존에 두 번 검사되는 admission의 의미와 경쟁 조건을 확인한다.
- 기존 inventory monitor와 CItemList monitor의 취득 순서 유지. 후보 조회→수량 갱신 사이에 장착/삭제/이동/수량 변경이 가능한 모든 경로를 확인한다. 다른 소유자 inventory에 대한 참조로 잘못 병합하지 않는다.
- CacheD receipt preimage, 원자 지급, SQL 저장 필드, 거래/창고/바닥 드롭/줍기/보물상자 로직을 변경하지 않는다. 관련 경로가 동일 overload를 호출하면 기존 fallback을 유지하거나 동일 동작을 입증한다.
- Ground의 SameGroundLootRights, pending pickup, unsettled drop, CacheD.isWarehouseApplying 등은 일반 inventory와 다르다. 이번 단계에서 ground merge를 변경하지 않는다.
- 신규 ID 필요 시 기존 IdFactory, CWorld.storeObject, insertLinkedItem, 실패 정리 정책을 사용한다. 병합 성공 시 신규 ID 소비 및 세계 등록은 원본도 하지 않았으므로 개선 효과에 중복 계상하지 않는다.

## 5. 필수 회귀 검증

1. 원본/개선판의 실제 production 메서드를 Java 21로 컴파일하여 동일 입력/동일 상태 결과를 비교한다. 가능하면 전체 의존성 타입 컴파일 및 실제 게임 테스트를 수행한다.
2. 아데나/물약/화살/재료 등의 일반 스택, 0/음수/MAX_AMOUNT/초과 수량, 존재하지 않는 template, 신규 행, 여러 호환/비호환 스택, 같은 class ID의 축복·강화·식별·내구도·충전량·remainingTime·package·Timestamp·열쇠·특수 강화·Hotel_Town 차이 각각.
3. ordinary overload별 초기화 및 특수 ID(충전, 연료, 만료 시간, Config 의존) 분기 보존. 시간제 아이템과 특수 charge merge의 난수 소비 순서 및 실패 결과 동등.
4. CItemList 순회/인덱스의 작은 목록과 큰 목록 모두 검사. 최초 병합 후보 ID, count, count cache, 무게, dirty columns, 기존 패킷, CacheD 명령/receipt preimage 동등. 신규 행 ID 생성 및 등록 수 동일.
5. 동시 보상 지급/사용/삭제/장착/거래 요청/세션 종료, transfer pending, CacheD replay, admission 거부 및 updateItem 실패, rollback, 월드 등록 실패. 아이템 유실/복제/잘못된 수량/ID 중복/락 역순이 없어야 한다.
6. 사냥 보상, 자동 루팅, 상점, 일반 지급 등 실제 호출부 전수 조사. CInventory overload 중 어느 경로를 실제 사용하고 있는지 확인하고, 도달하지 않는 경로까지 절감으로 계산하지 않는다. 보물상자·특수 제작의 receipt-guarded 경로를 우회하지 않는다.
7. 동일 JVM, 동일 workload, warmup 후 5회 이상 A/B: 병합 hit 0/50/90/100%, 작은/큰 인벤토리, 여러 비호환 스택. throughput, CPU/op, allocation/op, GC 횟수 및 p99, SQL/CacheD admission 횟수 비교. 새 fast path의 hit는 L1ItemInstance/L1Location 직접 할당 0을 목표로 한다. JFR 또는 allocation profiler로 확인한다. miss fallback에서 성능 악화가 크면 조정한다.

## 6. 기대 효과 및 결과물

- 기존 스택 병합 1회당 불필요한 아이템 및 좌표 객체의 생성 경로를 제거한다. 실제 HotSpot allocation elimination 여부 및 객체 크기는 실측 전 확정할 수 없다.
- 사냥 보상과 일반 지급에서 해당 overload가 자주 호출된다면 GC allocation rate 감소가 기대된다. 실제 힙 상주량을 줄이는 최적화보다는 단명 객체 할당과 CPU/GC 부담 감소가 주목적이다.
- 실제 최신 기준이 b71fbe1 이후라면 최신 코드를 우선하고 이 문제가 이미 해결됐는지 확인한다. 필요한 CInventory/CItemList/L1ItemInstance 변경만 적용하며 신규 클래스를 만들지 않는 방향으로 진행한다.
- 현재 보고서는 소스 대조 및 구현 지시만 완료했다. 최신 브랜치 전체 호출부, 실제 MySQL/CacheD, 타입 컴파일, allocation/CPU 성능 실측은 아직 수행하지 않았다.

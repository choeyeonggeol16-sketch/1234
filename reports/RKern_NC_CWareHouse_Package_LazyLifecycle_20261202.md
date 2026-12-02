# RKern / NC CWareHouse — 선물 창고 지연 생성 및 수명 관리

- 작성일: 2026-12-02 KST
- RKern 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인)
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e
- 목표: 이미 적용한 창고 아이템 지연 로딩에 이어, 선물 창고 객체 자체를 필요할 때만 생성하고 안전한 수명 종료 시 반환한다.
- 범위: 선물 창고의 생성·접근·로딩·반환 및 해당 호출부. 기존 선물 지급, 계정 단위 소유권, DB 테이블, 아이템 지급 원자성 및 게임 동작을 보존한다.
- 이번 커밋은 구현 및 검증 지시 보고서만 등록한다. production 소스 변경 금지.

## 1. NC 실제 구현

- [L2Server/User.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L1630-L1645): User의 economy 상태는 초기화 시 nullptr이다.
- [L2Server/UserSocketHTMLCmd.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocketHTMLCmd.cpp): 창고keeper와 상호작용할 때 CWareHouseWithdraw를 생성하고 기존 economy 상태를 정리하는 실제 경로가 존재한다.
- [L2Server/WareHouse.cpp 951~995](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/WareHouse.cpp#L951-L995): CWareHouseWithdraw의 생성자는 User/NPC의 identity와 창고 종류를 설정하며 상호작용 객체의 수명을 관리한다. [1086~1178행](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/WareHouse.cpp#L1086-L1178)의 SendList는 NPC/User 유효성과 중복 작업을 검사하고 db.RequestLoadWareHouseItems를 호출한다.
- [L2Server/UserItem.cpp 9295~9430](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserItem.cpp#L9295-L9430) 및 [DB.cpp 5195~5200](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L5195-L5200): RequestPackageSend는 소포 입력을 검증하고 CacheD에 RequestPackageSendToTarget을 전달한다.
- [CacheD/CacheSocket.cpp 9781~9896](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/CacheSocket.cpp#L9781-L9896): 동일 계정의 다른 캐릭터인지 검사한 후 발신 캐릭터 inventory와 수신 캐릭터 CharWarehouse를 GetWareHouse(..., true)로 확보하고 CWareHouse::GetPackage를 호출한다. 두 창고 락 순서도 관리한다.
- [CacheD/WareHouse.cpp 6668~6765](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/WareHouse.cpp#L6668-L6765): GetPackage의 실제 아이템 이전/rollback 관련 처리.
- [CacheD/User.cpp 470~509](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/User.cpp#L470-L509): INCLUDE_WAREHOUSE 조건에 따라 inventory, 일반 창고, manor, mail 창고 객체를 설치한다. [3383~3422행](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/User.cpp#L3383-L3422)의 GetWareHouse는 ItemsLoaded 검사 후 필요할 때 LoadItems를 수행한다.

따라서 NC도 CacheD의 창고 객체 자체를 항상 지연 생성하는 것은 아니다. 다만 게임 서버 User마다 RKern과 같은 별도 선물 창고 인벤토리를 생성하는 구조가 아니라, 기존 창고 데이터 소유자와 필요할 때 생성하는 상호작용 객체를 분리한다. NC 소포는 동일 계정의 캐릭터 간 배송이며 수신자의 일반 창고로 지급한다. RKern의 운영자 선물 창고와 의미가 다르므로 DB/소유권/지급 정책까지 복제하지 않는다.

## 2. 최신 RKern의 실제 상태

- [L1PcInstance.java 792행, 944행](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L792-L944): final L1DwarfForPackageInventory _dwarfForPackage 및 PC 생성 시 new L1DwarfForPackageInventory(this).
- [L1PcInstance.java 1377~1378](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L1377-L1378): getter는 미리 생성한 객체를 반환한다. [1859~1868행](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L1859-L1868): 로그아웃 중 일반 창고 세션 lease 반환 후 선물 창고 clearItems를 별도로 실행한다.
- [L1DwarfForPackageInventory.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1DwarfForPackageInventory.java): Warehouse 상속, owner PC 참조, getName()은 accountName, PACKAGE_ROWS 저장/로드, character_package_warehouse 테이블. present()는 운영자 선물 지급 SQL 경로.
- [Warehouse.java 33~105](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/warehouse/Warehouse.java#L33-L105): Warehouse 생성 시 CItemList와 unmodifiableList view를 생성한다. itemsLoaded, retired, cacheSessionLease, pendingLoad 상태와 prepareLazySession이 이미 존재한다. 따라서 선물 창고의 eager 생성은 빈 창고 객체 외에 내부 목록 및 view 등의 상주 비용도 발생시킨다.
- [Warehouse.java 128~186](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/warehouse/Warehouse.java#L128-L186): 기존 lazy load ticket, session identity 검증, readLazySnapshot 및 PACKAGE_ROWS의 detached snapshot 로딩 지원이 존재한다.
- [WarehouseManager.java 23~110](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/warehouse/WarehouseManager.java#L23-L110): 기존 CacheD ordered lane 기반 RequestLoadItems가 중복 SELECT를 방지하고 CIO completion으로 재개한다. [221~280행](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/warehouse/WarehouseManager.java#L221-L280): 일반/엘프/특수/부가 창고의 세션 lease bind/release 및 cache 관리가 이미 구현되어 있다.
- [CUserSocket.java 2974~3225](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L2974-L3225): 창고 view generation, 접근 검증, pending load, 목록의 item identity, close 및 세션 정리 경로가 존재한다.
- warehouse-lazy-load-20261201, clan-warehouse-lazy-load-eviction-20261201 및 npc-hate-memory-20261202 브랜치의 L1PcInstance에도 선물 창고 eager 생성이 남아 있음을 확인했다. 이미 적용된 일반/혈맹 창고 지연 로딩을 다시 구현하는 작업이 아니다.

## 3. 구현 지시 — NC 명칭과 기존 소유 구조 활용

1. L1DwarfForPackageInventory는 기존 Warehouse 계열의 명칭과 NC CWareHouse 책임에 맞춰 CPackageWareHouse 등으로 정리한다. CPackageWareHouse는 L1 선물 전용 적응 이름이며 NC에서 동일 클래스가 확인된 것은 아니다. 실제 창고 접근에는 GetWareHouse/ItemsLoaded/LoadItems/RequestLoadItems 등 기존 NC 명칭을 유지한다. 별도 관리자·큐·스레드·타이머·락·불필요한 wrapper를 추가하지 않는다.
2. PC 생성자에서 선물 창고의 eager new를 제거한다. 선물 창고를 사용하지 않는 PC는 해당 객체, CItemList 및 read-only view를 보유하지 않도록 한다. 단순 조회·로그아웃·캐릭터 정보 로딩·일반 창고 접근 때문에 새 선물 창고가 생성되면 안 된다.
3. 최신 전체 SRC에서 getDwarfForPackageInventory, L1DwarfForPackageInventory, _dwarfForPackage, PACKAGE_ROWS, character_package_warehouse, prepareLazySession, RequestLoadItems 및 선물 지급/수령/창고 패킷/로그인/로그아웃/무인상점의 모든 호출부를 전수 조사한다. 현재 로그인 중 수행하는 lease 준비와 선물 존재 여부 알림을 실제 확인하여, 객체 생성과 SQL 로딩을 분리한다. getter를 무조건 lazy new로 바꾸는 것만으로 완료하지 않는다.
4. 기존 WarehouseManager, Warehouse 및 CUserSocket view/session lease를 재사용한다. 실제 선물 창고 접근이 승인된 경우에만 해당 계정/캐릭터 세션에 맞는 창고를 bind하고 RequestLoadItems를 통해 CacheD ordered lane에서 detached SQL을 읽는다. 이미 사용 중인 객체는 중복 생성하지 않는다. SQL을 CIO owner 또는 창고/session monitor 안에서 실행하지 않는다.
5. 기존 선물 창고가 계정 단위라는 사실을 유지한다. 다른 캐릭터·재접속·이전 세션 및 GM 선물 지급과 경합할 때 동일 아이템의 중복 snapshot/중복 출금/유실이 발생하지 않도록 기존 account persistence key, session lease 및 CacheD receipt fence를 활용한다. 선물 지급 present()의 기존 DB 동작, 지급 수량, row ID, 아이템 옵션 및 중첩·비중첩 수령 정책을 유지한다.
6. 선물 창고 닫기, 이동/범위 이탈, NPC 변경, 로그아웃, 무인상점, reconnect 시 기존 view generation 및 소유권을 이용해 정리한다. 닫았다는 이유로 진행 중인 DB load/receipt/불명확 COMMIT/ACK replay가 참조하는 창고나 아이템을 즉시 제거하면 안 된다. 기존 CacheD idle fence와 lease 기반 반환 경로를 활용하여 pending 작업이 끝나고 안전할 때 world 등록 및 메모리 참조를 정리한다. 이미 retire된 창고에 대한 stale 참조는 쓰기 불가. 필요한 경우 닫기 시 회수를 보류하고 검증된 세션 종료 반환을 우선한다.
7. 정상 수령 및 선물 추가 시 cache 일관성, empty snapshot과 unloaded 상태 구분, load 실패/거절/취소/예외 후 재시도, 이전 session/warehouse view의 늦은 completion 차단, world item identity 보존을 검증한다. 기존 LoadItems와 receipt 실행 순서를 바꾸지 않는다.
8. 선물 창고가 열린 후 기존 공개 API의 의미, 아이템 목록/수량/패킷, DB 컬럼/테이블, 운영자 지급 명령, 제한 및 오류 메시지를 동일하게 보존한다. 기존 일반·혈맹·특수·엘프 창고의 동작은 수정하지 않는다.

## 4. 수정 후 작업자가 직접 검증

- 최신 전체 SRC 참조 전수 검색, NC 명칭 적용 후 구형 클래스/메서드 호출 제거 확인 및 Java 21 전체 의존성 타입 컴파일.
- 로그인 후 선물 창고 미사용 PC에서 객체/내부 목록/조회가 새로 만들어지지 않는지 확인. 최초 열기, 동시 첫 열기, 반복 열고 닫기, empty/대량 선물, 창고 view 변경, 실제 수령, 접근 거절 및 SQL 실패/재시도.
- 동일 계정 다른 캐릭터/동시 접속 정책, 운영자 선물 지급과 수령 동시 실행, 이전 캐릭터의 load completion 및 receipt, 로그아웃/재접속/무인상점, pending load/receipt 중 close, stale reference, 서버 종료 및 재시작을 실제 검증한다.
- 기존 CacheD transaction의 admission/commit 실패, ACK 지연·손실, receipt replay, 불명확 COMMIT, 일괄 선물 및 중첩 아이템 처리, 중복 ID/world 등록, DB 보존과 재접속 후 수령을 테스트한다. 아이템 유실/복제/잘못된 계정 지급 0건.
- 기존 개인/혈맹/부가 창고 및 로그인/로그아웃 회귀를 직접 실행하고 가능하면 실제 MySQL 및 인게임에서 선물 지급·수령을 확인한다. 환경이 없으면 production 기반 테스트를 직접 실행하고 미검증 항목을 명시한다.
- 동일 JDK21에서 원본/개선 A/B 최소 5회. PC 1/100/1024/5000, 선물 창고 미사용/일부 사용/반복 접근. retained heap, 생성 객체 수, DB SELECT 수, CPU/op, p99, CacheD pending 작업 수 및 close 이후 참조 제거 시점을 측정한다. 5,000명 미사용 시 선물 창고 인스턴스 5,000개 및 그 내부 객체 제거가 구조적 목표이며 실제 바이트 절감량은 실측한다.
- 실제 변경 파일/commit, 실행한 테스트 명령·결과·성능 수치·미검증 항목을 제출한다. 테스트 계획만 제출하고 검증 완료로 보고하지 않는다.

이번 커밋은 보고서 등록만 완료한다. 실제 소스 수정, 전체 호출부 전수 조사, 전체 빌드, MySQL/인게임 및 성능 검증은 아직 수행하지 않았다.

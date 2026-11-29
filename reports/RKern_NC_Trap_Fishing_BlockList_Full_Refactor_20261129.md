# RKern NC식 함정·낚시·차단 목록 전체 리팩토링 및 오류 수정 지시서

작성일: 2026-11-29 KST. [RKern 최신 기준 d8196ec](https://github.com/choeyeonggeol16-sketch/1234/tree/d8196eca6ba61cc47dd13bb377ca085ab2366833), NC 공개 OFF 복원 기준 abbb2e5.
**사용자 확정 범위: 1. 함정, 2. 낚시, 3. 차단 목록 모두 작업. NC 실제 클래스/메서드 및 책임을 대조하고, 기존 L1 게임 동작과 패킷, 기존 CIO/CacheD 실행 구조는 보존한다. 단순 이름 이관으로 완료 처리 금지. 실제 버그 재현·수정·회귀 검증까지 진행한다.**
이번 커밋은 보고서만 추가한다. 구현 담당자는 작업 시작 시 더 최신 HEAD를 확인하고 진행 중인 이벤트/CBugRace/문/편지/게시판/아이템 작업을 덮어쓰지 않는다.

## 1. 함정 — CTrap / CWorldTrap / CWorldTrapDB / CWorldTrapInfo

### NC 실제 책임
- [Trap.h L28–171](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.h#L28-L171): CWorldTrapInfo(정의/영역/위치/스킬), CTrap(Activate, Defuse, OnInteracted, CheckTrap, OnDetected), CWorldTrap(월드 함정/진입·이탈/등록 수명), CPCTrap(유저 소유 함정), CWorldTrapDB(정의 및 인스턴스별 등록·조회·삭제).
- [Trap.cpp L281–319](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.cpp#L281-L319): Activate/Defuse에서 interlocked 상태 전환으로 중복 발동을 제어한다.
- [Trap.cpp L427–508](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.cpp#L427-L508): CPCTrap의 감지/대상/소유자 관련 동작. [Trap.cpp L513–807](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Trap.cpp#L513-L807): 월드 함정 수명 및 인스턴스 등록/회수.
- NC의 CNPC 상속을 L1 월드 함정에 그대로 강제하지 않는다. L1TrapInstance는 이미 가벼운 L1Object 기반이므로 불필요한 NPC 상태를 추가하지 않는다. NC의 3D 영역, step-in/out, 스킬 수치, 플레이어 설치 함정은 L1 실제 기능에 대응하는 부분만 적응한다.

### 목표 클래스와 실행 구조

| 현재 | 목표 책임/이름 |
|---|---|
| L1TrapInstance | CWorldTrap — 월드에 배치된 실제 함정, 발동 상태/위치/수명 |
| TrapTable | CWorldTrapDB — 검증된 정의 및 월드 함정 등록/조회 |
| L1Trap 및 유형별 정의/실행 | CWorldTrapInfo 및 CTrap의 실제 발동 책임으로 재구성 |
| L1WorldTraps | CWorldTrapDB/CWorldTrap의 등록·발동·재활성화 책임과 중복 제거 |
| L1MobTrapInstance / HadinTrap / AbstractTrap / DisplayEffectTrap | 실제 호출과 책임을 확인하여 적절한 클래스에 이관 |

CPCTrap은 L1에서 실제 유저 설치 함정 기능이 확인된 경우에만 적용한다. 기존 몬스터 함정이나 연출 함정을 근거 없이 CPCTrap이라고 부르지 않는다. 데이터 차이만으로 클래스 남발 금지. 현재 model.world.trap 패키지를 중심으로 최소 구조를 택한다.

### T01. 정의 로드·리로드 오류
[TrapTable L22–70](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/world/trap/TrapTable.java#L22-L70), [L76–108](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/world/trap/TrapTable.java#L76-L108), [L1WorldTraps L51–89](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/world/trap/L1WorldTraps.java#L51-L89).
- TrapTable.initialize는 SQL/리플렉션 예외를 로그만 남기고 끝내므로 일부 행만 로드된 새 인스턴스도 reload에서 게시된다. SqlTrapStorage는 SQL 읽기 실패를 0/빈 문자열/false로 치환한다.
- L1WorldTraps.reloadTraps는 TrapTable.reload를 먼저 실행한 후 spawn 정의를 로드한다. spawn SQL 실패 시 기존 월드 함정은 남지만 정의 테이블은 교체되어 정의와 실제 월드가 서로 다른 세대가 될 수 있다. 미등록 template은 skip하고 새 월드 배치를 계속하므로 불완전 리로드로 유효 함정이 사라질 수도 있다.
- 정의와 배치 데이터를 함께 staging하고 타입/ID 중복, map identity/좌표/범위/개수/span, 필요한 스킬/NPC 참조, DB 오류를 검증한 뒤 일관된 세대로 게시한다. 실패 시 기존 정의·함정·타이머 유지. 기존 리플렉션 기반 DB type 문자열은 실제 설정을 보존하면서 명시적 타입 매핑으로 바꿀 수 있다. DB 필드 누락/오류는 조용히 0으로 처리하지 않는다.
- 기존 리로드의 정상 stop/remove/clearViewers 경로는 살린다. 동일 정의를 바꿀 필요 없이 전체 재생성하는 비용을 조사하고, 교체 시 old timer/함정/뷰어 참조가 남지 않게 한다.

### T02. 함정 활성화 및 재활성화 수명
[L1WorldTraps L172–221](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/world/trap/L1WorldTraps.java#L172-L221), [L223–296](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/world/trap/L1WorldTraps.java#L223-L296), [L1TrapInstance](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/Instance/L1TrapInstance.java).
- 기존 ClusterGrid.findArmedTrapAt(map,x,y), trapMaps 빠른 판정, 동일 타일 검색, 발동 admission, map 객체 identity, 재활성화 wheel 및 rejected 재시도, weak viewer 참조 최적화를 모두 보존한다. 전체 함정 순회로 회귀 금지.
- Respawn.run은 currentTerrain && resetPublishedLocation 성공 때만 cooldown을 제거하고 enable한다. 살아 있는 맵에서 relocate 실패 시 재예약/실패 정리 경로가 없어 함정이 비활성 상태에 남을 수 있다. 실제 relocateTrap 반환 조건을 추적하여 살아 있는 함정만 bounded retry하고 삭제된 terrain은 회수한다.
- 등록된 CServerTimer가 worker admission 거부 뒤 재예약 실패하여 discard될 수 있는 경로를 검증한다. 첫 schedule null 복구만으로 모든 실패를 해결했다고 단정하지 않는다. 앞선 공통 이벤트 timer 오류 보고서와 겹치는 부분은 동일 수정본 재사용.
- reload/terrain retire와 이미 승인된 trigger가 경쟁할 때 구형 함정이 새 맵이나 새 플레이어에게 효과를 적용하지 않게 generation과 실제 map identity를 검사한다. 발동 승인 후 효과 실행과 리로드의 계약을 명시한다. 효과 예외가 나도 함정 상태, 뷰어, 재활성화가 영구 고착되지 않게 한다.
- resetAllTraps, 감지와 발동 동시 요청, 위치 이동/텔레포트 유발 함정, 같은 타일 여러 함정, 인스턴스 맵 삭제/재사용, 기존 GM 함정 표시를 검증한다. 원래 감지·발동·피해·회복·독·스킬·몬스터·텔레포트·연출 규칙 그대로 유지.
- 기존 Respawn 객체 할당/중복 template null 객체/매 발동 viewer 배열 등의 비용은 실제 프로파일링과 수명 분석 후 필요한 만큼만 줄인다. 별도 worker/queue/스케줄러를 추가하지 않는다.

## 2. 낚시 — CFishingDB / CFishingController

### NC 실제 책임
- [Fishing.h L166–260](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Fishing.h#L166-L260): CFishingDB(물고기, 장소, 분포, 미끼, 낚싯대, 관련 스킬 정의), CFishingController(유저 actor, 낚시 상태, 자동 낚시, StartFishing/EndFishing, CheckFishingCondition, TimerExpired 및 serializer).
- [Fishing.cpp L38–194](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Fishing.cpp#L38-L194): 낚싯대/미끼/물고기 정의 조회 및 로드. [L588–710](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Fishing.cpp#L588-L710): 시작·종료·자동 낚시. [L711–831](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Fishing.cpp#L711-L831): actor 확인, 낚시 회차 ID 검사, phase별 timer, 성공/실패와 아이템·경험치 지급.
- NC는 낚시 회차가 달라지면 이전 timer를 실행하지 않는다. CExecutionSerializer의 역할은 기존 RKern CIO actor 직렬 실행으로 대응한다. 64슬롯 serializer, 전용 worker, C++ 객체 크기, L2 낚시 전투/스킬/보상 확률을 복제하지 않는다.

### 목표 클래스/역할
| 현재 | 목표 |
|---|---|
| FishingTimeController | CFishingController — 시작/종료/회차/보상 및 기존 CIO timer 진입 |
| FishingRodProfile + Rod ID switch + DROP/EXP 정의 | CFishingDB — 기존 낚싯대/미끼/확률/보상/시간 설정의 단일 정의 |
| FishingRodSession / FishingUseRules | CFishingController의 시작 검증 및 상태 전환과 중복 정리 |
| FishingIslandRodUse / FishingPondRodUse / FishingUtilityItems | 기존 아이템 디스패치에 유지하거나 실제 동일 책임만 통합 |
| L1PcInstance 낚시 필드 | 유저에 귀속된 단일 낚시 상태; controller와 중복 저장하지 않음 |

패키지 예: model.character.fishing. CFishingController의 유저별 상태 소유 개념을 적용하되 모든 접속자에게 controller/array를 선할당하지 않는다. 기존 필드 직접 활용 또는 실제 낚시 때만 필요한 상태를 생성하는 방식을 측정하여 선택한다. 기존 timer smartId/session/owner와 메모리 예산 유지.

### F01. 설정과 시작/보상 경로 통합
[FishingRodProfile](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/item/function/FishingRodProfile.java), [FishingRodSession](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/item/function/FishingRodSession.java), [FishingTimeController L231–329](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L231-L329), [L330–431](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L330-L431).
- RodSpec, 시작 UI 기본 80초 fallback, controller의 rodId switch, isNoBaitRod, FishingRodSession.isBaitlessRodFallback, charge 검사 및 보상 테이블을 실제 지원 낚싯대별 단일 정의로 통합한다. 시작/반복/종료의 duration, baitless, charge, 교환 itemId, mode, expType, UI icon이 서로 불일치하지 않게 한다.
- 기존 41293/41294/41305/41306/9991/87058/87059/600229/4100293/4200293, 미끼 41295, map 4/5490, 164-slot 제한, 확률/보상/경험치/낚싯대 소모·교환/무제한 낚싯대 정책을 보존한다. 기존 Config.FISH_TIME1/2, FISH_EXP1/2 및 낚시 효과도 그대로 사용한다. 새 DB 테이블/스크립트 파서가 반드시 필요하다고 가정하지 않는다.
- FishingRodSession 시작 중 패킷/타이머 등록 실패 시 이미 있는 endFishing 정리를 유지한다. 설정된 duration이 0/음수일 때 시작이 허용되는지, 시작 직후 누락된 deadline/아이콘, 미끼/charge 검증 분기를 검사한다.
- 기존 CFishingDB 역할에 따라 읽기 전용 낚싯대 데이터를 primitive/flat array 또는 기존 item template에서 조회하고 낚시마다 새 설정 객체를 만들지 않는다.

### F02. 회차·타이머·거래 안정성
[FishingTimeController L167–229](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L167-L229), [L367–470](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L367-L470), [L474–510](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L474-L510), [CIOThreadCallback L933–958](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L933-L958), [L1390–1421](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L1390-L1421).
- 현재 회원 전체 map/순회가 없고 PC별 CIO FishingTask가 다음 deadline에 실행한다. 이 구조를 유지한다. 다시 전역 1초 순회 방식으로 되돌리지 않는다.
- 현재 sameCycle는 fishingTime/rod reference/isFishing만 비교한다. 같은 시각/동일 낚싯대 중단 후 재시작, stale commit callback, 교환 후 이전 timer 경쟁을 재현하고 필요하면 명시적인 회차 generation을 기존 owner state에 적용한다. NC 회차 ID 검사를 참고한다.
- prepareRodCycle의 기존 L1InventoryTransaction / User.CheckAndSetPendingUseETCItem / CDB.RequestUseItem receipt를 유지한다. bait/charge/교환/보상은 하나의 durable transaction, UI/보상 공지/다음 회차는 실제 완료 이후. 이미 commit된 보상을 중단/재접속만으로 잃지 않되 이전 낚시 callback이 새 낚시 상태를 변경하지 않아야 한다.
- 절대 시각 System.currentTimeMillis 기반 비교가 wall-clock 조정에 영향을 받는지 확인한다. 주기 지연 시간은 기존 monotonic wheel을 활용하되 UI 남은 시간과 저장 필드의 의미 및 기존 동작을 보존한다.
- 캐릭터 이동/죽음/텔레포트/로그아웃/낚싯대 이동·소모/거래/재접속, owner timer 등록 거부, CacheD queue 포화/DB 실패/ACK loss에서 무한 재시도, 중복 낚시, 중복 지급/차감이 없도록 검증한다.

### F03. 경험치와 보상 완료 경계
[FishingTimeController L433–451](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L433-L451), [L650–746](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/Controller/FishingTimeController.java#L650-L746).
- finishRodCycle은 sameCycle일 때만 다음 낚시 시각을 갱신하지만 directExp와 notifyFishingReward는 그 조건 밖이다. 이는 기존 승인된 보상 지급 의도일 수 있다. 실제 receipt replay/로그아웃/재접속에서 확정된 경험치·아이템을 정확히 한 번 반영하는지 검증하고, stale UI와 확정 보상은 구분한다.
- 현재 경험치 계산 및 pc.save는 보상 transaction 후 별도 경로다. 아이템은 commit됐지만 경험치/아인하사드 갱신 또는 저장 실패가 발생할 수 있는지 crash/ACK loss 검증. 기존 캐릭터 저장/receipt 구조 안에서 필요 시 보상 확정 범위를 정리한다. 보상 확정성을 희생하거나 DB worker에서 live PC를 직접 변경하지 않는다.
- calculate_exp와 calculate_exp1 및 기존 성장 낚싯대의 실패 시에도 direct EXP 지급 규칙을 유지한다. 동일 공식/레벨 제한/PC방/아인 효과/공지/이펙트 보존. 낚시 종료 정리 및 UI 예외 경로를 통합하고 불필요한 중복 pack/방송 호출을 측정한다.

## 3. 차단 목록 — NC User::AddBlockList / DeleteBlockList / IsInBlockList

### NC 실제 책임
[UserFriend.cpp L734–849](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserFriend.cpp#L734-L849), [L1016–1095](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserFriend.cpp#L1016-L1095).
NC는 User가 m_BlockListMap(캐릭터 DB ID→차단 정보)과 m_BlockListMapRev(이름→ID)을 소유한다. AddBlockList/DeleteBlockList가 두 인덱스를 일관되게 갱신하고 IsInBlockList는 ID/이름으로 검색한다. User 인자를 받는 overload는 월드 ID도 확인한다. 목록 상태 통지는 갱신 뒤 실행한다.
NC에 CBlockList라는 별도 클래스가 확인된 것은 아니다. RKern에서 실제 대응하는 책임을 User/L1PcInstance의 AddBlockList, DeleteBlockList, IsInBlockList로 정리하고, 내부 저장 타입이 필요하면 기존 L1ExcludingList를 최소 자료구조로 바꾸거나 이름을 L1 적응 명칭으로 명시한다. CFriends/CFriendsDb의 이미 완료된 친구 시스템은 원복하지 않는다.

### B01. 직접 SQL 및 중복 차단 데이터 제거
[SpamTable L15–66](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/datatables/SpamTable.java#L15-L66), [L1ExcludingList](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/L1ExcludingList.java), [CS_EnterWorld L1200–1220](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_EnterWorld.java#L1200-L1220).
- SpamTable에 legacy addExclude/ExcludeList 직접 JDBC가 있다. ExcludeList는 두 SQL placeholder에 파라미터를 설정하지 않은 채 executeQuery하므로 호출 시 실패하고 false를 반환할 수 있다. 실제 최신 전체 참조를 확인하여 미사용이면 삭제, 사용 중이면 기존 CacheD 경로로 안전하게 이관한다.
- 로그인은 이미 character_exclude의 type/exclude_name을 로드하고 유저별 목록에 적용한다. 이 로드 시점 및 기존 DB 저장 정책 유지. 현재 L1ExcludingList에 public HashMap _excludes와 채팅/편지 ArrayList가 중복 존재한다. 실제 사용되는 데이터/프로토콜별 접근을 전수 조사하여 단일 권위 데이터와 필요한 두 분류를 유지한다.
- 캐릭터 DB ID가 안정적으로 존재하는 경우 primitive ID 조회를 우선하고 이름 기반 L1 기능은 필요한 이름 인덱스로 처리한다. 현재 DB schema와 레거시 name-only 행, 이름 변경, 대소문자/DB collation, 친구/차단 상태 구분을 검증한다. 임의 ID 추정/데이터 삭제 금지.
- 기존 beginChange/finishChange와 CacheD mutation/commit callback의 호출자를 전수 조사하여 등록/해제의 SQL 및 메모리 갱신 순서를 유지한다. 실패/중복/재접속 뒤 stale 목록을 잘못 게시하지 않는다. packet owner에서 직접 JDBC 금지.

### B02. 채팅/편지 분류 및 메모리 수명
[CS_Chat L97–123](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Chat.java#L97-L123), [CS_Mail L77–86](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Mail.java#L77-L86), [L1ExcludingList L23–68](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/L1ExcludingList.java#L23-L68).
- 현재 matchingName은 equalsIgnoreCase, contains(type,name)은 ArrayList.contains의 대소문자 민감 비교다. 차단 추가/삭제/실제 수신 차단에서 동일 이름 규칙을 적용하도록 수정한다. 기존 DB 및 L1 클라이언트 정상 동작 보존.
- 전체 채팅의 excludesChat은 없는 목록을 새로 만들지 않는 최적화가 이미 적용되어 있다. 이 경로를 유지하고 채팅 수신자마다 글로벌 락, SQL, 임시 객체, 이름 lower-case 새 문자열을 반복 생성하지 않도록 한다. 기존 읽기 snapshot/owner 게시 및 primitive index를 실제 목록 크기 기준으로 비교한다.
- 편지 blocked는 접속 중인 수신자에 대해 getExcludeTable을 호출하고 type 0을 확인한다. 별도의 type 1 목록이 있으므로 실제 차단 UI의 의미와 기존 의도 및 offline 정책을 조사한다. 편지 전용/채팅 전용 차단이 잘못 교차 적용되는지 재현 후 수정한다. 정당한 개인/혈맹 편지 동작과 앞선 CPost 리팩토링의 CacheD 원자성을 보존하며 오프라인 차단 기능을 임의로 확대하지 않는다.
- SpamTable 전역 map은 getExcludeTable 호출마다 빈 목록도 만들 수 있다. 로그인/로그아웃/캐릭터 삭제 및 서버 종료에서 목록 제거 여부를 전수 확인하고, 실제 남는 캐릭터 상태가 있으면 소유 수명을 수정한다. 조회만 하는 경우 빈 목록을 생성하지 않는다. 접속자에 필요한 데이터만 보유하고 오프라인 캐릭터 전체 메모리 캐시로 확대하지 않는다.
- 채팅 전체/귓말/파티/혈맹/편지, 차단 등록·삭제·목록 UI, 캐릭터명 변경/재접속, DB 장애·owner 완료 거부를 검증한다. 기존 채팅/편지 정책, 프로토콜, 방송 수신 순서는 유지한다.

## 4. 구현·검증 완료 조건
```sh
rg -n 'L1WorldTraps|L1TrapInstance|TrapTable|TrapStorage|L1Trap|AbstractTrap|L1MobTrapInstance|HadinTrap|CWorldTrap|FishingTimeController|FishingRodProfile|FishingRodSession|FishingUseRules|_fishingRod|startFishing|stopFishing|CFishingDB|CFishingController|SpamTable|L1ExcludingList|character_exclude|excludesChat|getExcludeTable|beginChange|matchingName|AddBlockList|DeleteBlockList|IsInBlockList' rkern database
```
- 실제 최신 HEAD에서 위 전체 참조/패킷/DB/GM 리로드/종료 경로를 전수 조사한다. Java 21 전체 의존성 컴파일, 구형 클래스/호환 래퍼 참조 0(실제 별도 책임은 유지), 기존 CIO/CacheD 실행 소유권 보존, 새 worker/queue/중복 timer 0.
- 함정: 정의/배치 SQL 실패, 중복/잘못된 type, reload/발동/감지/맵 retire 경쟁, 재활성화 거부 및 relocation 실패, 기존 모든 함정 효과 동등성. 유령 함정·중복 발동·영구 비활성·구형 맵 참조 0.
- 낚시: 지원되는 모든 rod별 시작/시간/미끼/charge/교환/확률·EXP·아이콘, 성공/실패/인벤 공간 경계, 이동·죽음·거래·중단/재시작 및 DB crash/ACK loss. 중복 차감·보상 유실·stale timer·이전 회차 상태 오염 0.
- 차단: 두 분류, 대소문자/이름 변경, 중복 추가/삭제, 로그아웃·재접속, 동일 유저 다중 요청 및 DB 실패, 실제 채팅·편지 수신 일치. 직접 SQL/핫패스 불필요 할당 및 미사용 캐시 잔류 제거.
- 동일 부하에서 JFR allocation, retained heap, SQL 횟수, owner 지연, timer/함정 수를 비교한다. 기존 타일 검색, CIO FishingTask, CacheD receipt, 공유 방송 최적화 훼손 금지. 기존 관련 회귀에 실제 오류 주입 케이스를 추가한다.
- 최종 결과에는 NC 원본 확인 근거와 L1 적응의 구분, 실제 클래스 변경/삭제 및 전체 호출부, 재현된 결함과 수정 결과, 검증 및 미검증 항목을 기록한다. 이름만 변경한 작업은 미완료다.

**보고서 작성 단계에서는 직접 열람한 소스를 정적으로 대조했다. 최신 브랜치 전체 참조 검색과 Java 전체 컴파일, 실제 DB/인게임 재현은 구현 단계의 요구사항이다. 게임 소스는 수정하지 않았다.**

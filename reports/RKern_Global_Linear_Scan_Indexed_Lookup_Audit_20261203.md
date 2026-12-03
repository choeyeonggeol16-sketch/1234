# RKern 전체 순회 및 반복 검색 최적화 감사 / 구현 지시서

- 작성일: 2026-12-03 (KST)
- 목적: 단일 머신 대규모 동접에서 불필요한 전역 탐색, 반복적인 선형 검색, 중복 집계 및 임시 객체 할당을 제거한다.
- 최신 확인 기준: [RKern focus-wave 누적 소스 c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86) (생산 SRC Java 1,672개).
- 이전 전체 검색 기준: 사용자 제공 src(20261202-045007).zip, Java 1,692개. for/while/forEach/stream/parallelStream 패턴을 포함한 줄 3,452개(재검산). 이 수치는 정규식 후보 줄 수이며 실제 불필요한 루프 수가 아니다. 12월 2일 GitHub 기준 6be2842와 focus-wave의 트리 비교에서 최신 Java 427개가 추가되거나 내용이 달라졌다.
- NC 참조: [Open_LU4_L2OFF 복원본](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 상태: 주요 후보의 최신 생산 코드 직접 확인 완료. 427개 변경 파일 전체 재감사, 완전한 호출 그래프, 전체 컴파일, 실제 부하/인게임 테스트는 미완료. 본 커밋은 보고서만 추가한다.
- 구현자는 현재 실제 배포 최신 전체 SRC를 먼저 확보하고 SHA256/커밋 기록. cgeodata/enchant와 focus-wave 계열 브랜치 이력이 다르므로 단순 날짜만으로 합쳐졌다고 가정하지 말고 최신 누적 파일에만 필요한 변경을 적용한다.

## 1. 우선 적용 대상

| ID | 실제 최신 코드 근거 | 현재 비용 | 구현 지시 |
|---|---|---|---|
| S01 | [L1GuardNpcInstance.java L86](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1GuardNpcInstance.java#L86), [L1GuardInstance.java L179](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1GuardInstance.java#L179), [L1CastleGuardInstance.java L163](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1CastleGuardInstance.java#L163), [SC_WorldPutObject.java L1337](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_WorldPutObject.java#L1337), [SC_WORLD_PUT_OBJECT_NOTI.java L79](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/SC_WORLD_PUT_OBJECT_NOTI.java#L79), [NpcCastleActions.java L192](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/core/cs/packet/NpcCastleActions.java#L192), [ClanTable.java L814](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/ClanTable.java#L814) | 성 소유 혈맹 조회가 전체 혈맹에 대해 선형. 경비병별 동일한 분기 8개씩, 오브젝트 출현 패킷 경로에도 중복 | 기존 CClanRegistry/CCastle의 소유권 표현을 먼저 검토. 성 ID 직접 조회를 단일 API로 통합하고 모든 호출부 정리. 공성 시작/종료, 점령 확정, 해산, 리로드, 초기 로딩 시 일관성 보장 |
| S02 | [L1HousekeeperInstance.java L98](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1HousekeeperInstance.java#L98), [NpcCastleActions.java L203](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/core/cs/packet/NpcCastleActions.java#L203), [L1AuctionTransaction.java L378](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/residence/L1AuctionTransaction.java#L378) | 아지트 소유 혈맹, keeper ID로 아지트 조회, 입찰자 관련 혈맹 탐색이 전체 순회 | houseId/keeperId 및 필요한 경우 leaderId 인덱스. HouseTable/CClanRegistry의 기존 저장 책임 활용. auction preimage와 COMMIT 후 반영/복구 순서 보존. 다중 일치 데이터는 검출 및 기존 정책에 따라 처리 |
| S03 | [ResurrectionConsumables.java L130](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/item/function/ResurrectionConsumables.java#L130) | 부활 위치의 살아 있는 PC 1명 존재 여부를 위해 모든 접속 PC 순회 | 기존 공간 인덱스로 해당 좌표 후보만 조회. 단순 TileOccupancy 단일 점유자 조회로 치환하지 말 것: 유령, PSS, 겹침 허용, 비점유 상태의 살아 있는 PC까지 원래 조건과 동일해야 한다. 같은 mapId 및 좌표 의미와 실제 맵 인스턴스 정책을 확인. 자기 자신 제외 |
| S04 | [CObjectDB.java L1011](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/CObjectDB.java#L1011) 및 L1024~1080 | findDescCachedItems 캐시 미스 시 모든 템플릿 keys 배열 및 LinkedList/필터 생성. 없는 설명 ID는 캐시되지 않아 반복 미스 가능 | 기존 CObjectDB 로딩 단계에서 itemDescId별 후보 및 필요 시 (descId, gfxId, bless) 검색 구축. 기존 첫 일치 및 중복 템플릿 우선순위 유지. 리로드 시 새 스냅샷 원자 공개. 범용 필터 검색은 실제 필요에 한해 유지 |
| S05 | [CBuySell.java L81](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/shop/CBuySell.java#L81), [CBuySell.java L140](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/shop/CBuySell.java#L140) | 판매/매입 상품 검색 선형, 매입 가격 계산마다 buybackCeilings 순회. assessItems에서 상품별 반복 | 기존 purchaseOffers의 itemId+enchant 인덱스를 활용. itemId 단독 조회는 기존 첫 일치, 판매 상한은 동일 키 후보만 비교. 가격 설정의 실시간 리로드, packCount 정수 나눗셈, 소진 상품의 가격 상한 규칙 보존. 구매/판매 목록의 표시 순서 유지 |
| S06 | [AppCenterService.java L597](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/appcenter/AppCenterService.java#L597) | 시장 갱신마다 전체 PC에서 map 800 및 상점 open 여부 확인, NPC 상점도 전체 상점 목록 후 필터 | 기존 개인상점 등록/맵별 레지스트리부터 사용. 실제 열린 상점과 시장 맵만 조회. 상점 generation, 이전/종료, stock 변경, NPC 상점 등록을 유지. 새 worker/전역 락 금지 |
| S07 | [NpcActionTable.java L90](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/NpcActionTable.java#L90), [L1NpcXmlAction.java L107](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/npc/action/L1NpcXmlAction.java#L107) | NPC 대화 및 명령에서 모든 액션을 acceptsRequest로 검사 | Name/NpcId 정적 조건으로 후보를 로딩 시 구성. wildcard Name/NpcId, NPC가 아닌 객체, users 디렉터리 우선, XML 순서, 중복 ID, 첫 성공 및 실패 레벨 메시지까지 유지. 가변 레벨/퀘스트/직업 조건은 실행 시 기존 순서대로 평가. receipt continuation 및 보상 원자성 변경 금지 |
| S08 | [CS_Who.java L54](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Who.java#L54), [L1Clan.java L438](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/L1Clan.java#L438) | /who 실제 접속 수 집계 시 전 PC 순회, 혈맹 접속 인원 계산 시 혈맹원 전부 순회 | CWorldUsers/혈맹원 세션 등록·제거에 이미 있는 수명 관리 활용. 단순 map.size()가 아니라 원래 연결 상태/봇 제외 정책과 일치. 혈맹 total/online의 동일 시점 의미, 로그인 교체·중복 로그아웃·재접속 검증. 12월 2일 CPledge online count 보고서와 중복 적용 금지 |
| S09 | [L1HauntedHouse.java L348](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/L1HauntedHouse.java#L348), [L1Racing.java L361](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/L1Racing.java#L361), [L1Racing.java L456](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/L1Racing.java#L456) | 특정 문을 열고 닫을 때 전체 NPC, 경주장 알림 시 전체 PC 순회 | 기존 CDoorDB.GetDoor 및 필요한 문 그룹 인덱스/이벤트 소유 참조 활용. 경주장 sprite 기준이 복수 문에 해당할 경우 전부 보존. 알림은 맵별 PC 검색. 문 파괴/재생성/리로드/맵 재사용 시 stale 참조 방지 |
| S10 | [CS_Channel.java L360](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Channel.java#L360), [L1PcInstance.java L3099](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3099) | 신고 전달 및 사망 아이템 증발 통보 시 전체 PC 중 GM 검색 | CWorldUsers에서 현재 GM 대상 집합 활용 또는 기존 관리 기능에 통합. 권한 변경/로그아웃/세션 교체 즉시 반영, 기존 GM 판정 및 방송 semantics 유지 |

## 2. 추가 조사 및 개선 후보

| ID | 근거 | 처리 방향 |
|---|---|---|
| S11 | [NoShopAndWare.java L132](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/NoShopAndWare.java#L132) | 거래/창고 제한 ID 목록 선형 검사. 로딩 시 정렬 primitive 배열의 이진검색 또는 기존 primitive set 활용. 실제 목록 크기/호출 빈도로 선택 |
| S12 | [UserProtectMonsterTable.java L56](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/UserProtectMonsterTable.java#L56) | 보호 몬스터 ID 조회 선형 및 Integer 박싱. primitive membership 조회 검토. 기존 반환값 및 미존재 sentinel 보존 |
| S13 | [ExpTable.java L48](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/ExpTable.java#L48) | 누적 경험치로 레벨 찾는 선형 검색. 배열 단조성/상한/정확히 경계값을 검증한 후 이진검색 후보 비교. 작은 배열이면 기존 코드가 더 빠를 수 있음 |
| S14 | [UBTable.java L157](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/UBTable.java#L157), [UBSpawnTable.java L125](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/UBSpawnTable.java#L125) | NPC 관리자 ID로 무한대전 검색 및 ubId+pattern별 전체 스폰 검색. 로딩 시 관리자/패턴 그룹 구성. 스폰 그룹 내부 순서 및 새 pattern 생성 의미 유지 |
| S15 | [L1AuctionTransaction.java L36](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/residence/L1AuctionTransaction.java#L36) | 이미 입찰한 유저 검사에 전체 경매 게시판 검색. bidderId별 인덱스의 상태 변경은 기존 영속 트랜잭션에 결합 |
| S16 | [GludioInstanceDungeon.java L135](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/instance/dungeon/gludio/GludioInstanceDungeon.java#L135) | 입장 가능한 방의 목록 및 개수 산출. count(kind) 반복 호출에서만 상태 기반 카운터 후보 검토; 실제 방 목록 송신 순회는 필수. 방 생성/시작/종료/admitting 전환 누락 없이 관리 |
| S17 | [ClanTable.java L807](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/datatables/ClanTable.java#L807), L353, L571 | 기존 CWorld 이름 인덱스가 있음에도 별도 ClanTable에서 이름 전체 검색. 로딩/미등록 상태까지 기존 이름 비교 정책이 동일한지 확인하고 통합 |
| S18 | [AppCenterService.java L711](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/appcenter/AppCenterService.java#L711) | IP별 공개 프로필 갱신 시 전체 PC 및 새 Map/HashSet/스냅샷 생성. 실제 갱신 주기와 비용을 측정 후 기존 접속 관리 인덱스 재사용 검토. 공유 IP에서 프로필 숨기는 기존 정책과 정보 노출 범위 유지 |
| S19 | [NpcCastleActions.java L236](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/network/core/cs/packet/NpcCastleActions.java#L236), [CCastle.java L239](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/siege/CCastle.java#L239) | 아지트 추방, 성 점령 후 유저 이동 후보를 전 PC에서 추출. 기존 맵/영역별 인덱스 사용. 전 영역에서 필요한 대상은 모두 처리, 텔레포트 시점 재검증 |

## 3. 중복 최적화 방지 및 제외

- CWorldUsers 이름/계정 인덱스, CWorldNpcIndex 템플릿 인덱스, CItemList의 기존 인벤토리 검색/장비 인덱스, CDoorDB의 문/성/keeper 인덱스는 이미 존재한다. 이를 우선 활용하며 중복 인덱스를 무조건 추가하지 않는다.
- 개인상점, 인벤토리, 혈맹 접속 카운트, CacheD dirty inventory autosave 등 이전 보고서와 중복 여부를 확인한다.
- L1PcInstance.saveInventory 전체 순회와 logout zero-count 정리는 호출 그래프 및 무결성 확인 전 삭제하지 않는다. saveInventoryIfReady의 SendSaveItemInfo와 기존 dirty 경로가 정상 autosave를 담당하는지 구분한다.
- 전체 방송, 실제 광역 효과, 전원 종료 정리, 전체 데이터 리로드, 실제 전 아이템 목록 전송/영속화 등 의미상 전체 처리가 필요한 루프는 제거하지 않는다.
- 소수 장비 슬롯/파티원 등 작은 bounded 배열은 유지할 수 있다. 후보를 모두 제거하는 것이 목표가 아니라 요청당 비용과 retained heap을 줄이는 것이 목표다.
- CompanionRegenerator 등 이름만으로 legacy 주기 순회가 활성 상태라고 판단하지 말 것. 실제 등록 및 실행 경로 확인 후에만 후보로 포함한다.
- NC의 CQuestSystem은 [Quest.cpp L343](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Quest.cpp#L343)에서 퀘스트 시작 아이템 및 퀘스트 ID 인덱스 직접 조회를 사용한다. 이를 S07의 정적 키 기반 디스패치 설계 참고로 삼되 NC가 RKern과 동일한 NPC+명령 인덱스를 쓴다고 단정하지 않는다. 나머지 항목은 RKern 실제 코드 결함 후보이며 NC의 동명 로직/동일 구현으로 확인된 것처럼 표기하지 않는다.

## 4. 구현 순서

1. 성/아지트 소유자 검색(S01, S02, S17, S19)
2. 부활 위치 검색(S03)
3. CObjectDB 설명/제작 검색(S04)
4. 상점 상품/가격 검색(S05)
5. 앱센터 시장 조회(S06)
6. NPC 액션 조회(S07)
7. 접속/혈맹원 카운터(S08)
8. 문/GM 대상 조회(S09, S10)
9. 추가 후보 S11~S18 중 실측상 이득이 있는 것만 선별.

각 항목을 독립 단위로 테스트하고 누적 소스에 반영한다. 서로 무관한 네트워크 코어, NPC AI 실행 모델, CacheD의 핵심 영속화 정책을 임의로 변경하지 않는다.

## 5. 구현자 필수 검증 — 독립 실행 및 결과 제출

- 최신 전체 SRC를 먼저 확보하고 기준 SHA/ZIP SHA256을 기록한다. 최신 생산 Java 전부에 대해 전역 조회(getAllPlayers/getAllNpc/getAllClans/getAllShopNpc), values/keys/entrySet, getItems, stream/filter/findFirst, contains/indexOf, nested scan 및 중복 snapshot을 재검색. 실제 호출 빈도, 컬렉션 최대 크기, 락/스레드 소유자, 신규 인덱스 갱신 비용을 조사하여 S01~S19 외 추가 후보 및 제외 이유를 보고한다. 정규식 결과만으로 전수 감사 완료라고 주장하지 않는다.
- 기존/개선 실제 생산 메서드 결과를 동일 입력으로 비교한다. 0개, 1개, 여러 일치, 미존재, 중복 키, 순서 의존, wildcard, null, 리로드, 실패 및 예외를 포함한다. NPC 액션의 부수 효과와 패킷 바이트/출력 순서, 상점의 금액 및 수량은 동일해야 한다.
- 성/아지트/상점/유저 인덱스: 초기 로드, 중복 등록, 등록/제거 교차, 재접속, 이전 세션 늦은 종료, GM 변경, 혈맹 가입/탈퇴/해산, 점령/경매 COMMIT/실패/ACK 유실/재시작, 맵 및 NPC 재사용을 테스트. 인덱스 불일치가 생기면 기존 무결성/receipt 처리 정책으로 복구해야 한다.
- 부활 좌표: 일반 PC, 사망자, ghost/PSS/겹침 허용, 같은 좌표 다른 맵, 같은 ID의 인스턴스 재사용, 이동과 부활 경쟁. 살아 있는 PC를 놓치는 최적화는 불합격.
- 상점: 가격 할인/상한/packCount/강화별 복수 상품/품절/리로드/거래 취소 및 중복 receipt. CObjectDB: 없는 키 반복, 다중 후보 첫 일치, 템플릿 리로드 경쟁.
- NPC 대화: users 디렉터리 우선순위, 일반/wildcard/명령이 없는 액션, 여러 NPC 번호, 레벨 실패 메시지 수와 순서, 퀘스트·직업 검사, 제작 성공/실패/지연 응답의 완전 등가성.
- 기존/개선 A/B: Java 21 동일 환경, 고정 seed 및 충분한 워밍업, 반복 측정. 5,000 PC/50,000 NPC와 실제 운영 규모의 혈맹/아이템 템플릿/상점 데이터를 사용하여 조회 처리량, CPU/op, p50/p99, allocation/op, retained heap 및 등록/제거 비용을 측정한다. 합성 규모는 운영 실측으로 포장하지 않는다.
- 새 인덱스의 메모리 증가와 락 경쟁까지 측정. primitive flat array/기존 primitive map 등 활용. 요청당 boxing, 배열 복사, 임시 List/Map/람다를 가급적 피하고 공통 전역 락이나 별도 worker/queue를 추가하지 않는다. 쓰기 시 캐시 갱신이 더 비싸면 기존 작은 배열 순회 유지.
- JDK21 전체 의존성 컴파일, 기존 회귀와 신규 경계·동시성 테스트를 실제로 실행하고 명령·결과·실패 케이스를 기록한다. MySQL/CacheD 장애 및 실제 클라이언트 미검증 항목을 분리한다. 테스트 작성만 하고 실행했다고 주장하지 않는다.
- 최종 최신 누적 SRC에는 확인된 개선만 반영. 기존 사용자 수정, 게임 실행 순서, 전투/점유/네트워크, DB 확정성을 보존. 기준 SHA, 변경 목록, 테스트, 성능 raw 결과 및 미검증 범위를 제출한다.

## 결론

가장 먼저 S01~S04의 불필요한 전역 조회를 없애고, 기존 레지스트리 및 공간 인덱스를 재사용한다. 조회를 O(N)에서 직접 검색 또는 관련 후보만 처리하도록 줄이는 것이 핵심이다. 실제 전체 순회의 완전한 목록이나 실측 성능 향상률은 아직 확정되지 않았다.

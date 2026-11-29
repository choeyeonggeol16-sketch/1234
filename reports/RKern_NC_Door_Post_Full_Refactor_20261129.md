# RKern NC식 문·편지 시스템 전체 리팩토링 및 오류 수정 지시서

기준: [RKern a6daf0f 최신 gameplay 브랜치](https://github.com/choeyeonggeol16-sketch/1234/tree/a6daf0f6b5aceddad86f2b3318717eb457bc5469), NC [Open_LU4_L2OFF abbb2e5](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
사용자 지시: 문 및 편지 모두 NC 원본의 클래스명·책임 구조로 개편. **게임 동작, L1 패킷, 입장 및 보상 규칙, 기존 CacheD 확정성과 CIO 소유 실행은 RKern의 현재 로직을 유지한다.** 단순 이름 변경이 아니라 호출부 전체 이관, 중복 제거, 실제 오류 수정과 회귀 검증까지 완료한다.
이번 커밋은 보고서만 작성한다. 구현 시 더 최신 HEAD를 먼저 확보하고 진행 중인 CBugRace/이벤트 오류 수정 등을 덮어쓰지 않는다.

## 1. 문 시스템 — CDoor / CDoorDB

### NC 실제 구조

- [Door.h L69–145](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.h#L69-L145): CDoor : CStaticObject. 문 상태, HP, 파괴, CanBeOpenedBy, Open, Close, DoDoorAction, ResetDoorState, ValidatePlaneCollision, SendDoorStatus, TimerExpired.
- [Door.h L196–227](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.h#L196-L227): CDoorDB, 이름/ID 인덱스, InitializeDoors, AddDoor, GetDoor, 타이머 초기화.
- [Door.cpp L713–844](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.cpp#L713-L844): 일반 월드 문 이름/ID 조회와 인스턴스별 문 조회 구분, 등록 전 월드 컨테이너 확인.
- [Door.cpp L1101–1198](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.cpp#L1101-L1198): Open/Close는 월드 또는 instance collision 갱신 및 CWorld::DoorOpenClose로 연결. 문 종류별 조건과 자동 닫힘 타이머.
- [Door.cpp L407–445](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.cpp#L407-L445): 삭제 여부 확인 후 문 고유 타이머 처리. [L519–546](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.cpp#L519-L546): Delete의 중복 방지 및 수명 정리. [L596–700](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Door.cpp#L596-L700): 파괴 상태에 따른 collision 갱신, 성문 연동.

NC의 3D plane collision, parent/child 구조, SSQ 방어력, C++ refcount를 그대로 이식하지 않는다. L1 2D 8방향 통행, 문 패킷, 현재 HP/성문 파괴 및 수리 규칙을 유지한다.

### 목표 클래스/패키지

| RKern 기존 | 최종 NC 명칭/책임 |
|---|---|
| L1DoorInstance | CDoor — 실제 문 상태와 개폐/파괴/수리 |
| DoorSpawnTable | CDoorDB — 정의 로드, 문 ID/성/관리인 인덱스, lifecycle |
| 일반 문에 상속된 불필요한 NPC 책임 | CStaticObject의 실제 원본 역할 참고, 정적 월드 객체 책임으로 분리 |
| CS_Door | L1 opcode 처리 유지, 검증된 CDoor 도메인 메서드에 위임 |
| SC_Door / SC_DoorPack | 기존 프로토콜명/바이트 및 대상 유지 |

전용 패키지 예: model.world.door. CStaticObject가 최신 L1에 아직 없다면 문에서 실제 필요한 공통 정적 객체 역할만 분석하여 최소 구성한다. 다른 NPC/전투 타입 전체를 임의 변경하지 않는다. CDoor의 기존 L1NpcInstance 의존(공격 가능 타입, getNpcId, AOI, type flag, smartId, NPC timer)을 전수 확인하고 안전한 이관 경로를 마련한다. 기존 NPC 타이머 API가 L1NpcInstance 타입만 받는다면 정적 객체도 기존 wheel/owner에서 안전하게 실행하도록 최소 책임을 정리한다. 이름만 바꾸고 별도 새 timer worker/queue를 만들지 않는다. 구형 호환 클래스는 남기지 않는다.

L1RaidDoorInstance는 현재 RaidObject.doorMove를 호출하는 대화형 레이드 입장 객체다([소스](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/Instance/L1RaidDoorInstance.java)). L1LiftGateInstance는 L1Object 기반 별도 승강문이며 좌표 속성/SC_WorldPutObject/SC_ChangeAttr을 사용한다([소스](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/instance/shared/L1LiftGateInstance.java)). 둘을 일반 CDoor와 무조건 합치면 안 된다. 각 실제 역할을 NC 정적 객체/인스턴스 객체 구조와 대조하여 적절한 이름과 책임으로 정리하되 기존 레이드 이동 및 승강문 동작을 보존한다. 원본에서 확인되지 않은 이름은 NC 확정 명칭이라고 주장하지 않는다.

### D01. 문 리로드 시 구형 객체가 월드에 남음 (우선 수정)

[DoorSpawnTable L38–95](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/datatables/DoorSpawnTable.java#L38-L95), [BuilderCmdHandler L6365–6367](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/BuilderCmdHandler.java#L6365-L6367).
- reload는 new DoorSpawnTable() 생성 과정에서 새 ID의 문을 storeAndEnterWorld하고, 이전 객체의 _doorMap/_doorList만 clear한다. 구형 문을 월드에서 leave/remove 하는 경로가 없다. _castleDoors/_keeperDoors의 구형 참조도 정리하지 않는다.
- SQL 로드가 실패해도 constructor 내부에서 예외를 로그만 남기고 불완전한 새 인스턴스가 게시될 수 있다. 기존 문과 collision 캐시가 함께 깨질 수 있다.
- CDoorDB는 정의를 먼저 검증/구성한 후 실제 world mutation과 registry 게시를 안전하게 수행한다. 중복 doorId, 존재하지 않는 map, 범위/방향, NPC template 누락, SQL 실패를 확인한다.
- 변경 없는 문은 가능한 한 동일 identity와 HP/개폐/자동 닫힘 상태를 유지한다. 실제 삭제/교체 대상만 기존 월드 객체 제거, AOI 제거 패킷, 타이머 무효화, collision 정리까지 완료한다. 실패한 리로드는 기존 유효 정의와 문을 유지한다.
- 기존 CWorld.leaveAndRemoveObject 및 현재 generation/smartId 수명 계약을 활용한다. 새 ID로 전체 재생성 후 구형 객체를 방치하는 방식 금지. 운영 중 문 리로드와 공성·던전 이벤트·공격/개폐 동시 실행을 검증한다.
- GM 성공 메시지는 실제 reload 성공 후에만 표시한다. 단순 호출이 반환했다는 이유로 성공을 알리지 않는다.

### D02. 자동 닫힘 및 문 상태 경쟁

[L1DoorInstance L26–27, L205–217](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/Instance/L1DoorInstance.java#L205-L217), [L269–305](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/Instance/L1DoorInstance.java#L269-L305).
- AUTO_CLOSE_GENERATION=1 고정. 이전 개방의 예약이 수동 닫힘→재개방, 수리, 리로드 후 새 개방에 적용될 수 있는지 현재 wheel의 dedup/cancel 동작과 함께 재현한다.
- 문별 개방 generation 또는 현재 deadline을 권위 상태로 사용한다. 수동 닫힘, 파괴, 삭제, 수리, 교체 시 이전 timer를 무효화한다. 기존 5초/5분/30분 정책(113,125 / 4100–4111 / 8001–8010)을 그대로 유지한다.
- timer admission 거부 시 열린 상태가 반영되거나 비용만 차감되는 부분 실패가 없어야 한다. 예약 보장 또는 기존 bounded retry로 해결한다.
- Open/Close/SetHP/Die/ResetDoorState가 여러 PC owner/NPC timer에서 접근되는 실제 경로를 추적한다. 개폐 상태, HP, 파괴 여부, damage grade, collision 갱신을 일관된 단위로 확정한다. 새 전역 락/스레드 금지.
- door cache의 true/false 갱신은 기존 L1Map을 사용한다([L453–489](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/Instance/L1DoorInstance.java#L453-L489)). 동일 타일에 문이 겹치거나 리로드/삭제되는 경우 열린 문 하나가 닫힌 다른 문의 차단을 해제하지 않도록 검증한다. 인스턴스 map identity와 일반 월드 map ID를 혼동하지 않는다.
- 패킷 송신 실패가 이미 확정된 문/통행 상태를 역전시키지 않도록 하고, 신규 관측자에게 올바른 현재 상태를 보내도록 유지한다.

### D03. 접근 권한·열쇠·보상 원자성

[CS_Door L25–145](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Door.java#L25-L145), [L150 이후](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Door.java#L150).
- 현재 클릭 좌표의 PC 인접 범위와 objectId를 각각 확인한다. 실제 대상 CDoor의 map identity/도달 범위/가시성/문 geometry를 직접 확인하는지 전체 수신 경로를 감사한다. 위조 좌표 또는 다른 맵의 objectId로 원격 개폐 가능한지 재현하고 차단한다.
- 기존 아지트 관리인/혈맹 권한, 열쇠, 하딘·화룡·기란 감옥, 특수 문 ID와 보상 확률/수량을 그대로 유지한다.
- 113 열쇠 차감 및 giranCaveBox의 DeleteItemInInventory 반환값 미검사 후 open/reward 경로를 확인한다. 동시에 여러 사람이 동일 문을 열 때 열쇠·보상·문 상태가 중복 확정되는지 검사한다. 기존 L1InventoryTransaction/CacheD receipt 및 현재 월드 owner 정책으로 안전하게 연결한다. 실제 차감 성공 및 개방 승인이 확인된 경우에만 해당 보상을 지급한다. 실패/ACK loss로 차감만 되거나 이중 지급되지 않게 한다.
- 문 파괴의 수비병 반응, 공성 상태, damage grade, 기존 HP 갱신 및 전투 호출을 유지한다. 일반 전투 또는 공성 시스템 전체를 새로 작성하지 않는다.
- 기존 primitive ID/성/관리인 인덱스 및 AOI 브로드캐스트 최적화는 보존한다. 문 조회 전역 순회로 회귀 금지. 사용되지 않는 주석 코드와 중복 상태/accessor는 참조 이관 후 정리한다.

## 2. 편지 시스템 — CPost / CPostInfoForUser / PostUtil

### NC 실제 구조

- [Post.h L45–168](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Post.h#L45-L168): CPost는 개별 편지 ID, 발신/수신자, 상태 및 DB 처리 중 여부를 소유한다. PostUtil은 발송·수신·조회·삭제·취소 및 validation을 담당한다.
- [Post.h L193–264](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Post.h#L193-L264): CPostInfoForUser는 유저별 편지 목록, 조회/발송 지연, 처리 상태, 읽기/받기/취소 수명을 소유한다.
- [Post.cpp L289–380](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Post.cpp#L289-L380): 유저별 받은/보낸 편지의 추가, 제거, ID 조회.
- [Post.cpp L683–759](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Post.cpp#L683-L759): DB 응답 후 재화/아이템 상태 갱신 및 접속자 편지함에 편지 추가, 중복 ID 확인.
- [Post.cpp L935–1010](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Post.cpp#L935-L1010): 편지 삭제와 유저별 목록 정리.
- CPostFriend는 NC 편지 주소록이다. RKern에 동일한 실제 기능이 없다면 신규 주소록을 임의 구현하지 않는다. 기존 CFriends/차단 목록과 역할이 겹치지 않게 한다.

NC의 첨부 아이템, 대금 청구, 반송, 자동 삭제 기간, 송신함 등 L2 전용 기능을 추가하지 않는다. RKern의 현재 개인 편지/혈맹 편지/보관함 규칙을 유지한다. NC도 목록 조회가 선형인 부분이 있으므로 그 비효율까지 모방하지 않는다.

### 목표 클래스/패키지

| 기존 책임 | NC 기반 최종 명칭 |
|---|---|
| LetterTable.Letter 및 LetterHeaderData | CPost (개별 편지의 기존 필드, 목록용 표현은 필요한 경우 최소 분리) |
| SC_LetterList 내부 SQL 목록 로딩 및 상태 | CPostInfoForUser (유저별 권위 편지함 상태/목록 조회) |
| LetterTable 및 CS_Mail의 발송/읽기/삭제/보관/비용 검증 | PostUtil (기존 CacheD 영속화 경로 유지) |
| CS_Mail | L1 packet decode 및 PostUtil/유저 편지함 호출 |
| SC_LetterList | L1 packet encode 전용, DB 접근 제거 |

패키지 예: model.character.post. LetterTable SQL을 PostUtil 또는 기존 CacheD의 실제 저장 책임에 흡수한다. 별도 DB 서비스/스레드/큐를 만들지 않는다. 모든 기존 writeLetter, deleteLetter, linked item cleanup, GM/시스템 발송, SC/CS 패킷 및 테스트를 전수 추적하고 구형 LetterTable/내부 DTO/불필요한 호환 API는 제거한다. 발송 데이터와 수신자 캐시 책임을 중복 클래스/중복 복사로 늘리지 않는다.

### M01. 현재 안전성은 반드시 보존

[LetterTable L27–116](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/datatables/LetterTable.java#L27-L116), [L139–253](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/datatables/LetterTable.java#L139-L253), [CS_Mail L62–181](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Mail.java#L62-L181), [L182–273](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_Mail.java#L182-L273).
- 기존 수신자별 mailboxOrderKey FIFO, 혈맹 단체 편지의 전 수신자 lane 예약, CacheD receipt/단일 DB transaction, 수신자 character row FOR UPDATE, sender/receiver/session 소유권 유지.
- 개인 50아데나, 혈맹 1000아데나, 일반 40/혈맹 80/보관 10 제한, 기존 발송 지연/레벨/차단 규칙, 현재 HTML/패킷 프로토콜 및 문자 인코딩 유지.
- 커밋 전 성공 전송/재화 차감 확정/캐시 게시 금지. DB 실패·ACK 유실·중복 전송·재접속·서버 재시작에도 원자성 보존. 오프라인 수신자를 접속 중으로 가정하지 않는다.
- 편지 아이템과 연결된 행 삭제, GM/시스템 편지, 일반 NPC/퀘스트 등 발송자의 기존 트랜잭션에 참여하는 모든 호출을 이관한다. 구형 API의 반환값이 admission인지 durable commit인지 혼동하지 않는다.
- 혈맹 편지의 발송 권한(타 혈맹 이름 지정), offline 차단 정책, 기존 GM 예외를 실제 호출 경로/운영 규칙과 비교하여 발견된 우회만 수정한다. 기존 정상 발송을 제한하는 새로운 정책을 임의로 추가하지 않는다.

### M02. 패킷 안에 섞인 JDBC 제거

[SC_LetterList L97–123](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_LetterList.java#L97-L123), [L183–279](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_LetterList.java#L183-L279).
- 현재 sendListAsync는 CacheD worker에 보내므로 일반 목록 요청이 네트워크 owner에서 직접 SQL을 실행한다고 주장하지 않는다. 다만 Data 생성자에 SELECT * 목록 쿼리 및 legacy 본문 조회 쿼리가 들어 있다.
- CS_Mail의 정상 read는 이미 소유권 확인된 SQL transaction에서 createRead를 사용하는데 별도의 Data(pc,type,id,read) / sendRead 등 legacy 경로가 남아 있다. 모든 호출을 조사해 DB 접근이 가능한 packet 생성 경로를 완전히 제거한다.
- CPostInfoForUser/PostUtil에서 필요한 header 필드만 명시하여 조회한다. 목록에는 본문을 읽지 않는다. DB 결과나 확정된 캐시 snapshot만 SC_LetterList에 전달한다. 기존 wire 순서/타입/인코딩을 유지한다.
- COUNT/INSERT 및 recipient lock을 유지하고, DB 엔진 검사 및 schema metadata 조회가 매 transaction 반복되는 비용은 안전한 검증·캐시 정책으로 줄일 수 있는지 측정한다. 실제 트랜잭션 안전 조건을 삭제하지 않는다.

### M03. NC식 유저별 편지함 — 반복 SQL 및 임시 객체 절감

- 접속 중인 실제 유저의 CPostInfoForUser를 owner에 귀속한다. 필요할 때 lazy load하며 편지를 쓰지 않는 접속자에게 최대 용량의 배열/본문/DTO를 미리 생성하지 않는다. 기존 40/80/10 제한과 header 데이터에 맞는 bounded 저장을 사용한다.
- DB authoritative, 캐시는 커밋 이후에만 갱신한다. 개인/혈맹/보관 분류의 ID, 읽음, 날짜, 발신자, 제목 및 기존 정렬 규칙을 유지한다. 본문은 기존 읽기 transaction으로 필요 시 조회하는 방법을 우선한다.
- 반복 목록 요청은 유효한 메모리 snapshot으로 처리한다. 실제 메모리·할당·SQL 감소를 측정한다. 커밋 이후 notification 실패 또는 owner admission 거부 시 캐시 invalidation/재동기화 계약을 반드시 보장한다.
- 첫 load와 동시 발송/보관/삭제를 동일 mailbox FIFO에서 순서화한다. 늦은 load가 커밋된 최신 갱신을 덮어쓰지 않도록 generation/version 또는 기존 receipt 순서로 검증한다.
- 타 owner 수신자 캐시를 직접 변경하지 않는다. 기존 CIO completion을 사용하고 session stamp/character identity를 검증한다. 로그아웃 시 메모리 회수, 오프라인 발송은 DB에만 확정, 로그인/재접속 후 최신 DB 기준 복구.
- 외부 DB 수정/GM 리로드/캐시 무효화 정책을 정한다. DB 장애 시 오래된 cache를 권위 있는 빈 편지함으로 잘못 게시하지 않는다. 보관함 용량 및 삭제 권한 판단은 안전한 DB transaction으로 최종 확인한다.
- 발송용 immutable snapshot, 목록용 DTO, packet wrapper를 여러 번 복제하지 않도록 실제 allocation을 조사한다. primitive ID 및 bounded array 우선, 필요한 객체만 사용한다.

### M04. 실패 경계 및 통합 검수

- submitMailSql의 CacheD job 실패, completeSessionReply 거부 시 반환/사용자 통지 및 cache invalidation 경로를 실제 재현한다. 커밋됐지만 응답 유실된 작업을 재요청했을 때 중복 차감이나 삭제 오류가 나지 않도록 한다.
- 삭제는 ID/수신자/종류 조건으로 검증, 보관은 10개 제한과 동일 ID 재요청을 보존한다. 배치 삭제 내 duplicate ID/비정상 count/위조 ID/다른 세션의 소유권을 검증한다.
- 목록 조회 실패, 본문 부재, 불완전한 데이터, 문자 인코딩 오류 및 클라이언트 정상 응답을 각각 처리한다. 필요 없는 전체 컬럼 로딩과 반복 DB 작업을 제거한다.
- CPostFriend, 첨부/대금 편지 같은 현재 없는 기능을 이름 맞추기 위해 추가하지 않는다.

## 3. 전체 참조 이관 및 최종 검증

```sh
rg -n 'L1DoorInstance|DoorSpawnTable|L1RaidDoorInstance|L1LiftGateInstance|CDoor|CStaticObject|SC_DoorPack|CS_Door|spawnlist_door|setClosedDoorCached|refreshDoorCacheByStatus|repairGate|LetterTable|LetterHeaderData|SC_LetterList|CS_Mail|writeLetter\(|deleteLetter\(|deleteOwnedItemLetter|mailboxOrderKey|MAIL_ORDER_KEY|CPostInfoForUser|PostUtil' rkern
```
- 실제 최신 HEAD에서 GameServer, BuilderCmdHandler, CObjectDB/NPC 생성 factory, siege/house, NPC action, 인스턴스, 스폰/삭제, GM 리로드, 공격·스킬·AOI·패킷, 편지/재화/CacheD 호출 및 테스트를 전수 이관한다. 사용되지 않는 구형 클래스/호환 wrapper 참조 0.
- 문: 실제 월드 객체 수/ID와 collision 상태를 여러 번 reload 전후 비교, SQL 로드 실패, 중복 ID, 문 열기→닫기→다시 열기, 이전 timer, 공격/파괴/수리/개폐 경쟁, 공성 및 인스턴스 map 복제/종료, 정상/위조 클릭, 열쇠 차감 실패, 동일 보상 경쟁, 예약 거부. 유령 문, 통행 불일치, 중복 지급/차감 0.
- 편지: 기존 패킷 golden bytes, 개인/혈맹/보관 목록 및 정렬, 비용·제한·차단, 오프라인 발송, 동시 수신/읽기/삭제/보관, 다른 유저 ID 위조, ACK loss/DB rollback, 캐시 초기 로드와 커밋 경쟁, owner 거부, 로그아웃/재접속. 수신 데이터/잔액/편지 수 정확성 및 stale cache 0.
- Java 21 전체 의존성 컴파일 및 실제 회귀 실행. DB fixture에서 기존/신규 정상 동작과 오류 주입 테스트. 문/편지 외 작업의 회귀도 확인한다.
- 동일 부하의 반복 목록 조회 SQL 횟수, CPU, JFR allocation/retained heap, owner queue/지연, 문 리로드 객체 수 및 timer 수를 비교한다. 기존 메모리/성능 목표를 훼손하는 불필요한 클래스·큐·캐시 확장 금지.
- 최종 보고에 NC 실제 클래스/메서드 대응표, 기존→최종 클래스/패키지명, 삭제/변경 파일, 재현한 결함과 수정 결과, 테스트 통과 및 미검증 항목을 기록한다.

**이번 보고서의 정적 근거는 직접 확인했으나 전체 참조 전수 검색, Java 컴파일, 실제 DB/인게임 재현은 구현 단계의 검증 항목이다. 이름만 변경한 상태는 완료가 아니다.** 기존 L1 동작 유지 및 실제 오류 수정, 전체 호출 이관, 성능 검증까지 완료할 것.

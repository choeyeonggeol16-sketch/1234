# RKern NC식 CCommunity 게시판 실행 구조 이관 및 오류 수정

작성일: 2026-11-29 KST
기준: [RKern d8196ec](https://github.com/choeyeonggeol16-sketch/1234/tree/d8196eca6ba61cc47dd13bb377ca085ab2366833) (아이템 재사용 deadline 반영 이후 최신 gameplay 브랜치). NC 기준: [공개 OFF 복원 소스 abbb2e5](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
**사용자 지시: 독립 CommD를 만들지 않는다. NC의 게시판 요청→처리→응답→화면 갱신이라는 실행 책임만 기존 RKern CacheD/CIO 안으로 이관한다. 게임 동작, L1 게시판 패킷, 운영 정책은 현재 우리 서버 기준이다. 이름만 변경하지 말고 실제 오류를 수정한다.**
이 커밋은 보고서만 추가한다. 구현 담당자는 최신 HEAD에서 작업하며 이미 진행된 이벤트/CBugRace/문/편지/변신/아이템 작업을 원복하지 않는다.

## 1. NC 원본 실행 흐름

- [UserSocketBbs.cpp L35–68](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocketBbs.cpp#L35-L68): CommunityBBS가 접속 유저를 확인하고 _bbsinit/_bbslist 명령을 파싱하여 CCommCli에 요청한다. [L119–145](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocketBbs.cpp#L119-L145), [L210–267](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocketBbs.cpp#L210-L267): 본문 조회, 쓰기 양식, 답글/수정 양식, 삭제의 요청 분리.
- [CommCli.cpp L322–356](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommCli.cpp#L322-L356): RequestBBSList, RequestBBSRead는 세션 ID/DB ID/혈맹/월드/게시판/페이지/검색 조건을 내부 통신으로 전달한다.
- [CommCli.cpp L421–451](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommCli.cpp#L421-L451): RequestBBSWrite가 opcode 5로 작성자의 서버 ID, DB ID, 혈맹, 이름, 계정, 월드 및 게시판/글 내용에 해당하는 파라미터를 전송한다. [L453–471](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommCli.cpp#L453-L471): 댓글, [L537–575](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommCli.cpp#L537-L575): 수정/삭제 요청.
- [CommSocket.h L17–46](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommSocket.h#L17-L46), [CommSocket.cpp L105–135](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommSocket.cpp#L105-L135): 커뮤니티 서버 전용 소켓 및 응답 opcode dispatch.
- [CommSocket.cpp L404–418](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommSocket.cpp#L404-L418): CommBBSWriteArticlePacket 응답 수신 → ResolveCommUser → RequestBBSList(user, boardId, 1, flags). 현재 유저를 다시 찾고 게시판 첫 페이지를 요청한다.
- [Community.h L13–67](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Community.h#L13-L67), [Community.cpp L341–496](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Community.cpp#L341-L496): CCommunity가 DB 결과/커뮤니티 응답을 받아 본문, 목록, 양식의 HTML/문자열을 구성한다.
- [CommCli.cpp L136–187](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommCli.cpp#L136-L187): CommD 연결/서비스 사용 여부 확인. CommD 내부 SQL/트랜잭션 및 캐시 구현은 공개 복원 저장소에 없으므로 확인할 수 없다. NC 글쓰기 응답 자체가 SQL durable commit을 증명한다고 단정하지 않는다.

```text
NC: CommunityBBS / 글쓰기 요청 진입
    → CCommCli::RequestBBSWrite
    → CommD (독립 서버)
    → CCommSocket / CommBBSWriteArticlePacket
    → RequestBBSList
    → CCommunity / 목록 응답
```

NC에는 검색, 댓글, 답글, 수정, 즐겨찾기 및 HTML UI가 있지만 현재 L1에 없는 기능을 이번에 추가하지 않는다. 혈맹 게시판용 CClanBBSHTML 및 CacheD CPledgeBBS를 일반 글 게시판과 혼동하지 않는다.

## 2. 현재 RKern — 실제 조사 결과

| 파일 | 현행 실행 |
|---|---|
| [L1BoardInstance](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/Instance/L1BoardInstance.java) | NPC ID로 일반/건의/랭킹/버그베어 게시판 분기, SC 패킷 호출 |
| [CS_BoardWrite](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardWrite.java) | 레벨/제목/GM/비용 검사, 인벤토리 차감, L1BoardPost.create 계열 직접 호출 |
| [CS_BoardDelete](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardDelete.java) | 자유게시판 글 조회 후 작성자/GM 검사, 대상 NPC 분기에 따라 다른 게시판 삭제 |
| [CS_BoardList](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardList.java) / [CS_BoardRead](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardRead.java) | 게시판 객체 조회 및 onAction/onActionRead 호출 |
| [L1BoardPost](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/templates/L1BoardPost.java) | 게시글 데이터와 JDBC DAO 혼재. board_id별 MAX(id)+1, INSERT, SELECT, DELETE |
| [SC_Board L334–380](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_Board.java#L334-L380) | 일반 목록은 CacheD worker 조회 및 CIO reply, 특수 게시판은 메모리에서 즉시 구성 |
| [SC_BoardRead L127–181](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_BoardRead.java#L127-L181) | CacheD worker 본문 조회, CIO completion, MS949/100바이트 패딩 |
| [TradingBoardAccessItems L23–66](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/item/function/TradingBoardAccessItems.java#L23-L66) | 아이템 3000195/474750/474751로 원격 게시판 열기 |
| [AppCenterService L263–270](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/appcenter/AppCenterService.java#L263-L270) | board_posts에서 공지 snapshot 조회, 별도 HTTP 소비 경로 |

이미 목록/본문은 비동기 DB 실행으로 개선된 부분이 있다. 이를 동기 SQL로 되돌리지 않는다. 현재 글쓰기·삭제는 그 구조와 일치하지 않는다.

## 3. 목표 구조 및 NC 명칭 적용

```text
CS_BoardWrite / CS_BoardDelete / CS_BoardList / CS_BoardRead
    → CCommunity (게시판 식별, 정책, 요청 및 완료 처리)
       → 기존 CacheD board lane / L1InventoryTransaction
          → board_posts DB
       ← 확정된 결과 또는 실패
       → 기존 CIO session owner
       → SC_Board / SC_BoardRead (순수 packet encode)
```

- 전용 패키지 model.world.community 또는 기존 동등한 패키지에 CCommunity를 도입한다. NC CCommunity의 화면·게시글 처리 책임과 CCommCli 요청 경계를 L1 내부 실행으로 적응한다. RequestBBSWrite, RequestBBSList, RequestBBSRead, RequestBBSDelete, GetArticleList, ReadArticle 등의 확인된 NC 메서드명은 실제 대응 책임에 사용한다.
- L1BoardPost의 데이터/SQL/한글 메서드별 중복 wrapper를 정리한다. 실제 대응하는 NC 게시글 데이터 클래스명은 CommD 구현 부재로 미확인이다. 이름을 임의로 NC 원본이라고 주장하지 말고, 필요한 최소 게시글 데이터 타입만 둔다. CCommunity는 게시판 서비스 역할이지 물리적 NPC 자체가 아니다. L1BoardInstance의 NPC 생성/관측/상호작용 책임은 유지하고 실제 NC 대응이 확인된 경우에만 클래스명을 이관한다. SignBoard와 커뮤니티 게시판을 같은 객체라고 단정하지 않는다.
- 별도 CommD, CCommSocket, loopback TCP, 가짜 내부 패킷, 새 DB executor/worker/queue, 신규 스케줄러를 만들지 않는다. CCommCli도 실제 통신이 없으므로 호환용 wrapper로 만들지 않는다. 기존 CacheD ordered job, receipt, CWorld 및 CIO owner를 사용한다.
- CS/SC 기존 wire opcode, 게시판 objectId, 페이지 cursor, MS949와 100바이트 본문 패딩을 보존한다. SC 패킷에서 SQL/게시판 권한 정책을 제거하고 검증 완료 snapshot만 encode한다.
- 성공 응답은 DB 커밋 이후에만 게시한다. NC의 완료 후 목록 갱신을 기존 L1 UI 프로토콜에서 지원하는 정상 흐름에 연결한다. 기존 L1 메시지와 화면 동작을 깨는 임의 추가 패킷/HTML 금지. 동일 글 등록 뒤 목록을 요청하면 확정된 글이 조회되어야 한다.

## 4. 실제 오류와 수정 지시

### B01. 글쓰기 차감 및 INSERT 분리 (높음)

[CS_BoardWrite L195–249](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardWrite.java#L195-L249), [L1BoardPost L105–133](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/templates/L1BoardPost.java#L105-L133).
일반/건의 글쓰기에서 500아데나 보유 확인→DeleteItemInInventory→create/createPhone→성공 메시지 순서다. 삭제 결과와 create의 null 반환을 확인하지 않는다. DB 실패 시 비용만 소모되거나 실제 등록되지 않은 글을 성공 처리할 수 있다. 인벤토리 차감이 거부되어도 게시글 등록을 시도하는 경로가 있다.
- 기존 L1InventoryTransaction/CacheD receipt로 비용과 게시글 INSERT를 같은 DB transaction에 포함한다. 유료 게시판에서는 debit과 INSERT 모두 성공해야 한다. GM 무료 게시판도 확정된 INSERT 이후 결과를 처리한다.
- SQL 실패/ACK loss/재시도/로그아웃 중에도 중복 비용과 글 중복 생성이 없어야 한다. 확정된 요청은 receipt 단위로 조회/재처리하고, 사용자가 의도적으로 새 글을 작성하는 정상 요청은 구분한다.
- 건의사항은 제목을 -비밀글-로 저장하는 현재 정책을 유지한다. 기존 성공·실패 메시지는 확정된 결과에 따라 전달한다.

### B02. 삭제 대상 게시판과 작성자 조회 불일치 (높음)

[CS_BoardDelete L44–95](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardDelete.java#L44-L95), [L1BoardPost L289–316](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/templates/L1BoardPost.java#L289-L316).
현재 항상 L1BoardPost.findById(topicId)로 자유게시판(board_id=1)의 글을 읽고 작성자 및 GM 검사 후 npcId에 따라 notice/GM/건의 게시판의 동일 숫자 ID를 삭제한다. board_id별 번호가 독립이므로 다른 게시판의 글을 잘못 권한 검증하거나 정상 삭제가 거부될 수 있다.
- 동일한 논리 board_id + topicId로 조회/권한검증/DELETE까지 일관 처리한다. 작성자 및 GM 정책은 현재 의도(기존에는 GM이면서 작성자 일치)를 보존하고 전체 호출/운영 정책 확인 후 실제 우회만 수정한다. 임의로 일반 유저 삭제나 전체 GM 삭제 권한을 추가하지 않는다.
- 삭제 대상 게시판의 작성자 정보 확인과 DELETE는 같은 transaction 안에서 실행하거나 동일 조건의 원자적 SQL로 처리한다. 이미 없거나 다른 작성자의 글을 성공 처리하지 않는다. delete count와 실패 원인을 구분한다.
- 대상 작성자 이름은 서버의 인증된 캐릭터 정보와 비교한다. 기존 DB에 작성자 ID가 없다면 이름 정책/캐릭터명 변경과 중복을 감사하여 필요할 때만 안전한 migration을 제안한다. 기존 게시글 유실 금지.

### B03. 게시판 분류 중복 및 접근 권한

[SC_Board L72–150](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_Board.java#L72-L150), [SC_BoardRead L43–75](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_BoardRead.java#L43-L75), [CS_BoardWrite L85–249](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_BoardWrite.java#L85-L249), [L1BoardInstance L44–103](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/Instance/L1BoardInstance.java#L44-L103).
목록은 42000162를 GM1, 42000163을 GM2, 4200099를 GM3와 같은 분기로 처리하지만 본문/쓰기/삭제의 switch에는 이 alias가 없다. 실제 NPC 설정과 호출을 확인해 의도에 맞는 하나의 게시판 식별/정책으로 통합한다. default가 특수/비활성/랭킹 게시판을 자유게시판 쓰기/삭제로 처리하는지 재현한다.
- 논리 board_id는 이미 1=자유, 2=공지, 3/4/5=GM, 6=건의, 8=AppCenter로 통합되어 있다([L1BoardPost L23–43](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/templates/L1BoardPost.java#L23-L43)). 테이블을 다시 쪼개지 않는다. board_posts 유지.
- 글쓰기 레벨 Config.BoardLevel, 제목 16자 제한, GM Config.GMCODE, 읽기 제한(건의 NPC 500002 및 9200036의 GM 확인), 비용 및 비활성 NPC ID를 전수 대조한다. 현재 없는 권한을 임의로 추가하지 않는다. NPC 9200036이 실제로 어느 저장 분류에 속하는지는 DB/호출 확인 후 확정한다.
- 일반 NPC 클릭, 아이템 원격 접근(TradingBoardAccessItems), NPC objectId 위조, 다른 맵/다른 인스턴스, 리로드 후 object identity, 특수 게시판에서 일반 CRUD 패킷 수신을 검증한다. 기존 정당한 원격 접근은 보존하고 실제 권한 우회만 차단한다. 거리 제한을 일괄 추가해서 원격 아이템 기능을 망가뜨리지 않는다.
- 특수 랭킹/버그베어/드래곤 키/인챈트/수표감시/경매 게시판은 글 CRUD와 분리한다. 현재 노출/차단 상태 유지. CBugRace 보고서 적용 시 해당 클래스 참조는 최신 이름으로 연결한다.

### B04. DB 소유권·글 ID·직접 SQL

[L1BoardPost L105–190](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/templates/L1BoardPost.java#L105-L190).
createPost는 static synchronized로 전체 게시판 쓰기를 직렬화하고 MAX(id)+1을 조회하여 별도 INSERT를 한다. 현재 단일 JVM 내 호출은 이 monitor로 보호되지만 다른 writer/재시작/이전 최대 번호 삭제까지 포함한 ID 정책은 이 코드만으로 보장되지 않는다. 기존 PK/인덱스/DB engine을 확인한다.
- 글쓰기·삭제를 직접 JDBC 호출 경로에서 제거하고 기존 CacheD lane에 제출한다. 읽기/목록도 게시판 lane과 현재 캐릭터/계정 receipt 순서에 맞추어 동일 게시판의 승인된 변경보다 조회가 앞서지 않게 한다. 현재 CacheD의 다중 lane 예약 계약을 활용한다. 전 게시판 static lock을 DB I/O 동안 잡는 형태 금지.
- board_id별 번호 체계 및 pagination을 보존한다. 가장 큰 글 삭제 후 번호 재사용이 stale 요청에 다른 글을 가리키는 문제를 재현한다. 필요하면 board_id별 단조 증가 sequence를 동일 transaction에서 안전하게 관리하고 기존 MAX 값 이상으로 초기화하는 migration을 제시한다. 실제 schema 검증 없이 PK/번호 체계를 임의 변경하지 않는다.
- 성공/미존재/SQL 실패를 분리한다. 현재 findById는 SQL 실패 시 null, index는 빈 목록, delete는 예외 로그 후 반환이므로 실패가 정상 빈 게시판/정상 삭제로 오인될 수 있다.
- 본문/제목/이름의 인코딩 바이트 길이, DB 컬럼 한계, CIO wire frame 한계를 조사하여 잘못된 입력을 차감 전에 거부한다. 기존 허용 글 길이와 정상 한글/MS949 동작 유지.

### B05. 목록/본문 실행 책임 및 불필요한 할당

[SC_Board L68–158](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_Board.java#L68-L158), [L1BoardPost L165–190](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/templates/L1BoardPost.java#L165-L190), [SC_BoardRead L43–85](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_BoardRead.java#L43-L85).
현재 목록은 글 8개 조회에 본문(content)까지 읽고 L1BoardPost 객체를 생성한 뒤 BoardPostNode로 다시 복사하며 사용하지 않는 bugNodes 목록도 생성한다.
- 목록 쿼리는 id/name/date/title만 조회. 실제 본문 요청 때만 content 조회. 기존 8개 및 id DESC/cursor 이전 글 페이지를 유지한다.
- 필요한 snapshot만 생성하고 중복 DTO/list/byte[] 할당 제거. 새로운 전 게시판 본문 상주 캐시나 별도 주기 로딩 금지. 기존 CacheD 경로에서 반복 목록 비용을 측정한 뒤 제한된 header snapshot 캐시가 실익이 있을 때만 도입한다.
- 직접 frame encode 및 MS949 100바이트 최소 본문 패딩 유지. 현재 패킷의 특수 모드, packet length 계산 및 글자수 제한을 회귀 검증한다.
- SQL 결과 생성과 패킷 송신을 분리한다. 기존 SC_Board.create 등의 동기 factory 전체 호출을 확인해 CIO owner에서 DB를 직접 조회할 수 있는 경로를 제거한다. 특수 게시판의 실제 메모리 조회는 불필요한 DB job으로 바꾸지 않는다.

### B06. 응답 수명과 AppCenter 정합성

[SC_Board L338–380](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_Board.java#L338-L380), [SC_BoardRead L127–163](https://github.com/choeyeonggeol16-sketch/1234/blob/d8196eca6ba61cc47dd13bb377ca085ab2366833/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_BoardRead.java#L127-L163).
현재 계정/PC/session 동일성 검사는 존재한다. sessionStamp 및 실제 게시판 object identity, 게시판 교체/다음 페이지 요청 등의 stale reply를 확인한다. completion 거부와 send 실패를 성공으로 처리하지 않는다.
- 기존 CIO session owner에서 응답하고 로그아웃·재접속 이후 이전 요청이 새 캐릭터에게 전달되지 않도록 한다. DB 커밋 자체는 응답 유실과 무관하게 보존한다.
- AppCenterService가 동일 board_posts를 조회하는 공지 목록/본문과 게시글 번호가 유지되도록 확인한다. AppCenter HTTP 서비스나 독립 프로세스 변경은 범위 밖이다. 게시글 갱신과 기존 AppCenter snapshot 갱신 정책 간 정합성 확인.
- 기존 GM/운영 도구/시스템 공지/아이템을 통한 글 CRUD 또는 목록 호출을 전수 이관한다. 최신 HEAD 전체 rg 결과를 근거로 삭제 대상을 확정한다. 공개 소스에서 CommD 내부 구현을 확인한 것으로 주장하지 않는다.

## 5. 완료 기준

```sh
rg -n 'L1BoardPost|L1BoardInstance|CS_Board(Write|Delete|Read|List)|SC_Board(Read)?|board_posts|board_free|board_notice|board_posts_fix|board_mjnotice|createGM[123]?\(|createPhone\(|findByIdGM|indexGM|delData\(|TradingBoardAccessItems|CCommunity' rkern database
```
1. Java 21 전체 의존성 컴파일 및 기존 회귀. NPC factory, GM, AppCenter 및 원격 아이템 호출 전체 이관. 불필요한 호환 wrapper 삭제. 별도 CommD/통신/스레드/queue 0.
2. 실제 DB fixture에서 모든 게시판별 글쓰기/읽기/목록/삭제, 같은 숫자 ID를 가진 서로 다른 board_id, alias, 권한 위조, 일반/GM/비활성/건의 게시판과 특수 게시판의 동등성을 검증한다.
3. 일반·건의 글쓰기 비용 500아데나, 부족한 재화, 중복 패킷, INSERT rollback, ACK loss, 재접속/재시작, 큐 포화 및 DB 장애에서 비용 유실/무료 등록/중복 게시글 0. 정상 GM 무료 글쓰기 유지.
4. 동시 글쓰기 및 삭제/읽기, 최신 글 삭제 후 stale ID, 정렬과 페이지 cursor, 목록에 본문 로드 0, 글쓰기 완료 후 목록에 확정된 데이터가 보이는지 검증한다.
5. 기존 SC_Board/SC_BoardRead golden bytes 및 특수 게시판 출력 검증. 정상 한글/최대 제목·본문/패딩, 실패 응답, session stale completion, 원격 접근 아이템, AppCenter 공지 유지.
6. 동일 부하의 CIO owner blocking JDBC 횟수, 글쓰기/목록 SQL 횟수 및 CPU/할당, queue/지연을 측정한다. 기존 성능 개선을 훼손하지 않는다.
7. 실제 수정한 결함, NC 직접 확인된 책임과 L1 적응부, 변경/삭제 클래스·호출, 테스트 통과 및 미검증 부분을 기록한다. 이름 이동만으로 완료 처리 금지.

**현재 보고서는 직접 열람한 소스 기반 정적 분석이다. 전체 참조 전수 검색 및 실제 컴파일/DB/인게임 검증은 구현 단계에 필요하다. NC CommD 내부 SQL은 미확인이다. 게임 소스는 이번 보고서 커밋에서 수정하지 않는다.**

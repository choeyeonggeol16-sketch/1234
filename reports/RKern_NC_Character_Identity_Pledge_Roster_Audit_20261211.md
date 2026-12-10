# RKern · NC 캐릭터 식별 정보 및 혈맹 명부 메모리 최적화 검토

작성일: 2026-12-11 (KST)

## 0. 기준 및 작업 범위

- RKern 비교 기준: `RKern_AppCenter_Market_Index_FULL_SRC_20261211.zip` (ZIP 항목 1,837개, Java 1,668개, SHA-256 `18d3b61a80d9d7f66e880c1e282d0c46a12482d99578f097b3e170c9d72f94a9`). 실제 ZIP CRC 검사 정상. 구현 담당자는 더 최신 운영 SRC가 있으면 그 버전을 기준으로 재대조하고 변경사항을 보존할 것.
- NC 비교 기준: 사용자 Google Drive의 `Open_LU4_L2OFF-main/CacheD/src/UserDb.cpp`, `PledgeDb.cpp`를 직접 읽음. 공개 복원 프로젝트는 [Open_LU4_L2OFF](https://github.com/luannbr/Open_LU4_L2OFF). Drive 전체와 GitHub HEAD의 동일성 및 NC 원본 실행 파일 전체의 동일성은 미검증.
- 본 문서는 분석 및 구현 요구사항이다. 생산 소스, DB 스키마, 운영 설정은 변경하지 않았다. 성능 개선량과 실서버 동작은 미측정.
- 목표: 단일 JVM의 기존 CacheD/CIO 소유 실행 구조에서 미접속 캐릭터 식별 정보와 혈맹 명부의 중복 상주 데이터를 줄이고, 기존 게임 동작·소유권·저장 확정성을 보존한다. 새로운 독립 프로세스, 스레드, 큐는 추가하지 않는다.

## 1. 캐릭터 이름·계정 식별 정보 — CUserDb

### 확인된 NC 구조

| 위치 (Drive 소스 기준) | 확인 내용 |
| --- | --- |
| CacheD/src/UserDb.cpp:938 이후, CUserDb::GetUser(int, bool, bool, int) | 월드와 캐릭터 ID를 키로 조회. 캐시 미스이며 loadIfMissing일 때만 LoadFromDb 실행. |
| 같은 파일:1013 이후, CUserDb::GetUser(const char16_t*, bool) | 월드별 소문자 이름 인덱스 조회 후 미스 시 LoadFromDb 실행. |
| 같은 파일:1046 이후, CUserDb::SimpleLoad | 캐릭터 이름·닉네임·레벨·직업·성별·종족·직급 등 필요한 일부 컬럼만 조회하는 경로가 별도로 존재. |
| 같은 파일:1176 이후, DeleteChar / 1195 이후, RefreshMaps | ID·이름·계정 인덱스 관리 책임이 CUserDb에 있음. |

NC의 전체 CUser 지연 로딩과 간단 정보 조회 분리는 확인됐다. 다만 NC가 어떤 데이터도 시작 시 선로딩하지 않는다거나 캐시가 자동으로 퇴출된다는 의미는 아니다. RKern에 그대로 옮기지 않고 사용 목적에 맞게 적응할 것.

### 확인된 RKern 구조

| 파일·라인 | 확인 내용 |
| --- | --- |
| src/l1j/server/server/GameServer.java:183 | 시작 시 CUserDb.loadAllCharName 호출. |
| src/l1j/server/server/storage/CUserDb.java:50–106, 259–285 | SELECT objid, char_name, account_name FROM characters로 전체 행을 읽는다. L1CharName을 primitive ID map 및 길이/대소문자 비교 TreeMap에 등록한다. 충돌 키만 ArrayList를 생성한다. revision 검증 후 인덱스를 교체한다. |
| src/l1j/server/server/templates/L1CharName.java:22–40 | ID, 이름, 계정명 3개 필드의 불변 객체. 전체 L1PcInstance가 상주한다는 뜻은 아니다. |
| CUserDb.java:108–125, 211–231 | 커밋 뒤 identity 공개, ID·정확한 이름·대소문자 무시 단일 이름 조회를 제공한다. 현재 matchesIdentity는 인덱스 미등록과 불일치를 구분한다. |
| CUserDb.java:129–208 | 이름 변경 SQL, 오프라인 계정 이동, 계정 순서 제어, COMMIT 후 publishIdentity를 이미 사용한다. |
| src/l1j/server/server/storage/CacheD.java:1851, 1963 | 저장·재실행 경로에서 pendingOwnerReplay 및 matchesIdentity를 사용한다. |

이 구조는 빠른 메모리 조회에 유리하지만 등록 캐릭터 수에 비례해 L1CharName, 문자열, TreeMap 엔트리 등의 상주 비용이 늘어난다. 시작/리로드에는 전체 데이터 로딩 비용도 있다.

### 이관 방향 (구현 후보, 우선순위 1)

1. 기존 CUserDb를 캐릭터 식별 정보의 유일한 소유자로 유지한다. NC처럼 전체 캐릭터 데이터 접근과 간단한 식별 정보 접근의 역할을 나눈다.
2. 이름 유일성, ID 존재, 계정 소유권 및 기존 대소문자 처리에 필요한 최소 인덱스는 유지한다. 먼저 문자열 중복, 엔트리 수, 인덱스 구조 및 retained heap을 측정하고 primitive 배열/맵, 공유 계정 문자열 등을 검토한다. 자료구조 변경이 실제 메모리 개선을 보여야 한다.
3. 상세 정보가 필요할 때만 기존 CacheD 경로를 사용한다. 선택적 캐시를 도입한다면 크기 한도, 단일 로딩, 실패 처리, 로그아웃/리로드 정책을 명시한다. 기존 동기 조회 API를 무조건 SQL 점조회로 바꾸지 않는다. CIO 소유자·인벤토리 잠금·이동/전투 실행 경로에서 DB 대기를 새로 발생시키지 않는다.
4. 전체 이름 인덱스를 제거하려면 먼저 운영 DB의 이름 유일성 인덱스와 collation, 정확 비교 및 기존 folded 충돌 정책을 실증해야 한다. 메모리 캐시 미스, DB 오류, 실제 미등록을 서로 다른 상태로 취급한다. 소유권 미확인 상태를 인증 성공이나 저장 허용으로 간주하지 않는다. 특히 현재 matchesIdentity의 미등록 허용 의미를 캐시 미스로 확장해서는 안 된다.
5. 이름 생성/변경/삭제/계정 이동의 기존 CacheD 순서, 트랜잭션, receipt, COMMIT 후 공개 및 revision guard를 유지한다. DB 변경 실패 또는 ACK 유실 시 오래된 캐시가 새 소유권을 덮어쓰지 않도록 한다.

### 호출부 및 필수 검증

- CS_CreateChar.java:71,136 / SC_ChangeCharName.java:115: 중복 이름 판정, 동시 생성·이름 변경, 대소문자 및 기존 충돌명.
- CS_DeleteChar.java:40,87 / CS_EnterWorld.java:194 / CDB.java:144: 삭제, 로그인, 이름 변경의 계정·캐릭터 동일성.
- CacheD.java:1851,1963: 저장 중 계정 이동·이름 변경·삭제, 지연 저장, ACK 유실 및 재실행.
- CS_AddBuddy.java:19 / CS_Craft.java:398 / L1ExcludingList.java:18 / L1CompanionInstance.java:1260 / L1ClanJoin.java:1169 / BuilderCmdHandler.java:3370,5027: 오프라인 대상 조회, 정확명 및 대소문자 무시 단일명 선택, 차단 목록, 펫 소유자, 혈맹 명부 및 GM 기능. getCharNameList를 포함한 모든 실제 참조를 추가 전수 점검한다.
- 실제 MySQL에서 존재하지 않는 캐릭터, 조회 실패, 신규 등록, 재접속, 동시 중복 이름, 계정 이전 중 지연 저장, 리로드 중 쓰기를 원본과 비교한다.
- 가상 캐릭터 1만/10만/100만 행에서 시작 시간, retained heap, 인덱스 엔트리 수, SQL 횟수, 조회 지연(p50/p99), 재로딩 시 최대 힙 사용량을 동일 조건으로 비교한다. 실패한 최적화는 채택하지 않는다.

## 2. 혈맹원 명부 — CPledgeDB 역할 참고

### 확인된 NC 구조

- CacheD/src/PledgeDb.cpp:1332 이후 `LoadPledgeInternal`은 혈맹 정보에 학원·회원·권한·스킬 등 상세 데이터를 붙이는 경로를 제공한다.
- 같은 파일:1400–1435 `LoadPledge`, `LoadPledgeForWorld`, `GetPledge(wchar_t*, bool)`에서 이름 인덱스 캐시 미스 시 해당 혈맹을 로딩한다.
- 이는 CacheD에서 확인한 동작이다. L2Server의 모든 혈맹 명부까지 지연 로딩한다거나 로그아웃 시 자동 퇴출된다고 확정할 근거는 없다.

### 확인된 RKern 구조

| 파일·라인 | 확인 내용 |
| --- | --- |
| src/l1j/server/server/datatables/ClanTable.java:58–145 | 전체 clan_data와 ClanID > 0 캐릭터의 이름·직급·레벨·메모·ID·직업을 2개 쿼리로 일괄 로드. 혈맹 기본 정보는 CWorld에 공개. 기존 시작 시 N+1은 이미 제거된 상태. |
| src/l1j/server/server/model/L1Clan.java:30–46, 152–190, 225–275 | ClanMember 객체에 상세 필드 저장. CPledgeMemberList는 primitive ID map과 배열 스냅샷을 사용한다. 구조 변경 시 copy-on-write로 기존 독자 안전성을 유지한다. |
| ClanTable.java:156–174 | readPledgeMembers(clanId)는 해당 혈맹의 이름·계정명·직급·Exp·메모·직업을 DB에서 조회하여 PledgeMember를 생성한다. |
| src/l1j/server/server/model/network/core/cs/packet/CS_WhoPledge.java:49–84,86–119 | 기존 CacheD ordered job에서 오프라인 명부를 읽고 CIO completion으로 전송한다. 전원 온라인 후보 수가 충분하면 SQL을 생략하고, 그 사이 로그아웃되면 DB 조회 경로로 재시도한다. 현재 세션/혈맹/해산 여부를 검증한다. |
| ClanTable.java:794 이후 | 리로드 후보를 먼저 완성한 뒤 공개한다. 기존 문장 캐시 및 실패 시 live 상태 보호를 보존할 것. |

핵심은 **명부에 이미 있는 오프라인 회원 정보 일부를 혈맹창을 열 때 다시 조회한다는 것**이다. 다만 기존 ClanMember.level과 UI의 Exp 기반 레벨 계산 등 데이터 의미가 다를 수 있다. 단순히 기존 필드만 사용하여 SQL을 제거하면 오프라인 레벨/직급/메모 표시가 달라질 수 있다.

### 이관 방향 (구현 후보, 우선순위 2)

1. 혈맹 ID, 이름, 군주, 공성/동맹/혈맹 버프·문장 등 월드에서 즉시 필요한 기본 정보는 상주 유지. 가입 인원, 권한 및 소유권 판단에 필요한 회원 ID/직급도 항상 정확하게 유지한다.
2. UI에서만 필요한 오프라인 회원 상세 정보는 기존 CPledgeMemberList 책임 내부에서 분리할 수 있는지 검토한다. 이름은 우편·추방 등에서도 사용되므로 임의 제거 금지. 미접속 회원의 상세 캐시만 필요 시 로딩하는 방식이나 기존 명부에서 안전하게 최신 상세 필드를 재사용하는 방식을 비교한다. 무조건 새 클래스를 늘리지 말 것. 필요하면 관리 책임 명칭 CPledgeDB를 사용하되 클래스/호출명 변경만을 위한 대규모 리팩토링은 금지.
3. UI 요청은 이미 구현된 CacheD ordered job/CIO completion을 사용한다. 같은 혈맹의 동시 요청은 중복 SQL을 줄일 수 있되 실패한 조회 결과를 빈 명부로 확정하지 않는다. 전원 온라인 SQL 생략, 중간 로그아웃 재시도, stale session/clan guard, 페이지 순서 및 MJBOT 직급 예외를 유지한다.
4. 가입·탈퇴·추방·직급 변경·메모·이름 변경·레벨/직업 갱신·혈맹 합병/해산의 COMMIT 후 캐시 무효화 또는 갱신을 보장한다. 조회 완료가 더 최신 revision을 덮어쓰지 않도록 한다. 회원의 창고 사용 권한과 혈맹 버프 자격이 상세 캐시 미스로 변하지 않게 한다.
5. 혈맹 기본 정보 전체 지연 로딩은 이번 범위에서 제외한다. 공성·혈맹 가입 정원·혈맹 창고·문장·온라인 명부가 이미 해당 정보를 사용한다.

### 호출부 및 필수 검증

- L1Clan.java:351–407,568–595: 명부 스냅샷, 회원 확인, 메모/직급 변경, 온라인 조회 및 창고 연계 제거.
- L1ClanJoin.java:146,263–270,532,769,875,1085,1169–1237: 정원, 합병, 가입/탈퇴/추방, 기존 객체 동일성 검증.
- ClanWarehouse.java:168 / PostUtil.java:180–185 / CS_EnterWorld.java:421: 창고 자격, 혈맹 우편 대상, 로그인 시 회원 확인.
- 실제 MySQL 및 CIO 경로에서 0명/일부/전원 접속, 혈맹창 동시 열기, 조회 도중 가입/탈퇴/추방/재접속/리로드/해산, 메모·이름·레벨 변경, 권한 변경과 창고 작업 경쟁을 검증한다.
- DB 오류/커밋 응답 유실 시 회원 정보·권한·인원수 오판, 중복 가입, 지연 응답, 아이템 소유권 변경이 없어야 한다.
- 다수 혈맹과 미접속 회원을 넣고 heap retained size, 명부 요청당 SQL 및 할당량, p99 응답시간을 원본과 비교한다. 전체 온라인 SQL 0 경로는 반드시 보존한다.

## 3. 구현 순서 및 완료 조건

- 1차: CUserDb 식별 정보의 실제 상주 비용 측정 및 최소 구조 개선. 이름/계정 식별 안정성 우선.
- 2차: 혈맹 기본/권한/명부 핵심 상태를 보존한 상세 데이터 중복 및 SQL 개선.
- 두 작업을 분리 검증하고 기존 친구·컴패니언·혈맹 창고·문장·NPC·전투·네트워크 코어를 임의로 수정하지 말 것.
- 기존 최신 SRC와 변경 파일 대조, Java 21 전체 의존성 타입 컴파일, 실제 MySQL 트랜잭션/장애 복구, 실제 로그인·혈맹창·우편·창고 회귀 및 동시 접속 부하 검증을 요구한다. 구문 검사나 모의 테스트만으로 운영 안전성을 확정하지 말 것.
- 실제 검증한 내용과 미검증 항목을 구분해 보고한다. 메모리 절감 또는 SQL 개선 실측값이 없다면 개선 완료라고 단정하지 않는다.

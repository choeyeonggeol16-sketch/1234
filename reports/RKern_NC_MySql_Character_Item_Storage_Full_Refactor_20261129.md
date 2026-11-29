# RKern NC식 캐릭터·아이템 영속성 전면 이관 지시서

작성일: 2026-11-29  
대상: `rkern/gameplay-optimization-20261129` / 기준 커밋 `765724707590d2d1b4ca3029a2b088e82f388e46`  
NC 비교 기준: `luannbr/Open_LU4_L2OFF` / `abbb2e5f474d40cf12539a8e97fddc52474ed95e` (공개 바이너리 복원 소스이며 NC 사내 원본의 모든 동작을 보증하지 않음).  
목적: MySql 접두어의 캐릭터·아이템 저장 구현과 불필요한 추상 Storage 계층을 NC의 책임·클래스명·호출 경로에 맞게 정리한다. 게임 규칙과 DB 안전성은 RKern 기준을 유지한다. 본 문서는 구현 지시서이며 생산 소스 수정 또는 테스트 완료 보고가 아니다.

## 1. 확인한 NC 실행 구조

- L2Server `CDB::SendSaveCharacterInfo(User*, forceSave, saveCharacterInfo)`: 비활성 사용자 강제 저장 여부 검사, GetSavingPos 및 결투 상태 고려, 기본 상태를 opcode 7로 User::SendDB에 전달. 인벤토리 SQL은 이 함수가 수행하지 않는다.
- CacheD `SaveCharacterPacket → CSocket::SaveCharacter`: 패킷 수치 검증 → `g_userDb.GetUser` → 인벤토리의 unsaved/late-saving 상태 확인 및 필요 시 `CWareHouse::SaveUnsavedItems/SaveLateSavingItems` → `CUser::SetChanged` → `CUser::Save` → 응답, 레벨/직업 변화 기록.
- CacheD `CUser::Save`: data write lock에서 `DBConn` 및 prepared `lin_SaveCharacter`(30개 파라미터) → 추가 외형 저장 → 성공한 경우 `SaveSlot`. SQL 복원본은 user_data와 변경 메타데이터를 갱신한다.
- CacheD `CUserDb` (대소문자 주의: CUserDB 아님): `GetUser`, `ReLoadFromDb`, `CreateUser`, `DeleteChar`, ID/이름/계정 관련 조회·등록·캐시 책임.
- `CDB::SaveCharacterSlotInfo`: 장비 슬롯별 ID로 접근하며 전체 인벤토리 탐색 방식으로 구현하지 않는다. `CDB::RequestLoadItems`와 CacheD `CWareHouse::LoadItems`가 아이템 로드 담당. `CItem::Save(bool force)`, `CItem::Load`, `CItem::Delete`는 개별 아이템의 영속성 책임.
- `CDB::SendSaveItemInfo`의 opcode 8은 이름과 달리 CacheD `SaveItemsPacket`에서 수량·아데나·가격 집계 및 로그/감사 위주로 처리한다. 일반 아이템 쓰기 및 거래 커밋을 이 경로로 대체하지 말 것.
- 사망·재시작/부활·스킬 습득·일부 AtomicJob·레이드 월드 이탈에서 캐릭터 저장 호출을 확인했다. NC 주기 저장 타이머의 정확한 owner/주기는 이번 조사에서 미확정. 임의의 새 타이머를 NC 방식이라 부르지 말 것.

## 2. RKern 최신 상태에서 실제 확인한 경로

```text
L1PcInstance.save()/saveIfReady()
  → CharacterTable.storeCharacter
  → CharacterStorage.storeCharacter
  → MySqlCharacterStorage.storeCharacter
  → new CharacterSnapshot(pc)
  → CacheD.saveCharacter
  → 기존 CUser.capture / owner admission / ready queue
  → CacheD worker → CUser.persist(snapshot) → snapshot.write() → JDBC
```

- MySqlCharacterStorage.java: load(28~183), create(186~), delete(302~373), 계정명 변경(377~389), karma receipt(390~), CharacterSnapshot(405~), write(524~), store(638~). 캐릭터 snapshot에 primitive 배열·문자열·Timestamp·세션 epoch·receipt revision·고향 정산 상태가 이미 있다. 동일 snapshot 비교 및 SQL 바인딩 순서를 보존할 것.
- CharacterTable.java: 실제 구현체가 MySqlCharacterStorage 하나로 초기화되며 이름 인덱스, 생성/삭제, 저장 facade, 로드 좌표 검증, online 상태, 인벤토리/장비 복원을 혼합한다. 단순 rename만 하면 책임 중복이 남는다.
- CacheD.java: 기존 4 worker, 50ms coalescing, version/savedVersion, owner lane, activeUsers/characters, session epoch, receipt revision, ownerApply, 삭제 차단, flush, quarantine, retry가 이미 구현되어 있다. 이 실행 구조를 대체하지 않는다.
- storage/cached/CUser.java: 이미 존재하며 CPendingState를 상속한다. latest/persisted 및 세션/계정/ID 보유, capture가 version 증가, persist는 현재 MySqlCharacterStorage.CharacterSnapshot.write()에 위임. NC식 저장 책임을 이 기존 클래스에 귀속할 핵심 지점이다.
- MySqlCharactersItemStorage.java: loadItems, ItemSnapshot, INSERT/UPDATE/DELETE, 거래·창고·편지 등 caller-owned connection 경로를 보유. 기존 storage/cached/CItem.java는 해당 SQL update에 위임하고 CWareHouse.java는 item owner 및 pending index를 관리한다.
- CharactersItemStorage.java: 현재 create()가 MySqlCharactersItemStorage 하나를 생성하는 singleton facade이며 다수 개별 update 추상 메서드를 가진다. 모든 호출부 대조 후 불필요한 위임층 제거.
- CS_EnterWorld.java: owner/account/special lane으로 로그인 조회 제출, 데이터 복원 및 epoch 등록, ownerApply 검사 후 월드 공개, 장비 복원 등 현행 로그인 순서 유지.
- L1PcInstance.java: 로그아웃 시 autosave lifecycle lock, quarantine 검사, 최종 save/saveInventory와 owner release, world teardown을 수행. periodic item save는 autosaveCandidates를 사용하지만 saveInventory()는 전체 인벤토리를 순회한다. dirty 기반 최적화는 최종 저장 coverage를 검증한 경우에만 적용한다.

## 3. 클래스 이름 및 최종 책임 (필수)

NC 실제 클래스명과 대소문자를 따른다. 기존 클래스가 있으면 재사용한다. 같은 역할의 래퍼를 하나 더 만들지 않는다.

| 현재 | 목표 클래스 | 책임 및 이관 |
|---|---|---|
| CharacterTable의 저장·로드 요청 facade + CharacterStorage | CDB | 게임 측 저장·로드·생성·삭제 요청. SendSaveCharacterInfo 등 검증된 이름 사용. CharacterStorage 단일 구현체 추상화는 전 호출 이관 후 제거 |
| CharacterTable의 ID/이름/계정 인덱스 + MySqlCharacterStorage의 조회·생성·삭제 | CUserDb | CacheD 측 사용자 조회, ID/이름 인덱스, CreateUser/DeleteChar/GetUser 및 DB 조회·복원. 실제 NC 표기 CUserDb |
| MySqlCharacterStorage.CharacterSnapshot, SQL write, 기본 상태 영속화 | 기존 CUser | 기존 pending owner와 통합. CUser의 Save/SetChanged 역할에 대응. immutable in-flight snapshot은 CUser 내부에 유지 가능 |
| MySqlCharactersItemStorage.ItemSnapshot 및 개별 INSERT/UPDATE/DELETE | 기존 CItem | NC CItem의 Load/Save/Delete 역할. dirty mask, 동일 객체 version, caller-owned SQL transaction 보존 |
| MySqlCharactersItemStorage.loadItems/owner별 로드 + CharactersItemStorage facade | 기존 CWareHouse + CDB | CWareHouse가 LoadItems 및 기존 아이템 owner/pending 관리. CDB는 요청 경계만 담당. 중복 facade 제거 |
| CacheD | 기존 CacheD 유지 | worker·queue·owner ordering·failure/retry·flush·transaction 조정. CUserDb/CUser/CItem과 책임 분리 |
| CTransaction, CAccount, CPendingState, CSkillAcquireStorage, CharacterStatReceipt 등 | 기존 이름 유지 | 해당 객체의 검증된 역할을 보존. 별도 근거 없는 전역 rename 금지 |

- CDB가 이미 다른 패키지에 있는지 전체 소스 탐색 후 기존 owner 재사용. CUserDb/CDB 패키지 위치는 기존 저장 패키지 기준으로 결정하되 NC 이름을 강제한다.
- CUserDb로 인덱스를 이관할 때 CacheD activeUsers/characters/activeAccounts의 참조를 복제하거나 두 번째 authoritative cache를 생성하지 않는다. 동일 맵·동일 락·동일 owner 생명주기 사용. CharacterTable의 offline 이름 인덱스 및 충돌/대소문자 정책도 유지한다.
- 캐릭터 생성·삭제·계정명 변경은 CUserDb가 DB 실행을 담당한다. 게임의 좌표 fallback, 장비 착용 효과, vitals 복원·refresh는 게임 측 복원 단계에 남긴다. CacheD CUser에 살아 있는 L1PcInstance를 장기 보관하지 않는다.
- DBConn은 NC의 SQL connection 역할로 참고하되 RKern의 DatabaseFactory, JDBC, CTransaction을 그대로 사용한다. 공통 JDBC pool 전역 rename이나 가짜 CacheD 소켓/직렬화 경로 도입 금지.
- NC 게임 측 User 및 CSharedCreatureData의 전역 rename은 본 저장부 범위가 아니다. 기존 L1PcInstance와 캐릭터 스탯 구조를 보존한다.
- MySql 접두어로 확인한 생산 파일은 MySqlCharacterStorage, MySqlCharactersItemStorage 두 개다. 원격 connector가 디렉터리 열거를 지원하지 않으므로 다른 MySql 구현의 유무를 단정하지 않는다. 착수 시 아래 명령으로 전체 목록과 관련 테스트/리플렉션/설정 호출을 확인하고, 추가 MySql* 파일도 실제 NC 대응 owner를 확인한 뒤 해당 저장 책임에 통합한다. 이름만 보고 추측하여 클래스 추가 금지.

```sh
git ls-files | grep -E '(^|/)(MySql[^/]*\.java|CharacterStorage\.java|CharactersItemStorage\.java|CharacterTable\.java|CDB\.java|CUserDb\.java)$'
git grep -nE 'MySqlCharacterStorage|MySqlCharactersItemStorage|CharacterStorage|CharactersItemStorage|CharacterTable'
git grep -nE 'saveIfReady\(|saveInventoryIfReady\(|storeNewCharacter\(|restoreCharacter\(|flushCharacter\(|registerLoadedCharacterSession\('
```

### 3.1. 게임 객체와 CacheD 동명 클래스 구분 (필수)

| NC 소속 및 클래스 | RKern 현재 대응 객체 |
|---|---|
| L2Server `CItem` (게임 내 아이템 객체) | `L1ItemInstance` |
| L2Server `User` (게임 내 캐릭터 객체) | `L1PcInstance` |
| CacheD `CItem` (아이템 영속성) | 기존 `storage.cached.CItem` |
| CacheD `CUser` (캐릭터 영속성) | 기존 `storage.cached.CUser` |
| CacheD `CWareHouse` (아이템 소유권·저장 관리) | 기존 `storage.cached.CWareHouse` |
| CacheD `CAccount` (계정 관리) | 기존 `storage.cached.CAccount` |

- NC는 게임 서버와 CacheD의 동일 명칭 객체를 별도 책임으로 운영한다. `L1ItemInstance`를 CacheD의 `CItem`에 합치거나 `L1PcInstance`를 CacheD의 `CUser`에 합치지 말 것.
- `MySqlCharactersItemStorage`의 저장 책임은 게임 객체가 아닌 기존 **CacheD CItem**에 통합한다. 캐릭터도 같은 원칙으로 기존 CacheD CUser를 재사용한다.
- 이미 존재하는 CItem/CUser/CWareHouse/CAccount를 재생성하거나 새 동명 클래스로 중복 구현하지 말 것. 게임 객체의 전역 명칭 변경은 이번 영속성 작업 범위가 아니다. 불변 snapshot으로만 게임 상태를 CacheD에 전달하고 추가 게임 객체를 복제하지 않는다.

## 4. NC 그대로 복사 금지 (필수 수정/보존 사항)

1. **성공 ACK 오류**: NC 복원본 CSocket::SaveCharacter는 user->Save()의 bool 결과를 무시한 뒤 success=1을 보낸다. RKern은 admission, SQL COMMIT, owner replay 완료를 구분한다. 실패/unknown outcome을 성공 처리하지 말 것. 기존 saveIfReady의 true는 수락/동일 상태 의미이지 SQL COMMIT 확인이 아니다. 호출 계약 명문화.
2. **분리 SQL의 부분 성공**: NC CUser::Save는 기본·외형·슬롯을 별도 실행한다. 거래/아이템/재화/영구 스탯 등 서로 원자적이어야 하는 L1 상태는 기존 receipt 및 caller-owned connection으로 묶는다. 모든 일반 저장을 억지로 대형 트랜잭션으로 통합하지 말 것.
3. **게임 스레드 DB 블로킹 금지**: NC 경로에 동기 SQL/쓰기 락이 있어도 기존 CIO owner 샤드 및 CacheD worker를 유지한다. PC state lock은 일관된 snapshot 획득까지만. JDBC/flush wait를 게임 owner 또는 CacheD monitor 안에서 수행하지 말 것. 현재 CResidenceSettlement lock과 lock order는 기존 의미를 검증하여 유지.
4. **중복 및 역전 방지**: 세션 epoch, receipt revision, ownerApply barrier, active/deleting/deleted owner, FIFO, version, savedVersion, 동일 snapshot skip, retry/backoff, release/quarantine 모두 보존. 신세션에 구세션 logout snapshot이 덮어쓰면 실패.
5. **아이템 처리**: NC 미저장 아이템 flush의 목적만 적용. 이미 RKern에 dirty index와 owner barrier가 있으므로 SaveUnsavedItems/SaveLateSavingItems 이름의 별도 queue/timer를 만들지 않는다. 기존 lane에서 의존 순서와 확정 receipt를 보장한다. 전량 순회/저장은 최종 영속성 보장이 확인된 후 줄인다. opcode 8 audit를 item write로 오해하지 말 것.
6. **L1 데이터 규칙**: 2D MapID, 좌표, 직업/스탯, 경험치, HP/MP, 죽은 캐릭터 저장 정책, PK/karma, 고향/세금 정산, hp_mp_growth, 낚시/출석 등 L1 데이터와 SQL column mapping을 그대로 보존. NC CP/Z/서브클래스/DB schema를 그대로 가져오지 않는다. NC 외형 파라미터 순서 등 L2 복원본의 특이한 ABI도 복사 금지.
7. **실패 전파**: 현재 updateAccountName은 SQLException을 기록만 하는 경로가 확인된다. 계정 변경 호출에 명시적인 실패 전파 및 owner/account barrier, commit 후 인덱스 변경을 적용한다. loadCharacter는 SQL 오류를 null로 돌려주는 경로가 있어 미존재와 DB 장애를 구분하는 방안을 적용한다. 로그인에서 partial PC를 공개하지 않는다.
8. **생성·삭제 및 이름 변경**: createCharacter(Connection, pc) 및 삭제 receipt, FOR UPDATE, 경매/pending credits 검사, InnoDB 확인, 삭제 unknown outcome 격리 유지. CharacterTable.renameCharacter의 직접 SQL은 캐릭터·이름의 저장 owner와 충돌 여부를 검사해 같은 순서 제어에 이관한다. DB commit 전 identity index 공개 금지. 삭제 후 stale write 및 재생성 금지.
9. **종료**: 최종 logout save/inventory/slot, owner release, world teardown의 현재 안전한 분리 유지. 저장 수락 실패와 deferred(false)를 성공 종료로 오인하지 않도록 확인하고, unknown commit 시 quarantine/복구를 보존. 기존 autosave stop 및 lifecycle lock을 통합 유지.
10. **메모리/성능**: 게임 PC/아이템의 두 번째 복사 인스턴스, 새 worker/queue/ThreadLocal, 직렬화 패킷, 람다/래퍼 남발 금지. current immutable snapshot은 in-flight version과 원자성에 필요하므로 무조건 제거하지 않는다. dirty revision 또는 allocation 감소는 동일부하 측정과 race 테스트 후 채택한다.

## 5. 구현 순서 (한 번의 최종 이관으로 완료)

A. 최신 HEAD 재확인 후 전수 호출 그래프 작성: 캐릭터 생성, 삭제, 이름/계정 변경, 로그인, 로그아웃, 주기 저장, 영구 스탯/karma receipt, 캐릭터 슬롯, 인벤토리, 거래·창고·우편·상점·낚시 등. SQL 직접 접근 경로와 테스트 참조 분류. 기존 저장 책임 이외의 게임 로직은 수정하지 않는다.

B. CUserDb/CDB 책임 경계 확정: CDB가 게임 요청 진입점, CUserDb가 조회/identity/create/delete 및 cache registry, 기존 CUser가 snapshot/state/write 담당. 기존 인덱스와 동기화 정책을 옮기되 중복 소유 금지. CDB.SendSaveCharacterInfo로 기존 save/force save 호출을 일원화하되 현행 skip/retry/force 조건 의미 보존.

C. 캐릭터 저장 SQL 및 snapshot을 기존 CUser에 통합하고, 생성/조회/삭제/계정명 변경을 CUserDb에 이전. CharacterStorage.LoginVitals 타입은 실제 사용 경계에 옮기며 로그인 HP/MP overflow 복원 보존. 모든 SQL bind field 및 null/default 비교.

D. 아이템 snapshot 및 SQL을 기존 CItem, 소유별 LoadItems/index를 기존 CWareHouse에 통합. 거래·창고·편지·낚시 등 caller-owned Connection 경로를 그대로 이관. CDB의 RequestLoadItems 등 원본 명칭에 맞춤. CItem/CWareHouse 외의 단일 구현 wrapper 및 item update alias 제거는 호출부/테스트 확인 후에만 수행.

E. CharacterTable의 잔여 이름 조회/좌표·장비 복원 책임을 정확한 owner로 이관. MySqlCharacterStorage, MySqlCharactersItemStorage, CharacterStorage, CharactersItemStorage 및 중복 CharacterTable facade에 남는 생산 참조가 없을 때 제거. 필요했던 게임 규칙/인덱스/메서드를 삭제하는 것은 금지. 호환용 클래스·죽은 import·중복 singleton을 남기지 말 것.

F. 생성/삭제/로그인/이름 변경/GM/직업변경/재접속/스케줄러/CacheD 종료 등 모든 호출부를 새 이름으로 수정. SQL schema는 검증 없이 변경하지 않는다. production compile 및 기존 regression test 갱신. 결과물에 변경/삭제/추가 파일, 소스 기준 SHA, 테스트 결과와 미검증 사항을 명시한다.

## 6. 필수 검증 및 통과 기준

- JDK21 전체 production 의존성 타입 컴파일, 모든 관련 테스트 컴파일 및 실행. 구문 검사만으로 완료 처리 금지. 옛 이름 참조 0건(문서/과거 이력 제외), 새로운 동종 singleton/worker/queue 0개.
- 전체 캐릭터 필드 create → load → save → reload 비교. 경험치/영구 스탯/HP·MP growth/karma/좌표/정산/시간/online 상태 포함. 변경 없는 autosave JDBC write 0건 유지.
- 2개 세션 epoch 교체, 이전 logout/timer 늦은 콜백, owner replay 동안 save deferral, stale revision, 동일 데이터 coalescing, FIFO, 이름 변경/삭제 경쟁, rollback 및 lost ACK, DB 재연결/재시작, quarantine 유지 및 복구.
- create 실패 시 이름 등록/초기 아이템 반영 없음, delete 실패/unknown 시 후속 저장 차단, 경매·미수령 credit 보존, 계정명 변경 실패 전달. 로그인 장애 시 월드/아이템 중복 공개 없음.
- 아이템 생성/수량·장비/강화·거래/창고/개인상점/우편/낚시 지급, receipt 중복 요청, dirty mask 동시 변경, owner 변경/재접속/강제 종료 검증. 장비 슬롯과 기존 아이템 dirty index 및 최종 logout save 보존.
- 실제 MySQL(InnoDB) 환경에서 commit/rollback/ACK loss/재시작 테스트. 기존 CacheD worker/queue 상한 및 CIO 비차단 검증. 1,000/5,000 캐릭터 autosave 부하에서 SQL 실행 횟수, bytes allocated/save, CPU, p95/p99, pending queue·retry·flush 지연 측정; 회귀 허용 기준은 기존 기준선과 비교하여 제시한다. 측정하지 않은 성능 향상을 주장하지 않는다.

## 7. 근거 소스 (고정 커밋)

NC:
- [L2Server DB.cpp: SendSaveCharacterInfo / SaveCharacterSlotInfo / SendSaveItemInfo](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L515)
- [CacheD CacheSocket.cpp: SaveCharacter 및 SaveItemsPacket](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/CacheSocket.cpp#L4135)
- [CacheD User.cpp: CUser::Save 및 SaveSlot](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/User.cpp#L1585)
- [CacheD UserDb.h: 정확한 CUserDb 클래스명](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/UserDb.h)
- [CacheD UserDb.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/UserDb.cpp#L938)
- [CacheD Item.cpp: CItem::Save](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/Item.cpp#L1146)
- [CacheD WareHouse.cpp: LoadItems / SaveUnsavedItems](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/src/WareHouse.cpp#L9583)
- [NC 복원 SQL lin_savecharacter](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/CacheD/sql/023_world_create_init_items.sql#L72)

RKern:
- [storage/mysql/MySqlCharacterStorage.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/mysql/MySqlCharacterStorage.java)
- [storage/mysql/MySqlCharactersItemStorage.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/mysql/MySqlCharactersItemStorage.java)
- [storage/CharacterStorage.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/CharacterStorage.java)
- [storage/CharactersItemStorage.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/CharactersItemStorage.java)
- [datatables/CharacterTable.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/datatables/CharacterTable.java)
- [storage/CacheD.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/CacheD.java)
- [storage/cached/CUser.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/cached/CUser.java)
- [storage/cached/CItem.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/cached/CItem.java)
- [storage/cached/CWareHouse.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/storage/cached/CWareHouse.java)
- [model/Instance/L1PcInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java)
- [model/network/core/cs/packet/CS_EnterWorld.java](https://github.com/choeyeonggeol16-sketch/1234/blob/765724707590d2d1b4ca3029a2b088e82f388e46/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_EnterWorld.java)

**완료 정의:** NC 이름과 책임을 실제 실행 경로에 적용하고, MySql/Storage 중복 계층을 제거하며, RKern의 기존 트랜잭션·세션·CIO 안전성을 유지하는 것. 클래스명만 바꾸거나 새 DB worker를 추가하는 방식은 불합격.

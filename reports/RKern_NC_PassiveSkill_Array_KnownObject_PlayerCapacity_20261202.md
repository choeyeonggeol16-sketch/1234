# RKern / NC 패시브 스킬 및 KnownObject 플레이어 배열 메모리 개선 보고서

- 작성일: 2026-12-02 KST
- RKern 확인 기준: b71fbe106ca1f92ca7a914cde50af0312578a993
- NC 비교 기준: luannbr/Open_LU4_L2OFF@abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스).
- 범위: 1) 패시브 스킬 HashMap 배열화, 2) KnownObject 플레이어 배열 용량 회수. 두 항목 모두 실제 구현 및 검증 대상으로 지정한다. 현재 문서는 설계와 검증 지시서이며 production 변경은 없다.

## 1. 패시브 스킬 HashMap 제거

### 현재 코드와 NC 대조

- [L1PcInstance.java 5961~5989](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L5961-L5989)
  - m_passives: HashMap<Integer, PassiveInfo>, 최초 addPassive에서 생성.
  - addPassive: passiveId 키로 put. 같은 ID 등록 시 기존 정의 교체.
  - getPassive/isPassive: boxed Integer 키의 해시 조회.
  - getPassives: 등록된 맵이 없으면 null, 있으면 매번 new ArrayList<>(values()) 생성.
  - clearAcquiredPassives: 필드를 null로 초기화.
- [PassiveInfo.java](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/character/skill/passive/PassiveInfo.java): 정의 객체는 spellBookId, passiveId, passiveName, classType, useMinLevel을 보관한다. setter가 존재하므로 실제 DB 로드 이후 불변 사용 여부는 추가 확인해야 한다.
- [NC Creature.h 2574~2580](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L2574-L2580): std::vector<const CSkillInfo*> m_PassiveSkills; 활성 스킬 및 토글 등은 별도 구조로 관리한다.
- [NC UserSkill.cpp 1342 부근](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSkill.cpp#L1335-L1355): 공통 스킬 정의 포인터의 vector 순회.
- [NC UserSkill.cpp 2136 부근](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSkill.cpp#L2128-L2150): 변신 패시브와 현재 패시브 비교.

NC의 확인된 원칙은 패시브 정의 참조의 연속 저장이다. Java에서 ID 정렬/이진 검색을 사용한다면 이는 RKern 적응이며 NC가 동일한 검색 알고리즘을 쓴다는 뜻은 아니다.

### 개선 지시

1. L1PcInstance의 m_passives HashMap을 공통 PassiveInfo 참조 배열로 대체한다. NC 명칭에 맞춰 필드는 m_PassiveSkills로 하는 것을 우선한다. 패시브가 없는 PC는 null 또는 공통 빈 배열을 사용한다. 새 컨테이너/노드/래퍼 객체를 만들지 않는다.
2. addPassive는 같은 passiveId에 대해 기존 put 교체 semantics 유지. 보통 적은 패시브 개수에서는 배열 선형 검색을 후보로, 개수가 많은 경우 ID 정렬 배열 이진 검색을 별도 후보로 실측한다. 정렬 도입 전 기존 순회 순서에 의존하는 패시브 적용·패킷·중복 효과가 있는지 확인한다.
3. 배열 변경은 기존 캐릭터 소유 실행 흐름에서 처리하고, 다른 스레드가 읽을 수 있다면 완전히 구성한 배열을 volatile 참조로 게시하는 snapshot 방식을 검토한다. concurrent writer가 실제 존재한다면 기존 소유권/동기화로 직렬화하거나 필요한 경우에만 CAS를 사용한다. 단순 volatile read-modify-write로 등록을 유실시키지 않는다. 새 락/큐/스레드 도입 금지.
4. getPassive(int)와 isPassive(int)는 기존 null/boolean 결과 유지. 읽기마다 배열 복제, boxing, iterator, lambda, 임시 컬렉션을 만들지 않는다.
5. getPassives() 전체 호출부를 찾아 안전한 읽기 전용 순회로 바꾼다. 내부 snapshot 배열을 외부에서 수정하거나 저장하지 못하도록 계약을 정한다. Java 배열 자체가 불변인 것은 아니므로 외부 공개 여부를 검토하고, 필요한 경우 기존 클래스 내 읽기 전용 인덱스 접근 또는 기존 소비 경로에 직접 순회를 배치한다. 외부 수정 가능한 복사본이 필요한 호출은 기존 복사 동작을 유지한다. null과 empty의 차이도 보존한다.
6. 로그인 복원, 스킬 습득, 클래스 변경, 재접속, DB reload, 변신, 패시브 초기화에서 현재 정의를 어떻게 설치하는지 모두 확인한다. 기존 PassiveInfo를 공유한다면 로드 이후 수정되지 않는지 확인하며 리로드 시 갱신 semantics를 보존한다. DB schema, 저장 방식, 스킬 효과 및 CacheD 트랜잭션은 변경하지 않는다.
7. 대량 로드가 반복 add를 호출하면 복사 증가로 초기화 비용이 커질 수 있다. 기존 복원 경로에서 일괄 배열 작성 후 한번 게시할 수 있는 경우에 한해 적용한다. 별도 클래스 추가는 필요하지 않다.

### 예상 효과 및 채택 기준

- HashMap 본체, table, 엔트리 노드, 캐시 범위 밖 Integer 키 할당 감소.
- getPassives의 불필요한 ArrayList 및 배열 복제 제거.
- 예상 메모리 절감량은 현재 패시브 보유 분포와 실제 JVM 객체 크기에 따라 다르며 미측정이다. 패시브 조회가 전투 hot path에 있다면 성능 영향도 검증한다.
- 패시브 0/1/다수, 동일 ID 교체, 누락 ID, 클래스 변경, 스킬 초기화, 로그인 재로드, 동시 읽기/쓰기 가능 경로, 효과 적용 순서와 패킷 결과를 비교한다.
- 구버전 대비 실제 클래스 컴파일/회귀 및 동일 조건 5회 이상 측정(실제 개수 분포 + 1/4/8/16/32/64개): 존재/부재 조회, 순회, 등록/일괄 복원, CPU/op, allocation/op, retained heap. 배열화가 조회를 크게 악화시키면 구현을 조정한다.

## 2. KnownObject 플레이어 전용 배열 회수

### 현재 코드와 NC 대조

- [CKnownObjectContainer.java](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/CKnownObjectContainer.java)
  - 15~27행: hashes, table, playerPositions, players, snapshot 및 count 관리.
  - 122~174행: table/hashes 최초 할당, 최초 PC 등록 시 players(4) 및 playerPositions(table.length) 할당, 부족하면 players 두 배 성장.
  - 175~193행: 전체 해시 resize 시 역인덱스도 재배치.
  - 194~242행: PC 제거 시 players 마지막 항목과 swap, 마지막 참조 null 처리, playerPositions 업데이트 및 open addressing cluster 재삽입. 전체 count==0일 때 모든 배열 해제. 전체 table은 count 기준으로 축소하지만 players의 독립적인 shrink/해제는 없다.
  - 243~285행: clear/close, 객체 및 플레이어 snapshot 관리. 40~108행: thread-local scratch는 LIFO 대여/반환, 참조 제거 및 큰 목록 보유 제한이 이미 있다.
- [L1Character.java 1210~1254](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/L1Character.java#L1210-L1254): known-object 접근, 대여/반환, add/remove/clear.
- [L1PcInstance.java 6858~6938](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L6858-L6938): InSight/OutOfSight, 이동 후 시야 reconcile.
- [NC Creature.h 2532~2536](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L2532-L2536): m_NeighborCreatureSet 및 m_NeighborItemSet(std::set<int>), neighbor reset 상태.

NC는 이웃 종류별 ID 집합을 관리한다. 현재 RKern의 primitive/참조 평탄 배열이 이미 좋은 구조이므로 std::set 노드 기반 구조로 되돌리지 않는다. 아래 shrink 정책은 RKern에서 발견한 용량 잔류 문제에 대한 자체 최적화다.

### 실제 문제

혼잡 지역에서 플레이어 배열이 크게 증가한 뒤 몬스터/아이템만 있는 지역으로 이동하면 전체 KnownObject count는 0이 아닐 수 있다. 이때 playerCount가 0이어도 players 배열과 playerPositions가 남는다. 플레이어 수가 줄어도 players의 backing capacity는 축소하지 않는다.

기존 remove는 제거한 플레이어 참조를 null 처리하고 snapshot도 무효화한다. 확인한 문제는 빈 배열 용량의 retained heap이며 이 코드가 로그아웃 PC 참조를 계속 유지하는 메모리 누수라고 단정하지 않는다.

### 개선 지시

1. 기존 synchronized remove, clear, add와 table identity hash semantics를 유지한다. 새로운 락/스레드/큐/객체 컨테이너를 추가하지 않는다.
2. 마지막 PC가 제거되고 비PC 객체가 남아 있을 때 playerCount==0이면 players 및 playerPositions를 null로 반환하는 후보 A를 검증한다. 역인덱스를 필요로 하는 기존 PC swap 및 probe cluster 재삽입이 끝난 안전한 시점에 처리한다. playerSnapshot을 공통 NO_PLAYERS로 유지하고 기존 dirty 처리와 일치시킨다.
3. 다음 PC 등록 시 기존 add 경로에서 players 및 playerPositions를 재생성할 수 있어야 한다. 이미 남아 있는 비PC 해시 슬롯은 그대로 유지하고 신규 PC 슬롯의 역인덱스만 올바르게 등록한다.
4. 후보 B로 players만 독립 축소한다. 예시: capacity > 16이고 playerCount <= capacity/4일 때, 최소 4 및 playerCount 이상의 충분한 여유를 둔 크기로 축소. 정확한 기준은 왕복 이동 부하에서 실측 후 결정한다. playerPositions는 table 슬롯과 1:1 대응이므로 playerCount 크기로 축소하면 안 된다. PC 수가 양수일 때에는 기존 table resize의 재배치 규칙 유지.
5. 플레이어 0↔1 전환이 빈번한 AOI에서 즉시 반환 정책의 재할당이 커지면 A의 조건을 조정한다. 예: 매우 작은 배열은 재사용하고 큰 배열만 회수하는 threshold/hysteresis. 단순 용량 절감 때문에 이동 hot path를 악화시키지 않는다. 후보 A/B 및 조합을 독립 비교하여 가장 효과적인 경로만 기본값으로 적용한다.
6. 기존 객체 동일성 기준, world ID 재사용, stale object removal, players swap 순서, snapshots의 안정성, nested scratch LIFO, close 후 add 방지, 로그아웃·텔레포트·투명·맵 이동 semantics를 유지한다. scratch 대여자가 복사해 둔 목록을 새 배열 회수로 훼손하지 않는다.
7. 이번 변경은 CKnownObjectContainer 내부 배열 관리에 한정한다. CWorld/LocalWorldMap/AOI 실행 정책, 브로드캐스트·패킷·네트워크의 공통 코드, NPC AI를 변경하지 않는다.

### 예상 효과

압축 참조 4바이트 JVM 가정에서 players capacity 1024, table capacity 2048, playerCount 0이면 두 배열 payload는 4096+8192=12288 bytes(12 KiB). 5000개 PC 컨테이너가 모두 같은 상태라면 이론상 약 58.6 MiB의 배열 payload 회수 가능하다. 실제 컨테이너 용량 분포, compressed oops, 배열 헤더/정렬은 아직 측정하지 않았으며 이 예시는 최대 동시접속에서의 보장치가 아니다.

### 필수 검증

- 객체/PC 혼합 등록 제거, 마지막 PC 제거 후 비PC 객체 검색, 다시 PC 등록, 같은 해시 probe cluster에서 중간 슬롯 제거/재삽입, swap 마지막과 중간, table grow/shrink, players grow/shrink, 0/1 경계.
- 기존 snapshot 및 view iterator가 배열 교체 전후 안전하게 작동하는지, nested borrow/release 및 예외 처리, clear/close, 동일 ID의 다른 객체를 구별하는지 검사.
- 동시 add/remove/contains 및 snapshot 반복 테스트. 기존 monitor 밖에서 실행되는 콜백 순서를 그대로 보존하고 참조 누락/잘못된 역인덱스를 검출한다.
- 동일 seed로 원본과 개선판의 known object/known player membership, 크기, snapshot 결과, 시야 패킷 이벤트를 대조한다. 순서 의존 호출부 존재 여부 확인.
- 혼잡 마을→사냥터(비PC known 유지), 0↔1 반복, 5천 PC 혼합 분포, 텔레포트·로그아웃·투명 전환 실전 시험. 원본/A/B/조합 동일 조건 최소 5회 측정: retained heap(JOL/JFR 또는 heap dump), 배열 allocation rate, add/remove/contains/borrow CPU/op 및 p99, 이동·시야 갱신 비용. 실제 게임에서 회귀가 없어야 채택한다.

## 3. 실행 원칙 및 상태

- 1번을 먼저 구현·검증하고 2번을 독립 검증한 뒤 통합한다. 실제 최신 작업 소스가 b71fbe1보다 앞서 있다면 최신 파일을 재확인하여 동일한 문제가 있는 부분만 수정한다.
- 코드의 이름은 확인된 NC 역할에 맞추되, 2번 기존 CKnownObjectContainer 이름은 유지한다. NC 구조가 아닌 자체 최적화를 NC 원본 동작으로 표현하지 않는다.
- 별도 JVM 옵션을 사용자가 설정할 필요 없이 실측에서 안전하고 유효한 구성을 기본 경로로 제공한다.
- GitHub 기본 브랜치에서의 패시브 호출부 검색은 결과가 없었으므로 전체 최신 작업 브랜치 호출부 전수 조사 및 실제 load/reload 경로 확인이 구현 단계의 필수 선행 조건이다.
- 이 보고서 작성 시점에는 production 소스를 수정하지 않았다. 전체 타입 컴파일, 게임 실전 테스트, 메모리·CPU 실측 및 성능 검증은 아직 진행하지 않았다.

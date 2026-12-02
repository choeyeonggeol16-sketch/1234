# RKern / NC 혈맹 접속 상태 및 지역 회복 처리 최적화

- 작성일: 2026-12-02 KST
- RKern 소스 확인 기준: b71fbe106ca1f92ca7a914cde50af0312578a993
- NC 비교 기준: luannbr/Open_LU4_L2OFF@abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 목적: NC 역할 분리 및 명칭을 적용하면서 상주 메모리, 임시 객체 할당, 반복 월드 조회 및 CPU 비용을 최소화한다.
- 범위: 혈맹 접속 인원/버프 판단, 지역 HP·MP 회복 보너스. 기존 CIO heartbeat, 게임 밸런스, CacheD 및 다른 시스템의 실행 순서는 유지한다.

## 1. CPledge: 접속 인원 반복 검색 제거

### 실제 대조 근거

- [RKern CRegenController.java 111~140](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L111-L140): 666ms heartbeat 기반; HP 회복 만료마다 regenHp 및 clanbuff 실행.
- [CRegenController.java 446~469](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L446-L469): clan.hasAtLeastOnlineMembers(Config.CLAN_COUNT) 및 버프/아이콘 상태 전환.
- [L1Clan.java 547~595](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/L1Clan.java#L547-L595): 회원 snapshot 순회, FindOnlineMember에서 월드 object ID 및 이름 registry 조회, 혈맹 ID·onlineStatus·logout 검증. 임계값에 도달하면 조기 종료하지만 같은 혈맹의 여러 PC가 동일한 순회를 반복한다.
- [L1Clan.java 165~352](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/L1Clan.java#L165-L352): 기존 CPledgeMemberList, primitive 회원 ID 인덱스, 구조 변경 시 snapshot 발행, UpdateMemberSession, 회원 제거 및 기존 roster→member 락 순서. 새로운 혈맹 컨테이너를 추가할 이유가 없다.
- [NC Pledge.cpp 4045~4068](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Pledge.cpp#L4045-L4068): CPledge::DeleteMember가 기존 온라인 ID/index 등록을 제거하고 m_nOnlineMemberCount 감소.
- [NC Pledge.cpp 4159~4165](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Pledge.cpp#L4159-L4165): CPledge::Online → memberList->Online 및 서비스 통지.
- [NC Pledge.cpp 4207~4248](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Pledge.cpp#L4207-L4248): CPledge::AddMember에서 중복 ID 방지, 온라인 슬롯의 ID/index 기록 및 m_nOnlineMemberCount 증가.
- [NC Pledge.cpp 4606~4622](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Pledge.cpp#L4606-L4622): Offline 및 온라인 회원수 통지 함수. NC의 L2 혈맹 규칙을 L1 버프 규칙으로 치환하지 않는다.

### 명칭 및 구조

- 기존 L1Clan을 실제 대응 역할에 맞춰 CPledge로 이름 변경한다. 최신본에 CPledge가 이미 있다면 해당 구현을 재사용하고 중복 클래스를 만들지 않는다.
- 기존 내부 CPledgeMemberList를 유지한다. 회원 상태 및 접속 인원 변경의 단일 책임을 맡긴다.
- m_nOnlineMemberCount: 혈맹마다 primitive int 1개를 canonical 상태에 맞게 유지하고, 기존 monitor 안에서 갱신한다. 다른 CIO owner에서 읽어야 하는 경우 volatile int로 게시한다. AtomicInteger 객체를 혈맹마다 추가하지 않는다.
- GetOnlineMemberCount(), HasAtLeastOnlineMembers(int): 확정된 카운터로 O(1) 조회. 버프 판단에 회원 배열 복사, iterator, Stream, 박싱, 반복 CWorld 조회를 사용하지 않는다.
- Online/Offline에 대응하는 기존 세션 등록/제거 경로의 이름과 호출부는 NC 역할과 정합되게 정리한다. L1Clan 호환 클래스나 이중 카운터를 남겨서 동일 정보를 중복 관리하지 않는다. Java 참조, import, 클래스 리터럴, updater, 생성자, 패킷 호출, 저장 계층, 테스트 및 reflection 문자열까지 전수 확인한다. DB 테이블/열 이름은 변경하지 않는다.

### 카운터 정합성 및 갱신 시점

1. 현재 FindOnlineMember는 단순 member.online 플래그보다 엄격하다. 월드 객체·이름 registry 일치, 실제 세션, 혈맹 ID, onlineStatus, logoutStarted 여부를 확인한다. 기존 online 플래그를 곧바로 합산하거나 믿으면 안 된다.
2. 로그인 월드 등록 확정, logoutStarted 시작(기존 FindOnlineMember가 false가 되는 시점), 실제 제거, 재로그인 세션 교체, 혈맹 가입/탈퇴/추방/해산, 오프라인 상점, 실패/rollback, 관리 명령 등 모든 기존 상태 전이를 먼저 추적한다. 캐릭터 DB ID만 같다고 이전/신규 접속을 동일 세션으로 취급하지 않는다.
3. 기존 CPledgeMemberList writer 구간에서 온라인 유효 상태의 전후 차이를 기준으로 한 번만 +1/-1한다. 온라인→온라인 세션 교체는 0, 중복 login/logout은 0, 오래된 세션의 뒤늦은 logout이 신규 세션을 빼지 않게 한다. 이미 있는 세션 identity/stamp와 roster lock을 이용하고 새 회원별 wrapper나 별도 map을 추가하지 않는다. refreshOnlineMember, AddDbMember, RemoveDbMember, UpdateMemberSession 등 우회 갱신 경로도 통합한다.
4. 기존 FindOnlineMember의 정확한 의미와 동일한 카운트가 보장되는 것을 전수 검사하기 전에는 기존 안전 조회를 제거하지 않는다. 검증용 full scan은 시험/명시적 진단에서만 사용한다. 불일치가 생긴 상태에서 계속 잘못된 버프를 적용하지 않는다.
5. 초기 채택 경로는 기존 HP 주기에서 clanbuff 호출 타이밍을 유지하고 혈맹 카운터만 읽도록 바꾼다. 이러면 기존 L1 버프 적용 시점, 사망/로그아웃 처리, 패킷 순서를 바꾸지 않고 반복 회원 검색을 없앨 수 있다. 혈맹 접속 수가 바뀔 때 버프를 즉시 일괄 적용하는 방식은 기존 owner admission 및 시간 의미를 확인하고 별도로 검증한다. 다른 CIO owner의 PC에 직접 스킬 상태를 쓰거나 전원에 신규 Runnable을 생성하지 않는다.
6. Config.CLAN_COUNT <= 0, clan null, clan 해산, 무혈맹, 버프 플래그 및 스킬 상태 불일치 등 기존 경계 동작을 보존한다. 기존 오류를 발견해도 이 범위 밖 수정은 별도 보고한다.

### 검증 및 효과

- 기존 버프 임계값 및 FindOnlineMember 결과와 새 카운터의 모든 상태 전이 비교. 0/1/임계값 직전·직후, 같은 혈맹 동시 접속/로그아웃, 세션 교체, 가입·추방·해산 경쟁, 오프라인 상점, 로그인 실패, 월드 registry 교체, 재접속.
- 전체 Java 21 타입 컴파일 및 변경된 CPledge 클래스 참조 검사. L1Clan 중복 구현과 미갱신 import 0건. DB/캐시 저장 규칙 및 혈맹 기능 회귀.
- 5000 PC가 모두 유효한 혈맹 상태이고 idle HP 주기 3.330초라는 가정이면 약 1500회의 버프 판단/초가 발생한다. 기존에 각 판단이 회원 목록을 확인하므로 O(확인 회원 수) 비용이 있으며 O(1) 카운터 조회로 줄일 수 있다. 실제 혈맹 분포, 조기 종료율, CPU 절감은 실측해야 한다.
- 동일 환경 최소 5회 반복 비교: CPU/op, registry 조회 횟수, allocation/op, p99, online transition 처리량, 카운트 정합성. 카운터 동기화 때문에 이동/전투/접속 경로가 회귀하면 채택하지 않는다.

## 2. CArea / CCreatureAreaMod: 지역 회복 보너스와 조회 비용 개선

### 실제 대조 근거

- [RKern CRegenController.java 219~342](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L219-L342): HP/MP 회복마다 아지트·여관·회복 지역 확인, MP 기란 주변 특정 사각형/맵 800 보너스, HP 라이프스트림 검사 및 수중/특수 지역 피해. 스킬·스탯·장비·무게·음식은 동적 상태다.
- [CRegenController.java 422~502](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L422-L502): 수중 판정에는 스킬/장비 예외 존재. 라이프스트림은 pc.getKnownObjects()에서 NPC ID 81169 효과 객체 및 tile-line distance < 4를 검사한다. isInn은 20개 map ID 비교.
- [L1HouseLocation.java 65~153](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/world/residence/L1HouseLocation.java#L65-L153): 아지트 판정은 이미 공통 primitive 평탄 타일 인덱스로 O(1), 캐시 reload 가능. isRegenLoc은 맵/좌표 및 캐릭터 직업에 의존한다. 전체 타일 인덱스를 새로 복제하지 않는다.
- [NC Creature.h 1337~1378](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L1337-L1378): CCreatureAreaMod는 지역별 상태 플래그와 m_dHpRegenAreaBonus, m_dMpRegenAreaBonus를 보관한다.
- [NC Creature.h 2501 부근](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L2497-L2506): CCreature 안에 CCreatureAreaMod m_AreaMod가 값으로 포함되어 있다. 별도 heap 객체 포인터를 개체마다 할당하는 구조가 아니다.
- [NC Area.cpp 327~371](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Area.cpp#L327-L371): CArea::SetOnOff, geo field 갱신 및 영역 내 사용자 통지, TimerExpired.
- [NC Area.cpp 373~440](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Area.cpp#L373-L440): CArea::Process(CCreature*)에서 대상 종류 판정 후 AREAT_MOTHER_TREE의 회복 보너스를 m_AreaMod에 기록한다.

확인한 NC 구조는 지역 판정 역할과 creature 상태의 분리다. NC의 전체 Process 호출 타이밍, 영역 이탈 시 reset 경로는 이번에 전수 복원하지 않았다. 이동 때 갱신 또는 좌표/세대 변경 시 lazy 계산은 L1에 맞춘 후보이며 NC 원본의 확인되지 않은 실행 정책으로 표현하지 않는다.

### 명칭 및 메모리 설계

- CArea: 지역 판정 및 공통 정의의 역할을 담당하는 이름. 기존 RKern CArea/지역 관리자가 있다면 재사용한다. L1HouseLocation의 이미 최적화된 아지트 조회를 그대로 활용하고 해당 클래스의 아지트·텔레포트 기능을 무관하게 개편하지 않는다.
- CCreatureAreaMod: NC 지역 상태 역할 명칭을 채택한다. Java에서 PC마다 new CCreatureAreaMod() 객체를 만들면 NC의 inline value 구조보다 비용이 증가한다. 필요하다면 CCreatureAreaMod를 static 계산 유틸리티/공통 로직으로 구성하고 기존 CRegenController 또는 PC의 primitive 필드에 실제 상태를 보관한다. 기존 CArea와 CCreatureAreaMod가 있다면 그 구현에 흡수하고 동명의 중복 클래스를 추가하지 않는다.
- 회복 보너스는 L1 정수 수치이므로 m_nHpRegenAreaBonus / m_nMpRegenAreaBonus 또는 하나의 packed long을 사용한다. 별도 boxed 값, Map, 배열, 임시 Point/Location, per-PC AreaMod wrapper, 신규 NPC 공통 필드를 추가하지 않는다.
- CRegenController는 이미 CIO owner heartbeat 전용이므로 기존 클래스와 실행 경로를 유지하고 지역 분류·보너스 계산 책임만 분리한다. OnRegenTimer 등 NC에서 확인된 명칭은 실제 역할에 맞는 경우에만 적용하며 불필요한 위임 wrapper를 만들지 않는다.

### 구현 지시

1. 먼저 기존 순수 지역 조건을 정확히 분리한다. 아지트 HP +5 / MP +3, 여관 +5/+5, 회복 위치 +5/+3, MP 지정 지역 +20 등 기존 합산 조건을 그대로 보존한다. 혈맹 소유권이나 엄마나무 직업 조건을 임의 변경하지 않는다.
2. 후보 A: 기존 회복 tick 시점에 공통 지역 분류를 한 번 계산하여 동일 tick 내 중복 좌표/맵/house 조회를 줄인다. 가능한 범위에서 HP·MP 각각의 정확한 계산 순서를 유지한다. 단순 지역은 이미 O(1)이므로 A를 먼저 기준으로 비교한다.
3. 후보 B: 기존 이동 완료/텔레포트/월드 입장/직업 변경/맵 및 지역 reload의 확정 지점에서 지역 상태를 갱신하고 회복 시 primitive 보너스를 읽는다. 모든 타일 이동마다 같은 지역 계산을 무조건 실행하면 회복 tick보다 훨씬 빈번하므로 비용이 증가할 수 있다. 후보 C: 기존 위치의 정확한 좌표·map identity·지역 설정 generation·직업이 변경된 경우에만 다음 회복 tick에서 갱신하는 lazy 캐시. A/B/C 모두 비교하여 실제 CPU 비용이 가장 낮고 동작이 정확한 방식만 채택한다.
4. 현재 CRegenController.safeLocKey는 int에서 map << 24 및 12-bit x/y를 사용한다. 전체 16-bit map ID 및 좌표를 표현하는 충돌 없는 일반 키로 간주하면 안 된다. 신규 지역 캐시는 기존 terrain identity/generation과 실제 좌표를 확인하거나 검증된 충분한 폭의 키를 사용한다. 기존 이동 interval 판단의 정책은 본 작업에서 임의 변경하지 않는다.
5. isRegenLoc의 직업 조건, L1HouseLocation.rebuildCaches, 인스턴스 ID 재사용, 동일 좌표의 다른 맵, 지역 ON/OFF를 갱신 조건에 넣는다. 스폰/복귀/로그아웃/부활 및 월드 진입 초기화, 효과 해제/맵 이동의 owner 순서를 보존한다.
6. 수중은 정적 맵 속성만 분류 가능하다. 수중 호흡 스킬, 장비 22207, 현재 HP, 환경 피해 처리, 특수 맵의 HP 차감 및 GM 예외는 기존 tick에서 정확히 판단한다. 음식·무게·순위·스탯·버프·난수·인형/용갑옷 회복도 고정 지역 캐시로 옮기지 않는다. 보너스의 원래 합산/차감 및 정수 반올림 순서를 유지한다.
7. 라이프스트림은 동적 생성·소멸·이동·시야 상태에 의존한다. 일단 기존 KnownObject membership과 거리 의미를 유지하면서 borrowKnownObjects/releaseKnownObjects를 활용하는 무할당 후보 또는 기존 객체 종류별 공간 인덱스의 동일 판정 후보를 실측한다. 인덱스 조회가 기존 시야 제약을 우회하지 않게 한다. 시야 내 라이프스트림의 생성·소멸/이동/범위 경계 및 stale object 처리를 확인하기 전에는 영구 지역 캐시로 넣지 않는다. 반복 snapshot 복사와 iterator 제거가 실제 유효한지 측정한다.
8. 지역 상태 변경이나 버프 적용에 신규 worker, thread, timer, queue, per-move Runnable, per-character map을 만들지 않는다. 기존 CIO/월드 위치 변경 흐름과 소유 실행 규칙을 이용한다.

### 필수 검증

- 원본과 개선판의 HP/MP 및 패킷 결과 동일: 모든 회복 지역 경계, 중첩 조건, 여관/아지트/엄마나무/맵 800, 직업 변경, 인스턴스 맵 및 동일 ID 재사용, 좌표 이동/텔레포트/재접속, reload, 지역 ON/OFF.
- 수중/수중 호흡 장비와 스킬, 배고픔/무게/버서커, HP·MP 최대치, 사망 및 GM 예외, 맵 410·2000·2001 피해, 라이프스트림의 거리 3/4 경계와 생성·소멸, 랜덤 회복 값, 기존 HP/MP 주기 및 인형/용갑옷 스케줄 유지.
- 최신 실제 클래스 타입 컴파일, 호출부 참조 검사, 단일 owner·교차 owner 실행 및 경합 시험.
- 최소 5회 동일 조건 측정: 기존/A/B/C, 5000 PC idle/일반 이동/지속 전투·텔레포트 혼합, 회복 판단/지역 분류 횟수, 이동 CPU/op, 회복 CPU/op, 전체 CPU 및 p99, allocation/op, retained heap. 이미 저비용인 house 판정을 캐시하기 위해 더 많은 필드와 이동 CPU를 쓰는 결과는 채택하지 않는다.

## 3. 작업 순서 및 제한

1. CPledge의 canonical online count를 기존 CPledgeMemberList에 통합하고 클래스/참조를 NC 명칭으로 정리한 뒤 검증한다.
2. CArea / CCreatureAreaMod 책임 분리 및 지역 회복 최적화 후보를 독립 검증한다.
3. 안전성과 실측 성능이 개선된 경로만 기본 실행 경로에 반영한다. 사용자가 JVM 옵션을 반복 설정할 필요가 없도록 한다.
4. b71fbe1 이후 최신 작업 브랜치에서 이미 수정된 코드가 있다면 그 최신 구현을 우선하고 중복 변경하지 않는다. production 패치 범위는 두 역할과 필요한 참조 호출부로 제한한다.
5. 이 문서는 소스 기반 설계 및 필수 검증 지시서다. 전체 세션 lifecycle, Area.Process 전체 호출 경로, 최신 브랜치의 모든 참조 및 CArea 클래스 존재 여부는 아직 전수 확인하지 않았다. 실제 코드 수정, 타입 컴파일, 게임 테스트 및 메모리/CPU 성능 실측을 수행하지 않았다.

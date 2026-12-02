# RKern / NC 스킬 만료·대상 수집 최적화 및 임의 패시브 제거

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 비교 기준: luannbr/Open_LU4_L2OFF@abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 범위: (1) 일반 버프/디버프 만료 처리 최적화, (2) 스킬 대상 수집 최적화, (3) 사용자 요청에 따른 임의 패시브 전환 제거.
- 최우선 요구: 기존 게임 동작이 반드시 보존되어야 한다. 예외는 명시적으로 삭제하기로 한 임의 패시브 효과/전환뿐이다. 성능을 위해 피해량, 스킬 적용 대상, 적용 순서, 지속시간, 패킷, 확률, 자원 소모, DB 저장 및 오류 처리 의미를 바꾸지 않는다.
- 상태: 설계·구현 지시 보고서. 이번 커밋은 문서만 변경한다.

## 1. 일반 스킬 효과의 매초 차감 제거

### 실제 코드 및 NC 대조

- [SkillEffectContainer.java 29~49](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java#L29-L49): skillIds, remainingSeconds, nextTickAtMillis의 평탄 배열, owner mutation 및 revision 기반 읽기.
- [동일 파일 339~437](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java#L339-L437): snapshotActive, getRemainingTimeSec 및 put. timeMillis > 0이면 max(1,timeMillis/1000)초, 그 외는 무기한 상태(-1); 처음 tick은 currentTimeMillis()+1000.
- [동일 파일 503~679](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java#L503-L679): 세대별 heartbeat, 매초 timed effect 순회/시간 차감, 지연 시 경과 초 단위 보정, EXP_POTION의 안전지대 일시정지, 만료 후 stop handler, 재시전 보호, 최종 delay 1000ms 상한.
- [CIOThreadCallback.java 2838~2970](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L2838-L2970): PC/NPC owner에서 만료를 실행하고 기존 타이밍 휠에 재등록한다. 최초 arm 및 NPC transform 예약에서 1초 고정 지연을 사용하는 호출도 검토해야 한다.
- [NC CreatureNew.cpp 83~100](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CreatureNew.cpp#L83-L100): InfectedSkillType의 nStartTime과 경과시간으로 남은 시간 산출. 특수 abnormalTime(-2)과 aura 등의 예외 존재.
- [NC Creature.h 1572~1680](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L1572-L1680): abnormal 상태 적용/제거 역할.
- 확인한 NC 사실은 시작 시각/지속시간 기반 조회다. NC의 전체 만료 타이머 스케줄과 모든 주기적 효과의 정확한 실행 주기는 이번에 확인하지 못했다. 절대 만료 시각 기반 wheel 재예약은 RKern 적용 후보이며 NC 원본 동작이라고 주장하지 않는다.

### 개선 방침 및 이름

1. 기존 SkillEffectContainer의 상태 관리 역할을 NC의 infected skill/abnormal 상태와 맞춰 정리한다. 클래스 이름 변경이 필요하면 CInfectedSkillContainer 등 NC의 InfectedSkillType/abnormal 역할에 근거한 이름을 사용하되 NC 원본 클래스명이라고 표현하지 않는다. 기존 CCreatureSkillMod, CSkillInfo, CIOThreadCallback, CCreatureController의 역할과 명칭은 유지한다. 별도 타이머 관리자나 per-effect 객체를 추가하지 않는다.
2. 일반 유한 효과의 실제 만료 시점은 기존 초 단위 반올림 규칙으로 산출한다. 기존 첫 tick phase를 기준으로 마지막 tick까지의 절대 만료 시각을 primitive long으로 저장한다. 무기한(-1), 미존재(-1 조회 결과), active 무기한(0 조회 결과) 및 finite 0 경계는 서로 구분한다.
3. 일반 효과는 매초 remainingSeconds를 쓰지 않고 earliest expiry에서만 처리하는 후보를 검증한다. existing wheel/owner generation을 이용하며 per-effect timer, 신규 worker, Runnable, future, 큐, 락을 추가하지 않는다. 배열 폭도 불필요하게 늘리지 않는다. 특수 tick 상태에만 필요한 데이터는 최소화한다.
4. getRemainingTimeSec와 snapshotActive는 동일 revision 안에서 일관된 시각/상태로 계산한다. 현재 원본 조회값은 마지막 owner tick에 갱신된 초이며 지연 중에도 그대로 남을 수 있다. 따라서 새 deadline 계산의 값이 원본 관측값과 달라지는 구간(특히 wheel 지연, 999/1000ms, 로그인/저장/패킷 시점)을 먼저 분석한다. 부정확한 시간 표시, 저장/복원 시간 변화 또는 만료 전 조기 효과 해제가 생기면 채택하지 않는다. 단순 wall-clock→nanoTime 교체도 별도 의미 검증 없이 하지 않는다.
5. 첫 스킬 arm, 더 빠른 만료 효과 추가/갱신, 기존 earliest 제거, 재시전, 변신 예약, owner 이동, 사망/부활, logout, NPC ID 재사용, wheel admission 실패를 모두 연결한다. 기존 긴 예약보다 더 빨리 만료할 효과가 추가되면 기존 세대/예약 취소 또는 안전한 무효화 후 새 earliest로 앞당겨야 한다. stale timer가 최신 효과를 제거하지 않도록 한다. 늦은 예약이 새 상태를 덮거나 취소된 예약이 계속 쌓이는 구조 금지.
6. EXP_POTION 안전지대 일시정지는 원본이 tick 시점의 위치를 확인한다. 안전지대 출입을 단순 절대시간으로 차감하면 동작이 달라진다. 첫 단계는 기존 tick phase를 그대로 유지하는 특수 경로로 둔다. 실제 주기적 피해, 회복, poison, aura, channeling, 아이콘 갱신, 변신/효과 연장 및 기타 시간이 관측되는 모든 호출을 조사해 기존 owner 실행/주기와 의미를 유지한다. 일반 효과만 최적화한다.
7. 여러 효과가 같은 시점에 만료되면 기존 순회 및 swap-removal 순서, stop handler 재진입, 재시전 방지, 투명 해제 NPC 인식 이벤트, stat PumpEnd 및 효과 제거, 아이콘·HP/MP 패킷 순서를 그대로 보존한다. 시간 경과만으로 contains가 false가 되게 바꾸거나 읽기 스레드에서 stop handler를 실행하지 않는다.
8. owner tick 지연·시계 변화와 특수 효과의 정확한 등가성을 확보할 수 없는 경우 그 효과 또는 해당 경로는 기존 1초 처리 유지. 일반 효과의 최적화 자체도 검증 통과 후에만 적용한다.

### 검증

- 원본/수정 실제 메서드 비교: timeMillis 0/-1/1/999/1000/1001/3599999/3600000, 무기한↔유한, 같은/다른 시점 만료, 먼저/나중 스킬 추가, refresh/replace/remove/clear, wheel 지연/시계 변경, 동일 tick 재시전, stop handler 예외/재진입, NPC 삭제/재사용, 변신, 로그인·저장·복원, 안전지대 이동, PC/NPC 효과·패킷 결과.
- 기존 스킬 실행 및 정식 패시브 유지(3번 명시 삭제 대상만 제외). 전체 타입 컴파일 및 기존 게임/스킬 테스트를 실행한다.
- 동일 환경 5회 이상: 5000 PC 및 실제 NPC 부하에서 finite buff 1/10/30/60개, 특수 tick 혼합, 스킬 재시전/만료 집중 부하. wheel 등록 수, callback 수, 배열 쓰기, CPU/op, allocation/op, p99, retained heap 측정. 1시간짜리 일반 효과는 기존 phase 기준 3600회 decrement 후보가 있으나 개체별 공통 heartbeat·다른 효과 존재 여부에 따라 실제 callback 절감은 달라진다. 실측 전 개선 수치 보장 금지.

## 2. GatherNeighborCreature — 스킬 대상 수집 및 필터 최적화

### 실제 코드 및 NC 대조

- [SkillTargetListBuilder.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/helper/SkillTargetListBuilder.java): self/login/단일/공성/선형/광역 분기.
- 63~74행: LIGHTNING은 CWorld.getVisibleLineObjects 후 필터 순회. 별도 반환 목록 생성.
- 105~156행: 광역에서 초기 target/user 추가, aoeCap, grid.borrowNearby(...,cap), L1Character 검사→special filter→tlIsTarget→중복 확인→tlAddTarget, finally release.
- [SkillTargetFilter.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/helper/SkillTargetFilter.java): 대상 종류, PVP, 공성, master, ghost, LOS, 상태·사망·부활 필터. LOS 실패 시 tfSetGlanceCheckFail(true)라는 관측 가능한 side effect가 존재한다.
- [LocalWorldMap.java 83~116, 924~1205](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/LocalWorldMap.java): 기존 scoped scratch, bounded candidate 수집, 락과 snapshot, 중복 처리. 이미 일반 광역 수집은 borrow/release 재사용 경로다.
- [NC Creature.h 1463~1474, 1816~1935](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h): SkillTargetData, GatherNeighborCreature, GatherNeighborCreatureArc, GatherNeighborCreatureSquare, GatherNeighborCreatureByPoint 등. 범위, 대상 종류, 시야, 예외 대상, 제한 수 등을 받는다.
- [NC NewActionSkill.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/NewActionSkill.cpp): 스킬 action에서 위 GatherNeighbor 계열로 대상 정보를 수집한다.

### 구현 방침

- 기존 SkillTargetListBuilder의 역할은 NC GatherNeighborCreature 계열로 맞춘다. 필요 시 기존 클래스/메서드를 역할에 맞게 개명하고 참조를 정리한다. 범위별 클래스들을 무조건 새로 만들지 않는다. SkillTargetFilter는 기존 필터 규칙의 단일 근거로 유지하고 중복 분기나 불필요한 래퍼를 제거한다.
- L1SkillUse의 기존 _targets 평탄 배열 및 targetNoCalcMask를 최종 출력으로 사용한다. 신규 TargetStatus, lambda/Predicate 캡처, 임시 HashMap/Set/List, per-target 객체, 신규 스레드/락/큐 추가 금지. 기존 공간 인덱스와 scratch를 재사용한다.
- 최우선은 **원본의 대상 수집 순서와 실제 검사 대상 집합 유지**다. 특히 현재 cap은 허용된 대상 수만이 아니라 borrowNearby에서 가져오는 후보 수에도 적용된다. BLIZZARD 등에서 아이템/비대상/중복/거절 후보도 원본 탐색 한도를 소비한다. 필터를 공간 검색 안으로 옮겨 cap 밖 대상을 추가로 포함시키면 피해 대상이 변경된다. 원본과 동일한 후보 제한, 정렬, 중복 및 early-stop 의미를 보존한다.
- 원본 SkillTargetFilter는 단순 predicate가 아니다. LOS 실패 플래그 및 다른 부수효과를 고려한다. 같은 후보를 같은 순서로 같은 횟수 평가하며, 이를 공간 셀 락 안에서 실행하면 교차 owner/지도/전투 참조로 lock inversion 또는 장시간 락 보유가 생길 수 있다. 현재 query→snapshot→filter 경계를 유지하는 무할당/재사용 후보를 먼저 검증한다. 안전성이 증명되지 않으면 filter 자체를 인덱스 락 내부로 이동하지 않는다.
- LIGHTNING 선형 검색은 원본 CWorld.sortByWorldId 등 정렬 의미를 유지한 채 기존 scratch를 재사용할 수 있는지 확인한다. 선형/사각형/범위 L1 2D 규칙은 그대로 유지하며 L2 3D 및 다른 범위 정책을 이식하지 않는다.
- main target, self target 우선순위, skill ID 65 cap 48/일반 cap 64, skillId 49 예외, 단일 공격의 calcOk=false, IMMUNE_TO_HARM LOS, 공성 광역 단일화, BLIZZARD 몬스터, COUNTER_DETECTION 투명/숨은 상태, 아군/파티/혈맹/마스터/펫·컴패니언·서먼, 문·타워, 사망/부활, PK, 재사용 ID 및 동일 terrain generation을 모두 보존한다.
- 스킬이 발동하는 순서, 난수 호출 및 피해/저항 계산 횟수, MP/HP/재료/쿨타임, 버프 효과 및 패킷 결과를 변경하지 않는다. 스킬 사용 자체의 성공/실패가 달라지면 성능이 좋아도 불합격.

### 필수 검증

- 기존/개선판의 후보 ID 순서, 최종 target ID 순서, noCalcMask, LOS 실패 flag, 전체 skill 결과 비교. 한도 0/1/47/48/63/64 및 초과 후보, 비대상 객체가 앞에 몰린 경우, duplicate, same-ID replacement, 거리 경계/다른 맵, 동시 이동/삭제, nested cast 및 scratch 반환 예외.
- 전체 스킬 DB 분류 및 호출부 조사; 모든 공격·버프·디버프·범위/선형/단일·NPC 스킬, 공성, 정식 패시브 발동, PVP/PVE 회귀. 실제 전투 결과와 패킷 순서, HP/MP/아이템 소모/쿨타임 동일 확인.
- 동일 조건 5회 이상 비교: 1/16/48/64/128 후보, 무효 대상 비율 다양화, 실제 밀집 사냥/공성. allocation/op, CPU/op, p99, lock hold/wait, 타겟 검사 횟수 측정. 기존 대여 리스트를 유지하는 방식보다 유효한 개선이 없다면 불필요한 구조 변경 금지.

## 3. 임의 패시브 전환 삭제 (사용자 명시 요청)

### 확인된 실제 대상

[SkillUsabilityPolicy.java 238~296](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/core/SkillUsabilityPolicy.java#L238-L296)에 isPassiveConvertedSkill 분기가 있고, 아래 9개 일반 스킬의 사용을 '패시브로 변형 된 스킬입니다' 메시지와 함께 차단한다. [L1SkillId.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/L1SkillId.java)에는 별도의 한글 legacy ID가 존재한다.

| 일반 스킬(보존) | ID | 대응 이름의 레거시 효과 ID(제거 대상 조사) |
|---|---:|---:|
| GIGANTIC | 226 | 기간틱 6168 |
| PRIDE | 93 | 프라이드 8856 |
| IllUSION_LICH | 209 | 일루션리치 5263 |
| IllUSION_DIAMONDGOLEM | 214 | 일루션골렘 5307 |
| SOLID_CARRIAGE | 90 | 솔리드캐리지 5300 |
| DRESS_EVASION | 111 | 이베이젼 5285 |
| BURNING_SPIRIT | 102 | 버닝 5256 |
| SHINING_ARMOR | 116 | 샤이닝아머 9483 |
| MAJESTY | 118 | 마제스티 9518 |

- [PcPassiveEffects.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/effect/PcPassiveEffects.java): Kind에 위 이름 외 다른 커스텀 효과도 있다. 기간틱/프라이드의 refreshLegacyScaledHp는 레벨/2, 레벨/4 및 base max HP 기준 별도 상시 HP 보정; Kind별 무기한 아이콘과 별도 효과 적용.
- [L1PcInstance.java 411~472, 4089~4095, 4223~4228](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java): legacy wrapper 및 기간틱/프라이드 재계산 경로.
- [CSkillInfo.java 33~34, 120~121, 148](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/CSkillInfo.java): 일반 PRIDE/GIGANTIC의 startScaledHp와 별도 legacy managed skill 등록. MAJESTY는 legacy 번호가 정상 스킬의 notified timer 아이콘/메시지 경로에도 전달되므로 숫자만으로 무조건 삭제하면 안 된다.
- [PassiveID.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/passive/PassiveID.java): CRASH, FURY, SLAYER, TITAN_ROCK/BLITZ/MAGIC, COUNTER_BARRIER_VETERAN 등 별도 정식 패시브 목록. 이것은 임의 전환 목록과 구분한다.

### 삭제 지시

1. 기간틱 6168/프라이드 8856의 임의 상시 HP 효과와 지급·로드·갱신·아이콘·managed modifier 등록을 삭제한다. 위 9개 conversion 차단 목록의 나머지도 실제 임의 패시브 변환으로 연결된 경로를 확인한 뒤 동일하게 제거한다. 일반 스킬 원래 ID 및 정상 핸들러/효과/클라이언트 아이콘을 삭제하지 않는다. 동일 숫자가 정상 효과의 표시용 코드로 쓰이는 경우 보존.
2. SkillUsabilityPolicy.isPassiveConvertedSkill의 인위적인 차단을 제거하고 정상 스킬의 기존 사용 조건/비용/지속시간/시전/종료 경로가 실행되도록 정리한다. 단, 정상 액티브 핸들러가 누락된 경우 임의로 새 효과를 작성하거나 잘못된 스킬을 활성화하지 말고 기존 L1 원본 및 이전 정상 버전과 대조해 복원한다.
3. PcPassiveEffects.Kind 및 L1PcInstance wrapper, CSkillInfo, 스킬 실행/종료, stat 계산, 공격/방어 및 regen 참조, 로그인·DB skill restore, 클래스 변경, 스킬북/아이템 지급, GM, 패킷 및 아이콘 호출부를 전수 검색한다. 해당 임의 패시브 때문에 추가된 등록 및 지속효과만 제거한다. 나머지 Kind(포우브레이브, 램페이지, 래스트, 엠파이어오버로드 등)의 역할은 각각 확인하고, 실제 임의 패시브 전환으로 확인된 항목만 추가 제거한다. 단순히 한글 명칭 또는 PcPassiveEffects에 등록되었다는 이유로 정식 패시브/정상 게임 기능을 일괄 삭제하지 않는다.
4. 이미 DB에 저장된 구형 임의 ID 및 무기한 효과의 복원/재지급 경로를 막는다. 기존 캐릭터의 효과 제거 시 해당 source contribution만 제거하고 정상 버프/장비 HP·MP·AC·ER 등을 보존한다. 수치 중복 차감 또는 유령 효과가 없도록 기존 PumpEnd/owner 상태 제거 경로를 활용한다. ID 숫자만으로 DB 행 일괄 삭제, 정식 습득 스킬/스킬북 삭제, DB schema 수정 금지. DB 변경이 필요하면 실제 schema와 해당 ID 역할 확인 후 별도 migration/rollback 검증.
5. 삭제한 임의 효과 관련 미사용 참조, 초기화, 반복 레벨업 보정, 무기한 아이콘/중복 패시브 상태를 정리한다. 소스 전체 참조를 확인하고 불필요해진 클래스/함수만 제거한다. 일반 GIGANTIC/PRIDE의 정상 효과와 정식 패시브 시스템은 유지.
6. 검증: 로그인/재접속, 레벨업/다운, 변신/사망/부활, 클래스 변경, 일반 스킬 시전 및 종료, 스킬북 습득, 기존 DB 구형 ID, HP/MP 상한 clamp, 패시브·장비·일반 버프 중첩, 기존 정식 패시브 발동. 구형 효과 재등록 및 중복 HP 증가/차감이 없어야 한다. 나머지 스킬 결과는 원본과 동일해야 한다.

## 4. 작업 순서 및 완료 조건

- 1, 2번은 각각 독립 A/B 구현 및 검증 후 통합한다. 3번은 별도의 명시적 기능 삭제 변경으로 관리해 성능 최적화와 혼동하지 않는다.
- 최신 소스가 이 보고서의 기준 커밋보다 갱신된 경우 최신 코드에서 해당 문제가 남아 있는지 먼저 확인한다.
- 실제 코드 수정 시 필요한 파일만 변경. 기존 CIO/네트워크/DB/CacheD/NPC 구조를 무관하게 변경하지 않는다. 새 worker/lock/queue/중복 manager를 만들지 않는다.
- 모든 production Java 타입 컴파일, 참조 검사, 단위/경계/경합/실제 게임 회귀 및 반복 성능 테스트 통과가 완료 기준이다. 기존 동작 검증이 불가능하면 안전한 이전 실행 경로를 유지한다.
- 이번 문서는 GitHub에서 확인한 실제 소스 기반이다. 최신 브랜치 전체 소스 참조·DB 정의를 전수 조사하지 못했으므로 9개 외의 임의 패시브 전체 목록은 미확정이다. 실제 코드 삭제/수정, 전체 빌드, 게임 및 메모리·CPU 실측은 아직 진행하지 않았다.

## 5. 필수 추가 지시 — 임의 패시브로 전환된 스킬의 정상 시전 복원

사용자 추가 요구: 위 9개 일반 스킬은 임의 패시브 제거 후 **실제로 스킬을 시전하면 정상적인 효과가 적용되어야 한다.** 단순히 사용 금지 메시지를 제거하거나 아이콘만 표시하거나 습득 목록만 보존하는 것은 완료가 아니다.

### 현재 확인한 정상 ID 및 효과 연결

[CSkillInfo.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/CSkillInfo.java)에는 다음 일반 스킬의 기존 효과 등록이 확인된다.

| 정상 스킬 | 기존 정상 효과 연결 |
|---|---|
| GIGANTIC 226 | startScaledHp, MAX_HP |
| PRIDE 93 | startScaledHp, MAX_HP |
| IllUSION_LICH 209 | startSpellPowerBuff, SP |
| IllUSION_DIAMONDGOLEM 214 | startIllusionDiamondGolem, AC |
| SOLID_CARRIAGE 90 | startEvasionBuff, ER |
| DRESS_EVASION 111 | startEvasionBuff, ER |
| SHINING_ARMOR 116 | startEvasionBuff, ER |
| BURNING_SPIRIT 102 | 기존 공격 발동/증폭 판정 및 종료 경로 추가 조사 필요 |
| MAJESTY 118 | registerNotifiedTimer 연결 확인. 실제 방어/반격 등 효과 소비부와 종료 조건 추가 조사 필요 |

1. 정상 스킬 ID를 사용하는 기존 클라이언트 시전 패킷부터 CSkillInfo 및 L1SkillUse의 검증/실행, 스킬 효과 적용, 타이머, 실제 전투/스탯 소비부, L1SkillStop의 해제까지 연결을 검증한다. 습득 여부, 직업, 대상, 사거리, HP/MP/재료, 재사용 딜레이 및 시전 동작은 기존 정상 액티브 스킬 규칙을 따른다.
2. 정상 스킬은 실제 시전 성공 시에만 효과가 적용되고, 기존 정상 지속시간이 경과하거나 해제되면 효과가 정확히 제거되어야 한다. 임의 패시브 ID를 다시 생성하거나 무기한 효과로 우회해서는 안 된다. 로그인·레벨업·클래스 변경만으로 상시 적용되지 않아야 한다. 합법적인 일반 버프의 저장 및 재접속 복원은 유지한다.
3. 기간틱과 프라이드는 실제 MAX_HP 변화, 현재 HP 제한, 파티 HP/상태 패킷 및 만료 후 원래 수치 복귀까지 확인한다. 리치/골렘/회피 계열은 실제 SP/AC/ER 및 전투 계산 반영을 확인한다. 버닝 스피릿은 실제 공격의 기존 발동/증폭 계산을, 마제스티는 기존 정상 효과 소비 경로를 검증한다. 이름만으로 수치나 효과를 추정해서 구현하지 않는다.
4. 현재 정상 효과의 누락/불완전 연결을 발견하면 최신 소스의 다른 호출부 및 이전 정상 L1 버전을 대조하여 복원한다. 위 등록만으로 완전한 시전 성공이 입증된 것은 아니다. 기존 DB 스킬 정의와 비용/지속시간을 확인하며 임의 수치를 새로 정하지 않는다. 정상 아이콘 전달에 쓰이는 ID는 임의 패시브의 상태/효과 ID와 구분한다.
5. **9개 스킬 각각의 실제 시전 전→성공→효과 적용→공격/방어 또는 스탯 반영→지속시간 종료/캔슬→원상 복귀**를 독립 회귀로 검증한다. 반복 시전/실패/재접속/사망/변신/장비 버프 중첩/MP 부족/잘못된 직업 및 대상도 포함한다. 정상 시전이 되지 않거나 효과가 아이콘만 표시되는 항목이 있으면 작업 완료로 간주하지 않는다.
6. 기존 정상 스킬 엔진과 CIO owner 경로를 재사용한다. 새로운 패시브 모조 구현, per-cast 객체 또는 스레드/락/큐를 불필요하게 추가하지 않는다. 실제 수정과 검증 결과를 스킬 ID별로 기록한다.

이 추가 지시 역시 보고서 변경이며, production 코드 적용이나 실제 시전 시험 완료를 뜻하지 않는다.

# RKern / NC CCreatureSkillMod — 전 서버 행동 제한 판정 통합

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 목표: 서버팩 전체에 흩어진 스턴·마비·수면·빙결·침묵·속박 등 행동 제한 판정을 NC 구조 및 이름에 맞춰 하나의 권위 있는 상태 관리/판정 경로로 통합한다.
- 필수: 기존 모든 게임 동작 유지. 스킬별/호출부별 제한 조건과 예외, 적용 및 해제 순서, 패킷, HP/MP/아이템 소비, 공격·이동·NPC AI 실행 동등성 보장. 작업자가 실제 수정하고 직접 검증한 결과를 제출해야 완료.
- 범위: 행동 제한 및 관련 중복 판정만. 무관한 네트워크, DB, 전투 공식, 타이머/스킬 정책 자체의 변경은 금지.

## 1. NC 실제 구조와 명칭

- [Creature.h 779~787](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L779-L787): CCreatureSkillMod의 m_nBlockMoveCount, m_bCanAct, m_bCanAttack, m_bCanSpell, m_bCanPSkill, m_bCanSSkill, m_bCanTSkill.
- [SkillFxFuncPump.cpp 5624~5668](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncPump.cpp#L5624-L5668): CSkillEffect_p_block_attack::Pump, CSkillEffect_p_block_act::Pump, CSkillEffect_p_block_spell::Pump. 각각 공격 차단, L2SkillFunc::BlockAction 호출, 시전 차단.
- [동일 파일 5984~6007](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncPump.cpp#L5984-L6007): CSkillEffect_p_block_move::PumpStart가 count 증가, StopMove, 변경 알림을 실행. PumpEnd는 양수 count만 감소. 여러 이동 차단 효과의 중첩 고려.
- NC의 역할은 단일 글로벌 판정이 아니라 creature에 상태를 보관하고 각 행동의 제한을 구분하는 것이다. L1에 없는 L2 스킬 제한이나 fly 정책을 도입하지 않는다. 아래 bitmask 및 API 형태는 L1/RKern 적용 설계이며 NC 원본에 동일한 함수명/시그니처가 모두 존재한다고 주장하지 않는다.

## 2. RKern에서 확인한 분산 지점

| 파일 | 확인된 현재 경로 |
|---|---|
| [GameUtils.java 604~655](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/utils/GameUtils.java#L604-L655) | isNonAction, isStunSkill, isUnbeatable, isLock — 개별 hasSkillEffect 연쇄 |
| [CommonUtil.java 150~223](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/utils/CommonUtil.java#L150-L223) | 아이템 종류별 행동 제한 및 isnonMoveSkill 등 개별 검사 |
| [ControlSkillEffects.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/ControlSkillEffects.java) | isStun, hasStun, isSkillFreeze, hasSkillFreeze, hasNpcControl, isSleep, blocksCast — 기존 중앙화의 일부이나 여전히 배열 조회와 별도 조건 존재 |
| [SkillUsabilityPolicy.java 30~173](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/core/SkillUsabilityPolicy.java#L30-L173) | 일반 마법, 주문서, 침묵/혼란, TRUE_TARGET 예외 및 NPC 시전 실패 시 효과 제거 |
| [CMoveAction.java 158](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/action/CMoveAction.java#L158) | isParalyzed / isSleeped / CommonUtil.isnonMoveSkill |
| [CAttackAction.java 130, 261](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/action/CAttackAction.java) | 자동 공격 대기와 일반 공격 제한 |
| [L1Character.java 766~801](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Character.java#L766-L801) | 수면 및 일반·curse·poison 마비의 독립 source |
| [L1NpcInstance.java 396~402](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L396-L402) | NPC 마비 override 및 별도의 STATUS_FREEZE/POWERRIP/DESPERADO 검사 |
| [L1PcInstance.java 5750~5757, 6133~6159](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java) | _is_non_action 상태, 텔레포트 행동 제한 |
| [PoisonEffect.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/effect/poison/PoisonEffect.java), [ParalysisPoison.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/effect/poison/ParalysisPoison.java) | 독의 독립 생명주기 및 마비 source, 해제 시 다른 freeze 상태 검사 |
| [SkillEffectContainer.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java) | 기존 내부 CCreatureSkillMod는 66행부터 실제 존재. 기존 activeTriggerMask와 revision, put/removeAt/clear 및 자연 만료 공통 상태 갱신 경로 보유 |

중요: 이 표는 이번에 직접 읽은 파일의 확인 결과이며 전체 호출부 목록이 아니다. 최신 브랜치 전체를 체크아웃한 뒤 전수조사해야 한다.

## 3. 전수조사 지시 — 누락 금지

최신 전체 SRC에서 Java, 스크립트 및 관련 DB 스킬 정의를 조사한다. GitHub 기본 브랜치 코드 검색만으로는 별도 최신 브랜치의 전수 확인을 대체할 수 없다. 예시 검색:

    rg -n 'isNonAction|is_non_action|set_is_non_action|isStunSkill|isUnbeatable|isLock\(|isnonMoveSkill|ControlSkillEffects|hasNpcControl|blocksCast|hasStun|hasSkillFreeze|isParalyzed|setParalyzed|curseParalyzed|poisonParalyzed|setPoisonParalyzed|isSleeped|hasSkillEffectMatching|hasAnySkillEffect|CanAct|CanMove|CanAttack|CanSpell|CanUseItem' rkern/src
    rg -n 'SHOCK_STUN|BONE_BREAK|EMPIRE|RANGESTUN|SHOCKSTUN|ANTA_MESSAGE_[678]|ANTA_SHOCKSTUN|OMAN_STUN|Maeno_STUN|EARTH_BIND|ICE_LANCE|MOB_BASILL|MOB_COCA|CURSE_PARALYZE|STATUS_POISON_PARALYZ|STATUS_FREEZE|PHANTASM|DARK_BLIND|FOG_OF_SLEEPING|THUNDER_GRAB|POWERRIP|DESPERADO|DESERT_SKILL2|AREA_OF_SILENCE|STATUS_POISON_SILENCE|SILENCE|CONFUSION|ABSOLUTE_BARRIER' rkern/src

위 검색은 최소 시작 목록이다. 숫자 literal skill ID, static import, alias, switch, 배열, bitmask, 래퍼와 간접 호출을 추가 확인한다. 패킷 입구부터 실제 owner 실행까지 PC 일반/자동 이동 및 공격, 스킬/주문서/아이템/장비 사용, 순간이동, NPC/컴패니언/서먼/지원 NPC AI, 상태 적용/종료, 로그인 및 저장 복원, 재접속, 사망·부활, 변신, 예외/GM/스크립트 동작 전부 포함한다.

각 호출부에서 원본 조건, actor 종류, 제외 조건, 동작 제한, 실행 phase, side effect(패킷, timer, 상태 제거, action 중단), 수정 후 호출을 기록한다. 기존 제한과 무관한 대미지/무적/피격/스킬 확률/그래픽/상태 표시 용도의 조회까지 무분별하게 바꾸지 않는다. 필요한 경우 판정은 중앙화하되 원래 피해 계산 조건을 유지한다. 삭제한 중복 helper와 모든 호출 참조를 정리한다.

## 4. 통합 구현 및 NC 이름

- 기존 SkillEffectContainer 내부의 CCreatureSkillMod를 기준으로 한다. 또 다른 CCreatureSkillMod나 ActionRestrictionManager, ActionState, 스킬별 객체를 생성하지 않는다. 필요한 경우 기존 내부 클래스를 독립 파일로 옮기는 것은 책임 분리와 메모리 이득을 증명한 경우만 허용한다.
- NC 역할과 맞는 API: CanAct, CanMove, CanAttack, CanSpell, CanUseItem, PumpStart/PumpEnd. 필요한 경우 CanGetDamageHP 등 기존 무적/피격 여부와 별도 분류. CanMove/CanUseItem 등의 실제 L1용 overload는 원본 분기를 보존하기 위한 적응이며 NC 시그니처 그대로라고 표현하지 않는다.
- ControlSkillEffects의 기존 분류를 CCreatureSkillMod의 공통 분류/조회 경로로 흡수한다. 분산 GameUtils/CommonUtil helper는 최종 호출부 정리 후 삭제 가능한 것만 삭제한다. 기존 L1Character/L1PcInstance/L1NpcInstance와 CCreatureController의 owner 구조는 유지하며 전체 캐릭터 클래스 이름을 바꾸는 무관한 작업은 하지 않는다.
- 가능한 구현: 기존 활성 상태와 함께 primitive long mask 또는 필요한 최소 primitive lane을 보관한다. 서로 다른 skill ID별 bit 또는 중첩 source count를 사용한다. 여러 스킬이 동일한 행동 제한을 공유할 때 하나 해제됐다고 전체 제한을 풀면 안 된다. 원본 put의 갱신/신규 구분, removeAt 및 clear를 활용해 중복 PumpStart/PumpEnd를 막는다.
- 실제 CCreatureSkillMod는 일부 효과 적용 시에만 생성되며 자체 배열이 존재한다. 스턴 하나 때문에 큰 modifier 객체를 추가 생성하지 않는다. 논리적 상태 소유/판정은 CCreatureSkillMod 역할로 통합하되 compact mask는 기존 SkillEffectContainer의 revision 보호 lane에 배치하는 등 메모리 비용이 최소인 방식을 선택한다. 일반 NPC/몬스터에 불필요한 필드·배열·객체 증가 금지.
- 일반 마비, curse 마비, poison 마비, PC non-action flag, 수면 등 독립 source의 변경 경로를 전부 확인한다. 기존 volatile/CAS/owner 규칙과 함께 일관되게 읽는다. 서로 다른 writer가 있는 source를 단일 비원자적 RMW로 합쳐 갱신을 유실하지 않는다. 기존 락을 제거하거나 신규 락을 붙이는 대신 기존 소유 실행과 필요한 원자 연산만 활용한다.
- 행동 가능 여부는 스킬 상태 판정과 contextual 정책(직업, 재료, 장비, map, PvP, cooldown, connection 등)을 구분한다. 기존 contextual validation은 원래 위치/순서에 남긴다. 원래 판정이 필요한 context 인수는 primitive 또는 기존 actor/skill 참조만 사용한다.

## 5. 기존 동작 보존을 위한 핵심 경계

1. GameUtils.isStunSkill은 11개 skill ID, ControlSkillEffects.isStun은 ANTA_MESSAGE_6/7/8까지 포함한 별도 14개 분류다. 하나의 STUN flag로 무조건 통일하면 기존 동작이 달라질 수 있다. 공통 source bit 기반으로 기존 action context별 mask를 정의하고 실제 차이 이유를 분석한다. 분류 차이 수정은 별도 기능 변경으로 처리한다.
2. GameUtils.isNonAction, isUnbeatable, isLock, CommonUtil.isnonMoveSkill 및 아이템 종류별 제한은 서로 다른 집합이다. 스턴·빙결·마비·침묵·THUNDER_GRAB·POWERRIP·DESPERADO를 모든 행동에 동일 적용하지 않는다.
3. ControlSkillEffects.hasStun/hasSkillFreeze의 endingSkill 제외 판정은 해제할 스킬 하나를 제외한 다른 source가 남았는지 확인한다. 스킬 자체의 ID와 동일 분류의 남은 스킬 수를 구분하고 중첩 해제 시 SC_Paralysis 및 모션, NPC action resume의 원래 순서를 유지한다.
4. 일반 PC 마법과 주문서, NPC 마법, login/GM/npcbuff 타입의 admission은 다르다. TRUE_TARGET 침묵 예외, NPC의 CONFUSION/SILENCE 시전 실패 시 효과 제거, 메시지 285, 변신/무게/공성/안전지대 등의 기존 처리 순서 보존.
5. 자동 공격 OnTick의 일시 정지/재시도와 수동 공격 실패, 이동 타일 예약 해제, NPC chase/attack action 취소·재개, 투명 상태 및 텔레포트, 아이템 타입 17의 기존 특수 허용/차단 조건을 유지한다.
6. 효과 적용, 동일 스킬 재시전, 교체, 자연 만료, 수동 제거, clear, 로그인 복원, 사망/부활, NPC ID 재사용 및 stale generation을 모두 원본 실행 흐름에서 처리한다. 효과 종료 handler를 읽기 스레드에서 호출하지 않는다. 기존 CIO 및 NPC owner, Timing Wheel, CCreatureController 외 새로운 스레드/큐/타이머/락 금지.
7. 최근 임의 패시브 제거 및 만료 시점 최적화 보고서와 충돌하지 않게 실제 최신 코드를 사용한다. 정상 스킬 효과, 기존 duration/trigger/펌핑 상태와 동기화한다.

## 6. 직접 실행 검증 및 완료 조건

- 먼저 원본 전체 호출부/조건 목록과 원본 truth table을 확보한다. 개별 효과 및 중첩 효과, 현재 actor 종류(PC/NPC/서먼/컴패니언), 수동/자동 및 특수 context에 대해 원본/수정판의 모든 판정 및 side effect를 실제 메서드로 비교한다. 단순 hasStun true/false 테스트만으로 완료하지 않는다.
- 모든 스턴/빙결/수면/마비/침묵/속박 스킬 각각의 적용 → 이동/공격/시전/아이템/텔레포트 → 중첩 → 하나만 해제 → 최종 해제 실제 게임 흐름을 검증한다. ANTA 분류 차이, Curse/Poison 독립 마비, NPC 및 PC 예외, action 재시작, TRUE_TARGET, 주문서/특수 아이템, 강제 이동 및 GM/스크립트 예외를 포함한다.
- 동일 스킬 연장, 자연 만료와 시전 경합, 스킬 제거 순서 역전, 취소/재시전, 세션 종료/재접속, NPC 제거/재사용, 타이밍 휠 admission 실패 및 stale callback, 죽음/부활 시 행동 제한 유실·잔존이 없는지 확인한다.
- 원본/개선 결과: 허용/거부, 공격 피해/명중/난수 순서, HP/MP/아이템 차감, 이동 위치/점유, NPC AI 전환, 상태/그래픽/해제 패킷과 순서가 동일해야 한다. 달라진 부분은 반드시 원래 정책으로 보존하거나 사용자 승인 별도 변경으로 분리한다.
- 최신 전체 Java 21 의존성 타입 컴파일 및 참조 검사. 관련 전체 호출부 재검색으로 중복 정의/잔재를 확인한다. 전체 스킬 DB/스크립트와 실제 인게임 테스트 가능 범위를 기록한다.
- 원본/수정 각 5회 이상 동일 부하 A/B: active effect 0/1/10/30/60, 행동 제한 없음/중첩/변경 빈도 혼합, PC/NPC/자동공격/이동/시전. 5000 PC 및 실제 몬스터 규모를 고려해 CPU/op, p99, 조회 횟수, allocation/op, GC, retained heap, owner 처리 지연 측정. 기존 실행 경로보다 빠르거나 메모리 이득이 입증되고 동작이 동등한 구성만 채택.
- 작업자는 실제 변경 파일, 전수 조사 목록, 적용 커밋, 테스트 명령과 결과, A/B 측정 및 미검증 항목을 제출한다. 게임/DB 환경이 없으면 실제 Java 회귀/통합 시험을 직접 실행하고 인게임 미검증이라고 명시한다.

이번 보고서만 등록하며 실제 전체 SRC 전수검색, production 수정, 전체 빌드, 인게임 및 성능 실측은 아직 완료하지 않았다.

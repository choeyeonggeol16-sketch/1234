# RKern / NC 경험치 보너스 상태 관리 — 사냥 보상 반복 스킬 조회 제거

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 범위: 경험치 보너스 계산만. 스킬 전반, 장비, 드롭 확률, 파티 분배, 텔레포트, 네트워크 및 DB 설계 개편은 제외한다. 기존 보너스 수치·조건·계산 순서·경험치 지급·아인하사드 차감·혈맹 크레딧·동료 보상·실패 및 복구 동작을 그대로 보존한다.
- 상태: 코드 대조 및 구현 지시서. 실제 코드 수정/검증은 별도 작업자가 직접 수행한다.

## 1. 실제 소스 대조

### RKern
- [ExpGainCalculator.java 88~189](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/Exp/ExpGainCalculator.java#L88-L189): 경험치 보너스 관련 hasSkillEffect 호출 지점은 소스상 28개. OR 단락 평가로 실행 횟수는 상태에 따라 감소한다. 인형, 아르카, 문장 보너스는 이미 ExpBonusState에 보관하지만 버프/요리/물약/드래곤 관련 상태는 보상마다 다시 조회한다.
- [ExpBonusState.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/Exp/ExpBonusState.java): 인형/아르카의 합산 및 문장 5개 곱셈을 보관하는 기존 클래스. [L1PcInstance.java 6328~6333](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L6328-L6333)에서 지연 생성.
- [SkillEffectContainer.java 260~292, 397~438, 481~497, 704~722](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java): 일반 스킬 존재 조회는 revision으로 보호되는 배열 순회, 일부 전투 스킬은 activeTriggerMask 사용. put/removeAt/clear가 권위 있는 active state를 갱신하며 removeAt은 자연 만료와 명시 제거가 공통으로 사용한다.
- [ExpGainCalculator.java 228~309](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/Exp/ExpGainCalculator.java#L228-L309): 최종 double 곱셈 순서, 정수 변환, cap, 캡챠, 레벨 제한 및 아인/혈맹 정산을 처리한다. afterCommit이 있으면 실제 부수 효과를 지연한다.

### NC
- [Creature.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h): CCreature의 m_SkillDurationMod에 m_dExpBonusPercent가 존재.
- [BRUser.cpp 75~127](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/BRUser.cpp#L75-L127): User::AddExpBonusPercent가 기존 누적 수치를 갱신한다.
- [Object.cpp 1355~1392](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Object.cpp#L1355-L1392), [2359~2376](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Object.cpp#L2359-L2376): 경험치 지급 시 저장된 보너스 수치를 읽는다.
- NC의 가산 퍼센트 공식과 L1의 곱셈·조건부 덮어쓰기 공식은 다르다. 이식 대상은 효과 변경 시 상태를 갱신하고 지급 시 읽는 실행 구조이며 NC의 수치·공식·락을 그대로 복제하지 않는다.

## 2. 구현 방침 및 명칭

1. NC의 CCreatureSkillDurationMod 역할에 맞춘다. 기존 ExpBonusState는 경험치 전용 상태이므로 역할에 맞게 명칭을 정리하되 다른 스킬 상태까지 포괄하는 새 클래스/매니저를 생성하지 않는다. 기존 CCreatureSkillMod/SkillEffectContainer와의 중복을 검토한다. NC AddExpBonusPercent 및 PumpStart/PumpEnd 명칭은 실제로 해당 역할일 때 사용한다. 전체 클래스 개명은 이번 경험치 범위에서 필요한 경우만 수행하고 모든 참조를 정리한다.
2. 권위 있는 스킬 상태 갱신 시점에 관련 버프의 활성 여부를 primitive bitmask로 반영하는 방식을 우선 검증한다. 개별 스킬 ID에 고유 bit를 부여하고 put의 신규 등록/갱신, removeAt, clear, 복원 및 자연 만료의 기존 owner/revision 경계를 이용한다. 여러 ID가 같은 요리 그룹이면 각 bit를 독립 보관해 하나가 사라져도 다른 활성 효과가 유지되게 한다. 별도 per-effect 객체/맵/콜백/락/큐/스레드 금지.
3. 이미 지연 생성되는 ExpBonusState의 인형/아르카/문장 상태는 유지한다. 필요 시 원래 상태의 크기를 줄이되 모든 캐릭터/NPC에게 새 보너스 객체를 붙이지 않는다. 기존 SkillEffectContainer activeTriggerMask와 별도의 mask를 두는 방식과 한 번의 안정적인 배열 순회로 비트를 계산하는 방식을 비교하여 CPU 및 전체 상주 메모리 비용이 가장 낮은 방법을 채택한다. NPC에 불필요한 필드 증가가 생기면 피한다.
4. 경험치 지급 시 기존 상태를 동일한 revision/owner 규칙 아래 읽는다. 읽기만으로 상태 객체를 새로 생성하지 않는 경로를 검토하되 기존 lazy 초기화 동작 및 이후 장비 변경 연결은 보존한다. 일반 경험치 지급과 receipt 기반 지급 모두 확인한다. 보상 worker와 skill owner가 다를 수 있으므로 snapshot의 동시성 의미가 바뀌는지 먼저 검증한다. 일관된 한 번의 읽기가 기존 다중 조회와 경합 시 다른 값을 관측할 수 있는 경우 기존 소유 실행 순서에서 안정성을 증명하거나 기존 경로를 유지한다.
5. 사냥 보상마다 필요하지 않은 스킬 배열 반복 조회를 없앤다. 다만 계산 자체는 기존 ExpGainCalculator 공식을 유지한다. 캐시한 단일 multiplier로 모든 항을 합치면 double 계산 결합 순서가 달라져 1 경험치라도 차이가 발생할 수 있으므로 금지. 효과 상태만 캐시하고 원본 연산 순서를 보존하는 방식부터 적용한다.
6. 기존 버프 만료 방식(자연 만료, 무기한, 재시전, 명시적 제거, 사망/캔슬/로그아웃, 로그인 복원)과 정확히 연결한다. 기존 스킬 타이머 최적화 작업과 충돌하지 않도록 최신 소스 확인 후 공통 mutation 경로를 사용한다. active ID 상태에 없는 효과를 별도 boolean으로 남기지 않는다.

## 3. 반드시 보존할 지급 규칙

- dragon set, hunter1/3, TOGO, 경험치10/20, COMA_B, EXP_POTION, Tam_Fruit5, EXP_BUFF, 레벨업, combo, cooking group, emerald/purple/topaz 등 기존 28개 호출 지점의 조건을 모두 보존한다.
- 요리 우선순위: 1_7 → else 1_15 → else 1_23; 이후 miso → metis → soup → power 순서의 독립 overwrite. 최대값 선택이나 단순 합산으로 바꾸지 않는다.
- EXP_POTION의 PC방 보정, EXP_BUFF의 레벨별 보정과 현재 아인하사드 조건, 아인 before 값과 별도의 기존 계정 잔량 조회 의미, emerald > purple > topaz 우선순위 및 레벨 구간, combo count, rank, 혈맹 온라인/성혈 상태, Config 재로딩, map/level 제한은 지급 시점의 실제 값으로 처리한다. 값이 변할 때마다 갱신하는 설계는 정확한 변경 경로가 증명된 경우만 채택한다.
- 기존 경험치 계산의 double 항 순서, 곱셈/덧셈/정수 truncation, overflow cap, 초보 보너스, 레벨 제한, 레벨업 cap, 캡챠 및 실패 순서를 유지한다.
- afterCommit의 아인 차감, 혈맹 크레딧, 효과 해제, 동료 경험치 지급 등의 현재 부수효과 타이밍을 변경하거나 중복 수행하지 않는다. 실패 거래/receipt rollback에서 경험치·재화·아이템의 유실 또는 중복이 없어야 한다.
- 아인하사드 시스템, 인형/문장/아르카의 수치, 정식/커스텀 경험치 버프 자체의 존재 여부를 이번 최적화에서 임의 변경하지 않는다.

## 4. 실제 수정 후 직접 검증 — 통과해야 완료

1. 최신 전체 production Java 21 의존성 타입 컴파일. 모든 이름 변경, 스킬 상태 및 경험치 지급 호출부 참조 검사.
2. 원본/개선판 실제 메서드 실행 비교. 28개 상태 호출과 단락 평가의 조합, 각 효과 단독/중첩/해제/재시전/만료, 요리 우선순위 충돌, 계정 null, 레벨 경계, PC방, 초보, rank, 혈맹, map, combo 0/20/21, 아인 0/10000/10001/18000000/34000000 및 각 경계 ±1. 경험치 최소/최대/overflow 및 부동소수점 경계에서 지급 정수 정확히 동일.
3. 실제 사냥/자동 사냥, 개인 및 파티 보상, 컴패니언 분배, 아이템/버프 중첩, 캡챠 거부, 사망/부활, 재접속, 클래스 변경, CacheD receipt 성공/실패/replay, 효과 만료와 보상 경합. 경험치 지급량, 아인 차감량, 혈맹 크레딧, 동료 보상 및 패킷 결과를 원본과 비교한다.
4. 동일 환경에서 원본/개선안 최소 5회 A/B 반복. 0/1/10/30/60 활성 스킬, 실제 버프 조합, 보상 집중 부하 및 5000 PC 목표 시나리오. lookup count, CPU/op, allocation/op, throughput, p99, 상태 변경 비용, retained heap 및 GC를 측정한다. 보너스가 없는 NPC/PC에 추가 메모리가 발생하는지 반드시 확인한다.
5. 보상당 반복 검색 제거가 실제 성능 개선으로 이어지는지 확인한다. 개선 폭이 없거나 기존 동작 또는 메모리 목표에 불리하면 채택하지 않는다.
6. 작업자가 직접 실행한 테스트 명령·결과, 원본/개선 수치, 실제 변경 파일과 적용 커밋을 보고한다. 게임/DB 환경이 없으면 실제 Java 회귀·통합 테스트는 직접 수행하고 미검증 부분을 명시한다. 실행하지 않은 시험을 통과했다고 주장하지 않는다.

이번 커밋은 경험치 최적화 보고서만 등록한다. 실제 production 변경, 전체 빌드, 인게임 검증, 성능 실측은 아직 수행하지 않았다.

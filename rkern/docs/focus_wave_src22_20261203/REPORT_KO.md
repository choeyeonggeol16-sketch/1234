# RKern 포커스 웨이브(Focus Wave) — 첨부 SRC 동작 추출 및 이관 지시서

작성일: 2026-12-03  
범위: 포커스 웨이브만. 다른 스킬, 네트워크, NPC AI, 일반 공격 공식 및 장비 밸런스 변경 금지. 이 보고서 커밋은 생산 코드 수정본이 아니다.

## 1. 분석 기준

- 사용자 제공 `src(20261202-193326).zip`: 1,599개 ZIP 항목, CRC 검사 통과.
- SHA-256: `7ec067e2ab04438af5fa2fa60e01f66af1ccdb7ec885ebaba8480462d0ab585a`.
- CP949/UTF-8 Java 소스에서 포커스 웨이브 관련 참조를 검색하여 현재 실행 코드와 주석 처리된 구형 코드를 구분했다.
- RKern 대조 기준: [05cf4cc](https://github.com/choeyeonggeol16-sketch/1234/commit/05cf4ccfa334ac12d59ff5bc934dc0f559860180)의 정리된 패키지 구조. 이전 CGeoData 배포 브랜치의 Git 소스 트리에는 별도의 구형 포커스 필드/메서드가 남아 있으므로 혼합 복원 금지. 구현 담당자는 실제 최신 작업본 기준으로 아래 호출부를 다시 확인할 것.
- 첨부 SRC에서 확인한 구현을 이관 기준으로 한다. NC 공식 확률/본섭 실측이라고 주장하지 않는다. 첨부 파일에는 운영 SkillRates.properties 및 스킬 DB 실제 행을 확인할 수 없으므로 설정 기본값과 코드 동작을 구분한다.

## 2. 첨부 원본에서 확인한 기능

### 2.1 활성화와 확률

`src/l1j/server/server/model/L1NewAttack.java` 673~773행의 활성 코드:
- calcDamage(boolean inferno)에서 PC/NPC 대상별 대미지 계산 후 음수 대미지를 0으로 보정하고, 인페르노 처리 후 포커스 웨이브를 판정한다.
- PC 공격자, 무기 착용, 요정, 본체 버프 ID 177 활성 조건.
- getTargetId()와 상대 getId()가 다르면 대상 ID 갱신 및 1단계로 즉시 전환하고 반환한다. 이 공격에서는 확률을 굴리지 않는다.
- 동일 대상이면 현재 단계에 맞춰 1→2, 2→3, 3→1을 한 번만 판정한다. 실패하면 현재 단계 유지.
- 새 단계에는 본체 버프의 남은 시간을 넘긴다. 단계 변경으로 본체 지속시간을 갱신하지 않는다.
- L1MonsterInstance.java 435~474행: calcHit 성공 후에 calcDamage 호출. 이 몬스터 공격 경로에서는 MISS에 포커스 확률을 굴리지 않는다. calcDamage 내부에 damage > 0 조건은 없으므로 명중하였으나 대미지가 0인 경우도 원본 판정 대상이다.
- L1Attack.java 1736, 2684, 4770~4830행의 과거 포커스 웨이브 구현은 주석 처리되어 있다. 이를 실행 경로로 착각하거나 중복 이관하지 않는다.

`src/l1j/server/Config.java` 43, 581~610행:
원본 경로 ./config/SkillRates.properties 및 다음 기본값 확인.

|전환|원본 설정 키|설정 기본값|원본 실제 비교 결과|
|---|---|---:|---:|
|1 → 2|Focus_Wave_1step_Percentage|30|29%|
|2 → 3|Focus_Wave_2step_Percentage|10|9%|
|3 → 1|Focus_Wave_3step_Percentage|10|9%|
|다른 대상 → 1|없음|무조건|100%|

`src/l1j/server/server/utils/IJUtils.java` 35~38행: randomRange(1,100)은 양 끝을 포함하고 매 호출 new Random()을 생성한다. 원본의 '<'는 1~100 중 30 미만인 29개 결과만 성공시킨다.

RKern에서는 사용자가 지정하는 설정값 그대로 30%, 10%, 10%가 되도록 기존 RNG의 0~99 범위에서 '< chance' 또는 1~100 범위에서 '<= chance'를 사용한다. 이는 기존 원본의 1%p 오차를 바로잡는 명시적 차이다. 0% 절대 실패, 100% 무조건 성공.

### 2.2 스킬 ID, 단계, 시각 상태

원본 `model/skill/L1SkillId.java` 192~195행 및 `L1SkillUse.java` 228~236행:
- 본체 ID 177, 내부 단계 ID 250/119/120.
- 시전하면 본체와 1단계를 동시에 활성화.
- `skills/elf/포커스웨이브.java`, `포커스웨이브1.java`, `포커스웨이브2.java`, `포커스웨이브3.java`: 본체와 단계를 별도의 스킬/타이머로 관리하며 단계 변경 때 다른 단계 효과를 정리.
- S_SkillBrave 가속 모드는 1단 10, 2단 11, 3단 12, 본체 종료 0. 본인과 주변 PC에 전송.
- 시전/단계 적용 시 엘븐 와퍼, 댄싱 블레이즈, 샌드 스톰, 허리케인 등 중복되는 요정 가속 효과를 제거.
- 원본 L1PcInventory.java 1000~1017행은 특정 무기 착용 해제 시 포커스 본체/2·3단 효과를 제거한다. 1단 보조 효과 제거 누락 가능성이 있다. RKern에서는 기존 무기 해제 정책에 연결하여 본체 종료 하나로 단계까지 제거.
- S_OwnCharPack.java 89~103행과 S_OtherCharPacks.java 115~129행은 신규 시야 진입 패킷에도 가속 상태를 반영한다. 다만 원본의 0x10/0x11/0x12 상수(십진수 16/17/18)는 S_SkillBrave의 십진수 10/11/12와 다르므로 이 바이트를 그대로 복사하지 않는다.
- 원본 CharBuffTable.java 51~52행에는 본체와 2·3단 저장 참조가 존재한다. RKern에서는 본체만 기존 저장 정책으로 복원하고 재접속은 1단계/대상 없음에서 시작하도록 권고한다. 별도 단계 DB 행 추가 금지. 재접속 단계 초기화는 원본의 단계 복원 가능성과 다른 명시적 안전 정책이다.

### 2.3 공격속도 — 실제 중첩 동작과 상수 구분

원본 `src/l1j/server/character/action/sprite/interval/ActionIntervalDecoratorFactory.java` 21~27, 67~75행:

- FOCUS_RETARDATION=1.12, FOCUS2_RETARDATION=1.22, FOCUS3_RETARDATION=1.32.
- 각 가속은 reciprocal(1 / 배율)을 공격 딜레이에 곱한다.
- 그러나 원본 L1Character.java 896~898행의 isElfFocusWave1()은 본체 ID 177 또는 1단 보조 버프가 존재하면 true다.
- 본체는 2·3단에서도 계속 활성이고, 공격 딜레이 계산의 세 조건은 else-if가 아닌 독립 if다.
- 따라서 본체가 활성인 정상 단계에서 실제 소스상 적용되는 배율은 아래와 같다(다른 가속 제외).

|단계|개별 상수|원본 실제 공격속도 배율|기본 딜레이 1000ms 예시|
|---|---:|---:|---:|
|1|1.12|1.12 (+12%)|892.857ms|
|2|1.22|1.12 × 1.22 = 1.3664 (+36.64%)|731.850ms|
|3|1.32|1.12 × 1.32 = 1.4784 (+47.84%)|676.407ms|

개별 상수 1.12/1.22/1.32만 배타적으로 적용하면 +12%/+22%/+32%이지만, 이는 첨부 원본의 실제 동작과 다르다. 본 지시서는 **원본 동작 보존을 우선하여 1.12/1.3664/1.4784를 이관 기준**으로 삼는다. 구현 담당자는 실제 클라이언트 가속 모드 10/11/12의 프레임 및 공격 패킷 간격과 반드시 대조할 것. 중복 적용이 원본의 실수로 판명되거나 클라이언트와 불일치하면 두 배율 정책의 테스트 결과를 보고하고, 사용자 승인 후 배타 상수로 변경한다. NC 본섭의 정답이라고 단정하지 않는다.

원본 이동 딜레이 44~48행: 본체가 켜져 있으면 BRAVE_WALK_ACCELERATION=1/1.33을 적용한다. 단계마다 이동속도를 추가 증가시키지 않는다. RKern의 기존 이동 가속 및 다른 버프 합성 규칙은 유지한다.

## 3. RKern 연결 위치

아래는 실제 확인된 정리본의 기존 소유 구조다. 새 워커/큐/스킬 계층을 만들지 않는다.

|기존 파일|해야 할 일|
|---|---|
|[CAttackAction.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L497-L556)|GenerateAttackTargetData / DoAttack / OnHitTarget 공통 PC 공격 경로에서 실제 정상 명중마다 1회 포커스 전환 처리. MISS, 반사로 취소된 공격, 중복 계산, 재시도, 추가타/범위 보조 타격과 구분.|
|[L1PcInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3697-L3702)|기존 istest()와 포커스 상태 API를 명확한 이름으로 정리 검토. PC 전용 원시 필드로 단계와 직전 대상 관리.|
|[L1Character.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/L1Character.java#L2742-L2770)|기존 _focus_wave_level 및 요정 가속 해제 API를 확인. 모든 NPC에 불필요한 포커스 필드를 추가하지 말고 기존 참조 정리 후 PC 전용으로 이동 검토.|
|[CSkillInfo.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/CSkillInfo.java#L275-L281)|기존 FOCUS_WAVE 177 managed buff 등록 유지. 내부 단계 ID를 신규 스킬로 등록하지 않는다.|
|[CSkillEffectActivation.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/CSkillEffectActivation.java#L2134-L2154)|startBraveVisual에서 1단 설정 및 이전 대상 초기화. 기존 지속시간과 자원 소모/사용 조건 유지.|
|[CSkillEffectPumpEnd.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/CSkillEffectPumpEnd.java#L886-L909)|구형 포커스3단=131313 및 offFocus3 의존 관계 확인 후 확률 복귀 방식으로 정리. 별도 3단 쿨다운/자동 복귀 타이머를 중복 유지하지 않는다. 기존 저장/복원/해제 호출부까지 검증.|
|[BraveSpeedEffects.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/BraveSpeedEffects.java)|기존 FOCUS_WAVE mode 10/12 선택을 10/11/12 단계값 기반으로 정리. 다른 가속 효과 종료 시 포커스 단계 2·3을 잘못 초기화하지 않도록 한다.|
|[ActionIntervalDecoratorFactory.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/animation/intervaldecorator/ActionIntervalDecoratorFactory.java#L63-L89)|현재 THIRD_ACCELERATION 반복 곱(1.1^단계)을 위에서 확인한 참조 배율로 교체. 단계별 상수 선택 1회, 기존 다른 버프 배율 보존.|
|[SC_WorldPutObject.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_WorldPutObject.java#L1101-L1105)|기존 stage + 9 로 신규 시야 진입의 십진수 모드 10/11/12를 제공한다. 0단/버프 없음 및 단계 범위 방어.|
|[CUserEquipment.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L918-L922)|이미 remove_elf_second_brave() 호출이 존재. 별도의 무기 해제 핸들러를 복제하지 말고 포커스 본체 해제에 연결.|

## 4. 구현 방식

### 4.1 상태

기존 PC 실행 소유권 안에서 primitive 필드만 사용한다.

```java
private int lastFocusTargetId;
private byte focusWaveLevel; // 0: 미활성, 1~3: 활성 단계
```

실제 최신본의 기존 필드/메서드를 재사용하되 범위가 0~3을 벗어나지 않게 한다. 다른 게임 로직이 사용하는 일반 타겟 필드는 포커스 전용 상태로 덮어쓰지 않는다. 객체 ID 재사용, 맵 이탈, 대상 제거/부활을 기존 월드 수명 식별자로 처리할 수 있는지 검토한다. 단순 ID만으로 동일 인스턴스가 보장되지 않으면 기존 generation 또는 대상 참조의 수명 검증을 재사용한다. NPC 인스턴스마다 필드·객체 추가 금지.

### 4.2 공격 전환 (의사 코드)

아래는 설계 예시이며 최신 API를 확인해 기존 클래스 안에 연결할 것. 물요정 스킬 사용 가능 여부는 기존 요정 속성/스킬 권한 경로에서 보장하고, 발동부도 클래스·버프·무기 유효성을 확인한다. 원본의 공격부에는 isElf()만 있고 물속성 직접 비교는 없으므로 임의 속성 상수나 활 전용 제한을 추가하지 않는다.

```java
// 기존 정상 공격 실행부: 유효한 PC의 실제 명중에 한 번만 호출
if (!pc.isElf() || pc.getWeapon() == null
        || !pc.hasSkillEffect(L1SkillId.FOCUS_WAVE)) {
    return;
}
if (target == null) return;

final int targetId = target.getId();
final int level = pc.getFocusWaveLevel();

if (pc.getLastFocusTargetId() != targetId || level < 1 || level > 3) {
    pc.setLastFocusTargetId(targetId);
    changeFocusWaveLevel(pc, 1);
    return;
}

final var rates = AttackSkillChanceConfig.get();
final int chance = switch (level) {
    case 1 -> rates.focusWave1Chance();
    case 2 -> rates.focusWave2Chance();
    case 3 -> rates.focusWave3Chance();
    default -> 0;
};
if (chance > 0 && (chance == 100 || GameRandom.nextInt(1, 101) <= chance)) {
    changeFocusWaveLevel(pc, level == 3 ? 1 : level + 1);
}
```

- changeFocusWaveLevel은 새 스킬 실행 객체를 생성하는 메서드가 아니다. 기존 PC 상태 변경과 기존 SC_SkillBrave 전송만 수행.
- 단계가 바뀔 때 본인에게 현재 본체의 남은 지속시간으로 SC_SkillBrave.send(pc, pc.getId(), level + 9, remainSec), 주변에게 기존 broadcastFast(..., level + 9, 0) 사용. 상태가 같으면 중복 패킷 생략 가능.
- 본체 종료와 경합한 전환은 금지한다. 기존 CCreatureController 소유 FIFO/skill pump 및 세션 수명 검사를 사용. 공격 처리와 효과 만료의 실제 실행 스레드/순서를 확인하여 상태 변경이 한 소유 실행 경로에서 직렬화되도록 한다. 새 락, Runnable, 큐, 스레드, 타이머 추가 금지.
- 원본은 대미지 계산 단계에서 호출한다. RKern의 방송 중 명중 취소 가능성 및 반격 early-return을 고려해 정상 공격의 최종 유효 명중이 확정된 기존 실행점에 연결하고 한 공격당 한 번임을 검증한다. 일반 물리 명중 후 대미지 0은 원본과 같이 허용하되, 명중 자체가 무효가 된 공격은 제외한다.
- 공격속도 변경은 다음 공격 간격부터 적용. 이미 소비한 공격 deadline 소급 변경, 지연 중 공격 재등록/중복 실행 금지.
- 첨부 원본에는 공격 중단 시간에 따른 자동 초기화가 없다. 본체 유효시간 동안 동일 대상으로 재개하면 기존 단계 유지; 타겟 변경은 1단 복귀. 3단 자동 시간 만료 대신 설정 확률에 의한 3→1을 적용.
- 시전/재시전: 1단, 대상 없음. 만료/디스펠/가속 교체/무기 해제/클래스 변경/로그아웃 시 기존 종료 경로를 사용하고 단계 0, 대상 없음으로 정리. 사망/재접속/맵 이탈은 기존 본체 수명 정책을 유지하며 이전 타겟 및 단계가 잘못 재사용되지 않도록 정리.
- 본체 스킬 177의 사용 비용/기간은 최신 RKern 스킬 데이터 그대로 유지한다. 원본 Java 코드만으로 실제 DB MP/재료/지속시간 수치를 확정할 수 없다.

### 4.3 스킬 컨피그 (필수)

RKern [AttackSkillChanceConfig.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/combat/attack/AttackSkillChanceConfig.java)의 기존 ./config/SkillChance.properties에 추가한다.

```properties
# Focus Wave (2018-style, reference SRC)
# Same target: 1 -> 2 -> 3 -> 1. Target change: reset to stage 1.
# Percent: integer 0..100.
FocusWave1Chance=30
FocusWave2Chance=10
FocusWave3Chance=10
```

- Settings record에 int focusWave1Chance, focusWave2Chance, focusWave3Chance 추가.
- current 기본값 30,10,10, reload()의 number(..., fallback, 0, 100), knownKey() 허용 목록과 모든 생성/참조 위치 동시 수정.
- 기존 전체 설정값 보존. 별도의 SkillRates.properties/FocusWave.properties 생성 금지.
- 기존 SkillChance 리로드 명령 및 AttackSkillChanceConfig.reload() 사용. 기존 명령의 정확한 이름은 최신 GM 명령 라우터에서 확인하여 운영 문서에 기록한다. 새 리로드 명령을 임의로 추가하지 않는다.
- 유효한 전체 스냅샷의 단일 volatile 교체 유지. 잘못된 숫자, 음수, 101 이상, 중복/미등록 키는 기존 규칙에 따라 전체 reload 거부 및 기존값 보존. 기존 파일에 신규 키가 없으면 코드 기본값 적용(기존 설정 호환).
- 공격당 Settings 참조 한 번 읽기, 파일 IO/Properties 조회/객체 생성/락 없음.

## 5. 구현 담당자 필수 검증

|검증|기대 결과|
|---|---|
|시전 후 첫 대상 명중|1단 고정, 대상 기록, 전환 확률 추첨 없음|
|같은 대상, 단계 1, 30%|1→2 정확히 30/100 경계|
|같은 대상, 단계 2, 10%|2→3 정확히 10/100 경계|
|같은 대상, 단계 3, 10%|3→1 정확히 10/100 경계|
|확률 실패|현재 단계 유지, 불필요한 패킷 없음|
|2·3단에서 다른 몬스터/PC 명중|즉시 1단, 추첨 없음|
|A→B→A|각 대상 교체 시 1단|
|MISS/무효 공격/미착용/비요정/버프 없음|발동 없음|
|정상 명중 대미지 0|원본과 같은 전환 조건|
|PC→NPC 및 PC→PC|정상 물리 공격마다 한 번만 판정|
|버프 중 지속시간 경과 및 단계 전환|본체 남은 시간 보존, 연장 금지|
|버프 종료·재시전·가속 교체·무기 해제|정상 해제/초기화, 과거 단계 재활성 없음|
|동일 대상 공격 중단 및 재개|본체가 유효하면 단계 유지|
|ID 재사용/맵 이탈/사망·부활/재접속|다른 인스턴스에 기존 가속 단계 잘못 승계 금지|
|주변 플레이어 신규 시야 진입|서버 단계와 일치하는 모드 10/11/12|
|0/100 설정·GM 리로드·잘못된 값|경계 및 스냅샷 교체 정책 정확|
|만료와 공격 동시 발생·공격 deadline|종료 후 부활한 단계/이중 가속/중복 공격 없음|

추가로 실제 클라이언트에서 1/2/3단 공격 애니메이션과 서버 승인 간격을 동일 변신·무기·다른 가속 조건에서 계측한다. 위 중첩 배율과 배타 배율의 차이를 반드시 보고한다. 활/근접, PC/NPC, 타겟 변경, 신규 시야 진입, 요정 다른 속성의 가속 스킬 및 진주/와퍼와 충돌 여부를 확인한다.

Java 21 전체 의존성 컴파일, 공격·가속·타이머 회귀, 통계 추첨 테스트와 실제 인게임 테스트를 실행하고 결과를 기록한다. 미실행 항목은 미검증으로 명시.

## 6. 변경 금지 및 완료 기준

첨부 팩의 L1NewAttack, IJUtils, L1SkillUse.Builder, 포커스 단계별 L1SkillController 3개, 단계별 스킬 타이머와 ID 250/119/120을 복사하지 않는다. RKern의 기존 공통 공격/스킬/속도 계산 및 기존 config reload/패킷 경로에 최소 변경으로 구현한다. 포커스 웨이브와 관련 없는 기존 동작을 변경하지 않는다. 실제 최신본에서 클래스 이름과 호출부를 재확인하고 변경 파일 및 검증 결과를 제출한다.

본 보고서는 첨부 SRC 정적 분석 및 GitHub 소스 대조 결과다. 생산 코드 변경, 실제 운영 설정값 확인, 클라이언트 실측, 통합 컴파일은 수행하지 않았다.

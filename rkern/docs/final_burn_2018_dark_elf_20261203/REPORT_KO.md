# RKern — 리마스터 이전 파이널 번(Final Burn) 다크엘프 전용 패시브 연결 누락 수정 지시서

작성일: 2026-12-03 (KST)  
범위: 파이널 번 습득·활성 확인 및 기존 물리 치명타 판정 연결. 이 커밋은 보고서만 추가하며 생산 코드는 변경하지 않는다.

## 1. 적용 사양

2018년 10월 NC 셰이프 체인지(리마스터 이전)의 파이널 번을 기준으로 한다. 리니지M 또는 리마스터 이후의 별도 스킬 개편은 혼용하지 않는다.

- 다크엘프 전용, 학습 가능 레벨 60.
- 습득한 캐릭터의 현재 HP가 최대 HP의 70% 이하이면 기본 치명타 확률에 5%p 추가.
- 80레벨부터 2레벨 간격으로 1%p씩 추가.
- 패시브이므로 별도 사용 패킷, HP/MP/흑요석 소모, 지속시간, 스킬 이펙트 타이머가 필요하지 않다.
- 기존 50레벨 기준 및 파이널 번 자체의 최대 10% 제한은 공식 2018 자료에 근거가 없으므로 제거한다. 전체 치명타 확률의 기존 안전한 범위 제한은 유지한다.

출처:
- [NC 공식 2018 셰이프 체인지 — 다크엘프](https://lineage.plaync.com/update/history/2018/181011_shapechange)
- [2018년 업데이트 공지 전재 — 학습 레벨 60 및 패시브 전환](https://www.inven.co.kr/board/lineage/3761/1550)
- [인벤 2018 클래스 케어 기사](https://m.inven.co.kr/webzine/wznews.php?game=67&idx=209550&iskin=lol&p=2)

공개 공지는 정확한 내부 수식이나 80레벨 단독 수치표, 원거리 적용 세부 범위를 제공하지 않는다. 본 지시서에서는 문구의 '80레벨부터'를 첫 증가 시점으로 해석하여 80/81레벨 +6%p, 82/83레벨 +7%p로 정한다. 근접 공격 중심으로 연결하고 원거리 및 마법 치명타는 변경하지 않는다. 이 두 항목은 구현 기준으로 채택한 해석이며 NC 바이너리로 확인된 사실은 아니다. 추가 원본 근거가 발견되면 해당 경계/범위만 조정한다.

## 2. 소스 대조 결과 — 실제 누락

확인 기준:
- [05cf4cc — 소스 구조 정리 버전](https://github.com/choeyeonggeol16-sketch/1234/commit/05cf4ccfa334ac12d59ff5bc934dc0f559860180)
- [0aa6eda — 강화 배포 브랜치](https://github.com/choeyeonggeol16-sketch/1234/commit/0aa6eda6b95d992bc8412d81eba4f30cb77ee4c3)
- [0a49372 — CGeoData 배포 브랜치](https://github.com/choeyeonggeol16-sketch/1234/commit/0a493728a45c53c2043f54bb223184c7b8b88053)

확인한 것은 각 커밋의 Git 소스 트리이며 배포 ZIP 내부와 운영 DB는 미검증이다. 구현 담당자는 실제 최신 작업본에서 동일 경로를 재확인하고 최신 코드에 최소 변경을 적용할 것. 경로 이름 차이를 이유로 과거 패키지 구조를 복원하지 말 것.

### 2.1 치명타 계산

- [정리된 L1SkillProcHelper.java 221~269행](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/combat/attack/L1SkillProcHelper.java#L221-L269)
- [배포 브랜치 L1SkillProcHelper.java 220~268행](https://github.com/choeyeonggeol16-sketch/1234/blob/0a493728a45c53c2043f54bb223184c7b8b88053/rkern/src/l1j/server/server/model/character/Attack/Helper/L1SkillProcHelper.java#L220-L268)

`isProcCritical()`의 근접 분기는 baseCri + statCri + miscCri를 합산한 후 크로우(weaponType 58)인 경우 기존 독립 합집합 확률 계산으로 바로 반환한다. 이 분기에도 일반 치명타 분기에도 finalBurnCriticalRate() 호출이 없다. 따라서 직접 확인한 공격 경로에서는 파이널 번 전용 확률이 반영되지 않는다.

기존 finalBurnCriticalRate(boolean, int, int)는 HP 정수 퍼센트를 입력받으며 50레벨 증가 및 최대 10%라는 잘못된 기준을 가진다.

### 2.2 공격 연결점

[CAttackAction.java 1596~1622행](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1596-L1622)

CAttackAction → L1SkillProcHelper.rollAllFlags() → isProcCritical() → FLAG_NORMAL_CRIT → 기존 critical GFX 및 최대 랜덤 무기 대미지 경로.

CAttackAction에서 별도로 다시 추첨하거나 직접 대미지를 배율 증폭하지 않는다. 기존 공통 치명타 플래그를 그대로 사용한다. PC→PC/PC→NPC 양쪽에서 공통 호출되는지 최신본을 확인할 것.

### 2.3 스킬 식별자 및 습득

- 기존 액티브 스킬 상수 L1SkillId.FINAL_BURN = 108과 패시브 ID 18은 다른 네임스페이스다.
- 최신 구조 [PassiveID.FINAL_BURN(18)](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/passive/PassiveID.java#L21); 이전 구조 MJPassiveID.FINAL_BURN(18). 실제 최신 enum을 사용한다.
- [PassiveLoader.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/passive/PassiveLoader.java): passive_book_mapped를 읽고 useItem()에서 기존 클래스/중복/소유권 조건, CacheD 인벤토리 트랜잭션, passive_user_info 저장, commit 후 addPassive()를 수행한다.
- [PassiveInfo.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/skill/passive/PassiveInfo.java): use_min_level 필드와 다크엘프 classType 4 매핑이 있다. 다만 확인한 PassiveLoader.useItem() 본문에는 getUseMinLevel() 검사가 보이지 않는다. 상위 호출부에 선행 검사가 있는지 추적할 것. 없다면 파이널 번 습득 경로에 60레벨 제한을 누락 없이 적용한다. 다른 스킬의 학습 정책까지 일괄 변경하지 않는다.
- 실제 운영 DB의 passive_id=18, class_type=다크엘프, use_min_level=60, skill_book_id 매핑을 확인한다. 원본 아이템 ID와 DB 행을 확인하기 전 임의 번호를 생성하지 않는다.
- 일반 마법/구형 skillId 108 직접 시전 경로와 캐릭터 선택, 재접속, 클래스 변경 시 패시브 재구성 경로도 확인한다. 이미 습득한 패시브의 호환성을 보존하고 액티브 108을 패시브 18로 혼동하지 않는다. 데이터 마이그레이션이 필요한 경우 별도 근거 및 안전한 중복 방지 정책을 제시할 것.

## 3. 최소 구현 지시

기존 L1SkillProcHelper 안에서 처리한다. 예시는 정리된 패키지의 PassiveID 기준이며, 실제 최신 API에 맞춰 타입/호출부를 확인해야 한다.

```java
private static int finalBurnCriticalRate(final L1PcInstance pc) {
    if (!pc.isDarkelf() || !pc.isPassive(PassiveID.FINAL_BURN.toInt())) {
        return 0;
    }

    final int maxHp = pc.getMaxHp();
    final int hp = pc.getCurrentHp();
    if (maxHp <= 0 || hp <= 0 || (long) hp * 10L > (long) maxHp * 7L) {
        return 0;
    }

    final int level = pc.getLevel();
    return 5 + (level >= 80 ? 1 + (level - 80) / 2 : 0);
}
```

위 함수는 이미 습득한 패시브의 발동 조건을 처리한다. 60레벨은 공식 학습 제한이므로 습득부에서 검증한다. 레벨 하락 후 기존 패시브 비활성화 여부는 기존 서버의 전체 패시브 정책을 확인해 그대로 적용하고 임의로 삭제하지 않는다.

근접 치명타 분기에서만:

```java
chance = baseCri + statCri + miscCri;
chance += finalBurnCriticalRate(pc);
// 반드시 크로우 합집합 계산 및 early return 전에 반영
```

- hp * 10 <= maxHp * 7을 long으로 비교하여 정수 퍼센트 절삭에 따른 오발동 및 곱셈 오버플로를 방지한다.
- 이도류 더블 대미지 추첨, 더블 브레이크, 버닝 스피릿츠, 크로우 무기 치명타 독립 합성, 기존 RNG, 후속 대미지 계산, 기존 패킷 동작을 유지한다. 크로우의 최종 합성 확률은 기존 방식 그대로이며 캐릭터 확률에만 보너스를 더한다.
- 파이널 번 때문에 랜덤 호출을 추가하거나 일반 치명타를 별도 재추첨하지 않는다.
- 다크엘프 여부를 먼저 검사하여 다른 직업의 패시브 조회 및 HP 조회를 생략한다. 직업이 다크엘프가 아니면 저장 오류/클래스 변경으로 ID 18이 남아 있어도 발동 금지.
- 새 클래스, 타이머, Runnable, 스레드, 컬렉션, 락, per-PC 캐시/필드를 추가하지 않는다. 공격 시 DB 조회 없이 기존 메모리 상태를 읽는다.
- HP 변동 후 다음 공격 즉시 활성/비활성 전환. 치명타 스탯에 영구 누적하거나 회복 시 수동 차감하는 방식 금지.

## 4. 구현 담당자 필수 검증

### 4.1 결정적 경계 테스트 (확률값 직접 검사)

|조건|기대 추가 확률|
|---|---:|
|다크엘프, 미습득, HP 60%|0%p|
|다른 7개 직업, ID 18이 강제 등록된 상태|0%p|
|다크엘프, 습득, 60/79레벨, HP 70%|5%p|
|80/81레벨, HP 70%|6%p|
|82/83레벨, HP 70%|7%p|
|84/85레벨, HP 70%|8%p|
|90레벨, HP 70%|11%p (기존 잘못된 10% 상한 제거)|
|HP 699/1000, 700/1000|레벨별 보너스 적용|
|HP 701/1000, 709/1000, 1000/1000|0%p|
|HP 0 또는 최대 HP 0|0%p|
|HP 70% → 회복으로 초과 → 다시 이하|적용 → 0 → 재적용|
|원거리/마법 치명타|기존값 유지|

### 4.2 실전 및 회귀 테스트

1. 59레벨 다크엘프의 스킬북 학습 거부, 60레벨 정상 학습, 타 직업 거부 및 아이템 보존. 중복 학습 차단. 저장 실패 시 스킬북 소모/패시브 반영 금지. 정상 commit 후 재접속 시 유지.
2. PC→PC와 PC→NPC에서 크로우, 이도류, 기타 기존 근접무기 각각 동일 경로 확인. 기존 크로우 합집합 수식 예: 캐릭터 치명타 10%, 무기 30%면 37%; 파이널 번 +5%p 적용 후 캐릭터 15%, 합성 확률 40.5%. 독립 무기 확률이 변경되지 않아야 한다.
3. 이도류의 더블 대미지 및 일반 치명타 동시 발동, 기존 더블 브레이크·버닝 스피릿츠, 크리티컬 표시 및 대미지 계산 회귀 확인. 미습득/HP 초과/타 직업의 입력 조건에서 수정 전과 같은 결과 및 RNG 호출 순서를 검증.
4. 클래스 변경, 변신, 재접속, 캐릭터 사망/부활, 최대 HP 변경 직후 조건 재판정 확인. 패시브 중복 누적 금지. 구형 액티브 파이널 번의 별도 HP/MP 소모 공격이 남아 있으면 2018 사양과 충돌하는지 확인.
5. 실제 운영 팩의 DB 매핑/스킬북을 사용한 인게임 테스트 필수. 확률 테스트는 고정 입력 및 경계 검증과 충분한 반복 추첨을 분리하고 표본수/신뢰구간을 남길 것. Java 21 전체 의존성 컴파일 및 관련 공격 회귀 테스트 결과도 기록할 것.

## 5. 변경 제한 및 완료 기준

원칙적으로 L1SkillProcHelper.java 한 곳에 공격 연결 및 수식을 수정한다. 습득·구형 직접 시전·DB 매핑에 실제 문제가 확인된 경우에만 필요한 기존 파일/데이터를 추가로 변경한다. 네트워크, NPC AI, 다른 직업 밸런스, 일반 치명타 공식, CacheD 트랜잭션 구조는 변경 금지.

최신 사용자 소스 기준으로 실제 변경 파일과 테스트 결과를 명시한다. 이 보고서는 소스 정적 확인 및 공개 사양 검토 결과이며, 코드 구현·컴파일·실제 인게임·운영 DB 검증 완료를 의미하지 않는다.

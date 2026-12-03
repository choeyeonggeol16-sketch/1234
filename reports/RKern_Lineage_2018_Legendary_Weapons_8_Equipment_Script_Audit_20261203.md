# RKern — 2018년 말 전설(집행급) 무기 8종 기본·강화 옵션 복원 및 텍스트 옵션표 검증

작성일: 2026-12-03 KST. 사용자 승인 범위: 2018년 말 한국 리니지 PC 본서버의 집행급 8종을 기준으로 기본 피해·명중·추타·특수 적중·치명타·SP·리덕션 무시·강화 옵션을 맞춘다. **가이아 이블 트릭, 크로노스 HP 흡수, 붉은 그림자의 이도류 홀드는 제외한다.** 이번 커밋은 구현 담당자에게 전달하는 보고서만 추가한다.

## 1. 기준 자료 및 제한

- 현재 생산 소스: [2035cb798e4b71a479623a952c5de031ca4caa40](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40), rkern/release-20261203-npcmaker-reload-fix. 최신 관련 release 목록 및 해당 소스에서 실제 두 텍스트와 소비 경로를 확인했다. 이후 통합 릴리스가 존재하면 그 최신본을 먼저 확인한다.
- S1: [2017-05-24 라스타바드 폐허 외 라이브 업데이트 공지](https://www.inven.co.kr/board/lineage/3761/1387). 8종 기본 수치와 강화 보너스의 기준.
- S2: [2017-11-15 내성/적중 개편 공지](https://www.inven.co.kr/board/lineage/3761/1455), [보존 기사](https://www.mk.co.kr/news/sports/8052579). 기술/정령/용언/공포 적중 최종 분류와 추가 옵션.
- S3: [2019-10-30 클래스 케어](https://www.inven.co.kr/board/lineage/3761/1761). 집행검, 타이탄, 붉은 이도류 변경 전→후 수치의 직접 교차검증. 2019년 이후 상향은 적용하지 않는다.
- S4: [2022-11-02 전설·신화 무기 리뉴얼](https://m.inven.co.kr/board/lineage/3761/2109). 바람칼날 STR/CHA/모든 적중/근치, 집행검 추타22 및 +6 추가 강화 보너스 등의 후대 혼입 방지 근거.
- S5: [2015년 최초 8종 소개](https://www.gamechosun.co.kr/webzine/article/view.php?no=129318). 당시 가이아 이블 트릭, 크로노스 흡수, 붉은 이도류 홀드의 존재 근거. S1에 이 세 효과가 명시되지 않으며 사용자가 이번 복원에서 제외하도록 지시했다. 정확한 삭제 날짜가 증명된 것은 아니다.
- S6: [2017-05-17 요정 클래스 케어](https://www.inven.co.kr/board/lineage/3761/1382). 가이아 관통 제거/원거리 치명타 도입 및 무형 화살 2/2 확인.
- 2017 두 라이브 공지와 후대 변경 전 수치를 합성한 2018 목표값이다. 2018 모든 주간 패치, 2018년 말 아이템 원본 덤프 및 비공개 발동률은 완전 확보하지 못했다. 2018년 중 해당 옵션의 별도 변경이 확인되면 근거를 기록하고 정정한다. 실제 운영 DB, 완전한 통합 컴파일, 인게임 수치 검증은 아직 수행하지 않았다.
- **범위 금지:** 다른 무기, 축복/기간제/커스텀 ID, 강화 성공률·기존 아이템의 강화값, 일반 스킬 밸런스, 방어구 발동 이관, NPC/네트워크/CacheD 공통 구조를 무단 변경하지 않는다. 실제 아이템 DB의 ID/name/class/type과 variant 의미 확인 후 본품 8종만 수정한다. 전체 무기 발동 로더 교체는 다음 별도 작업이다.

## 2. 2018년 기준 목표 옵션표

S1 기본값에 S2의 적중 변경을 적용했다. E=실제 강화 수치(0 이상). 기본 피해와 추가타격은 별개의 항목이다. 원본 공지의 강화당 대미지 +2는 총 무기 강화 대미지 증가량이며 기존 일반 강화 +E에 다시 +2E를 더하는 뜻이 아니다. 실제 표시/피해 산식을 검증한다.

| 대상 무기 (RKern ID 후보) | 소/대 기본 | 기본 추가타격/명중 | 기본 기타 옵션 | 강화 +1당 목표 증가 |
|---|---|---|---|---|
| 진명황의 집행검 61 | 35/44 | +20/+12 근거리 | STR2, 기술 적중7, 근치1% | 무기 피해2, 기술 적중1, 근치1%p |
| 바람칼날의 단검 12 | 24/16 | +10/+13 근거리 | HP100, HP 흡수 | 무기 피해2 |
| 수정 결정체 지팡이 134 | 15/10 | +4/+13 근거리 | INT2, SP7, 마법 적중2, 라이트닝 스트라이크 | 무기 피해2, SP1, 마법 적중1, 발동률1%p |
| 붉은 그림자의 이도류 86 | 32/22 | +12/+10 근거리 | STR1, 정령 적중5 | 무기 피해2, 정령 적중1 |
| 가이아의 격노 202011 | 28/26 | +17/+8 원거리 | DEX3, 정령 적중2, 리덕션 무시9, 원치1%, DR2 | 무기 피해2, 정령 적중1, 리덕션 무시1, 원치1%p |
| 히페리온의 절망 202012 | 33/33 | S1 별도 추타/명중 없음 | INT3, SP2, HP100, 용언 적중7, 마치1%, 다크 미티어 | 무기 피해2, SP1, 용언 적중1, 마치1%p, 발동률1%p |
| 크로노스의 공포 202013 | 34/26 | +19/+10 근거리 | STR2, 용언 적중7, 근치1% | 무기 피해2, 용언 적중1, 근치1%p |
| 타이탄의 분노 202014 | 37/40 | +13/+4 근거리 | STR2, 공포 적중2, 근치1%, 타이탄 HP 발동 구간+5%p | 무기 피해2, 공포 적중1, 근치1%p |

ID는 현재 텍스트 및 기존 분류에 기반한 이관 대상이며 실제 weapon 테이블의 이름/템플릿 identity로 확정할 것. 히페리온 기본 추타·명중의 별도 값이 공지에 없다는 이유로 다른 키링크 계수/기존 무기 타입을 삭제하지 않는다. 바람칼날 흡수량, 수정 지팡이/히페리온의 기본 마법 발동률·피해량·GFX는 비공개 또는 미확인이다. 허위 NC 수치 생성 금지. 붉은 이도류의 통상 이도류 더블은 홀드와 다른 기능이며 2019 더블 발동률 상향만 제외한다. 실제 2018 무기별 고유 double_dmg_chance 근거는 별도 확인한다.

## 3. 실제 RKern 텍스트 수정 대상

- [equipment-base.txt](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/equipment-base.txt): 기본 무기 옵션(576개 정의). 본품 8개 행만 변경. 다른 필드 및 아이템 종류/직업/강화 안전수치/무게/재질 등은 해당 근거 없이 덮어쓰지 않는다.
- [equipment-options.txt WEAPON 섹션](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/equipment-options.txt#L12-L168): 추가/강화 옵션. 문법은 inclusive enchant range, STAT:base:perEnchant. 각 기여는 base+E*slope. 여기에 기본 옵션을 다시 넣으면 중복되는 구조다.
- 기본값의 모든 숫자와 현재 추가 옵션의 실제 적용값을 합산한 뒤 정정한다. ID 14012/14061/14086/14134, 2202011~2202014, 617/11121 및 다른 variant는 현행 의미를 확인하기 전 함께 수정 금지. 특히 202011과 2202011의 공용 프로필은 분리하여 본품만 변경한다.

### 3.1 확인된 현재 값 (직접 읽은 base/script)

| ID | 현재 equipment-base 값 | 현재 equipment-options 값(0강 또는 E≥0) | 조치 |
|---:|---|---|---|
| 61 | 35/46, 추타22, 명중15, STR2, 근치1%, 저지먼트 블로우 표기 | 기술 적중8+E, 근치1+E | 35/44,20,12, STR2; 기술7+E, 근치 총1+E. 근치 중복 base1+옵션1 제거 |
| 12 | 25/19, 추타10, 명중15, STR1/CHA1, HP100, 윈드 포스 표기 | E≥1 모든 적중 E | 24/16,10,13, HP100, 2018 없는 STR/CHA/모든 적중·윈드 포스 표기 제거 후보; HP 흡수 유지/검증 |
| 134 | 23/21, 추타4, 명중13, INT2, SP8, 라이트닝 스트라이크 | SP7+E, 마법 적중2+E | 15/10,4,13, INT2, 총 SP7+E. 기본 SP와 옵션 SP 중복 제거 |
| 86 | 32/22, 추타12, 명중15, STR2, 더블20%, 스위프트 표기 | 정령 적중5+E | 명중10, STR1, 정령5+E 유지. 후대 double 확률 상향/스위프트 실제 2018 여부 확인; 홀드 복원 금지 |
| 202011 | 29/27, 추타17, 명중12, DEX3, 원치1%, 어스 레인지 표기 | 정령5+E, 원치1+E, 무시9+E, DR2 | 28/26,17,8, 정령2+E, 원치 총1+E, 무시9+E, DR2. 원치 중복 제거. 무형화살 유지, 이블 트릭 제외 |
| 202012 | 38/38, INT3, HP100, HPR100, 다크 미티어 | SP2+E, 용언7+E, 마치1+E | 33/33, INT3, HP100, SP2+E, 용언7+E, 마치1+E. HPR100은 S1에 없어 원본·커스텀 여부 확인 후 정리 |
| 202013 | 34/26, 추타19, 명중14, STR2, 근치1%, 페이탈 표기 | 근치1+E, 용언7+E | 명중10, 근치 총1+E, 용언7+E. 중복 제거, HP 흡수 제외 |
| 202014 | 39/42, 추타20, 명중15, STR2, 근치3% | 근치1+E, 공포3+E | 37/40,13,4, 근치 총1+E, 공포2+E, 타이탄 발동 구간+5%p 유지 |

기존 마법명 문자열 Magic_name은 표시 정보이며 실행 핸들러와 별개다. 근거 없는 2019년 이후 발동명을 지워도 실제 발동은 별도 경로에서 남을 수 있다. 본품의 활성 proc 정의와 실제 연결을 함께 감사한다. 제외한 세 효과를 다시 연결하지 않는다.

### 3.2 권장 데이터 소유권 및 예시 (구현·실행 검증 후 적용)

- 기본 근거리/원거리 치명타는 equipment-base의 melee_critical_probability/missile_critical_probability에 1을 저장하고, equipment-options의 기여를 0:E(즉 0:1)로 한다. 또는 기본값을 0으로 두고 options에 1:1을 둬도 되나 하나만 채택한다. 0강 및 +1/+5에서 최종 합이 1/2/6%가 되는지 확인한다.
- SP는 base add_sp에 7(수정 지팡이), 2(히페리온)를 둔 경우 options의 추가분은 SP:0:1이다. 반대로 base 0 + options SP:7:1/2:1 방식도 가능하나 총합을 검증한다.
- 확정된 비기본 필드는 ABILITY_PLERCE(기술), SPIRIT_PLERCE(정령), DRAGON_SPELL_PLERCE(용언), FEAR_PLERCE(공포), MAGIC_HIT, DMG_RED_IGNORE, DMG_RED, MAGIC_CRITICAL_RATE를 사용한다. 표의 전체 옵션 및 ID별 profile을 모두 바꾼다.
- 아래는 기본 근/원치 및 SP를 base에 맡기는 경우의 0강 이상 옵션 예시(강화 피해 소유권 및 마법 발동률 항목은 아직 미포함):
  - 61: ABILITY_PLERCE:7:1, MELEE_CRITICAL_RATE:0:1
  - 12: 2018 모든 적중/근치 가산 없음.
  - 134: SP:0:1, MAGIC_HIT:2:1, @SPMR
  - 86: SPIRIT_PLERCE:5:1
  - 202011: SPIRIT_PLERCE:2:1, DMG_RED_IGNORE:9:1, DMG_RED:2, BOW_CRITICAL_RATE:0:1
  - 202012: SP:0:1, DRAGON_SPELL_PLERCE:7:1, MAGIC_CRITICAL_RATE:1:1, @SPMR
  - 202013: DRAGON_SPELL_PLERCE:7:1, MELEE_CRITICAL_RATE:0:1
  - 202014: FEAR_PLERCE:2:1, MELEE_CRITICAL_RATE:0:1
- 현재 parser는 구간을 하나 선택하므로 같은 ID에 동일 구간을 중복 추가하지 않는다. 강화가 음수인 기존 아이템의 처리는 공식 음수 사양 확인 전 별도 기존 경계 정책을 유지한다. +0~+10이 역사적 강화 범위이며 +11 이상 커스텀은 운영 정책으로 구분한다.

## 4. 텍스트를 바꾸는 것만으로 끝내면 안 되는 실제 실행 결함 후보

### A. 기본 옵션과 추가 옵션 중복 합산 (확인)

[CUserEquipment.java L934~953](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L934-L953)는 base 근/원치 및 SP를 장착 시 더하고, [setWeapon L559~563](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L559-L563)는 EquipmentEnchantOptions를 추가 적용한다. 따라서 현재 base/option 조합에서 다른 장비를 제외하고도 0강 집행검 근치2%, 가이아 원치2%, 크로노스 근치2%, 타이탄 근치4%가 되는 산술 구조다. 수정 지팡이 SP는 8+7=15(다른 보너스 제외). 목표는 각각 1%, 1%, 1%, 1%, SP7이다.

[EquipmentOptionTable.java L61~80](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/EquipmentOptionTable.java#L61-L80)의 실제 구간 실행, [EquipmentEnchantOptions.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/EquipmentEnchantOptions.java)의 장착/해제/강화 delta/툴팁을 재사용한다. 기존 전체 텍스트 옵션 아키텍처를 재작성하지 않는다.

### B. 강화당 피해 +2의 실제 산술

[CAttackAction.java L912~921](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L912-L921)에서 WeaponAddDamage의 기본+DB 보너스와 _weaponEnchant를 별도 취득한다. L1680의 C는 기존 E이고 L1737~1739의 무기 피해 계산에 들어간다. 키링크도 L1572에서 E를 더한다. 기존 +E 위에 무기 피해 +2E를 추가하면 +3E가 된다.

2018 목표는 해당 무기 강화 기여 총 +2E이며, 일반 무기 +E는 그대로 유지한다. 필요한 추가 +E는 무기 파트의 기존 정수 산술로 합산하고 weaponCore, 이도류 더블/더블브레이크, 키링크의 MR/배율 단계 및 툴팁과 일치시킨다. 캐릭터 전역 MELEE_DAMAGE_UP/BOW_DAMAGE_UP로 단순 이전하면 E의 피해 위치와 다른 무기 공격/더블 배율이 바뀔 수 있으므로 실제 계약을 검증한다. 가능하면 기존 스크립트 문법으로 소유권을 명확히 하고, 필요 최소한의 해당 무기 정의 필드만 추가하는 방안을 비교한다. 전역 강화 배율 변경 금지.

[WeaponAddDamage.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/datatables/WeaponAddDamage.java)는 weapon_damage 또는 legacy weapon_damege의 추가 명중/피해를 합산한다. 운영 DB에서 본품 8종의 실제 행을 조회하고 base와 중복되는 값만 정리한다. 신규 per-hit SQL/객체/맵 금지.

### C. 마법 치명타 — 히페리온의 실제 키링크 발동 누락 후보

[ItemStat.java L54~61](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/ItemStat.java#L54-L61)는 BASE_MAGIC_CRITICAL과 MAGIC_CRITICAL_RATE를 각각 다른 누적 필드에 적용한다. [L1Character.java L298~305/L2696~2702](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/L1Character.java#L298-L305)에서 두 getter가 분리돼 있다.

현재 히페리온 텍스트의 MAGIC_CRITICAL_RATE:1:1은 [L1Magic.java L2485~2499](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/L1Magic.java#L2485-L2499)의 일반 마법 치명타에 반영되는 반면, [CAttackAction.calcKeylinkDamage L1555~1564](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1555-L1564)는 INT 기반 + getBaseMagicCritical()*Config + 마안만 읽고 get_magic_critical_rate()를 읽지 않는다. 따라서 적어도 현재 이 경로에서 해당 장비 옵션이 누락될 가능성이 있다.

키링크에 적용할 마법 치명타 옵션의 원래 계약을 확정한 후 히페리온 1+E%p가 정확히 한 번 실제 판정에 반영되는지 검증한다. 단순 두 누적기에 동시에 넣지 않는다. 기존 키링크 1.25배/일반 마법의 기존 배율/Config 적용 및 주문 치명타 경계를 보존한다. 일반 마법 버프와 모든 다른 장비의 치명타까지 전역 변경이 필요한 경우 영향 분석·별도 승인 후 진행. WType.NONE인 옵션 표시 경로도 검사하여 실제 수치와 인벤토리 툴팁/상태창 불일치를 해결한다.

### D. 가이아 리덕션 무시 — 공격자/피격자 소유권 역전 (확인)

[DamageReductionHelper.java L96~104](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/DamageReductionHelper.java#L96-L104)는 armorDr를 피격자에서 읽는 것에 더해 ignore도 targetPc.getDamageReductionIgnore()에서 읽는다. 가이아 착용자가 공격할 때 무시해야 할 값인데 피격자의 옵션으로 자신의 DR을 줄이는 것은 소유권이 반대인 실행 경로다. [ItemStat.DMG_RED_IGNORE](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/ItemStat.java#L56)는 착용자에게 부여한다. 실제 공격자의 해당 유효 옵션을 읽고 대상 armor DR 범위에서만 차감하도록 검증할 것.

예: +5 가이아 무시14, 대상 고정 armor DR20, 다른 효과 없음. 의도된 DR6, 무시 없는 공격자의 DR20, 대상만 가이아 장착한 경우 대상 자체의 DR2는 보호 옵션으로 유지되어야 한다. 무시 값이 DR을 초과해 추가 피해가 되면 안 된다. 이뮨/스킬 고정 DR/퍼센트 감쇠까지 일괄 무시하지 않는다. PC/NPC 및 근/원/마법의 적용 범위는 원본 증거에 맞춰 확정한다. 현 PC-PC 호출의 ranged 인수가 false인 경로와 NPC calcNpcDamageReduction의 직접 템플릿 DR 처리도 확인한다. NPC DR 적용 여부를 근거 없이 바꾸지 않는다. 전체 공통 DR의 무단 변경 금지.

### E. 타이탄 HP 구간

[TitanProcEngine.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/titan/TitanProcEngine.java#L20-L55)는 202014를 RING_ITEM_ID라는 이름으로 보유하고 checkEquippedcount가 1이면 +5, 2 이상이면 +10 HP 임계를 더한다. 이미 존재하는 발동 구간 경로이므로 일반 발동 확률 5% 추가로 바꾸거나 텍스트에 다시 더하지 않는다. 실제 도끼 한 개/두 개 장착 허용과 2018 중첩 규칙 및 checkEquippedcount의 실제 무기 카운트를 검증한다. 기존 라이징 및 세 타이탄(락/블릿/매직) 동작과 결정체 소비를 보존한다. 강화당 임계 +1을 새로 만들지 않는다.

## 5. 고유 마법 — 범위 명확화

- 사용자 제외 확정: **가이아 이블 트릭 / 크로노스 HP 흡수 / 붉은 이도류 홀드.** 세 효과를 새로 구현하거나 레거시 함수를 연결하지 않는다. 가이아의 구 관통 옵션도 복원하지 않는다. 다른 무기의 흡수/홀드 효과를 전역 제거하지 않는다.
- 2017 공지에 남은 바람칼날 HP 흡수, 수정 결정체 지팡이 라이트닝 스트라이크, 히페리온 다크 미티어는 기존 데이터 및 실제 정상 공격 경로의 연결을 확인한다. 두 마법의 강화당 발동률 +1%p와 강화 피해 증가를 별도로 구현·검증한다.
- 현재 [CAttackAction.java L1283~1405/L1654~1778](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1283-L1405) 일반 공격 계산과 commit 경로에서 ItemSkillModelLoader.getAtk()/L1WeaponSkill 호출을 확인하지 못했다. [WeaponSkillTable](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/datatables/WeaponSkillTable.java) 및 [ItemSkillModelLoader](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/proc/ItemSkillModelLoader.java)는 레거시로 남아 있다. 실제 다른 호출 경로/운영 DB를 확인하여 이 세 확인된 효과의 누락 여부를 판정한다. 이름이 표기된 것만으로 발동 구현 완료로 보고하지 않는다.
- 기본 발동률, 피해량/흡수량, MR/속성/GFX, 단일/광역 대상은 당시 클라/공지 및 실제 참고팩을 확인한 값만 적용한다. 미확인 값은 설정과 출처를 분리한다. 필요하다면 기존 방어구 이관 보고서의 NC TriggerSkillByAttack 구조를 후속 무기 작업에서 재사용하되 이번 전체 무기 로더 재작성은 하지 않는다. 무기 공격 이벤트에 부수 효과 중복/재귀/명중 실패 발동 금지.

## 6. 구현 담당자 필수 독립 검증

1. 실제 최신 전체 SRC SHA 및 운영 DB, script/equipment-base.txt, equipment-options.txt, 강화/weapon_damage 설정을 고정한다. 본품 8종의 이름/ID/직업/종류 및 variants를 식별한다. 기존 전체 장비 정의 파서 및 JDK21 통합 컴파일, 기존 테스트를 실행한다.
2. 본품 8종 각각 +0/+1/+3/+5/+8/+10 및 운영상 다른 강화 경계를 검사한다. base 소/대 피해, 추타, 명중, STR/DEX/INT/HP/SP, 근/원/마치, 4종 적중, DR/DR무시, +2E 무기 피해, 실제 발동률 가산 및 UI를 장착 전→후→해제에서 수치 비교한다. 예: +5 집행검 기술12/근치6%, 수정 지팡이 SP12/마법적중7, 가이아 정령7/원치6%/무시14/DR2, 히페리온 SP7/용언12/마치6%, 크로노스 용언12/근치6%, 타이탄 공포7/근치6%. 이들은 무기 단독 기여이고 캐릭터 스탯/레벨/다른 장비/축복/속성 보너스는 별도.
3. 강화당 +2E를 무기 피해의 실제 난수 최소/최대, 소형/대형, 근거리·원거리·키링크, 이도류 더블/더블브레이크, 반격의 각 실제 적용 범위에서 검사한다. 일반 공격의 E가 3배가 되거나 캐릭터 공격 보너스에 중복 추가되지 않게 한다. DB 추가 명중/피해와 weapon quality를 분리한다.
4. 장착/해제/강화 성공·실패/슬롯 변경/로그인 복원/클래스 변경/CacheD receipt 실패 후 rollback/reload·재시작. 스탯 drift/중복 가산 0건. 동일 두 스크립트에서 로드되는 실제 장착 옵션과 아이템 툴팁·상태창의 표시를 비교한다. 부호/바이트 오버플로 및 미표기 WType.NONE을 확인한다.
5. 치명타: 결정적 RNG로 0/1/100 및 정확한 강화별 p% 경계를 검증한다. 일반 근거리/원거리/키링크/주문 치명타를 각각 테스트하고 10만 회 이상 통계 시험, 무기 더블과 치명타 모션 혼동 금지. 일반 장비/버프/클래스 보너스와 중복 0건.
6. DR무시: 공격자만 가이아/피격자만 가이아/양쪽/둘 다 없음, DR0/무시 미만/같음/초과, 일반 DR/스킬 DR/이뮨/마법/원거리/PvE를 분리 비교한다. 가이아의 DR2는 방어에서만 적용되고 공격의 무시9+E는 정확한 범위에서 한 번만 적용된다. 음수 DR로 추가 피해 발생 0건.
7. 고유 발동: 바람칼날 흡수와 두 확인된 마법의 실제 PVE/PVP 발동을 독립 확인한다. 사용자 제외 세 효과의 신규 발동 0건. 기존 무형 화살, 일반 이도류 더블, 타이탄 HP 구간/촉매/반격, 모든 일반 무기 기존 동작을 보존한다.
8. 스크립트/DB diff를 본품 8종에 제한하고, 본품과 variant 공용 프로필 분리 시 variant의 기존 계산 결과가 byte/effect-equivalent인지 확인한다. 실제 인게임 검증 및 동일 조건 5회 CPU/GC/JFR/p99 비교, 신규 per-hit allocation 금지. 신규 worker/queue/전역 락 금지.
9. 결과 보고: 확정된 2018 수치/미확인 발동 파라미터/실제 수정 파일/테스트 통과·실패/운영 DB 마이그레이션을 구분한다. 운영 DB와 인게임 미검증 상태에서 완성이라고 보고하지 않는다.

**결론:** 두 텍스트 옵션표를 실제 2018년 기준으로 정리하고, 기본·강화 중복과 마법 치명타/리덕션 무시의 실행 소유권까지 검증한다. 사용자 제외 효과는 복원하지 않는다. 이번 커밋은 보고서만 추가하며 생산 소스/DB/스크립트는 변경하지 않았다.

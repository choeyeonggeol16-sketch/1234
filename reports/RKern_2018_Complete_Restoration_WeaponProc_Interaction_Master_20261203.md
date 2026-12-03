# RKern — 2018년 말 본서버 복원 최종 통합 구현 기준서 (2026-12-03)

**이 문서 본문의 최종 사용자 결정과 최신 코드 확인 결과가 이전 부록의 임시 후보/지시보다 우선한다.** 6개 선행 보고서 원문 전체를 부록으로 보존한다. 특히 이번 후속 지시인 무기 발동 마법과 장신구·인형·카운터 매직·이레이즈의 상호작용을 구현 완료 조건에 추가한다.

- 목표: 2018-12-31 한국 리니지 PC 라이브. 리니지M 및 2019년 이후 개편 제외. 기존 사용자 승인 커스텀은 별도 범위로 보존.
- 생산 기준 [e7c952474b2a8d1945ba97458a1938032f0d121c](https://github.com/choeyeonggeol16-sketch/1234/tree/e7c952474b2a8d1945ba97458a1938032f0d121c), rkern/release-20261203-legendary-native-tooltips. 이후 새 통합 릴리스가 생기면 최신 전체 SRC에서 재검증한다.
- 선행 보고서 기준 [f44f8853e6c88632589f439ea339bdf4a4740362](https://github.com/choeyeonggeol16-sketch/1234/tree/f44f8853e6c88632589f439ea339bdf4a4740362/reports). 6개 원문 재조회 완료.
- 이번 커밋은 보고서 1개 추가. 생산 Java/스크립트/DB는 수정하지 않았다. 실제 인게임 및 전체 의존성 컴파일은 미검증. 역사적 확정값/실측/참고팩/기존 DB/근사 시작값의 차이를 명시한다.

## 1. 사용자 확정 계약 — 최우선

| 항목 | 최종 계약 |
|---|---|
| 무기 발동 | 모든 2018 대상 무기를 script/weapon-trigger-skills.txt(기존 ItemScript 방식의 제안 파일명)에 데이터화. 확인값 우선, 미확인 수치는 조정 가능한 운영 근사로 분리한다 |
| +10 전용 4종 발동률 | 진싸/악몽/섬멸/태풍 +10 기준 3%, +9 이하 0%. 악몽 일본 실측 2.8%에 근거한 초기 운영값이며 나머지 3종 원본 확정값은 아님. +11 이상은 별도 근거 확인 전 3% 유지. 5.3 참조 |
| DB 제거 | 발동 스크립트 이관과 검증 완료 후 tb_itemskill_model, weapon_skill 두 테이블 및 관련 전용 로더/SQL 잔재 완전 제거 (5.1 참조) |
| 커츠·데불 | 이전 조사값 유지, 이번 근사 조정에서 제외. 커츠 기본 평균 약97(분포 미확정), 헬 파이어 16D5+40·평균88, 일본 1+E% 및 지연500ms 후보 |
| 수정 결정체 지팡이 | 이전 D 30~50은 초기 밸런스에서 제외. 120~160(평균140) 후보로 제로스 75~150(평균112.5)보다 강하게 검증. 이 범위는 본서버 확정치가 아님 |
| 히페리온 | 95~105(평균100) 근사 후보, 2021 유사 이벤트 실측을 2018 원본이라고 단정 금지 |
| 마법 치명타 | 무기별 고정 치명타율 금지. 캐릭터의 INT/직업·레벨/유효 장비·버프 기여를 중복 없이 합산. 무기 proc 성공률과 별개로 판정. 일반 발동 마법 치명타 1.5배, 기본 키링크 1.25배 계약 별도 |
| 검은빛 귀걸이 | 일반 타격과 무기 발동 마법의 유효 이벤트에서 각각 해당 발동 조건을 판정. 정상 장착 슬롯/강화별 확률/실제 피해 및 이펙트 보존 |
| 데스나이트 인형 파이어밤 및 적격 마법 인형 | 무기 발동 마법에서도 발동 가능. 일반 물리 공격·직접 주문·무기 마법의 적격 이벤트를 명시적으로 구분 |
| 늑대인간 인형 | 근거리 일반 물리 타격에서만 발동. 무기 발동 마법 이벤트에서는 절대 발동하지 않음 |
| 카운터 매직 | 카매 적용 대상 무기 마법은 실제 방어/소모/효과 적용. 물리 본타는 별개로 유지 |
| 이레이즈 매직 | 무기 발동 마법이 실제 MR을 판정할 때 기존 이레이즈 감소 MR을 사용하고 1회 해제. 빗나감/발동 실패/카매 차단으로 임의 소모하지 않음 |
| **MP 흡수 무기** | **MP 흡수 효과가 정상 발동하면 대상의 이레이즈 매직을 반드시 해제한다. HP 피해가 없거나 MR 무시형 MP 흡수여도 해제 대상이다.** 순수 MP 흡수 및 피해+MP 흡수, 다단 MP 흡수 모두 동일 계약 적용. |
| 사용자 제외 | 가이아 이블 트릭, 크로노스 HP흡수, 붉은 이도류 홀드 복원 금지. 마족/신묘 이블 트릭은 유지 |
| 표기 | 마치50(2B), 리덕션 무시97(1B), 원치99, 근치100, 타이탄102, 특수내성117~121/적중122~126은 실제 정식 숫자 opcode 사용. TEXT 우회 금지 |
| 스킬 습득 아이템 툴팁 | 정령의 수정·일반 마법서 및 모든 직업/패시브 기술서의 기존 요구 레벨·직업·단계 등 정식 정보 누락 조사 및 복원. 실제 클라이언트 검증 필수(5.4 참조) |
| 실행 구조 | NC식 기존 CCreatureTrigger/CItemTriggerSkills/CCreatureSkillMod, 현재 소유 실행 및 CIO Timing Wheel 활용. 기존 기능 보존, 신규 worker/queue/락/per-hit 객체 남발 금지 |

위 발동 연계는 사용자가 지정한 본서버 재현 목표다. 모든 세부 상호작용이 2018년 NC 서버에서 동일했다는 독립 원본 증명까지 확보하지는 못했다. 아래의 blocked/다단/동시성 세부 순서는 안전한 구현안으로 명시하고 실제 역사적 증거/인게임 실험에서 확정한다.

## 2. 최신 생산 코드 재대조 — 이전 보고서 이후 이미 반영된 부분

실제 e7c95247의 equipment-base.txt, equipment-options.txt, CAttackAction, DamageReductionHelper, EquipmentOptionPresentation, EtcItemPresentation, CItem, TitanProcEngine, CLegendaryWeaponMagic, MagicDollCombatProcs, CItemTriggerSkills, L1Character 및 GameUtils를 읽었다.

- 집행급 8종 base가 이미 24/16(바칼),35/44(집행),32/22(붉은 이도류),15/10(수결지),28/26(가이아),33/33(히페리온),34/26(크로노스),37/40(타이탄)으로 변경됨. enchant_damage_per_level=2 및 getWeaponEnchantDamage 경로 연결. 61/134/202011~202014의 중복 치명타/SP와 특수 적중 프로필도 수정되어 있음. 이전 결함을 다시 수정하지 말고 실제 최종 기여와 variant 보존을 회귀 검사한다.
- 정식 툴팁: EquipmentOptionPresentation의 writeNativeOption, configuredMagicCritical, TITAN_HP_THRESHOLD 및 EtcItemPresentation.writeCompact/NumericOption 확장이 실제 존재. 이전 텍스트 문제를 전부 미수정으로 취급하지 않는다. 클라이언트 화면과 전체 ETC 실제 출력을 검증한다.
- 가이아 공격자 DR무시: DamageReductionHelper.applyPcPhysicalDamageReductions가 공격 무기 ID/E를 받고 가이아 ranged DR무시를 계산함. legacyIgnore(피격자) 경로는 다른 옵션의 기존 계약으로 남아 있으므로 사용자 승인 없이 공통 DR을 재작성하지 않는다.
- 타이탄: TitanProcEngine.TITAN_WEAPON_ID=202014, TITAN_WEAPON_HP_THRESHOLD_BONUS=5 및 정식 102 표기 연결 확인. 개별 무기 툴팁 +5%p 유지.
- 방어구/장신구는 CItemTriggerSkill/CItemTriggerSkills 및 기존 CCreatureSkillMod 활성 상태가 존재한다. 별도 새 장비 trigger 엔진을 만들지 않는다. 최신 소스에서 할파스/회복/반격 실제 계약과 운영 스크립트를 검증한다.

### 2.1 현재 남아 있는 무기 마법 실행의 구체적 한계

[CLegendaryWeaponMagic.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/attack/CLegendaryWeaponMagic.java)는 수결지134와 히페리온202012 전용이다. 현재:
- BASE_CHANCE=5, 수결지 INT 가중2 / 히페리온 INT 가중1 후 +E.
- 기본 범위 수결지30~50 / 히페리온35~55.
- 수결지는 base+INT 계수+2E, 히페리온은 base*SP 계수+MB+INT 계수. GameUtils.getAttrDamage 및 getMagicDamage 사용.
- 카매 확인 후 GetMDefendAndConsumeErase를 호출한다. 캐릭터 마법 치명타 추첨이 없다.
- [CAttackAction.java L2103~2140](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L2103-L2140)에서 normalAttack && nDamage>0 조건으로 발동 마법을 계산하여 nDamage에 더한 뒤 기존 피해 commit을 수행한다. 이 흐름에는 별도 검은빛 귀걸이/인형의 무기 마법 이벤트 판정이 없다.

따라서 기존 CLegendaryWeaponMagic의 실제 성공 경로를 일반화할 때 임시 하드코딩을 신규 스크립트 공통 실행으로 이관한다. 이 두 무기의 기존 활성 기능을 삭제한 상태로 배포하지 않는다. base/강화/툴팁 수정과 일반 공격/키링크 피해 공식은 별도 책임 유지. 기존과 신규 발동 경로 이중 실행 금지.

## 3. 무기 마법과 귀걸이·인형의 연계 (신규 필수)

### 3.1 현재 소스 근거

- [CItemTriggerSkills.java L162~183](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/CItemTriggerSkills.java#L162-L183): bonusPhysicalHit(owner)는 활성 BONUS_PHYSICAL_DAMAGE 종류를 순회하여 각 장착 귀걸이의 발동 확률을 계산하고 피해/이펙트를 long에 pack한다. [CAttackAction.java L1795~1799](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1795-L1799) 물리 피해 계산에 연결. 현재 무기 발동 마법에는 호출 없음. 기존 검은빛 귀걸이 일반222340/축복222341의 활성 데이터와 강화 조건, 실제 장착 identity를 사용.
- [MagicDollCombatProcs.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/ItemSkill/Doll/MagicDollCombatProcs.java): applyOnHit(attacker,target,damage,meleePhysicalHit)는 활성 combatProcDoll 하나와 Config를 읽음. DEATH/BLACK은 melee 조건 없음, WOLF만 meleePhysicalHit=false에서 반환. 기존 CAttackAction L1338에서 일반 hit 계산 후 한 번 호출되고 CLegendaryWeaponMagic의 추가 피해에는 호출되지 않음.
- 현재 DEATH/BLACK의 이레이즈 직접 해제 및 별도 MR 조건 치명타는 인형 고유 기존 로직이다. **무기 마법 캐릭터 마치와 인형의 기존 발동 피해 보너스/치명타를 혼동하지 않는다.** 인형 공식 자체를 바꾸려면 별도 본서버 자료와 사용자 승인 필요.
- [GameUtils.java L394~401](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/GameUtils.java#L394-L401)는 COUNTER_MAGIC 제거와 10702 이펙트 전송.
- [L1Character.java L2340~2346](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2340-L2346)는 이레이즈 상태의 MR을 반으로 읽기만 한다. [L2430~2439](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2430-L2439)의 GetMDefendAndConsumeErase는 반감 MR을 반환하고 ERASE_MAGIC 제거 및 아이콘55 해제. 이미 읽고 또 MR 반감을 적용하면 안 된다. 주석 '25%'가 남아 있지만 실제 산술은 /2임을 주의.

### 3.2 이벤트 계약과 실행 순서

물리 본타, 키링크 기본 공격, 직접 주문 마법, 무기 발동 마법 피해, 인형/귀걸이 추가 피해, 반격·DOT를 구분한다. 기존 이벤트/원시 flag 사용. 아래 판정은 소유 실행/생명세대·대상 유효성 확인 후 이루어진다.

| 발생 이벤트 | 무기 마법 추첨 | 검은빛 귀걸이 | 데스나이트 파이어밤/적격 인형 | 늑대인간 |
|---|---|---|---|---|
| 유효 근거리 일반 본타 | 해당 무기 정의 | 기존 조건 | 기존 조건 | 기존 조건 |
| 유효 원거리 일반 본타 | 해당 무기 정의 | 기존 조건 | 기존 조건 | 불가 |
| 키링크 기본 공격 | 해당 무기 정의 | 원래 계약 검증 | 기존 적격 조건 | 불가 |
| 무기 발동 마법의 유효 피해 이벤트 | 재추첨 금지 | 별도 발동 판정 | 별도 발동 판정 | 불가 |
| 직접 주문 | 무기 proc 재귀 금지 | 기존 주문 계약 유지 | 기존 주문 계약 유지 | 불가 |
| 귀걸이/인형/반격의 생성 피해 | 연쇄 재귀 금지 | 자기·상호 무한 연쇄 금지 | 자기·상호 무한 연쇄 금지 | 불가 |

무기 마법 발생과 귀걸이/파이어밤 발동을 반드시 모두 100% 성공시키라는 의미는 아니다. 각각 실제 장착·확률·조건을 만족할 수 있도록 **판정 기회를 제공**한다. 늑대인간은 물리 본타에서 원래 확률로만 판정하고 무기 마법으로 두 번째 기회를 얻지 않는다. 원래 일반 공격의 유효 이벤트와 별도 무기 마법 이벤트를 구분하고, 같은 이벤트의 중복 호출을 금지한다. 다단/광역마다 별도 판정인지 proc 전체당 1회인지는 2018 근거 및 검증으로 결정한다. 초기 안전안은 무기 proc당 각 적격 연계 효과 1회, 다단의 매 타격 재귀 호출 금지; 사용자 기대와 원본 자료에 따라 명시적으로 조정한다.

1. 본타 및 무기 장착/identity/대상 생명세대/맵/거리/보호 조건 검증. 본타의 기존 귀걸이·인형 판정을 유지한다.
2. 무기별 발동률을 한 번 추첨. 발동 실패 시 추가 마법·연계 판정·카매/이레이즈 해제 없음.
3. 무기 마법의 실제 피해 시점(즉시/지연/다단)에서 target admission 확인. 해당 정의가 카매 차단 대상이면 기존 카매를 1회 소모하고 그 마법 피해를 차단. 카매가 막은 proc에서는 이레이즈를 추가로 소비하지 않는 것을 안전한 기본안으로 채택한다. 무기 마법이 차단돼도 본타 및 본타에서 이미 정당하게 발동한 효과를 취소하지 않는다. 차단된 마법에서 별도 인형/귀걸이가 새로 발동하는지 원본 미확인; 초기에는 무기 마법의 유효 피해 이벤트에서만 연계 판정.
4. 무기 마법이 MR 적용 대상이면 기존 GetMDefendAndConsumeErase 등 동일 역할의 원자적 소모 경로를 사용해 유효 MR을 얻는다. 기존 이레이즈 반감(/2), 실제 효과 제거 및 패킷은 정확히 1회. 사망/취소/반사/지연 만료로 무효인 마법은 소비하지 않는다. MR 무시형/흡수/상태 발동의 이레이즈 소모 계약은 종류별로 구분한다. 단, MP 흡수는 아래 3.2.1의 사용자 확정 계약에 따라 MR 적용 여부와 무관하게 정상 발동 시 이레이즈를 해제한다.
5. 스크립트의 피해 난수/INT/SP/속성/MR/MD/DR 및 캐릭터 고유 마치 산식을 적용. 기존 이뮨/스킬 DR/아이템 피격효과가 중복 적용되지 않게 한다. 마법 피해를 일반 물리 타격인 것처럼 재분류하지 않는다.
6. 실제 유효 무기 마법 이벤트에서 검은빛 귀걸이 및 적격 마법 인형을 각 정의로 판정. WOLF에는 물리 근접 flag를 절대 전달하지 않는다. 귀걸이 추가20과 인형 피해는 기존 고유 효과 계산으로 유지하고 무기 마치 1.5배를 묵시적으로 전파하지 않는다. 데스나이트 파이어밤/흑장로/기타 인형의 실제 2018 적격 범위는 원본 정의 확인. 별도 카매·이레이즈 계약을 갖는 인형 마법은 같은 처리로 두 번 소비하지 말고 정당한 별도 마법 이벤트로 분류한다.
7. 본타/무기 마법/추가 피해가 실제로 허용된 시점에 기존 HP·MP 원자적 commit, death claim, 상태 갱신, 이펙트 전송. nDamage에 합쳐서 1회 commit하는 현재 방식의 장점은 보존하되 원래 마법 vs 물리 피해별 분류/감소/반격/피격 proc 계약을 깨지 않는다. 시전자와 대상의 동시 타격에서 같은 카매/이레이즈를 두 실행이 함께 소모하지 않도록 실제 기존 소유자·원자 처리 검증. 실패 시 가짜 성공 이펙트 금지.
8. 모든 이벤트에서 source kind/depth 또는 기존 primitive flags로 자기 발동 재귀 차단. 별도 worker/queue/전역 lock 및 매 공격 이벤트 객체 생성 금지. 장착 상태의 기존 활성 배열/공유 정의, 기존 owner와 Timing Wheel 재사용.

### 3.2.1 MP 흡수 무기 — 이레이즈 매직 해제 필수 (사용자 추가 확정)

- 모든 MP 흡수 무기에 적용한다. 마나의 지팡이, 강철 마나의 지팡이, 마력의 단검, 악마왕의 지팡이, 마족/신묘 이블 트릭 및 기타 실제 MP 흡수 정의/축복·변형 ID를 전수 매핑한다. HP 흡수만 있는 무기를 무조건 포함하지 않는다.
- 순수 MP 흡수의 HP 피해 반환값이 0이어도 정상적인 MP 흡수 발동은 독립된 유효 이벤트다. MR 계산을 하지 않는 흡수형이라는 이유로 이레이즈 해제를 건너뛰면 안 된다. 실제 MR 계산이 필요한 경우 이레이즈 적용 MR을 한 번 취득한 뒤 해제한다. MR 비적용형은 기존 이레이즈 해제/아이콘 제거 경로만 이용하고 흡수 산식에 MR을 강제로 추가하지 않는다.
- 최신 [Atk_MPDrain.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/proc/model/attack/Atk_MPDrain.java)는 MP를 직접 차감/회복하며 HP 피해 0을 반환한다. 일부 ID의 GetMDefendBySkill은 이레이즈 적용 MR을 읽지만 이레이즈를 제거하지 않는다. [Atk_MPDrainAndGet.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/proc/model/attack/Atk_MPDrainAndGet.java)는 is_magic 분기만 GameUtils.getMagicDamage에 진입한다. 비마법 분기는 직접 난수/흡수를 처리하므로 이레이즈 해제를 보장하지 못한다. 기존 코드의 직접 MP get/set 또는 선행 이펙트 송신을 그대로 복제하지 않는다.
- 신규 스크립트의 drainMode=MP 계열에는 eraseMode=CONSUME_ON_EFFECT(의미상 이름)를 필수 계약으로 둔다. 정상 발동 시 이레이즈 상태 제거/아이콘 해제를 정확히 한 번 수행한다. 실제 이름은 기존 파서/활성 정의와 통일. 중복 MR 반감 및 해제 패킷 금지. 확률 실패, 잘못된 대상, 취소, 보호, 해당 무기의 카매 차단 등 유효하지 않은 발동에는 소비하지 않는다.
- **검증 필수:** 순수 MP 흡수(HP 피해0), 추가 피해+MP 흡수, MR 적용형/무시형, 다단 MP 흡수, 대상 이레이즈 유무, 카매+이레이즈 동시, 여러 공격자의 동시 흡수, 시전자 MP 최대, 대상 MP0 및 극소량. 대상 MP0에서 성공 발동 자체를 해제로 인정하는 세부 원본 계약은 아직 미확인이다. 기본 구현 후보는 발동이 실제 성립하면 해제하며, 흡수량이 0이라도 판정 경로를 무조건 생략하지 않는 것이다. MP 차감/회복의 원자성, 초과 회복/음수 MP 방지 및 기존 1회 해제 보장.
- 이 항목은 사용자 확정 구현 요구다. 위 세부 경계의 실제 2018 NC 동작은 별도 실측한다. 이전 부록의 일반적인 MR 판정 시에만 이레이즈를 소모한다는 설명보다 이 MP 흡수 계약이 우선한다.

### 3.3 필수 재현 테스트

- 검은빛 일반/축복 강화별 확률, 장착 해제/2개 슬롯/동일 ID 다른 아이템. 강제 RNG로 일반 본타만 성공, 무기 마법만 성공, 양쪽 성공, 모두 실패를 분리. 각 이벤트의 횟수/피해/GFX가 정확해야 한다.
- 데스나이트 인형 파이어밤: 근/원거리 본타와 무기 마법, 키링크에서 적격 판정. 흑장로/기타 적격 인형과 기존 수치 보존. 늑대인간은 근거리 물리 1회만, 동일 타격의 weapon magic 0회, 원거리/키링크/주문 0회. 발동 마법과 인형 공격이 서로 계속 발동하지 않는다.
- 카매 없음/있음, 이레 없음/있음, 둘 모두, 발동 실패, 보호·무적·죽음, 마법 피해0, 저항·명중·지연. 카매+이레가 있는 대상에서 카매가 해당 마법을 막으면 이레 유지(초기안); 다음 실제 MR 적용 마법은 반감 MR을 1회 읽고 이레 해제. 카매 한 번 소모, 아이콘·이펙트 중복0. 동일 발동이 MR 감소를 두 번 사용하지 않는다.
- 3단 체이서/광역/지연: 같은 proc의 후속 타격, 여러 대상, 시전자 및 대상 사망/로그아웃/재접속/맵 이동, weapon 교체. 기존 범위/재발동 간섭과 실제 발동 수 검증. 다단 원본 계약 확정 전 임의로 세 번 추가 귀걸이·인형 판정하지 않는다.
- PC↔NPC, 카배·타이탄·인페르노·모탈 바디, 발라카스 치명타, 이뮨·루시퍼·마안, 피격 파푸/린드/할파스/확률 DR, 죽음·흡수·회복 경계. 2명 이상 동시 공격으로 카매/이레 정확히 한 번, HP lost update/이중 사망/중복 효과 0.
- 결정적 RNG 및 10만회 확률/피해 회귀, 실제 2018 계열 무기와 인형/귀걸이 조합의 인게임/패킷 검증. 일반 정상 공격 및 기타 기존 아이템 회귀.

## 4. 데이터 이관 및 초기 피해 기준

부록 A의 4·8·9절을 함께 읽고 최신 9절 근사 범위를 우선한다. D/R 값과 역사적 실측을 분리한다. DICE(정확한 난수 합), RANGE(근사 균등범위), PHYSICAL_DRAIN, MAGIC_DRAIN, SP_SCALE, STATUS, FIXED, AREA, MULTI_HIT 등 실제 타입으로 정의하고 하나의 산식으로 모든 무기를 억지로 계산하지 않는다. 기존 2016 SpellDamageFormula의 적용 범위와 2015 연구의 차이는 부록 A 기준으로 검증한다. 무기별 확률, 강화 원점, 피해/난수/속성, 마치 허용, MR/카매/이레, 발동 지연/다단/쿨타임, 귀걸이·인형 연계 적격 여부, GFX/표시를 데이터에서 조정할 수 있어야 한다. 소스 변경 없이 스크립트로 밸런스 조정 가능하도록 한다.

최신 equipment-base.txt에서 비어 있지 않은 Magic_name 문자열을 실제 재집계한 결과 161개 ID, 67종 문자열이다. 아래는 **표기 감사 인벤토리이지 실제 2018 발동 확정 목록이 아니다.** 빈 문자열, 흡수/마법명 표기 없는 특수 발동, 무기 DB의 숨은 정의까지 추가 join이 필요하다. 2019 이후 효과/이벤트/variant/커스텀을 분리하고 사용자 제외 3종은 복원하지 않는다.

| 현재 표시명 | ID 목록 |
|---|---|
| 플라즈마 | 7, 35, 48, 73, 120, 156, 174, 175, 9000, 9001, 9002, 9003 |
| 커스 포이즌 | 44 |
| 사일런스 | 47 |
| 라이트닝 스트라이크 | 54, 134, 283, 294, 543, 619, 14134, 505002, 505005, 7000134 |
| 헬 파이어 | 58, 625, 203003 |
| 헬 미티어 | 60 |
| 드래곤의 일격 | 66 |
| 리벤지 | 76, 626 |
| 디지즈 | 105, 147, 1010, 1011, 1012, 1013, 1014, 505013, 70002319, 70002320, 70002321 |
| 콘 오브 콜드 | 121 |
| 레이징 이럽션 | 124 |
| 엘븐 애로우 | 191 |
| 미티어 | 203 |
| 홀드 | 204, 544, 505008, 7000086 |
| 문라이트 이럽션 | 205, 101138 |
| 펌프킨 락 다운 | 256 |
| 블레이즈 쇼크 | 307, 308, 309, 310, 311, 312, 313, 314, 7000214, 7000215, 7000216, 7000217, 7000218, 7000219, 7000220, 7000221 |
| MP 흡수 | 315, 602 |
| HP 흡수 | 317, 540, 545, 203020 |
| 필살 | 318 |
| 낙뢰 | 319 |
| 디스인티그레이트 | 321, 324 |
| 미티어 스트라이크 | 322, 325, 326, 327 |
| 아이스 미티어 스트라이크 | 323, 328 |
| 천둥번개 | 329 |
| 테베 체이서 | 506, 507, 508, 509 |
| 이블트릭 | 542 |
| 다크 미티어 | 546, 202012, 2202012 |
| 일렉트릭 쇼크 | 600, 101141, 7000137 |
| 턴 언데드 | 603 |
| 콜드 체이서 | 604, 101144 |
| 다크 라이트닝 | 605, 101145, 203015 |
| 쿠쿨칸 체이서 | 614, 615 |
| 나락 | 616, 203006 |
| 크리티컬 선 버스트 | 620, 202003 |
| 악몽 | 622, 1136 |
| 이블 리버스 | 1108, 1109, 1113, 1115, 1117, 203011 |
| 이블 트릭 | 1110, 1111, 1112, 1116, 1118 |
| 아이스 이럽션 | 1119 |
| 마인드 브레이크 | 1120 |
| 베놈 블레이즈 | 1124, 1125, 101140, 7000142 |
| 팬텀 쇼크 | 1135, 101137, 7000140 |
| HP \t흡수 | 101143 |
| 발라카스의 혼 (+10~) | 123001, 123002 |
| 파푸리온의 혼 (+10~) | 123003, 123004 |
| 안타라스의 혼 | 123005 |
| 안타라스의 혼 (+10~) | 123006 |
| 린드비오르의 혼 (+10~) | 123007 |
| 린드비오르의 혼 | 123008 |
| 테이아의 일격/분노 | 123333 |
| 단테스의 일격/분노 | 123444 |
| 파아그리오의 일격/분노 | 123555 |
| 에바의 일격/분노 | 123666 |
| 아인하사드의 일격/분노 | 123777 |
| 사이하의 일격/분노 | 123800 |
| 그랑카인의 일격/분노 | 123888 |
| 실렌의 일격/분노 | 123900 |
| 웨폰 어택 | 123999 |
| 아우라키아의 일격/분노 | 124111 |
| 레져넌스 쇼크 | 202001, 7000141 |
| 섬멸 | 203017 |
| 싸울 혼 | 505010, 505012 |
| 소울 커터 | 505015, 7000223 |
| 폭풍 | 7000136 |
| 심판 | 7000213 |
| SP+1 | 7000226 |
| MP흡수 | 7000227 |

## 5. 적용 및 완료 조건

1. 최신 전체 SRC 및 운영 DB/스크립트 해시 고정. 모든 기존 무기 데이터와 실제 호출부 전수 매핑. 기존에 실제 적용된 집행급 옵션/방어구·정식 툴팁 작업을 중복 재작성하지 않는다.
2. 무기 발동의 공통 계산 및 기존 trigger 역할 연결, 기존 활성 데이터 이관, 귀걸이/인형 연계, 카매/이레이즈 및 정식 opcode, 고유 연출·다단/흡수/상태 경계. 모든 구 경로가 정상인지 확인한 후에만 전용 legacy 제거. 운영 DB 삭제 먼저 하지 않는다.
3. 부록 A~F의 검증 조건을 함께 적용하고 2018 원본 확인/실측/근사 승인/미확인 수치를 별도 표시. 불완전한 데이터를 원본 확정이라고 보고하지 않는다.
4. 전체 JDK21 컴파일, 결정적 및 통계 회귀, 실제 인게임 검증, CPU/GC/JFR/p99 및 기존 안전성 확인. 전용 worker/queue/락 추가 금지. 실제 검증 완료 이후에만 구현 완료 판정.

### 5.1 구 DB 및 로더 완전 제거 — 사용자 추가 확정 요구

**최종 목표: 발동 데이터의 스크립트 단일화. 운영 DB의 tb_itemskill_model 및 weapon_skill 두 테이블을 완전히 제거한다.** 단순히 조회하지 않는 빈 테이블을 남기는 것도 최종 완료가 아니다. 이전 방어구 단계의 무기 테이블 유지 지시는 단계적 이관 중의 조건이며, 이제 무기까지 전수 이관하는 최종 단계에서는 본 항목이 우선한다.

- 최신 운영 DB에서 두 테이블의 실제 스키마·모든 행·아이템 ID와 참조를 추출한다. 과거 백업의 tb_itemskill_model 178행 / weapon_skill 37행 / 중복 ID 30개는 당시 감사 기록이지 현재 운영 건수의 확정값은 아니다. 무기, 방어구, 장신구, 동일 ID 중복, 커스텀 및 변형 아이템을 모두 스크립트 정의/실행 책임에 매핑한다.
- 기존 ItemScript/CItemTriggerSkill 등 현재 소유 구조로 단일화한다. ItemSkillModelLoader, WeaponSkillTable, 전용 레거시 Atk_/Def_ 모델 및 SQL 조회/초기화/리로드/GM 명령/스키마 설치 파일/DB 업데이트 스크립트 참조를 전수 조사해 실제로 더 이상 필요한 호출이 없어진 것만 제거한다. L1WeaponSkill 등 클래스에 다른 정상 기능이 남아 있다면 해당 기능까지 이관 후 정리한다. 클래스 이름만 보고 공용 기능을 삭제하지 않는다.
- 검증된 새 스크립트와 기존 정상 효과 간 비교, 전체 Java21 컴파일, 실제 운영 DB 복제본의 마이그레이션·재기동·재접속·인게임 테스트를 먼저 통과한다. 검증용 백업 및 롤백 절차를 확보한다. 최종 SQL 마이그레이션에서 두 테이블 DROP을 수행하고 신규 설치 SQL에서도 삭제한다. 운영 DB에 선행 DROP 금지. 정상 동작에 필요한 다른 테이블(weapon, armor, etcitem, skills, weapon_damage 등)은 삭제 대상이 아니다.
- 삭제 후 두 테이블이 존재하지 않는 DB에서 서버 기동, 스킬 사용, 정상 공격, 무기/장신구/방어구 발동, 강화, 표기, 리로드 및 인게임 검증을 통과해야 한다. 숨은 JDBC 조회/구 테이블 fallback/중복 실행 0건. 미이관 행 0건. 사용자 제외 효과는 삭제/비활성 사유를 매핑표에 기록한다.

### 5.2 +10 전용 무기 발동 — 일본 실측 추가 정정 (2017)

사용자 요청은 참고팩 수치가 아니라 일본 실제 유저의 실측/역산이다. [2016-09-07 한국 본서버 공지 재게시](https://www.inven.co.kr/board/lineage/3761/1239), [동시기 일본 번역](https://www.lineagenews.info/article/441757326.html), [일본 명칭 대조](https://lineagewalker.blogspot.com/2016/09/jewelry-update-2.html)로 +10 발동의 존재와 명칭을 확인했다.

| 무기 | 일본 이름 / 발동 | 당시 확인 수준 |
|---|---|---|
| 진 싸울아비 대검 | 真武者の太刀 / 闘魂 | +10 조건 확인. 2018년 이전 독립 피해 실측·dice 미확보 |
| 악몽의 장궁 | 悪夢のロングボウ / 悪夢 | 2017 일본 실험에서 INT/SP에 따른 실제 피해 및 발동률 확인 |
| 섬멸자의 체인소드 | 殲滅者のチェーンソード / 殲滅 | +10 조건 확인. 2014년 +9 섬멸의 약점 노출 실험은 발동 마법 추가 이전이므로 혼동 금지 |
| 태풍의 도끼 | テンペストアックス / 奈落 | +10 조건 확인. 2018년 이전 독립 피해 실측·dice 미확보 |

**실측 원문:** [일본 데포로쥬 서버 ジュイス의 +10 악몽의 장궁 검증](https://blog.livedoor.jp/juiz_aden/archives/18280425.html), 2017년 9월 추기. 검색으로 노출된 실험 전문을 확인했으며 직접 페이지 열기에는 실패했다. 원문에 제시된 4개 조건의 표본 개수/합계와 평균을 재계산한 결과:

| 공격/대상 조건 | 마법 발동 표본 수 | 총 공격 평균 | 일반 공격 평균 | 추가 피해 추정 |
|---|---:|---:|---:|---:|
| INT12/SP9/DEX72, 상대 67 환술사 AC43 MR100, 로우풀 +32767 | 10 | 138 | 88 | 50 |
| 동일 스탯, 성향 -233 | 10 | 133.6 | 약88 | 약45.6 |
| 동일 스탯, 성향 -32768 | 5 | 123.6 | 95 | 28.6 |
| INT45/SP21, 상대 MR100 | 10 | 244 | 약75 | 약169 |

원문 첫 조건은 합계1340/평균134/추가46으로 작성됐으나 실제 나열된 10개 표본 합계는 1380이므로 평균138, 추가50으로 정정한다. 고INT 표본 평균244에서 물리 공격 약75를 제외하면 약169이며, 원문 서술인 약150은 거친 추정이다. 카오틱 발동률 표본 500회 중14회=2.8%. 표본수가 적고 고INT 조건의 기타 스탯/속성/마치/MR 경감 계수가 전부 공개되지 않아 2018년 한국의 정확한 기본 dice를 확정할 수 없다. 특히 카오틱에서 추가 피해가 적게 관측된 것은 표본 부족으로 성향에 따른 마법 피해 감소를 입증하지 않는다.

**구현 계약 정정:** 악몽을 DEX만 사용하는 물리 고정 피해로 구현하지 않는다. INT/SP 의존 발동 마법 후보로 분류하고 캐릭터 고유 마법 치명타, MR·속성·카매·이레이즈·귀걸이/인형 연계는 기존 최종 요구에 맞춰 실제 검증한다. 원문 2.8%를 근거로 +10에서 3%를 초기 설정값으로 채택한다(5.3절 우선). 정확한 강화별 기울기 및 2018 한국 적용값은 미확인. 이전 부록의 D/R 값과 STR/DEX 기반 참고팩 구현을 일본 실측 확정값으로 인용 금지. 기본 피해 범위는 원시 다이스/스탯/MR을 분리해 역검증하기 전에는 확정하지 않는다.

진싸/섬멸/태풍의 정확한 일본 실측 피해식은 일본명·약칭·과거 게시판·2018 이전 자료를 검색했으나 찾지 못했다. [후대 일본 무기표 — 진싸](https://lineage.mi-neko.com/frontier/twohandedsword/), [섬멸](https://lineage.mi-neko.com/frontier/chainsword/), [태풍](https://lineage.mi-neko.com/frontier/handaxe/)에는 발동률 각 4%가 표시되나 2026년 리마스터/프론티어 자료로서 2018 기준에 그대로 채택하지 않는다. [2024~2025년 일본 질문 게시판](https://jbbs.shitaraba.net/bbs/read_archive.cgi/game/60971/1732251729/-100)에서도 진싸의 피해 및 INT 의존 여부를 묻는 글이 확인될 뿐 정확한 피해 실험의 근거가 아니다. 나머지 세 무기의 실제 피해식은 악몽에서 복제하지 않는다. 확률은 사용자 후속 결정으로 3% 초기 운영값을 적용하며 5.3절이 우선한다. +9 이하 발동 금지, +10 이상 효과/확률/난수/스탯 의존성 및 정상 연계를 각각 검증한다.

이번 갱신은 보고서만 변경한다. DB 삭제나 생산 코드 수정은 실행하지 않았다.

### 5.3 +10 전용 4종의 3% 초기 적용 계약 및 구현 담당자 필수 검증 (사용자 후속 지시)

500회 공격 중 14회 발동(2.8%)이라는 악몽의 장궁 실측을 근거로 **+10에서 3.00%를 초기 설정값으로 채택**한다. 이전 부록의 14~17% 참고팩 발동률을 적용하지 않는다. 사용자 요청에 맞춘 4종 공통 운영 초기값이며, 2018 한국 NC의 나머지 3종 실제 확률을 확인했다는 뜻은 아니다. 정확한 2018 연말 원본 수치가 추가 확인되면 근거와 변경 전후를 명시하고 조정한다.

| 무기 | 발동 마법 | +0~+9 | +10 기준 | 발동 피해 근거 |
|---|---|---:|---:|---|
| 진 싸울아비 대검 | 싸울 혼 | 0% | 3% | 독립 피해식 미확보 |
| 악몽의 장궁 | 악몽 | 0% | 3% | INT12/SP9/MR100 추가 약50, INT45/SP21/MR100 추가 약169 |
| 섬멸자의 체인소드 | 섬멸 | 0% | 3% | 독립 피해식 미확보 |
| 태풍의 도끼 | 나락 | 0% | 3% | 독립 피해식 미확보 |

- 운영 2018 목표의 정확한 item ID와 축복/변형 ID, 강화 조건, GFX/속성/효과 명칭을 최신 equipment-base 및 운영 아이템 정의와 대조한다. 구 참고팩의 명칭이나 ID만 보고 전체 같은 종류 무기에 적용하지 않는다. 실제 +10 이상에서 활성화되는 이 네 고유 발동에 한정하며 다른 +10 무기의 독립 효과를 전역 3%로 덮어쓰지 않는다.
- +11 이상 강화당 확률 증가 기울기는 미확인이다. 첫 구현에서는 3%를 유지(추가 증가 0%p, 임시 기본값)하되 강화 단계별 스크립트 정의가 가능하도록 한다. 다른 무기의 강화당 +1%p 규칙을 무조건 공유하거나 3%+강화수치로 계산하지 않는다. 소스 하드코딩이 아니라 기존 무기 발동 스크립트/정의 체계에 설정한다.
- 공격 성공 후 적격 무기 발동 이벤트당 1회 추첨. 확률 단위는 3/100 또는 300/10000 등 기존 정수 RNG 체계에 일치시킨다. 본타의 물리 치명타·캐릭터 마법 치명타는 별도 판정이며 이를 3%와 합산하거나 치환하지 않는다. 이도류/체인소드 등 다단·약점 시스템과 재귀 발동의 중복 여부는 기존 실행 계약 및 실제 무기별 검증으로 결정한다.
- 피해: 악몽은 INT/SP에 따라 피해가 달라지는 발동 마법 모델로 설계한다. 위 두 MR100 실측점(약50, 약169)은 실제 최종 추가 피해 비교 목표이며, MR 적용 전 기본 dice 또는 모든 캐릭터의 고정 피해값이 아니다. INT와 SP가 함께 변화했기 때문에 각각의 계수·정확한 분포는 두 점만으로 식별할 수 없다. 당시 실험에 맞춰 INT/SP/MR/속성/마치/평타 차감 조건을 분리 검증한다. 진싸·섬멸·태풍도 각 무기의 개별 효과/산식을 조사·설정하고 마법형일 경우 기존 공통 마법 피해 처리와 연결한다. 근거 없이 악몽과 같은 피해식 또는 참고팩의 STR/DEX 고정 공식으로 확정하지 않는다. 미확인 피해 범위를 운영 근사로 선택할 경우 출처 수준과 사용자 승인 여부를 명시하고, 원본 복원 완료로 표시하지 않는다.
- 카운터 매직·이레이즈, 캐릭터 고유 마법 치명타, 검은빛 귀걸이·적격 마법 인형 및 늑대인간 제외 계약은 본문 3절을 따른다. 기존 카배/타이탄/약점 노출/일반 공격/HP commit의 정상 동작을 보존한다. 실제 MR·속성 처리와 카매 소모 여부는 무기별 고유 효과의 적격성에 따라 확인한다.
- 검증 담당자 필수: 실제 최신 전체 SRC와 스크립트에서 구 호출/신규 호출의 중복을 검사하고 JDK21 전체 의존성 컴파일. +0,+8,+9에서 강제 성공 RNG에도 발동 0회, +10,+11 이상에서 경계 RNG 테스트, 해당 무기 외 정상 무기 및 variant 회귀. 각 무기별 유효 공격 100,000회 이상으로 목표 3%를 통계 검증(예: 독립 Bernoulli 가정 99% 근사 허용범위 2.86~3.14%, 실제 seed와 횟수 기록; 빗나감·무효 공격을 분모에 혼입하지 않음). 강제 RNG로 발동/실패, INT/SP·MR·속성·마치, 카매/이레이즈, 적격 귀걸이·인형, NPC/PC 대상, 원거리/근거리, 피해/이펙트 1회 및 중복 사망 없음 검사. 실제 인게임에서 4종을 각각 착용·강화별로 검증하고 발동 횟수/최종 추가 피해의 분포를 제출한다.
- 이번 문서 갱신은 구현 지시서에 한정한다. 생산 Java/스크립트/DB는 변경하지 않았다. 실제 구현과 인게임 검증이 완료되기 전에는 완료 처리 금지. 구 DB 두 테이블은 본문 5.1의 전수 이관·실검증을 통과한 이후에만 삭제한다.

### 5.4 스킬 습득 아이템 툴팁 누락 복원 — 사용자 추가 요구

**사용자 인게임 제보: 정령의 수정 및 기본 마법서 등 예전에 표시되던 습득 요구 레벨과 관련 툴팁 정보가 사라졌다. 모든 스킬 습득 아이템을 전수 조사해 원래 정보를 복원하고 실제 클라이언트에서 확인해야 한다.** 단순 아이템 이름/설명 TEXT 추가로 완료 처리하지 않는다.

생산 기준은 기존 보고서의 e7c952474b2a8d1945ba97458a1938032f0d121c 릴리스이다. main의 소스 경로/버전과 동일하다고 가정하지 말고 구현 시 최신 통합 릴리스를 다시 확보한다. 아래는 해당 릴리스에서 실제 확인한 경로이며, 사용자 제보의 모든 누락을 인게임으로 재현한 것은 아니다.

- [EtcItemPresentation.java L92~145](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/assembly/EtcItemPresentation.java#L92-L145): FULL/COMPACT/BRIEF가 공통 writeOptions를 사용. L138~140에서 SpellBookItems.writeRestoredTooltip이 false일 경우 template.getMinLevel()!=0일 때만 요구 레벨을 출력한다. 일반 책에서 template 최소 레벨이 0이면 이 경로로는 요구 레벨이 나오지 않는다. script 규칙의 별도 출력 여부까지 검사하고 실제 패킷에서 누락 원인을 확정한다.
- [SpellBookItems.java L61~70](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/function/SpellBookItems.java#L61-L70): writeRestoredTooltip은 AdvancedAbilityItems.restoredSpellBookSkill(itemId)가 0이 아닌 복원 대상만 처리한다. 해당 대상에 writeClass와 max(templateMinLevel, CSkillBook.minimumLearningLevel)의 writeUseLevel을 출력한다. 일반 마법서/정령의 수정 전체를 자동 커버하는 구현이 아니다. 기존에 정상 표시되는 복원 스킬은 유지한다.
- [CSkillAcquireDB.java L19~106](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/acquire/CSkillAcquireDB.java#L19-L106): GENERAL/ELF/DARK_ELF/KNIGHT/PRINCE/DRAGON_KNIGHT/ILLUSIONIST의 기존 스킬북 인덱스 및 findBook, 별도의 findWarriorBook이 존재한다. 기존 item ID 기반 매핑을 활용하고 누락된 패시브/특수 기술서도 실제 습득 경로로 식별한다. 매 툴팁마다 전체 스킬/아이템 조회나 SQL을 수행하지 않는다.
- [CSkillBook.java L28~55](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/acquire/CSkillBook.java#L28-L55): minimumLearningLevel은 일부 고급 스킬만 명시하고 나머지 0을 반환한다. 0을 실제 모든 기본 스킬이 무제한 습득 가능하다는 의미로 사용하지 않는다. 일반 마법서·정령 수정의 클래스/마법 단계/정령 속성별 실제 습득 조건과 2018 기준을 대조한다. CSkillAcquireDB의 NPC 판매용 레벨 배열을 책의 습득 조건과 무조건 동일시하지 않는다.
- [CItemAssemblerSendToCLNT.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/assembly/CItemAssemblerSendToCLNT.java)는 인벤토리 FULL/BRIEF, COMPACT 및 255바이트 legacy/상점 경로를 제공한다. 기존 ItemPresentOutStream의 writeClass, writeStep(77), writeUseLevel(79), writeLimitLevel 및 클라이언트가 실제 지원하는 다른 정식 필드의 정확한 인코딩/표시를 검증한다. 확인되지 않은 opcode나 임의 텍스트로 대체하지 않는다.

**구현 범위 및 검증 지시:**
1. 사용자 제보가 발생하기 이전의 정상 소스/스크립트/클라이언트 패킷과 최신 릴리스의 변경점을 대조하여 빠진 출력 호출 및 매핑을 찾는다. 일반 마법서, 군주 마법서, 정령의 수정, 흑정령의 수정, 기사 기술서, 용기사의 서판, 기억의 수정, 전사 기술서, 패시브 및 고급/고대/특수 스킬북과 실제 변형 ID 전수. 원래 표시되었던 습득 가능 직업, 최소/최대 레벨, 마법 단계, 정령 속성 등 실제 원본 지원 정보만 정확하게 복원한다.
2. 표시 값의 단일 소유권을 기존 스킬 습득 정의/아이템 인덱스와 연결한다. 직업별 요구 레벨이 다르면 실제 지원되는 클라이언트 표현과 viewer 조건을 확인한다. 임의 공통 최소 레벨이나 동일 이름의 다른 스킬을 잘못 표시하지 않는다. 2018 확정 습득 조건 및 사용자 승인 운영 조건을 적용하며, 표시 전용 작업으로 실제 소비/습득 조건을 무단 변경하지 않는다. 표시와 실제 학습이 불일치하면 별도 결함으로 기록하고 확정된 조건을 기준으로 함께 검증한다.
3. 일반 마법서의 isLawful 인자는 현재 GeneralSpellbookLearning에서 효과음 224/231 선택에 쓰인다. 실제 성향 제한이나 마법서 툴팁 요구 사항으로 해석하지 않는다. 악몽의 장궁 실험에서 관찰된 카오틱 평타 피해 변화와 발동 마법 피해/확률의 성향 의존성도 별개로 검증하며 근거 없는 공통 성향 보너스를 추가하지 않는다.
4. 실제 최신 전체 SRC JDK21 의존성 컴파일, 모든 스킬북 item ID-스킬 ID-직업-습득 레벨-단계-속성-출력 경로 대조표, 누락/중복 opcode 0건, 정상 아이템 툴팁 byte 회귀. 인벤토리, 아이템 상세, 상점, 거래 등 실제 지원되는 FULL/COMPACT/BRIEF와 legacy 길이 경계에서 필수 정보 보존. 재접속/리로드 후에도 정확해야 한다. 8직업과 일반/전용/패시브 책의 실제 클라이언트 표시 및 레벨 N-1/N 학습 결과를 확인하고 화면·패킷·테스트 결과를 제출한다. 소비 실패 시 아이템 유실 없음 및 기존 CacheD 원자 습득 동작 보존. 새 스레드/큐/락, per-tooltip SQL 및 전체 순회 금지.
5. 기존 정상 스킬 습득 및 장비/인형/ETC 툴팁을 깨뜨리지 않는다. 원본 레벨/정식 opcode를 찾지 못한 항목은 미확인 목록으로 남겨 추가 조사하며 임의 값을 확정으로 보고하지 않는다. 실제 클라이언트에서 사용자 제보가 해결될 때까지 완료 처리 금지.

이번 갱신은 보고서만 수정한다. 생산 SRC/스크립트/DB 및 실제 게임 실행은 변경하지 않았다.

## 6. 보존한 조사 원문 및 증거

아래 부록은 기존 보고서 본문 전체를 원문 내용 그대로 보존한 것이다(제목 수준만 조정). 각 보고서의 '현재 코드'나 초기값은 당시 기준이다. 최신 본문과 충돌하면 본문 우선.

| 부록 | 원문 | 줄 수 |
|---|---|---:|
| A | [무기 발동·일본 실측·캐릭터 마치·수결지/제지](https://github.com/choeyeonggeol16-sketch/1234/blob/f44f8853e6c88632589f439ea339bdf4a4740362/reports/RKern_2018_WeaponProc_Damage_Formula_Character_Critical_Script_20261203.md) | 246 |
| B | [집행급 8종 기본·강화 옵션](https://github.com/choeyeonggeol16-sketch/1234/blob/f44f8853e6c88632589f439ea339bdf4a4740362/reports/RKern_Lineage_2018_Legendary_Weapons_8_Equipment_Script_Audit_20261203.md) | 125 |
| C | [정식 아이템 옵션 opcode·ETC 표기](https://github.com/choeyeonggeol16-sketch/1234/blob/f44f8853e6c88632589f439ea339bdf4a4740362/reports/RKern_Item_Tooltip_Protocol_Titan_ETC_Visibility_Audit_20261203.md) | 126 |
| D | [방어구·장신구 발동 및 할파스](https://github.com/choeyeonggeol16-sketch/1234/blob/f44f8853e6c88632589f439ea339bdf4a4740362/reports/RKern_NC_ArmorTriggerSkill_Halphas_Migration_20261203.md) | 113 |
| E | [2018년 업데이트 순서·8직업 스킬 개편](https://github.com/choeyeonggeol16-sketch/1234/blob/f44f8853e6c88632589f439ea339bdf4a4740362/reports/RKern_Lineage_PC_2018_YearEnd_Skill_Restoration_20261203.md) | 186 |
| F | [공통·직업 기술 203행 및 패시브 17종](https://github.com/choeyeonggeol16-sketch/1234/blob/f44f8853e6c88632589f439ea339bdf4a4740362/reports/RKern_2018_AllClass_Skill_Buff_Full_Catalog_20261203.md) | 341 |


---

## 부록 A — 무기 발동·일본 실측·캐릭터 마치·수결지/제지

## RKern — 2018년 말 무기 발동 마법 / 일본 실측 공식 / 캐릭터 마법 치명타 / 스크립트 이관

작성일 2026-12-03 KST. 사용자 최종 지시: **무기별 독립 마법 치명타율을 설정하지 않는다. 발동 마법은 공격 캐릭터의 실제 고유 마법 치명타율(직업·레벨·INT·유효 장비·버프)을 참조한다.** 무기 발동 확률과 마법 치명타율을 구분한다. 마법 치명타 자체를 삭제하라는 의미가 아니다. 고정 12%, 무기별 치명타 확률, 물리 치명타 판정 재사용 금지.

기준: [e7c952474b2a8d1945ba97458a1938032f0d121c](https://github.com/choeyeonggeol16-sketch/1234/tree/e7c952474b2a8d1945ba97458a1938032f0d121c), rkern/release-20261203-legendary-native-tooltips. [전설 무기 옵션 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/7ae70163662f9450e1e4712b46d03ab5ad4a33f2/reports/RKern_Lineage_2018_Legendary_Weapons_8_Equipment_Script_Audit_20261203.md) 및 [정식 툴팁 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/b48b4d1a4307c42b0626d79cdc630ab838fa23dd/reports/RKern_Item_Tooltip_Protocol_Titan_ETC_Visibility_Audit_20261203.md) 연계.

2018-12-31 한국 PC 라이브 기준. **가이아 이블 트릭, 크로노스 HP 흡수, 붉은 이도류 홀드는 복원 제외.** 마족·신묘의 이블 트릭은 가이아와 다르다. 2019 이후 용 무기 및 후대 효과를 2018 원본으로 혼입 금지. 운영 커스텀을 무단 삭제하지 않는다.

### 1. 근거 및 한계

| 구분 | 자료 |
|---|---|
| J1 | [2015-09 일본 피해 공식 연구](https://recordgame.blogspot.com/2015/09/blog-post_2.html), INT+추가SP/속성/MR/난수 |
| J2 | [2015 헬 파이어 실측](https://recordgame.blogspot.com/2015/09/dkfb.html), 16D5+40, 발동률/지연 |
| J3 | [2009 테베 체이서 실측](https://blog.livedoor.jp/precognition/archives/51606806.html), 5843회 명중 및 750개 마법 타격 |
| J4 | [2016 일본 NC 공식 스탯 개편](https://event2.ncsoft.jp/1.0/lineage/1603update/status/), [클래스 케어](https://event2.ncsoft.jp/1.0/lineage/1603update/class/) |
| J5 | [스탯 리뉴얼 분석 및 2016 정정 인용](https://recordgame.blogspot.com/2015/07/blog-post_13.html). 추가 마법 피해 MR 후 가산 및 MH 관련 불확실성 |
| J6 | [2015 소수점 절삭 실측](https://linandel.doorblog.jp/archives/46507208.html) |
| K1 | [2014 한국 PC 커츠 검/데스나이트 불검 검증](https://www.inven.co.kr/board/lineage/3761/82?vtype=pc). 검색 결과 확인, 전문 직접 조회 실패 |
| K2 | [데스나이트 불검 파워북 기반 DB](https://6sword.com/l1/items/weapons/992). 강화당 발동률 +1%p; 정확한 2018 스냅샷 여부 미확인 |
| R | 실제 참고팩 src22(1).zip SHA256 a2ee03c65d876823ab0b33a690ba86db567b67ff148a8b35a213910f6aa615f5. ItemSkill/Weapon 18개 클래스 및 MagicWeaponProcConfig, MagicWeaponDamageCalculator, L1WeaponSkill 확인 |
| D | 실제 Library net.sql 58,696,941 bytes, SHA256 c2ffb09a4f1d63c28b233c76a055d4c8cd90acde68400a2a3316a4509b53a311. 2026-10-31 업로드 백업. tb_itemskill_model 178행, weapon_skill 37행, 중복 ID 30개 |

D에는 명시 방어구 19행과 무기 타입 159행이 있으나 무기 타입에는 발라카스 갑옷4/검은 귀걸이2도 포함된다. 159개 실제 무기라는 의미 아님. 최신 운영 DB는 미확인. 직전 장비 스크립트에서는 Magic_name 167 ID, 73종 표시명 확인. 표시명과 실제 발동은 별개다.

R의 실제 config/magic_weapon_proc.properties는 ZIP에 없다. 일본 원본 스프레드시트 직접 열람 실패. 2018 말 전체 원본 발동 파라미터와 모든 주간 패치를 확보하지 못했다. 2009/2015 일본 실측이나 R/D를 2018 한국 공식 확정값으로 속이지 않는다. 리니지M 자료 제외.

### 2. 캐릭터 마법 치명타 — 최우선

J2의 고정 12%는 스탯 개편 이전 분석자의 추정이다. J4는 마법 치명타 1.5배, 키링크 기본 공격 1.25배 및 INT 마법 치명타 스탯을 명시한다. R의 MagicWeaponDamageCalculator.criticalOccur()는 INT 기반 + get_magic_critical_rate() + 직업·레벨 기본을 합산한다. 사용자가 지정한 구현 계약은 실제 캐릭터 마치 참조이며, 모든 2018 NC 무기에서 동일했다는 독립 입증과 구분한다.

최신 [L1Character.java L298~305](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L298-L305), [L653~670](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L653-L670), [L2736~2741](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2736-L2741):
- GetStatMCriticalProb(): INT 테이블. getBaseMagicCritical(): 직업/레벨 기본 + m_nAddedMCriticalProb. get_magic_critical_rate(): 누적 장비/기타 및 pumped skill.
- 합계 후보: clamp(GetStatMCriticalProb() + (int)(getBaseMagicCritical()*Config.CHARACTER_MAGICCRI_RATE) + get_magic_critical_rate() + 별도 유효 마안 등, 0,100). 실제 기존 Config/버프 계약 확인, 이미 getter에 포함된 직업 기본/장비/버프를 다시 더하지 않는다.
- [L1Magic.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Magic.java)의 일반 주문별 10% override를 복사하지 않는다. 무기 proc은 새 독립 확률을 갖지 않는다. 일반 주문 및 키링크 기본 공격은 이 작업에서 일괄 변경하지 않는다.
- 캐릭터 마치0%면 마법 피해 치명타0%, 20%면 발동 성공 중20%, 100%면 해당 치명타 허용 피해는 항상. 물리 크리와 별개. 예: 발동률10%, 캐릭터 마치20%인 실험의 10만 명중에서 발동 약1만, 발동 마치 약2천의 기대값.
- 스크립트의 critMode는 CHARACTER/NONE만 허용. 순수 MP흡수/홀드/독 상태/즉사 등에 1.5배 강제 금지. 제로스 발동명 '크리티컬 선 버스트'만으로 100% 치명타를 강제하지 않는다.
- 장비가 캐릭터에게 주는 마치 옵션 자체는 유지한다. 무기별 별도 proc 치명타율 및 강화당 독립 proc 치명타율은 금지. 다단 피해의 매 타격 판정/공유 판정은 원본 추가 확인.

### 3. 피해 공식

[SpellDamageFormula.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/SpellDamageFormula.java)의 기존 정수 산술 재사용 검토. R 계산기는 A에서 12 대신 2*MH를 빼고 속성 저항을 마지막에 곱하므로 그대로 복제하지 않는다.

- D = fixed + sum(count회, U[1,sides]). diceCount, diceSides, fixed 분리. DB의 min_val/max_val은 난수 범위이며 diceCount/sides와 다르다.
- bonusSP = GetStatSp() - GetStatBaseSp(), MB+ML 한 번만 제외.
- A100 = max(0, floor(100 + 75*(INT + bonusSP - 12)/8 - ER)). ER은 해당 속성의 저항 백분율. J1의 -100~100 범위 및 2자리 절삭을 현재 코드와 대조. 속성 저항 이중 곱 금지.
- 2015 J1 B100 후보: X=MR-MH, X<=100이면 100-floor(X/2), X>=100이면 60-floor(X/10). 저 MR/음수/과대 MR 경계 검증.
- 현재 2016 RKern B100 후보: floor((classC100-2*floor(WIS/2))*X^(-0.3)). 군주230, 기사/용기사/전사240, 요정/다엘/환술사220, 마법사200. supports()의 알려진 PC 직업, X>=10 및 WIS 조건을 보존. NPC/낮은 MR은 별도 검증된 fallback 필요. J5가 지적한 MH 영향 및 무기 마법에서 2016 공식 적용 여부는 추가 확인한다.
- 후보 계산 순서: base=floor(D*A100/100); 캐릭터 마치 성공이면 floor(base*3/2); resisted=floor(base*B100/100); out=max(0,resisted+MD-DR). J1의 2015 MD는 MR 전 가산, J5의 2016 일반 마법 정정 및 현재 RKern은 MR 후 가산. 무기 proc 적용 순서를 실측으로 확정한다.
- MD는 실제 INT/직업/장비 마법 피해 기여를 한 번만 적용. 일반 물리 타격 배율, DR, 이뮨을 proc에 이중 적용하지 않는다. 공격당 BigInteger/new/중복 pow 계산 금지. Java 공통 계산기와 무기별 텍스트 데이터 분리.

#### 확보한 실제 실측

| 발동 | 확률 | 기본 피해 | 기타 |
|---|---|---|---|
| 헬 파이어 (J2) | 1+E% | 16D5+40, 56~120, 평균88, 분산32 | 불, 피해 지연500ms 후보. 이레이즈 해제, 다른 마법과 간섭 관측 |
| 테베 체이서 (J3) | 250/5843=4.28%, 99% CI 3.63~5.01% | 1타 평균50.08, SD9.808, 3타, 지 속성 | PC 연타감쇠 관측, NPC 구분. 난수 분포 미확정 |
| +9 데불 (K1) | 19/153 유효 명중 | INT27/SP23, 기사 MR145, 불속성 약화, 일반평균78.64/발동 포함214.78 | 2014 관측값, 기본 난수 피해로 사용 금지 |

J2의 PC HP1 제한과 NPC 치사 가능 관측은 2018 한국 적용을 확인하기 전 강제하지 않는다. J3의 기본 평균50을 고정50이나 임의 dice로 바꾸지 않는다. R의 1300ms 다단 간격은 참고팩 수치다.

### 4. 무기별 스크립트 이관 후보

E=강화. D 열은 과거 tb_itemskill_model 원시 default_prob+enchant_prob, min_val~max_val, effect. 실제 최종값은 stat_weight, enchant 조건/계수 등도 영향을 받는다. 아래는 출처 비교이며 공식 NC 값이 아니다. 동일 이름/축복 variant를 일괄 복사하지 않는다. 시간과 피해의 단위를 반드시 구분한다.

| ID | 무기/효과 | D 원시 비교값 및 R 후보 |
|---|---|---|
| 58,625 | 데불/축복, 헬 파이어 | J2 1+E,16D5+40; D 7+E,10~30 /10+E,30~50,gfx11660. R7+E. 충돌 검증 |
| 54,619 | 커츠/축복, 라이트닝 스트라이크 | D7+E,15~40 /10+E,40~60,gfx10405,wind; R5+E |
| 134 | 수정 결정체 지팡이 | D5+E,30~50,10405,wind. 동일명 마법의 동일 dice는 미확인 |
| 121 | 얼음 여왕 지팡이, 콘 오브 콜드 | D7+2E,30~100,1810,water |
| 124 | 바포메트 지팡이, 레이징 이럽션 | D8+E,40~120,7980,earth; R15+E |
| 202003,620 | 제로스/축복, 크리티컬 선 버스트 | D9+E,75~150/100~200,11760,fire |
| 600,101141 | 뇌신검, 일렉트릭 쇼크 | D5%,20~40,3940,water; R1+E |
| 604,101144 | 혹한 창, 콜드 체이서 | D5%,20~50,3704,water; R2+E |
| 605,101145,203015 | 광풍/질풍 도끼, 다크 라이트닝 | D5%,20~40,5524,wind; R광풍2+E |
| 191 | 살천 활, 엘븐 애로우 | D5+E,20~30,9361,wind; R1+E. 원거리 타입 검증 |
| 205,101138 | 달 장궁, 문라이트 이럽션 | D4%,5~10,6288,water,false; R1+E |
| 202001 | 환영 체인소드, 레져넌스 쇼크 | D5%,20~50,7398,wind; R5+E |
| 1119 | 극한 체인소드, 아이스 이럽션 | D5+E,10~30,3687,water,흡수형. 실제 2018 효과 확인 |
| 1135,101137 | 공명 키링크, 팬텀 쇼크 | D5+E,20~40,5201,wind; R2+E |
| 1120,621 | 냉한 키링크, 마인드 브레이크 | D7+E,30~80,6553,water,MP흡수 가중; R6+E. HP/MP 효과 구분 |
| 7000223,505015 | 살기 키링크/축복, 소울 커터 | D7+E,50~150 /10+E,70~170,7004,fire |
| 202012 | 히페리온, 다크 미티어 | D5+E,35~55,12248,fire; R10+E. 강화당 발동+1%p 후보 |
| 76,626 | 론드 이도류, 리벤지 | D9+E,10~20 /12+E,30~40,10145,earth; 시기별 이럽션/리벤지 확인 |
| 1124,1125,101140 | 파괴 크로우/이도류, 베놈 블레이즈 | D5%,20~40,9359,earth; R1+E |
| 506~509,1509 | 테베 오시리스 4종 | J3 3타; D5+E,20~40,6985; weapon_skill9%,37+U[0,42]; R1300ms |
| 614,615 | 쿠쿨칸 창/건틀렛 | D5%,20~40,6985; weapon_skill6%,37+U[0,42],7179; R3타/1300ms |
| 1108,1109,1113,203011,1115,1117 | 마족/신묘 이블 리버스 | D마족3+E,5~15,8192; 신묘5+E,10~40,8150; R3타/1300ms |
| 1110,1111,1112,1116,1118 | 마족/신묘 이블 트릭 | D마족3+E,15~25,8194; 신묘5+E,10~40 또는5~50,8152; R3타/1300ms |
| 12 | 바람칼날 단검 HP흡수 | D후대 윈드포스 5%,30~50,22924를 2018 효과로 복사 금지 |
| 601,101143,1123,203020 | 파멸 대검/블러드 서커/생명의 단검 | D2~5/3~7/5~20 HP흡수 후보; R80% 최종 피해 기반 |
| 126,127,315 | 마나/강철 마나/영웅 지팡이 | D1~2/1~3/1~4 MP흡수; R MR<100:1~9, MR>=100:1~4 |
| 602,7000227 | 마력 단검/기사단 지팡이 | R clamp(100-MR,0,100)%로 MP1 |
| 47 | 침묵 검 | D10+E,500~6000ms,2177; R2%,4초; 구 weapon_skill5%,16초 |
| 13,44 | 핑거 오브 데스/고대 다크엘프 검 | D5%,500~8000ms,INT 계수; R6%, 독 타입/틱 확인 |
| 204 | 진홍 크로스보우 홀드 | D5%,500~3000ms,4184; R5%,1000~4000ms,ground81182 |
| 147,1010,1011,1013,1014,505013 | 악마왕 무기 디지즈 | D2%,500~12000ms,13120; R5%,MR70 이상 차단,64초,2230; 구 weapon_skill7%,20초 |
| 1012 | 악마왕 지팡이 | MP흡수+디지즈, 각각 별도 판정. D/R 충돌 확인 |
| 603 | 천사 지팡이 턴 언데드 | D10+E,754; R 활성1+E, 레거시10+E |
| 2,200002 | 악운 단검 | D후대 광역20+E,40~80; R활성2%, 구5%, 특수 소비·HP 피해 |
| 1136,622 | 악몽 장궁/축복 | +10 이상. D base3/9,step1,20~40/30~50,13541 |
| 203006,616 | 태풍 도끼/축복 | +10 이상 나락. D base7/10,step1,20~30/30~40,7977 |
| 203017,618 | 섬멸자 체인소드/축복 | +10 이상 섬멸. D base7/10,step1,12~35/20~40,13987 |
| 505010,505012 | 진 싸울아비 대검/축복 | +10 이상 싸울 혼. D base5,step1,15~60/30~70,8032 |
| 1137,202002,203002 | 진노 크로우/붉은기사 대검 | 카오틱 조건. D0~10/12, 강화 계수 별도 |
| 203003,203 | 데불:진/앨리스 | R 광역4%,반경4,11660/762. 실제 2018 출시 여부 및 광역 중심 검증 |
| 256~258,200172,307~314,315~329,1104,7000136,7000213 등 | 할로윈/영웅/아놀드/콜로세움 | 기간제/이벤트/커스텀 분리. [2017 영웅 무기 공지](https://www.lineagenews.info/article/447012570.html)와 대조 |

모든 행의 실제 2018 피해 dice/발동률/지연/효과 범위가 확정된 것은 아니다. 이 표는 2018 후보와 과거 DB 실데이터 비교용이다. 원본 근거가 없는 값을 그대로 운영 활성화하지 않는다.

### 5. 스크립트 구현 지시

기존 ItemScript UTF-8 탭 파일 활용. 파일명 후보 script/weapon-trigger-skills.txt. 공통 Java 계산기 + 공유 immutable 정의. 무기별 클래스 남발 금지.

필드: itemIds, triggerType, minEnchant, baseChanceBp, chancePerEnchantBp, chanceEnchantOrigin, damageMode, diceCount, diceSides, fixedDamage, flatMin, flatMax, damagePerEnchant, attr, critMode, formulaProfile, firstHitDelayMs, repeatCount, repeatIntervalMs, reuseMs, reuseGroup, targetScope, radius, counterMagicMode, eraseMode, gfxId, effectDurationMinMs, effectDurationMaxMs, drainMode, sourceGrade, sourceId, enabled. 1%=100bp. +10 조건의 강화 증가 원점을 별도 지정. 확률 0..10000 clamp. 미확인 값은 비활성 연구 레코드로 둔다. 승인된 근사값은 RKERN_APPROVED로 표시한다.

예시 (실제 활성 운영 파일 아님):
    # id effect chanceBp stepBp minEnchant count sides fixed attr critMode delay hits interval source status
    58 HELL_FIRE 100 100 0 16 5 40 FIRE CHARACTER 500 1 0 J2 REVIEW
    506,507,508,509 THEBES_CHASER UNKNOWN UNKNOWN 0 UNKNOWN UNKNOWN UNKNOWN EARTH CHARACTER UNKNOWN 3 UNKNOWN J3 REVIEW

UNKNOWN은 숫자 파서에 전달하지 않는다. 활성/연구 데이터를 분리하고 검증된 정의만 로드한다. 무기별 고정 critPct 필드는 만들지 않는다.

- tb_itemskill_model 178행 및 weapon_skill 37행(합집합185 ID, 중복30)을 실제 최신 운영 DB에서 추출하고 item type2 / 무기명 / Magic_name / 실행 호출부와 전수 join. 무기형 갑옷4/귀걸이2는 방어구 책임. 후대/축복/기간제/커스텀 포함 모든 기존 정의의 이관 여부를 행별 기록한다. 대표 행만 복사한 뒤 DB를 지우지 않는다.
- [ItemSkillModel.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/proc/model/ItemSkillModel.java)의 E-condition+1 및 e_val+1 경계, stat_weight, enchant_val_weight를 실제 동작으로 분석한다. weapon_skill의 fixDamage+nextInt(randomDamage)는 dice 합과 다르다. 기존 로더와 신규 trigger 동시 실행 금지. 전수 이관 및 검증/백업 후에만 무기 전용 잔재 정리.
- 발동명/흡수 표기는 활성 정의와 연결하여 ItemPresentOutStream 정식 opcode 사용. 비활성/미확인 효과를 구현된 것처럼 표시 금지.

### 6. 실행 구조

[CCreatureTrigger.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/CCreatureTrigger.java)의 기존 피해·마법 피해 반응 및 CAttackAction, CCreatureSkillMod를 활용. 최신 일반 공격 직접 경로에서 ItemSkillModelLoader.getAtk()/L1WeaponSkill 직접 호출을 찾지 못했다. 전체 파생 경로까지 검사 후 NC식 ValidateItemSkills / TriggerSkillByAttack / CheckTriggerSkillCondition 역할을 연결. 무기 장착 때 활성 공유 정의 참조 갱신. 공격당 DB, 객체, 맵 복사, 별도 worker/queue/lock 금지.

- 성공한 유효 hit에서 발동을 정확히 한 번 추첨. miss/죽은 대상/보호/취소/재귀 발동 금지. 기존 카배/타이탄/인페르노/인형/방어구 우선순위 보존.
- 지연 피해/3타는 기존 CIO timing wheel. 피해 첫 지연, 반복 간격, 재발동 reuse, 간섭 그룹은 별개 데이터. 시전자·대상 session/SmartID/생명세대/map/무기 identity 및 강화 스냅샷 검증. 사망·맵 이동·교체·로그아웃 시 실제 계약에 맞게 취소.
- HP/MP 흡수는 피해/실제 차감/회복량을 분리. HP0/MP0/최대치, 워터라이프/폴루트/데스힐 등 기존 계약 확인. 원자적 HP·MP 변경과 death claim 유지. R의 직접 get/set 및 catch(Throwable) 뒤 HP 직접 감소 fallback 복사 금지.
- reload는 immutable 전체 검증 후 교체, 실패 시 이전 정의 유지. 일반 물리 공격/주문/키링크를 전역 재작성하지 않는다.

### 7. 필수 독립 검증

1. 최신 통합 SRC, 운영 DB, script, 클라 해시. 전수 ID/variant 매핑. JDK21 전체 컴파일 및 기존 테스트.
2. 헬 파이어 최소56/최대120/평균88/분산32. 10만회 RNG 검증. 테베 3타 평균/분산 비교. +0/1/5/9/10/15, +10 전용 기술 경계. 명중 대비 실제 발동률을 별도 측정.
3. 동일 무기에서 캐릭터 마치0/20/100%, INT/레벨/직업/장비/버프 변경. 발동률은 그대로, 성공한 발동 중 마치 비율만 변동. 고정12%, 무기별 독립 마치, 물리 치명타 재사용, 이중 합산 0건. 마법 1.5배와 키링크 기본 1.25배 구분.
4. INT+bonusSP 12/22/45, 속성 저항 음수/0/30/100, MR-MH -10/0/9/10/99/100/101/145, 8직업/WIS/NPC. A/B 정수 절삭과 MD 위치/DR 중복 검사. 산술 벡터 D88,A100=100,B100=50,MD5,DR10이면 일반39/치명61. 공식 단위 테스트와 역사적 검증 구분.
5. 실제 PVP/PVE 추가 피해, 카매/이레이즈/이뮨, 타이탄·인형·반사, 광역 아군·안전지대, 흡수량/홀드/디지즈/독/즉사, 3타 취소 및 동시 공격. lost update/중복 피해/스탯 drift 0건.
6. 확률/피해 분포 각각 10만회 이상 검증, 실제 인게임 기록·패킷 제출. 동접1000/5000 기준 CPU/JFR/GC/p99 동일 부하 최소5회. per-hit allocation 증가 금지.
7. 사용자 제외 세 효과 신규 발동 0건. 다른 마족 이블 트릭 및 기존 정상 무기 보존. 후대 무기 혼입 금지. 실제 정상 표기 및 피해와 스크립트 일치.

**완료 판정:** 원본 확인, 일본 실측, 참고팩, 운영 승인 근사를 분리하고 검증된 값만 활성화한다. 캐릭터 고유 마치 참조를 필수 계약으로 채택한다. 이번 커밋은 조사 및 구현 지시서만 추가한다. 실제 무기 스크립트/생산 코드/DB는 수정하지 않았고 전체 원본 수치 및 인게임 검증은 미완료다.

### 8. 추가 실측 조사 — 마법검·흡수 무기의 피해 기준 보강

#### 8.1 확인된 자료와 후보값 (2018-12-31 이전 우선)

| 무기/효과 | 기본 피해 및 실측 | 발동·시간·특수 조건 | 근거 |
|---|---|---|---|
| 커츠의 검 / 라이트닝 스트라이크 | 일본 유저 역산 기본 피해 약97, MR100 대상 실측 약137(호루스 반지 2개 장착), dice 불명 | 2016-01-23 게시판에서 기본97 및 타격과 동시에 피해가 들어가고 연속 발동 가능하다는 기록. 다른 발동 마법 간섭은 별도 확인 | [개인 실험](https://blog.livedoor.jp/ruface/?p=4), [2016 게시판 보존](https://lineagestrbkikrk.blog.fc2.com/blog-entry-55.html). 개인 실험 게시 날짜/완전한 조건 확인 제한. 공식 확정값 아님 |
| 데스나이트 불검 / 헬 파이어 | 16D5+40, 평균88, 범위56~120. 2015 용기사 INT+추가SP22/대상 MR124, 불저항100, DR12 조건에서 평균39.6, 범위24~53(치명타 포함 표본) | 기본1%+E, 500ms 지연, 2014 +7 무기 38/500=7.6% | [2015 실험](https://recordgame.blogspot.com/2015/09/dkfb.html), [2014 독립 실험](https://ameblo.jp/lineageplayer/entry-11921149788.html). 12% 고정 마치는 추정치로 제외 |
| 테베 오시리스 / 체이서 | 1타 기본 평균50.08, 표준편차9.808 (750개 타격), 3타. 정확한 dice 미확정 | 2009 +7 활 250/5843=4.28%, 약1초 간격. 한국 +9 테베 무기 보조 표본 319/7600=4.20%. INT/MR에 따른 발동률 차이는 통계적으로 입증되지 않음. PvP의 2타 감쇠 및 HP1 제한은 해당 시대 관측 | [2009 상세 실험](https://blog.livedoor.jp/precognition/archives/51606806.html). 2018 한국 유지 여부 별도 검증 |
| 공명의 키링크 / 팬텀 쇼크 | 기본 평균45 후보(2016 연구자의 INT59/추가SP30, 계수8.21, MR0 평균369 모델에서 369/8.21≈44.95 역산). 직접 원시 dice 측정은 아님 | 1+E%, 2016-04 연구에서 실제 타격→마법 피해 1초, 이펙트 약0.896초 후. 2015에도 총1초 | [2016 실측/모델](https://linandel.doorblog.jp/archives/2016-04.html), [2015 실측](https://linandel.doorblog.jp/archives/46136814.html) |
| 뇌신검 / 일렉트릭 쇼크 | 기본 평균40 | 미확인 | [2015 연구자 계산표](https://recordgame.blogspot.com/2015/07/blog-post_14.html)가 직접 임시값이라 표시. 본서버 실측/확정값 아님 |
| 극한의 체인소드 / 아이스 이럽션 | 기본 평균22 후보, INT 의존 HP흡수 마법 | 일본 개편 기록상 피해 지연 1초→0.04초, HP흡수 지연 제거, 마법 간섭 유지 | [임시 피해값](https://recordgame.blogspot.com/2015/07/blog-post_14.html), [2015 변경 기록](https://recordgame.blogspot.com/2015/08/blog-post_8.html), [구형 효과 설명](https://wikiwiki.jp/line1/%E3%83%81%E3%82%A7%E3%83%BC%E3%83%B3%E3%82%BD%E3%83%BC%E3%83%89). 2018 한국 적용 확인 필요 |
| 환영의 체인소드 / 레져넌스 쇼크 | 기본 평균32 | 일본 당시 약1초 지연 기록 | 위 2015 연구표의 임시값 및 변경 기록 |
| 냉한의 키링크 / 마인드 브레이크 | floor(표시SP*3.8), MR/속성 저항 무시라는 2015 일본 모델. 추가 HP/MP 효과의 정확한 조건은 별도 확인 | 일반 INT+추가SP 마법 공식과 별도 damageMode 후보 | [2015 계산식](https://recordgame.blogspot.com/2015/09/blog-post_2.html). 2018 한국 수식 유지 여부, 피해 치명타 적용 범위 미확인 |
| 달의 장궁 / 문라이트 이럽션 | 일본 2015 모델에서 고정 피해 유형으로 분류; 정확한 수치는 미확인 | 일반 INT 비례 마법과 구분하여 검증 | [동일 연구](https://recordgame.blogspot.com/2015/09/blog-post_2.html) |
| 히페리온의 절망 / 다크 미티어 | 2021 일본 동급 추정 이벤트 키링크의 발동 기본 피해95~105, 대표값100 | 37/800=4.625%, 약5% 추정. 원본 히페리온 2018 직접 실험 아님. 기본 키링크 3D7+14와 발동 마법의 dice를 혼동 금지 | [2021 실험](https://paperdragonknight.blogspot.com/2021/09/blog-post_9.html), 후대 참고만 |

커츠 97 및 공명 45는 기본 평균 후보이지 고정 피해량이 아니다. 2016 커츠의 치명타 유무 관련 게시판 의견은 불일치한다. 사용자 계약인 캐릭터 고유 마치와 별도 치명타 허용 조건의 실측 검증을 적용한다. 원본 미확인 다이스를 역산 평균만으로 확정하지 않는다.

#### 8.2 한국 PC 파워북 2014-03-14 실험 — 커츠·데불 직접 비교

[인벤에 보존된 파워북 실험](https://www.inven.co.kr/board/lineage/3761/82?category=%EC%8B%A4%ED%97%98%EC%8B%A4&iskin=lineage&my=opi&vtype=pc)에서 동일 조건의 양 무기 표를 직접 확인했다. 공격자 81 불요정 STR34/INT27/표시SP23, 피격자 81 기사 AC-100/MR145, 화령3단 +9, 소울 오브 프레임 등 버프, 대상 불속성 약화.

| 무기 | 일반 평균 | 마법 발동 포함 평균 | 두 평균 차이 | 발동/유효 명중 |
|---|---:|---:|---:|---:|
| 커츠 | 80.36 | 212.87 | 132.51 | 16/152=10.53% |
| 데불 | 78.64 | 214.78 | 136.14 | 19/153=12.42% |

원문에 기재된 발동 확률은 각각 11.76%와 12.1%로 집계 분모와 불일치한다. 여기서는 표의 일반 명중+발동 명중으로 재계산했다. 두 평균 차이는 실제 조건에서의 추가 피해 추정이지 기본 마법 위력이 아니다. 불속성 약화 조건은 바람 속성 커츠와 동일한 영향을 준다고 가정할 수 없다. 실험의 버프/물리 피해 분포 및 당시 MR 공식과 맞춰 재현한다.

#### 8.3 HP 흡수 계열의 별도 산식

2015 일본 [계산식 정리](https://recordgame.blogspot.com/2015/09/blog-post_2.html)는 바람칼날/파멸 대검/행운 장검·도끼 흡수를 무기 자체 난수+강화+무기 추가타격+유효 속성타격의 합을 8로 나누어 절삭하는 모델로 설명한다. [2013 블러드 서커 자료](https://linandel.doorblog.jp/archives/34856263.html)는 무기 난수+강화+무기 추가 피해+블레스 웨폰+속성의 합을 8로 나눈 뒤 +1하여 절삭하는 후보를 제시하고, 흡수 발생률 약80%를 추정한다. [2022 후대 검토](https://lineage.hatenablog.com/entry/2022/01/06/%E3%83%AA%E3%83%8D%E3%83%BC%E3%82%B8%E3%83%A5_%E3%83%AA%E3%83%9E%E3%82%B9%E3%82%BF%E3%83%BC_%E5%90%B8%E5%8F%8E%EF%BC%9AHP%EF%BC%88%E5%90%B8%E5%8F%8E%E3%83%80%E3%83%A1%E3%83%BC%E3%82%B8%EF%BC%89)에도 +1과 약80% 추정이 나온다.

따라서 흡수량을 최종 총 물리 피해/8로 정하는 것은 근거가 약하다. 실제 무기 난수와 소유 옵션을 재사용하고, 직업/캐릭터 STR 보너스, 타격 배율, 속성, 언데드, 손상, +1 오프셋의 포함 여부를 독립 검증한다. 발동률과 흡수량을 따로 설정. 80%는 모든 무기의 공식 확정치가 아니다. 이블 리버스/아이스 이럽션의 마법 피해 기반 흡수는 이 물리 흡수와 분리한다.

#### 8.4 추가 결론 및 남은 불확실성

- [2015 연구 스프레드시트](https://docs.google.com/spreadsheets/d/1P7unh7Sky0a_Iafq_9iqKBfMoUzsKDERUwSs899qpLY/edit?usp=sharing)의 소개 시트와 연구자의 주의사항을 확인했으나 실제 무기 탭 전체와 CSV 추출은 실패했다.
- 수정 결정체 지팡이, 제로스, 바포메트, 얼음 여왕, 혹한 창, 광풍 도끼, 살천 활, 살기 키링크, 파괴/론드, 쿠쿨칸, 마족/신묘 및 +10 악몽/나락/섬멸/싸울 혼의 정확한 2018 기본 dice/피해는 독립 실측 원본을 아직 찾지 못했다. 섹션4의 D/R 값은 역사적 확정값이 아니라 구현 비교용이다. 2017 리니지M 실험을 PC 수치로 가져오지 않는다.
- [2020-12-16 마법사 리부트 공지](https://www.inven.co.kr/board/lineage/3761/1904?p=8)는 기존에는 빗나가도 무기 마법이 발동할 수 있었다고 명시한다. 따라서 섹션6의 '유효 명중에서만'은 현재 안전한 기본 후보이며 2018 원본 확정으로 간주하면 안 된다. 특히 지팡이/키링크와 기타 무기별 명중 조건을 당시 PC 자료로 확정한다. 명중·발동·치명타를 각각 별도 이벤트로 검증한다.
- 스크립트에 출처 수준, 평균/정확한 난수 분포, 발동 지연/재사용/간섭, 속성·MR·추가 마법 피해 반영, 캐릭터 마치 적용 여부를 분리. 검증되지 않은 평균 후보를 공식 dice처럼 활성화하지 않는다. 이번 보강은 문서만 변경하며 실제 스크립트/생산 코드/DB 수정은 없음.

### 9. 초기 밸런스 채택안 — 커츠·데불 제외, 수결지/제지 비교 보강

사용자 2026-12-03 후속 지시: 커츠와 데불은 이미 조사된 값을 재조정하지 말고 나머지 무기도 가능한 범위에서 전부 구현할 수 있도록 근사 시작값을 정한다. 특히 수결지가 제지보다 강한 무기라는 방향을 확인하고 피해를 조사한다. 아래는 구현·테스트용 초기 밸런스 제안이며, 사용자가 정확한 숫자 전부를 승인한 것은 아니다. 이전 섹션의 D/R 원시값은 출처 기록으로 유지하고 아래 권장 시작값과 구분한다.

#### 9.1 수결지와 제지의 근거

- [2014-03 인벤 출시 기사](https://m.inven.co.kr/webzine/wznews.php?idx=105933&site=lineage): 제로스 크리티컬 선 버스트의 실제 발동 피해 약 200~350이라는 당시 보고. 공격자 INT/SP, 대상 MR/속성 및 치명타 조건이 명시되지 않아 기본 피해로 사용할 수 없다. [2014-05 서버 통계](https://m.inven.co.kr/board/lineage/3761/208)는 4월 10일 파워북 피해 검증을 참조하지만 실험 원문 숫자표는 확보하지 못했다.
- [2015년 한국 1차 클래스 케어 일본 번역/정리](https://www.lineagenews.info/article/419626580.html): 수정 결정체 지팡이(ホーリーヘドロンスタッフ)의 라이트닝 스트라이크 **발동률 상향**을 명시한다. 기본 피해 상향 수치까지 확인된 것은 아니다.
- [PC 아이템 DB: 수결지](https://lineage.inven.co.kr/dataninfo2/item/?code=218), [제지](https://lineage.inven.co.kr/dataninfo2/item/?code=00232): 수결지 INT2/SP7/MH2, 강화당 SP1/MH1/발동률1%p. 제지 INT1/SP5, 강화당 발동률1%p. 기본/강화 스탯 차이만으로도 실제 피해가 다를 수 있다. 2018 정확한 기본 발동률은 미확인.
- [2026년 유저 회고](https://www.inven.co.kr/board/lineageclassic/6484/200): 과거 수결지 발동 피해 250~300, 제지 약200으로 기억한다. 동일 스탯/MR 조건의 통제 실험이 아니며 시기가 2018년 말인지도 불명이다. 상대 위력의 참고 방향만 사용한다.
- [2014년 사설 서버 수정 기록](https://loveserver.net/bbs/board.php?bo_table=notice&wr_id=34)은 수결지 12%, 제지 4%+강화를 제시하지만 운영자가 자체 하향했다고 명시한다. 본서버 확정값으로 채택 금지. 일본 후대 위키의 기본 발동률도 2018 그대로라고 단정 금지.
- 결론: 수결지 30~50(평균40)은 기존 D의 값이며 적절한 역사적 피해 근거가 아니다. 제지 75~150(평균112.5)에 비해 수결지 자체 발동을 지나치게 약하게 만드는 초기안이므로 **수결지 120~160(평균140)**으로 교체하는 밸런스안을 제시한다. 평균 비율 약1.244, 이는 회고를 참고한 조정값이지 NC 다이스 복원값이 아니다. 실제 INT/SP/MH/MR을 같은 조건과 실제 장착 조건으로 각각 비교한 후 조정한다. 기본 발동률까지 12% 등으로 임의 확정하지 않는다. 커츠와 수결지가 같은 라이트닝 스트라이크 이름을 쓰더라도 개별 정의를 유지한다.

#### 9.2 권장 초기 피해 범위 (공통 계수 적용 전)

| ID 후보 | 무기 | min~max | 평균 | 근거/상태 |
|---|---|---:|---:|---|
| 600 | 뇌신검 | 30~50 | 40 | J 임시 모델의 평균, 범위는 새 근사 |
| 605 | 광풍의 도끼 | 20~40 | 30 | D 후보 |
| 604 | 혹한의 창 | 20~50 | 35 | D 후보 |
| 191 | 살천의 활 | 20~30 | 25 | D 후보 |
| 202001 | 환영 체인소드 | 22~42 | 32 | J 임시 모델의 평균, 범위 근사 |
| 1119 | 극한 체인소드 | 12~32 | 22 | J 임시 모델의 평균, HP 흡수 분리 |
| 1135 | 공명 키링크 | 35~55 | 45 | J 역산 모델 평균, 범위 근사 |
| 121 | 얼음 여왕 지팡이 | 30~100 | 65 | D 후보 |
| 124 | 바포메트 지팡이 | 40~120 | 80 | D 후보 |
| 202003 | 제로스 지팡이 | 75~150 | 112.5 | D 후보, 실제 발동 피해200~350과 분리 |
| 134 | 수정 결정체 지팡이 | 120~160 | 140 | **조정안**, 이전 평균40 후보를 대체 |
| 202012 | 히페리온 | 95~105 | 100 | 2021 동급 이벤트 무기 실측 후보, 2018 직접 근거 아님 |
| 7000223 | 살기 키링크 | 50~150 | 100 | D 후보 |
| 1124,1125 | 파괴 무기 | 20~40 | 30 | D 후보 |
| 506~509 | 테베 체이서 | 1타 평균50.08 | 총150.24 | 2009 실측, 분포 불명. 3타를 단발 150으로 합치지 않음 |
| 614,615 | 쿠쿨칸 | 20~40 | 30/타 | D 후보, 다단 조건 확인 |
| 1108,1109,1113 | 마족 이블 리버스 | 5~15 | 10/타 | D 피해/흡수 후보, 실제 HP 차감 및 회복량 구분 |
| 1110~1112 | 마족 이블 트릭 | 15~25 | 20/타 | D MP흡수 후보, 마법 피해와 구분 |
| 1115,1117,203011 | 신묘 이블 리버스 | 10~40 | 25/타 | D 후보 |
| 1116,1118 | 신묘 이블 트릭 | 개별 D 범위 확인 | — | 별도 MP흡수 조건 |
| 205 | 달의 장궁 | 5~10 | 7.5 | D, 고정/별도 피해 유형 우선 검증 |
| 1136,622 | 악몽 | 20~40/30~50 | 30/40 | D, +10 이상 |
| 203006,616 | 나락 | 20~30/30~40 | 25/35 | D, +10 이상 |
| 203017,618 | 섬멸 | 12~35/20~40 | 23.5/30 | D, +10 이상 |
| 505010,505012 | 싸울 혼 | 15~60/30~70 | 37.5/50 | D, +10 이상 |

[2016-07 론드 리벤지 실제 실험](https://m.inven.co.kr/webzine/wznews.php?idx=160146&site=lineage): +7 론드, 87 다엘, 대상 50 기사 MR20/땅저항0/AC-50, 500회 중 25회(5%) 발동, 실제 추가 피해23~46/평균31. 이를 그대로 기본 min/max로 복사하면 계수 이중 적용 위험이 있다. 동일 실험 조건으로 역검증할 수 있게 별도 관측 벡터로 저장한다. 강화당 발동률 증가 또는 모든 강화에서 고정5%인지 한 가지 실험으로 확정할 수 없다.

냉한 키링크는 SP*3.8 후보, 흡수 무기는 무기 자체 피해/8 계열, 홀드/독/디지즈/턴언데드는 상태/별도 효과 모드로 분리한다. 나머지 ID와 변형/기간제/커스텀은 섹션4/5의 전수 매핑 대상이다. 이 표가 모든 2018 아이템의 완전한 수치 목록이라는 의미는 아니다.

#### 9.3 구현 검증

- 범위 근사는 균등 정수 난수로 시작하는 제안이며 실제 다이스 분포가 확인되면 바꾼다. 16D5+40 등 확인된 기존 커츠/데불 조사값은 이번 조정에서 유지한다.
- 수결지·제지 비교는 같은 캐릭터 INT/SP/MH/MR/속성/DR/치명타 조건에서 순수 기본 proc 피해를 비교하고, 실제 장착 후 INT/SP/MH 보너스를 반영한 총 피해 및 발동률까지 별도 비교한다. 무기별 고정 마법 치명타 확률 금지.
- 사용자 요청은 전체 무기의 구현을 지향하지만 미확인 값과 운영 승인 근사값은 구분한다. 실제 2018 공식값으로 날조하지 않는다. 초기값을 승인·적용한 뒤 스크립트만으로 조정할 수 있어야 한다. 기존 제외 세 효과와 후대 무기 범위는 유지한다.
- 문서만 갱신한다. 생산 스크립트/Java/DB는 이번 커밋에서 변경하지 않는다.


---

## 부록 B — 집행급 8종 기본·강화 옵션

## RKern — 2018년 말 전설(집행급) 무기 8종 기본·강화 옵션 복원 및 텍스트 옵션표 검증

작성일: 2026-12-03 KST. 사용자 승인 범위: 2018년 말 한국 리니지 PC 본서버의 집행급 8종을 기준으로 기본 피해·명중·추타·특수 적중·치명타·SP·리덕션 무시·강화 옵션을 맞춘다. **가이아 이블 트릭, 크로노스 HP 흡수, 붉은 그림자의 이도류 홀드는 제외한다.** 이번 커밋은 구현 담당자에게 전달하는 보고서만 추가한다.

### 1. 기준 자료 및 제한

- 현재 생산 소스: [2035cb798e4b71a479623a952c5de031ca4caa40](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40), rkern/release-20261203-npcmaker-reload-fix. 최신 관련 release 목록 및 해당 소스에서 실제 두 텍스트와 소비 경로를 확인했다. 이후 통합 릴리스가 존재하면 그 최신본을 먼저 확인한다.
- S1: [2017-05-24 라스타바드 폐허 외 라이브 업데이트 공지](https://www.inven.co.kr/board/lineage/3761/1387). 8종 기본 수치와 강화 보너스의 기준.
- S2: [2017-11-15 내성/적중 개편 공지](https://www.inven.co.kr/board/lineage/3761/1455), [보존 기사](https://www.mk.co.kr/news/sports/8052579). 기술/정령/용언/공포 적중 최종 분류와 추가 옵션.
- S3: [2019-10-30 클래스 케어](https://www.inven.co.kr/board/lineage/3761/1761). 집행검, 타이탄, 붉은 이도류 변경 전→후 수치의 직접 교차검증. 2019년 이후 상향은 적용하지 않는다.
- S4: [2022-11-02 전설·신화 무기 리뉴얼](https://m.inven.co.kr/board/lineage/3761/2109). 바람칼날 STR/CHA/모든 적중/근치, 집행검 추타22 및 +6 추가 강화 보너스 등의 후대 혼입 방지 근거.
- S5: [2015년 최초 8종 소개](https://www.gamechosun.co.kr/webzine/article/view.php?no=129318). 당시 가이아 이블 트릭, 크로노스 흡수, 붉은 이도류 홀드의 존재 근거. S1에 이 세 효과가 명시되지 않으며 사용자가 이번 복원에서 제외하도록 지시했다. 정확한 삭제 날짜가 증명된 것은 아니다.
- S6: [2017-05-17 요정 클래스 케어](https://www.inven.co.kr/board/lineage/3761/1382). 가이아 관통 제거/원거리 치명타 도입 및 무형 화살 2/2 확인.
- 2017 두 라이브 공지와 후대 변경 전 수치를 합성한 2018 목표값이다. 2018 모든 주간 패치, 2018년 말 아이템 원본 덤프 및 비공개 발동률은 완전 확보하지 못했다. 2018년 중 해당 옵션의 별도 변경이 확인되면 근거를 기록하고 정정한다. 실제 운영 DB, 완전한 통합 컴파일, 인게임 수치 검증은 아직 수행하지 않았다.
- **범위 금지:** 다른 무기, 축복/기간제/커스텀 ID, 강화 성공률·기존 아이템의 강화값, 일반 스킬 밸런스, 방어구 발동 이관, NPC/네트워크/CacheD 공통 구조를 무단 변경하지 않는다. 실제 아이템 DB의 ID/name/class/type과 variant 의미 확인 후 본품 8종만 수정한다. 전체 무기 발동 로더 교체는 다음 별도 작업이다.

### 2. 2018년 기준 목표 옵션표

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

### 3. 실제 RKern 텍스트 수정 대상

- [equipment-base.txt](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/equipment-base.txt): 기본 무기 옵션(576개 정의). 본품 8개 행만 변경. 다른 필드 및 아이템 종류/직업/강화 안전수치/무게/재질 등은 해당 근거 없이 덮어쓰지 않는다.
- [equipment-options.txt WEAPON 섹션](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/equipment-options.txt#L12-L168): 추가/강화 옵션. 문법은 inclusive enchant range, STAT:base:perEnchant. 각 기여는 base+E*slope. 여기에 기본 옵션을 다시 넣으면 중복되는 구조다.
- 기본값의 모든 숫자와 현재 추가 옵션의 실제 적용값을 합산한 뒤 정정한다. ID 14012/14061/14086/14134, 2202011~2202014, 617/11121 및 다른 variant는 현행 의미를 확인하기 전 함께 수정 금지. 특히 202011과 2202011의 공용 프로필은 분리하여 본품만 변경한다.

#### 3.1 확인된 현재 값 (직접 읽은 base/script)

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

#### 3.2 권장 데이터 소유권 및 예시 (구현·실행 검증 후 적용)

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

### 4. 텍스트를 바꾸는 것만으로 끝내면 안 되는 실제 실행 결함 후보

#### A. 기본 옵션과 추가 옵션 중복 합산 (확인)

[CUserEquipment.java L934~953](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L934-L953)는 base 근/원치 및 SP를 장착 시 더하고, [setWeapon L559~563](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L559-L563)는 EquipmentEnchantOptions를 추가 적용한다. 따라서 현재 base/option 조합에서 다른 장비를 제외하고도 0강 집행검 근치2%, 가이아 원치2%, 크로노스 근치2%, 타이탄 근치4%가 되는 산술 구조다. 수정 지팡이 SP는 8+7=15(다른 보너스 제외). 목표는 각각 1%, 1%, 1%, 1%, SP7이다.

[EquipmentOptionTable.java L61~80](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/EquipmentOptionTable.java#L61-L80)의 실제 구간 실행, [EquipmentEnchantOptions.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/EquipmentEnchantOptions.java)의 장착/해제/강화 delta/툴팁을 재사용한다. 기존 전체 텍스트 옵션 아키텍처를 재작성하지 않는다.

#### B. 강화당 피해 +2의 실제 산술

[CAttackAction.java L912~921](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L912-L921)에서 WeaponAddDamage의 기본+DB 보너스와 _weaponEnchant를 별도 취득한다. L1680의 C는 기존 E이고 L1737~1739의 무기 피해 계산에 들어간다. 키링크도 L1572에서 E를 더한다. 기존 +E 위에 무기 피해 +2E를 추가하면 +3E가 된다.

2018 목표는 해당 무기 강화 기여 총 +2E이며, 일반 무기 +E는 그대로 유지한다. 필요한 추가 +E는 무기 파트의 기존 정수 산술로 합산하고 weaponCore, 이도류 더블/더블브레이크, 키링크의 MR/배율 단계 및 툴팁과 일치시킨다. 캐릭터 전역 MELEE_DAMAGE_UP/BOW_DAMAGE_UP로 단순 이전하면 E의 피해 위치와 다른 무기 공격/더블 배율이 바뀔 수 있으므로 실제 계약을 검증한다. 가능하면 기존 스크립트 문법으로 소유권을 명확히 하고, 필요 최소한의 해당 무기 정의 필드만 추가하는 방안을 비교한다. 전역 강화 배율 변경 금지.

[WeaponAddDamage.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/datatables/WeaponAddDamage.java)는 weapon_damage 또는 legacy weapon_damege의 추가 명중/피해를 합산한다. 운영 DB에서 본품 8종의 실제 행을 조회하고 base와 중복되는 값만 정리한다. 신규 per-hit SQL/객체/맵 금지.

#### C. 마법 치명타 — 히페리온의 실제 키링크 발동 누락 후보

[ItemStat.java L54~61](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/ItemStat.java#L54-L61)는 BASE_MAGIC_CRITICAL과 MAGIC_CRITICAL_RATE를 각각 다른 누적 필드에 적용한다. [L1Character.java L298~305/L2696~2702](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/L1Character.java#L298-L305)에서 두 getter가 분리돼 있다.

현재 히페리온 텍스트의 MAGIC_CRITICAL_RATE:1:1은 [L1Magic.java L2485~2499](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/L1Magic.java#L2485-L2499)의 일반 마법 치명타에 반영되는 반면, [CAttackAction.calcKeylinkDamage L1555~1564](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1555-L1564)는 INT 기반 + getBaseMagicCritical()*Config + 마안만 읽고 get_magic_critical_rate()를 읽지 않는다. 따라서 적어도 현재 이 경로에서 해당 장비 옵션이 누락될 가능성이 있다.

키링크에 적용할 마법 치명타 옵션의 원래 계약을 확정한 후 히페리온 1+E%p가 정확히 한 번 실제 판정에 반영되는지 검증한다. 단순 두 누적기에 동시에 넣지 않는다. 기존 키링크 1.25배/일반 마법의 기존 배율/Config 적용 및 주문 치명타 경계를 보존한다. 일반 마법 버프와 모든 다른 장비의 치명타까지 전역 변경이 필요한 경우 영향 분석·별도 승인 후 진행. WType.NONE인 옵션 표시 경로도 검사하여 실제 수치와 인벤토리 툴팁/상태창 불일치를 해결한다.

#### D. 가이아 리덕션 무시 — 공격자/피격자 소유권 역전 (확인)

[DamageReductionHelper.java L96~104](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/DamageReductionHelper.java#L96-L104)는 armorDr를 피격자에서 읽는 것에 더해 ignore도 targetPc.getDamageReductionIgnore()에서 읽는다. 가이아 착용자가 공격할 때 무시해야 할 값인데 피격자의 옵션으로 자신의 DR을 줄이는 것은 소유권이 반대인 실행 경로다. [ItemStat.DMG_RED_IGNORE](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/ItemStat.java#L56)는 착용자에게 부여한다. 실제 공격자의 해당 유효 옵션을 읽고 대상 armor DR 범위에서만 차감하도록 검증할 것.

예: +5 가이아 무시14, 대상 고정 armor DR20, 다른 효과 없음. 의도된 DR6, 무시 없는 공격자의 DR20, 대상만 가이아 장착한 경우 대상 자체의 DR2는 보호 옵션으로 유지되어야 한다. 무시 값이 DR을 초과해 추가 피해가 되면 안 된다. 이뮨/스킬 고정 DR/퍼센트 감쇠까지 일괄 무시하지 않는다. PC/NPC 및 근/원/마법의 적용 범위는 원본 증거에 맞춰 확정한다. 현 PC-PC 호출의 ranged 인수가 false인 경로와 NPC calcNpcDamageReduction의 직접 템플릿 DR 처리도 확인한다. NPC DR 적용 여부를 근거 없이 바꾸지 않는다. 전체 공통 DR의 무단 변경 금지.

#### E. 타이탄 HP 구간

[TitanProcEngine.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/titan/TitanProcEngine.java#L20-L55)는 202014를 RING_ITEM_ID라는 이름으로 보유하고 checkEquippedcount가 1이면 +5, 2 이상이면 +10 HP 임계를 더한다. 이미 존재하는 발동 구간 경로이므로 일반 발동 확률 5% 추가로 바꾸거나 텍스트에 다시 더하지 않는다. 실제 도끼 한 개/두 개 장착 허용과 2018 중첩 규칙 및 checkEquippedcount의 실제 무기 카운트를 검증한다. 기존 라이징 및 세 타이탄(락/블릿/매직) 동작과 결정체 소비를 보존한다. 강화당 임계 +1을 새로 만들지 않는다.

### 5. 고유 마법 — 범위 명확화

- 사용자 제외 확정: **가이아 이블 트릭 / 크로노스 HP 흡수 / 붉은 이도류 홀드.** 세 효과를 새로 구현하거나 레거시 함수를 연결하지 않는다. 가이아의 구 관통 옵션도 복원하지 않는다. 다른 무기의 흡수/홀드 효과를 전역 제거하지 않는다.
- 2017 공지에 남은 바람칼날 HP 흡수, 수정 결정체 지팡이 라이트닝 스트라이크, 히페리온 다크 미티어는 기존 데이터 및 실제 정상 공격 경로의 연결을 확인한다. 두 마법의 강화당 발동률 +1%p와 강화 피해 증가를 별도로 구현·검증한다.
- 현재 [CAttackAction.java L1283~1405/L1654~1778](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1283-L1405) 일반 공격 계산과 commit 경로에서 ItemSkillModelLoader.getAtk()/L1WeaponSkill 호출을 확인하지 못했다. [WeaponSkillTable](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/datatables/WeaponSkillTable.java) 및 [ItemSkillModelLoader](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/proc/ItemSkillModelLoader.java)는 레거시로 남아 있다. 실제 다른 호출 경로/운영 DB를 확인하여 이 세 확인된 효과의 누락 여부를 판정한다. 이름이 표기된 것만으로 발동 구현 완료로 보고하지 않는다.
- 기본 발동률, 피해량/흡수량, MR/속성/GFX, 단일/광역 대상은 당시 클라/공지 및 실제 참고팩을 확인한 값만 적용한다. 미확인 값은 설정과 출처를 분리한다. 필요하다면 기존 방어구 이관 보고서의 NC TriggerSkillByAttack 구조를 후속 무기 작업에서 재사용하되 이번 전체 무기 로더 재작성은 하지 않는다. 무기 공격 이벤트에 부수 효과 중복/재귀/명중 실패 발동 금지.

### 6. 구현 담당자 필수 독립 검증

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


---

## 부록 C — 정식 아이템 옵션 opcode·ETC 표기

## RKern — 아이템 옵션 정식 클라이언트 표기 복원 / 타이탄·ETC 툴팁 전수 감사

작성일: 2026-12-03 KST. 사용자 최종 요구: **마법 치명타, 리덕션 무시, 근거리·원거리 치명타, 타이탄 계열 발동 구간 등 클라이언트에 정식 옵션 번호가 존재하는 항목은 문자열 설명으로 표시하지 않는다. ItemPresentOutStream의 실제 숫자 opcode와 정확한 payload 폭으로 구현한다. ETC 아이템도 인형에 한정하지 않고 실제 옵션을 정식 표기로 복원한다.** 이번 커밋은 구현 담당자에게 전달할 보고서만 추가한다.

연계: [2018 집행급 무기 8종/텍스트 옵션표 감사](https://github.com/choeyeonggeol16-sketch/1234/blob/7ae70163662f9450e1e4712b46d03ab5ad4a33f2/reports/RKern_Lineage_2018_Legendary_Weapons_8_Equipment_Script_Audit_20261203.md).
기준: [2035cb79](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40)의 실제 관련 소스와 사용자가 첨부한 ItemPresentOutStream.java 텍스트를 읽었다. 통합 최신본이 갱신되면 새 기준으로 재대조한다. 운영 클라이언트 디코더 및 실제 인게임 패킷은 아직 검증하지 않았다.

### 1. 정식 옵션 opcode 계약

아래는 첨부한 '붙여넣은 텍스트(1)(20261203-103120).txt'와 최신 저장소 [ItemPresentOutStream.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/utils/ItemPresentOutStream.java)에 있는 writer의 실제 번호/폭이다. opcode는 십진수, payload는 opcode 다음에 오는 바이트 수이다.

| 정식 옵션 | 기존 writer | opcode | payload |
|---|---|---:|---:|
| 기본 무기 소/대 피해 | writeDMG | 1 | 1+1 |
| 무기 명중 / 추가 피해 | writeWeaponHIT / writeAddDMG | 5 / 6 | 각각 1 |
| 사용 가능 클래스 | writeClass | 7 | 1 |
| STR/DEX/CON/WIS/INT/CHA | writeaSTR_Bu 등 | 8~13 | 각각 1 |
| 최대 HP / MR | writeAddMaxHP / writeAddMR | 14 / 15 | 각각 2 |
| MP 흡수 | writeMpDrain | 16 | 없음 |
| SP | writeAddSP | 17 | 1 |
| 원거리 명중 | writeLongHIT | 24 | 1 |
| 불/물/바람/땅 저항 | writeRegistFire 등 | 27~30 | 각각 1 |
| 최대 MP | writeMaxMP | 32 | 2 |
| HP 흡수 | writeHpDrain | 34 | 없음 |
| 원거리 피해 | writeLongDMG | 35 | 1 |
| 경험치 보너스 | writeAddEXP | 36 | 1 |
| HP/MP 회복 | writeAddHPPrecovery / writeAddMPPrecovery | 37 / 38 | 각각 1 |
| 마법 적중 | writeMagicHIT | 40 | 1 |
| 근거리 피해/명중 | writeShortDMG / writeShortHIT | 47 / 48 | 각각 1 |
| **마법 치명타** | **writeMagicCritical** | **50** | **2** |
| PVP 추가 피해/감소 | writePVPAddDMG / writePVPAddDMGdown | 59 / 60 | 각각 1 |
| 대미지 감소 | writeDMGdown | 63 | 1 |
| 확률 대미지 감소 | writeDMGdownprobability | 64 | 확률1+감소1 |
| 물약 회복 | writePotionrecovery | 65 | 양1+율1 |
| HP/MP 절대 회복 | writeaHPUP / writeaMPUP | 87 / 88 | 각각 1 |
| 마법 회피 | writeMagicDodge | 89 | 4 |
| 소지 무게 증가 | writeAddWeight | 90 | 2 |
| 관통 | writePenetrate | 94 | 1 |
| 확률 추가 피해 | writeAddDmgPer | 95 | 피해1+확률1 |
| 회복 악화 방어 | writeHealDefence | 96 | 1 |
| **대미지 리덕션 무시** | **writeReductiondown** | **97** | **1** |
| 원거리 치명타 | writeLongCritical | 99 | 1 |
| 근거리 치명타 | writeShortCritical | 100 | 1 |
| 포우 슬레이어 피해 | writeaFouslayer | 101 | 1 |
| **타이탄 계열 HP 발동 구간** | **writeaTitan** | **102** | **1** |
| 확률적 근거리 피해 | writeaPercentDmg | 103 | 1 |
| 무기 피해 표기 | writeWeaponDmg | 107 | 1+1 |
| 무기 속성 피해 | writeAttrDmg | 109 | 1 |
| 축복 소모 효율 | writeaBlesssomo | 116 | 2 |
| 기술/정령/용언/공포/모든 내성 | writeability_resis 등 | 117~121 | 각각 1 |
| 기술/정령/용언/공포/모든 적중 | writeability_pierce 등 | 122~126 | 각각 1 |

#### 출력 정책 — 반드시 지킬 것

- 위 정식 옵션을 writeText(39)나 writeS("마법 치명타 +N")와 같은 임의 문자열로 대체하지 않는다. 장비와 ETC 모두 동일 원칙. 문자 인코딩/색상 코드로 수치를 흉내 내지 않는다. 정식 번호/폭의 실제 패킷 바이트를 검사한다.
- 별도 설명, 아이템 사용법, 고유 마법명(opcode73/74), 정식 숫자 번호가 확인되지 않는 옵션의 설명은 기존 방식 유지. ER/DG 등은 실제 클라 지원 번호가 확인된 뒤만 숫자화한다. 번호를 추측하거나 다른 옵션의 번호를 재사용하지 않는다.
- writePositiveC/H/D는 0 이하를 생략하지만 상한 검증은 하지 않는다. 실제 클라 signed/unsigned 및 수치 단위를 검증하고 정의 단계에서 잘못된 값은 거부한다. 0/음수/표현 불가능 범위를 검증 없이 byte 절삭, 잘못된 양수, 가짜 opcode, 문자열 대체 또는 조용한 누락으로 처리하지 않는다. 실제 지원 범위를 넘는 값의 처리 방안은 클라 검증 후 결정한다.
- writeAddWeightPer도 opcode65를 쓰지만 물약 회복과 payload 폭이 다르므로 원본 디코더 확인 전 임의 변경 금지. 특수 writeAddStun의 writeH(0x521)도 그대로 유지. 문자열이 필요한 경우 기존 MS949/종단 형식 유지.

### 2. 실제 장비 툴팁 연결 감사

[EquipmentOptionPresentation.java L22~64](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L22-L64)는 이미 MAGIC_CRITICAL(50,2), REDUCTION_IGNORE(97,1), BOW_CRITICAL(99,1), MELEE_CRITICAL(100,1), MAGIC_DODGE(89,4), 특수 적중/내성을 별도 Line으로 매핑한다. ItemStat.WType.NONE만 보고 전부 미표기라고 단정하지 않는다.

그러나 아래 문제를 직접 확인했다.

1. [L45/L254](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L246-L266): MAGIC_CRITICAL_RATE만 정식 마법 치명타 Line에 들어가고 BASE_MAGIC_CRITICAL은 writeStatText("기본 마법 치명타", ...)로 별도 텍스트 출력된다. 사용자 요구와 충돌한다. 두 누적 필드의 실제 공격 기여와 Config.CHARACTER_MAGICCRI_RATE를 구분하여 해당 아이템 단독의 실제 마법 치명타 기여를 한 번 정식 opcode50으로 표시한다. 키링크/일반 마법에서 효과가 달라지면 실행 의미를 먼저 검증하고 표시를 날조하지 않는다. 단순 두 필드 숫자 합산 금지. 기존 집행급 보고서의 실제 키링크 적용 누락 감사와 연계.
2. [L125~133](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L125-L133): Line.write는 유효 범위의 양수만 writeNumericOption으로 쓰고, 그 밖의 값은 full에서 writeText(label + signed(value))로 대체한다. 이 분기를 검토하여 정식 옵션에 문자열 대체가 발생하지 않게 한다. 실제 리덕션 무시가 텍스트로 보이는 경우 해당 값/registry tooltipText/클라 decoding/전송 경로 중 원인이 무엇인지 패킷으로 확인한다. 현재 정상 양수의 REDUCTION_IGNORE Line 자체는 이미 opcode97이므로 무조건 없애거나 이중 추가할 필요 없다.
3. [L159~194](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L159-L194): 기본+EquipmentEnchantOptions.collectTooltipModifiers+ItemEffectRegistry.collectModifiers가 합산되는 기존 구조를 유지한다. equipment-base.txt와 equipment-options.txt의 실제 장착 기여가 동일 출력 정의로 이어져야 한다. 기존 registry의 설명 텍스트에 같은 정식 옵션이 중복 포함되어 있으면 해당 중복 문구만 제거한다.
4. [L196~218](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L196-L218): 무기 강화값 표시와 실제 강화당 +2 피해가 일치하는지 앞 보고서와 함께 검증한다. opcode2와 opcode107의 실제 클라이언트 처리 의미를 검증하고 강화 표시를 두 배로 바꾸거나 보너스를 두 번 표시하지 않는다.
5. HP/MP 흡수 및 확률 DR/발동 피해/포우/타이탄 등 기존 writer가 있는 실제 옵션은 등록된 실행 정의로부터 추가 출력한다. 아이템 이름이나 설명 텍스트에만 존재하는 비활성 효과는 활성 옵션이라고 표시하지 않는다. 사용자 제외 이블 트릭/크로노스 흡수/붉은 이도류 홀드는 복원하지 않는다.

#### 2.1 타이탄 락·블릿·매직 구간

[ItemPresentOutStream.writeaTitan](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/utils/ItemPresentOutStream.java#L556-L559)는 opcode102 + 1바이트를 기록한다. 현재 EquipmentOptionPresentation의 Line/writeEquipment/writeDetails에는 해당 출력 호출이 없다.

[TitanProcEngine.java L20~55](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/titan/TitanProcEngine.java#L20-L55)는 202014 장착 개수에 따라 1개 +5, 2개 이상 +10을 HP 임계값에 더한다. 변수명 RING_ITEM_ID/ringBonus는 실제 무기 의미와 다르지만 이번 표시 작업에서 불필요한 실행 구조 변경 금지.

- 타이탄의 분노(202014) 아이템 단독 기여는 writeaTitan(5), 16진수 66 05로 표기한다. 일반 발동 확률 +5%가 아닌 **HP 발동 구간 +5%p**다.
- 두 자루 합계, 라이징, 현재 HP를 개별 무기 툴팁에 넣지 않는다. 기존 실행 정의의 단일 공유 상수/데이터를 재사용한다. variant 및 다른 옵션은 실제 발동 계약을 확인한 뒤 표시한다.
- 2018 기준 뱀파이어 인형 구간 제거 등 기존 밸런스 지시 유지. 인형 정상 표기와 타이탄 실제 반격/촉매/피해/임계 실행은 보존한다.

### 3. ETC 옵션 누락 — 실제 경로와 해결 범위

[L1ItemInstance.java L972~981/L1122~1124](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L972-L981) -> [CItemAssemblerSendToCLNT.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/CItemAssemblerSendToCLNT.java) -> [CItem.java L16~39](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/CItem.java#L16-L39) -> [EtcItemPresentation.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EtcItemPresentation.java).

| 경로 | 현재 실제 동작 | 문제/조치 |
|---|---|---|
| AssembleItemInfo / 일반 BorrowInventoryStatus | writeFull | 기존 정상 효과 유지 |
| AssembleItemForPc | compact=true, ETC는 writeBase만 | 실제 ETC 사용 효과와 스탯을 전부 건너뜀. 핵심 정식 옵션 보존 필요 |
| AssembleBriefItemInfo | ETC writeBrief | BRIEF 미정의 일반 ID의 옵션 누락 가능 |
| BorrowInventoryStatus의 BRIEF 대상 | writeBrief | 기존 특수 구분 설명 보존, 실제 필요한 옵션 검토 |
| BorrowLegacyStatus | 미확인 아이템 null, full 길이>255이면 compact | ETC compact에서 재질/무게 중심으로 축소, 핵심 옵션 누락 가능 |
| SC_ItemStatus | unsigned byte 길이, null은 0 | 실제 송신 경로·갱신 후 클라 표시 확인 |

EtcItemPresentation.writeFull(L100~125)은 base -> BEFORE_DOLL -> DollOptionPresentation -> BEFORE_POTENTIAL -> CashScrollPotionEffects -> 잠재력 -> DETAIL -> CookingRegistry -> 레벨/화살/거래 정보를 출력한다. 인형 외에도 full 경로에 이미 정상 출력하는 ETC가 있으므로 사용자 관찰이 모든 ETC에서 재현되는지는 실제 패킷으로 확인한다.

#### 3.1 ETC 텍스트 스크립트와 정식 숫자 출력

[etc-item-tooltips.txt](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/etc-item-tooltips.txt)는 읽어서 집계한 결과 343개 규칙, 283개 서로 다른 ID를 포함한다. BEFORE_DOLL 113, BEFORE_POTENTIAL 211, DETAIL 15, BRIEF 4. BRIEF는 특수 구분 텍스트용 14개 ID에 대한 4개 규칙만 존재한다.

- EtcItemPresentation.NumericOption(L26~51)은 일부 HP/MP/피해/명중/DR/회복/STR/DEX/CON/INT/정령 내성만 연결한다. 위 정식 writer와 일치하도록 필요한 모든 수치형 옵션을 확장하거나 기존 공통 매핑을 재사용한다. 숫자 옵션은 script의 TEXT 행으로 작성하지 않고 의미 있는 숫자 키로 정의한다. 예: MAGIC_CRITICAL -> writeMagicCritical, REDUCTION_IGNORE -> writeReductiondown, MELEE_CRITICAL/BOW_CRITICAL -> 각 writer, TITAN -> writeaTitan. 키 이름은 실제 기존 parser와 충돌 여부 확인 후 결정한다. HP/MP 흡수 같은 값 없는 flag와 확률 DR 같은 두 값 옵션은 정확한 payload schema를 적용한다.
- 실제 ETC itemId와 사용 처리의 계약을 전수 대조한다. 요리·물약·버프 주문서·스킬북·부적/소지형 효과·화살/스팅·변신/텔레포트·기간제·상자·펫 장비 등을 구분한다. 실제 스탯 효과 없는 재료/촉매에 허위 보너스를 추가하지 않는다.
- [CashScrollPotionEffects.java L70~85](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/function/CashScrollPotionEffects.java#L70-L85)와 [CookingRegistry.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/cooking/CookingRegistry.java)는 실제 사용/적용 정의에 연결된 툴팁 경로를 갖는다. 우선 재사용하며 같은 수치를 ETC 스크립트에 다시 하드코딩하지 않는다. 스킬북 습득 레벨/클래스/종류도 최신 2018 스킬 복원 정의와 연결해 과거 텍스트와 충돌하지 않도록 한다.
- 현재 정상 인형의 [DollOptionPresentation.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/DollOptionPresentation.java), doll registry, 잠재력 설명은 정상 동작을 보존한다. 인형에 실제 숫자 opcode가 있는 옵션도 중복 텍스트가 없는지 확인하되 정상 출력 경로를 일괄 재작성하지 않는다.
- 수치형 효과, 지속시간, 사용 조건, 실제 마법명, 기타 설명을 분리한다. 정식 opcode 없는 설명 문구까지 모두 없애는 것이 아니다. 스크립트 원본과 실제 효과가 불일치하면 사용 로직을 바꾸지 않고 근거에 맞게 표시를 수정한다.

### 4. 패킷 길이/표시 호환성

[CItemAssemblerSendToCLNT.java L54~71](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/CItemAssemblerSendToCLNT.java#L54-L71)과 [SC_ItemStatus.java L27~39](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_ItemStatus.java#L27-L39): legacy 툴팁 길이는 1바이트 최대255. 전체 크기를 제한 없이 늘리거나 writeC(256 이상)를 보내면 뒤 옵션/패킷 해석이 깨진다.

- 장비/ETC 모두 compact에서도 실제 핵심 정식 숫자 옵션을 먼저 보존한다. 장문 부가설명 우선순위/유효한 완전한 레코드 단위의 축약 정책을 검증한다. 중간 바이트나 MS949 문자 절단 금지. full/compact 모두 불가능한 경우 기존 클라의 다른 지원 패킷이 있는지 확인하고 미해결로 보고한다. 임의 프로토콜 확장 금지.
- 미감정/감정, 소유자와 조회자 직업 차이, 거래/상점/창고/지면, 획득/재접속/강화/수량 변경 후 실제 업데이트 호출을 전수 찾는다. 인벤토리 정상 경로만 수정하고 다른 조회 경로에서 옵션이 사라지는 문제를 방치하지 않는다. CItem에서 예외를 잡고 partial bytes를 반환하는 경로도 실제 디코더로 검증한다.
- 기존 ItemPresentOutStream.borrow/close 재사용 및 직접 프레임 복사 수명 유지. 아이템마다 임시 배열/맵/문자열을 대량 생성하거나 새로운 전역 락, 네트워크 스레드, 큐를 추가하지 않는다. 표시 실패가 아이템 사용/강화/거래 확정성에 영향을 주면 안 된다.

### 5. 필수 독립 검증 및 완료 판정

1. 최신 전체 SRC/스크립트/운영 DB SHA와 실제 클라이언트 버전을 고정한다. 첨부 writer 및 클라이언트 decoder/실제 패킷으로 정식 opcode의 폭/부호/단위/표기 문구를 확인한다. JDK21 전체 컴파일 및 기존 테스트.
2. golden byte 검사: 마법 치명타 6% = 32 06 00, DR 무시14 = 61 0E, 원치6% = 63 06, 근치6% = 64 06, 타이탄5%p = 66 05 (모두 16진수; 첨부 BinaryOutputStream의 기존 little-endian 계약 검증). 개별 레코드 및 복합 tooltip의 decode 결과를 비교한다. 정식 옵션이 opcode39 문자열로 출력되지 않는지 파싱해서 확인한다. 단순 바이트 39 검색은 payload 오인 가능하므로 금지.
3. 집행급 8종 +0/+1/+3/+5/+8/+10과 무기·방어구·장신구·ETC 실제 정의의 모든 옵션에서 표시값과 장착/사용 효과를 비교한다. 기본/강화 중복 가산, 실제 마치 기여, DR 무시 공격자 소유권, 타이탄 임계를 별도 검증한다.
4. +5 히페리온 무기 단독 마치6%, +5 가이아 DR 무시14 및 원치6%, +5 집행검 근치6%, 타이탄 단일 HP 구간5%p라는 연계 보고서 목표의 정식 UI 표시를 실제 클라로 확인한다. 이 수치 목표와 실제 역사적 미확인 값은 구분한다. 기타 기존 효과·커스텀 장비를 전역 변경하지 않는다.
5. ETC 규칙 343개/283 ID와 실제 effect registry 및 DB ETC 전체를 비교해 정상, 누락, 미정의, 효과 없음으로 분류한다. 같은 아이템의 full/compact/brief에서 필수 정식 옵션이 유지되는지 검사한다. 인형, 요리, 버프 주문서, 혈맹 버프, 기간제, 화살, 스킬북 및 일반 재료 대표 사례를 실제 인게임 확인.
6. 길이 0/1/254/255/256 이상, 1/2/4바이트 경계, 한국어 MS949, 음수와 초과값, 중첩된 borrow, 연속 아이템 패킷을 검증한다. 뒤 아이템 패킷 깨짐, 옵션이 통째로 사라짐, 이전 아이템 정보 잔류, 중복/가짜 옵션 0건. 기존 미감정 정보 비노출 및 기간제 표시 유지.
7. 전송 경로별 실제 패킷 캡처와 인게임 스크린샷을 제출한다. Java 메서드 존재/단위 테스트만으로 실제 표기가 정상이라고 보고하지 않는다. 미검증 클라 opcode 또는 실제 효과가 확인되지 않은 항목은 별도 기록한다.

**결론:** 장비 및 ETC의 정식 옵션 표기는 실제 클라이언트 숫자 opcode로 통일한다. 마법 치명타·리덕션 무시·타이탄 등의 텍스트 우회 금지. 기존 정상 인형/아이템 실행은 보존. 실제 운영 클라이언트 검증이 완료되어야 해결로 판정한다. 이번 커밋에는 보고서만 추가하며 생산 소스/DB/스크립트는 수정하지 않았다.


---

## 부록 D — 방어구·장신구 발동 및 할파스

## RKern — NC식 장비 발동 스킬 통합 (방어구·장신구만) / 할파스의 가호·신의

작성일 2026-12-03 KST. 사용자 지시: 기존 ItemSkillModelLoader의 방어구 처리 및 방어구 DB 설정은 완전 이관 후 삭제. 무기 발동은 이번 범위에서 절대 변경하지 않는다. 발라카스·파푸리온·린드비오르·반방·반투·룸티스·스냅퍼·요정족·할파스를 같은 장비 발동 스킬 구조로 처리한다.

### 1. 분석 기준 및 상태

- 실제 최신 GitHub [2035cb798e4b71a479623a952c5de031ca4caa40](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40), rkern/release-20261203-npcmaker-reload-fix. 해당 SRC ZIP 1685 entries의 중앙 디렉터리 및 GitHub mirror 관련 Java/스크립트 확인.
- 사용자 참고팩 src22(1).zip, SHA256 a2ee03c65d876823ab0b33a690ba86db567b67ff148a8b35a213910f6aa615f5. 실제 압축 해제 후 ArmorProcEngine, 각 방어구 Procs, EquipmentEffectHelper, DamageReductionHelper, L1EquipmentSlot 및 아이템 표시 코드를 읽었다.
- 과거 DB 백업 sql(1).zip (sql/net.sql, 2026-12-01 03:03 파일 시간, 2026-12-02 업로드): tb_itemskill_model 178행 전수 분류, 방어구 19행, 무기 159행. 현재 운영 DB와 일치 여부는 구현 담당자가 재확인한다.
- NC L2OFF 복원 소스 [abbb2e5f474d40cf12539a8e97fddc52474ed95e](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 상태: 실제 분석 및 구현 지시서. 최신 전체 SRC를 실행 환경에 복사하여 통합 컴파일/실제 MySQL 검증하지 못했으므로 생산 코드 및 DB는 아직 수정하지 않았다. 보고서의 완료를 구현 완료로 보고하지 않는다. 운영 전 아래 독립 검증 필수.
- **금지:** 무기 ItemSkillModelLoader.getAtk(), 무기 데이터 159행(백업 기준), 무기 모델 클래스, 무기 마법/흡수/발동 순서, 네트워크, NPC AI, CacheD 공통 구조를 임의로 변경하지 않는다. 신규 워커·스레드·큐·전역 락 및 공격별 객체 생성 금지.

### 2. NC에서 확인한 실제 아키텍처

| 실제 NC 이름 | 근거와 역할 |
|---|---|
| CItem / CSkillInfo | [Item.cpp L1636~1647](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L1636-L1647): 고정 item/critical/attack/magic skill 및 item skill list를 스킬 정의에 연결. |
| User::ValidateItemSkills | [UserSkill.cpp L1934~1982](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSkill.cpp#L1934-L1982): 장착 슬롯의 아이템을 식별·중복 제거하고 조건이 맞는 스킬을 획득/삭제. |
| CCreatureSkillMod / p_trigger_skill_by_attack | [SkillFxFuncPump.cpp L187~226](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncPump.cpp#L187-L226): 스킬 정의 해석, 발동 등록 및 활성 상태 갱신. |
| p_trigger_skill_by_dmg | [SkillFxFuncPump.cpp L105~143](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncPump.cpp#L105-L143): 피격 조건/확률/대상 정보 및 활성 상태 등록. |
| CCreature::CheckTriggerSkillCondition | [CreatureTrigger.cpp L62~100](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CreatureTrigger.cpp#L62-L100): trait, 거리, operate condition 및 reuse deadline을 검사/등록. |
| TriggerSkillByDamage / TriggerSkillByAttack | [CreatureTrigger.cpp L102~238](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CreatureTrigger.cpp#L102-L238): 활성 trigger만 검사, 피해량·공격자/대상·치명타·확률·재사용 조건 확인 후 serializer로 발동. |

NC 소스에는 lock과 map snapshot 및 CSerializedTriggerSkillMessage 할당도 존재한다. RKern에는 그 비용을 복제하지 않는다. 장착 시에만 상태 구성, 기존 CCreatureSkillMod 및 실제 전투 소유권/원자적 HP 변경을 사용한다. L1 아이템 발동 수치와 즉시 피해 산술은 참고팩/본서버 공개 자료의 계약으로 별도 구현한다. NC L2OFF를 할파스의 실제 2019년 L1 서버 소스라고 간주하지 않는다.

### 3. 참고팩 실제 방어구 발동 계약

경로: src/l1j/server/server/model/character/ItemSkill/Armor/ 및 ItemSkill/Helper/EquipmentEffectHelper.java. 확률 0..100% clamp, 동일 공격/피격에서 각 합법적인 발동 조건만 한 번 판정.

| 아이템 ID | 효과 | 확률/인챈트 | 효과량/연출 |
|---|---|---|---|
| 22208,22209,22210,22211 | 발라카스 치명타 | 2+max(0,E-6)% | 15841. 실제 helper 호출은 공격 측이며 등록의 ON_TAKING_DMG 명칭은 잘못되어 있으므로 복사하지 않는다. 22208/09/11 근거리, 22210 원거리, 22211 마법 별도. |
| 22200~22203 | 파푸리온 HP 회복 | 5% | E<=6:75~82, E=7:84~91, E=8:93~100, E>=9:102~109, SFX 2187. |
| 22204~22207 | 린드비오르 MP 회복 | 5+max(0,E-4)% | ID 순서대로 9~14,10~15,17~24,21~30 MP. 성공 후 5000ms reuse, SFX 2188. |
| 22263 | 반역자의 방패 | 2E% | 고정 피해 감소 50, SFX 6320 broadcast. |
| 900090 | 반역자의 투구 | E% | 고정 감소 20, SFX 6320 broadcast. |
| 900045,900070 | 페어리의 가호 | 5% | HP 32~42, SFX 13431. |
| 900046,900071 | 신성한 요정족 방패 | E% | 감소 10, SFX 14543. 등록 함수는 존재하나 참고팩의 실제 최종 호출 경로는 불명확하여 새 연결의 동작을 검증. |
| 222340,222341 | 검은빛 귀걸이 일반/축복 | max(0,E-3), max(0,E-2)% | 공격 +20 피해, SFX 13931 본인만. |
| 22229,222337 | 붉은빛 귀걸이 일반/축복 | max(0,E-3), max(0,E-2)% | 감소 20, SFX 12118 본인만. |
| 22226,222332 | 스냅퍼 체력 반지 일반/축복 | max(0,E-6), max(0,E-5)% | 감소 20, SFX 12118 본인만. |

E는 실제 장착 아이템 강화 수치. 참고팩의 reduction 그룹은 방패→투구→귀걸이→반지1→반지2에서 각각 성공 후보를 추첨한 후 가장 큰 감소량 하나만 적용하고 그 SFX만 보낸다. 같은 값은 먼저 선택된 후보 유지. 실제 2개 귀걸이/4개 반지 슬롯 등 최신 RKern 장착 가능 수를 감사하여 유효한 모든 슬롯의 중복 및 순서를 명시하고, 임의로 1개/2개 제한하거나 동일 class ID를 가진 서로 다른 실제 아이템을 중복으로 제거하지 않는다. 신성한 요정족 방패를 이 그룹에 합칠 경우 참고팩과 다른 결정임을 기록한다.

파푸/페어리 회복: 난수 포함 원래 회복량→워터라이프가 있으면 1회 소모 및 x2→폴루트워터 / PAP_REDUCE_HELL 각각 정수 1/2→BLACKELDER_DEATH_HELL/DEATH_HEAL/DEATH_HEAL_Mob 중 하나가 있으면 최종 회복량의 30%를 HP 감소로 전환. 최신 RKern 스킬 ID/효과/회복 helper의 실제 의미를 대조한다. 죽은 캐릭터 부활, 보호 무시, HP 0 사망 누락, 워터라이프 이중 소모 금지. 참고팩의 직접 get/setCurrentHp read-modify-write를 복사하지 않는다.

발라카스의 근/원 치명타는 일반 치명타와 별도 발동 조건으로 원래 무기 최대 난수 계산에 합치고 이미 치명타일 때 추가 추첨/이펙트 정책을 실제 참고 호출부로 확인한다. 마법은 실제 마법 치명타 산술 및 키링크 분리 유지. 발라카스 15841 SFX와 일반 치명타 패킷을 동일 발동에서 중복 송신하지 않도록 확인한다. 근/원/마법을 모두 피해 후 별도 공격으로 다시 적용하면 안 된다.

### 4. 최신 RKern의 기존 구현 및 이관 대상

- [ItemSkillModelLoader.java L38~117](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/proc/ItemSkillModelLoader.java#L38-L117): tb_itemskill_model 읽고 _models_atk, _models_def 분리, getAtk/getDef. 무기 쪽은 그대로 둔다.
- [L1PcInstance.java L2613~2720](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L2613-L2720): 피해 적용 중 _equipment.getArmors() 전체를 반복 조회하며 getDef 및 model.get 호출. 현재 방어구 리덕션으로 피해가 0 이하가 될 때 10으로 만드는 기존 코드와 맨손 1/2 피해 예외가 있다. 참고팩의 리덕션 위치/0 floor와 충돌하므로 명시적으로 결정하고 회귀 검사. 일반 기존 스킬 DR/무기/맨손 규칙을 잘못 고치지 말 것.
- [DamageReductionHelper.java L31~117](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/DamageReductionHelper.java#L31-L117): 확률 DR 자리가 비어 있고 고정/스킬/퍼센트 DR 및 버닝/퓨리 순서가 이미 정의됨. 동일 방어구 발동을 victim applyReceivedDamage와 양쪽에 중복 연결하지 않는다.
- [CAttackAction.java L1300~1420](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1300-L1420), L1654~1778: 명중/피해 계산, crit, weapon, doll, PVP DR 및 burn/fury 단계. 실제 근거리/원거리 인수 확인(일부 기존 PVP DR 호출은 ranged=false). 발동으로 다른 스킬을 실행하더라도 발동 스킬 자체가 재귀적으로 동일 장비를 발동하지 않도록 명확한 event 계약.
- [CUserEquipment.java L693~729, L779~802, L1101~1116](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L693-L729): 적용 장비 목록, 실제 equip/unequip, 강화 옵션 갱신. 기존 장비 트랜잭션, 로그인 복원 및 CacheD 계약 유지.
- [CRegenController.java L138~169/L363~378](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L138-L169): 발라카스 착용 시 16초마다 MP4, 파푸/린드 주기 연출이 이미 있다. 이는 피격 발동과 별개인 기존 주기 동작이다. 제거하거나 중복 신규 타이머를 등록하지 말고 장비 활성 상태를 재사용한다.

### 5. 기존 방어구 DB 19행의 정확한 이관 범위 (백업 기준)

구 DB 방어구 19개: 체력회복 7개, 마나회복 4개, 확률리덕션 8개.

- 체력회복: 22200,22201,22202,22203,900029,900045,900070.
- 마나회복: 22204,22205,22206,22207.
- 확률리덕션: 22226,22229,22263,222332,222337,900046,900071,900090.
- **900029 용의 호박 갑옷 누락 방지:** 기존 default_prob=6, condition=0, e_prob=0, min=15,max=30, stat_val=none, e_val=7, e_valweight=3%, SFX2183. 기존 Def_HpRegen/ItemSkillModel 실제 calcEnchant는 E>7일 때 (E-8)*3% 적용. ARMOR_BLESSING 500ms 보호와 GameUtils.calcHealing 의미는 기존 경로에 맞추어 보존. 참고팩 ArmorProcEngine에 없는 이 효과를 삭제하지 말고 새 정의에 옮긴다.
- 22200~03 및 22204~07의 기존 DB 확률은 10%이며 참고팩 새 값은 5% 계열. 이는 사용자가 승인한 참고팩 발동 계약으로 바꾸는 의도적인 밸런스 변경이다. 반방/요정족 방패/귀걸이/반지의 차이도 같은 원칙. 변경 전/후 수치표를 테스트 보고서로 남긴다.
- 이관 대상은 현재 실제 운영 DB 전체에서 다시 조회하고 unknown defense row가 한 개라도 있으면 먼저 변환한다. 19행이라는 과거 수치를 하드코딩해 삭제하지 않는다.
- DB 마이그레이션: 방어구 행의 백업 및 정확한 타입 3종별 검증, 새 스크립트와 실제 실행 동등성 확인, staging 적용/재기동 후에만 방어구 행을 삭제한다. tb_itemskill_model 테이블 전체 DROP 금지. 무기 행의 모든 값/건수/해시 보존. 예시 삭제 조건은 type IN ('방어구-체력회복','방어구-마나회복','방어구-확률리덕션'); 실제 서버 사전 검증 및 rollback 절차를 갖춘 후 실행.
- 이관 완료 시 ItemSkillModelLoader의 _models_def, getDef, defense parse 분기/import 및 Def_HpRegen/Def_MpRegen/Def_ProbReduction 제거(다른 참조 0 확인 후). 해당 loader의 reload/release 및 getAtk는 정상 유지. ARMOR_BLESSING 공유 용도는 전수 검색 후 방어구 전용으로 확인되는 잔재만 삭제. 무기용 스킬 및 모델 로딩 로직을 변경하지 않는다.

### 6. 할파스: NC 2019년 리니지 PC 업데이트에서 확인되는 계약

2019-10-30 업데이트 공지 재게시본: https://www.inven.co.kr/board/lineage/3761/1761 . 2019-12-06 파워북 기반 정리: https://6sword.com/l1/guide/616 . 원본 NC 페이지 직접 조회 및 L1 2019 서버 내부 코드 확보는 못 했다. 12초 지속 시간은 파워북 기반 2차 자료에서 확인됨. 리니지M과 혼용하지 않는다.

| ID(우리 팩) | 갑옷 | 효과 |
|---|---|---|
| 123111 | 할파스의 마력 | 마법 치명타 +5%, HP/MP 발동 및 생존기 |
| 123112 | 할파스의 예지력 | 원거리 치명타 +5%, 동일 발동 |
| 123113 | 할파스의 완력 | 근거리 치명타 +5%, 동일 발동 |

최신 [equipment-base.txt L1475~1477](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/equipment-base.txt#L1475-L1477) 및 [equipment-options.txt L308~316](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/equipment-options.txt#L308-L316)에 갑옷 3종, 치명타 +5%, DR=7+2E가 이미 정의돼 있다. 동일 스탯을 신규 발동 코드에 또 추가하지 않는다. 초기 2019년 10월 공지와 12월 파워북의 내성 등 옵션은 다를 수 있다. 기존 RKern 옵션 변경은 별도 범위.

**할파스의 가호 (Halphas blessing):** 피격 시 확률 발동, HP/MP 대폭 회복, 강화마다 확률/회복량 증가. 연출은 +0~2 / +3~4 / +5 이상 구분. 정확한 강화별 확률, HP/MP 수치, 최소 HP, 발동 재사용 시간, gfx ID는 미확인. 참고팩의 할파스 착용/표시 옵션은 확인했으나 ArmorProcEngine의 할파스 전용 가호/신의 실행 핸들러는 찾지 못했다. 임의 수치를 실제 본서버 수치로 배포 금지.

**할파스의 신의:** HP가 10 이하에 도달할 때 자동 발동, HP 100% 회복, 12초 동안 PVP 피해 리덕션 대폭 증가(파워북 기반), 기본 쿨타임 22시간, 강화당 리덕션 상승 및 쿨타임 감소. 본인·파티원에게만 연출(파워북 기반). 강화별 DR 수치 및 쿨타임 감소량, lethal hit 포함 여부/회복 방해 디버프와의 상호작용/쿨타임 소유 단위는 원본 추가 확인 필요.

- NC CCreature::CheckTriggerSkillCondition의 reuse timestamp와 CCreatureSkillMod 활성 조건 구조를 적용한다. 가호는 TriggerSkillByDamage, 신의는 HP 변경/사망 확정 전 저HP 임계 이벤트. 단순 TriggerSkillByDeath로 죽은 뒤 부활시키지 않는다.
- 신의는 일반 피해 CAS 및 death claim 이전에 실제 성공한 HP 변경과 1회 발동이 원자적이어야 한다. 현재 L1Character.changeHpAtomicPair 및 L1PcInstance.applyReceivedDamage의 실제 보호·죽음 전이·상태 업데이트를 확인한다. HP <=10 진입, 10→9, 11→10, 한방 lethal, 데스힐, 다중 공격자 동시 타격, 보호 상태, 자기 피해, 독/지속 피해, HP 회복과의 경쟁을 테스트하고 본서버 미확인 분기를 구분한다. CAS 실패 재시도에서 RNG나 패킷을 여러 번 실행하지 않는다.
- 22시간 쿨타임을 장착 해제/재착용, 장비 교체, 거래, 로그아웃/재시작으로 초기화할 수 없어야 한다. 실제 NC의 계정/캐릭터/아이템 중 소유 단위는 확인되지 않았으므로 운영 정책을 확정하기 전 신규 영구 DB 의미를 임의로 정하지 않는다. 기존 CacheD receipt/저장 및 복구와 연동하고 장애/중복 발생을 검증한다. 캐시 timestamp와 영구 wall-clock deadline 구분, 12초 버프는 기존 스킬 만료 처리 이용. 새 타이머 금지.
- 데이터 및 실제 클라 패킷의 검증 후 가호/신의를 활성화한다. 미확인 숫자는 스크립트의 명시적 미설정 상태 또는 검증 필요로 보관하고 기본값을 추정하여 활성화하지 않는다. 사용자가 별도로 서버 운영 밸런스를 정하면 NC 확인값과 구분해 설정할 수 있다.

### 7. 구현 구조 (NC 이름 및 기존 소유자 사용)

1. 기존 ItemScript 로딩 정책에 발동 정의 데이터(예: item-trigger-skill.txt; RKern 적응 이름)를 추가. item class ID, trigger event, 강화 조건, 정수 확률 또는 basis points, 효과량, 대상, reuse, effect ID 및 visibility, reduction group을 공유 immutable 정의로 로드한다. 초기 parse/reload에서 잘못된 ID, 중복 정의, 잘못된 확률/범위, 미완성 할파스 정의를 검증. 운영 reload 실패 시 이전 유효 정의를 유지.
2. CUserEquipment.ValidateItemSkills 역할: 장착 성공/해제 성공/강화 성공/로그인 복원/클래스 변경 및 실제 장착 상태 변경 시 현재 유효 방어구 trigger 상태를 구성. 실제 item identity와 슬롯 순서 보존, 트랜잭션 rollback 및 실패 시 상태 변경 금지. 장비마다 동일 객체를 복제하거나 매 공격마다 배열/리스트/래퍼 생성 금지. 효과 없는 PC는 0/null 공유, 활성 데이터는 소형 primitive/공유 immutable 정보. 최신 기존 CCreatureSkillMod 표현과 통합하며 동일 이름의 두 번째 클래스 남발 금지.
3. TriggerSkillByAttack/TriggerSkillByDamage/TriggerSkillBySkill 의미를 사용하되, 즉시 피해 산술에 필요한 발동은 현재 공격/피격 문맥의 해당 단계에서 동기 판정한다. NC처럼 메시지를 신규 할당하여 중복 큐에 넣지 않는다. 이미 존재하는 serializer/owner 및 HP·MP CAS 사용. 멀티 producer 타겟 피해의 안전성을 소켓 직렬화만으로 보장한다고 가정하지 않는다.
4. 이벤트 조건을 실제 명중, positive damage, 보호 및 대상 유효성, 근/원/마법, 반사/지속/무기 추가타/인형/스킬 직접 피해 등으로 분류하고 기존 참고팩 실행 계약과 비교한다. 이벤트마다 같은 그룹 추첨 정확히 1회. 확률 DR과 회복/신의는 순서와 HP 기준을 분리한다. 피해 처리 단계의 순서가 불명확할 때 임의 확률 변경 대신 기존 동작과 기록으로 결정한다.
5. 기존 GameRandom, SC_SkillSound의 send/broadcast 메서드 재사용. 실제 피해나 효과 적용 후 성공 연출을 전송. 기절/무적/텔레포트/죽음 등 실패 공격에서 성공 proc 연출 금지.
6. 방어구 데이터 전수 이관 및 테스트가 끝나면 legacy defense 코드/DB 행을 제거한다. 무기 발동은 기존 loader 유지. 전체 장비를 매 피격마다 순회하지 않는다. 기존 ItemActionService/무기 마법/아이템 소비 거래와 범위를 섞지 않는다.

### 8. 필수 독립 검증 및 채택 기준

- 최신 통합 SRC SHA와 실제 DB/스크립트 hash 고정, 전체 Java21 의존성 컴파일 및 테스트. 전체 legacy getDef/defense model 참조 제거 확인. getAtk 및 무기 코드/행은 이전과 byte-identical 또는 명시적 필수 변경 0건.
- 결정적 RNG/가상 시계로 위 모든 ID, E=0~15/음수 경계, 확률 0/100/경계, 정확한 강화별 양, buff 2배/절반/데스힐 조합, 500ms/5초 등 기존 reuse 계약, 장착/해제/강화/동일 ID 다중 장신구를 테스트. 각각 기대값과 실제 호출부 판정 비교.
- 실제 PVP/PVE, PC↔NPC, 근/원/마법·키링크·반사·DOT, 0/1/2 피해 및 치명타·버닝/퓨리·마법 인형·드래곤 갑옷 조합을 테스트. 일반 스킬 DR 순서/맨손/무기 마법/치명타 회귀 0건. 다중 리덕션 후보 중 최대 하나 및 SFX 하나.
- 공격자/피격자의 상태 갱신 및 동시 공격, heal vs lethal, 장비 교체/강화/로그아웃/reload와 발동의 경쟁, death claim, CacheD ACK loss 및 재접속·재시작. lost update/중복 발동/의도치 않은 부활/재사용 우회 0건.
- 할파스 저HP 생존기: 단일·다중 치명타, HP10 경계/overkill, cooldown 직전·직후, 신의 12초 효과/해제, 쿨타임의 영구 유지, 거래/교체/재접속/재시작/서버 장애 및 복구. 미확인 파라미터를 임의값으로 채운 채 테스트 완료 보고 금지.
- 실제 10만회 이상 RNG 회귀와 JFR/JOL/GC, 동접 1,000/5,000명 전투 부하에서 착용 장비 전체 순회 제거, per-hit 할당 0, CPU/p99 비교 최소 5회. 효과 없는 캐릭터의 비용 증가 금지.
- DB 삭제 전 19개 백업 방어구 및 운영 추가행 전수 매핑, 무기 159행(백업 기준) 전후 값 보존, 장애 시 rollback. 실제 인게임에서 모든 장비 발동 확인 이후 기존 defense 제거 완료로 판정.

**결론:** 방어구만 NC식 item→skill→equip validation→trigger 실행 구조로 이관한다. 할파스 3종은 이미 우리 팩에 존재하며 가호/신의의 실행을 추가할 대상이다. 확인되지 않은 원본 수치와 세부 조건을 날조하지 않는다. 무기 발동은 다음 별도 작업이다.


---

## 부록 E — 2018년 업데이트 순서·8직업 스킬 개편

## RKern — 리니지 PC 2018년 말 본서버 스킬 복원 기준 및 구현·검증 지시서

작성일: 2026-12-03 KST. 목표: 8개 직업의 리마스터 이전 2018년 말 라이브 스킬 사양을 복원한다. 2017년까지 적용된 개편을 기반으로, 2018년 변경을 실제 적용 날짜 순서대로 덮어쓴다. 사용자 요청은 스킬 복원이며 기존 네트워크, NPC AI, CacheD 공통 구조, 별도 방어구 발동 작업을 임의 변경하는 것이 아니다.

### 1. 기준과 증거 수준

- 최신 RKern 생산 기준: [2035cb798e4b71a479623a952c5de031ca4caa40](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40), rkern/release-20261203-npcmaker-reload-fix. 작성 시점의 release 브랜치 HEAD들을 재조회했다.
- 현재 Java 소스의 관련 정의·공격·스킬·장착·소모 경로를 직접 읽었다. 실제 운영 DB의 skills 및 습득 테이블 전체 덤프, 2018년 12월 클라이언트 원본, 전체 빌드/인게임 실행은 아직 확인하지 않았다. 이미 구현된 기능은 다시 만들지 말고 실제 적용 데이터와 호출부만 검증한다.
- 시간 기준: **2018-12-31까지 한국 PC 일반 라이브 서버에 적용된 영구 스킬 변경**. 2018-12-27 시작된 리마스터 테스트/이벤트 서버, 리니지M, 해외 서버 독자 변경, 2019년 이후 패시브 전환/리밸런싱은 제외한다. 기존 RKern의 사용자 승인 커스텀 콘텐츠(할파스 등)는 이 보고서만으로 삭제하지 않는다. 레거시 스킬과 별도 확장 콘텐츠의 구분이 필요하다.
- [2018-12-27 테스트 서버 공지](https://www.inven.co.kr/board/lineage/3761/1562), [오픈 시각 변경 공지](https://www.inven.co.kr/board/lineage/3761/1564): 리마스터 공개 테스트는 12월 27일이며 당일 예정 시각도 17시에서 19시로 변경됐다. 따라서 이를 기존 라이브 패치로 섞지 않는다.
- A: NC 공식 업데이트 페이지에서 직접 확인한 효과. B: 당시 공지 전문 재게시본에서 확인한 수치 및 변경 날짜. C: 동시대 클라이언트 설명/실측 기사. D: 현행 RKern/참고팩 값 또는 구현 후보. D를 공식 2018 수치로 표기 금지.
- 확인된 큰 변경은 2018-05-09, 10-17, 12-12이다. 1~4월·6~9월·11월 및 12월 나머지 주간 공지 전체를 검색했으나 모든 본서버 게시물을 연속 확보하지 못했다. 인벤 과거 게시판 페이지와 일부 블로그 아카이브는 조회 실패했고, 이전 NC 상세 공지는 리다이렉트 후 본문이 노출되지 않는 경우가 있다. 아래는 확인 가능한 변경을 정리한 구현 기준이며 **52주 전체 공지와 모든 스킬의 비공개 확률을 완전 복원했다는 보고가 아니다.** 미확인 부분은 원본 자료 추가 확보 후 확정한다.

### 2. 원본 자료 인덱스

| 번호 | 자료 | 날짜/증거 |
|---|---|---|
| S01 | [NC 공식 클래스 케어 — 카배쓰는 요정, 스턴치는 군주](https://lineage.plaync.com/update/history/2018/180502_classcare) | 2018-05-09 적용, A |
| S02 | [요정·군주 클래스 케어 공지 재게시](https://www.inven.co.kr/board/lineage/3761/1507?p=21) | 2018-05-09, B |
| S03 | [NC 공식 셰이프 체인지](https://lineage.plaync.com/update/history/2018/181011_shapechange) | 2018-10-17 적용, A |
| S04 | [10/17 아이템 소생 외 업데이트 공지](https://www.inven.co.kr/board/lineage/3761/1550) / [전문 보존본](https://bug83.tistory.com/283) | 2018-10-17 적용, 10-19 재게시, B |
| S05 | [NC 제공 10/18 보도자료](https://www.inven.co.kr/webzine/news/?news=208916&vtype=pc) | 2018-10-18, 적용일은 10-17 |
| S06 | [인벤 2018 클래스 풀 체인지 분석](https://m.inven.co.kr/webzine/wznews.php?game=67&idx=209550&iskin=lol&p=2) | 2018-10-30, C |
| S07 | [12/12 업데이트 공지 재게시](https://www.inven.co.kr/board/lineage/3761/1557?p=19) / [보존본](https://bug83.tistory.com/313) | 2018-12-12, B |
| S08 | [12/12 클라이언트 아머 브레이크 설명 변경](https://bug83.tistory.com/310) | 2018-12-12, C |
| S09 | [2017-11-15 NC 점검·업데이트 공지 전문 재게시](https://www.mk.co.kr/news/sports/8052579) | 2017-11-15, B |
| S10 | [2017 클래스 케어 인벤 분석](https://www.inven.co.kr/webzine/news/?news=189808&site=lineage) | 2017-11, C |
| S11 | [12/27 리마스터 테스트 공지](https://bug83.tistory.com/319) | 2018-12-27, 테스트 범위 배제 근거 |
| S12 | [12/12 한국 본서버 공지의 대만어 대조](https://forum.gamer.com.tw/C.php?bsn=842&snA=706331) | 2018-12, 보조 확인 |
| S13 | [4/28 클래스 케어 예고](https://m.inven.co.kr/webzine/wznews.php?idx=198540&l=91906&p=5&site=lineage) | 2018-04-28 예고, 적용은 05-09 |

2018-10-24 본서버 공지 [S14](https://bug83.tistory.com/285)는 레이드 하향/이벤트 연장으로 확인됐고 여기서 신규 클래스 스킬 변경은 확인되지 않았다. [12/19 공지](https://bug83.tistory.com/315)의 이벤트 케이크 버프는 영구 클래스 밸런스로 가져오지 않는다. 11/14 점검 보상 [공지](https://bug83.tistory.com/300)도 임시 버프이므로 제외한다. 문서에 나열한 게시물 외 모든 주간 패치에 변경이 없었다는 의미가 아니다.

### 3. 2017-11-15 기준선 — 2018년에 그대로 유지되는 부분 (S09·S10)

2018 패치가 수정하지 않은 부분은 이 개편 이전의 오래된 L1J 수치로 되돌리지 않는다.

#### 습득 레벨

| 직업 | 일반 마법 단계 간격 | 전용 기술 레벨 기준 |
|---|---|---|
| 군주 | 15레벨 간격 | 트루 타겟50, 글로잉 웨폰60, 브레이브 멘탈70, 샤이닝 실드75, 브레이브 아바타80, 그레이스 아바타85. 콜/런 클랜은 2018-10 삭제 |
| 기사 | 기존 일반 마법 계약 유지 | 솔리드 캐리지55, 쇼크 스턴60, 프라이드60, 바운스 어택65, 블로우 어택75, 카운터 배리어80, 앱솔루트 블레이드85, 카운터 배리어:베테랑85 |
| 요정 | 10레벨 간격 | 전용 정령 단계 15레벨 간격, 어스 바인드/폴루트 워터/소울 오브 프레임/스트라이커 게일80 |
| 마법사 | 8레벨 간격 | 아이스 미티어80(그레이트 슬로우 대체) |
| 다크엘프 | 15레벨 간격 | 흑정령 단계 20레벨 간격, 루시퍼80, 더블 브레이크:데스티니80, 아머 브레이크:데스티니85 |
| 용기사 | 기존 일반 마법 계약 유지 | 용언 단계 20레벨 간격, 각성:린드비오르80, 썬더 그랩:브레이브80, 포우 슬레이어:브레이브85 |
| 환술사 | 기존 일반 마법 계약 유지 | 환술 단계 15레벨 간격, 포커스 스피릿츠75 |
| 전사 | 기존 일반 마법 계약 유지 | 아머 가드60, 기간틱60, 타이탄:락75, 파워 그립75, 타이탄:블릿80, 데스페라도80, 데스페라도:앱솔루트85 |

단계 간격은 모든 스킬의 개별 학습 조건을 확정하는 수치가 아니다. 기존 종족, 정령 속성, 기술서, 퀘스트, 고대 마법 조건과 2018년 신규·교체 예외를 적용한다.

#### 핵심 효과 및 구버전 보존

- 기사: 프라이드는 액티브, 최대 HP 보너스 레벨/4%; 블로우 어택은 방패 착용·유지 상태에서 근거리 1.5배 확률 발동(75레벨 이후 레벨당 증가, 기본 확률 공식 수치는 미확인); 카운터 배리어:베테랑은 패시브로 레벨에 따라 기본 카배 발동을 강화한다.
- 요정: 이레이즈 매직의 MR 감소 비율은 1/2로 변경된 사양. 실제 레벨 MR 적용 범위와 표시를 별도 검증한다. 레지스트 매직, 클리어 마인드, 레지스트 엘리멘트, 프로텍션 프롬 엘리멘트, 엑조틱 바이탈라이즈, 어디셔널 파이어의 정령옥 소모가 제거된 상태를 유지한다.
- 마법사: 사일런스/디케이 포션 4초(이전 16초), 적중·시전 지연 변경의 정확한 수치 미확인. 아이스 미티어는 범위 피해. 이뮨 투 함 자기 50%, 혈맹원 72레벨 15%에서 2레벨당 +5% 최대 50%. 클래스 고유 스킬의 캔슬레이션 보호를 적용한다.
- 다크엘프: 루시퍼와 이뮨 투 함은 중첩 금지. 더블 브레이크:데스티니는 80레벨 패시브(발동 증가), 아머 브레이크:데스티니는 85레벨 패시브(적중 증가, 85레벨부터 레벨당 3% 문구). 어쌔신/블레이징 스피릿츠 삭제 및 고대 흑정령의 수정 보상.
- 용기사: 각성:린드비오르 DG+7. 썬더 그랩:브레이브는 지속 증가, 포우 슬레이어:브레이브는 약점 노출 4단 허용. 디스트로이 삭제/고대 서판 보상. 패시브와 실제 시전 기술을 구분한다.
- 환술사: 포커스 스피릿츠 마법 치명타+5%; 임팩트 파티 모든 적중+5, 80레벨 이후 레벨별 증가 최대+10. 일루션 4종 자기 대상, 대응 큐브와 중첩 금지. 큐브 오우거 근거리 추타/명중 각+4, 골렘 AC-8, 리치 SP+2, 아바타 공격+10/피격+5. 파티 이탈 시 버프 제거와 정당방위 전파를 보존한다.
- 전사: 데스페라도:앱솔루트는 85레벨 패시브이며 최대 지속시간을 늘린다(정확한 초 수치는 미확인). 기존 크래쉬/퓨리/타이탄/기간틱 동작을 무단 최신 사양으로 변경하지 않는다.
- S10의 85레벨 블로우 어택 체감 약 13%는 유저 관찰로 공식 확률이 아니다. 원본과 참고팩의 확률 차이는 별도 표로 보존한다.

### 4. 2018-05-09 최초 클래스 케어 (S01·S02·S13)

| 변경 | 학습/유형 | 적용 사양 | 비공개·추가 확인 |
|---|---|---|---|
| 엠파이어 | 군주80, 액티브 신규 | MP30, 방패 필요, 대상 피해·스턴, 최대6초 | 기본 적중/피해식/스턴 분포, 10월 후 정확한 시전 지연 |
| 인페르노 | 불요정80, 액티브 신규 | 장검 착용, MP40·HP50·정령옥3, 64초, 근거리 물리 피해의 절반 차감 뒤 장검 소형 피해 기반 1~4배 반격 | 발동 기본 확률 및 배율 분포. 10월에 소모/시간 재변경 |
| 싸이클론 | 바람요정75, 액티브 | 윈드 셰클 대체, MP30·정령옥2, 960초, 확률적 원거리 피해 1.5배, 85레벨부터 확률 증가 | 기본 확률, 85레벨 경계 포함 여부 |
| 포커스 웨이브 | 물요정, 기존 액티브 | 누적 공격 속도 효과 개선 | 단계별 확률·가속 값·리셋 규칙은 공지에 없음 |
| 스트라이커 게일 | 바람요정 기존 | 지속64→12초, 정령옥3→2, 시전 지연3→1초 | 10월 후 시전 지연은 별도 확인 |

윈드 셰클은 학습 정보 및 소지 기술서가 싸이클론으로 바뀌는 방식. 예전 둔화와 신규 발동을 동시 실행하지 않는다.
신규 습득 경로: 엠파이어는 아크모·지룡의 서큐버스 퀸·안타라스(레이드), 인페르노는 지배의 결계 암흑룡의 수호자·발라카스(레이드)·발록(지배의 결계). 드랍 확률과 서버 실제 NPC/아이템 ID는 별도 대조하며 임의 수치 금지.

### 5. 2018-10-17 셰이프 체인지 — 클래스별 최종 변경표 (S03~S06)

시간/비용은 기본 정의이며 기존 INT MP 절감, 장비 절감 등의 실제 적용 여부는 원래 계약과 별도 검증한다. '-'는 0이 아니라 해당 공지에 수치가 없음이다.

| 직업 | 기술 | 유형/습득 | MP/HP/재료 | 지속·효과 및 변경 |
|---|---|---|---|---|
| 군주 | 샤이닝 아머 | 신규 액티브80 | 25/50/- | 300초, ER+10 |
| 군주 | 마제스티 | 신규 액티브80 | 20/-/- | 300초, DR 기본2, 80레벨 이후 2레벨 단위 +1 |
| 군주 | 엠파이어 | 액티브80 | 30/-/- | 5월 효과 유지, 시전 지연 단축(최종 ms 미공개) |
| 군주 | 아우라 | 브레이브 아바타 명칭 변경 | 기존 | 기존 버프 효과 유지 검증 |
| 군주 | 그레이스 | 그레이스 아바타 명칭 변경 | 기존 | 기존 버프 효과 유지 검증 |
| 군주 | 콜 클랜·런 클랜 | 삭제 | - | 기존 학습/마법서 보상 각각 군터의 인장 1/10 |
| 기사 | 카운터 배리어 | 액티브80 | 15/0/결정체100 | 128초; 과거 MP10/HP100/64초 대체 |
| 기사 | 리덕션 아머 | 액티브 | 기존 | 300초(기존192초), 시전 지연 단축 |
| 기사 | 앱솔루트 블레이드 | 액티브85 | 10/-/- | 16초(기존 MP7/8초) |
| 기사 | 쇼크 스턴·바운스 어택·솔리드 캐리지 | 기존 액티브 | 기존 | 시전 지연 단축; 구체 값 미확인 |
| 요정 | 레지스트 엘리멘트 | 30 패시브 전환 | 소비 없음 | MR+5, 모든 속성 저항+5 (표기 단위 확인) |
| 요정 | 클리어 마인드 | 액티브30 | 10/-/없음 | 1200초, STR/DEX/INT 각각+1 |
| 요정 | 인페르노 | 액티브80 | 50/70/정령옥5 | 128초, 5월 장검·근거리 반격 계약 유지 |
| 요정 | 소울 오브 프레임 | 액티브80 | 40/-/정령옥5 | 320초, 기존 무기 피해 최대화 등 효과의 원래 사양 유지 |
| 요정 | 스트라이커 게일 | 기존 액티브80 | 기존 MP/정령옥2 | 12초 유지 근거는 5월, 10월 지연 재조정 값 미공개 |
| 마법사 | 인챈트 어큐러시 | 디지즈 교체, 액티브56 | 10/-/마력의 돌1 | 300초, 자기 근거리 명중+5 |
| 마법사 | 프리징 아머 | 아이스 랜스 교체, 액티브56 | 20/-/마력의 돌1 | 300초, 자기 ER+5 |
| 다크엘프 | 파이널 번 | 패시브60 | 소비 없음 | HP≤70%이면 일반 치명타+5%, 80레벨부터 2레벨당 +1%p |
| 다크엘프 | 언케니 닷지 | 기존 액티브 | 40/-/흑요석1 | 960초(기존 MP20/192초) |
| 다크엘프 | 아머 브레이크:데스티니 | 기존 패시브85 | 시전 MP20/HP35로 절감 | 기존 적중 증가 보존; 아머 브레이크 자체는 12월 추가 개편 |
| 용기사 | 아우라키아 | 신규 패시브80 | 소비 없음 | 각성 안타라스/파푸리온/린드비오르/발라카스 중 최대2종 동시 유지 |
| 환술사 | 다크호스 | 신규 패시브80 | 소비 없음 | 유그드라 열매 활성 시 키링크 공격 속도 증가 |
| 환술사 | 뫼비우스 | 신규 액티브85 | 30/-/속성석1 | 4초 원거리 절대 방어, 이동 외 적극적 행동 시 해제 |
| 전사 | 하울 | 기존 액티브 | 기존 MP/HP, 결정체10 | 고정 피해50(기존10), 결정체50→10 |
| 전사 | 데스페라도 | 기존 액티브80 | 기존 | 피격자가 지속 중 장비 착용·해제를 할 수 없도록 기존 행동 제한 확장 |

신규 기술서 드랍(이름 단위): 아우라키아=지룡의 해골 근위병/안타라스; 뫼비우스=타로스/파푸리온; 다크호스=하딘의 분신/수룡의 수호자/수룡의 데비; 샤이닝 아머=거대 드레이크/필사의 해골 저격병; 마제스티=칠흑의 킹 버그베어. 기란 감옥 및 잊혀진 섬 제거 후 바뀐 기술서 드랍도 S04에서 확인해 현재 월드 데이터와 대조한다. 드랍 확률·몹 ID를 새로 추측하지 않는다.

#### 10월 공통 변경

- 홀리 웨폰·인챈트 웨폰·블레스드 아머·쉐도우 팽: 관련 장비 없이 시전 가능, 단축창/마법 주문서에서 즉시 사용. 아이템 객체 타겟팅에서 캐릭터 버프 형태로 전환된 계약을 실제 시전·버프 저장·재장착·해제까지 맞춘다. 홀리 웨폰의 언데드 추타 표기도 확인(S06).
- PC 스킬과 NPC 마법의 중첩 제한을 재현한다. 같은 효과 및 상충 그룹을 확인하고 서로 무관한 모든 PC/NPC 스킬이 중첩 불가하다고 구현하지 않는다. 몬스터의 별도 DISEASE/ICE_LANCE 공격 정의와 이전 PC 마법의 교체를 구분한다.
- 지배의 탑 이동 때 유지되어야 할 버프: 기사(리덕션 아머/솔리드 캐리지/프라이드), 요정(소울 배리어/아쿠아 프로텍트), 마법사(홀리 웨폰/인챈트 웨폰/블레스드 아머/어드밴스 스피릿), 다크엘프(더블 브레이크:데스티니/쉐도우 팽/드레스 이베이젼), 용기사(각성4종), 환술사(일루션4종), 전사(기간틱/타이탄:라이징). 랭킹 버프/변신 유지 및 마법인형 재소환은 기존 월드 전환 구조의 계약을 검증. 본서버의 지배의 탑 이동과 모든 텔레포트를 혼동하지 않는다.
- 부수 전투 변경으로 뱀파이어 인형의 타이탄 발동 구간 옵션이 제거되고 공포 적중+3/기술 내성+5가 추가됨. 진노의 크로우 +8~10 강화 구간 정령 적중 추가. 전사의 방어투구 착용, 도끼, 룬 옵션은 S04를 참조하는 별도 데이터 작업으로 분리한다.
- 레벨 기반 PvP DR: 기사 2레벨, 다크엘프/용기사/환술사/전사 3레벨, 군주/요정/마법사 4레벨 간격. S06 기사에서는 60레벨 시 기본+1이라고 설명한다. S04 문구와 최초 증가 레벨을 대조하여 59/60/61/62/63/64 경계 검증. 스킬 개편과 무관한 전투 전역 변경을 검증 없이 섞지 않는다.

### 6. 2018-12-12 — 아머 브레이크 최종 사양 (S07·S08·S12)

10월 패시브 소모 변경 이후 본서버에서 추가로 바뀐 부분이다. 반드시 포함한다.

| 항목 | 12월 기준 |
|---|---|
| 지속시간 | 10초 (이전8초) |
| 카운터 매직 | 무시 |
| 시전자 | 대상에게 근거리 물리 피해 1.58배 |
| 다른 캐릭터 | 대상에게 근거리 물리 피해 1.20배 |
| 기본 소모 | MP25/HP50/흑요석2 (클라이언트 설명 S08) |
| 데스티니 습득 시 | 10월 기준 MP20/HP35 |
| 대상 | 시전자 1칸 이내 PC 1인 (S08) |

시전자별 판정은 정확히 해당 디버프를 건 캐릭터의 실제 identity를 기준으로 한다. 다른 타겟에 아머 브레이크를 걸어 자기 버프가 생긴 경우까지 58%로 계산하면 안 된다. 원거리/마법/키링크 분류, NPC/반사/추가타 적용 범위, 여러 시전자의 overwrite/갱신 정책은 원본 추가 증거와 기존 계약을 통해 결정한다. 재시전 시 대상·시전자 identity·만료를 같은 상태로 관리하고 중복 배율 금지.

### 7. 최신 RKern 실제 소스 대조 — 이미 구현된 부분과 우선 검증 대상

이하 링크는 작성 시점의 최신 생산 SHA 2035cb79에 고정한다. 상수 존재는 구현 완성의 증거가 아니다.

| 확인 지점 | 실제 코드 확인 | 작업 |
|---|---|---|
| [L1SkillId.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/L1SkillId.java#L382) | 카배91, 프라이드93, 블로우94, 아머 브레이크112, 샤이닝 아머116, 마제스티118, 엠파이어123, 인페르노136, 클리어 마인드137, 레지스트 엘리멘트138, 싸이클론167, 포커스 웨이브177, 뫼비우스224, 하울225, 데스페라도230. 프리징 아머50(FREEZEENG_ARMOR), 인챈트 어큐러시56(ENCHANT_ACURUCY) | 기존 ID/프로토콜 이름과 클라 매핑 유지. 오탈자나 레거시 ID는 호출 전수 감사 없이 변경 금지 |
| [PassiveID.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/passive/PassiveID.java#L13) | 카배 베테랑10, 아머 브레이크 데스티니11, 데스페라도 앱솔루트13, 아우라키아16, 다크호스17, 파이널번18, 레지스트 엘리멘트21 | 실제 습득/로그인 복원/삭제/클래스 변경에 맞게 활성화 검증 |
| [CSkillDB.java L35~74](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/CSkillDB.java#L35-L74) | SELECT * FROM skills를 로드, 유효성 검증 후 reload 교체 | 최신 실제 DB의 HP/MP/재료/타이머/지연/대상/속성 값을 추출해 위 표와 일대일 비교. Java 상수만 바꾸고 DB 방치 금지 |
| [SkillConsumeService.java L48~59](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/core/SkillConsumeService.java#L48-L59) | 아머 브레이크 데스티니 MP20/HP35 적용 | 이미 존재, INT 절감 순서와 실제 소비 확인 |
| [DamageReductionHelper.java L54~77](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/DamageReductionHelper.java#L54-L77) | 마제스티 DR=2+max(0,(레벨-80)/2) | 79/80/81/82 기준 확인, 공식 문구의 첫 증가 경계 확정 |
| [L1SkillProcHelper.java L221~275](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/L1SkillProcHelper.java#L221-L275) | 파이널 번 HP≤70%, 80 미만5/80 이상6+(Lv-80)/2, 다크엘프/패시브 확인. 싸이클론과 일반 치명타 경로 존재 | 이미 구현된 경로 보존. 79/80/81/82 및 HP 69.9/70/70.1%, 실제 최대치 여부 검증. 2018 공지에 없는 나중의 상한을 추측 적용 금지 |
| [AttackSkillChanceConfig.java L88~112](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/AttackSkillChanceConfig.java#L88-L112) | 설정 기본값: 블로우75/5%/+1, 싸이클론85/5%/+1, 인페르노20%, 카배20%, 더블브레이크1% 등. 운영 properties는 다를 수 있음 | 이 수치는 현행 설정 후보이지 2018 공식 확률이 아니다. 실제 설정의 의도 및 출처 검증. 싸이클론 rollLevelChance는 level>start라 85레벨에 추가하지 않는 현재 계약도 확인 |
| [L1PcInstance.java L3594~3664](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3594-L3664) | 포커스 웨이브 session/life/target identity, stage1~3, 기존 owner 실행 | 최신 검증된 수정 유지. 실제 2018 단계 확률/가속이 확인될 때 설정 및 실행만 비교 |
| [SkillUseHelper.java L544~576](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/helper/SkillUseHelper.java#L544-L576) | 아우라키아 미습득 시 다른 각성 제거, 습득 시 다른 각성2개가 있으면 남은 시간 짧은 것 제거 | 총 최대2종 유지 확인, 3번째 교체 선정 규칙은 현행이지 NC 확정 규칙은 아님 |
| [L1PcInstance.java L3564~3569](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3564-L3569) | 유그드라 STATUS_FRUIT일 때 다크호스에 따른 brave mode3/4 | 실제 키링크 공격 cadence와 클라 모션을 맞춘다. 이동/다른 무기까지 과도하게 빨라지지 않는지 확인 |
| [CAttackAction.java L1022/L1133](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1022) | 뫼비우스 원거리 회피, L254~268 공격 시 해제, L1PcInstance.cancelMoebius 존재 | PC/NPC 원거리·적극 행동 전체 입구 확인, 2019년 이후 30% 감쇠 버전 도입 금지 |
| [SkillUsabilityPolicy.java L122~129](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/core/SkillUsabilityPolicy.java#L122-L129) | 인페르노 장검, 쇼크 스턴/카운터 배리어 양손검 조건 | 실제 엠파이어·블로우 방패 사용/유지, 무기 교체 시 효과 종료 및 모든 PSS/주문서 경로 대조 |
| [CUserEquipment.java L742~747/L899~900](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L742-L747) | 장비 변경으로 인페르노/카배 제거 경로 존재, 블로우 제거도 존재 | 데스페라도 동안 모든 실제 장착/해제 경로(단축키/슬롯 스왑/강제 장착) 차단 및 실패 시 상태 불변 검증 |
| [L1AttackHelper.java L252~259](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/L1AttackHelper.java#L252-L259) | 아머 브레이크 158/120 배율은 이미 있음. 현재 caster 판정은 공격자 ARMOR_BRAKE_ATTACKER 효과 존재 여부 | 피해 대상의 실제 시전자와 동일한지 점검. A가 X에, B가 Y에 건 뒤 A가 Y를 공격하는 교차 타겟 테스트 필수. 현재 helper만으로는 실제 대상-시전자 identity 연결이 보이지 않음. 전체 관련 handler 확인 후 수정 판단 |
| [SkillUseHelper.java L121~130](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/helper/SkillUseHelper.java#L121-L130) | ARMOR_BRAKE가 Counter Magic 예외 목록에 존재 | 12월 사양의 실제 관통 및 카매 소모 여부 확인 |
| [L1SkillUse.java L300~317](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/L1SkillUse.java#L300-L317) | BLESSED_ARMOR/ENCHANT_WEAPON/SHADOW_FANG의 itemobjid 처리 잔존 | 해당 필드를 받는 것만으로 잘못된 실제 효과라고 단정하지 않는다. 대상 지정 없이 즉시 자기 버프가 적용되는지 네 가지 마법, 주문서, PSS, 재장착 경로로 검사 |
| [CPCParamDB.java L579~583](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/utils/CPCParamDB.java#L579-L583) | 현재 레벨 기반 PvP DR은 floor(max(0,Lv-60)/div), 60레벨은 0 | S06의 60레벨 기본+1 해석과 차이. 추가 근거 확보 후 별도 변경 판단 |

### 8. 구현 원칙 및 범위

1. 전체 8직업/공통 마법의 목록을 CSkillDB, CSkillAcquireDB, L1Skills, 스킬 ID/패시브, 스킬북 아이템, 실제 프로토콜/마법 핸들러, 기존 데이터베이스와 대조하여 스킬별 비교표를 작성한다. ID, 학습 레벨, 유형, 클래스/속성, 시전 장비, 대상, 사거리, HP/MP/재료, 적용 성공 조건, 피해/회복/저항, 지속, reuse/시전 딜레이, 중첩 그룹, 캔슬레이션, UI/GFX, 재접속/사망 시 처리, 드랍/책 교체를 각각 기록. 현재 값·2018 증거·차이·실제 검증 결과를 구분한다.
2. 기존 NC식 CSkillDB/CCreatureSkillMod 및 실제 스킬 실행 소유자, 기존 CIO 타이밍 휠, 기존 CacheD receipt 경로를 활용한다. 액티브 기술을 구현 편의상 패시브로 바꾸지 말고, 공식 패시브 전환만 수행한다. 매 공격 신규 객체/락/큐/스레드 및 별도 스킬 타이머 금지.
3. 공식 확정 수치는 데이터와 실행 효과 양쪽에 반영한다. 공지에 없는 정확한 확률/사거리/딜레이/내부 판정은 당시 클라 자료, 참고팩 및 추가 원본으로 검증. 운영용 커스텀 값은 출처를 구분하고 임의 숫자를 공식값으로 표기 금지.
4. 기존 전투·아이템 발동·인형·NPC AI 등 별도 승인 작업을 보존한다. 추가 스킬 이름이 2019 이후임이 확인되어도 사용자 승인 없이 운영 커스텀을 삭제하지 않는다. 삭제된 구 PC 스킬은 정상 습득/사용/책 경로에서만 정리하며 NPC 전용 공격은 보존한다.
5. 윈드 셰클→싸이클론, 디지즈→인챈트 어큐러시, 아이스 랜스→프리징 아머, 파이널 번 패시브, 레지스트 엘리멘트 패시브, 삭제된 콜/런 클랜의 기존 습득·책·보상 데이터는 장애에도 정확히 1회 처리하도록 실제 데이터 마이그레이션 및 롤백을 설계한다. 이름만 교체하고 이전 효과를 남기거나 보상을 재접속 때 반복 지급하지 않는다. 사용자의 기존 습득 권리와 아이템 확정성을 보존한다.
6. 2018 패치 전체를 한 번에 무검증 적용하지 않는다. 현재 일치하는 스킬은 변경하지 말고, 데이터 변경, 패시브/액티브 이관, 공격/피격 효과, 장비·중첩 제한, 습득/책 변환을 테스트 가능한 단위로 구성한다.

### 9. 구현 담당자 필수 독립 검증

- 최신 전체 SRC 및 실제 운영 DB/스크립트/config hash 고정. JDK21 전체 의존성 컴파일, 기존 회귀 테스트 후 변경. 운영 skills/습득/스킬북의 실데이터 diff 제출.
- 8직업 각각 최소 학습 레벨 직전/동일/초과, 클래스/속성/레벨 변경, 스킬북 사용, 단축창/주문서/PSS/GM 정상 사용 및 금지 상황 검사. 성공한 시전에만 해당 HP/MP/재료를 정확히 한 번 소모, 실패·취소·CacheD 오류 시 이중 소모 및 효과 유실 방지.
- 실제 시간과 가상 시계로 4/10/12/16/128/300/320/960/1200초 등 만료 및 갱신, 시전 지연, 재사용 시간, 사망/로그아웃/맵 전환/클래스 변경 및 기존 타이머 stale callback 검증. 동일 적용/해제 반복에서 스탯 누적·중복 패킷 0건.
- 군주: 방패 착용/해제와 엠파이어, 마제스티 DR 79/80/81/82 및 샤이닝 아머 ER, 삭제 스킬 보상 exactly once.
- 기사: 카배 MP15/HP0/결정체100/128초, 베테랑 84/85/86, 쇼크 스턴 지연, 프라이드 최대 HP 변경·종료 후 clamp, 블로우 방패 조건 및 1.5배, 앱솔루트 블레이드의 실제 대상/16초.
- 요정: 인페르노 장검/반격·근거리 물리 피해 50%·1~4배, 반사 재귀/무효 타격 방지. 싸이클론 84/85/86/90 경계 및 원거리 1.5배를 실제 피해로 검증. 포커스 웨이브 단계/대상 변경/실패 공격/사망·재사용. 게일 지속12초 및 실제 시전 지연, 클리어 마인드 3스탯 실시간 표시, 레지스트 엘리멘트 패시브 중복·취소.
- 마법사: 교체된 두 기술 실제 자기 버프, NPC 공격용 디지즈/아이스 랜스 보존. 공통 4종 장비 비대상 버프, 주문서·재장착·캔슬레이션 및 기존 이뮨/루시퍼 중첩 계약 검증.
- 다크엘프: 파이널번 HP70% 경계와 레벨 증가, 실제 무기 치명타 합산, 이도류 더블 모션과 일반 치명타 분리. 언케니960초, 데스티니 비용 및 적중. 아머 브레이크 10초/카매 관통/시전자 58%/타인20%/다른 타겟 교차/키링크·원거리/로그아웃·ID재사용·동시 재시전 검증.
- 용기사: 4종 각성 중 미습득1/습득2, 재시전/3번째 교체/만료/패시브 제거. 썬더 그랩·포우 슬레이어:브레이브 실제 공격 분기 및 기존 3타 실행 보존.
- 환술사: 다크호스 유그드라 사용/만료/무기 변경과 실제 키링크 공격 속도, 뫼비우스 4초 PC/NPC 원거리 방어 및 이동 외 행동 해제. 일루션/큐브 효과와 파티 탈퇴/시전자 로그아웃/정당방위 전파.
- 전사: 하울 고정 피해50/결정체10 및 대상 범위의 기존 계약, 데스페라도 장비 장착·해제 전 입구 차단, 시전 성공/실패·해제 및 앱솔루트 최대 지속시간.
- 확률 스킬은 결정적 RNG 경계 테스트 + 10만회 이상 통계 시험으로 관측 확률/신뢰구간 제출. 원본 공식 확률이 미확인인 경우 현행 설정 검증으로 명시한다. 비공개 값을 임의 맞춘 뒤 공식 복원 완료라고 보고하지 않는다.
- 기존 NC식 실행 구조와 CacheD 영속성 유지, 실제 인게임 8직업 전투/PVE/PVP, 다중 공격자/재접속/장비 변경/맵 전환 및 부하 테스트. 1000/5000 접속 시 CPU/GC/JFR/p95/p99 비교 최소 5회, 신규 per-hit allocation 및 불필요한 hot-path 비용 증가 금지.
- 최종 결과는 스킬별 실제 구현 완료/수치 미확인/데이터 수정 필요/테스트 미통과를 구분한다. 모든 기존 기능 정상 및 확인된 2018 사양 만족 전에는 적용 완료로 간주하지 않는다.

**결론:** 2017년 개편을 기반으로 2018-05-09, 10-17, 12-12 변경을 연말 사양으로 통합한다. 특히 12월 아머 브레이크까지 반영해야 한다. 이번 커밋은 자료 및 구현·검증 지시서만 추가하며 생산 SRC/DB는 수정하지 않는다.


---

## 부록 F — 공통·직업 기술 203행 및 패시브 17종

## RKern — 2018년 말 리니지 PC 전 직업 기존 마법·버프·디버프·패시브 상세 이관 카탈로그

작성일: 2026-12-03 KST. 이전 [2018 연말 변경분 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/c9ec0b394e23d5398a58eb079cff6946405111fa/reports/RKern_Lineage_PC_2018_YearEnd_Skill_Restoration_20261203.md)의 보충 자료. 신규/개편 스킬만이 아니라 기존 일반 마법과 8직업(군주, 기사, 요정, 마법사, 다크엘프, 용기사, 환술사, 전사)의 전체 목록을 감사한다.

### 1. 증거 구분 및 구현 금지 사항

- D(DB): 사용자가 제공한 과거 서버 DB 백업 sql(1).zip SHA256 f47a6d59f0761513278f5daefc12e1e1e19794cf54f7365804d357b7c339f826, sql/net.sql의 skills INSERT 872행을 읽었다. ID 1~234의 명칭 있는 203행(일반 마법 79행, 전용 124행)을 원래 ID/비용/촉매/지속시간 그대로 수록했다. 이 중 108·138은 패시브로 전환해야 하는 구 행이며, 일부 placeholder/미사용 기술도 있을 수 있다. 2018년 NC 원본 DB가 아니다. 현재 운영 DB와 일치한다고 가정하지 않는다. '-'는 DB 촉매 없음, 지속 0은 순간/별도 처리/미설정 구분 필요. 마법재료 40318=마력의 돌, 40319=정령옥, 40321=흑요석, 41246=결정체, 210035=각인의 뼈조각, 210038=속성석; 40068 등은 실제 운영 아이템 정의 대조 필수.
- R: 사용자 참고팩 src22(1).zip SHA256 a2ee03c65d876823ab0b33a690ba86db567b67ff148a8b35a213910f6aa615f5의 실제 SkillHandlers.java 및 전투 helper. 직접 구현된 효과도 2018년 NC 공식값이라고 단정하지 않는다.
- RKern: 최신 생산 [2035cb79](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40) 기준. 이전 감사 보고서의 CSkillDB/CSkillAcquireDB/CCreatureSkillMod/CAttackAction/SkillUseHelper/SkillConsumeService와 대조한다. PassiveID.java enum의 17개 선언을 별도 수록한다. 203+17을 서로 다른 실제 학습 가능 스킬 수로 더하지 않는다(전환된 108/138, 별도 ID namespace).
- S1~S13: 날짜가 확인되는 공식/당시 자료 및 보조 자료. 표의 효과/역할은 구현 감사 대상이며 원본 효과를 전부 증명한 것은 아니다. 날짜가 확정되지 않는 구형 인벤 DB나 2012/2014 자료는 2018 확정값으로 사용 금지. 모든 스킬의 적중률·피해 공식·사거리·시전 지연까지 원본 확정된 것은 아니다.
- 본 문서의 숫자는 실제 SQL 백업에서 옮긴 비교용 값이다. 2018 공지에서 확정한 변경값이 우선. 현재 설정/참고팩은 원본과 다를 수 있다. 기존 생산 코드와 DB는 변경하지 않았다. 2018 클라이언트 원본 12월 덤프와 52주 전체 패치, 운영 DB, 전체 인게임 검증 미확인.

### 2. 자료

- S1: [2017-11-15 대규모 업데이트 공지](https://www.inven.co.kr/board/lineage/3761/1455), [당시 클래스 케어 분석](https://www.inven.co.kr/webzine/news/?news=189808&vtype=pc), [마법 학습 레벨 리뉴얼](https://www.inven.co.kr/board/lineage/3761/1447). 습득 레벨/특수 적중과 내성/신규 패시브/큐브 변경 확인. 일부 상세 페이지 직접 열람 실패로 검색 결과에 확인된 내용만 사용.
- S2: [2018-10-17 공식 셰이프 체인지](https://lineage.plaync.com/update/history/2018/181011_shapechange), [10월 공지 전문](https://www.inven.co.kr/board/lineage/3761/1550), [보존본](https://bug83.tistory.com/283).
- S3: [2018-10-30 클래스 풀 체인지 분석](https://m.inven.co.kr/webzine/wznews.php?idx=209550&p=4&site=lineage&vtype=mobile). 장비 비대상 버프/PvP DR 경계.
- S4: [2018-05-09 클래스 케어 공식 페이지](https://lineage.plaync.com/update/history/2018/180502_classcare), [본서버 공지](https://www.inven.co.kr/board/lineage/3761/1507?p=21).
- S5: [2018-12-12 본서버 업데이트](https://www.inven.co.kr/board/lineage/3761/1557?p=19), [보존본](https://bug83.tistory.com/313), [클라이언트 설명 변경](https://bug83.tistory.com/310). 기존 연말 보고서의 아머 브레이크 근거.
- S6: [2019-10-30 클래스 케어](https://www.inven.co.kr/board/lineage/3761/1761?p=12). 2018 기준에서 제외할 변경과 직전 사양을 구분하는 근거.
- S7: [2019년 월드 인던/클래스 케어 공지](https://www.inven.co.kr/board/lineage/3761/1770?p=12). 버닝 스피릿츠 패시브화/홀리 워크/앱솔루트 배리어 변경 이전 구분. 직전 사양이 2018 연말에도 동일했는지는 추가 패치 감사.
- S8: [2019-11-27 클래스 케어](https://www.inven.co.kr/board/lineage/3761/1772?p=12). 군주 아우라/샤이닝 실드/그레이스 및 환술사 일루션·뫼비우스·페이션스 변경 이전 구분.
- S9: [2012년 용기사 변경 리포트](https://www.inven.co.kr/webzine/news/?news=92126&vtype=pc). 가드 브레이크 32초로 바뀐 과거 시점. 2018 확정값 아님.
- S10: [구형 인벤 마법 DB](https://lineage.inven.co.kr/dataninfo/skill/), [블러드러스트](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=148), [버닝 스피릿츠](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=124). 개별 표의 기준 연도가 불분명하므로 참고만.
- S11: [2014 전사 클래스 최초 소개](https://m.inven.co.kr/webzine/wznews.php?idx=110129&site=lineage). 타이탄/슬레이어/크래쉬/퓨리의 기존 역할, 2017 레벨 개편은 S1 우선.
- S12: [2015년 말 신규 마법 추가](https://www.inven.co.kr/board/lineage/3761/921?iskin=lineage), [2016년 타이탄 라이징 분석](https://m.inven.co.kr/webzine/wznews.php?idx=149313&l=117841&p=11&site=lineage). 라이징의 HP 구간 증가 확인.
- S13: [2020-07 클래스 리밸런싱 공식](https://lineage.plaync.com/update/history/2020/200701_rebalancing), [2021-12-29 클래스 밸런싱](https://www.inven.co.kr/board/lineage/3761/2007). 이후 신규/개편 기술 제외 근거.
- R 실행 근거: src/l1j/server/server/model/character/Skill/SkillHandlers.java: onPride L1122, onGigantic L1147, onGuardBreak L1173, onScalesWaterDragon L1598, onScalesEarthDragon L1616, onScalesRindviorDragon L1639, onScalesFireDragon L1657, onEaggleEye L1678, 일루션 L1696~1753, onUncannyDodge L2118, onFear L2125, 큐브 L2133~2197, onGraceAvatar L2911, onHorrorOfDeath L3178, onPanic L3187, onPatience L3210, onEarthGuardian L3218, onMirrorImage L3366, onInsight L3411, onClearMind L3425, onGlowingWeapon L3538, onShiningShield L3560, onBraveMental L3578, onShadowArmor L3609, onDressDexterity L3624, onDressMighty L3639, onTitanRising L4259, onBlessedArmor L4372, ER 버프/바운스/솔리드 L4406~4456. 실제 효과 해제는 SkillStopHandlers.java 및 SkillEffectExpireDispatcher까지 함께 검증한다.

### 3. 전체 기존 스킬 데이터 대조표

MP/HP, 촉매(ID:개수), 지속초는 D(과거 백업) 수치 그대로다. 오른쪽 열에서 S2/S4/S5의 공식 변경이 있으면 그 값으로 최종 적용한다. R은 참고팩에서 확인한 값, 기타 효과 설명은 조사/테스트 대상이다. 일반 마법은 1~10단계의 각 직업 습득 제한을 따르며, 전부를 모든 직업에 부여하지 않는다. 24번은 백업 명칭 none이며 79행 집계에서 제외.

#### 일반 마법 (군주·기사·요정·마법사·다크엘프 등 습득 조건별 공용) (79행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 1 | 힐 | 5/0 | - | 0 | 단일 HP 회복 |
| 2 | 라이트 | 4/0 | - | 3600 | 광원 |
| 3 | 실드 | 8/0 | - | 1800 | AC-2 (R) |
| 4 | 에너지 볼트 | 3/0 | - | 0 | 단일 마법 공격 |
| 5 | 텔레포트 | 10/0 | - | 0 | 순간 이동 |
| 6 | 아이스 대거 | 4/0 | - | 0 | 수속성 공격 |
| 7 | 윈드 커터 | 4/0 | - | 0 | 풍속성 공격 |
| 8 | 홀리 웨폰 | 10/0 | - | 1200 | 언데드 추가 피해; 2018 아이템 비대상 시전 확인, 추타 +1 표기(S3) |
| 9 | 큐어 포이즌 | 15/0 | - | 0 | 독 해제 |
| 10 | 칠 터치 | 8/0 | - | 0 | 공격/HP 흡수 계열, 산식 확인 |
| 11 | 커스: 포이즌 | 10/0 | 40318:1 | 0 | 독 부여 |
| 12 | 인챈트 웨폰 | 20/0 | - | 1800 | 추타+2(R), 캐릭터 버프(S3) |
| 13 | 디텍션 | 15/0 | - | 0 | 은신 탐지 |
| 14 | 디크리즈 웨이트 | 10/50 | - | 1800 | 무게 감소180(R; 실제 단위 검증) |
| 15 | 파이어 애로우 | 6/0 | - | 0 | 화속성 공격 |
| 16 | 스탈락 | 6/0 | - | 0 | 지속성 아닌 지(earth)속성 공격 |
| 17 | 라이트닝 | 20/0 | - | 0 | 전격 공격 |
| 18 | 턴 언데드 | 20/0 | - | 0 | 언데드 즉사 판정 |
| 19 | 익스트라 힐 | 10/0 | - | 0 | HP 회복 |
| 20 | 커스: 블라인드 | 20/0 | - | 16 | 시야 제한 |
| 21 | 블레스드 아머 | 20/0 | - | 1800 | AC-3(R), 캐릭터 버프(S3) |
| 22 | 프로즌 클라우드 | 20/0 | - | 0 | 수속성 범위 공격 |
| 23 | 위크 엘리멘탈 | 8/0 | - | 0 | 대상 취약 속성 확인 |
| 25 | 파이어볼 | 20/0 | - | 0 | 화속성 범위 공격 |
| 26 | 인챈트 덱스터리티 | 50/0 | - | 600 | DEX+5(R) |
| 27 | 웨폰 브레이크 | 32/0 | 40318:1 | 0 | 무기 손상 |
| 28 | 뱀파이어릭 터치 | 12/0 | - | 0 | 피해/HP 흡수, 참고 핸들러 heal=dmg/2(R) |
| 29 | 슬로우 | 20/0 | 40318:1 | 64 | 속도 저하 |
| 30 | 어스 재일 | 24/0 | - | 0 | 지속성 공격 |
| 31 | 카운터 매직 | 20/0 | 40318:1 | 16 | 차단 가능한 마법 1회 방어 |
| 32 | 메디테이션 | 5/30 | - | 640 | MP 자연 회복, 정확한 수치·해제 조건 추가 확인 |
| 33 | 커스: 패럴라이즈 | 80/0 | 40318:2 | 32 | 마비 |
| 34 | 콜 라이트닝 | 18/0 | - | 0 | 전격 공격 |
| 35 | 그레이터 힐 | 25/0 | - | 0 | HP 회복 |
| 36 | 테이밍 몬스터 | 30/20 | 40318:1 | 0 | 몬스터 길들이기 |
| 37 | 리무브 커스 | 20/0 | - | 0 | 해제 가능한 저주 제거 |
| 38 | 콘 오브 콜드 | 18/0 | - | 0 | 수속성 공격 |
| 39 | 마나 드레인 | 1/50 | - | 0 | MP 흡수 |
| 40 | 다크니스 | 15/0 | 40318:1 | 32 | 시야 제한 |
| 41 | 크리에이트 좀비 | 5/80 | 40318:1 | 0 | 좀비 생성 |
| 42 | 인챈트 마이티 | 50/0 | - | 600 | STR+5(R) |
| 43 | 헤이스트 | 40/0 | - | 1200 | 1단 가속 |
| 44 | 캔슬레이션 | 40/0 | 40318:2 | 0 | 해제 가능한 버프 제거, 클래스 기술 보호 |
| 45 | 이럽션 | 20/0 | - | 0 | 지속성 공격 |
| 46 | 선 버스트 | 20/0 | - | 0 | 화속성 공격 |
| 47 | 위크니스 | 10/0 | 40318:1 | 64 | 근거리 추타-5, 명중-1(R) |
| 48 | 블레스 웨폰 | 20/0 | - | 600 | 추타+2, 명중+2(R); 중첩 검증 |
| 49 | 힐 올 | 30/30 | 40318:2 | 0 | 범위 HP 회복 |
| 50 | 프리징 아머 | 36/0 | 40318:1 | 300 | 2018 확정 MP20, ER+5, 300초; 아이스 랜스 교체(S2) |
| 51 | 서먼 몬스터 | 80/30 | 40318:20 | 0 | 몬스터 소환 |
| 52 | 홀리 워크 | 11/0 | - | 300 | 이동 가속; 2019 변경 전 지속64초 근거(S7) |
| 53 | 토네이도 | 40/0 | - | 0 | 범위 풍속성 공격 |
| 54 | 그레이터 헤이스트 | 60/0 | - | 600 | 1단 가속 |
| 55 | 버서커스 | 40/0 | - | 320 | AC+10, 추타+2, 명중+8(R) |
| 56 | 인챈트 어큐러시 | 10/0 | 40318:1 | 300 | 근거리 명중+5, 디지즈 교체(S2) |
| 57 | 풀 힐 | 30/0 | - | 0 | HP 회복 |
| 58 | 파이어월 | 60/0 | - | 10 | 지역 지속 피해 |
| 59 | 블리자드 | 60/10 | - | 0 | 범위 수속성 피해 |
| 60 | 인비지블리티 | 15/0 | 40318:1 | 0 | 투명, 해제 조건 확인 |
| 61 | 리절렉션 | 50/0 | - | 0 | 부활 |
| 62 | 어스 퀘이크 | 40/0 | - | 0 | 범위 지 속성 피해 |
| 63 | 라이프 스트림 | 20/0 | 40318:1 | 320 | 회복 지역/주기 |
| 64 | 사일런스 | 20/0 | 40318:1 | 4 | 마법 사용 제한, 2017 4초(S1) |
| 65 | 라이트닝 스톰 | 48/0 | - | 0 | 범위 전격 피해 |
| 66 | 포그 오브 슬리핑 | 40/0 | 40318:1 | 8 | 수면, 피격 해제 |
| 67 | 셰이프 체인지 | 80/0 | 40318:2 | 7200 | 변신 |
| 68 | 이뮨 투 함 | 30/0 | 40318:2 | 32 | 자기 50%, 혈맹원 레벨 기반 감소(S1), 루시퍼 중첩 금지 |
| 69 | 매스 텔레포트 | 60/0 | 40318:1 | 0 | 그룹 이동 |
| 70 | 파이어 스톰 | 48/0 | - | 0 | 범위 화속성 공격 |
| 71 | 디케이 포션 | 20/0 | 40318:2 | 4 | 물약 사용 제한, 2017 4초(S1) |
| 72 | 카운터 디텍션 | 30/0 | - | 0 | 은신 탐지 및 공격 |
| 73 | 데스힐 | 60/0 | 40318:1 | 0 | 회복을 피해로 전환; 지속/확률 별도 조사(DB 0을 즉시 종료로 해석 금지) |
| 74 | 미티어 스트라이크 | 60/0 | - | 0 | 범위 화속성 공격 |
| 75 | 그레이트 리절렉션 | 100/0 | 40318:1 | 0 | 강화 부활, 경험치 복구 조건 확인 |
| 76 | 아이스 미티어 | 50/0 | - | 0 | 2017 그레이트 슬로우 대체(S1); 속성/범위 검증 |
| 77 | 디스인티그레이트 | 70/0 | - | 0 | 고위 단일 마법 공격 |
| 78 | 앱솔루트 배리어 | 30/0 | 40318:2 | 12 | 보호/행동 제한; 2019 8초/별도 쿨타임 변경 이전(S7) |
| 79 | 어드밴스 스피릿 | 20/0 | - | 600 | 기본 최대 HP/MP 각각 20%(R) |
| 80 | 아이스 스파이크 | 30/0 | - | 0 | 수속성 공격; 피해·범위 확인 |

#### 기사 (8행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 87 | 쇼크 스턴 | 13/0 | - | 3 | 60레벨, 양손검, 기절 지속 분포 별도 확인 |
| 88 | 리덕션 아머 | 7/50 | - | 192 | 2018 300초(S2); RKern DR=1+floor((max(50,L)-50)/5) |
| 89 | 바운스 어택 | 10/60 | - | 64 | 65레벨, 명중+6(R), 시전 지연 단축(S2) |
| 90 | 솔리드 캐리지 | 10/100 | - | 192 | 55레벨, ER+15(R), 방패 조건, 지연 단축(S2) |
| 91 | 카운터 배리어 | 10/100 | - | 128 | 80레벨, 2018 MP15/HP0/결정체100/128초(S2); 근거리 반격 |
| 92 | 앱솔루트 블레이드 | 7/0 | - | 16 | 85레벨, 2018 MP10/16초(S2); 이뮨 파괴 조건/발동률 추가 확인 |
| 93 | 프라이드 | 10/100 | - | 300 | 60레벨 액티브, 기본 최대 HP×레벨/400(R); 정수/반올림 검증 |
| 94 | 블로우 어택 | 10/50 | - | 300 | 75레벨 액티브, 방패 착용, 확률적 1.5배 물리 피해(S1); 2019 착용 조건 완화 이전 |

#### 다크엘프 (17행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 97 | 블라인드 하이딩 | 10/0 | - | 32 | 투명/탐지/공격 시 해제 |
| 98 | 인챈트 베놈 | 10/1 | 40321:1 | 320 | 공격에 독 부여; 발동률 미확인 |
| 99 | 쉐도우 아머 | 12/5 | - | 960 | MR+5(R) |
| 100 | 브링 스톤 | 5/0 | - | 0 | 흑정령 재료 변환, 성공률/단계 검증 |
| 101 | 무빙 악셀레이션 | 10/0 | - | 960 | 이동 가속(R); 2020 맥시멈 제외 |
| 102 | 버닝 스피릿츠 | 20/0 | - | 320 | 액티브, 물리 피해 1.5배; 33% 참고값, 구형 인벤 DB 300초, 2019 패시브 전환 이전(S7) |
| 103 | 쉐도우 슬립 | 20/0 | - | 3 | 수면 계열, 실제 행동 제한 검증 |
| 104 | 베놈 레지스트 | 20/0 | - | 320 | 독 저항/면역 구분 검증 |
| 105 | 더블 브레이크 | 20/0 | 40321:1 | 192 | 이도류/크로우 무기 피해 2배; 80레벨 패시브 데스티니의 확률 가산(S1), 기본확률 미확인 |
| 106 | 언케니 닷지 | 20/0 | - | 960 | DG+30(R); 2018 MP40/흑요석1/960초(S2) |
| 107 | 쉐도우 팽 | 20/0 | 40321:1 | 192 | 근거리 추타+5(R); 2018 캐릭터 버프(S3) |
| 108 | 파이널 번 | 1/100 | 40321:3 | 0 | 구 액티브 DB 행; 2018 패시브60/HP≤70% 치명타+5%, 80부터 2레벨당+1%p(S2) |
| 109 | 드레스 마이티 | 10/0 | - | 960 | STR+3(R) |
| 110 | 드레스 덱스터리티 | 10/0 | - | 960 | DEX+3(R) |
| 111 | 드레스 이베이젼 | 15/0 | - | 192 | ER+18(R) |
| 112 | 아머 브레이크 | 25/50 | 40321:2 | 8 | 2018-12-12 10초, 카매 무시, 시전자 근거리 피해×1.58/타인×1.20(S5); 데스티니 MP20/HP35 |
| 234 | 루시퍼 | 15/0 | 40321:2 | 30 | 80레벨, 피해 10% 감소, 이뮨과 중첩 금지(S1) |

#### 군주 (9행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 113 | 트루 타겟 | 1/0 | - | 16 | 50레벨, 표적 지정과 피해 보정; 적용 범위/수치 검증 |
| 114 | 글로잉 웨폰 | 25/0 | - | 640 | 60레벨, 근/원 명중+5(R) |
| 115 | 샤이닝 실드 | 25/0 | - | 640 | 75레벨, 자기 AC-8(R); 2019 파티 AC-4 추가 이전(S8) |
| 116 | 샤이닝 아머 | 25/50 | - | 300 | 80레벨, ER+10(S2) |
| 117 | 브레이브 멘탈 | 25/0 | - | 640 | 70레벨, 근거리 추타+5(R); 다른 판본의 확률 배율과 혼동 금지 |
| 118 | 마제스티 | 20/0 | - | 300 | 80레벨, DR+2 및 80부터 2레벨당+1(S2) |
| 121 | 아우라 | 0/0 | - | 0 | 기존 브레이브 아바타, 파티 기반 발동; 2019 단독 상시 적용 이전(S8) |
| 122 | 그레이스 아바타 | 15/0 | - | 15 | 2018 명칭 그레이스, 85레벨, 모든 특수내성 증가; R은 +6/15초, 2019 공지는 변경 전16초(S8) |
| 123 | 엠파이어 | 30/0 | - | 6 | 80레벨, 방패 착용, 피해+최대6초 스턴(S4), 10월 시전 지연 단축 |

#### 요정 (45행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 129 | 레지스트 매직 | 5/0 | - | 1200 | MR+10(R); 2018 레지스트 엘리멘트와의 통합·중첩 및 삭제 여부 확인 |
| 130 | 바디 투 마인드 | 0/8 | - | 0 | HP를 MP로 변환 |
| 131 | 텔레포트 투 마더 | 10/0 | - | 0 | 마더 트리 이동 |
| 132 | 트리플 애로우 | 15/0 | - | 0 | 3연속 화살, 화살/HP/MP/피해 commit 검증 |
| 133 | 엘리멘탈 폴다운 | 10/0 | - | 32 | 속성 저항 감소, 대상 속성/수치 확인 |
| 134 | 엘븐 그레비티 | 30/0 | - | 1800 | 무게 관련 버프, 정확한 수치 확인 |
| 135 | 소울 배리어 | 30/0 | 40319:2 | 600 | 80레벨 기술, HP/MP 보호·소모 순서 검증 |
| 136 | 인페르노 | 40/50 | 40319:3 | 127 | 80레벨 장검, 2018 최종 MP50/HP70/정령옥5/128초, 근거리 피격 피해50% 감소 및 1~4배 반격(S2/S4) |
| 137 | 클리어 마인드 | 10/0 | - | 1200 | 30레벨, STR/DEX/INT 각각+1(S2) |
| 138 | 레지스트 엘리멘트 | 10/0 | - | 1200 | DB 구 액티브; 2018 패시브30/MR+5/모든 속성 저항+5(S2) |
| 145 | 리턴 투 네이쳐 | 30/0 | 40319:2 | 0 | 소환수 반환/해제 계열, 대상 조건 확인 |
| 146 | 블러드 투 소울 | 0/25 | 40319:1 | 0 | HP→MP, 2019 자동 on/off 도입 이전(S6) |
| 147 | 프로텍션 프롬 엘리멘트 | 6/0 | 40319:1 | 64 | R 자기 속성 저항+50, 정령적중+3; 2017 촉매 제거(S1) |
| 148 | 어스 웨폰 | 15/0 | - | 960 | 근거리 명중+4, 추타+2(R) |
| 149 | 아쿠아 샷 | 15/0 | - | 960 | 원거리 명중+4(R) |
| 150 | 이글 아이 | 20/0 | 40319:1 | 128 | 원거리 치명타+2(R) |
| 151 | 파이어 실드 | 15/0 | - | 960 | AC-4(R) |
| 152 | 퀘이크 | 20/0 | 40319:1 | 320 | 참고팩 근거리 1.5배 발동 계열; 원본 효과/대상 검증 |
| 153 | 이레이즈 매직 | 20/0 | 40319:1 | 32 | MR 절반 감소(S1), 정령 적중/내성 |
| 154 | 서먼 레서 엘리멘탈 | 20/0 | 40319:2 | 0 | 하급 정령 소환 |
| 155 | 댄싱 블레이즈 | 20/0 | 40068:1 | 480 | 불 계열 검 공격 가속 |
| 156 | 아이 오브 스톰 | 40/0 | - | 960 | 바람 계열 원거리 강화; 수치/중첩 검증 |
| 157 | 어스 바인드 | 18/0 | 40319:2 | 8 | 80레벨, 행동 제한/보호, 실제 지속 분포 |
| 158 | 네이쳐스 터치 | 20/0 | - | 320 | 2018 회복 효과; 2019 피격 확률 회복 개편 이전(S6); 정확한 주기/효과 추가 확인 |
| 159 | 어스 가디언 | 40/0 | - | 960 | DR+2(R); 2019 레벨 기반 추가 DR 이전(S6) |
| 160 | 아쿠아 프로텍트 | 30/0 | - | 600 | ER+5(R) |
| 161 | 에어리어 오브 사일런스 | 40/0 | 40319:8 | 16 | 범위 침묵, 정령 적중/내성 |
| 162 | 서먼 그레이터 엘리멘탈 | 20/0 | 40319:4 | 0 | 상급 정령 소환 |
| 163 | 버닝 웨폰 | 30/0 | - | 960 | 근거리 추타+6, 명중+3(R) |
| 164 | 네이쳐스 블레싱 | 30/0 | 40319:2 | 0 | HP 회복, 2019 정령옥1로 감소 이전(S6) |
| 165 | 콜 오브 네이쳐 | 50/0 | 40319:1 | 0 | 부활 |
| 166 | 스톰 샷 | 30/0 | - | 960 | 원거리 추타+5, 명중-3(R) |
| 167 | 싸이클론 | 30/0 | 40319:2 | 960 | 75레벨, 원거리 1.5배/85레벨부터 +1%p(S4) |
| 168 | 아이언 스킨 | 30/0 | - | 960 | AC-10(R) |
| 169 | 엑조틱 바이탈라이즈 | 30/0 | - | 960 | 무게/자연회복 제한 완화; 2017 촉매 제거 |
| 170 | 워터 라이프 | 1/0 | 40319:1 | 64 | 다음 회복량 2배 및 1회 소모(R); 적용 종류 검증 |
| 171 | 엘리멘탈 파이어 | 20/0 | 40319:1 | 192 | 확률적 근거리 피해 1.5배(R), 원본 확률 미확인 |
| 172 | 스톰 워크 | 0/0 | - | 0 | DB 행은 비용·시간 0; 실제 학습/사용 가능 여부 및 구 효과 확인 |
| 173 | 폴루트 워터 | 20/0 | 40319:1 | 32 | 회복량 절반(R); 정령 적중/내성 |
| 174 | 스트라이커 게일 | 10/0 | 40319:2 | 12 | 80레벨, 원거리 회피 약화; 2018 12초/정령옥2/5월 지연1초(S4) |
| 175 | 소울 오브 프레임 | 30/0 | 40319:3 | 128 | 80레벨, 무기 기본 난수 최대화(R); 2018 MP40/정령옥5/320초(S2) |
| 176 | 어디셔널 파이어 | 30/0 | - | 960 | 근거리 추가 효과; 정확한 산식 및 발동 범위 확인 |
| 177 | 포커스 웨이브 | 20/0 | 40068:1 | 480 | 2018 점진적 공격 가속(S4), 2019 이동 가속 추가 이전 |
| 178 | 허리케인 | 30/0 | 40068:1 | 480 | 바람 원거리 가속 |
| 179 | 샌드 스톰 | 20/0 | 40068:1 | 480 | 땅 근거리 검 공격 가속 |

#### 용기사 (16행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 181 | 드래곤 스킨 | 0/15 | - | 1200 | RKern DR=5, 80부터 추가; 2018 정확한 경계 별도 확인 |
| 182 | 버닝 슬래쉬 | 0/10 | - | 60 | 다음 근거리 타격 +7, 성공 시 소모(R/RKern) |
| 183 | 가드 브레이크 | 0/30 | - | 12 | AC+10(R), 3칸(DB), 2012 자료 32초(S9)와 차이; 2018 최종 시간 미확정 |
| 184 | 마그마 브레스 | 10/0 | - | 0 | 마법 피해, 실제 활성/습득 조건 검증 |
| 185 | 각성[안타라스] | 20/10 | 210035:1 | 600 | AC-3/MR+5(R) |
| 186 | 블러드러스트 | 0/30 | 210035:1 | 1800 | 2단 가속(R), 구형 DB 300초(S10)와 차이 |
| 187 | 포우 슬레이어 | 0/10 | - | 0 | 3연타, 약점 노출 단계 소비; 브레이브 4단까지(S1) |
| 188 | 피어 | 0/12 | - | 16 | DG-25(R), 3칸(DB); 2019 통합 전 별도 기술(S6) |
| 189 | 마그마 애로우 | 5/0 | - | 0 | 화속성 공격 |
| 190 | 각성[파푸리온] | 30/20 | 210035:1 | 600 | ER+10(R) |
| 191 | 모탈 바디 | 0/40 | - | 300 | 피격 반격; 현행 설정 확률22%, 2018 공식값 미확인 |
| 192 | 썬더 그랩 | 0/30 | - | 3 | 5칸(DB), 이동 제한; 브레이브 시 지속 3~6초 증가 기사(S1), 정확한 분포 확인 |
| 193 | 호러 오브 데스 | 0/20 | - | 32 | STR-3/INT-3(R), 3칸(DB); 별도 디버프 |
| 194 | 아이 오브 드래곤 | 10/10 | - | 0 | 은신 탐지 |
| 195 | 각성[발라카스] | 50/30 | 210035:1 | 600 | 기술·용언·공포 내성 각+5, 근거리 명중+5(R) |
| 197 | 각성:린드비오르 | 40/10 | 210035:1 | 600 | DG+7(2017 S1), 참고팩 +10(R)과 충돌 |

#### 환술사 (23행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 201 | 미러 이미지 | 20/0 | - | 1200 | DG+30(R) |
| 202 | 컨퓨전 | 15/10 | - | 7 | 혼란/행동 제한, 구형 DB 2초와 불일치; 2018 지속·효과 검증 |
| 203 | 스매쉬 에너지 | 5/0 | - | 0 | 단일 마법 공격 |
| 204 | 일루션:오우거 | 20/0 | - | 128 | 자기 근거리 추타+4/명중+4(R); 큐브 동종과 중첩 금지(S1) |
| 205 | 큐브:오우거 | 30/0 | 210038:3 | 128 | 파티 근거리 추타+4/명중+4(S1) |
| 206 | 컨센트레이션 | 30/0 | - | 600 | MP 회복 증가; 2018 효과량 추가 확인 |
| 207 | 마인드 브레이크 | 20/15 | - | 0 | MP 피해 및 관련 HP 피해, 산식 확인 |
| 208 | 본 브레이크 | 20/0 | - | 2 | 기절/대상/지속 분포, 실제 2018 확률 미확인 |
| 209 | 일루션:리치 | 20/0 | - | 128 | 자기 SP+4(R), 2019 패시브 전환 이전(S8) |
| 210 | 큐브:골렘 | 40/0 | 210038:5 | 128 | 파티 AC-8(S1) |
| 211 | 페이션스 | 25/0 | - | 600 | DR+2(R); 2019 레벨 추가 DR 이전(S8) |
| 212 | 판타즘 | 30/25 | - | 5 | 수면 계열, 피해 시 해제 조건 확인 |
| 213 | 아이즈 브레이커 | 10/0 | - | 12 | 실제 행동 제한/사용 가능 여부 및 원본 효과 확인 |
| 214 | 일루션:골렘 | 40/0 | - | 128 | 자기 AC-10(R), 2019 패시브 전환 이전(S8) |
| 215 | 큐브:리치 | 30/0 | 210038:3 | 128 | 파티 SP+2(S1) |
| 216 | 인사이트 | 60/0 | - | 640 | STR/DEX/CON/INT/WIS 각각+1(R); CHA 없음 |
| 217 | 패닉 | 30/30 | - | 64 | STR/DEX/CON/INT/WIS/CHA 각각-1(R) |
| 218 | 리듀스 웨이트 | 50/0 | - | 1800 | 무게감소180(R); 실제 단위 확인 |
| 219 | 일루션:아바타 | 50/0 | - | 128 | 자기 공격 증가/피격 증가, R 추타+10; 전체 피해 단계 검증 |
| 220 | 큐브:아바타 | 40/0 | 210038:5 | 128 | 파티 모든 공격력+10/피격 피해+5 증가(S1); 정액/퍼센트 표현은 실행 대조 |
| 222 | 임팩트 | 40/0 | 210038:5 | 15 | 파티 모든 특수적중+5, 80레벨부터+1, 최대10(S1); 2021 개편 제외 |
| 223 | 포커스 스피릿츠 | 30/0 | 210038:1 | 300 | 75레벨, 마법 치명타+5%(S1) |
| 224 | 뫼비우스 | 30/0 | 210038:1 | 4 | 85레벨, 원거리 절대 방어, 이동 외 적극 행동 시 해제(S2); 2019 30% 감소 이전 |

#### 전사 (6행)

| skill_id | 이름 | DB MP/HP | DB 촉매 | DB 지속초 | 효과 및 확인 사항 |
|---:|---|---:|---|---:|---|
| 225 | 하울 | 5/0 | 41246:10 | 0 | 2018 고정 피해50/결정체10(S2), 대상 범위는 실제 확인 |
| 226 | 기간틱 | 10/0 | 41246:100 | 300 | 60레벨, 기본 최대 HP×레벨/200(R) |
| 228 | 파워 그립 | 5/0 | 41246:20 | 0 | 75레벨, 원거리 홀드, 구형 자료 최대6초(S11) |
| 229 | 토마호크 | 5/0 | 41246:50 | 0 | 도끼 투척 및 출혈, 레벨별 피해(S11); 지속·주기 확인 |
| 230 | 데스페라도 | 10/0 | 41246:100 | 4 | 80레벨, 홀드/행동제한 및 2018 장착·해제 금지(S2) |
| 231 | 타이탄: 라이징 | 10/0 | 41246:100 | 2400 | 80레벨, 타이탄 HP 발동 구간+5%p, 80부터 레벨당+1%p/최대+10%p(2016 기사 S12); R의 Lv-60 clamp 차이 검증 |

### 4. 별도 패시브 17종

[최신 PassiveID.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/skill/passive/PassiveID.java). 학습 레벨과 원래 패시브 소유권/실행을 전수 검증. 크래쉬/퓨리/타이탄은 확률 발동일 뿐 액티브 스킬로 바꾸지 않는다.

| Passive ID | 이름 | 직업 | 효과 및 근거 |
|---:|---|---|---|
| 1 | 크래쉬 | 전사 | 레벨 기반 추가 피해, 현행 RKern 레벨/2 및 확률10%(D), 공식 기본 확률 미확인 |
| 2 | 퓨리 | 전사 | 크래쉬 발동을 전제로 강화, 구형 소개는 크래쉬 피해2배(S11), 현행 RKern 최종 물리 피해 배율 별도 검증 |
| 3 | 슬레이어 | 전사 | 15레벨(구형 S11), 한손 도끼 2개 및 교대 타격 |
| 5 | 아머 가드 | 전사 | 60레벨(S1), AC 기반 DR; 현행 음수 AC의 절댓값/10(D) |
| 6 | 타이탄: 락 | 전사 | 75레벨(S1), 근거리 반격 |
| 7 | 타이탄: 블릿 | 전사 | 80레벨(S1), 원거리 반격 |
| 8 | 타이탄: 매직 | 전사 | 70레벨(구형 S11), 마법 반격 |
| 10 | 카운터 배리어: 베테랑 | 기사 | 85레벨(S1), 카배 발동 강화 |
| 11 | 아머 브레이크: 데스티니 | 다크엘프 | 85레벨, 레벨별 적중 증가 및 2018 MP20/HP35 |
| 12 | 더블 브레이크: 데스티니 | 다크엘프 | 80레벨, 레벨별 발동 증가(S1) |
| 13 | 데스페라도: 앱솔루트 | 전사 | 85레벨, 지속시간 강화(S1) |
| 14 | 썬더 그랩: 브레이브 | 용기사 | 80레벨, 홀드 지속 강화(S1) |
| 15 | 포우 슬레이어: 브레이브 | 용기사 | 85레벨, 약점 노출 최대4단/4단 무기 피해+60의 3회 공격(S1 기사) |
| 16 | 아우라키아 | 용기사 | 80레벨, 각성 최대2종 동시 유지(S2) |
| 17 | 다크호스 | 환술사 | 80레벨, 유그드라 사용 중 키링크 공격 속도 증가(S2) |
| 18 | 파이널 번 | 다크엘프 | 60레벨, HP70% 이하 치명타+5%, 80부터 2레벨당+1%p(S2) |
| 21 | 레지스트 엘리멘트 | 요정 | 30레벨, MR+5/모든 속성 저항+5(S2) |

### 5. 복원 과정에서 발견한 중요한 충돌

| 항목 | D/R의 현재·참고 값 | 2018 목표/조치 |
|---|---|---|
| 프리징 아머 | DB MP36 및 이전 공격용 damage/probability 필드 잔존 | MP20, ER+5, 자기 버프. NPC 아이스 랜스 별도 보존 |
| 카운터 배리어 | DB MP10/HP100/재료 없음 | MP15/HP0/결정체100/128초 |
| 리덕션 아머 | DB 192초 | 300초 |
| 앱솔루트 블레이드 | DB MP7 | MP10/16초, 2019 MP15/32초 금지 |
| 언케니 닷지 | DB MP20/재료 없음 | MP40/흑요석1/960초 |
| 파이널 번 | DB 액티브 ID108 | 최신 PassiveID18 유지, 액티브/기술서/저장 데이터 대조 |
| 아머 브레이크 | DB 8초 | 12월 10초/카매 무시/시전자1.58·타인1.20 |
| 레지스트 엘리멘트 | DB MP10/1200초, R 속성저항+10 | 패시브 MR+5/모든 속성저항+5, 중복 이전 버프 점검 |
| 인페르노 | DB MP40/HP50/정령옥3/127초 | MP50/HP70/정령옥5/128초 |
| 소울 오브 프레임 | DB MP30/정령옥3/128초 | MP40/정령옥5/320초 |
| 프로텍션 프롬 엘리멘트 | DB 정령옥1 | 2017 촉매 제거, 2018 최종 학습·중첩 여부 확인 |
| 린드비오르 각성 | R DG+10 | 2017 DG+7 근거, 2018 이후 변경이 확인되지 않는 한 +7 후보 우선 |
| 가드 브레이크 | DB 12초/3칸, R AC+10 | 2012에는 32초였다는 자료 존재. 2018 최종 시간/사거리 미확인, 무조건 2012로 롤백하지 말 것 |
| 블러드러스트 | DB 1800초, 구형 인벤 300초 | 2018 실제 클라이언트/공지로 확인 전 임의 조정 금지 |
| 그레이스 | DB/R 15초, 2019 변경 전16초 | 2018 최종 시점 확인. 참고팩 강제 GraceLv=1 및 +6은 공식 확정값 아님 |
| 라이징 | R 5+clamp(Lv-60,1,5) | 2016 공개 분석은 +5%p/80부터 증가/최대10%p, 레벨 경계·2018 추가 변경 여부 확인 |
| 홀리 워크 | DB 300초 | 2019 변경 직전 64초/MP11 확인, 2018 원본과 대조 |
| 버닝 스피릿츠 | DB 320초/액티브, 구형 인벤 300초 | 2018 액티브 유지, 시간은 추가 확인 |
| 기본 PvP DR | 현행 60레벨0 | 2018 기사 자료 60레벨+1(S3), 실제 경계 검증 |

#### 2019년 이후 변경 혼입 금지

2019-10-30: 가드 브레이크/피어/호러 오브 데스를 디스트로이 계열로 통합한 변경, 약점 노출 1단/포우 스턴, 아우라키아 MP5 절감, 블로우의 근거리 무기 제한 완화, 앱솔루트 블레이드 32초, 블러드 투 소울 자동 시전, 네이쳐스 터치 피격 발동, 어스 가디언 레벨 DR, 포커스 웨이브 이동 가속을 그대로 2018에 넣지 않는다. 2019-11: 일루션 골렘/리치 패시브, 뫼비우스 30% DR, 아우라 단독 상시, 그레이스 60초, 샤이닝 실드 파티 효과 제외. 2020 이후 신규 스킬 및 2021 임팩트/큐브 개편 제외. 2018 이전에 이미 존재하던 구 디스트로이(2015 출시 후 2017 삭제)는 2019 동명 기술과 구분한다.

### 6. 실행/수명 검증 지시 (모든 8직업 공통)

1. 실제 2018-12 클라이언트 및 공식 업데이트 사양을 우선 확보한다. 203개 행과 17개 패시브에서 실제 학습 가능 여부, 사용 가능 클래스, 정령 속성, 스킬 단계, 습득 레벨, 기술서 ID, 삭제/대체 관계를 전수 분류한다. 구 백업 전체를 라이브에 그대로 덮어쓰지 않는다. 원본에 없던 운영 커스텀은 별도 승인 필요.
2. 각 스킬의 CSkillDB 정의 및 실제 효과 실행·해제, 적중/내성, 피해/회복 산식, cooldown/공용 행동 지연, 거리/LOS, 대상, HP·MP·재료 차감, 실패 처리, 아이콘·시간 표시까지 일치해야 한다. D의 reuseDelay/target_to/damage_value/damage_dice/damage_dice_count/probability_value/probability_dice/attr/type/ranged/area/through와 gfx/sysmsg 컬럼도 실제 원본 덤프에서 전수 비교하고 새 추정값 금지. 기존 보고서의 학습 레벨 표 및 2018 확정값이 우선.
3. 장비 조건(블로우/엠파이어 방패, 카배/스턴 양손검, 인페르노 장검 등), 정령 속성, 시전 후 무기 변경 및 데스페라도 장비 잠금 전수 호출 감사. 방패·양손검·키링크·활/스팅의 서로 다른 계산 경로 검증.
4. 적용/갱신/중첩/해제/캔슬레이션/사망/부활/로그아웃/맵 이동/클래스 변경 반복 시 스탯 drift 0, 예약 누락·중복 0, 쿨타임 초기화 우회 0. 모든 확정/참고 효과의 차이를 스킬별 회귀 테스트로 확인. 아우라/큐브는 기존 파티 상태 및 소유 실행 유지, 파티 탈퇴/시전자 퇴장/거리 변경/시전자 복수 조건 확인. 각성 2종 및 단일/복수 중첩과 재시전, 레지스트 엘리멘트 패시브, HP 버프 중첩/해제 후 clamp.
5. 전투: 가드 브레이크는 AC, 피어는 DG, 호러는 STR/INT를 각각 변경하고 독립적으로 되돌린다. ER/DG/AC를 혼동하지 않는다. 인페르노, 카배, 모탈 바디, 타이탄, 갑옷 발동의 정확한 대상/발동 순서 및 반격 재귀 차단. 포우 3연타 및 약점 노출4단, PSS, 타겟 사망/이동/ID재사용 검사. 아머 브레이크 실제 시전자-대상 identity 및 교차 타겟 검증.
6. 라이징/타이탄은 HP 임계 기준과 확률을 분리하고 각 공격 유형의 결정체 10개(구형 자료) 소비 및 2018 변경 여부 확인. 2018 10월 뱀파이어 인형 타이탄 구간 옵션 삭제를 유지한다. 확률·딜레이·배율 출처가 없는 항목은 D/R 값과 공식값을 구분해서 운영자가 검토.
7. 기존 CSkillDB/CCreatureSkillMod 및 현재 skill pump와 CIO 소유 실행/CacheD 사용, per-hit 객체/스레드/큐/락 추가 금지. 정확한 DB/스크립트 마이그레이션 및 실패 롤백, 소비/책/보상 exactly-once, 모든 8직업 인게임 실제 검증. 결정적 RNG와 10만회 이상의 확률 회귀, 동접 1,000/5,000 CPU·GC·p99 A/B 각 5회. 기존 검증된 스킬은 재작성하지 않는다.
8. 구현자는 이 표를 체크리스트로 사용하여 각 행의 확인·미확인·수정·테스트 결과를 제출한다. 현재 203개 명칭 데이터와 17개 패시브는 전체 감사 시작점이며 원본의 모든 수치 검증 완료라는 뜻이 아니다.

**이번 커밋은 자료만 추가한다. 운영 서버 및 DB 수정·삭제 없음.**

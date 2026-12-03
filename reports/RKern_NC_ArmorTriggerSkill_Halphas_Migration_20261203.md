# RKern — NC식 장비 발동 스킬 통합 (방어구·장신구만) / 할파스의 가호·신의

작성일 2026-12-03 KST. 사용자 지시: 기존 ItemSkillModelLoader의 방어구 처리 및 방어구 DB 설정은 완전 이관 후 삭제. 무기 발동은 이번 범위에서 절대 변경하지 않는다. 발라카스·파푸리온·린드비오르·반방·반투·룸티스·스냅퍼·요정족·할파스를 같은 장비 발동 스킬 구조로 처리한다.

## 1. 분석 기준 및 상태

- 실제 최신 GitHub [2035cb798e4b71a479623a952c5de031ca4caa40](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40), rkern/release-20261203-npcmaker-reload-fix. 해당 SRC ZIP 1685 entries의 중앙 디렉터리 및 GitHub mirror 관련 Java/스크립트 확인.
- 사용자 참고팩 src22(1).zip, SHA256 a2ee03c65d876823ab0b33a690ba86db567b67ff148a8b35a213910f6aa615f5. 실제 압축 해제 후 ArmorProcEngine, 각 방어구 Procs, EquipmentEffectHelper, DamageReductionHelper, L1EquipmentSlot 및 아이템 표시 코드를 읽었다.
- 과거 DB 백업 sql(1).zip (sql/net.sql, 2026-12-01 03:03 파일 시간, 2026-12-02 업로드): tb_itemskill_model 178행 전수 분류, 방어구 19행, 무기 159행. 현재 운영 DB와 일치 여부는 구현 담당자가 재확인한다.
- NC L2OFF 복원 소스 [abbb2e5f474d40cf12539a8e97fddc52474ed95e](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 상태: 실제 분석 및 구현 지시서. 최신 전체 SRC를 실행 환경에 복사하여 통합 컴파일/실제 MySQL 검증하지 못했으므로 생산 코드 및 DB는 아직 수정하지 않았다. 보고서의 완료를 구현 완료로 보고하지 않는다. 운영 전 아래 독립 검증 필수.
- **금지:** 무기 ItemSkillModelLoader.getAtk(), 무기 데이터 159행(백업 기준), 무기 모델 클래스, 무기 마법/흡수/발동 순서, 네트워크, NPC AI, CacheD 공통 구조를 임의로 변경하지 않는다. 신규 워커·스레드·큐·전역 락 및 공격별 객체 생성 금지.

## 2. NC에서 확인한 실제 아키텍처

| 실제 NC 이름 | 근거와 역할 |
|---|---|
| CItem / CSkillInfo | [Item.cpp L1636~1647](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L1636-L1647): 고정 item/critical/attack/magic skill 및 item skill list를 스킬 정의에 연결. |
| User::ValidateItemSkills | [UserSkill.cpp L1934~1982](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSkill.cpp#L1934-L1982): 장착 슬롯의 아이템을 식별·중복 제거하고 조건이 맞는 스킬을 획득/삭제. |
| CCreatureSkillMod / p_trigger_skill_by_attack | [SkillFxFuncPump.cpp L187~226](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncPump.cpp#L187-L226): 스킬 정의 해석, 발동 등록 및 활성 상태 갱신. |
| p_trigger_skill_by_dmg | [SkillFxFuncPump.cpp L105~143](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncPump.cpp#L105-L143): 피격 조건/확률/대상 정보 및 활성 상태 등록. |
| CCreature::CheckTriggerSkillCondition | [CreatureTrigger.cpp L62~100](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CreatureTrigger.cpp#L62-L100): trait, 거리, operate condition 및 reuse deadline을 검사/등록. |
| TriggerSkillByDamage / TriggerSkillByAttack | [CreatureTrigger.cpp L102~238](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CreatureTrigger.cpp#L102-L238): 활성 trigger만 검사, 피해량·공격자/대상·치명타·확률·재사용 조건 확인 후 serializer로 발동. |

NC 소스에는 lock과 map snapshot 및 CSerializedTriggerSkillMessage 할당도 존재한다. RKern에는 그 비용을 복제하지 않는다. 장착 시에만 상태 구성, 기존 CCreatureSkillMod 및 실제 전투 소유권/원자적 HP 변경을 사용한다. L1 아이템 발동 수치와 즉시 피해 산술은 참고팩/본서버 공개 자료의 계약으로 별도 구현한다. NC L2OFF를 할파스의 실제 2019년 L1 서버 소스라고 간주하지 않는다.

## 3. 참고팩 실제 방어구 발동 계약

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

## 4. 최신 RKern의 기존 구현 및 이관 대상

- [ItemSkillModelLoader.java L38~117](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/proc/ItemSkillModelLoader.java#L38-L117): tb_itemskill_model 읽고 _models_atk, _models_def 분리, getAtk/getDef. 무기 쪽은 그대로 둔다.
- [L1PcInstance.java L2613~2720](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L2613-L2720): 피해 적용 중 _equipment.getArmors() 전체를 반복 조회하며 getDef 및 model.get 호출. 현재 방어구 리덕션으로 피해가 0 이하가 될 때 10으로 만드는 기존 코드와 맨손 1/2 피해 예외가 있다. 참고팩의 리덕션 위치/0 floor와 충돌하므로 명시적으로 결정하고 회귀 검사. 일반 기존 스킬 DR/무기/맨손 규칙을 잘못 고치지 말 것.
- [DamageReductionHelper.java L31~117](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/attack/DamageReductionHelper.java#L31-L117): 확률 DR 자리가 비어 있고 고정/스킬/퍼센트 DR 및 버닝/퓨리 순서가 이미 정의됨. 동일 방어구 발동을 victim applyReceivedDamage와 양쪽에 중복 연결하지 않는다.
- [CAttackAction.java L1300~1420](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1300-L1420), L1654~1778: 명중/피해 계산, crit, weapon, doll, PVP DR 및 burn/fury 단계. 실제 근거리/원거리 인수 확인(일부 기존 PVP DR 호출은 ranged=false). 발동으로 다른 스킬을 실행하더라도 발동 스킬 자체가 재귀적으로 동일 장비를 발동하지 않도록 명확한 event 계약.
- [CUserEquipment.java L693~729, L779~802, L1101~1116](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L693-L729): 적용 장비 목록, 실제 equip/unequip, 강화 옵션 갱신. 기존 장비 트랜잭션, 로그인 복원 및 CacheD 계약 유지.
- [CRegenController.java L138~169/L363~378](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L138-L169): 발라카스 착용 시 16초마다 MP4, 파푸/린드 주기 연출이 이미 있다. 이는 피격 발동과 별개인 기존 주기 동작이다. 제거하거나 중복 신규 타이머를 등록하지 말고 장비 활성 상태를 재사용한다.

## 5. 기존 방어구 DB 19행의 정확한 이관 범위 (백업 기준)

구 DB 방어구 19개: 체력회복 7개, 마나회복 4개, 확률리덕션 8개.

- 체력회복: 22200,22201,22202,22203,900029,900045,900070.
- 마나회복: 22204,22205,22206,22207.
- 확률리덕션: 22226,22229,22263,222332,222337,900046,900071,900090.
- **900029 용의 호박 갑옷 누락 방지:** 기존 default_prob=6, condition=0, e_prob=0, min=15,max=30, stat_val=none, e_val=7, e_valweight=3%, SFX2183. 기존 Def_HpRegen/ItemSkillModel 실제 calcEnchant는 E>7일 때 (E-8)*3% 적용. ARMOR_BLESSING 500ms 보호와 GameUtils.calcHealing 의미는 기존 경로에 맞추어 보존. 참고팩 ArmorProcEngine에 없는 이 효과를 삭제하지 말고 새 정의에 옮긴다.
- 22200~03 및 22204~07의 기존 DB 확률은 10%이며 참고팩 새 값은 5% 계열. 이는 사용자가 승인한 참고팩 발동 계약으로 바꾸는 의도적인 밸런스 변경이다. 반방/요정족 방패/귀걸이/반지의 차이도 같은 원칙. 변경 전/후 수치표를 테스트 보고서로 남긴다.
- 이관 대상은 현재 실제 운영 DB 전체에서 다시 조회하고 unknown defense row가 한 개라도 있으면 먼저 변환한다. 19행이라는 과거 수치를 하드코딩해 삭제하지 않는다.
- DB 마이그레이션: 방어구 행의 백업 및 정확한 타입 3종별 검증, 새 스크립트와 실제 실행 동등성 확인, staging 적용/재기동 후에만 방어구 행을 삭제한다. tb_itemskill_model 테이블 전체 DROP 금지. 무기 행의 모든 값/건수/해시 보존. 예시 삭제 조건은 type IN ('방어구-체력회복','방어구-마나회복','방어구-확률리덕션'); 실제 서버 사전 검증 및 rollback 절차를 갖춘 후 실행.
- 이관 완료 시 ItemSkillModelLoader의 _models_def, getDef, defense parse 분기/import 및 Def_HpRegen/Def_MpRegen/Def_ProbReduction 제거(다른 참조 0 확인 후). 해당 loader의 reload/release 및 getAtk는 정상 유지. ARMOR_BLESSING 공유 용도는 전수 검색 후 방어구 전용으로 확인되는 잔재만 삭제. 무기용 스킬 및 모델 로딩 로직을 변경하지 않는다.

## 6. 할파스: NC 2019년 리니지 PC 업데이트에서 확인되는 계약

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

## 7. 구현 구조 (NC 이름 및 기존 소유자 사용)

1. 기존 ItemScript 로딩 정책에 발동 정의 데이터(예: item-trigger-skill.txt; RKern 적응 이름)를 추가. item class ID, trigger event, 강화 조건, 정수 확률 또는 basis points, 효과량, 대상, reuse, effect ID 및 visibility, reduction group을 공유 immutable 정의로 로드한다. 초기 parse/reload에서 잘못된 ID, 중복 정의, 잘못된 확률/범위, 미완성 할파스 정의를 검증. 운영 reload 실패 시 이전 유효 정의를 유지.
2. CUserEquipment.ValidateItemSkills 역할: 장착 성공/해제 성공/강화 성공/로그인 복원/클래스 변경 및 실제 장착 상태 변경 시 현재 유효 방어구 trigger 상태를 구성. 실제 item identity와 슬롯 순서 보존, 트랜잭션 rollback 및 실패 시 상태 변경 금지. 장비마다 동일 객체를 복제하거나 매 공격마다 배열/리스트/래퍼 생성 금지. 효과 없는 PC는 0/null 공유, 활성 데이터는 소형 primitive/공유 immutable 정보. 최신 기존 CCreatureSkillMod 표현과 통합하며 동일 이름의 두 번째 클래스 남발 금지.
3. TriggerSkillByAttack/TriggerSkillByDamage/TriggerSkillBySkill 의미를 사용하되, 즉시 피해 산술에 필요한 발동은 현재 공격/피격 문맥의 해당 단계에서 동기 판정한다. NC처럼 메시지를 신규 할당하여 중복 큐에 넣지 않는다. 이미 존재하는 serializer/owner 및 HP·MP CAS 사용. 멀티 producer 타겟 피해의 안전성을 소켓 직렬화만으로 보장한다고 가정하지 않는다.
4. 이벤트 조건을 실제 명중, positive damage, 보호 및 대상 유효성, 근/원/마법, 반사/지속/무기 추가타/인형/스킬 직접 피해 등으로 분류하고 기존 참고팩 실행 계약과 비교한다. 이벤트마다 같은 그룹 추첨 정확히 1회. 확률 DR과 회복/신의는 순서와 HP 기준을 분리한다. 피해 처리 단계의 순서가 불명확할 때 임의 확률 변경 대신 기존 동작과 기록으로 결정한다.
5. 기존 GameRandom, SC_SkillSound의 send/broadcast 메서드 재사용. 실제 피해나 효과 적용 후 성공 연출을 전송. 기절/무적/텔레포트/죽음 등 실패 공격에서 성공 proc 연출 금지.
6. 방어구 데이터 전수 이관 및 테스트가 끝나면 legacy defense 코드/DB 행을 제거한다. 무기 발동은 기존 loader 유지. 전체 장비를 매 피격마다 순회하지 않는다. 기존 ItemActionService/무기 마법/아이템 소비 거래와 범위를 섞지 않는다.

## 8. 필수 독립 검증 및 채택 기준

- 최신 통합 SRC SHA와 실제 DB/스크립트 hash 고정, 전체 Java21 의존성 컴파일 및 테스트. 전체 legacy getDef/defense model 참조 제거 확인. getAtk 및 무기 코드/행은 이전과 byte-identical 또는 명시적 필수 변경 0건.
- 결정적 RNG/가상 시계로 위 모든 ID, E=0~15/음수 경계, 확률 0/100/경계, 정확한 강화별 양, buff 2배/절반/데스힐 조합, 500ms/5초 등 기존 reuse 계약, 장착/해제/강화/동일 ID 다중 장신구를 테스트. 각각 기대값과 실제 호출부 판정 비교.
- 실제 PVP/PVE, PC↔NPC, 근/원/마법·키링크·반사·DOT, 0/1/2 피해 및 치명타·버닝/퓨리·마법 인형·드래곤 갑옷 조합을 테스트. 일반 스킬 DR 순서/맨손/무기 마법/치명타 회귀 0건. 다중 리덕션 후보 중 최대 하나 및 SFX 하나.
- 공격자/피격자의 상태 갱신 및 동시 공격, heal vs lethal, 장비 교체/강화/로그아웃/reload와 발동의 경쟁, death claim, CacheD ACK loss 및 재접속·재시작. lost update/중복 발동/의도치 않은 부활/재사용 우회 0건.
- 할파스 저HP 생존기: 단일·다중 치명타, HP10 경계/overkill, cooldown 직전·직후, 신의 12초 효과/해제, 쿨타임의 영구 유지, 거래/교체/재접속/재시작/서버 장애 및 복구. 미확인 파라미터를 임의값으로 채운 채 테스트 완료 보고 금지.
- 실제 10만회 이상 RNG 회귀와 JFR/JOL/GC, 동접 1,000/5,000명 전투 부하에서 착용 장비 전체 순회 제거, per-hit 할당 0, CPU/p99 비교 최소 5회. 효과 없는 캐릭터의 비용 증가 금지.
- DB 삭제 전 19개 백업 방어구 및 운영 추가행 전수 매핑, 무기 159행(백업 기준) 전후 값 보존, 장애 시 rollback. 실제 인게임에서 모든 장비 발동 확인 이후 기존 defense 제거 완료로 판정.

**결론:** 방어구만 NC식 item→skill→equip validation→trigger 실행 구조로 이관한다. 할파스 3종은 이미 우리 팩에 존재하며 가호/신의의 실행을 추가할 대상이다. 확인되지 않은 원본 수치와 세부 조건을 날조하지 않는다. 무기 발동은 다음 별도 작업이다.

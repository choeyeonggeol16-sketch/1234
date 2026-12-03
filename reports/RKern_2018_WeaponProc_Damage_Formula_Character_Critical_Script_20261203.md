# RKern — 2018년 말 무기 발동 마법 / 일본 실측 공식 / 캐릭터 마법 치명타 / 스크립트 이관

작성일 2026-12-03 KST. 사용자 최종 지시: **무기별 독립 마법 치명타율을 설정하지 않는다. 발동 마법은 공격 캐릭터의 실제 고유 마법 치명타율(직업·레벨·INT·유효 장비·버프)을 참조한다.** 무기 발동 확률과 마법 치명타율을 구분한다. 마법 치명타 자체를 삭제하라는 의미가 아니다. 고정 12%, 무기별 치명타 확률, 물리 치명타 판정 재사용 금지.

기준: [e7c952474b2a8d1945ba97458a1938032f0d121c](https://github.com/choeyeonggeol16-sketch/1234/tree/e7c952474b2a8d1945ba97458a1938032f0d121c), rkern/release-20261203-legendary-native-tooltips. [전설 무기 옵션 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/7ae70163662f9450e1e4712b46d03ab5ad4a33f2/reports/RKern_Lineage_2018_Legendary_Weapons_8_Equipment_Script_Audit_20261203.md) 및 [정식 툴팁 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/b48b4d1a4307c42b0626d79cdc630ab838fa23dd/reports/RKern_Item_Tooltip_Protocol_Titan_ETC_Visibility_Audit_20261203.md) 연계.

2018-12-31 한국 PC 라이브 기준. **가이아 이블 트릭, 크로노스 HP 흡수, 붉은 이도류 홀드는 복원 제외.** 마족·신묘의 이블 트릭은 가이아와 다르다. 2019 이후 용 무기 및 후대 효과를 2018 원본으로 혼입 금지. 운영 커스텀을 무단 삭제하지 않는다.

## 1. 근거 및 한계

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

## 2. 캐릭터 마법 치명타 — 최우선

J2의 고정 12%는 스탯 개편 이전 분석자의 추정이다. J4는 마법 치명타 1.5배, 키링크 기본 공격 1.25배 및 INT 마법 치명타 스탯을 명시한다. R의 MagicWeaponDamageCalculator.criticalOccur()는 INT 기반 + get_magic_critical_rate() + 직업·레벨 기본을 합산한다. 사용자가 지정한 구현 계약은 실제 캐릭터 마치 참조이며, 모든 2018 NC 무기에서 동일했다는 독립 입증과 구분한다.

최신 [L1Character.java L298~305](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L298-L305), [L653~670](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L653-L670), [L2736~2741](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2736-L2741):
- GetStatMCriticalProb(): INT 테이블. getBaseMagicCritical(): 직업/레벨 기본 + m_nAddedMCriticalProb. get_magic_critical_rate(): 누적 장비/기타 및 pumped skill.
- 합계 후보: clamp(GetStatMCriticalProb() + (int)(getBaseMagicCritical()*Config.CHARACTER_MAGICCRI_RATE) + get_magic_critical_rate() + 별도 유효 마안 등, 0,100). 실제 기존 Config/버프 계약 확인, 이미 getter에 포함된 직업 기본/장비/버프를 다시 더하지 않는다.
- [L1Magic.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Magic.java)의 일반 주문별 10% override를 복사하지 않는다. 무기 proc은 새 독립 확률을 갖지 않는다. 일반 주문 및 키링크 기본 공격은 이 작업에서 일괄 변경하지 않는다.
- 캐릭터 마치0%면 마법 피해 치명타0%, 20%면 발동 성공 중20%, 100%면 해당 치명타 허용 피해는 항상. 물리 크리와 별개. 예: 발동률10%, 캐릭터 마치20%인 실험의 10만 명중에서 발동 약1만, 발동 마치 약2천의 기대값.
- 스크립트의 critMode는 CHARACTER/NONE만 허용. 순수 MP흡수/홀드/독 상태/즉사 등에 1.5배 강제 금지. 제로스 발동명 '크리티컬 선 버스트'만으로 100% 치명타를 강제하지 않는다.
- 장비가 캐릭터에게 주는 마치 옵션 자체는 유지한다. 무기별 별도 proc 치명타율 및 강화당 독립 proc 치명타율은 금지. 다단 피해의 매 타격 판정/공유 판정은 원본 추가 확인.

## 3. 피해 공식

[SpellDamageFormula.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/SpellDamageFormula.java)의 기존 정수 산술 재사용 검토. R 계산기는 A에서 12 대신 2*MH를 빼고 속성 저항을 마지막에 곱하므로 그대로 복제하지 않는다.

- D = fixed + sum(count회, U[1,sides]). diceCount, diceSides, fixed 분리. DB의 min_val/max_val은 난수 범위이며 diceCount/sides와 다르다.
- bonusSP = GetStatSp() - GetStatBaseSp(), MB+ML 한 번만 제외.
- A100 = max(0, floor(100 + 75*(INT + bonusSP - 12)/8 - ER)). ER은 해당 속성의 저항 백분율. J1의 -100~100 범위 및 2자리 절삭을 현재 코드와 대조. 속성 저항 이중 곱 금지.
- 2015 J1 B100 후보: X=MR-MH, X<=100이면 100-floor(X/2), X>=100이면 60-floor(X/10). 저 MR/음수/과대 MR 경계 검증.
- 현재 2016 RKern B100 후보: floor((classC100-2*floor(WIS/2))*X^(-0.3)). 군주230, 기사/용기사/전사240, 요정/다엘/환술사220, 마법사200. supports()의 알려진 PC 직업, X>=10 및 WIS 조건을 보존. NPC/낮은 MR은 별도 검증된 fallback 필요. J5가 지적한 MH 영향 및 무기 마법에서 2016 공식 적용 여부는 추가 확인한다.
- 후보 계산 순서: base=floor(D*A100/100); 캐릭터 마치 성공이면 floor(base*3/2); resisted=floor(base*B100/100); out=max(0,resisted+MD-DR). J1의 2015 MD는 MR 전 가산, J5의 2016 일반 마법 정정 및 현재 RKern은 MR 후 가산. 무기 proc 적용 순서를 실측으로 확정한다.
- MD는 실제 INT/직업/장비 마법 피해 기여를 한 번만 적용. 일반 물리 타격 배율, DR, 이뮨을 proc에 이중 적용하지 않는다. 공격당 BigInteger/new/중복 pow 계산 금지. Java 공통 계산기와 무기별 텍스트 데이터 분리.

### 확보한 실제 실측

| 발동 | 확률 | 기본 피해 | 기타 |
|---|---|---|---|
| 헬 파이어 (J2) | 1+E% | 16D5+40, 56~120, 평균88, 분산32 | 불, 피해 지연500ms 후보. 이레이즈 해제, 다른 마법과 간섭 관측 |
| 테베 체이서 (J3) | 250/5843=4.28%, 99% CI 3.63~5.01% | 1타 평균50.08, SD9.808, 3타, 지 속성 | PC 연타감쇠 관측, NPC 구분. 난수 분포 미확정 |
| +9 데불 (K1) | 19/153 유효 명중 | INT27/SP23, 기사 MR145, 불속성 약화, 일반평균78.64/발동 포함214.78 | 2014 관측값, 기본 난수 피해로 사용 금지 |

J2의 PC HP1 제한과 NPC 치사 가능 관측은 2018 한국 적용을 확인하기 전 강제하지 않는다. J3의 기본 평균50을 고정50이나 임의 dice로 바꾸지 않는다. R의 1300ms 다단 간격은 참고팩 수치다.

## 4. 무기별 스크립트 이관 후보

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

## 5. 스크립트 구현 지시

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

## 6. 실행 구조

[CCreatureTrigger.java](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/CCreatureTrigger.java)의 기존 피해·마법 피해 반응 및 CAttackAction, CCreatureSkillMod를 활용. 최신 일반 공격 직접 경로에서 ItemSkillModelLoader.getAtk()/L1WeaponSkill 직접 호출을 찾지 못했다. 전체 파생 경로까지 검사 후 NC식 ValidateItemSkills / TriggerSkillByAttack / CheckTriggerSkillCondition 역할을 연결. 무기 장착 때 활성 공유 정의 참조 갱신. 공격당 DB, 객체, 맵 복사, 별도 worker/queue/lock 금지.

- 성공한 유효 hit에서 발동을 정확히 한 번 추첨. miss/죽은 대상/보호/취소/재귀 발동 금지. 기존 카배/타이탄/인페르노/인형/방어구 우선순위 보존.
- 지연 피해/3타는 기존 CIO timing wheel. 피해 첫 지연, 반복 간격, 재발동 reuse, 간섭 그룹은 별개 데이터. 시전자·대상 session/SmartID/생명세대/map/무기 identity 및 강화 스냅샷 검증. 사망·맵 이동·교체·로그아웃 시 실제 계약에 맞게 취소.
- HP/MP 흡수는 피해/실제 차감/회복량을 분리. HP0/MP0/최대치, 워터라이프/폴루트/데스힐 등 기존 계약 확인. 원자적 HP·MP 변경과 death claim 유지. R의 직접 get/set 및 catch(Throwable) 뒤 HP 직접 감소 fallback 복사 금지.
- reload는 immutable 전체 검증 후 교체, 실패 시 이전 정의 유지. 일반 물리 공격/주문/키링크를 전역 재작성하지 않는다.

## 7. 필수 독립 검증

1. 최신 통합 SRC, 운영 DB, script, 클라 해시. 전수 ID/variant 매핑. JDK21 전체 컴파일 및 기존 테스트.
2. 헬 파이어 최소56/최대120/평균88/분산32. 10만회 RNG 검증. 테베 3타 평균/분산 비교. +0/1/5/9/10/15, +10 전용 기술 경계. 명중 대비 실제 발동률을 별도 측정.
3. 동일 무기에서 캐릭터 마치0/20/100%, INT/레벨/직업/장비/버프 변경. 발동률은 그대로, 성공한 발동 중 마치 비율만 변동. 고정12%, 무기별 독립 마치, 물리 치명타 재사용, 이중 합산 0건. 마법 1.5배와 키링크 기본 1.25배 구분.
4. INT+bonusSP 12/22/45, 속성 저항 음수/0/30/100, MR-MH -10/0/9/10/99/100/101/145, 8직업/WIS/NPC. A/B 정수 절삭과 MD 위치/DR 중복 검사. 산술 벡터 D88,A100=100,B100=50,MD5,DR10이면 일반39/치명61. 공식 단위 테스트와 역사적 검증 구분.
5. 실제 PVP/PVE 추가 피해, 카매/이레이즈/이뮨, 타이탄·인형·반사, 광역 아군·안전지대, 흡수량/홀드/디지즈/독/즉사, 3타 취소 및 동시 공격. lost update/중복 피해/스탯 drift 0건.
6. 확률/피해 분포 각각 10만회 이상 검증, 실제 인게임 기록·패킷 제출. 동접1000/5000 기준 CPU/JFR/GC/p99 동일 부하 최소5회. per-hit allocation 증가 금지.
7. 사용자 제외 세 효과 신규 발동 0건. 다른 마족 이블 트릭 및 기존 정상 무기 보존. 후대 무기 혼입 금지. 실제 정상 표기 및 피해와 스크립트 일치.

**완료 판정:** 원본 확인, 일본 실측, 참고팩, 운영 승인 근사를 분리하고 검증된 값만 활성화한다. 캐릭터 고유 마치 참조를 필수 계약으로 채택한다. 이번 커밋은 조사 및 구현 지시서만 추가한다. 실제 무기 스크립트/생산 코드/DB는 수정하지 않았고 전체 원본 수치 및 인게임 검증은 미완료다.

## 8. 추가 실측 조사 — 마법검·흡수 무기의 피해 기준 보강

### 8.1 확인된 자료와 후보값 (2018-12-31 이전 우선)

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

### 8.2 한국 PC 파워북 2014-03-14 실험 — 커츠·데불 직접 비교

[인벤에 보존된 파워북 실험](https://www.inven.co.kr/board/lineage/3761/82?category=%EC%8B%A4%ED%97%98%EC%8B%A4&iskin=lineage&my=opi&vtype=pc)에서 동일 조건의 양 무기 표를 직접 확인했다. 공격자 81 불요정 STR34/INT27/표시SP23, 피격자 81 기사 AC-100/MR145, 화령3단 +9, 소울 오브 프레임 등 버프, 대상 불속성 약화.

| 무기 | 일반 평균 | 마법 발동 포함 평균 | 두 평균 차이 | 발동/유효 명중 |
|---|---:|---:|---:|---:|
| 커츠 | 80.36 | 212.87 | 132.51 | 16/152=10.53% |
| 데불 | 78.64 | 214.78 | 136.14 | 19/153=12.42% |

원문에 기재된 발동 확률은 각각 11.76%와 12.1%로 집계 분모와 불일치한다. 여기서는 표의 일반 명중+발동 명중으로 재계산했다. 두 평균 차이는 실제 조건에서의 추가 피해 추정이지 기본 마법 위력이 아니다. 불속성 약화 조건은 바람 속성 커츠와 동일한 영향을 준다고 가정할 수 없다. 실험의 버프/물리 피해 분포 및 당시 MR 공식과 맞춰 재현한다.

### 8.3 HP 흡수 계열의 별도 산식

2015 일본 [계산식 정리](https://recordgame.blogspot.com/2015/09/blog-post_2.html)는 바람칼날/파멸 대검/행운 장검·도끼 흡수를 무기 자체 난수+강화+무기 추가타격+유효 속성타격의 합을 8로 나누어 절삭하는 모델로 설명한다. [2013 블러드 서커 자료](https://linandel.doorblog.jp/archives/34856263.html)는 무기 난수+강화+무기 추가 피해+블레스 웨폰+속성의 합을 8로 나눈 뒤 +1하여 절삭하는 후보를 제시하고, 흡수 발생률 약80%를 추정한다. [2022 후대 검토](https://lineage.hatenablog.com/entry/2022/01/06/%E3%83%AA%E3%83%8D%E3%83%BC%E3%82%B8%E3%83%A5_%E3%83%AA%E3%83%9E%E3%82%B9%E3%82%BF%E3%83%BC_%E5%90%B8%E5%8F%8E%EF%BC%9AHP%EF%BC%88%E5%90%B8%E5%8F%8E%E3%83%80%E3%83%A1%E3%83%BC%E3%82%B8%EF%BC%89)에도 +1과 약80% 추정이 나온다.

따라서 흡수량을 최종 총 물리 피해/8로 정하는 것은 근거가 약하다. 실제 무기 난수와 소유 옵션을 재사용하고, 직업/캐릭터 STR 보너스, 타격 배율, 속성, 언데드, 손상, +1 오프셋의 포함 여부를 독립 검증한다. 발동률과 흡수량을 따로 설정. 80%는 모든 무기의 공식 확정치가 아니다. 이블 리버스/아이스 이럽션의 마법 피해 기반 흡수는 이 물리 흡수와 분리한다.

### 8.4 추가 결론 및 남은 불확실성

- [2015 연구 스프레드시트](https://docs.google.com/spreadsheets/d/1P7unh7Sky0a_Iafq_9iqKBfMoUzsKDERUwSs899qpLY/edit?usp=sharing)의 소개 시트와 연구자의 주의사항을 확인했으나 실제 무기 탭 전체와 CSV 추출은 실패했다.
- 수정 결정체 지팡이, 제로스, 바포메트, 얼음 여왕, 혹한 창, 광풍 도끼, 살천 활, 살기 키링크, 파괴/론드, 쿠쿨칸, 마족/신묘 및 +10 악몽/나락/섬멸/싸울 혼의 정확한 2018 기본 dice/피해는 독립 실측 원본을 아직 찾지 못했다. 섹션4의 D/R 값은 역사적 확정값이 아니라 구현 비교용이다. 2017 리니지M 실험을 PC 수치로 가져오지 않는다.
- [2020-12-16 마법사 리부트 공지](https://www.inven.co.kr/board/lineage/3761/1904?p=8)는 기존에는 빗나가도 무기 마법이 발동할 수 있었다고 명시한다. 따라서 섹션6의 '유효 명중에서만'은 현재 안전한 기본 후보이며 2018 원본 확정으로 간주하면 안 된다. 특히 지팡이/키링크와 기타 무기별 명중 조건을 당시 PC 자료로 확정한다. 명중·발동·치명타를 각각 별도 이벤트로 검증한다.
- 스크립트에 출처 수준, 평균/정확한 난수 분포, 발동 지연/재사용/간섭, 속성·MR·추가 마법 피해 반영, 캐릭터 마치 적용 여부를 분리. 검증되지 않은 평균 후보를 공식 dice처럼 활성화하지 않는다. 이번 보강은 문서만 변경하며 실제 스크립트/생산 코드/DB 수정은 없음.

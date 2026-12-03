# RKern — 2018년 말 무기 옵션 전수 감사 / 숨은 PvP 명중·대미지 스크립트 이관
작성: 2026-12-04. 사용자 최종 지시를 반영한 구현 기준서.

## 1. 최우선 사용자 확정 계약

**weapon_damage / legacy weapon_damege는 아이템 고유 능력치가 아닌 숨겨진 PvP 전용 명중·대미지 보정이다. 모든 값을 0으로 초기화하고 script/weapon-damage.txt(제안 파일명)로 이관한다. 어떠한 보정값도 아이템 툴팁에 표시하지 않는다. 앞으로 값을 변경해도 플레이어 대 플레이어 공격에서만 적용한다. PvE에는 절대 적용하지 않는다.** 기본 무기 능력치, 강화 피해, 정상 특수 옵션, 실제 고유 발동 마법 및 별도 캐릭터 PvP DR은 이 초기화 대상이 아니다.

- 이전 대화의 "기존 숨은 보정값 유지" 지시는 철회한다. 이전 [2018 복원 통합 구현 기준서](https://github.com/choeyeonggeol16-sketch/1234/blob/main/reports/RKern_2018_Complete_Restoration_WeaponProc_Interaction_Master_20261203.md)에서 weapon_damage를 유지하라고 한 문구도 본 최신 지시가 우선한다.
- 앞서 발견한 무기별 역사적 불일치 모두 아래 목록에 포함. 정확한 2018 수치를 입증한 항목만 정정하고 자료가 부족한 항목은 추가 검증한다. 2019~2021 이후 옵션과 리니지M 혼입 금지. 기존 사용자 지정 커스텀·고유 발동률/피해 공식·카오틱 조건·이미 정상화한 집행급 8종 유지. 기존 힐량/엘릭서 제외 유지.
- 생산 기준: [e7c9524](https://github.com/choeyeonggeol16-sketch/1234/tree/e7c952474b2a8d1945ba97458a1938032f0d121c), rkern/release-20261203-legendary-native-tooltips HEAD 재조회. 더 최신 생산 릴리스가 있으면 해당 소스에서 재대조. equipment-base.txt의 576개 weapon 정의 및 equipment-options.txt/registered 옵션을 확인했다.
- Library net.sql(2026-10-31 업로드 백업) 58,696,941 bytes, SHA256 c2ffb09a4f1d63c28b233c76a055d4c8cd90acde68400a2a3316a4509b53a311 직접 파싱. weapon 576행. 구 weapon_damege 191행, 고유 ID 186개, 실제 0 아닌 보정 ID 40개, 상충 비영(非零) 값 0건, 신 weapon_damage 없음. 운영 DB는 별도 확인 필요. 백업의 base 수치보다 최신 스크립트 우선, 이름/재질/무게/종류는 백업과 실제 운영 템플릿 대조.
- 이번 작업은 문서 게시만 수행. 생산 Java/스크립트/운영 DB 미변경, 실제 게임 및 통합 컴파일 미실시.

## 2. 출처 및 연대 판정

- H1 [NC 공식 2018 셰이프 체인지](https://lineage.plaync.com/update/history/2018/181011_shapechange): 전사 도끼 4종 피해 +1/무게 감소, 진노 +8~10 정령 적중, 섬멸 비손상.
- H2 [2018-10-01 테스트 공지 보존](https://www.inven.co.kr/board/lineage/3761/1545?category=%ED%85%8C%EC%84%AD&vtype=pc): H1과 일치하는 구체적인 전후 숫자.
- H3 [2017-05-17 요정 리뉴얼 한국 라이브 공지](https://www.inven.co.kr/board/lineage/3761/1382), [동시기 한국 파워북 일본어 보존](https://www.lineagenews.info/article/450038983.html): 원거리 공격력, 치명타, 화살 및 활 종류 변경.
- H4 [2019 리마스터 사전 안내 일본어 보존](https://www.lineagenews.info/article/464748286.html): 구형/리마스터 빈티지 무기 전후. 2019-01~03 사이 중간 변경 여부도 확인 후 2018-12-31에 맞춤.
- H5 [2014-03 한국 파워북 커츠/데불 실험 보존](https://www.inven.co.kr/board/lineage/3761/82?vtype=pc), [2014-02 데불 정보](https://www.inven.co.kr/board/lineage/3761/13): 당시 기본 피해/명중/추가 피해.
- H6 [2020년 말 마법사 리부트 공식 내용 일본어 보존](https://www.lineagenews.info/article/479051176.html): 제로스/얼음 여왕 지팡이 구형 및 후대 피해.
- H7 [2021-05-06 기사/요정 클래스 리부트 공지](https://www.inven.co.kr/board/lineage/3761/1937?iskin=lineage), [일본어 보존](https://www.lineagenews.info/article/481703793.html): 나발 및 악몽의 후대 변경.
- H8 [2017-02-08 영웅 무기 리뉴얼 공지](https://m.inven.co.kr/board/lineage/3761/1326?category=%EC%97%85%EB%8D%B0%EC%9D%B4%ED%8A%B8&my=post&p=8): 이벤트 영웅 양손검의 STR/CON.
- H9 [2015 포르세/드래곤 슬레이어 리뉴얼 기사](https://m.inven.co.kr/webzine/wznews.php?idx=148607&iskin=lineage): 포르세 치명타, 당시 피해; 2018까지 후속 변화 확인.
- H10 [악몽 PC 아이템 DB](https://lineage.inven.co.kr/dataninfo2/item/?code=134), [악마왕의 활 PC 아이템 DB](https://lineage.inven.co.kr/dataninfo2/item/?code=102), [살기의 키링크 PC 아이템 DB](https://lineage.inven.co.kr/dataninfo2/item/?code=00341): 보조 자료. 개별 DB 행의 마지막 갱신일이 불명확하므로 2018 확정값 단독 근거로 사용하지 않음.
- H11 [2014 악몽 성향 실험](https://www.inven.co.kr/board/lineage/348/1452?vtype=pc), [악몽/진노 당시 정보](https://www.inven.co.kr/board/lineage/3761/226?iskin=lineage): 카오틱 고유 추가 피해의 근거. 숨은 운영 보정과 분리.
- H12 [커츠/데불 등 리마스터 인벤 DB](https://lineage.inven.co.kr/dataninfo2/item/?class1=1&class2=101): 현행/후대 수치가 최신 RKern에 섞인 여부를 비교하는 용도. 과거 시점 확정 근거가 아님.

## 3. 실제 무기별 차이 목록 (앞서 조사한 전 항목)

A = 해당 시기 라이브 변경으로 확정, B = 강한 후보(2018 말까지의 연속성 추가 확인), C = 자료 불완전/후대 자료·변형 정책 확인, KEEP = 현행 기본 정상. 표의 현재 공격력·명중·피해는 최신 equipment-base 기준, 재질/타입/무게는 백업 기준이다. 사용자 승인 운영 특수 옵션은 별도 표시한다. 기본 공격력은 작은/큰 몬스터 순.

| 등급 | 무기 / 실제 ID | RKern 현행 | 2018 복원 목표/확인 사항 | 근거 |
|---|---|---|---|---|
| A | 혈풍 도끼 203005 | 23/26, 무게110 | 24/27, 무게100 | H1/H2 |
| A | 태풍 도끼 203006, 축복616 | 28/30, 무게110 | 29/31, 무게100 | H1/H2 |
| A | 거인 도끼 203007 | 22/24, 무게120 | 23/25, 무게100 | H1/H2 |
| A | 대장장이 도끼 203014 | 15/15, 무게50 | 16/16, 무게40 | H1/H2 |
| A | 진노 크로우 1137 | 24/20, 추타6, 명중6, STR2, 별도 강화 프로필 없음 | +7 이하 정령적중 0, +8=1,+9=2,+10 이상=3; 기본 옵션 유지 | H1/H2 |
| KEEP | 섬멸 체인소드 203017/618 | 27/22, 추타5, 명중6, canbedmg 생략=0 | 2018 비손상과 일치. 기존 +7~10 용언 적중 프로필, 발동 효과는 별개 검증 | H1/H2 |
| B | 일본도 41 (100041/200041 변형) | 41=8/10 명중1 추타1, 변형=10/12 명중1 추타0 | 리마스터 직전 10/12, 명중1, 추타0, 철 한손검; 41의 혼합 수치 정리, 이미 정상 변형은 보존 | H4 |
| B | 붉은 기사의 검 30 | 15/13, 추타3, STR1, 은 | 구형 8/12, STR1, 철, 추타0. 재질에 따른 언데드 추가 피해도 자동으로 일치해야 함. 붉은 기사의 대검과 혼동 금지 | H4 |
| B | 장궁 181 (100181 변형) | 181=14/12 추타4, 변형=9/7 추타3 | 9/7, 추타3, 양손, 목재. 2017 수치 확인, 정상 변형 유지 | H3/H4 |
| B | 크로스 보우 180,100180 | 180=9/6 명중2 추타3, singlebow; 변형9/6 명중3 추타2, bow | 구형 9/6 명중3 추타2, 양손 여부도 확인. 현재 180은 후대 옵션 혼입; 변형 정상값 보존 | H3/H4 |
| B | 흑빛 이도류 81 | 15/10, 명중4, 추타1, STR1 | 구형 15/10, 명중3, 추타1, STR0; 재질 및 다른 variant도 확인 | H4 |
| B | 흑빛 크로우 162 | 17/15, 명중2, 추타3, STR1 | 구형 17/15, 명중0, 추타3, STR0 | H4 |
| B | 커츠 54/619 | 54=18/11 명중9 추타5, 축복619=15/11 명중9 추타5 | 2014 15/11 명중4 추타5 확인. 2018 명중 변경 시점 재확인(명중9를 임의로 4로 낮추지 말 것). 기본 18/11 혼입을 조사, 정상 축복 피해 보존 | H5/H12 |
| B | 데스나이트 불검 58/625 | 58=20/9 추타3 명중8, 625=18/10 추타2 명중7 | 구형 18/10 추타2 명중7 후보; 2014 원문과 변형 일치. 2018 후속 변경 여부 확인 | H5/H12 |
| B | 나이트발드 양손검 59/617/11121 | 28/36, 명중7, 추타6, STR1, 무게150, 기술적중5 | 2021 공지 이전 24/36 확인. 2015 수치도 다르므로 2018 당시 기본 피해/무게150→100 시점을 확인한 후 정정. 2021 +9/+10 추가 기술 적중 및 비손상은 소급 금지 | H7/H9 |
| B | 제로스 202003/620 | 16/16, 추타3 명중8 INT1 SP5 | 2020 리부트 이전 4/4, 나머지 일치. 2018 원본 확인 후 피해만 정정. 현재 승인 발동 피해 유지 | H6 |
| B | 얼음 여왕 지팡이 121 | 8/9 추타1 명중5 | 2020 리부트 이전 3/4. 마력을 잃은 지팡이111과 구분 | H6 |
| B | 영웅 양손검 316 | 31/30 추타17 명중4 CON1, STR0 | 2017 이벤트 갱신 기준 STR1/CON1, 31/30 추타17 명중4 비손상. 실제 이벤트 ID 및 기간제 정책 유지 | H8 |
| B | 악마왕 활 1014 | 20/18 추타4 명중4 원치1, DB bow/iron | 2017 양손/한손 변경 및 PC DB 한손활·백금. 2018 정확한 타입/재질/착용 클래스 확인 후 변경. 방패 장착/공격 모션/거리/탄 소비 필수 회귀 | H3/H10 |
| C | 축복 파괴 장궁 621, 일반1122 | 20/16 명중7 추타3 원치2, 621에 근치5 추가 | 활의 근거리 치명타 +5는 의심 옵션. 2017 원거리 치명타2와 구분, 사용자 지정 축복 변형 보너스인지 확인. 정상 원거리 옵션 삭제 금지 | H3/현행 |
| B | 포르세 검 203019 (구 ID45 별개) | 28/23 추타3 명중6, 근치 필드 생략 | 2015 리뉴얼에서 근치10%, 언데드 추가, 비손상 확인. 25/23 당시 피해와 28/23 후속 시점 검증; 전체 다른 스크립트/등록/DB 추가 효과 확인 후 누락된 근치만 복원. ID45 구형 검과 혼동 금지 | H9 |
| C | 살기 키링크 7000223/505015 및 실제 변형 | DB 무게30, 35/35 INT1 SP2; 505015 근치5, 옵션 스크립트 마치/용언 적중 | PC DB 무게35, 기본 마치1. 2018 정확한 무게 및 강화별 마치 확인. 축복 근치5의 사용자 의도 확인. 키링크 산식과 승인 밸런스는 별도 | H10 |
| C | 드래곤 슬레이어 66 | 33/40 추타12 명중9 STR2 근치3, script MELEE_DAMAGE_UP=2E; DB sword/blackmithril | 2015 집행급 개편 기사와 현행 차이. 2018의 종류, 재질, 소대 피해, 강화당 추타, 드래곤의 일격 전부 정확한 원본 및 사용자 승인 커스텀 확인. 2015 수치를 그대로 복사하지 않음 | H9 |
| KEEP/A | 악몽 장궁 1136/622 | 24/19 추타6 명중7 DEX2, 일반 원치3/축복8, 둘 다 정령적중3 | 기본 피해·추타·명중·DEX·일반 원치3 유지. 2021에 추가된 기본 정령적중3은 2018 본품에서 제거. 축복 원치+5는 의도적 변형인지 확인 후 판단. 숨은 +10은 사용자 지시에 따라 초기화. | H3/H7/H10/H11 |

**2018 본서버와 동일한 항목은 변경 금지.** 특히 리마스터 직전과 2020/2021 개편 전 숫자를 2018 확정값으로 잘못 표기하지 말 것. 사용자 지정 초기값 변경(숨은 보정)은 역사 수치와 별개로 즉시 이관 명세 확정이다.

## 4. 악몽 장궁 +16 표시의 실제 원인

- [script/equipment-base.txt L358-L358](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/script/equipment-base.txt#L358-L358) 및 [script/equipment-base.txt L410-L410](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/script/equipment-base.txt#L410-L410): 622/1136의 기본 dmgmodifier=6.
- net.sql legacy weapon_damege 실제 행: (1136, 악몽의 장궁, 10). 사용자가 본 원거리 피해 +16과 일치. 운영 DB 현재 값은 미확인.
- [l1j/server/server/datatables/WeaponAddDamage.java L22-L26](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/datatables/WeaponAddDamage.java#L22-L26): 신/구 테이블 선택. [l1j/server/server/datatables/WeaponAddDamage.java L143-L148](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/datatables/WeaponAddDamage.java#L143-L148): base 명중/추타와 운영 보정 합산.
- [l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java L94-L97](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L94-L97), [l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java L170-L178](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L170-L178): 합산된 weaponBonus를 BOW_DAMAGE 및 MELEE_DAMAGE와 명중 라인에 표시. 따라서 +16은 단순 클라이언트 출력 오류가 아니라 기본 + 숨은 보정이 합산된 표시.
- [l1j/server/server/model/character/action/CAttackAction.java L920-L931](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L920-L931): 동일 합산 함수를 공격 초기화에 사용한다. 현재는 대상 종류와 무관하게 _weaponAddHit 및 _weaponAddDmg에 들어가므로 PvE/PvP 모두 영향.
- [l1j/server/server/model/character/action/CAttackAction.java L1585-L1588](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1585-L1588): 키링크 기본 공격도 _weaponAddDmg를 더하므로 음수 보정 초기화 시 변화가 있음. 이 변화는 숨은 보정 0이라는 사용자 지시의 결과이며, 키링크 기본 MR·INT·SP 공식의 재설계를 뜻하지 않는다.

악몽 일반 본품 정식 옵션 목표: 소/대 24/19, 원거리 추가 피해 +6, 명중 +7, DEX+2, 원거리 치명타3%, 양손, 백금, 무게35, 안전강화6, 비손상. +10 악몽 발동 및 카오틱 추가 피해는 기존 통합 보고서 계약 유지. 2017 공식 번역 자료와 2021 정령 적중 추가 공지로 뒷받침된다. 캐릭터 직업 제한은 번역/PC DB 간 충돌을 재확인한다.

## 5. 숨은 PvP 전용 명중·대미지 스크립트 설계 (최신 사용자 확정)

### 5.1 초기화 및 스크립트

기존 ItemScript 방식 사용, 파일명 예시 `script/weapon-damage.txt`. UTF-8, item_id 기반, 컬럼 PvP 추가 명중/PvP 추가 대미지. 실제 무기 576개 ID(또는 최신 운영 기준 전체 무기 ID) 전부 0, 누락 ID도 안전하게 0, 일반/축복/이벤트/소생/변형 ID 구분. 0 아닌 legacy 행을 가져와 초기값으로 넣는 행위 금지. 이전 값은 백업/감사 기록에만 보존.

~~~text
# item_id<TAB>pvp_add_hit<TAB>pvp_add_damage
54      0       0
58      0       0
59      0       0
617     0       0
622     0       0
1136    0       0
202003  0       0
203017  0       0
~~~

예시는 형식 설명이며 실제 파일은 전체 무기 ID를 포함. 입력 파서는 기존 ItemScript.readRows, ID 양수·존재 여부·중복·signed int 범위 검증, 오버플로 방어, 기존 immutable primitive lookup snapshot을 재사용한다. 새 클래스/워커/큐/매 공격 new 없이 기존 WeaponAddDamage의 책임을 정리한다. 리로드는 기존 정상 snapshot을 유지하며 신규 전체 정의가 유효할 때만 교체. 리로드 후 새 공격에만 새 값, 동일 타격의 명중/피해는 한 snapshot 기준.

### 5.2 전투 전용 분리

- `WeaponAddDamage`의 기존 getTemplateStatsPacked 호출부를 전수 조사한다. 공격 초기화에서 기본 hitModifier/dmgModifier는 항상 적용. 숨은 signed PvP 보정은 공격자 PC와 실제 대상 PC인 유효 PC_PC 일반 무기 공격일 때만 각각 합산한다. 몬스터, 펫, 서먼, 컴패니언, NPC, 도어 등 NPC 대상에는 0. NPC 공격에도 0. 자기 공격 및 보호/팀 차단은 기존 판정을 유지한다.
- 키링크 PC→PC의 기본 피해는 기존 _weaponAddDmg 합산 위치를 통해 숨은 PvP 피해를 받을 수 있도록 검증하되, 마법 기반 명중을 물리 명중으로 바꾸거나 MR 관통으로 변환하지 않는다. 무기 발동 마법, 직접 공격 주문, 반격, 인형, 독, 도트에 동일 보정을 재적용하지 않는다. 정상 PvP 공격의 명중과 피해에 각각 1회.
- 장비 자체의 실제 고유 PvP 옵션(ItemStat.PVP_DMG, 기존 GetPvpDamage 등), 정식 명중/추타, 속성 강화, 사용자 승인 카오틱 보너스, S37/S39 방어자 PvP DR과 분리. 모든 것을 0으로 만드는 것이 아님. 이번 0 초기화는 두 weapon damage 보정 테이블에 한정.
- 양수와 음수 보정 모두 지원하되 첫 배포 전부 0. 이전 음수 키링크 보정 제거로 PvE 피해가 오를 수 있으며 이는 사용자 지정 초기화 결과. 따로 키링크 공식/기본 무기 수치를 몰래 보정하여 상쇄하지 않는다. 피해0 clamp, 명중 경계, 무효 공격 처리 유지.

### 5.3 툴팁 및 표시 완전 분리

아이템 툴팁의 일반/축복/강화별 근거리 피해·명중, 원거리 피해·명중 등 정식 항목은 오직 실제 장비 기본 및 공개 효과에서 계산한다. `EquipmentOptionPresentation`의 weaponBonus를 template 기본 hit/damage만 읽는 경로로 분리하고 숨은 PvP 보정 조회 자체를 제거. 이 때문에 악몽 기본 추타는 +6으로 표시된다. 현재 base+DB 합산 +16 표시 제거.

**숨은 값은 0일 때뿐 아니라 운영자가 나중에 +10 또는 -20으로 바꾸어도 툴팁에 절대 나타나지 않아야 한다.** 별도의 "PvP 추가 대미지 +10"이나 텍스트 옵션으로 우회 표시도 금지. 아이템 상세/인벤토리/거래/상점/창고/착용 장비 등 모든 동일 효과 표시 경로와 FULL/COMPACT/BRIEF 패킷 검증. 기존 공개 정식 PvP 옵션은 숨기지 않는다. 캐릭터 상태창에 전역 능력치로 잘못 합산하지 않는다.

### 5.4 DB 제거 절차

운영 DB에서 신 weapon_damage 및 구 weapon_damege의 존재 여부와 스키마, 모든 호출부, 기동/리로드/관리자 명령/설치 SQL/마이그레이션 확인. 기존 전체 행은 별도 백업에만 보존하고 신규 스크립트 초기값 0으로 한다. JDBC 쿼리와 information_schema 분기 및 SQL fallback 제거. 최종 이관·테스트 후 양쪽 테이블 DROP 및 신규 설치 스키마에서 삭제. 운영 DB에 선행 DROP 금지. weapon/armor 등 정상 템플릿은 그대로 유지. 이전 WeaponAddDamage의 Java 호출부는 안전한 스크립트 로더에 연결하고 명칭을 유지하거나 기존 네이밍에 맞추되 새 중복 로더 금지.

### 5.5 기존 비영 값 — 감사 기록 (초기값으로 복사 금지)

net.sql에서 직접 확인한 40개 ID:
~~~text
54:8 86:-3 283:-20 503:-20 504:-20 618:7 620:10 623:5
1112:-20 1120:-20 59:10 1135:-20 1136:10 617:10 202003:10
202013:-5 202014:-20 203006:3 203017:7 203018:5 203019:8
7000213:-20 21120:-20 17000223:-20 7000223:-20 619:8 616:3
7000226:-20 7000229:-2 7000230:-3 213:15 217:15
123008:-20 123006:5 123001:5 123002:5 123003:3 123004:5
123005:5 123007:5
~~~
현재 생산 576개 정의와 이전 DB의 186개 보정 ID를 대조하고 누락/미존재/variant를 보고하되 모든 숨은 명중·피해 0 정책 적용. 값은 실제 사용자 승인 없이는 다시 복구하지 않는다.

## 6. 무기 전수 검수 방법 및 구현 완료 조건

최신 무기 576행의 이름/ID/일반·축복 variant를 DB와 연결하고, 2018 한국 라이브 기준 날짜가 명시된 자료의 소대 피해/추타/명중/재질/무게/한손·양손/손상/사용 클래스/안전강화/스탯/HP·MP·SP·MR/치명타/강화별 적중/발동 효과를 한 행씩 대조. 2017 요정 리뉴얼의 화살/스팅과 관통→치명타 전환 및 2018 클래스 케어 포함. 근거가 없는 무기 값을 추측하여 일괄 수정 금지. 기존 마법검/흡수/카오틱/+10 전용 발동/집행급 보고서의 사용자 계약 유지.

| 필수 테스트 | 합격 조건 |
|---|---|
| 초기화 후 모든 실제 무기 | 숨은 명중·피해 0, 이전 40 비영 ID도 0 |
| 악몽1136/622 +0, +9, +10 / 착용 및 상세 | 기본 원거리 추가 피해+6, 정식 옵션 보존. 후대 정령적중 제거 확인; 기존 발동 조건 별도 |
| 테스트 스크립트 악몽 PvP hit+5/dmg+10 | PC→PC 명중 계산에 +5, 피해 성분에 +10 각 1회. 공격 후 표시 변화 없음 |
| 동일 테스트 설정에서 PC→NPC 및 펫·서먼·컴패니언 공격 | 숨은 명중·피해 0, 동일 고정 난수 결과 변화 없음 |
| 음수 PvP 명중/피해, 키링크 | 기존 기본 피해와 구분, PvP에만 적용, 물리 명중을 MR 감소로 변환 금지 |
| 모든 툴팁 패킷 비교 | 숨은 값 0→비영→0 변경에도 동일 바이트; 공개 기본 옵션·정식 PvP 옵션은 그대로 표시 |
| 중복 ID/잘못된 행/리로드 동시 타격 | 기존 snapshot 안전 보존, 동일 타격의 두 성분 일관, per-hit SQL/new/lock 추가 없음 |
| weapon_damage 및 weapon_damege 없는 검증 DB | 기동/리로드/일반 공격/장착/툴팁/리스 정상, 기존 SQL fallback 및 조회 0건 |
| 도끼/진노/기타 확정 수정 | 무기 일반/축복/강화·실제 무게·착용·손상·표시·전투 모두 일치 |
| 전체 회귀 | Java21 전체 의존성 컴파일, 운영 DB 복제 테스트, 실제 인게임 피해/명중/아이템 표시, 기존 발동/강화/캐시디 저장 유지 |

완료 시 변경 파일, 구/신 테이블 행 수, 스크립트 0값 검사, 실제 전투 로그·툴팁 패킷 검증 결과를 보고한다. 역사적 근거 부족 항목은 별도 미확정으로 남기고 잘못된 수치가 확정되지 않았다면 변경하지 않는다. 이전 문서의 관련 지시보다 본 문서 1·5절이 우선한다.

# RKern — 스탯 리뉴얼 이후 전 능력치 계산·실행·표시 통합 감사 및 수정 명세

- 작성일: 2026-12-04 (KST)
- 대상: **2018-12-31까지의 한국 리니지 1 본서버**. 일본 2016~2018 자료는 교차 검증용이며 2019 리마스터 이후 사양을 소급 적용하지 않는다.
- 감사 기준: [최신 별도 누적 SRC 브랜치](https://github.com/choeyeonggeol16-sketch/1234/tree/rkern/release-20261203-legendary-native-tooltips), HEAD [e7c952474b2a8d1945ba97458a1938032f0d121c](https://github.com/choeyeonggeol16-sketch/1234/commit/e7c952474b2a8d1945ba97458a1938032f0d121c) (2026-12-03 10:59:06 UTC, Add verified cumulative SRC download ZIP). 문서 게시 위치는 main/reports이며 생산 코드는 변경하지 않는다.
- 작업 목표: STR/DEX/INT/CON/WIS/CHA, 레벨/직업, 장비/버프, 물리/마법/자연회복/포션/저장/표시의 정확한 연결을 전수 수정한다. **사용자가 이미 맞춘 힐 마법의 회복량/분포는 절대 변경하지 말 것. 엘릭서 사용 조건·개수·상한·배분·저장·소모 정책도 이번 작업에서 제외하고 기존 동작을 유지한다. 정상의 가호 PvP 고정 DR +8 및 재접속 복원을 추가 수정 대상으로 지정한다.**
- 본 문서는 실제 해당 커밋의 핵심 Java 소스를 정적 조회한 결과와 공개자료 비교를 정리한 구현 명세다. 전체 소스 로컬 빌드, 전 호출부 grep, DB·인게임 테스트, 2017~2018 전 업데이트 이력의 완전성은 아직 검증하지 못했다. 이 문서의 미검증 후보를 그대로 확정값으로 패치하지 말 것.

## 0. 근거 등급 및 앞선 설명의 정정 (필독)

- A: 공식 규칙 또는 동일 커밋 내 명확한 로직/표시/실행 불일치. 구현 시 확정 규칙 적용, 실제 호출 경로 테스트.
- B: 2016 일본 구현 후 실험 및 당시 연구 모델과의 차이. 해당 한국 클라 시기에서 유지되는지 확인 후 수정.
- C: 자료 충돌/미확인/다른 곳에서 적용될 가능성. 독립 재현 후에만 수정.
- KEEP: 이미 구현되어 있거나 근거가 충분하지 않아 변경 금지. 회귀검증 대상.

**중요 정정**: 2016-03-21의 lineagewalker 자료는 AC의 레벨 감소를 모든 직업 6으로 설명하지만, Phil 검증팀의 2016-04-11(4/13 보완) 실측 보고는 군주/기사/다엘/용기사/전사=6, 요정=7, 법사/환술=8을 확인했다. 현재 RKern의 직업별 AC 분모는 후자와 일치한다. **전 직업 6으로 바꾸지 말 것.** 대신 기본 AC +10 누락을 실제 초기 캐릭터·장비 미착용과 DB 복원으로 검증한다. 또한 일본 실측에는 동일 INT에서도 법사와 요정 MB가 다르다는 관찰이 있어 MB의 직업 보정을 일괄 제거하면 안 된다. 2015 Phil 자료 본문은 2016-03-29에 일본 실제 구현이 사전 자료와 상당히 다르다고 명시했다. 클래스 분모, 마법 치명타 기본률, 피틱 분포, 마법 명중의 정확한 수치에 대한 앞선 대화의 단정은 이 문서로 대체한다.

### 원문
- R1: [NC Japan 공식 2016-03-16 스탯 리뉴얼](https://event2.ncsoft.jp/1.0/lineage/1603update/status/) — 순수 25/35/45, 효과, 초기 스탯, 당시 일본 엘릭서 기준, MP 감소 30%, 키링크 크리 1.25.
- R2: [2015-04-01 KR 본서버 공식 공지 번역 보존](https://www.lineagenews.info/article/416677728.html) — 리뉴얼 적용, 50부터 5레벨당 엘릭서, 순수 상한 45.
- R3: [2015-04-03 한국 공식 파워북 자료 번역 보존](https://www.lineagenews.info/article/416718801.html) — 공식 설명 및 순수/장비 스탯, 엘릭서 5개, 단계별 재분배, UI 범위.
- R4: [Phil 2015-07-13 한국 리뉴얼 사전 계산 모델](https://recordgame.blogspot.com/2015/07/blog-post_13.html) — 2016-03-29 실제 구현과 다수 차이 경고 포함. R5보다 우선하지 않는다.
- R5: [Phil 검증팀 2016-04-11 실제 적용 후 검증(4/13 보완)](https://recordgame.blogspot.com/2016/04/2.html) — AC 직업별 분모, 파란 물약, 장비 WIS 최대 MP, MB 클래스 차이, 물리 명중·마법 추가피해 재조사.
- R6: [2016-03-21 캐릭터 리메이크 가이드](https://lineagewalker.blogspot.com/2016/03/character-making.html) — 일반 스탯/순수 보너스, HPR/MPR, MR, ER, 무게, 물약 등. R5와 충돌하는 항목은 R5 실측 우선, 한국 2018 여부 추가 검증.
- R7: [2016-04-16 클래스 보너스 표](https://lineagewalker.blogspot.com/2016/04/class-bonus.html) — ER, 공격·명중·치명타 참고. 글 자체가 물리 명중 표의 불확실성을 경고한다.
- R8: [Phil 스탯·HP/MP 연구 시트 안내](https://recordgame.blogspot.com/2015/07/blog-post_14.html) — 원본 스프레드시트 링크 포함. 이 작업에서 워크북 원본 전체를 다시 다운로드하지 못했다.
- R9: [2019-10-30 KR 리마스터 스탯 확장 파워북 번역 보존](https://www.lineagenews.info/article/471274269.html) — 비교 시점 이후 변경을 구분하기 위한 자료. 50/55 확장과 신규 55 보너스는 이 시기의 자료이며 2018 기준에 혼입 금지.
- R10: [2015-03-05 테스트서버 공지](https://www.inven.co.kr/board/lineage/3761/628?vtype=pc) / [인벤 사전 분석](https://www.inven.co.kr/webzine/news/?news=128285&site=lineage) — 테스트 수치(예: 엘릭서 10개)를 실제 라이브 최대치로 착각 금지.

## 1. 순수/총 스탯 데이터 모델 (A)

권위 있는 영구 값은 GetStatStr/Dex/Int/Con/Wis/Cha(), 생성 배분값은 GetOriginalStat*(), 총 스탯은 GetTotalStat*()이다. 임시 장비·버프·패시브 스탯은 GetAddedStat*() 등 실제 기존 소유 경로를 따른다. 초기 스탯 보너스를 되살리지 않는다. 계산 구조를 일반 총스탯 + 순수 경계 + 직업/레벨 + 장비/스킬의 독립 항목으로 정규화한다.

순수 경계의 누적 기대값 (R1~R3, 2015~2016 기준):

| 순수 스탯 | 24 이하 | 25~34 | 35~44 | 45 |
|---|---:|---:|---:|---:|
| STR 근거리 추가 피해/명중 각각 | 0 | 1 | 2 | 5 |
| DEX 원거리 추가 피해/명중 각각 | 0 | 1 | 2 | 5 |
| INT 마법 추가 피해/명중 각각 | 0 | 1 | 2 | 5 |
| STR/DEX/INT 각각의 치명타 추가 %p | 0 | 0 | 0 | 1 |
| CON HP 회복 추가 | 0 | 1 | 2 | 5 |
| CON 물약 HP 회복 추가 %p | 0 | 0 | 1 | 3 |
| CON 최대 HP 추가 | 0 | 50 | 150 | 300 |
| WIS MP 회복/파란 물약 추가 각각 | 0 | 1 | 2 | 5 |
| WIS 최대 MP 추가 | 0 | 50 | 150 | 300 |

장비로 총 STR 45를 맞췄다고 순수 STR 45 치명타나 추가 피해 +5를 얻어서는 안 된다. 그러나 총 스탯에 의한 정상 선형 효과는 유지한다. 순수 24+장비1과 순수25+장비0의 동일 총스탯 비교; 34/35,44/45 동일 테스트. 영구 스탯이 높은 상태에서 디버프로 총 스탯이 내려가도 순수 경계 보너스를 잘못 잃지 않게 검증한다.

## 2. 수정·검증 항목 전체

| ID | 항목 | 판정 | 최신 코드에서 확인한 내용 / 수정 지시 |
|---|---|---|---|
| S01 | STR 근거리 대미지 | A | CPCParamDB 통합표에 순수 구간 점프, L1Character.GetStatPAttack가 총 STR로 통째 조회. 순수/총 분리. |
| S02 | STR 근거리 명중 | A | L1AttackHelper가 총 STR 통합표. 경계 보너스 분리; 기존 명중 곡선 유지. |
| S03 | STR 근거리 치명타 | A/B | stepCrit(total)에서 45 보너스와 75 추가 구간 혼재. 순수45 1%p 분리, 75는 당시 근거 확인. |
| S04 | DEX 원거리 대미지 | A | S01과 동일. |
| S05 | DEX 원거리 명중 | A | S02와 동일. |
| S06 | DEX 원거리 치명타 | A/B | S03과 동일. |
| S07 | INT 마법 추가 피해 | A | UI는 INT 테이블 사용, L1PcInstance.getBaseMagicDmg는 직업/레벨만 반환. INT 기여 연결 누락. 적용 위치는 검증. |
| S08 | INT 마법 명중 | A | UI는 INT 계산, getTotalMagicHitup은 직업/레벨+추가 MH만 사용. INT 기여 연결 누락. |
| S09 | INT 마법 치명타 | A/B | magicCrit(total)의 45 구간이 순수+일반 상승을 합쳐 적용. 기본 확률/클래스 적용은 실험 후 조정. |
| S10 | MB/SP/ML | B/C | MB 직업 보정 실측 존재. 법사/환술 +1, 하한 및 21 상한, ML 직업 분모/상한을 확인. 힐 불변. |
| S11 | MP 소모 감소 | A/B | SkillConsumeService가 순수 INT 사용, UI는 총 INT 사용. 총 INT 기준 30% 상한, 실제 비용/적용 대상 확인. |
| S12 | AC | B | 기본 +10 누락 후보, 직업별 6/7/8은 일본 실제 검증과 일치(유지). |
| S13 | ER | B | DEX/2 테이블 및 효과 ER/AC 보너스만 합산; 직업 레벨 ER 누락. |
| S14 | DG/ER AC 추가분 | C | AC -100부터 +1, 이후 -10마다 +1을 두 스탯에 적용. 도입 시기와 중복 감산 여부 확인. |
| S15 | MR | KEEP | 직업 기본 + WIS11부터 4씩 + Lv/2 저장 경로 있음. 재계산·상한 검증만. |
| S16 | HP 자연 회복량 | A/B | 구형 CON 난수에 리뉴얼 HPR 테이블 가산, 순수 CON만 조회. 공식/실측으로 단일 산출 경로 확정. |
| S17 | MP 자연 회복량 | KEEP/A | 실제 MPR 식은 2015 연구 모델 일치. UI 경로 혼용을 정리하고 실제 2018 시기 레벨항 검증. |
| S18 | 파란 물약 | B | +1/+2 고정, WIS와 순수 경계 미반영. 일반 파란 물약 실측식 연결; 변형 물약 별도 확인. |
| S19 | HP 물약 회복률 | A/C | CON 테이블과 실제 GetPotionRecRate 저장값 분리. 순수 경계 및 일반 CON 효과/장비율 연결 검증. |
| S20 | 최대 HP 순수 보너스 | A | getMaxHp 및 reset projection이 총 CON 판정. |
| S21 | 최대 MP 순수 보너스 | A | getMaxMp 및 reset projection이 총 WIS 판정, NPC에도 PC 순수 보너스 적용 위험. |
| S22 | 장비·버프 CON/WIS 최대 HP·MP | A/B | 방어구 장착 시 계산·기록되나 순수 스탯 변경 때 재평가 필요, 툴팁 미장착 계산 인자 다름. 무기/버프 등 전체 소스 추적. |
| S23 | 레벨업 HP/MP 증가 | KEEP/B | 기존 HP/MP 범위 함수 통합 및 영구 스탯 참조 확인. 초기 성장 모델·실측 회귀만. |
| S24 | 레벨다운/재레벨업 | KEEP | HpMpGrowthHistory로 known 성장값 복구, legacy baseline 보존. 재추첨 방식으로 롤백 금지. |
| S25 | 최대 소지 무게 | KEEP/C | 일본 연구식 일치. R1 설명의 STR60/CON40과 연구식 충돌. 무게 240% 정책은 별도 보류. |
| S26 | 무게 초과 회복 | KEEP | 순수 CON/WIS45 독립 반감 이미 구현. 반올림·실제 무게 경계 회귀. |
| S27 | HP/MP 회복 주기 | C | 666ms heartbeat 기반, 상태 변경 도중 카운트 갱신 검증. 당시 타이밍 실측 전 변경 금지. |
| S28 | 직업별 레벨 보너스 | B/C | 2015 모델과 2016 실험 차이 다수. 실제 실험 확인 없는 분모 일괄 교체 금지. |
| S29 | 생성 직업 기본 스탯 | A/B | CheckInitStat 군주 WIS11 vs 공식 JP9; 생성 요청 자체에서 직업별 최소 검사 확인. |
| S30 | 영구 스탯 상한 | A/B | 레벨90 이상 50 허용 vs 2015~2016 상한45 및 2019 확장 시점. 투자/receipt/reset 모두 통일. |
| S31 | 엘릭서 | EXCLUDED | 사용자 지시: 기존 사용 레벨·개수·개별 상한·초기화 배분·아이템 소모/저장 정책 변경 금지. |
| S32 | CHA/펫/서먼 | C | 기본 CHA와 소환 조종 반지, 소환 가능 수, 숨은 직업 보너스, 인벤/패킷 추적. 2018 수치 확인 후 수정. |
| S33 | 마법 회피(ME) | C | 확률마법 회피 경로 존재(L1Magic 194~199). 획득/표시/적용 순서 검증, 일반 MR과 구분. |
| S34 | 캐릭터 정보창/리셋 미리보기 | A | SC_CHAR_STAT 중복 계산(동일 스탯 여러 모드), 순수/총 인자·레벨 성분 불일치. 실제 계산 공유하되 UI가 원래 제외하는 성분 구분. |
| S35 | 저장·동시성·NPC/PC 분리 | A/C | 변경 시 초기화/장비/버프/엘릭서/클래스 체인지/로그아웃/레벨다운 일관성 보장. |
| S36 | 힐량 | EXCLUDED | 사용자 지정 기존 힐 공식 유지. MB/SP/INT/공통 getter 변경 간접 영향까지 0차이 확인. |
| S37 | 정상의 가호 | A | 아이템은 TOP_RANKER(40005) 타이머만 등록, 실제 modifier는 정상의가호(80004) 일반 DR +8, 복원도 ID 불일치. PvP 고정 DR +8의 실제 적용과 남은 시간 재접속 복원을 수정. |
| S38 | 보스 몬스터 리콜 | A/B | ReCall의 고정 +X/+Y 좌표 선택, 최초 텔 착지의 지형 검증 누락. 보스 전방의 안전한 타일로 이동, 점유·예약 충돌·실패 시 캐릭터 끼임 방지. |
| S39 | 직업별 기본 PvP DR | A | 2018-10 클래스 케어: Lv60 기본 +1 누락. 기존 직업별 증가 분모 2/3/4는 유지. |
| S40 | 리듀스 웨이트 | A | 2016-02-17 본서버 +480인데 REDUCE_WEIGHT는 +180 등록. 기본 MP50 및 복원·해제 경로 검증. |
| S41 | 언데드 주야간/축복 피해 | B | 일본 NC 공식 재질 1~20 주야 동일, 야간 받는 피해 약 12.5% 감소. RKern 재질 야간 1~10, 별도 피해 감쇠 미확인. 축복 난수 KR/JP 차이 및 대상 판정 독립 검증. |
| S42 | 몬스터 자체 AC 랜덤 리덕션 | B | 대만 2016 서버 구현의 (10-AC)/7 랜덤 DR + 기존 DB 고정 DR. PC→몬스터 물리 피해 경로에 이관 검증. NC 공식으로 단정하지 않으며 PvP/플레이어 방어 제외. |

## 3. 실제 소스 및 재현 벡터 — 공격/치명타 (S01~S09)

- [utils/CPCParamDB.java L12-L112](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L12-L112), [utils/CPCParamDB.java L142-L214](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L142-L214): STR/DEX/INT 단일 테이블, 치명타 분기.
- [model/L1Character.java L647-L670](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L647-L670), [model/character/combat/attack/L1AttackHelper.java L101-L111](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/attack/L1AttackHelper.java#L101-L111), [model/character/combat/attack/L1SkillProcHelper.java L231-L240](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/attack/L1SkillProcHelper.java#L231-L240), [model/character/action/CAttackAction.java L1708-L1759](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1708-L1759): 실제 전투 기여 경로.
- R1/R4/R6의 일반 후보: 근거리 피해 floor(STR/2)-2, 근거리 명중 floor(STR*2/3), 원거리 피해 floor(DEX/3), 원거리 명중 DEX-10, 마법 피해 max(0,floor(INT/5)-2). 저스탯 하한과 2018 실제 변경 여부는 별도 확인. 일반 치명타는 STR/DEX40부터 10당 1%p, INT35부터 5당 1%p인 당시 참고 모델에 순수 45 +1%p 별도 합산. 각 계산 원점과 고스탯 75/80 경계는 원문/실측으로 확정. 기존 테이블을 무작정 전체 삭제하지 말고 총스탯 일반 기여와 순수 기여를 재분해한다.
- 현재 테이블 사례: 총 STR45이면 피해 25, 명중 35. 순수45라면 초기 모델과 맞지만 순수44+장비1이라면 순수 구간 가산이 3만큼 과다. 총 DEX45 피해20/명중40 역시 같은 유형. total INT45 마법 피해12도 순수45 전제 수치. 두 캐릭터 순수44/45·동일 총45 비교에서 피해/명중 +3, 치명타 +1%p 차이를 보여야 한다.
- [model/L1Character.java L289-L309](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L289-L309): getTotalMagicHitup() = classLevel + getBaseMagicHitUp(), 후자는 추가 필드와 pumped 값. INT MH 테이블 호출 없음. [model/Instance/L1PcInstance.java L3365-L3369](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3365-L3369): getBaseMagicDmg() = getBaseMagicDmgByLevelClass() 뿐. [model/L1Magic.java L2288-L2298](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Magic.java#L2288-L2298)·[model/L1Magic.java L2342-L2347](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Magic.java#L2342-L2347) 및 [model/character/action/CAttackAction.java L1580-L1595](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1580-L1595) 에서 실제 마법/키링크 피해에 연결. UI에서는 해당 INT 값이 존재한다. 무기·버프의 MD/MH와 INT 기여를 정확히 한 번만 더한다. 일반 공격마법, 확률마법, 키링크, 무기 발동 마법의 공통 계산 성분과 독립 효과를 검사한다. MH가 모든 마법의 MR을 동일하게 차감한다는 확정 근거는 없다. 기존 실험식(SpellDamageFormula, keylinkMrMultiplier)을 검증 없이 교체하지 않는다.
- 마법명중 분기 [utils/CPCParamDB.java L270-L277](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L270-L277): INT21=1,24=2,25=3,35=7,45=12,50=13. R4/R6의 MH 기준점/절삭식도 다르므로 수치표를 원문 실측으로 다시 확정. 앞서 제시한 NC 확정 MH 표는 철회한다. [model/L1Magic.java L1476-L1490](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Magic.java#L1476-L1490)의 법사/특정 요정만 MH 적용 분기도 2018 스킬별 실험 확인. 기존 특수 내성/적중을 중복 적용하지 말 것.
- 물리 크리 최대 무기 난수, 스펠 1.5배·키링크 1.25배는 R1과 현 코드의 방향이 일치. 무기 고유 발동/이도류/크로우, 방어구 발동, 별도 passive, 인형, 전설 장비를 삭제하거나 한데 섞지 않는다. 실제 proc 확률·이펙트·피해의 기존 정상 규칙 회귀.
- R5는 2016 일본 마법 기본 크리 0%를 보고하나 기존 사용자가 조정한 마법 기본 치명타 10%는 보류 사항. 스킬별 기본률/별도 +1/설정값을 먼저 도식화하고 2018 검증 없이 전역 수정하지 않는다.
- 80개 테이블은 총스탯 80을 넘어가면 80 값 고정, 45개 테이블은 45 초과 고정. total clamp는 127까지 허용. 2018 실제 상한 확인 후 일반 능력치의 고스탯 증가 규칙을 구현하고 45까지인 순수 보너스 상한과 혼동하지 않는다. NPC 공통 GetStatPAttack 경로를 PC 전용 순수/레벨 보너스로 오염시키지 말 것.

## 4. AC/ER/MR/DG — S12~S15

- [model/Instance/L1PcInstance.java L4570-L4604](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L4570-L4604): calculateBaseAc = CPCParamDB.물리방어력(totalDex) - Lv/div. CPCParamDB DEX 테이블은 DEX12=-4, DEX45=-15. R5 일본 실험 모델은 AC=10-floor(DEX/3)-floor(Lv/div); div는 [6,6,7,8,6,6,8,6] (RKern과 같음). 예를 들어 Lv80 DEX12 기사: 현재 -17 vs 모델 -7; 요정 -15 vs -5; 법사 -14 vs -4. 장비·버프·DB 초기 AC가 +10을 이미 보상하는지 신규/복원 케이스로 확인 후 **한 번만 +10 적용**. 기존 NPC 템플릿 AC·장비 AC·스킬 AC·CGeoData와 무관. projectEffectiveAc와 receipt 저장 동일.
- [model/L1Character.java L692-L717](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L692-L717): 현재 ER = DEX테이블 + 효과 + AC 가산, gale/3. R6/R7에서 직업별 Lv divisor [6,4,6,10,4,5,9,4]. Lv80 예상 누락 [13,20,13,8,20,16,8,20]. 예: 기사 DEX12, AC>-100, 장비 없음은 현재6 vs 모델26. 별도 클래스 항목을 PC 한정 추가, DEX 저수치 하한·Gale 적용·회피률 입력까지 검증. AC -100부터 getPDefendEvasion 가산이 들어가는 시점 및 2018 적용은 확인 후 유지/조정. 기존 HitEvasionModel은 명중 실측에 기반한 별도 모델이므로 단순 ER=확률 1%로 교체 금지.
- [model/L1Character.java L2587-L2605](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2587-L2605) 및 [model/character/combat/attack/HitEvasionModel.java L114-L138](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/attack/HitEvasionModel.java#L114-L138): AC 유효값, AC/DG/ER 입력. NPC 전용 AC 기반 랜덤 DR은 R6/R7에서 PvP 제외 조건, 정확한 직업 분모/전사 값 미확정. 현재 DamageReductionHelper/CAttackAction 호출을 추가 추적; 기존 PVP DR과 중복 금지.
- MR: [utils/CPCParamDB.java L39-L56](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L39-L56) + RefreshBaseMDefend() + [model/L1Character.java L2353-L2363](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2353-L2363) 존재. R5/R6의 클래스 기본 [10,0,25,15,10,18,20,0], WIS11부터 +4, Lv/2와 일치. resetBaseMr() 저장 누락이라는 앞선 지적은 철회한다. WIS9/10/11, 장비, 버프, 디버프, 레벨 변화 재검증.

## 5. CON/WIS 자연회복·물약·무게 — S16~S19/S25~S27

- [model/character/scheduler/CRegenController.java L219-L310](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L219-L310), [utils/CPCParamDB.java L228-L262](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L228-L262), [utils/CPCParamDB.java L388-L401](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L388-L401) 참조.
- HP: 순수 CON 테이블(구간 내 일반·순수 혼합)을 고정 basebonus에 더하고 totalCon 기반 구형 1~maxBonus (CON-12, 25 초과 14)를 한 번 더 더함. 무보정 Lv12+, CON20은 11~18, CON25 14~26, CON35 20~33, CON45 28~41. R6 후보 최대치 CON/2 + 순수경계, R4 사전 모델에는 Lv/20 항도 있다. **R4/R6 간 차이 및 2016 실측 미확인으로 정확한 난수 범위·레벨항은 보류하고 단일 실제 회복 모델부터 독립 확정.** 장비 HPR, 버프, 장소, 식량, 수중 피해, 인형의 개별 회복, 최대 HP clamp 유지. 사용자가 보류했던 피틱 수치도 보고서에서 재현 후 확정 대상으로 두며 임의 변경 금지.
- MP: 현재 max(1,floor(totalWIS/5)+floor(Lv/40)+pureWisRegenBonus(pureWis))는 R4 모델과 일치. Lv80 WIS20=6. R6는 WIS/5, R5는 UI에 Lv 의존분 제외라는 설명. UI가 stat-only 4를 표시하는 것 자체는 오류가 아닐 수 있다. 다만 SC_CHAR_STAT의 WIS 경로 중 엠회복틱(wis)와 naturalMpRegen(0,wis,pureWis)가 혼재, 동일 의미의 packet mode를 통일한다. 피틱/엠틱에서 기존 맞는 항목을 이중 가산하지 말 것.
- 파란 물약: R5 검증식 max(1,floor((totalWis-8)/2))+pureWisBonus. 순수=총 WIS20/25/35/45 각각 6/9/15/23. 실제 일반 BLUE +2, BLUE2 +1 고정. ManaPotionEffects 60~98에서 변형별 상태를 확인. 일반 물약 스탯 효과 적용, BLUE2는 아이템 고유 규칙 확인. 총 WIS45/순수44=20 vs 순수45=23. 기존 버프·장비·스킬은 별도.
- HP 물약: [model/item/function/L1HealingPotion.java L196-L211](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/function/L1HealingPotion.java#L196-L211)과 [model/L1Character.java L2461-L2467](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2461-L2467). GetPotionRecRate는 m_nPotionRecoveryRate만 반환. R6 후보 일반 max(0,floor((totalCON-10)/10)) + 순수35/45 +1/+2(누적 +3). 현재 물약회복증가 함수는 20/30/35/40/45에서 +1/+1/+1/+1/+2, 45이상 정지. total CON50/순수45=7%,60/45=8% 후보. 실제 AddPotionRecRate 및 아이템 옵션 적용을 전체 grep한 뒤 누락이면 일반+순수 보너스를 단 한 번 추가, 기존 회복량/율 및 데스페라도/폴루트워터/게일/데스포션 순서 유지. XML min/max 난수 하한 제외(chance>0이면 min+1..max)도 별도로 당시 의도 확인. **힐 마법 회복량과 포션은 구분.**
- 무게: CPCParamDB의 1000+floor((totalSTR+totalCON)/2)*100은 R4/R6 연구 모델과 일치. R1 설명 중 60/40 표기 충돌. 실제 사례를 확인 전 보존. [model/inventory/CUserInventory.java L304-L322](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L304-L322)의 240% 소지 허용과 50% 회복 제한은 서로 다른 정책. 사용자 보류 240% 변경 금지. CRegenController 432~442의 무게 예외 및 pure CON/WIS45 각각 반감 유지, 홀수 절삭 확인.
- 회복 주기: [model/character/scheduler/CRegenController.java L28-L43](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L28-L43)에서 HP 3.330/5.994/11.988s, MP 15.984/31.968/63.936s(대기/이동/공격) 설정; 다음 틱 간격은 현재 틱 만료 시 상태를 샘플링(179~217). 첫 틱/이동→정지/전투 종료/피격만 한 경우/오너 지연/로그아웃·재접속을 실제 타이밍 테스트. 당시 본서버 주기 확인 전 임의 새 스레드·타이머 금지.

## 6. 최대 HP/MP, 장비 효과, 성장 및 원자적 저장 — S20~S24

- [model/L1Character.java L1388-L1404](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L1388-L1404) 및 [model/L1Character.java L1463-L1469](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L1463-L1469): max HP/MP의 pureHpMpBonus가 총스탯 인자 사용. projection도 stage 순수 + added stat를 인자로 사용. CON40+장비5는 순수 35 구간(+150)이어야 하지만 현재 +300. WIS 동일. NPC MP에도 이 PC 순수 보너스가 무조건 합산되는 경로가 존재한다. NPC/펫/서먼/컴패니언 템플릿 max를 보존하고 PC 영구 보너스만 분리한다.
- [model/L1Character.java L1758-L1819](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L1758-L1819) 및 [model/L1Character.java L1854-L1868](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L1854-L1868): current vital clamp와 알림이 총스탯 경계 기반. 순수 경계 변화, 별도 장비 파생 보너스, 감소 clamp, PARTY/SC_OwnCharStatus까지 함께 수정.
- [model/inventory/CUserEquipment.java L988-L1010](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L988-L1010), [model/inventory/CUserEquipment.java L1074-L1096](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L1074-L1096): 현재 armorVital(pureStat, itemBonus)=floor(pure/2)*bonus, 양수만 기록/적용. 장착되지 않은 tooltip은 pure+itemBonus를 넣어 계산한다. 순수 CON20 + 방어구 CON2이면 실제 장착시 +20, 미장착 예상 +22. 순수 변경/스탯 초기화 시 과거 적용 스냅샷을 재평가해야 하는지 확인. R5 실측 WIS 임시 증가 1당 순수WIS/2; R6 CON 대응. 모든 장비·버프/룬/세트/마법인형/스킬 임시 스탯을 추적하고 중복 max 보너스를 제거하는 통합 파생 계산을 기존 소유 구조 안에서 설계. 방어구 경로를 무조건 누락이라고 보고 중복 더하면 안 된다. 직접 HP/MP 옵션은 별도. 동일 최종 순수/임시 스탯이면 장착 순서/재접속과 무관한 최대치.
- [utils/CPCParamDB.java L328-L395](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L328-L395): 실제 increaseHp=PureHp+0/1, CON12 클래스 범위 [12~13,17~18,10~11,7~8,11~12,13~14,9~10,17~18]로 R7 일치. MP 실제 증가량은 Min/MaxincreaseMp의 동일 범위 사용. MP 클래스 계수는 [1,2/3,3/2,2,3/2,7/10,17/10,2/3], WIS를 먼저 5 또는 3으로 절삭, 고정값 [1,0,1,2,1,1,1,0]. Phil 2015 모델과 일치. 초기 HP/MP의 현재 배열은 구형 생성 baseline임이 주석에 명시되어 있고 R7 일본 초기값과 차이가 크므로 2018 KR 신규 생성 실측 후 결정. 기존 캐릭터 데이터 자동 재산출 금지.
- [model/Instance/L1PcInstance.java L4069-L4090](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L4069-L4090): 성장 이력의 known 레벨을 빼고 재획득, legacy 기준 이전 이력은 보존. [model/network/core/cs/packet/CS_ReturnStatus.java L348-L356](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_ReturnStatus.java#L348-L356): 스탯 초기화에서도 성장 함수와 기록 사용. 기존 저장/receipt 구조 유지. 이전 2026-11-12 보고서의 성장식 이중 불일치, 레벨다운 재추첨, 무게 예외 누락은 최신 SRC에서 해결된 항목으로 구분. 단 순수 최대치 보너스 오류는 여전히 남음.
- 캐릭터 수치 정정 시 기존 저장된 base HP/MP와 growth ledger, equip/skill added HP/MP, 순수 보너스 소유권 명확화. 운영 DB에서 일괄 HP/MP·순수 스탯/엘릭서 강제 삭감 금지. 기존 데이터는 별도 이관 검토.

## 7. 직업·생성·성장 제한·CHA — S28~S33

- [utils/CPCParamDB.java L475-L523](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L475-L523) 및 [utils/CPCParamDB.java L568-L586](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L568-L586): 현재 레벨 보너스. R7 표에서 법사 근거리 명중 Lv/6, 원거리 Lv/8, 원거리 피해 Lv/40 등과 차이가 보이지만 R5 실험에서 물리 명중·근거리/마법 피해 계수가 사전 값과 다름. 예를 들어 기사/다엘/전사 근거리 피해 분모15 관찰 vs 코드10; 법사 마법 피해 분모15 vs 코드10; 환술 마법 피해 분모30 vs 코드25; 일부 범위만 실측. R7에서는 법사·환술 원거리 크리 없음으로 기록, RKern은 50 이후 /50; 기사·전사 마법 크리 없음 표기 vs /100(통상 레벨에서 0), 용기사 마법 크리 없음 vs /70. 8개 클래스 각각 Lv50/51,60,70,80,85,90,99,100으로 차이표를 생성하고 실측/한국 2018 근거가 있는 항목만 반영. 직업·레벨 공통 스탯 캐시 CPCParamDB flat table 유지.
- MB: CPCParamDB 289~300은 법사/환술 보정과 상한 적용. R5 동일 INT 직업차 실측 존재; 기본 보정 제거 금지. INT 8~90 경계/직업, ML과 MB 분리 및 SP 산식, 장비 SP/INT 분리. 힐 공식 및 힐이 사용하는 입력값의 이전 출력 유지. MP 감소율은 [model/character/skill/core/SkillConsumeService.java L48-L86](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/core/SkillConsumeService.java#L48-L86)에서 순수 INT 사용. R1/R4의 최대30% 및 일반 총 INT 모델, UI 총 INT와 불일치. INT 순수40+장비5일 때 현재 26%, 후보 30%; 기본 MP100 기준 74 vs 70. 각 마법/기술 카테고리 적용 여부, 1 MP 최소, 절삭, 장비 반감, 패시브 예외, 체크/소비 동일성 검증. R4의 스킬 제외 범위는 2018 근거 필요.
- [utils/CheckInitStat.java L29-L105](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CheckInitStat.java#L29-L105): 군주 WIS 최소 11 vs R1 JP 9. 생성/초기화/클래스 전환에서 공식 초기 스탯 및 추가 포인트 통일. [model/network/core/cs/packet/CS_CreateChar.java L87-L118](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_CreateChar.java#L87-L118)는 각 값 3 이상 20 이하 및 합계75만 보이는 경로. 클래스별 최소치가 요청 검증 이전에 보장되는지 확인(현재 보이는 직접 호출에서는 검증 없음). [model/network/core/cs/packet/CS_ReturnStatus.java L90-L110](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_ReturnStatus.java#L90-L110)도 함께 확인. packet byte wrap, 합계, class type, GM 예외, 기존 캐릭터 유지. 검증 실패 캐릭터가 로그인에서만 막히는 일이 없도록 생성 시 검증.
- [model/Instance/L1PcInstance.java L5582-L5585](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L5582-L5585), [storage/mysql/CharacterStatReceipt.java L62-L72](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/storage/mysql/CharacterStatReceipt.java#L62-L72), [model/network/core/cs/packet/CS_ReturnStatus.java L344-L346](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_ReturnStatus.java#L344-L346): 레벨90 이상 순수50 허용, reset은 highLevel까지 반영. R1/R2 순수45; R9는 2019 확장 자료. 2018 KR에 동일 예외가 있었는지 추가 확인 후 일반 레벨업 투자·DB guard·reset·UI의 상한 일치를 검증. 단 엘릭서 전용 상한·배분·사용 제한을 바꾸지 말고, 상한 변경이 엘릭서 정책에 간접 영향을 주는 경우 해당 변경을 보류한다. 기존 운영 45 초과 기록은 별도 보존/이관 정책, 일괄 컷 금지.
- **S31 제외(사용자 지시)**: 엘릭서의 사용 가능 레벨, 최대 복용 수, 스탯 상한, 초기화 배분 순서, 영속화 및 아이템 소모를 변경하지 않는다. 기존 엘릭서 소비·receipt 동작은 수정 대상이 아니라 회귀 보존 대상이다.
- CHA: R1은 리뉴얼 시 기본 효과 변경 없음; R7 숨은 직업 보너스 및 펫 슬롯 연구표는 참조용. 실제 2018 소환조종반지 CHA+30, 직업 CHA, 일반 펫·레어 펫·서먼·컴패니언 별 조건 및 보유 장비/스탯 효과를 조사. 사용자가 앞서 지적한 반지 옵션 이상은 2018 아이템 원문과 DB/스크립트에서 별도 확인해야 한다. 무조건 CHA30 제거/추가 금지. ME: [model/L1Magic.java L194-L199](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Magic.java#L194-L199) 확률마법 회피 getter가 실제 적용됨. 획득/표시/스킬별 적용 대상 추가 추적.

## 7A. S37 — 정상의 가호: PvP 고정 대미지 리덕션 +8 / 리스 후 남은 효과 복원

**사용자 지정 요구(2026-12-04)**: 정상의 가호 사용 중 PvP 대미지 리덕션 +8을 실제로 적용하며, 리스(캐릭터 선택창 복귀 및 재입장)·로그아웃/재접속 후에도 유효한 남은 시간 동안 동일한 +8이 복원되어야 한다. 일반 대미지 리덕션 +8, PvP 마법 피해 감소 8%, 아이콘만 표시되는 버프로 대체하지 말 것. 현재 코드의 600초 효과 및 1시간 재사용 대기, 기존 랭킹 제한/아이템 소비 차이는 보존한다.

### 최신 커밋에서 확인한 직접 원인

| 경로 | 현행 동작 | 문제 |
|---|---|---|
| [model/item/function/ItemActionDispatcher.java L260-L261](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/function/ItemActionDispatcher.java#L260-L261) | 아이템 5558 / 55558을 정상의가호 / 정상의가호2에 dispatch | 두 경로 모두 확인 필요 |
| [model/item/function/TopRankerBlessingItems.java L20-L40](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/function/TopRankerBlessingItems.java#L20-L40) / [model/item/function/TopRankerBlessingItems.java L43-L82](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/item/function/TopRankerBlessingItems.java#L43-L82) | TOP_RANKER만 600000ms setSkillEffect; 55558은 durable consume 이후 등록 | timer 등록만 하고 managed modifier를 명시적으로 시작하지 않음 |
| [model/character/skill/L1SkillId.java L156-L157](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/L1SkillId.java#L156-L157) | TOP_RANKER=40005, 정상의가호=80004 | 동일 아이템 효과의 타이머와 능력치 ID 분리 |
| [model/character/skill/CSkillInfo.java L214-L221](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillInfo.java#L214-L221) | 80004에 fixed(ARMOR_REDUCTION, 8) 등록 | 잘못된 능력치 종류: 일반 armor DR이며 PvP DR 아님 |
| [model/character/skill/CSkillEffectActivation.java L2268-L2272](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillEffectActivation.java#L2268-L2272) | startNormalBlessing에서 modifier 적용 후 timer 시작 | 아이템 사용부는 이 start 경로를 직접 호출하지 않음 |
| [datatables/CharBuffTable.java L85-L96](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/datatables/CharBuffTable.java#L85-L96) / [datatables/CharBuffTable.java L114-L115](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/datatables/CharBuffTable.java#L114-L115) | 저장 whitelist에 TOP_RANKER 포함 | 80004는 해당 whitelist에 없음 |
| [model/character/login/skill/BuffRestoreRegistryInit.java L439-L445](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/login/skill/BuffRestoreRegistryInit.java#L439-L445) | 80004만 BUFFICON 12536 전송 등록 | 실제 modifier 복원 없음, 저장되는 40005 전용 복원 미등록 |
| [model/network/core/cs/packet/CS_EnterWorld.java L1166-L1168](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/network/core/cs/packet/CS_EnterWorld.java#L1166-L1168) | registry.restore 후 남은 시간 setSkillEffect | restore callback에서 능력치도 재적용되어야 함 |
| [model/character/skill/CSkillEffectPumpEnd.java L141-L148](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillEffectPumpEnd.java#L141-L148) | 80004만 offPlayerModifier 등록 | 40005/80004 만료 소유권 일치 필요 |

위 ID·능력치 타입·로그인 등록 불일치는 소스에서 직접 확인했다. 40005가 기본 복원 handler의 L1SkillUse.cast에서 어느 DB template/분기로 처리되는지는 전체 런타임 및 최신 DB를 추가 확인해야 한다. 두 ID가 다른 독립 효과로 사용되는 곳이 있는지 전체 grep 후, 같은 의미가 확인되면 기존 저장 ID 40005를 권위 ID로 채택하는 것을 우선한다. 80004 legacy row/클라 alias가 있다면 호환 복원 후 하나의 modifier로 정규화; 두 효과 중복 적용 금지. ID 변경 자체가 필요한 경우 기존 character_buff 저장값과 client icon 호환 검증을 먼저 수행한다.

### 구현 명세

1. 실제 스킬 효과는 기존 CSkillInfo/SkillEffectContainer의 managed modifier를 사용한다. [model/character/skill/CSkillEffect.java L114-L122](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillEffect.java#L114-L122)에서 PVP_REDUCTION의 pump는 captured의 상위 32비트를 읽으므로 정의는 `fixed(PVP_REDUCTION, 8L << 32)`로 한다. `fixed(ARMOR_REDUCTION, 8)`을 유지하거나 `fixed(PVP_REDUCTION, 8)`으로 잘못 패킹하면 안 된다. 기존 [model/character/skill/CSkillInfo.java L220-L221](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillInfo.java#L220-L221) 격전의 주문서가 같은 패킹을 사용한다.
2. 두 아이템 사용 경로의 timer와 modifier를 동일한 owner skill ID로 등록한다. 5558의 랭킹 자격/재사용 정책, 55558의 durable receipt 커밋 후 소비/활성화/저장 순서를 유지. 거절·차감 실패는 버프 미적용. 기존 CIO owner 실행과 idempotent 적용을 재사용하고 timer만 있는 상태/능력치만 있는 상태 방지. 새 스레드/큐/중복 객체 금지.
3. CharBuffTable의 실제 저장 키와 BuffRestoreRegistry의 복원 키, CSkillEffectPumpEnd의 만료 키를 통일한다. 복원 콜백에서 기존 `applySkillModifierFromOwner(canonicalId, 0)`를 호출해 남은 시간 기준 PvP DR +8을 정확히 한 번 적용한 후 아이콘 12536과 적절한 능력치 표시 갱신. 복원 시 새 아이템 사용 처리나 600초 재시작, 재사용 대기 갱신 금지. 만료/해제/재접속 정리에서 동일 modifier 제거. 저장 40005 또는 80004를 동시에 읽는 legacy 케이스는 유효한 단일 효과로 복원; 만료 값은 기존 시간 정책에 따라 처리하며 영구 버프로 바꾸지 않는다.
4. [model/character/skill/SkillEffectContainer.java L498-L507](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java#L498-L507)에서 PvP DR과 armor DR은 별도 publish lane이다. [model/L1Character.java L2392-L2394](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2392-L2394)의 `GetPvpDamageReduction()`은 정상의 가호 사용 전 N, 사용 중 N+8, 재입장 N+8, 만료 N이어야 한다. `getDamageReductionByArmor()` 및 `getPVPMagicDamageReduction()`는 이 아이템만으로 증가하지 않아야 한다. 능력치 관련 패킷/정보창도 올바른 항목에 반영.
5. 실제 무기 PvP 공격은 [model/character/action/CAttackAction.java L1372-L1383](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1372-L1383)에서 GetPvpDamageReduction을 차감한다. 현재 키링크 조기 반환(1355~1364), L1Magic(직접 getter 참조 없음), L1PcInstance.applyReceivedDamage의 별도 클래스 기본 PvP DR(2596~2599) 때문에 동일 고정 PvP DR이 모든 공격 유형에서 적용되는지 확인이 필요하다. 정상의 가호 +8이 해당 시기 PvP DR의 대상인 모든 공격에 정확히 한 번 작동하도록 실제 경로를 검증하고, 물리·원거리·키링크·공격마법의 적용 범위를 확인한다. 전역 PvP DR 정책을 임의로 바꾸거나 기존 차감과 중복시키지 말 것. PvE·자해·비대상 환경 피해에는 적용 금지. 피해 0 미만 방지 및 일반 방어구 DR·격전의 주문서·클래스 DR·할파스 등 기존 효과 보존.

### 필수 실제 검증 (S37 완료 조건)

| 시나리오 | 기대 결과 |
|---|---|
| 5558 정상 사용 / 55558 정상 소비 커밋 | PvP DR +8, 일반 DR 변화 0, 600초 유효 |
| 무자격·쿨타임·실패 receipt | 기존 조건대로 거절; 추가 DR/소모 변화 없음 |
| 600초 중 120초 경과 후 리스 및 재입장 | 기존 남은 시간 정책에 따른 약 480초 복원, PvP DR +8 유지 |
| 종료 후 재접속 / 버프 저장 복원 / 서버 재시작 | 유효한 저장 버프에 한해 +8 재적용; 이미 만료된 효과 복원 금지 |
| 연속 리스·중복 복원·legacy 두 ID | +16/+24 등 중복 없음, 새 지속시간으로 리셋 없음 |
| 만료·강제 해제·로그아웃·재사용 | 해당 효과만 제거, 다른 장비/버프 DR 보존, 재사용 대기 유지 |
| 동일 고정 난수 PvP 근거리/원거리 및 적용 대상 마법 | 리덕션 적용 지점에서 정확히 8 감소, 한 번만 적용; 후속 퍼센트 감쇠/절삭 영향 별도 기록 |
| 같은 조건 NPC 공격 | 정상의 가호로 인한 피해 감소 0 |
| 기존 DR N, 격전의 주문서 +5 동시 사용 | 정상의 가호 추가분만 +8, 제거 후 +5 보존 |

테스트는 modifier 단위뿐 아니라 실제 ItemActionDispatcher -> durable commit -> owner pump -> 실제 PvP 피해 계산 -> character_buff 저장 -> CS_EnterWorld 복원 -> timer expiry 경로로 수행할 것. DB/클라/인게임 테스트 미실시 상태에서 수정 완료 표기 금지. 사용자 요구는 보고서에만 추가하며 생산 소스는 이번 커밋에서 수정하지 않는다.

## 7B. S38 — 보스 몬스터 리콜: 소환 텔레포트 후 캐릭터 끼임

**사용자 실전 제보(2026-12-04)**: 보스가 캐릭터를 자기 앞으로 텔레포트시키는 리콜을 사용하면 캐릭터가 끼어 정상 이동하지 못한다. 리콜의 성공 조건/확률/시전 모션/기존 이펙트 및 게임 규칙은 보존하고 착지 좌표와 완료 경로를 수정한다. 정확한 보스 NPC ID·DB 스킬 ID·맵/좌표·재현 영상은 제공되지 않았으므로 아래 정적 결함과 사용자 실전 증상의 인과관계를 실제 테스트로 확정할 것.

### 확인한 최신 소스

- [model/world/instance/raid/boss/skill/ReCall.java L15-L24](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/world/instance/raid/boss/skill/ReCall.java#L15-L24):

~~~java
pc.TeleportToLocation(
    own.getX() + GameRandom.nextInt(2) + 1,
    own.getY() + GameRandom.nextInt(2) + 1,
    pc.getMapId(), pc.getHeading(), 169, true, false);
~~~

보스 heading을 읽지 않고 (x+1,y+1), (x+1,y+2), (x+2,y+1), (x+2,y+2) 네 칸 중 하나만 선택한다. 어느 방향을 보고 있어도 같은 사분면이며 목적지 벽·닫힌 문·통행 가능한 출구·보스/PC/NPC 점유 및 예약을 사전에 확인하지 않는다. 이 호출이 보스 정면으로 끌어오는 기능이라면 명백한 방향 불일치다. [model/world/instance/raid/boss/skill/TargetedRaidBossSkill.java L22-L45](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/world/instance/raid/boss/skill/TargetedRaidBossSkill.java#L22-L45)은 다수 캐릭터를 순회하므로 여러 리콜이 같은 칸을 요청할 수 있다. [model/world/instance/raid/boss/skill/RaidBossSkill.java L241-L256](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/world/instance/raid/boss/skill/RaidBossSkill.java#L241-L256)에는 사망·거리·마법 성공 판정이 이미 존재하므로 제거하지 말 것.

- [model/character/teleport/CCharacterTeleport.java L54-L69](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/teleport/CCharacterTeleport.java#L54-L69) 및 [model/Instance/L1PcInstance.java L6139-L6155](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L6139-L6155): 최초 destination 검사는 주로 map.isInMap이다. 맵 범위 안이라는 사실은 벽·이동 불가 타일이 아님을 보장하지 않는다.
- [model/character/teleport/CCharacterTeleport.java L119-L155](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/teleport/CCharacterTeleport.java#L119-L155): 최초 좌표는 곧바로 CWorld.tryTeleportVisibleObject 호출. MOVED이면 성공 종료. OCCUPIED일 때만 최대 8칸 ring fallback 및 map.isPassable 검사. 원 좌표가 지형상 불가능하지만 점유되지 않았다면 이 검사 자체를 우회할 수 있다. fallback도 단순 map.isPassable만 확인하므로 닫힌 문·보스 방향·연결된 안전한 출구까지 확인하는지 검증 필요.
- [model/CWorld.java L601-L644](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/CWorld.java#L601-L644) 및 [model/CWorld.java L713-L719](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/CWorld.java#L713-L719): canRelocate는 객체 식별/좌표 범위/맵 세대 등을 확인. tryTeleportVisibleObject는 claim 후 월드 좌표를 옮기고 원래 점유를 반환하나 지형 통행 검사 호출은 없음. 일반 상태에서는 PC/NPC 교차 점유 검증이 있으므로 "기존 점유 시스템이 없다"는 주장은 틀림.
- [model/ai/core/WorldCollisionHash.java L733-L739](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/ai/core/WorldCollisionHash.java#L733-L739) -> [model/character/TileOccupancy/TileOccupancy.java L331-L346](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L331-L346) 및 [model/character/TileOccupancy/TileOccupancy.java L45-L51](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L45-L51): PC/NPC 점유·예약을 확인한 뒤 기존 coordinate gate에서 claim. 이 경로는 지형 검사와 별개다. PSS same-map teleport에서는 [model/CWorld.java L611-L614](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/CWorld.java#L611-L614)의 기존 점유 예외가 있으므로 해당 상태에서 보스 리콜의 겹침/끼임도 별도 재현한다. 전체 PSS 정책 변경 금지.
- [model/map/L1V1Map.java L279-L282](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/map/L1V1Map.java#L279-L282), [model/map/L1V1Map.java L659-L674](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/map/L1V1Map.java#L659-L674), [model/map/L1V1Map.java L934-L963](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/map/L1V1Map.java#L934-L963): 타일의 통행 여부, 벽 플래그, 닫힌 문, 8방향 이동 Geo 검사 API가 이미 존재한다. isPassable(x,y)는 네 방향의 진입 가능성을 OR로 계산하므로 실제 탈출 경로의 안전성까지 보장하는지 구분해야 한다.
- [model/character/teleport/CCharacterTeleport.java L474-L499](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/teleport/CCharacterTeleport.java#L474-L499): 기존 summonPosition/teleportToTargetFront에 heading을 반영하는 기능 존재. 해당 helper를 우선 검토하되 단순 재사용만으로 점유 경쟁과 지형/출구 검사가 해결된다고 단정하지 않는다.
- [model/Instance/L1PcInstance.java L6191-L6267](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L6191-L6267): 기존 280ms(일반 요청) 지연, ACK 재예약, session/epoch 및 finally 해제 존재. 시전 시점에 선택한 타일이 완료 시점에 달라질 수 있으므로 **최종 claim 시 재검증**해야 한다. 성공·실패 경로에서 teleport flag와 client unlock, 월드 좌표·AOI·점유의 일관성을 함께 확인.
- [model/world/instance/raid/boss/skill/PosChange.java L55-L72](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/world/instance/raid/boss/skill/PosChange.java#L55-L72): 보스 주변 랜덤 좌표를 그대로 전달하는 유사한 잠재 결함. 범위/동작이 다른 스킬이므로 독립적으로 재현하고 실제 같은 원인일 경우에만 수정. RaidBossSkillLoader는 tb_mjraid_skills의 className으로 로딩한다. 실제 사용된 보스와 이 ReCall 연결 여부, 일반 보스 mobskill 및 RINDVIOR_PREDICATE_CANCELLATION(7002) 등의 리콜 분기까지 실제 DB/script와 전수 호출부 grep으로 확인. 이번 정적 조회에서 운영 DB의 해당 행은 확보하지 못했다.

### 수정 지시

1. 보스 리콜의 실제 요청을 추적해 정확한 보스 ID/스킬 ID/기존 성공률·범위를 기록. 기존 8방향 보스 heading을 기준으로 앞쪽의 인접한 안전 타일을 우선 탐색한다. 정면이 막혔으면 기존 게임 규칙에 맞는 인접 후보를 탐색하되 벽 건너편, 보스 몸체, 닫힌 문, 이동 불가능한 구역은 제외. 보스 뒤쪽이나 먼 곳으로 임의 보내지 않는다. 후보 범위와 대체 순서는 실제 스킬 사양·재현에 맞게 결정한다.
2. 맵 인스턴스 identity, isInMap, 벽/문/통행 플래그, 실제 8방향 이동 가능성, PC/NPC/펫/서먼/컴패니언 점유·예약을 검증. 물리적으로 막힌 곳을 점유만 비었다는 이유로 허용하지 않는다. 지형상 이동 가능한 후보와 일시적으로 다른 유닛이 점유한 후보를 구분한다. 리콜 후 정상적인 출구가 있는지를 확인하되 정상적인 보스/플레이어의 동적 길막을 없애기 위해 충돌을 무시하지 말 것.
3. 기존 CIO teleport completion/epoch/zone 및 WorldCollisionHash/TileOccupancy의 안전한 claim을 이용한다. 시전 때 안전해도 완료 때 벽/문·점유·예약·맵 상태가 바뀌면 유효한 대체 후보 재선택 또는 이동 실패. 별도 임시 배열·컬렉션/worker/queue를 캐릭터마다 생성하지 않는다. 기존 점유 owner가 다른 플레이어의 점유를 강제 삭제하거나 setPassable(true)로 벽을 열지 않는다.
4. 첫 목적지와 fallback 모두 리콜에 필요한 동등한 지형 검증을 수행. 공용 teleport에는 의도적으로 통행 불가능한 좌표를 사용하는 GM/특수 포탈/부활 등의 계약이 있을 수 있으므로 무조건 전역 규칙을 바꾸지 말고 먼저 리콜 전용 경로 또는 기존 helper의 안전한 재사용을 우선한다. 일반 귀환/이동/유료 텔/관전/부활/PSS/인스턴스/동반자 텔이 회귀하지 않아야 한다. 공통 경로 수정이 필요하면 호출부와 호환성을 별도 검증.
5. 유효 후보가 전부 없으면 원위치 유지 및 teleport 요청 안전 종료. 최초 이동 전 원래 점유를 반환하지 말 것. 이미 보낸 클라이언트 텔 잠금 패킷은 기존 finishTeleport/CancelTeleport 경로로 반드시 해제. stale ACK, 재호출, 보스 이동/사망/삭제, PC 사망/로그아웃/맵 변경, 인스턴스 폐쇄 시 이전 콜백이 새 세션/좌표를 바꾸지 못하게 한다.
6. 성공 시 실제 좌표, 월드 맵·AOI·타일 점유·클라 위치 일치와 일반 이동 입력 직후 이동 가능한지를 확인. 벽 안 착지와 정상 착지 후 teleport flag/클라 잠금이 남는 문제를 구분하여 재현. 기존 스킬의 이펙트, 성공률, 시전 모션, 대상 선택, 재사용 주기 유지.

### 필수 회귀/인게임 테스트

| 테스트 | 합격 조건 |
|---|---|
| 보스 8방향 각각 + 열린 지형 | 리콜 후 보스 전방의 정상 타일에서 즉시 이동/공격 가능 |
| 보스 벽·모서리·닫힌 문·맵 경계·좁은 통로 | 불가능 타일 착지 0건; 유효 후보로 대체 또는 원위치 |
| 10~20명 동시 리콜·NPC/펫/서먼/컴패니언 및 공격 위치 예약 | 일반 점유 정책 내 같은 타일 중복 claim 및 점유 유실 0건 |
| 시전 후 완료 전 후보 점유/문 닫힘/보스 이동 | 마지막 검사에서 안전하게 대체/취소, stale 좌표/예약 누수 없음 |
| 모든 후보 차단, ACK 지연/중복, 리콜 연타 | 실패 후 이동/공격 정상, teleport flag·클라 lock·점유 고착 0건 |
| PSS 활성/비활성·인스턴스 동일 ID 재사용·리스·사망·보스 삭제 | 기존 세션/맵/점유 정책 보존, stale 콜백 이동 없음 |
| 일반 텔·귀환·유료 텔·부활·관전·동반자 | 기존 기능 정상, scope 외 변경 없음 |

실제 운영 보스의 스킬을 사용해 문제 좌표와 점유/Geo flags를 기록하고, 수정 전 재현 및 수정 후 실제 캐릭터가 이동 가능한지 검증한다. 단순히 텔 패킷 전송 성공이나 단위 테스트 통과만으로 해결을 선언하지 않는다. Java 21 통합 컴파일 및 변경 파일만 검수. 이 추가 항목은 보고서 게시이며 생산 소스/DB 변경과 실제 인게임 테스트는 수행하지 않았다.

## 7C. S39~S41 — 직업 PvP DR / 리듀스 웨이트 / 언데드 주야간·축복 무기

2026-12-04 사용자 지정 추가 범위: 앞서 제안한 3, 4, 5번만 반영. 감사 기준은 최신 별도 SRC 브랜치 HEAD e7c952474b2a8d1945ba97458a1938032f0d121c. 이번 변경은 보고서만 수정한다. 언케니 닷지, 미러 이미지, 레지스트 엘리멘트 및 단단한 몬스터 원거리 피해는 이번 추가 수정 항목이 아니다. 엘릭서 및 기존 힐량 제외 조건은 그대로 유지.

### 검증 출처 (실제 재조회)

- C1: [2018 풀 체인지 클래스 케어 인벤 기사](https://m.inven.co.kr/webzine/wznews.php?idx=209550&l=91946&p=4&site=lineage) — 2018년 10월 한국 본서버 클래스 케어. 레벨 60 PvP 고정 DR +1과 직업별 증가 간격.
- C2: [2018년 한국 NC 공식 파워북 내용 일본어 보존본](https://www.lineagenews.info/article/462246211.html) — C1과 동일한 레벨·직업 PvP DR 규칙, 홀리 웨폰의 언데드 추가 피해 +1 표기 변경. 일본어 자료는 한국 공식 내용의 번역 보존본이지 NC 내부 소스코드가 아니다.
- C3: [2016-02-17 한국 본서버 업데이트 공지 보존본](https://www.inven.co.kr/board/lineage/3761/1002?vtype=pc) — 환술사 REDUCE_WEIGHT 소지 무게 +240에서 +480, 기본 MP40에서 MP50으로 변경.
- C4: [2016년 한국 NC 공식 클래스 케어 일본어 보존본](https://www.lineagenews.info/article/434178186.html) — C3의 +480 및 MP50과 일치.
- C5: [일본 NC PowerWiki — 언데드 추가 대미지](https://power.ncsoft.jp/lineage/powerWiki/%E3%82%A2%E3%83%B3%E3%83%87%E3%83%83%E3%83%89%E8%BF%BD%E5%8A%A0%E3%83%80%E3%83%A1%E3%83%BC%E3%82%B8) — 재질 1~20은 주야간 동일, 야간 받는 피해 약 12.5% 감소, 축복의 악마 추가 피해 3~6 및 재질 효과와 별개. 해당 위키의 개별 수치 적용 개시일 및 2018 KR 유지 여부는 미확인.
- C6: [2015-07-06 한국 유저 실험(축복 무기)](https://www.inven.co.kr/board/lineage/348/1551) — 근접 실험에서 재질 1~20, 축복 3~6, 언데드와 악마에 축복 효과 및 재질·축복 중첩 확인.
- C7: [2017 인벤 기사 — 원작 리니지1 축복 무기 효과 설명](https://m.inven.co.kr/webzine/wznews.php?idx=185136&p=2&searchwhere=writer&site=lineagem&svalue=%EC%9E%A5%EC%9A%94%ED%95%9C) — 기사 자체는 리니지M 업데이트 예고이지만 해당 설명은 원작 PC 리니지1을 명시. 악마/언데드 축복 피해 1~5, 재질 1~20, 손상률 일반5%/축복2%. C5/C6과 난수 범위 충돌.
- C8: [2011 인벤 원작 언데드 무기 가이드](https://www.inven.co.kr/webzine/news/?news=91898&vtype=pc) — 당시 활/화살의 언데드 재질 효과 중복 불가. 이후 2017 원거리 리뉴얼에 소급 혼입하지 말 것.

### S39 — 직업별 PvP 대미지 리덕션: 60레벨 기본 +1 누락 [확정]

C1/C2는 60레벨 달성 시 모든 직업의 고정 PvP DR이 1 증가하고 이후 기사 2레벨, 다크엘프/용기사/환술사/전사 3레벨, 군주/요정/마법사 4레벨마다 1 증가한다고 명시한다.

[utils/CPCParamDB.java L506-L513](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L506-L513), [utils/CPCParamDB.java L579-L583](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/CPCParamDB.java#L579-L583)에서 실제 분모는 맞지만 다음 식을 사용한다.

~~~java
return lv <= 0 || div == 0.0 ? 0 : (int) Math.floor(lv / div);
~~~

여기서 lv=level-60이다. 60에서 0을 반환하고 61 이후도 기본 +1을 더하지 않는다.

수정 원칙: 기존 CPCParamDB BASE_PVP_DR 공유 테이블과 예외 타입 보호를 유지하면서 60 미만=0, 정상 직업 60 이상=1+floor((level-60)/div)로 변경. 잘못된/미지원 클래스는 0 유지. 기존 2/3/4 분모는 바꾸지 않는다. 새 per-PC 캐시·필드·객체·락은 필요 없다. 다음 값은 소스 식으로 계산한 기대 벡터이며 실제 테스트 결과가 아니다.

| 레벨 | 기사 현행→기대 | 다엘/용기사/환술/전사 현행→기대 | 군주/요정/법사 현행→기대 |
|---:|---:|---:|---:|
| 59 | 0→0 | 0→0 | 0→0 |
| 60 | 0→1 | 0→1 | 0→1 |
| 61 | 0→1 | 0→1 | 0→1 |
| 62 | 1→2 | 0→1 | 0→1 |
| 63 | 1→2 | 1→2 | 0→1 |
| 64 | 2→3 | 1→2 | 1→2 |
| 80 | 10→11 | 6→7 | 5→6 |
| 90 | 15→16 | 10→11 | 7→8 |
| 99 | 19→20 | 13→14 | 9→10 |

[model/Instance/L1PcInstance.java L2586-L2600](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L2586-L2600): 피해자 applyReceivedDamage에서 PC 공격자 및 기존 맨손 예외에 따라 getBasePvpDrByLevelClass()를 1회 차감한다. 이 소유권을 유지한다. 일반 장비/스킬 PvP DR getter에 동일한 base DR을 추가하여 이중 적용하지 말 것. 기존 S37 정상의 가호와 결합될 때도 각각 독립. 일반 DR, PvP 마법 % 감소, 몬스터 피해, 맨손 기존 규칙은 임의 변경 금지.

필수 테스트: 8개 직업 × 레벨 1~127, 분모 경계 전후, 레벨업/다운/직업 전환·재접속 후 동일 결과, 근거리/원거리/키링크/공격마법 실제 피해자 경로, 낮은 피해의 0 clamp, 일반 DR/장비 PvP DR/정상의 가호/기존 마법 % 감쇠와 중복 없음. 표시용 수치는 해당 클라 패킷이 포함하는 성분 기준으로 일치시킨다. 2018 이후 다른 효과와 혼합하지 않는다.

### S40 — 환술사 리듀스 웨이트 +480 [확정]

C3/C4의 2016-02-17 본서버 클래스 케어 기준, REDUCE_WEIGHT의 소지 무게 증가는 +480이다. 스킬 기본 소모 MP도 50으로 변경됐다. 현재 RKern의 [model/character/skill/CSkillInfo.java L154-L155](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillInfo.java#L154-L155):

~~~java
registerManaged(DECREASE_WEIGHT, CSkillEffectActivation::startFixedCombatBuff,
        new CSkillEffect.CarryLimit(180));
registerManaged(REDUCE_WEIGHT, CSkillEffectActivation::startFixedCombatBuff,
        new CSkillEffect.CarryLimit(180));
~~~

REDUCE_WEIGHT의 실제 증가량은 +180이며 공식 수치보다 300 부족하다. 이 스킬만 CarryLimit(480)로 정정. DECREASE_WEIGHT의 +180 및 다른 무게/스탯 효과는 이번 범위에서 건드리지 않는다.

실행 경로:
- [model/character/skill/CSkillEffect.java L159-L163](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/CSkillEffect.java#L159-L163) — CarryLimit은 기존 공유 stat pump에서 누적.
- [model/character/skill/SkillEffectContainer.java L498-L507](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/skill/SkillEffectContainer.java#L498-L507) — 기존 carryArmorAndAccuracy packed lane에 publish.
- [model/Instance/L1PcInstance.java L3563-L3573](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3563-L3573) / [model/Instance/L1PcInstance.java L4528-L4535](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L4528-L4535) — 기본 소지 무게 + 기존 장비/스킬 증가량.
- [model/character/login/skill/BuffRestoreRegistryInit.java L89-L97](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/login/skill/BuffRestoreRegistryInit.java#L89-L97) — 재접속에서도 동일 skill modifier 적용 경로 재사용. CharBuffTable whitelist·실제 남은 시간 저장 및 종료/해제 동작 확인.
- [model/inventory/CUserInventory.java L304-L322](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L304-L322) — 표시/무게 백분율/수납 제한 경로. 기존 정책(240% 소지 제한, 50% 회복 경계 등) 변경하지 않는다.

기본 소지 무게 3000, 다른 증가 효과 없음일 때 현재 3180, 기대 3480. 재시전·리스 후 남은 시간·중복 복원·해제·만료·다른 무게 버프와 기존 중첩/상쇄 정책을 실제 검증. 만료 시 해당 +480만 제거해야 한다. 실제 소지 무게 계산과 SC_Weight UI도 확인. 스킬 템플릿 MP 기본값 50 확인은 추가 검증 사항이며 운영 DB 원본 행은 이번에 읽지 못했다. 총 INT 절감 및 다른 기존 소비 정책을 그대로 적용하여 실제 최종 MP 소비와 기본 비용을 혼동하지 말 것. 기본값이 다른 것으로 확인되는 경우 해당 스킬 행만 정정하며 전체 스킬 DB 개편 금지.

### S41 — 언데드 주야간 피해 및 축복 무기 [차이 확인, 세부 규칙 검증 필요]

#### A. 현재 재질/축복 계산

[model/character/combat/attack/L1UndeadBonusHelper.java L29-L63](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/attack/L1UndeadBonusHelper.java#L29-L63):

- 은(14)/미스릴(17)/오리하루콘(22) + undead 1 또는 3: 낮 1~20, 밤 1~10.
- bless==0 + undead 1/2/3: 별도 1~4.
- HOLY_WEAPON + undead 1/3: +1.

C5 일본 공식 위키는 재질 추가 피해가 주야간 모두 1~20이라고 설명한다. 밤에 언데드가 받는 피해 약 12.5% 감소는 재질 난수 자체를 줄이는 것과 다른 개념이다. 평균 재질 기여는 현재 낮 10.5/밤 5.5, 일본 모델은 감쇠 전 주야 모두 10.5. 따라서 재질 난수 범위를 주야간 공통 1~20으로 하는 방향은 강한 근거가 있다. 야간 전체 피해 감쇠의 2018 KR 적용 여부 및 정확한 적용 순서/공격 종류는 별도 실측해야 한다.

[model/character/action/CAttackAction.java L1398-L1417](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1398-L1417)의 PC→NPC 피해 경로는 몬스터 고정 DR과 최종 물리 배율을 적용한다. [model/character/action/CAttackAction.java L1474-L1508](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1474-L1508)의 rollNpcBaseDamage()는 공격자가 언데드일 때 밤 공격 피해 1.1배를 적용하고, calcUndeadMaterialBonus()는 피격자 재질 보너스를 계산한다. 공격하는 언데드의 1.1배는 피격 언데드의 밤 피해 감소와 다른 규칙이므로 유지한다. 앞서 검토한 L1MonsterInstance.receiveDamage의 HP 감소 경로에도 명시적인 12.5% 야간 감쇠가 보이지 않았다. 전체 생산 호출부/스크립트/템플릿에서 다른 동일 효과가 없는지 확인 후 피해 받는 언데드의 야간 감쇠를 딱 한 번 적용한다. 이미 반영되는 경로가 발견되면 중복 추가 금지.

검증 예시: 기존 고정 DR 및 기타 효과가 모두 0이고 동일한 재질 난수 및 공격 난수로 감쇠 직전 피해 80이면 낮 80, 12.5% 감소 모델에서는 밤 70. 100이면 밤 87 또는 88로 절삭 순서에 따라 다르므로 정확한 정수 규칙은 원문/실측을 기준으로 결정한다. 비재질 무기와 일반 공격마법/키링크도 비교하여 대상 범위를 확정하되 모든 피해(독, 힐 역피해, 직접 스크립트 피해 등)에 무차별 적용하지 않는다. 기존 힐량 및 언데드 턴/회복마법 피해 계산은 이번 수정에서 보존한다.

#### B. 축복 무기 범위 차이

| 자료 | 축복 추가 피해 |
|---|---|
| RKern 현행 | 1~4 |
| C7 한국 2017년 원작 설명 | 1~5 |
| C6 한국 2015년 유저 실험 / C5 일본 위키의 악마 추가 효과 | 3~6 |

현재 1~4는 어느 자료와도 일치하지 않는다. 그러나 2018 KR 실제 난수 범위를 확인하지 않은 상태에서 1~5 또는 3~6을 확정값으로 임의 채택하지 않는다. C6/C7 날짜와 출처 수준, 실험 대상/무기 손상/주야 조건을 비교하고 실제 기준 시기 자료를 확보한 뒤 수정. 동일 무기가 재질 및 축복 조건 모두 충족하면 독립 난수를 각각 한 번 적용한다. 일반/저주 무기, 은 재질 아닌 축복 무기, 악마/언데드/일반 대상, undead 숫자 1/2/3의 실제 템플릿 의미와 대상 분류도 확인.

[model/character/action/CAttackAction.java L929-L947](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L929-L947)는 원거리 사용 시 화살/스팅 재질과 bless로 무기 필드를 덮어쓴다. C8은 당시 구형 원거리 중복 금지를 설명하지만 2017 리뉴얼 이후 규칙 확인이 필요하다. 무기 재질/탄종/축복을 혼동하거나 둘 다 중복 가산하지 말고 해당 시대에 맞는 독립 검증을 진행한다. [model/character/combat/attack/L1WeaponDurabilityHelper.java L17-L35](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/combat/attack/L1WeaponDurabilityHelper.java#L17-L35)의 일반5%/축복2%는 C7과 일치하므로 확률 유지. 다만 원거리의 bless 덮어쓰기가 손상 확률에도 전달되는 점은 대상 경로 확인 사항이며, 단단한 몬스터의 원거리 피해 규칙은 별도 사용자 요청 없이 변경하지 않는다. C2의 HOLY_WEAPON 언데드 +1과 현재 재질 도우미 +1은 일치하는 부분이므로 유지하고 중복 가산 여부만 검증.

#### C. 필수 테스트

| 테스트 | 검증 목표 |
|---|---|
| 은/미스릴/오리하루콘, 일반 재질 × 낮/밤 | 감쇠 전 재질 난수 범위 1~20, 그 외 일반 재질 0 |
| 축복/일반/저주 × 언데드/악마/일반 | 정확한 대상별 추가 피해, 합산 1회, 최종 범위 근거 기록 |
| 비재질 무기 및 재질 무기 동일 고정 피해 80 | 야간 감쇠가 실제 확인된 대상에만 1회, 기준 모델 70 |
| 키링크/공격마법/근거리/원거리, NPC·펫·서먼 공격 | 해당 시기 감쇠 대상·위치 검증, 일반 피해 경로 보존 |
| 낮→밤→낮 경계, 몬스터 재스폰/타겟 변경 | 실시간 게임 시간 반영, 이전 타겟/야간 상태 고착 없음 |
| 홀리 웨폰·축복·크리·더블 브레이크·속성 피해·손상 | 기존 배율·추가 피해의 실제 적용 순서, 중복·누락 없음 |
| 기존 힐 마법 및 턴 언데드 | 사용자 지정 제외 사항 그대로 보존 |

생산 메서드 고정 난수 테스트와 충분한 표본의 실제 공격 로그를 모두 검증한다. 범위 및 분포, 평균, 기본 피해·재질·축복·고정 DR·야간 감쇠·최종 배율의 성분별 값을 구분한다. 최소 변경으로 기존 CGameTime, CPCParamDB, CSkillInfo 및 전투 피해 소유 경로를 재사용하며 신규 워커·큐·캐릭터별 캐시를 추가하지 않는다. 소스 전체 Java 21 컴파일, 인게임 및 저장/복원 테스트는 구현 담당자가 수행할 것. 미확정 수치와 현재 코드 차이를 혼동해 완료 처리하지 말 것.

## 7D. S42 — 피격 몬스터 자체 AC 기반 랜덤 피해 감소

**2026-12-04 사용자 지정 요구:** 플레이어가 몬스터를 공격할 때 대상 몬스터 자신의 AC에 따른 랜덤 대미지 감소를 적용하는 대만 서버 구현을 검토하고 이관한다. 플레이어가 몬스터에게 받는 피해의 AC/직업 공식은 이 항목의 대상이 아니다. PvP, 직업별 PvP DR, 일반 PC 방어 계산은 변경하지 않는다. 기존 힐량·엘릭서 제외 조건 및 다른 보고서 항목을 유지한다.

### 근거와 검수 범위

- [대만 天堂私服123 — 關於天堂私服火妖烈焰之魂會浮動的說明。](https://playsf.net/article/157), 게시일 2016-10-13. 원문 63~84행에서 소울 오브 플레임으로 무기 기본 난수를 최대치로 고정해도 몬스터 AC에 의한 피해 감소 난수 때문에 실제 대미지가 변동한다는 설명과 몬스터 피해 감소 코드를 확인했다. 이 자료는 **대만 프리서버의 구현 공개**이며 NC 공식 소스/2018 한국 본서버 실측 결과가 아니다. 다른 구현에서는 DB 고정 DR만 사용하므로 /7을 NC 확정 공식으로 표현하지 않는다. 구현 담당자는 이 참고식을 사용자 지정 이관 대상으로 사용하되, 실제 밸런스 및 적용 범위를 검증한다.
- 분석 기준: 별도 최신 SRC 브랜치 rkern/release-20261203-legendary-native-tooltips HEAD e7c952474b2a8d1945ba97458a1938032f0d121c. 이번 커밋은 보고서만 갱신한다. 실제 몬스터별 DB 값·전체 의존성 컴파일·인게임 피해 로그는 미확보/미실시.

### 1. 대만 참고식

피격 몬스터의 유효 AC를 A, 기존 NPC 템플릿의 고정 damagereduction을 D라 두면 다음과 같다.

- M = floor(max(0, 10-A) / 7)
- M=0이면 DR=D (추가 난수 없음).
- M>0이면 L=max(1, floor(M/8)), R=L+U(0,M-1), DR=D+R.

원문은 URandom.nextInt(M)을 사용한다. URandom 구현 원본은 확보하지 못했으므로 일반 Java의 상한 제외 균등 난수 의미라는 가정으로 범위를 산출한다. 실제 이관에서는 RKern GameRandom.nextInt(M)의 상한 제외 계약을 명시적으로 사용한다. floor(M/8)은 양수 정수 M에 대한 M >> 3과 같다.

| 피격 몬스터 AC | M | 랜덤 추가 DR 범위 | 평균 추가 DR |
|---:|---:|---:|---:|
| +10 | 0 | 0 | 0 |
| +4 | 0 | 0 | 0 |
| +3 | 1 | 1 | 1 |
| 0 | 1 | 1 | 1 |
| -50 | 8 | 1~8 | 4.5 |
| -100 | 15 | 1~15 | 8 |
| -150 | 22 | 2~23 | 12.5 |
| -200 | 30 | 3~32 | 17.5 |
| -250 | 37 | 4~40 | 22 |
| -300 | 44 | 5~48 | 26.5 |

예: AC -150, DB 고정 DR 10의 몬스터는 참고식에서 총 DR 12~33이다. 피해 100이 이 단계에 들어오고 다른 감쇠·배율이 없다면 실제 결과 67~88(평균 77.5)이다. 현재 고정 DR만 계산하면 90이다. 이 수치는 산술 기대값이지 측정 결과가 아니다.

### 2. 최신 RKern 실제 호출 경로

- [model/character/action/CAttackAction.java L1493-L1495](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1493-L1495): calcNpcDamageReduction()은 _targetNpc.getNpcTemplate().get_damagereduction()만 반환. 대상 AC를 읽지 않는다.
- [model/character/action/CAttackAction.java L1399-L1417](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1399-L1417): PC→NPC 일반 공격은 무기/스탯/장비/버프/발동 피해 계산 후 기존 고정 DR을 차감하고, 그 다음 물리 최종 배율을 적용한다. 키링크도 이 고정 DR을 차감하며 맨손은 기존 조기 반환 경로를 사용한다.
- [model/character/action/CAttackAction.java L1459-L1472](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1459-L1472): NPC→NPC도 같은 calcNpcDamageReduction()을 사용한다. 무조건 공통 함수 전체를 변경하면 일반 몬스터 외 펫·서먼 등 타겟과 NPC 공격/키링크에도 영향이 생길 수 있다.
- [model/character/action/CAttackAction.java L1309-L1316](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1309-L1316): 컴패니언/투견은 별도 do_calc_damage_companion 분기를 사용한다. 기존 동작을 구분한다.
- [model/Instance/L1MonsterInstance.java L424-L428](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L424-L428): 실제 HP 차감과 아이템 발동 사운드가 처리된다. 여기에서 모든 피해에 AC DR을 다시 적용하면 기존 공격 경로의 차감과 중복되거나 마법·독·스크립트 피해에 부작용이 생긴다.
- [model/L1Character.java L2521-L2523](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/model/L1Character.java#L2521-L2523): getAc()가 유효 AC를 반환. 몬스터의 AC 버프/디버프와 장비 등이 반영된 유효값을 참조하고 초기 템플릿 AC만 고정 캐시하지 않는다.
- [shared/GameRandom.java L19-L25](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/shared/GameRandom.java#L19-L25): nextInt(bound)는 0 이상 bound 미만이다. M=0에서 호출 금지. 기존 공용 primitive 난수 함수를 사용한다.
- [templates/L1Npc.java L627-L635](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/templates/L1Npc.java#L627-L635): 기존 몬스터 고정 DR 템플릿 값. 삭제·초기화·별도 DB 컬럼 신설 금지.

### 3. 구현 요구

1. 우선 PC가 일반 무기/원거리 물리 공격으로 몬스터를 타격하는 경우를 대상으로 한다. 기존 AC 명중 판정과 기존 DB 고정 DR에 랜덤 DR이 더해지는 구조다. CAttackAction의 기존 피해 감소 지점을 재사용하고 확정된 적용 범위만 명시적으로 분기한다.
2. primitive int 기반 산술 및 GameRandom으로 구현. M=0이면 기존 D 그대로 반환. M=1이면 상수 1로 처리 가능하나 기존 난수 소비를 유지해야 하는 테스트는 따로 구분한다. M>1에서는 1회만 균등 난수 추출. AC의 유효 범위/정수 오버플로를 검사하고 기존 음수 고정 DR 또는 특수 템플릿의 의미를 임의로 변경하지 않는다. 매 공격마다 새 객체·배열·Map·스레드·큐 생성 금지.
3. 동일 타격에서 랜덤 DR은 한 번만 적용하고 피해 0 미만 clamp, bIsHit 및 실제 피해 0에 대한 피격 모션/발동 규칙을 기존 계약에 맞게 유지. 무기 난수 최대 고정(소울 오브 플레임), 크로우 크리티컬, 이도류 더블, 더블 브레이크, 버닝/퓨리, 언데드 재질·축복·야간 감쇠(S41), 속성 피해, 인형/무기 발동은 별도 성분이다. 기존 순서를 변경하기 전에 실제 피해 로그로 검증. 피해 미리보기나 재시도 경로에서 난수 DR을 별도로 다시 추첨해 실제 타격 결과와 엇갈리지 않도록 확인.
4. 키링크는 마법 기반 일반 공격, 일반 공격마법/확률마법/독/직접 스크립트 피해는 별도 경로다. 대만 원문이 확정하는 것은 몬스터를 때리는 물리 공격의 변동이며, 그 외 범위까지 단정할 수 없다. 키링크·일반 마법·맨손·NPC→NPC·펫/서먼/컴패니언·비몬스터 NPC 등 기존 피해 규칙은 추가 근거 또는 사용자 지정 없이는 보존한다. 기존 공용 함수의 고정 DR 소유권을 지킨다.
5. 2018 본서버 공식으로 위장하지 말고 변경 전후 실제 사냥 및 보스 전투 밸런스를 비교한다. 기존 NPC DB damagereduction이 이미 AC 효과를 포함한 보정값인지 확인하고, 같은 성분을 이중으로 적용하지 않는다. 기존 DB 일괄 수정 금지. 필요한 경우 별도 자료를 근거로 몬스터별 보정 검토를 보고.
6. 보고서의 다른 항목과 혼동 금지: S39 직업별 PvP DR 및 S37 정상의 가호와 독립이며, 이번 S42 작업에서 해당 수치나 플레이어 AC/클래스 방어/ER/명중곡선을 변경하지 않는다.

### 4. 구현 담당자 필수 검증

| 테스트 | 기대 조건 |
|---|---|
| AC +10/+4/+3/0 및 -50/-100/-150/-200/-250/-300 | 위 난수 범위·최소·최대·평균 및 경계 일치 |
| 동일 AC, DB DR 0/10/30 | 기존 고정 DR 정확히 한 번 합산 |
| AC 디버프/복원 및 몬스터 교체 | 현재 피격 몬스터의 유효 AC를 즉시 반영, 이전 타겟 값 누수 없음 |
| 고정 무기 난수(소울 오브 플레임), 동일 공격력 | AC DR만으로 피해 변동이 재현되며 일반 크리/발동 효과와 혼동하지 않음 |
| 근거리/활·스팅 및 피해가 DR 이하 | 기존 명중 규칙·정상 HP 차감·0 clamp 및 0피해 표시 보존 |
| 몬스터와 보스의 실제 전투 | 일반몹/고AC 보스 밸런스 및 사냥 시간 비교, 과도한 이중 감쇠 없음 |
| 키링크/공격마법/맨손/독/펫·서먼/컴패니언/NPC→NPC | 적용 대상이 아닌 기존 피해 경로 수정 전후 동일 |
| PC→PC 및 NPC→PC | 이번 변경 전후 동일 (PvP/플레이어 AC DR 변경 없음) |
| 동시 다수 타격·재사용·사망 | 타격별 난수 1회, 실제 HP 반영과 데미지 표시 일관, 새 할당·락·교착 없음 |

Java 21 전체 컴파일, 실제 생산 메서드의 고정 난수 경계 테스트, 난수 분포 및 평균 검증, 실제 인게임 공격 로그 비교를 필수로 한다. 단순히 공식만 옮겼다는 이유로 완료 처리하지 말 것. S42는 사용자 요청에 따른 보고서 추가이며 생산 소스와 DB는 이번 커밋에서 변경하지 않는다.

## 8. UI와 실제 처리 일치 및 구현 구조

[packets/Protocol/MainServer/Proto/SC_CHAR_STAT.java L61-L100](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/SC_CHAR_STAT.java#L61-L100), [packets/Protocol/MainServer/Proto/SC_CHAR_STAT.java L127-L166](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/SC_CHAR_STAT.java#L127-L166), [packets/Protocol/MainServer/Proto/SC_CHAR_STAT.java L617-L710](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/SC_CHAR_STAT.java#L617-L710) 및 [utils/StatContext.java L32-L39](https://github.com/choeyeonggeol16-sketch/1234/blob/e7c952474b2a8d1945ba97458a1938032f0d121c/rkern/src/l1j/server/server/utils/StatContext.java#L32-L39). 일반 조회, 배분 미리보기, 스탯 상세 표시 등 중복 계산 경로마다 순수·총스탯 인자를 분리해야 한다. WIS의 일부 모드는 엠회복틱(wis), 다른 모드는 naturalMpRegen(0,wis,pc.GetStatWis())를 사용한다. reset preview에서 live pure 대신 stage pure를 써야 하는지를 확인. base HP/MP projection도 같은 원칙. 상태 UI에서 장비 고유 추가 명중/피해와 레벨 보너스가 의도적으로 제외되는 필드(2015 KR R3, 2016 JP R5)를 실제 총 전투 수치로 덮어쓰지 않는다. **표시 성분별 일치**를 증명한다. SC_OwnCharAttrDef/SC_SPMR/SC_Weight/SC_OwnCharStatus/SC_ReturnedStat/파티 갱신 등 모든 패킷 소비자 점검.

기존 CPCParamDB, L1Character, L1PcInstance, CRegenController, CUserEquipment의 소유 구조를 이용한다. 일반식/순수 보너스 helper는 primitive 인자로 전달, 기존 공유 flat array 및 정수 산술 유지. 새로운 per-PC 객체/Map/worker/queue 불필요. 전체 컴파일 후 불필요한 중복 함수·오래된 테이블은 모든 호출이 이전된 것이 확인된 경우만 제거. 실제 전투의 기존 핵심 실행 순서, 장비/패시브·인형·PVP·NPC 균형, 기존 힐량, CIO/CacheD atomic receipt는 유지. 범위를 네트워크/NPC AI/DB 전체 개편으로 확대하지 않는다.

## 9. 구현 담당자 필수 독립 검증 및 완료 기준

1. 이 보고서 이후 최신 누적 SRC HEAD 확인. baseline Java 21 전체 의존성 컴파일 및 기존 회귀 실행, 생산 계산 함수/실행 콜스택과 위 항목 재현. 기존 보고서 숫자만 복사한 가짜 테스트 금지.
2. 8클래스 × 6스탯 × 순수/총 독립 입력 × 레벨 범위(1,49,50,51,55,60,65,70,75,80,85,89,90,99,100 및 상한). 24/25/26,34/35/36,44/45/46,49/50,59/60,74/75,79/80/81,127 경계. 동일 총스탯/다른 순수 스탯과 동일 순수/다른 장비, 부정 added stat. 25/35/45의 순수 증가량이 정확히 한 번 적용되는지 확인.
3. 소스 단위 테스트뿐 아니라 실제 PC 공격·활/스팅·키링크·확률마법·공격마법·무기 발동·치명타·NPC 공격 경로 실행. 스탯 성분을 고정 난수로 분리 기록, 실제 확률 분포는 충분한 표본 및 신뢰구간 사용. 2016 R5와 충돌하는 공식은 2018 한국 자료/원본 클라이언트 실제 관찰을 추가 확보.
4. 전투/이동/대기 회복, CON/WIS 무게 44/45 경계, 물약/버프 교체, MP 소모 카테고리, HP/MP 상한·0·사망·수중·식량·부활, 인형/장비별 추가 효과. HPR 난수 범위와 주기 모두 확인, 무게 240·마법 기본치명타 10% 등 사용자 보류 정책은 별도 승인 전 유지.
5. 기존 힐 마법 전종(대상/시전자 클래스·레벨·INT·SP·MB·장비·디버프·고정 난수) 수정 전후 결과 0차이. 공통 getter가 달라져도 힐량/분포를 유지하는 회귀를 먼저 고정. 힐 마법 소스 직접 변경 금지.
6. 장비 CON/WIS 0/+1/+2 여러 장비 장착 순서, 버프 취소/중첩, 장비 착용 상태에서 영구 스탯 투자/엘릭서/초기화, 교체/클래스 전환, 로그아웃/재접속·서버 재시작. 동일 최종 상태에서 동일 HP/MP·AC/MR/ER, 과거 장착값 드리프트와 영속 중복 없음. legacy growth baseline, 실제 MySQL/CacheD commit/rollback/ACK loss/receipt 재전송 유지. 엘릭서는 기존 승인/거부·소모·저장 결과가 그대로 유지되는지 회귀검증만 한다.
7. UI packet golden vector: 신규 캐릭터, Ctrl+A stat-only/level/actual, 스탯 배분 미리보기, live 적용 후 갱신, 장비 tooltip, 무게·회복·명중·치명타·HP/MP. stat-only와 full 합계 의미를 일치. 서버 실제 입력값과 대조하여 패킷 형식 보존.
8. JDK21 전체 타입 컴파일, 기존 tests 전체 및 신규 실제 생산 메서드 경계 테스트, 멀티클라이언트 인게임 전투, 계정 저장 무결성, 적어도 동시 다수 전투/회복 CPU·할당률(JFR) 및 p99 검증. 측정 없이 성능 개선/5천 명 가능을 주장하지 않는다.
9. 결과표에는 ID별 PASS/FAIL/BLOCKED, 원문 근거와 기준 연도, 실제 테스트/명령 및 수정 파일·커밋·실패 사항 기록. C 후보와 보류를 근거 없이 수정하거나 완료로 표시하지 않는다. 모든 확정 불일치 수정 후 최신 전체 SRC ZIP 하나, CRC/SHA256/파일 수 및 검증 결과 제공. 기존 운영 DB 데이터 강제 변환 없이 별도 migration 검토.

## 10. 최종 결론

순수/총 스탯 혼용, 마법 INT 기여의 실제 경로 누락, 최대 HP/MP 경계 오류, 파란 물약, ER 레벨 성분, MP 소모/UI, 장비 vital 및 생성 경로가 핵심이다. 엘릭서는 제외하며 정상의 가호 PvP DR +8과 재접속 복원 및 보스 리콜의 안전한 착지·끼임 방지를 별도로 수정한다. AC의 직업 분모 및 MR·성장 이력·무게 반감 같은 맞는 동작은 지키면서 오류를 종결한다. 2015 한국/2016 일본 초기 및 실제 검증의 충돌을 반영한 보고서이며 2018 한국 본서버 전체 수치의 확정표가 아님을 명확히 한다. **구현 담당자는 독립 검증하여 확정된 오류를 모두 수정할 것. 생산 코드 변경 및 실제 테스트는 이번 보고서 업로드 범위에 포함되지 않는다.**

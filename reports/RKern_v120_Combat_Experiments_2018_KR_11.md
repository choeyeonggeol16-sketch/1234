# RKern v120 전투·스킬 대조 11차

**홀리 워크는 MP 11을 유지하고 지속시간을 300초에서 64초로 되돌리는 안이 가장 근거가 강하다.** 모탈 바디의 피해 0 반사와 암흑 상태 몬스터의 추적도 v120에서 재현했다. 두 동작은 각각 대만과 일본 PC판 자료에 근거하므로 한국판 수정 전 별도 확인이 필요하다.

2018년 12월 31일까지의 한국 PC 리니지 일반 서버를 기준으로 삼았다. 앞선 보고서 15건에서 이미 다룬 내용은 제외했다. 이번 표의 v120 결과는 소스에서 분리한 메서드 시험값이다. 한국 본서버를 직접 측정한 값은 없다.

| 검토 순서 | 항목 | v120 결과 | 비교 자료와 판단 |
|---|---|---|---|
| 1 | 홀리 워크 52 | MP 11, 300초 | 한국 변경 이력상 MP 11, 64초가 유력 |
| 2 | 블러드러스트 186 | 1회 30분 | 국내 DB·엔씨 일본·당시 대만 자료는 5분 |
| 3 | 그레이터 헤이스트 54 | 10분으로 일반 헤이스트의 절반 | 국내 DB와 엔씨 일본은 40분으로 일반의 두 배 |
| 4 | 덱스터리티·마이티·블레스 웨폰·어드밴스 스피릿 | 각 10분 | 국내 DB와 엔씨 일본은 각 20분 |
| 조건 검증 | 모탈 바디 191 | 일반 물리 공격이 리덕션으로 0이 돼도 반사 가능 | 대만 PC판은 미발동으로 설명. 한국 자료는 반사량만 뒷받침 |
| 조건 검증 | 커스 블라인드 20·다크니스 40 | 암흑 상태 몬스터가 2칸 이상 떨어진 기존 표적을 유지 | 엔씨 일본은 2칸 이상 떨어지면 표적을 놓친다고 설명 |
| 거리 검증 | 커스 블라인드 20·선 버스트 46 | 각각 1칸·4칸 | 국내 DB는 모두 3칸. 당시 한국판 실측 필요 |

## 1. 홀리 워크에 서로 다른 시기의 값이 섞였다

| 시점 | 확인한 내용 |
|---|---|
| [2012년 한국 클래스 개편표 번역](https://www.lineagenews.info/article/294375093.html) | 지속시간이 32초에서 64초로 늘었다. |
| [2015년 3월 5일 한국 스탯 리뉴얼 공지 전재](https://www.inven.co.kr/board/lineage/3761/628) | MP 소모가 15에서 11로 줄었다. |
| [2019년 11월 13일 한국 업데이트 공지 전재](https://www.inven.co.kr/board/lineage/3761/1770) | 변경 전 MP 11·64초, 변경 후 MP 30·300초로 기재했다. |
| [국내 PC판 홀리 워크 DB](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=54) | 지속시간 64초로 기재했다. |

v120의 `src/script/definitions/skills.tsv` 55행은 MP 11·300초다. 일반 시전에 해당하는 시간 인수 0을 넣으면 `startBraveSpeed`가 300,000ms를 등록한다. 2018년 말 기준을 적용할 때 첫 검토 대상은 52번의 `buffDuration`이다. 2019년 이후 값을 2018년으로 가져오지 않도록 변경 전 수치를 대조했다.

**적용 전 시험**　같은 캐릭터로 63초와 65초에 이동 속도와 실제 상태를 확인한다. 시전 직후와 재시전 직후의 MP 차감도 각각 확인한다. 공통 가속 함수에는 블러드러스트도 들어오므로 두 기술을 함께 점검한다.

## 2. 블러드러스트는 여섯 배 오래가고, 그레이터 헤이스트는 일반보다 먼저 끝난다

아래 표는 장비 가속·슬로우·기존 버프·지속시간 지정이 없는 상태에서 PC가 직접 시전하는 경우다. 행 번호는 `skills.tsv` 기준이다.

| 기술 | ID / 행 | v120 기본 비용 | v120 타이머 | 비교 자료 | 차이 |
|---|---|---|---:|---:|---:|
| 블러드러스트 | 186 / 189 | HP 30, 각인의 뼈조각 1개 | 1,800초 | 300초 | +1,500초 |
| 일반 헤이스트 | 43 / 46 | MP 40 | 1,200초 | 1,200초 | 일치 |
| 그레이터 헤이스트 | 54 / 57 | MP 60 | 600초 | 2,400초 | −1,800초 |
| 인챈트 덱스터리티 | 26 / 29 | MP 50 | 600초 | 1,200초 | −600초 |
| 인챈트 마이티 | 42 / 45 | MP 50 | 600초 | 1,200초 | −600초 |
| 블레스 웨폰 | 48 / 51 | MP 20 | 600초 | 1,200초 | −600초 |
| 어드밴스 스피릿 | 79 / 82 | MP 20 | 600초 | 1,200초 | −600초 |

**용기사 사냥 비용**　다른 효과로 해제되지 않고 30분간 유지한다고 가정하면 블러드러스트는 v120에서 1회, 비교 자료에서는 6회 필요하다. 기본값으로 각각 HP 30·뼈조각 1개와 HP 180·뼈조각 6개다. [국내 블러드러스트 DB](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=148), [엔씨 일본 설명](https://power.ncsoft.jp/lineage/powerWiki/ブラッドラスト), [대만 PC판 용기사 정리](https://forum.gamer.com.tw/G2.php?bsn=842&sn=10224)가 5분과 1회 비용에 일치한다.

**가속 유지시간**　일반 헤이스트와 그레이터 헤이스트의 처리 함수를 각각 가속이 없는 상태에서 실행했다. 두 기술 모두 이동 속도 값 1로 전환됐고 공통 타이머는 각각 1,200,000ms와 600,000ms였다. [국내 일반 헤이스트 DB](https://lineage.inven.co.kr/dataninfo/skill/list.php?class=1&datagroup=Default&level=6), [그레이터 헤이스트 DB](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=48), [엔씨 일본 1단 가속 표](https://power.ncsoft.jp/lineage/powerWiki/一段加速)는 각각 20분·40분을 제시한다.

**일반 버프 네 종**　[국내 덱스터리티](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=29), [마이티와 블레스 웨폰](https://lineage.inven.co.kr/dataninfo/skill/list.php?class=1&datagroup=Default&level=6), [어드밴스 스피릿](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=76)을 엔씨 일본의 [DEX](https://power.ncsoft.jp/lineage/powerWiki/一般魔法4段階), [STR](https://power.ncsoft.jp/lineage/powerWiki/STR), [무기 축복](https://power.ncsoft.jp/lineage/powerWiki/一般魔法6段階), [최대 HP·MP 증가](https://power.ncsoft.jp/lineage/powerWiki/一般魔法パッシブ) 항목과 비교했다. 1,200초라는 수치가 일치한다. 국내 DB와 일본 페이지는 2018년 12월의 보존본으로 확인되지 않아 한국판의 당시 확정값으로 단정하지 않는다.

**코드 확인 위치**　아래 Java 파일은 모두 `src/l1j/server/server/model/` 아래에 있다.

- `character/action/CSkillCastAction.java` 65~73행에서 일반 시전은 시간 인수 0을 넘긴다. `character/skill/CSkillCast.java` 935~940행에서 별도 시간이 없으면 스킬 기본값을 읽는다.
- `character/skill/CSkillInfo.java` 699~710행의 지속시간 전달과 `character/skill/CSkillFxFuncInstant.java`의 `startPhysicalEnchant`, `startWeaponBuff`, `startAdvanceSpirit`, `startBraveSpeed`, `castMovementSpeed`를 확인했다. 블레스 웨폰은 자체 처리에서 타이머를 등록한다. 일반 헤이스트는 공통 처리에서 등록한다.
- `character/skill/core/CSkillDuration.java`와 `CSkillApplyEffect.java`의 공통 처리도 분리 실행했다. 지속시간 선택 함수에 37초를 지정하면 기본값보다 우선했다. 지원 NPC, 소비 아이템, 재접속 복구 경로는 별도 시험이 필요하다. 같은 600초를 쓰는 기술을 한꺼번에 바꾸면 안 된다.

## 3. 모탈 바디가 피해 0에서도 반사되는 조건

[국내 2015년 개편 분석](https://www.sportschosun.com/entertainment/2015-06-02/201506030100020750001116)과 [엔씨 일본 업데이트](https://event2.ncsoft.jp/1.0/lineage/1603update/class/)는 AC −120에서 반사 피해 60을 설명한다. [대만 PC판 용기사 자료](https://forum.gamer.com.tw/G2.php?bsn=842&sn=10224)는 추가로 방어자의 피해 감소로 원타가 0이 되면 반사가 발생하지 않는다고 적었다. 한국 자료에서 이 예외 조건까지 확인하지는 못했다.

**시험 조건**　PC 대 PC의 일반 근접 공격으로 최초 명중은 성공시켰다. 장비 피해 감소 10, 감소 무시 0, PvP 보정 0, 이뮨 없음, 유효한 공격 위치로 고정했다. 다른 반격 기술은 비활성화했다. `src/script/SkillChance.properties` 98행의 20%를 그대로 읽고 추첨 입력 0~99를 각각 한 번씩 넣었다.

| 감소 전 피해 | 감소 후 피해 | 반사 분기에 들어간 입력 수 | AC −120에서 반사 요청 | AC −70에서 반사 요청 |
|---:|---:|---:|---:|---:|
| 9 | 0 | 20 / 100 | 60 | 40 |
| 10 | 0 | 20 / 100 | 60 | 40 |
| 11 | 1 | 20 / 100 | 60 | 40 |

마지막 두 열은 발동 1회에 공격자의 `receiveDamageWithMotion`으로 넘어간 값이다. 공격자의 최종 HP 감소량은 별도로 계산된다. 처음부터 빗나가거나, 모탈 바디가 없거나, 반격 위치 검사가 실패한 대조군에서는 반사 요청이 0이었다.

**발생 원인**

1. `character/action/CAttackAction.java`의 `GenerateAttackTargetData`가 최초 명중을 확인하고 반격을 검사한다.
2. `character/combat/CCreatureTrigger.java` 61~66행은 모탈 바디 추첨을 통과하면 `calculateReactionDamage(false)`를 실행한다. 여기서 장비 감소로 원타가 0이 되면 `calcPcPcDamage`는 명중 플래그를 내린다.
3. 이후 `commitMortalBody`는 원타 피해와 명중 플래그를 다시 확인하지 않는다. 위치가 유효하면 `character/combat/mortalbody/CMortalBodyTrigger.java`가 방어자의 AC로 반사량을 계산한다.

**수정 판단**　한국판 영상을 검증할 때 원래 빗나간 타격과 명중 후 전액 감소한 타격을 구분한다. 전액 감소 시 미발동이 확인되면 기존에 계산한 원타 값으로 반사 효과와 반사 피해를 함께 제어하고 원타는 한 번만 처리한다. 이번 시험은 PC 근접 물리 경로에 한정된다. 반사 확률, AC 공식, 마법 반사, 카운터 배리어 등의 변경 근거로 쓰지 않는다.

## 4. 몬스터에게 암흑 타이머가 생겨도 기존 표적을 놓치지 않는다

[엔씨 일본 파워위키의 표적 고정 해제 설명](https://power.ncsoft.jp/lineage/powerWiki/ターゲット固定)에 따르면 커스 블라인드나 다크니스에 걸린 몬스터의 시야는 주위 1칸으로 줄고, 대상이 2칸 이상 떨어지면 표적을 놓친다. 한국 2018년 일반 서버에도 같은 규칙이 적용됐는지는 확인이 필요하다.

같은 맵에서 기존 공격 대상이 살아 있고 투명하지 않으며, 다른 제어 효과가 없는 일반 몬스터를 가정했다. 암흑이 이미 걸린 상태에서 기존 대상과의 거리를 바꿨다. 원거리에서 암흑을 새로 시전할 수 있는지는 이 시험에서 다루지 않았다.

| 몬스터 상태 | 등록 시간 | 1칸 | 2칸 | 3칸 | 6칸 |
|---|---:|---|---|---|---|
| 커스 블라인드 20 | 16초 | 유지 | 유지 | 유지 | 유지 |
| 다크니스 40 | 32초 | 유지 | 유지 | 유지 | 유지 |

- `character/skill/CSkillFxFuncInstant.java`의 `castBlind`는 NPC 대상에 공통 타이머 처리를 허용한다. 두 상태가 각각 16,000ms와 32,000ms로 등록되는 것을 확인했다.
- `Instance/CNPC.java` 660~726행의 `isValidTarget`, `canSeeCombatTarget`, `onTarget`과 `npc/ai/action/CMoveToTargetActionBase.java` 20~30행의 `validTarget`이 모두 기존 대상을 허용했다. 2칸 이상에서도 다음 행동 요청까지 도달했다. 이후 실제 경로 이동과 타격은 시험 범위 밖이다.
- 거리 1칸 제한을 적용하는 수면 판정에는 20·40번이 들어가지 않는다. 대상을 투명하게 바꾸면 투명 감지 능력이 없는 몬스터의 시야 검사는 실패했다. 수면 상태를 대조군으로 넣으면 2칸부터 대상이 해제됐다.
- 시야와 수면은 역할이 다르다. 20·40번을 수면 목록에 추가하면 행동 제한과 피격 시 해제 규칙까지 바뀔 수 있다. 실서버에서는 1칸에서 2칸으로 이탈, 2칸에서 재인식, 효과 종료 후 재추적, 근접·원거리 몬스터의 차이를 각각 확인한다.

## 5. 커스 블라인드와 선 버스트의 거리

| 기술 | 국내 PC판 DB | v120 | 거리 검사에서 통과한 칸 |
|---|---|---|---|
| [커스 블라인드 20](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=22) | 3칸·10초 | 1칸·16초 | 1 |
| [다크니스 40](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=33) | 3칸·32초 | 3칸·32초 | 1~3 |
| [선 버스트 46](https://lineage.inven.co.kr/dataninfo/skill/detail.php?code=41) | 3칸 | 4칸 | 1~4 |

`skills.tsv` 23·43·49행을 읽어 직선과 대각선으로 1~5칸을 각각 검사했다. `CSkillCastAction`의 초기 검사에는 4.5칸 여유가 있지만 `character/skill/helper/CSkillTargetList.java` 46행과 163~173행은 두 좌표 차이 중 큰 값을 사거리와 다시 비교한다. 표는 이 거리 검사의 통과 여부이며 시야·지형·내성·명중까지 합친 시전 성공률을 뜻하지 않는다.

[일본의 2009년 커스 블라인드 기록](https://w.atwiki.jp/rockyou11/pages/493.html)도 3칸·10초로 적고 있다. 선 버스트의 4칸 허용 여부는 2018년 한국 영상에서 같은 높이의 평지에서 3칸과 4칸의 실제 피해 발생을 대조하기 전까지 보류한다. 선 버스트 피해식은 이번 검토에서 제외했다.

## 검증 범위

원본은 `RKern_P2_Haste40_v120_FULL_SRC.zip`이며 SHA-256은 `4551c583aa136c9ace520350b4aec0b376f67fc634b12a548ec7cf0b43571f99`이다. Java 21에서 원본 메서드를 분리해 실행했고 캐릭터 상태, 월드 조회, 패킷 전송, 무기 기본 피해와 최종 피해 수신 등은 시험용 객체로 대체했다. 결과는 해당 분기와 전달값에 한정된다. 서버 전체 빌드와 클라이언트 접속 실험은 수행하지 않았고 소스·설정을 변경하지 않았다.

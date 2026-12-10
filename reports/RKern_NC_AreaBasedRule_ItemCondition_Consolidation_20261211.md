# RKern — NC 기반 지역 규칙 및 아이템 조건 중앙화 (1차·2차)

작성일: 2026-12-11. 사용자의 구현 요청: 현재 팩에 이미 존재하는 판정들을 한곳으로 모은다. 새 게임 규칙을 도입하는 작업이 아니다. 이 문서는 구현 담당자용 보고서이며 생산 코드, DB, 스크립트는 이번 커밋에서 변경하지 않는다.

## 0. 기준 및 원칙

- 실제 확인한 RKern 전체 보관 SRC: RKern_Character_Identity_Pledge_Roster_FULL_SRC_20261211.zip, 21,100,470 bytes, SHA256 bd6086837ef804422e1edd3f1f73b623af58ac5d8da8375d8f139596941cdc88, ZIP 1,837 entries, CRC 정상. 저장소 main과 동일한지 확인되지 않았으므로 구현 시 최신 생산 기준을 먼저 확정하고 더 최근 사용자 수정 보존.
- NC 자료: 사용자가 Drive에 보관한 Open_LU4_L2OFF-main 복원 코드. 아래 사실은 해당 복원 소스에서 직접 확인한 것이며 미확인 바이너리 경로까지 복원됐다고 단정하지 않는다.
- 우선 기존 판정의 책임/중복만 통합한다. 기존 CIO/소유 실행 구조, CacheD 트랜잭션, 지오데이터, 맵 복제, 이동/전투 순서, 패킷, 아이템 소모 및 기존 메시지 그대로 유지. 신규 스레드/큐/주기 스캔 금지. 임의의 NC 게임 규칙 복사 금지.
- 클래스 이름은 NC 역할을 참조하되 이미 대응 역할을 가진 클래스가 있으면 우선 재사용한다. 객체를 분리하는 것 자체가 목적이 아니다. per-call context, wrapper, boxed map, enum values() 반복 호출, 임시 컬렉션 및 캐릭터별 불필요한 상주 객체를 추가하지 않는다.
- 1차 및 2차 각각 동작 등가성 검증 후 다음 차수 진행. 오류 발견 시 구조 통합과 동작 변경을 별도로 보고한다.

## 1차 — CAreaDB / AreaBasedRule: 지역 게임 규칙 중앙화

### 1.1 NC 실제 코드

- [Area.h](https://drive.google.com/open?id=1_MhjuwZ1Qnk5ycG5UIc3g6fA_rg55hn1): CArea는 지역 종류/대상, 입퇴장 메시지, 금지 지역, 스킬/피해/회복, 경험치 페널티, 부활 지점 등의 정의를 보관하며 CAreaDB와 AreaBasedRule 역할이 분리된다.
- [Area.cpp](https://drive.google.com/open?id=1Ei8iPLwlpm-sCfw0poMcbZKsb61xpjkh): CArea::SetAreaType(0x0047b0b8)이 AREAT_PEACE/BATTLE/ONLY_PVE 등을 GeoField 타입에 연결한다. NC의 3D 영역을 우리 2D 타일 구조로 재구현하거나 새로운 지오데이터를 만드는 작업은 불필요하다.
- [AreaBasedRule.cpp](https://drive.google.com/open?id=1Yjr4gZbCHMWpIeCjo7LAC-_emlwCbwZs): Attackable(0x0041a620)은 relatedCreature/attacker/target의 m_AreaMod 평화/PvE 상태를 읽어 공격 판정 결과를 반환한다. CastBadSkill(0x0041a60c), TakeBadSkill(0x0041aa6c), DuelStart(0x0041a68c), SpendPlaytime 등도 지역 규칙 진입점이다. 모든 판정이 캐시만 사용하는 것은 아니다. PrivateStore(0x0041ab08), PrivateRecipeShop(0x0041ab70), KarmaPenalty(0x0041a950), PetKilledByPC(0x0041a870) 등은 필요에 따라 CAreaDB::FindArea로 현재 위치의 실제 영역을 조회한다.
- NC의 CCreatureAreaMod 갱신 호출 전체와 스레드 실행 순서는 이번 검토에서 미확인. 이를 근거 없이 복제하거나 무조건 캐시하지 않는다.

### 1.2 RKern 실제 분산 위치

아래 경로는 보관 ZIP의 src/l1j/server/server/model/ 기준이다. 단순 토큰 검색 결과(선언/호출 및 주석 가능성 포함)는 getZoneType 72건/35파일, isSafetyZone 20건/14파일, isCombatZone 10건/5파일, isInWarArea(AndWarTime 포함) 15건/7파일, isEscapable 33건/22파일, isTeleportable 9건/6파일이다. 성능 수치나 전부 중복이라는 뜻은 아니다.

| 파일 및 확인 위치 | 기존 책임 | 통합 방향 |
|---|---|---|
| L1Character.java:1289~1301 | getZoneType: 안전1/전투-1/일반0. 5153의 안전 타일은 -1 | AreaBasedRule의 유효 지역 분류로 이동, 기존 API는 위임 |
| character/combat/attack/L1AttackHelper.java:176~183,316~325 | 안전→일반/전투 공격 제한, 펫/서먼/컴패니언 관련 안전 판정 | 기존 의미 그대로 별도 규칙 진입점으로 이동 |
| Instance/L1PcInstance.java:2313~2381 | 안전존 공격 연출, checkNonPvP, 혈맹전/공성전 | 판정만 이동, 실제 공격 연출/실행은 현재 호출부 유지 |
| Instance/L1PcInstance.java:2435~2443 | 공성 범위와 현재 공성 여부 확인 | 기존 L1CastleLocation + CCastleSiegeManager를 지역 규칙에서 활용 |
| character/skill/core/SkillUsabilityPolicy.java:97~108 | 공성장/안전존 스킬 제한 | 판정 이동, 메시지·검사 순서 유지 |
| item/function/TeleportItemRules.java:26~32,56~89 | GM 자동화 제한, 오만/지배의 탑 입장 키, 특정 맵 금지, 지배 조건 | 지역 정책과 아이템 자격 판정을 분리하되 기존 분기 순서 및 메시지 유지 |
| map/L1Map.java:65~109, L1V1Map.java | 지오데이터/맵 속성 조회 | 기존 저장 및 저수준 조회 유지 |
| L1CastleLocation.java:176~181, L1MapArea.java | 공성 범위/사각 영역 | 기존 데이터 유지, 필요하면 CAreaDB 역할의 조회 인터페이스로 통합 |

추가 참조 조사: TargetRules, SkillTargetFilter, SkillExecutor, SkillGfxHelper, SpellProbabilityResolver, CWeaponProcHit/Special, CEnchantedWeaponMagic, ElvenStrikeItemEffect, CUserKillDeathInfo, L1CompanionInstance, L1SummonInstance, L1NpcInstance, WorldTravelScrollItems, TeleportUseService 등. 전체 참조를 확인하되 실제 지역 정책인 경우만 중앙화한다. 타격 연출, 피해 공식, 스킬 계산, NPC 추격 및 텔레포트 실행 자체를 옮기지 않는다.

### 1.3 핵심 구현 계약

1. AreaBasedRule을 판정의 단일 소유 지점으로 둔다. 필요하면 기존 L1Map/L1CastleLocation/L1MapArea의 조회를 연결한 CAreaDB 역할을 둔다. 원본 맵/지역 데이터를 복제하지 않는다. 신규 DB/테이블을 만들지 않는다.
2. raw safety tile과 effective combat zone을 분리한다. 5153에서 L1Character.getZoneType()은 -1이지만 SkillUsabilityPolicy는 raw isSafetyZone을 사용한다. 두 API를 무조건 하나의 safe boolean으로 치환하면 동작 변경이다. 기존 raw/effective 분류와 예외를 정확히 보존한다.
3. L1PcInstance.checkNonPvP의 Config.ALT_NONPVP 분기, targetpc 주인 해석, 같은 War 비교, 같은 성 영역+실시간 공성 여부를 그대로 보존한다. 세이프존의 공격 모션(실제 피해 없는 연출)도 유지. NC의 OnlyPvE 등 현재 없는 게임 규칙은 추가하지 않는다.
4. 지역의 정적 속성과 실시간 공성/맵 이벤트 상태 분리. 캐릭터 위치와 인스턴스의 소유 스레드 규칙 보존. 초기 구현은 기존 조회 직접 사용. 이후 실제 프로파일에서 필요하고 정확한 무효화 시점이 검증될 때만 CCreatureAreaMod 역할의 primitive 상태 캐시 고려. 이동, 순간이동, 사망/부활, 맵 변경, 접속, 인스턴스 재사용 및 맵/공성 상태 갱신에서 stale 값이 절대 남지 않도록 한다. 매 NPC마다 신규 객체를 달지 않는다.
5. 귀환/텔레포트의 mapId 101~110, 12852~12861, 1708~1709, 키 아이템 대체 분기, 아이템 900111 + ruler 조건, GM/자동화 구분을 현재 로직 그대로 유지. 아이템 소유/소모는 현재 트랜잭션 책임에 남긴다.
6. PK/사망 페널티, 지역별 상점 제한, 부활, 귀환, 기존 입퇴장 효과도 같은 방식으로 전수 대조하되 일치하지 않는 의미를 강제로 합치지 않는다. 현재 동작하는 기존 호출부의 메시지/패킷 순서 및 횟수 보존. 지역 숫자 하드코딩을 스크립트로 옮길 필요가 있더라도 해당 값/스코프가 입증된 경우만 별도 차수로 진행한다.

### 1.4 필수 검증

- 이전 실제 구현을 oracle로 고정하고 기존/신규 분기 결과 비교: 공격자/대상 지역 3×3, raw safety vs effective zone 5153, NPC/PC/관련 소환물, 혈맹 유무 및 전쟁 동일/상이, 공성 시작/종료, 다른 성, ALT_NONPVP, GM/자동화 조건.
- 스킬 종류별 세이프존/공성장 제한, 기존 메시지/전투 연출, 피해 적용/미적용 일치. 순간이동과 사망/부활의 이동 전후 및 인스턴스 변경, 지역 경계 왕복, 키 보유/미보유/대체 키, 제한 예외 등 실제 호출 경로 검증.
- 불필요한 지역 조회 반복 제거 전후의 CPU/alloc 측정. 기존 지오데이터·월드 AOI·NPC 이동 및 충돌 로직 회귀. 새 per-creature retained heap 증가가 없는지 확인. Java 21 전체 컴파일과 인게임 테스트 결과 제출.

## 2차 — CItemEquipCondition / CItemUseCondition: 아이템 조건 중앙화

### 2.1 NC 실제 코드

[ItemCondition.cpp](https://drive.google.com/open?id=1ITSIle6jX9pU1wrr2ZHpLm5Yw8Gy6YnN)에서 CItemEquipCondition::CanEquip은 CheckCommon 이후 변신 여부에 따라 CheckShapeShifted 또는 CheckPrivate로 분기하고, CItemUseCondition::CanUse는 CheckCommon && CheckPrivate를 사용한다. requiredlevel, level, classid, race, category, inzone, inzone_num, transformid, restart_point 등의 조건이 독립적으로 정의되고 GetConditionList에서 일부 조건 값을 제공한다. 이 조건 모델을 참고하되 C++의 가상 클래스/벡터 구조를 Java에 그대로 옮기지 않는다.

### 2.2 RKern 실제 코드

| 파일 (model/ 기준) | 분산 책임 |
|---|---|
| inventory/EquipRules.java:16~28 | 직업 제한, GM 직업 우회 |
| inventory/EquipRules.java:44~85 | 장비 프리셋 미래 장비 조합 사전 검사, 레벨/직업/변신 검사 |
| inventory/EquipRules.java:87~157,163~175 | 슬롯, 중복 옵션/등급, 방패·가더·양손, 변신 검사 |
| inventory/CUserEquipment.java:228~275 | 일반 장착 진입, 무기 레벨→직업 / 방어구 직업→레벨 검사, 장비 변경 게이트 및 DESPERADO |
| item/function/ItemActionAdmission.java:15~64 | 사망/공유 딜레이/제한 ID/개별 재사용 시간, ETC 레벨 및 직업 특례 |
| item/function/ItemActionService.java:16~57 | 퇴역 아이템/별도 처리/대상 선택 후 admission, ETC와 장비 실행 분기 |
| item/assembly/EquipmentOptionPresentation.java:210~214 | 기존 template min/max 및 writeLimitLevel(min, max==0?100:max) |

이미 EquipRules는 장착/프리셋의 직업 판정을 공유하고 있다. 기존 부분 통합을 버리지 않고 확장한다. 레벨 툴팁 writer도 이 보관본에 존재한다. 새 패킷이나 45 고정값을 전역 추가하지 않는다. 실제 개별 데이터 누락은 별도 장비 복원 보고서에서 처리한다.

### 2.3 구현 계약

- 공통 레벨/직업/변신/지역 등 판정에 대한 단일 조건 데이터와 primitive 검사 함수를 사용한다. CItemEquipCondition/CItemUseCondition 이름 또는 기존 EquipRules/ItemActionAdmission 역할 중복을 정리할 수 있는 최소 설계. 한 종류마다 클래스/객체/람다 생성 금지. 이미 L1Item에 있는 min/max와 직업 플래그를 그대로 이용하며, 필요한 기존 ID 특례만 로딩 시 스크립트/정적 테이블로 표현할 수 있다. 신규 기능 및 신규 조건을 임의로 적용하지 않는다.
- 일반 장착/해제, 프리셋의 미래 장비 세트 preflight, ETC 실행 순서를 유지한다. 무기 레벨→직업, 방어구 직업→레벨이라는 기존 거부 우선순위 및 메시지 유지. GM은 기존 ETC 레벨/직업별 예외와 EquipRules의 GM 직업 우회를 분리; 현재 일반 장착과 프리셋 레벨 검사에는 GM 우회가 없다. 동일 primitive 검사에 정책 인자를 사용하되 승인 조건을 바꾸지 않는다. ETC ID 40576/40577/40578의 기존 직업 특례와 SC_Paralysis 해제 패킷을 보존한다.
- 재사용 딜레이의 경계(remainingSeconds>=0), 금지 아이템, supplemental/retired path 및 ItemTargetDecoder의 순서를 바꾸지 않는다. 인벤토리 소유권/identity 재검사, tryBeginEquipmentChange/endEquipmentChange, DESPERADO 제한, 변신 장비 호환성 및 프리셋 원자성을 보존한다. 슬롯/조합 제약과 장비 효과 적용은 기존 인벤토리 책임이다.
- 실행부에서 검증한 동일 template 데이터로 툴팁 표시. 기존 native opcode/format 및 min/max 없음을 나타내는 wire 값은 실제 클라와 검증. 현재 0→100 표시 정책을 임의 변경하지 않는다. 조건 판정 자체는 툴팁 생성 과정에서 실행하거나 아이템 효과를 발동시키지 않는다.
- CacheD 저장·소모·강화·거래·창고·인벤토리 트랜잭션에는 변경을 가하지 않는다. 기존 장비 옵션/전투/아이템 효과도 건드리지 않는다. 스크립트 이관이 필요한 항목은 기존 loader와 재로딩 정책 재사용, 기존 설정·ID·값 보존 및 잘못된 설정의 부분 반영 금지.

### 2.4 필수 검증

- 모든 장비/ETC의 기존 min/max/class 조건 전수 대조, 0 및 min-1/min/max/max+1, GM/일반, 8직업, 변신, 장착 해제, 일반 장비/프리셋, 양손/방패/가더/슬레이어/슬롯 개방/중복 옵션과 귀걸이 등 경계 검증.
- 실패 결과 및 메시지의 우선순위·횟수, 재사용 시간, 기존 패킷, 인벤토리 및 장비 세트의 원상 복구 확인. 아이템 무소모/중복 소모 및 실패 후 텔레포트 락 잔류 없음.
- 변경 전후 전체 컴파일, 동일 입력 결과 비교, 실제 장비 스왑·소비 아이템 사용·재접속·툴팁 화면, hot path 할당률 측정. 구현 완료 후 실제 변경 파일, 삭제한 중복 검사, 유지해야 했던 특례, 검증 결과를 기록한다.

## 3. 작업 완료 기준

1차/2차 각각 기존 동작이 유지된 상태에서 판정 소유자가 하나로 정리되고 중복 구현이 제거되었는지 확인한다. 기존 API는 참조 전환에 필요한 동안 위임으로 유지 가능하다. 무조건적인 캐시/새 클래스/새 시스템 도입이 아니라 **지금 팩에 있는 기능을 한곳으로 모으는 것**이 목표다. 이번 보고서는 실제 보관 SRC와 LU4 일부 코드를 확인한 설계 지시이며, 전체 의존성 컴파일·런타임·동접 성능은 미검증이다.

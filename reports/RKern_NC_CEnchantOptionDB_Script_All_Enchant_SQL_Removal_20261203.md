# RKern — NC CEnchantOptionDB 기반 전체 강화 스크립트 통합 및 기존 강화 설정 DB 제거

작성: 2026-12-03 KST. 구현 지시서. 실제 production 수정 및 DROP TABLE 실행은 이번 커밋에서 하지 않는다.

## 1. 최종 목표 및 기준

일반 무기·방어구·안전 0/4/6·속성 강화·축복/장인/저주/보호/오림 주문서·스냅퍼/룸티스/문장/휘장 등 기존 강화 정책과 확률을 단일 `script/enchantOption.txt` 및 `CEnchantOptionDB`로 통합한다. 아이템 번호와 주문서 번호를 사용하고 공통 확률 프로필을 공유한다. 수치·대상 변경 시 Java 소스를 수정할 필요가 없어야 한다. 기존 강화 전용 SQL 설정 테이블, 쿼리, 로더, 중복 설정 및 호출부는 완전 이관 후 모두 제거한다.

- 최신 등록 누적 소스: [2026-12-02 inventory armor AC release](https://github.com/choeyeonggeol16-sketch/1234/releases/tag/rkern-20261202-inventory-armor-ac), 첨부 ZIP 커밋 99b97b80fcd1372d911cae7eff91211037faae76. 이 ZIP의 내부 소스는 이번 조사에서 직접 추출하지 못했다. 구현자는 이 최신 누적 ZIP 또는 더 최신 사용자 제공본을 사용한다.
- 실제 정적 참조 확인 기준: `rkern/latest-20261202-045007` @ 6be2842eb65b090fbd641ddb9e414ea7da482b96. 최신 ZIP의 변경 사항을 보존하며 아래 파일 및 호출부를 다시 확인한다.
- NC 기준: `luannbr/Open_LU4_L2OFF` @ abbb2e5f474d40cf12539a8e97fddc52474ed95e.
- 확률 참고 기준: [NC 공식 공개 페이지](https://probability.plaync.com/lineage/view?probCategoryId=670dd2a9d67dd52448ac1d6a) / [6Sword 2026-11-21 수집분](https://6sword.com/l1/probability). 이전 확률 보고서 [원문](https://github.com/choeyeonggeol16-sketch/1234/blob/052399df8771e404fc8e7d9e9f36b953e1666250/reports/RKern_Lineage1_Enchant_Probability_Reference_20261202.md)의 대표 표 및 상세 링크를 부록에 포함한다. 12월 3일 무기·방어구·속성·장신구 페이지를 다시 조회했다. 공식 동적 원문 전체 및 각 특수 장비 전수 확인은 미완료. L2 수치는 사용하지 않고 L1 대상 버전의 실제 정책과 공시를 대조한다.

## 2. NC 원본에서 확인한 구조

- [script/enchantOption.txt](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/script/enchantOption.txt#L439): 비어 있지 않은 성공률 배열을 지정한 블록 66개 확인. 예: bm_ring_of_fallen_angel의 최대 10, 성공률 {50,50,50,45,45,40,40,35,17,7}; bm_dragon_shirt의 최대 5, 성공률 {60,55,50,45,40}. 두 배열은 L2 사례이며 RKern에 이 확률을 적용하지 않는다.
- [ParserEnchantOption.y](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/ParserEnchantOption.y#L87-L211): 내부 이름을 g_ObjectDB.GetObjectByName으로 해석한 뒤 아이템 ClassID로 등록. 복수 아이템이 같은 정의를 공유 가능. [361~447](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/ParserEnchantOption.y#L361-L447)에서 최대 단계 및 정수 성공률 배열 파싱.
- [EnchantOption.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/EnchantOption.cpp#L275-L414): CEnchantOptionDB::Load가 ../Script/enchantOption.txt를 읽어 메모리에 적재한다. GetMaxEnchantLevel, GetEnchantSuccessRate가 아이템 ClassID와 현재 단계로 조회한다. 일반 장비는 내부 기본 공식과 배열, 예외 장비는 스크립트 성공률을 이용한다.
- [Item.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L2567-L2733): CItem::EnchantItem이 확률 및 최종 결과를 결정하고 CDB로 넘긴다. 성공, 하락, 초기화, 유지, 파괴 분기가 있다. [SkillFxFuncInstant.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SkillFxFuncInstant.cpp#L253-L335)의 일반/다단 강화 스킬 효과는 같은 강화 함수를 사용한다.
- [DB.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L4928-L4970): CDB::RequestEnchantItem/RequestEnchantItemFail은 결과와 소비 재료를 CacheD에 요청한다. [UserItem.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserItem.cpp#L3850-L3866)는 강화 중복 진입을 막고, [ReplyEnchantItem](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserItem.cpp#L9673-L9889)에서 응답 후 아이템/옵션/패킷을 갱신한다.

L1 적응: NC의 성공률 전용 정수 배열만 그대로 복제하면 0.9009%, 보호/유지/하락/파괴 및 다단 결과를 정확히 표현할 수 없다. 동일 역할 이름 CEnchantOptionDB를 사용하되 L1의 결과별 확률과 주문서·속성 구분을 포함하도록 확장한다. NC에서 일반 장비까지 전부 스크립트로 처리한다고 표현하지 않는다. RKern에서는 사용자 요구에 따라 공통 기본 확률도 스크립트로 이동한다.

## 3. 현재 RKern에서 확인한 제거 및 이관 대상

| 현재 SQL 설정 테이블 | 확인한 로더/호출부 | 이관 지시 |
|---|---|---|
| weapon_enchant_list | [WeaponEnchantInformationTable](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/datatables/WeaponEnchantInformationTable.java), [WeaponEnchantList](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/datatables/WeaponEnchantList.java) | 단계별 확률 가산/기존 단순 조회를 분석하여 신규 프로필로 이관 |
| armor_enchant_list | [ArmorEnchantInformationTable](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/datatables/ArmorEnchantInformationTable.java), [ArmorEnchantList](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/datatables/ArmorEnchantList.java) | 단계별 확률 및 별도 사용 경로 통합 |
| accessory_enchant_list | [AccessoryEnchantInformationTable](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/datatables/AccessoryEnchantInformationTable.java) | 장신구별 확률 가산 및 기본값 이관 |
| tb_enchanters | [ItemEnchanterLoader](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/enchant/ItemEnchanterLoader.java), [ItemEnchanter](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/enchant/ItemEnchanter.java) | 변환형 강화의 재료 수량·실패 소멸률·메시지 설정 이관 |
| tb_enchanties | [ItemEnchanteeLoader](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/enchant/ItemEnchanteeLoader.java), [ItemEnchantee](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/enchant/ItemEnchantee.java) | 대상 아이템/수량·보상 아이템/수량·성공률·성공/실패 효과·공지 설정 이관 |

기존 [WeaponEnchantChanceCalculation](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/function/WeaponEnchantChanceCalculation.java)은 Config의 단계별 기본값과 WeaponEnchantInformationTable의 값을 합산한다. [ArmorEnchantChanceCalculation](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/function/ArmorEnchantChanceCalculation.java)은 방어구 및 장신구 Config/테이블을 사용한다. 따라서 SQL chance 컬럼의 숫자를 최종 성공률로 무조건 복사하면 안 된다. 기존 판정 단위와 합산, 안전 구간, 보정, 단계 제한을 확인하여 최종 분포를 재구성한다.

[ItemEnchantSystemLoadManager](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/enchant/ItemEnchantSystemLoadManager.java)는 tb_enchanters/tb_enchanties를 따로 reload한다. 해당 GM 명령을 새 스크립트 reload로 대체하거나 구형 명령을 정리한다. 변환형 강화는 일반 강화 수치 변경과 별개다. 기존 ItemEnchanter.do_enchant의 거래 단위와 성공/실패/재료 소비/보상/효과 및 CacheD 트랜잭션을 유지한다. 같은 스크립트 안에서 별도 recipe 정의로 관리하되 단순 장비 단계 강화와 동작을 섞지 않는다.

추가 전수 조사: Config 및 properties에 남은 강화 확률(무기1~ 등), 스크립트/SQL, 시작 로더, GM 리로드, 각 주문서의 하드코딩 확률, [EnchantScrollActions](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/function/EnchantScrollActions.java), Weapon/ArmorEnchantScrollResolution, TargetRules, LevelLimits, [AttributeEnchantScrolls](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/function/AttributeEnchantScrolls.java), SpecialEnchantScrolls, EnchantmentItems 등 관련 참조 전부. 동료 스킬 강화·제작/랜덤 상자처럼 이름만 enchant인 독립 시스템은 장비 강화 대상인지 확인하고 독단적으로 삭제하지 않는다. 전체 DB 덤프 확인 전 위 5개 외 테이블이 없다고 단정하지 않는다.

## 4. 새 스크립트 설계 (제안 문법, 아직 구현 아님)

`script/enchantOption.txt` UTF-8, 주석 지원, item/scroll은 실제 RKern 숫자 ID. 아래 대문자 ID 기호는 설명용 자리표시자이며 실행 파일에 그대로 넣지 않는다. 예시 row는 앞선 공개 자료의 대표값이다. 실제 모든 구간과 아이템 ID를 최신 DB/템플릿과 대조해 완성한다.

```text
// 공통 프로필 예: 일반 무기 안전 6
enchant_profile_begin
    profile = weapon_safe6_normal
    mode = equipment
    safe_enchant = 6
    scroll = {NORMAL_WEAPON_SCROLL_ID}
    // 현재 단계 / 결과별 확률(%)
    row = {0; plus1=100}
    // 1~5도 각 단계 정의 또는 검증된 범위 문법 사용
    row = {6; plus1=33.3333; destroy=66.6667}
    row = {7; plus1=33.3333; destroy=66.6667}
    row = {8; plus1=33.3333; destroy=66.6667}
    row = {9; plus1=0.9009; keep=32.4324; destroy=66.6667}
enchant_profile_end

// 특수 장비는 동일 프로필 공유
enchant_option_begin
    item = {SNAPPER_HP_RING_ID; OTHER_VERIFIED_SAME_RULE_ITEM_ID}
    profile = snapper_pandora_normal
enchant_option_end

// 속성 단계는 일반 인챈트 단계와 별도
enchant_profile_begin
    profile = attribute_normal
    mode = attribute
    scroll = {FIRE_SCROLL_ID; WATER_SCROLL_ID; EARTH_SCROLL_ID; WIND_SCROLL_ID}
    enchant_max_level = 5
    row = {0; plus1=30; keep=70}
    row = {1; plus1=10; keep=90}
    row = {2; plus1=5; keep=95}
    row = {3; plus1=5; keep=95}
    row = {4; plus1=5; keep=95}
enchant_profile_end
```

- 위 코드의 weapon profile은 일부 행만 설명한 예시이며 배포 가능한 완성 데이터가 아니다. 최대 강화, 최소 허용 단계, 음수 강화 허용, 축복 상태, 장비 타입 및 재질, 각인, 일반 강화 단계별 속성 최대치, 주문서 종류, 예외 규칙을 실제 정책대로 명시한다.
- 프로필에는 +1/+2/+3, 유지, -1/-N, 0 초기화, 파괴 등 상호 배타적인 결과와 확률을 저장한다. max 제한에 걸리는 결과를 임의 cap으로 바꾸지 않는다. 스크립트에서 허용 대상과 단계 제한을 명시한다.
- item ID 특수 프로필 우선, 해당 주문서/상태/단계의 정확한 규칙 매칭 다음, 검증된 공통 분류 프로필만 fallback. 대상 미등록, 지원되지 않는 주문서, 중복/충돌 규칙, 누락 단계는 소비 없이 실패 처리한다. 보호 주문서가 일반 주문서로 fallback되지 않도록 한다.
- 변환형 강화 recipe에는 주문서/대상/보상 ID, 수량, 성공·실패·대상 소멸의 결합 분포, 메시지 및 effect 설정, 공지 여부를 보존한다.
- 기존 EquipmentEnchantOptions의 장착 스탯 계산, AC 툴팁 및 강화 레벨에 따른 실제 능력치 보너스는 삭제하지 않는다. 관련 SQL 설정이 정말 강화 전용이라면 동일한 스크립트에 option 섹션으로 이관하고 모든 스탯 호출부를 연결한다. 일반 item template과 공용 능력치 데이터는 유지한다.

## 5. Java 21 구현 및 실행 정책

`CEnchantOptionDB` 단일 로더·조회부를 기존 item/enchant 패키지에 둔다. 필요한 기존 공통 강화 실행부를 통합하고 나머지 호출부를 교체한다. CItem::EnchantItem의 역할은 현재 RKern의 실제 강화 실행부에 대응시킨다. 이름을 맞추기 위한 무분별한 클래스 추가나 L1ItemInstance 전체 리네임 금지. 장비 분류마다 클래스 하나씩 만들지 않는다.

서버 로딩 시 한 번만 스크립트 문법·ID·프로필·확률을 검증하고 메모리 테이블을 구축한다. 동일 프로필은 공유한다. 기존 primitive map 또는 정렬된 정수 ID/offset 배열을 우선 이용하고 결과 확률은 int 누적 구간으로 압축한다. item ID의 최대값이 큰 경우 무조건 거대한 직접 배열을 할당하지 않는다. 장비 인스턴스에 확률표 복제나 전용 참조 필드를 추가하지 않는다. 강화 요청 시 문자열 파싱, SQL, 임시 컬렉션, boxing, 결과 객체 할당, 신규 스레드/큐가 없어야 한다. 진단 로그 문자열 생성은 해당 경로에만 둔다.

확률 정밀도: 1%를 10,000단위로, 100%를 1,000,000단위로 표현하는 정수 fixed-point를 기본 후보로 사용한다. 0.9009%=9009단위, 0.0001%=1단위. 더 작은 공시 값이 확인되면 모든 대상의 실제 정밀도를 충족하도록 분모/타입을 정하고 silent truncation 금지. 로딩 시에만 정확한 decimal 변환 사용. 모든 행의 합은 정확히 100%여야 하며, 원자료 반올림 오차는 명시적으로 추적·검증한 경우만 정규화한다. 실행 시 GameRandom.nextInt(1_000_000) 등 기존 unbiased 범위 난수를 사용해 누적 구간으로 결과 하나를 선택한다. 기존 동적 보정/GM 정책도 별도 검증하고 확률 중복 가산 금지. NC의 다단 상승량 별도 RNG 구조와 달리 L1 공개 결과 분포를 재현하는 설계임을 명시한다.

리로드는 완성된 불변 스냅샷을 검증 후 원자적으로 교체한다. 파싱 실패·ID 누락·확률 오류·중복 정의에서는 기존 정상 스냅샷을 유지하고 실패 로그를 남긴다. 시전/강화 1건은 일관된 스냅샷을 사용한다. 시작 시 유효한 설정이 없으면 해당 강화 서비스의 사용을 막고 원인을 명확히 기록한다. 정상 SQL fallback을 상시 유지해 이중 설정이 되지 않게 한다.

## 6. 기존 인챈트 DB 및 코드 삭제 — 사용자 요청 필수

**완전 이관 후 기존 인챈트 전용 DB 설정 테이블을 삭제한다.** 위 5개를 최소 조사 대상으로 삼고, 최신 실제 DB에서 다른 강화 전용 설정 테이블을 전수 확인한다. 소스에서 SQL 호출, 구 로더, Config 중복 수치, GM reload, 스키마 설치 SQL, 문서 및 참조부까지 정리한다. deprecated wrapper, 미사용 로더, 중복 확률 설정을 남기지 않는다.

1. 최신 운영 DB의 실제 DDL/행과 기존 Config를 백업·추출하고 모든 설정을 신규 스크립트에 손실 없이 변환한다. 누락, 중복, 0/NULL 의미, 퍼센트 단위, 가산 규칙 및 아이템/주문서 ID 정합성을 검사한다.
2. 기존 확률을 이관한 동등성 테스트와 공식 L1 수치로 갱신할 차이표를 분리 제출한다. 사용자 요청의 목표 확률은 부록 공시 자료이며, 시대별/특수 예외의 미확인 수치는 별도 표시한다.
3. 새 스크립트만으로 서버가 시작되고 모든 강화 기능이 정상 동작하며 구 테이블에 대한 실행 참조 0건임을 검증한다.
4. 위 조건을 충족하면 최신 DB 구조에 맞는 실제 마이그레이션 SQL을 제공한다. 확인된 강화 설정 테이블만 DROP하고 기존 설치/초기화 스키마에서도 정의를 삭제한다. 의존하는 view, trigger, foreign key, procedure와 다른 기능 여부를 먼저 확인한다. 마이그레이션 전 백업 및 rollback 경로를 제공한다. production DB에 직접 파괴적 DDL을 실행하는 것이 이번 보고서의 목적은 아니다.

**절대로 삭제하지 않을 데이터:** 캐릭터/창고/거래 등 아이템 인스턴스의 실제 enchant level, attribute enchant, bless, DBID 및 저장 컬럼, 아이템 템플릿 ID/기본 스탯, CacheD receipt/거래 로그/장애 복구 데이터. 사용자가 삭제 요청한 것은 기존 강화 설정 DB이며 보유 아이템의 실제 강화 상태를 날리라는 뜻이 아니다. 공용 스탯/강화 옵션 데이터의 의미도 이관 전에 확인한다.

## 7. 기존 트랜잭션 및 검증

강화 성공, 유지, 하락, 파괴, 변환형 보상 모두 기존 L1InventoryTransaction/ItemReceiptOperations/CacheD 경로를 유지한다. 검증·난수 판정·주문서/보조 재료 소비·대상 아이템 수정/삭제·보상 및 장착 상태 갱신의 안전성을 보장한다. 중복 요청, ACK 유실, 재시작에서 재추첨하거나 중복 지급·파괴하지 않는다. COMMIT 확정 이후 성공 메시지, 효과, 공지 및 능력치/인벤토리 패킷을 일관되게 처리한다. 현재 코드의 실질 실행 순서와 복구 계약을 먼저 분석한다. 강화와 무관한 네트워크·NPC·일반 DB는 변경하지 않는다.

필수 완료 조건:
- 최신 소스 및 실제 DB 전수 조사, 실제 item/scroll ID와 확률 출처 대응표. 모든 장비 유형과 지원되는 주문서 적용.
- 단계·확률 경계 전수 검증, 합계, +1/+2/+3, 유지/하락/파괴, 속성 변경·상한, 최대 단계, 특수 재질, 보호, 오림, 변환형 강화, 재료 부족, 장착 상태, 잘못된 ID, 동시 요청, 재시전, 실패 reload. 0%와 100% 경계 정확성.
- 기존 공통 확률 및 새로운 공식 확률의 차이, 명시적 변경 승인 범위 확인. 모든 유효 구간에서 결정론적 경계 시험 및 희귀 확률에 충분한 통계 시험.
- 전체 Java 21 컴파일, 실제 DB/CacheD rollback·ACK loss·재시작·재로그인, 실제 클라이언트 강화 결과·스탯·툴팁·패킷. 기존 DB 삭제 후 서버 초기화와 리로드.
- 최종 제공물: 최신 누적 전체 SRC와 스크립트, 실제 DB 변경 SQL 및 검증 보고서를 필요한 형태로 단일 배포 ZIP에 포함. 기존 인챈트 설정 DB 및 구형 코드 제거 목록을 제출한다.

이번 커밋은 NC 원본과 이전 공개 확률 보고서, 확인 가능한 RKern 브랜치의 SQL 로더/계산 코드를 대조한 설계 문서다. 최신 누적 ZIP 내부 및 최신 DB 덤프는 아직 직접 검사하지 않았으며, 실제 ID 매핑·스크립트 구현·삭제 SQL·전체 컴파일·인게임 및 DB 검증은 수행하지 않았다.

## 부록 — 앞서 조사한 리니지1 강화 확률표

출처는 6Sword의 2026-11-21 공시 수집분이다. 아래 표는 이전 보고서의 대표값으로, 공식 원문 및 전체 예외 행과 대상 버전을 다시 대조한 후 적용한다. 특히 원표의 반올림을 직접 확인하며 본문 예시만으로 전 구간을 구현하지 않는다.

### 부록 1. 일반 무기·방어구 강화

일반 무기/갑옷 마법 주문서의 대표 계열별 +1 성공률(%). 안전 수치는 아이템별로 확인한다. +9부터 유지/파괴 결과를 별도로 판정하는 구간이 있다.

| 이전 → 이후 | 일반 무기 안전 6 | 일반 방어구 안전 4 | 요정 방어구 안전 6 | 특수 재질 무기 안전 0 | 특수 재질 방어구 안전 0 |
|---|---:|---:|---:|---:|---:|
| 0→1 | 100 | 100 | 100 | 33.3333 | 50 |
| 1→2 | 100 | 100 | 100 | 33.3333 | 33.3333 |
| 2→3 | 100 | 100 | 100 | 33.3333 | 25 |
| 3→4 | 100 | 100 | 100 | 33.3333 | 20 |
| 4→5 | 100 | 25 | 100 | 33.3333 | 16.6667 |
| 5→6 | 100 | 20 | 100 | 33.3333 | 14.2857 |
| 6→7 | 33.3333 | 16.6667 | 16.6667 | 33.3333 | 12.5 |
| 7→8 | 33.3333 | 14.2857 | 14.2857 | 33.3333 | 11.1111 |
| 8→9 | 33.3333 | 12.5 | 12.5 | 33.3333 | 10 |
| 9→10 | 0.9009 | 0.3003 | 0.3003 | 0.9009 | 0.2457 |

특수 재질의 예: 뼈, 드라니움, 블랙미스릴. 일반적인 위험 구간에서는 성공하지 못하면 파괴된다. 아래 고강화 예외와 아이템별 규칙을 적용해야 한다.

+9 일반 주문서 결과별 대표 확률(%):

| 장비 계열 | +1 | 유지 | 파괴 |
|---|---:|---:|---:|
| 일반 무기 | 0.9009 | 32.4324 | 66.6667 |
| 일반/요정 방어구 | 0.3003 | 10.8108 | 88.8889 |
| 특수 재질 방어구 | 0.2457 | 8.8452 | 90.9091 |

앞선 대화의 안전 0 방어구 +9→+10 수치 0.2439%는 잘못된 값으로, 0.2457%로 정정한다. 0.2439%는 일반 방어구 +10→+11의 성공률이다.

축복받은 일반 재질 무기 주문서 예시:
- +0~+2: +1/+2/+3 각각 약 1/3.
- +3~+5: +1/+2 각각 50%.
- +6~+8: +1 성공 33.3333%, 나머지 파괴.
- +9: +1 성공 3.3333%, 유지 30%, 파괴 66.6667%.
- 장인의 무기 마법 주문서: 일반 재질 +9 대상 예시, +10 성공 5%, 유지 95%.

일반/축복 주문서의 높은 강화 구간(+10 이상), 방어구의 장인 주문서, 특수 재질 및 별도 아이템 예외는 원표의 행별 결과를 참조한다. 안전 범위를 넘는 축복 주문서의 다단 상승을 임의 차단하지 않는다(예: 일반 무기 +5→+7).

자료: [무기 일반](https://6sword.com/l1/probability/p10), [방어구](https://6sword.com/l1/probability/p12).

### 부록 2. 무기 속성 강화

일반 풍령/수령/지령/화령 주문서 공통 공개값(%):

| 이전 → 이후 | 성공 | 유지 |
|---|---:|---:|
| 0→1 | 30 | 70 |
| 1→2 | 10 | 90 |
| 2→3 | 5 | 95 |
| 3→4 | 5 | 95 |
| 4→5 | 5 | 95 |

일반 실패는 무기 파괴가 아니라 현재 속성 단계 유지다. 기사단용 주문서 및 별도 효과 주문서도 분리 확인한다. 무기 일반 강화 단계/등급에 따라 속성 상한이 다르고, 전설·신화 등의 예외도 있다. 공시 안내의 +8 무기처럼 명시가 불완전한 구간을 임의 추정하여 채우지 않는다. RKern의 속성 인코딩 및 기존 속성 변경 규칙을 보존하면서 대상 버전의 상한을 확인한다.

자료: [속성 강화](https://6sword.com/l1/probability/p11).

### 부록 3. 스냅퍼·룸티스·문장·휘장

판도라 강화 주문서, 일반 계열 대표 아이템의 +1 성공률(%). 표에 명시된 일반 강화 실패는 파괴.

| 이전 → 이후 | 스냅퍼 체력 반지 | 룸티스 푸른빛 귀걸이 | 투사의 문장 | 투사의 휘장 |
|---|---:|---:|---:|---:|
| 0→1 | 70 | 70 | 65 | 70 |
| 1→2 | 65 | 65 | 60 | 65 |
| 2→3 | 44 | 44 | 39 | 44 |
| 3→4 | 39 | 39 | 34 | 39 |
| 4→5 | 32 | 32 | 30 | 32 |
| 5→6 | 24 | 24 | 22.5 | 24 |
| 6→7 | 16 | 16 | 15.5 | 14 |
| 7→8 | 8 | 8 | 8 | 8 |
| 8→9 | 8 | 8 | — | — |

문장/휘장의 수호 계열, 축복 장비, 각인 장비, 특수 반지 및 다른 주문서는 각각 적용 대상 표를 확인한다. —는 위 대표 표에 없는 구간이라는 뜻이며 전체 장비의 강화 상한을 단정하지 않는다.

판도라 보호 주문서 예시(일반 스냅퍼 체력 반지): +0~+8에서 +1 성공률은 순서대로 70, 60, 44, 10, 5, 3, 0.3, 0.03, 0.02%. 나머지는 유지. 일반 강화 주문서 확률과 같다고 가정하면 안 된다.

자료: [스냅퍼](https://6sword.com/l1/probability/p16), [룸티스](https://6sword.com/l1/probability/p14), [문장](https://6sword.com/l1/probability/p18), [휘장](https://6sword.com/l1/probability/p19).

### 부록 4. 일반 장신구·오림

공시 표의 대표 아이템인 멸마의 반지 기준(%). 전체 일반 장신구가 동일하다고 단정하지 않는다.

| 이전 → 이후 | 일반/오림/축복 오림 +1 성공 | 일반 주문서 파괴 | 일반 오림 유지 | 일반 오림 -1 | 축복 오림 유지 |
|---|---:|---:|---:|---:|---:|
| 0→1 | 45 | 55 | 55 | 0 | 55 |
| 1→2 | 40 | 60 | 58 | 2 | 60 |
| 2→3 | 30 | 70 | 67 | 3 | 70 |
| 3→4 | 20 | 80 | 75 | 5 | 80 |
| 4→5 | 10 | 90 | 75 | 15 | 90 |
| 5→6 | 4 | 96 | 75 | 21 | 96 |
| 6→7 | 2 | 98 | 75 | 23 | 98 |
| 7→8 | 1 | 99 | 75 | 24 | 99 |
| 8→9 | 0.2 | 99.8 | 75 | 24.8 | 99.8 |
| 9→10 | 0.1 | 99.9 | 75 | 24.9 | 99.9 |

케플리샤의 장신구 마법 주문서도 별도 주문서 조건을 확인한다. 이벤트 오림 주문서를 일반 오림 표와 혼용하지 않는다.

자료: [장신구/오림](https://6sword.com/l1/probability/p13).

### 부록 5. 전체 강화 자료 탐색 목록

아래는 공시 목차에 존재하는 강화 분류의 상세 자료 링크이다. 모든 개별 아이템/주문서 행을 이 보고서에 전사한 것은 아니며, 후속 작업에서 해당 표를 기준으로 실제 대상 아이템 ID를 매핑한다.

| 강화 분류 | 상세 원표 |
|---|---|
| 무기 일반/안전 0/축복/장인/특수 무기 | [p10](https://6sword.com/l1/probability/p10) |
| 무기 속성 및 기사단 주문서 | [p11](https://6sword.com/l1/probability/p11) |
| 일반·요정·특수 재질 방어구 및 주문서 | [p12](https://6sword.com/l1/probability/p12) |
| 일반 장신구 및 오림 | [p13](https://6sword.com/l1/probability/p13) |
| 룸티스 귀걸이 | [p14](https://6sword.com/l1/probability/p14) |
| 수호 귀걸이 | [p15](https://6sword.com/l1/probability/p15) |
| 스냅퍼 반지 | [p16](https://6sword.com/l1/probability/p16) |
| 수호 반지 | [p17](https://6sword.com/l1/probability/p17) |
| 문장 | [p18](https://6sword.com/l1/probability/p18) |
| 휘장 | [p19](https://6sword.com/l1/probability/p19) |
| 펜던트 | [p20](https://6sword.com/l1/probability/p20) |
| 팔찌 | [p21](https://6sword.com/l1/probability/p21) |
| 용의 티셔츠 | [p22](https://6sword.com/l1/probability/p22) |
| 드래곤의 티셔츠 | [p23](https://6sword.com/l1/probability/p23) |
| 완갑 | [p24](https://6sword.com/l1/probability/p24) |

별도 안전 강화 자료: [확률 공개 목차의 안전 강화 항목](https://6sword.com/l1/probability#)에서 드래곤/전설/신화 무기, 드래곤/전설 방어구 및 각 BM 장비의 안전 강화 자료를 확인한다. 예시 [드래곤 무기](https://6sword.com/l1/probability/p25), [스냅퍼 안전 강화](https://6sword.com/l1/probability/p32). 현재 공시 목차의 안전 강화는 각종 보호·보정 정책을 포함할 수 있으므로 일반 재질의 안전 인챈트 수치와 동일한 개념이라고 간주하지 않는다.

프로모션·이벤트·제련석·세공석은 일반 강화와 별도 분류. 기간, 아이템 적용 범위, 주문서 조건을 확인한다.



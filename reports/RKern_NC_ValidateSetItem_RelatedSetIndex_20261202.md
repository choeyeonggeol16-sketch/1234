# RKern / NC ValidateSetItem — 장비 변경 시 관련 세트만 검증

- 작성일: 2026-12-02 KST
- RKern 대조 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 범위: CSetItem 공통 정의 검색과 CUserEquipment의 세트 검증. 장비 착용/해제 스킬 발동 통합은 사용자 요청에 따라 제외한다.
- 최우선: 기존 세트 효과·변신·스탯·패킷 및 장비 동작 완전 보존. 실제 성능/메모리 개선 검증 후 채택.

## 1. 실제 코드

- [CUserEquipment.java 1271~1344](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L1271-L1344): validateSetItem은 일반/변신 세트 전체 정의 순회 후 containsItem 검사. 구성품이 아니더라도 mainItemId가 일치하면 표시 갱신. 활성 세트 여부, isValid, 반지 중복 조건, 효과 적용/제거, 변신, 에바 아이콘, 세트 표시 순서를 처리한다.
- [CSetItem.java 18~114](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/CSetItem.java#L18-L114): 공통 정의 1회 로드, regular/polymorph 목록 및 byMainItem 툴팁 인덱스 보유.
- [CSetItem.java 145~181](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/CSetItem.java#L145-L181): 구성품 장착 여부, 중복 반지, 변신 조건.
- [NC Creature.h 2213~2223](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L2213-L2223): ValidateSetItem(SlotType), _ValidateSetItemOnEquipItem, _ValidateSetItemOnUnequipItem, ValidateNewSetItem, ValidateShapeShiftedSetItem의 역할 분리 확인.
- NC가 아래와 동일한 역인덱스를 사용한다는 증거는 확보하지 않았다. NC의 세트 검증 역할을 참고하되 공통 역인덱스는 Java/RKern에 맞춘 최적화다.

## 2. 구현 지시

1. 기존 CSetItem과 CUserEquipment를 유지한다. NC 명칭에 맞춰 validateSetItem을 ValidateSetItem으로 정리하고 모든 호출부를 연결한다. 신규 매니저/래퍼 클래스나 위임 계층을 만들지 않는다. 전체 소스에서 이름 충돌 및 참조 확인.
2. CSetItem.loadSets에서 장비 ID → 관련 세트 정의 배열/범위를 공통으로 구성한다. regular/polymorph를 구분하고 기존 전체 정의의 로딩 순서를 유지한다. 기존 byMainItem 툴팁 인덱스는 재사용하거나 역할을 안전하게 통합하되 툴팁 의미를 변경하지 않는다.
3. 관련 세트는 구성품 포함 또는 mainItemId 일치의 합집합이다. 구성품 반복 ID가 있어도 세트 정의는 원래 목록에서 등장하는 횟수만큼 처리한다. 서로 다른 세트 정의 객체를 임의로 동일 세트로 병합하지 않는다. mainItemId만 일치하는 경우 기존 refreshSetItemDisplay 분기를 그대로 실행한다.
4. 관련 세트가 없는 장비는 전체 정의 검색 없이 종료한다. 관련 세트는 기존 순서대로 처리하고 containsItem 분기, activeSets 검사, isValid, 반지 중복, 일반/변신 구분을 보존한다. 구성품 여부를 사전 인덱스에 표현할 경우에도 기존 분기와 동일해야 한다.
5. 공통 primitive 인덱스와 CSetItem 참조 배열을 우선 사용한다. 후보 A는 기존 primitive map을 이용하는 단순 공통 인덱스, 후보 B는 sorted int[] + offsets + CSetItem[] 평탄 인덱스. 실제 정의 분포로 메모리와 조회 비용 비교 후 채택. 플레이어마다 별도 map, index, bitset, 배열을 추가하지 않는다. 장비 변경마다 임시 목록/배열/iterator/boxing/lambda 할당 금지. 공통 빈 배열/범위 재사용.
6. 기존 activeSets는 유지한다. 사용되지 않는 상태를 제거할 때도 변신 source identity, 활성 세트 순서 및 기존 reentrant 처리 의미를 보존한다. 신규 락·큐·스레드·타이머 금지.
7. 세트 효과는 원래 applyEffects의 HP/MP/AC/MR/스탯/저항 적용 순서 그대로 실행. 일반 장비, 세트 변신 및 변신 출처 이전, 에바 아이콘, main item 표시 및 SC_ItemStatus 순서를 바꾸지 않는다. 기존 장착/해제 트랜잭션, 복구 및 실패 처리도 그대로 사용한다.

## 3. 검증 조건

- 기존/개선판에서 해당 장비의 검사 대상 세트 identity 및 순서 비교. 일반/변신, 구성품 없음, mainItemId만 일치, 여러 세트 공유, 중복 구성품, 동일 ID 반지 여러 개, 활성/비활성 전이, 동일 main ID의 여러 정의.
- 모든 장비 슬롯, 양손/쌍수, 반지, 장비 프리셋 교체, 로그인 restore, 직업 변경, 강화 및 변신, 에바 장비/버프 중첩, 세트 효과 재진입, 제거/롤백, 종료/재접속. 스탯, HP/MP, 패킷, 활성 세트 및 변신 출처 원본과 일치.
- 기존 세트 툴팁 바이트 및 main-set 표시 갱신 결과 비교. 세트 로딩 시 오류 처리 및 정의 순서 보존.
- 최신 전체 Java 21 의존성 타입 컴파일 및 참조 검사. 실제 장착/해제·게임 회귀. 원본/A/B 동일 조건 5회 이상: 세트 정의 수/관련 세트 수 분포, 무관 장비/일반/중첩 세트, equip/unequip CPU/op, allocation/op, 전체 정의 상주 메모리 및 캐릭터당 메모리. 개선이 미미하거나 기존 기능이 변하면 채택하지 않는다.

## 4. 결과물 제한

실제 최신 소스에서 동일 문제가 남아 있는지 재확인 후 필요한 CSetItem/CUserEquipment 및 이름 변경 참조만 수정한다. 장비 발동 스킬 통합(이전 추천 2번), 네트워크, DB, 전투/스킬 전반의 개편은 범위에서 제외. 이번 문서는 소스 확인 기반 구현 지시이며 실제 코드 수정, 전체 컴파일, 성능 실측 및 게임 시험은 아직 하지 않았다.

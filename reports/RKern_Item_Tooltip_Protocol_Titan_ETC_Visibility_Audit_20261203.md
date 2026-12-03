# RKern — 아이템 옵션 정식 클라이언트 표기 복원 / 타이탄·ETC 툴팁 전수 감사

작성일: 2026-12-03 KST. 사용자 최종 요구: **마법 치명타, 리덕션 무시, 근거리·원거리 치명타, 타이탄 계열 발동 구간 등 클라이언트에 정식 옵션 번호가 존재하는 항목은 문자열 설명으로 표시하지 않는다. ItemPresentOutStream의 실제 숫자 opcode와 정확한 payload 폭으로 구현한다. ETC 아이템도 인형에 한정하지 않고 실제 옵션을 정식 표기로 복원한다.** 이번 커밋은 구현 담당자에게 전달할 보고서만 추가한다.

연계: [2018 집행급 무기 8종/텍스트 옵션표 감사](https://github.com/choeyeonggeol16-sketch/1234/blob/7ae70163662f9450e1e4712b46d03ab5ad4a33f2/reports/RKern_Lineage_2018_Legendary_Weapons_8_Equipment_Script_Audit_20261203.md).
기준: [2035cb79](https://github.com/choeyeonggeol16-sketch/1234/tree/2035cb798e4b71a479623a952c5de031ca4caa40)의 실제 관련 소스와 사용자가 첨부한 ItemPresentOutStream.java 텍스트를 읽었다. 통합 최신본이 갱신되면 새 기준으로 재대조한다. 운영 클라이언트 디코더 및 실제 인게임 패킷은 아직 검증하지 않았다.

## 1. 정식 옵션 opcode 계약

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

### 출력 정책 — 반드시 지킬 것

- 위 정식 옵션을 writeText(39)나 writeS("마법 치명타 +N")와 같은 임의 문자열로 대체하지 않는다. 장비와 ETC 모두 동일 원칙. 문자 인코딩/색상 코드로 수치를 흉내 내지 않는다. 정식 번호/폭의 실제 패킷 바이트를 검사한다.
- 별도 설명, 아이템 사용법, 고유 마법명(opcode73/74), 정식 숫자 번호가 확인되지 않는 옵션의 설명은 기존 방식 유지. ER/DG 등은 실제 클라 지원 번호가 확인된 뒤만 숫자화한다. 번호를 추측하거나 다른 옵션의 번호를 재사용하지 않는다.
- writePositiveC/H/D는 0 이하를 생략하지만 상한 검증은 하지 않는다. 실제 클라 signed/unsigned 및 수치 단위를 검증하고 정의 단계에서 잘못된 값은 거부한다. 0/음수/표현 불가능 범위를 검증 없이 byte 절삭, 잘못된 양수, 가짜 opcode, 문자열 대체 또는 조용한 누락으로 처리하지 않는다. 실제 지원 범위를 넘는 값의 처리 방안은 클라 검증 후 결정한다.
- writeAddWeightPer도 opcode65를 쓰지만 물약 회복과 payload 폭이 다르므로 원본 디코더 확인 전 임의 변경 금지. 특수 writeAddStun의 writeH(0x521)도 그대로 유지. 문자열이 필요한 경우 기존 MS949/종단 형식 유지.

## 2. 실제 장비 툴팁 연결 감사

[EquipmentOptionPresentation.java L22~64](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L22-L64)는 이미 MAGIC_CRITICAL(50,2), REDUCTION_IGNORE(97,1), BOW_CRITICAL(99,1), MELEE_CRITICAL(100,1), MAGIC_DODGE(89,4), 특수 적중/내성을 별도 Line으로 매핑한다. ItemStat.WType.NONE만 보고 전부 미표기라고 단정하지 않는다.

그러나 아래 문제를 직접 확인했다.

1. [L45/L254](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L246-L266): MAGIC_CRITICAL_RATE만 정식 마법 치명타 Line에 들어가고 BASE_MAGIC_CRITICAL은 writeStatText("기본 마법 치명타", ...)로 별도 텍스트 출력된다. 사용자 요구와 충돌한다. 두 누적 필드의 실제 공격 기여와 Config.CHARACTER_MAGICCRI_RATE를 구분하여 해당 아이템 단독의 실제 마법 치명타 기여를 한 번 정식 opcode50으로 표시한다. 키링크/일반 마법에서 효과가 달라지면 실행 의미를 먼저 검증하고 표시를 날조하지 않는다. 단순 두 필드 숫자 합산 금지. 기존 집행급 보고서의 실제 키링크 적용 누락 감사와 연계.
2. [L125~133](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L125-L133): Line.write는 유효 범위의 양수만 writeNumericOption으로 쓰고, 그 밖의 값은 full에서 writeText(label + signed(value))로 대체한다. 이 분기를 검토하여 정식 옵션에 문자열 대체가 발생하지 않게 한다. 실제 리덕션 무시가 텍스트로 보이는 경우 해당 값/registry tooltipText/클라 decoding/전송 경로 중 원인이 무엇인지 패킷으로 확인한다. 현재 정상 양수의 REDUCTION_IGNORE Line 자체는 이미 opcode97이므로 무조건 없애거나 이중 추가할 필요 없다.
3. [L159~194](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L159-L194): 기본+EquipmentEnchantOptions.collectTooltipModifiers+ItemEffectRegistry.collectModifiers가 합산되는 기존 구조를 유지한다. equipment-base.txt와 equipment-options.txt의 실제 장착 기여가 동일 출력 정의로 이어져야 한다. 기존 registry의 설명 텍스트에 같은 정식 옵션이 중복 포함되어 있으면 해당 중복 문구만 제거한다.
4. [L196~218](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java#L196-L218): 무기 강화값 표시와 실제 강화당 +2 피해가 일치하는지 앞 보고서와 함께 검증한다. opcode2와 opcode107의 실제 클라이언트 처리 의미를 검증하고 강화 표시를 두 배로 바꾸거나 보너스를 두 번 표시하지 않는다.
5. HP/MP 흡수 및 확률 DR/발동 피해/포우/타이탄 등 기존 writer가 있는 실제 옵션은 등록된 실행 정의로부터 추가 출력한다. 아이템 이름이나 설명 텍스트에만 존재하는 비활성 효과는 활성 옵션이라고 표시하지 않는다. 사용자 제외 이블 트릭/크로노스 흡수/붉은 이도류 홀드는 복원하지 않는다.

### 2.1 타이탄 락·블릿·매직 구간

[ItemPresentOutStream.writeaTitan](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/utils/ItemPresentOutStream.java#L556-L559)는 opcode102 + 1바이트를 기록한다. 현재 EquipmentOptionPresentation의 Line/writeEquipment/writeDetails에는 해당 출력 호출이 없다.

[TitanProcEngine.java L20~55](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/character/combat/titan/TitanProcEngine.java#L20-L55)는 202014 장착 개수에 따라 1개 +5, 2개 이상 +10을 HP 임계값에 더한다. 변수명 RING_ITEM_ID/ringBonus는 실제 무기 의미와 다르지만 이번 표시 작업에서 불필요한 실행 구조 변경 금지.

- 타이탄의 분노(202014) 아이템 단독 기여는 writeaTitan(5), 16진수 66 05로 표기한다. 일반 발동 확률 +5%가 아닌 **HP 발동 구간 +5%p**다.
- 두 자루 합계, 라이징, 현재 HP를 개별 무기 툴팁에 넣지 않는다. 기존 실행 정의의 단일 공유 상수/데이터를 재사용한다. variant 및 다른 옵션은 실제 발동 계약을 확인한 뒤 표시한다.
- 2018 기준 뱀파이어 인형 구간 제거 등 기존 밸런스 지시 유지. 인형 정상 표기와 타이탄 실제 반격/촉매/피해/임계 실행은 보존한다.

## 3. ETC 옵션 누락 — 실제 경로와 해결 범위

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

### 3.1 ETC 텍스트 스크립트와 정식 숫자 출력

[etc-item-tooltips.txt](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/script/etc-item-tooltips.txt)는 읽어서 집계한 결과 343개 규칙, 283개 서로 다른 ID를 포함한다. BEFORE_DOLL 113, BEFORE_POTENTIAL 211, DETAIL 15, BRIEF 4. BRIEF는 특수 구분 텍스트용 14개 ID에 대한 4개 규칙만 존재한다.

- EtcItemPresentation.NumericOption(L26~51)은 일부 HP/MP/피해/명중/DR/회복/STR/DEX/CON/INT/정령 내성만 연결한다. 위 정식 writer와 일치하도록 필요한 모든 수치형 옵션을 확장하거나 기존 공통 매핑을 재사용한다. 숫자 옵션은 script의 TEXT 행으로 작성하지 않고 의미 있는 숫자 키로 정의한다. 예: MAGIC_CRITICAL -> writeMagicCritical, REDUCTION_IGNORE -> writeReductiondown, MELEE_CRITICAL/BOW_CRITICAL -> 각 writer, TITAN -> writeaTitan. 키 이름은 실제 기존 parser와 충돌 여부 확인 후 결정한다. HP/MP 흡수 같은 값 없는 flag와 확률 DR 같은 두 값 옵션은 정확한 payload schema를 적용한다.
- 실제 ETC itemId와 사용 처리의 계약을 전수 대조한다. 요리·물약·버프 주문서·스킬북·부적/소지형 효과·화살/스팅·변신/텔레포트·기간제·상자·펫 장비 등을 구분한다. 실제 스탯 효과 없는 재료/촉매에 허위 보너스를 추가하지 않는다.
- [CashScrollPotionEffects.java L70~85](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/function/CashScrollPotionEffects.java#L70-L85)와 [CookingRegistry.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/cooking/CookingRegistry.java)는 실제 사용/적용 정의에 연결된 툴팁 경로를 갖는다. 우선 재사용하며 같은 수치를 ETC 스크립트에 다시 하드코딩하지 않는다. 스킬북 습득 레벨/클래스/종류도 최신 2018 스킬 복원 정의와 연결해 과거 텍스트와 충돌하지 않도록 한다.
- 현재 정상 인형의 [DollOptionPresentation.java](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/DollOptionPresentation.java), doll registry, 잠재력 설명은 정상 동작을 보존한다. 인형에 실제 숫자 opcode가 있는 옵션도 중복 텍스트가 없는지 확인하되 정상 출력 경로를 일괄 재작성하지 않는다.
- 수치형 효과, 지속시간, 사용 조건, 실제 마법명, 기타 설명을 분리한다. 정식 opcode 없는 설명 문구까지 모두 없애는 것이 아니다. 스크립트 원본과 실제 효과가 불일치하면 사용 로직을 바꾸지 않고 근거에 맞게 표시를 수정한다.

## 4. 패킷 길이/표시 호환성

[CItemAssemblerSendToCLNT.java L54~71](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/item/assembly/CItemAssemblerSendToCLNT.java#L54-L71)과 [SC_ItemStatus.java L27~39](https://github.com/choeyeonggeol16-sketch/1234/blob/2035cb798e4b71a479623a952c5de031ca4caa40/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_ItemStatus.java#L27-L39): legacy 툴팁 길이는 1바이트 최대255. 전체 크기를 제한 없이 늘리거나 writeC(256 이상)를 보내면 뒤 옵션/패킷 해석이 깨진다.

- 장비/ETC 모두 compact에서도 실제 핵심 정식 숫자 옵션을 먼저 보존한다. 장문 부가설명 우선순위/유효한 완전한 레코드 단위의 축약 정책을 검증한다. 중간 바이트나 MS949 문자 절단 금지. full/compact 모두 불가능한 경우 기존 클라의 다른 지원 패킷이 있는지 확인하고 미해결로 보고한다. 임의 프로토콜 확장 금지.
- 미감정/감정, 소유자와 조회자 직업 차이, 거래/상점/창고/지면, 획득/재접속/강화/수량 변경 후 실제 업데이트 호출을 전수 찾는다. 인벤토리 정상 경로만 수정하고 다른 조회 경로에서 옵션이 사라지는 문제를 방치하지 않는다. CItem에서 예외를 잡고 partial bytes를 반환하는 경로도 실제 디코더로 검증한다.
- 기존 ItemPresentOutStream.borrow/close 재사용 및 직접 프레임 복사 수명 유지. 아이템마다 임시 배열/맵/문자열을 대량 생성하거나 새로운 전역 락, 네트워크 스레드, 큐를 추가하지 않는다. 표시 실패가 아이템 사용/강화/거래 확정성에 영향을 주면 안 된다.

## 5. 필수 독립 검증 및 완료 판정

1. 최신 전체 SRC/스크립트/운영 DB SHA와 실제 클라이언트 버전을 고정한다. 첨부 writer 및 클라이언트 decoder/실제 패킷으로 정식 opcode의 폭/부호/단위/표기 문구를 확인한다. JDK21 전체 컴파일 및 기존 테스트.
2. golden byte 검사: 마법 치명타 6% = 32 06 00, DR 무시14 = 61 0E, 원치6% = 63 06, 근치6% = 64 06, 타이탄5%p = 66 05 (모두 16진수; 첨부 BinaryOutputStream의 기존 little-endian 계약 검증). 개별 레코드 및 복합 tooltip의 decode 결과를 비교한다. 정식 옵션이 opcode39 문자열로 출력되지 않는지 파싱해서 확인한다. 단순 바이트 39 검색은 payload 오인 가능하므로 금지.
3. 집행급 8종 +0/+1/+3/+5/+8/+10과 무기·방어구·장신구·ETC 실제 정의의 모든 옵션에서 표시값과 장착/사용 효과를 비교한다. 기본/강화 중복 가산, 실제 마치 기여, DR 무시 공격자 소유권, 타이탄 임계를 별도 검증한다.
4. +5 히페리온 무기 단독 마치6%, +5 가이아 DR 무시14 및 원치6%, +5 집행검 근치6%, 타이탄 단일 HP 구간5%p라는 연계 보고서 목표의 정식 UI 표시를 실제 클라로 확인한다. 이 수치 목표와 실제 역사적 미확인 값은 구분한다. 기타 기존 효과·커스텀 장비를 전역 변경하지 않는다.
5. ETC 규칙 343개/283 ID와 실제 effect registry 및 DB ETC 전체를 비교해 정상, 누락, 미정의, 효과 없음으로 분류한다. 같은 아이템의 full/compact/brief에서 필수 정식 옵션이 유지되는지 검사한다. 인형, 요리, 버프 주문서, 혈맹 버프, 기간제, 화살, 스킬북 및 일반 재료 대표 사례를 실제 인게임 확인.
6. 길이 0/1/254/255/256 이상, 1/2/4바이트 경계, 한국어 MS949, 음수와 초과값, 중첩된 borrow, 연속 아이템 패킷을 검증한다. 뒤 아이템 패킷 깨짐, 옵션이 통째로 사라짐, 이전 아이템 정보 잔류, 중복/가짜 옵션 0건. 기존 미감정 정보 비노출 및 기간제 표시 유지.
7. 전송 경로별 실제 패킷 캡처와 인게임 스크린샷을 제출한다. Java 메서드 존재/단위 테스트만으로 실제 표기가 정상이라고 보고하지 않는다. 미검증 클라 opcode 또는 실제 효과가 확인되지 않은 항목은 별도 기록한다.

**결론:** 장비 및 ETC의 정식 옵션 표기는 실제 클라이언트 숫자 opcode로 통일한다. 마법 치명타·리덕션 무시·타이탄 등의 텍스트 우회 금지. 기존 정상 인형/아이템 실행은 보존. 실제 운영 클라이언트 검증이 완료되어야 해결로 판정한다. 이번 커밋에는 보고서만 추가하며 생산 소스/DB/스크립트는 수정하지 않았다.

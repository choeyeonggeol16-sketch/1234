# RKern / NC CItemAssemblerSendToCLNT — 아이템 정보 직접 조립

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 목표: 아이템 정보 표시용 임시 stream, backing array, 복사 배열을 줄이고 기존 packet writer에 직접 조립한다.
- 범위: 아이템 표시/조립 및 관련 호출부. 인벤토리/창고/상점/거래/강화/아이템 정보 패킷에서 실제 남은 중간 직렬화만 정리한다. 기존 네트워크 송수신 코어, DB 저장, 아이템 옵션/밸런스/거래 정책 변경 금지.
- 기존 클라이언트 표시 및 wire payload 동등성, snapshot 안정성, SEND lease 수명 보존이 필수다. 구현 작업자가 직접 수정·검증한다.

## 1. NC 구현부 대조

- [ItemAssembler.h 234~262, 333~335](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/ItemAssembler.h): CItemAssemblerSendToCLNT는 IPacketHelper&를 받고 AssembleItemInfo/AssembleItemInfoImpl 실행. CItemAssembler가 이를 상속한다.
- [ItemAssembler.cpp 647~780](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/ItemAssembler.cpp#L647-L780): AssembleItemAssembleType, AssembleBasicInfo, AssembleVariation, AssembleAttribute, AssembleEnchantOption, AssembleShapeShift, AssembleEnsoul, AssembleUseCount, AssembleReuseDelay가 전달받은 packet에 직접 쓴다. AssembleItemInfoImpl은 각 부분 길이를 합산하여 반환한다.
- 가져올 핵심은 호출자가 소유한 packet buffer에 조립하는 실제 실행 구조와 명칭이다. L2의 packet opcode, 필드 순서, 3D 세계/아이템 옵션, C++ 객체 상속/stack allocation을 Java에 그대로 이식하지 않는다.

## 2. RKern에서 직접 확인한 비용

- [CItem.java 16~45](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/assembly/CItem.java#L16-L45): assemble/assembleBriefItem 호출마다 new ItemPresentOutStream(), 옵션 쓰기 후 getBytes()로 결과를 반환한다.
- [ItemPresentOutStream.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/utils/ItemPresentOutStream.java) 및 [BinaryOutputStream.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/utils/BinaryOutputStream.java): 상속된 ByteArrayOutputStream을 생성하며 backing byte array 및 확장 배열, getBytes()의 toByteArray 복사가 발생할 수 있다. 실제 JIT allocation 제거 여부는 측정한다. writeC/H/D의 little-endian 및 writeS의 MS949+NUL이 기존 tooltip 포맷이다.
- [CItemAssembler.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/assembly/CItemAssembler.java): full/brief/compact/inventory/legacy 표현 분리. AssembleLegacyStatus는 미감정/null은 null, full 길이 <=255면 full, 초과 시 PC가 있는 경우 compact 재조립, compact도 초과하면 null을 반환한다. full은 item._cha가 있으면 그 owner를 사용하고, compact는 전달 PC를 사용한다.
- [SC_ItemStatus.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/core/sc/packet/SC_ItemStatus.java): 이미 직접 CIOFrame에 전송하지만, legacy status를 먼저 byte[]로 구성한 다음 크기 계산 및 writeBytes를 한다.
- [ItemInfo.java 249~390](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/packets/Protocol/MainServer/Inventory/Proto/ItemInfo.java#L249-L390): 이미 ItemInfo/CompanionCard/boxed field 생성 없이 직접 ProtoWriter에 기록한다. 그러나 descriptionBytes(MS949) 및 extra tooltip 배열을 먼저 만들고 필드 18/19로 복사한다. 단일 아이템 추가 전송과 supplied writer의 body 조립을 같은 루틴으로 처리한다. warehouse body는 기존 includeExtra=false 정책을 유지한다.
- [SC_ADD_INVENTORY_NOTI.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/packets/Protocol/MainServer/Inventory/Proto/SC_ADD_INVENTORY_NOTI.java): 단일 직접 송신과 로그인 시 byte[][] snapshot range 전송을 이미 구분한다.
- [EquipmentOptionPresentation.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/assembly/EquipmentOptionPresentation.java), [EtcItemPresentation.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/item/assembly/EtcItemPresentation.java), CSetItem.writeTooltip 등은 ItemPresentOutStream을 받아 기존 옵션을 작성한다. EquipmentOptionPresentation은 이미 scratch 재사용 및 nested fallback을 갖고 있다.
- [ProtoWriter.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/ProtoWriter.java)는 기존 borrowed writer, msg/end length backpatch, body rollback을 보유한다. [Assemble.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/buffer/Assemble.java)는 직접 SEND buffer의 primitive write/position과 capacity 검사 기능을 보유한다. 실제 해당 API의 writable range와 string codec을 확인하고 재사용한다.

## 3. 구현 지시 및 NC 이름

1. 기존 CItemAssembler를 NC의 CItemAssemblerSendToCLNT 역할에 맞추고 필요 시 명칭을 정리한다. AssembleItemInfo/AssembleItemInfoImpl, AssembleBasicInfo 등 이름은 실제 동일 책임에 적용한다. 중복 클래스를 새로 만드는 대신 기존 클래스/메서드/호출부를 정리한다. CacheD의 저장용 CItem과 표시용 model.item.assembly.CItem을 혼동하거나 DB 저장 경로를 변경하지 않는다.
2. 아이템 옵션을 작성할 때마다 ItemPresentOutStream/ByteArrayOutputStream을 새로 만들지 않는 공통 조립 경로를 설계한다. 기존 Assemble/ProtoWriter와 이미 존재하는 scratch를 활용한다. primitive 직접 기록을 우선하고, 필요한 writer adaptation은 기존 타입 재사용/비할당 경로부터 검토한다. 아이템별 wrapper, 람다, 별도 큐/스레드/락, 장수명 tooltip 캐시를 임의로 추가하지 않는다.
3. SC_ItemStatus 등 단일 live packet에서 caller-owned writer에 직접 조립 가능한 부분을 우선 처리한다. legacy 1-byte 길이를 예약하고 작성 결과를 확인해 정확한 위치에 길이를 반영하거나, 안전한 bounded scratch에서 먼저 작성 후 필요한 범위만 복사하는 대안을 비교한다. full >255인 경우 원래 bytes를 정확히 되돌리고 compact 정책을 적용해야 한다. 실패 시 기존 null/zero-length 동작 보존. full가 255를 넘을 때 buffer 경계를 침범하거나 1-byte 길이를 잘라 쓰지 않는다.
4. ProtoWriter field 19는 length-delimited raw legacy tooltip이다. protobuf 메시지용 writer의 primitive encoding과 tooltip의 little-endian/MS949 encoding을 혼용하지 않는다. 기존 msg/end backpatch 또는 안전한 raw-span writer 기능을 검토하되 공통 네트워크 코어의 의미를 바꾸지 않는다. field presence, 명시적 empty, length varint, field order, 기존 frame size/limit/trailer, encryption을 보존한다.
5. 현재 ItemInfo.writeOrSendItem은 SEND lease 획득 전에 tooltip/이름 및 상태를 준비한다. 직접 writer로 옮기면 lease 보유 시간, lock ordering, owner 조회, DB 호출 가능성, nested sends, capacity 재시도 의미가 달라질 수 있다. 실제 EquipmentOptionPresentation/EtcItemPresentation/CSetItem/companion 등 모든 호출 경로를 확인한다. SEND lease 안에서 새로운 외부 lock/DB I/O/게임 mutation을 하지 않는다. pre-lease projection과 크기 확보를 유지할 필요가 있으면 기존 thread-local/borrowed bounded scratch로 한 번 조립해 유효 범위만 전송하는 방식이 안전한 대안이다. 원본보다 느리거나 안전하지 않은 완전 direct path는 강제하지 않는다.
6. 이미 확정된 로그인·창고·상점·거래 snapshot 및 분할 전송은 수신/ACK 이후에도 필요한 경우가 있다. mutable live item을 뒤늦게 읽어 이미 결정된 스냅샷을 바꾸지 않는다. byte[]의 필요성이 남아 있는 경로는 유지한다. warehouse includeExtra=false 등 원래 해당 패킷에 없던 데이터를 추가하지 않는다.
7. 전체 최신 SRC에서 AssembleImpl, AssembleBriefImpl, assembleInventoryStatus, AssembleItemForPc, AssembleLegacyStatus, getStatusBytes, ItemPresentOutStream, CItem.assemble, ItemInfo.encodeItemBody, getViewName, serialize 등 실제 호출부를 전수 검색한다. 인벤토리 등록/갱신, 로그인, 창고, NPC/개인상점, 거래, 아이템 링크/정보 조회, 강화, 컴패니언 표시를 포함한다. 기존 shared broadcast/로그인 snapshot을 무조건 제거하지 않는다. 이름 변경 후 호출/참조를 전부 정리한다.
8. 기존 ItemPresentOutStream의 모든 opcode/width/positive condition/string 변환/오류 처리와 만료 시간 계산을 그대로 보존한다. 문자열 direct encode는 원래 MS949 replacement 및 NUL, 기존 이름/설명 필드의 인코딩과 정확히 일치할 때만 채택한다. String.format 제거 등은 같은 출력이 검증된 표시 범위에만 적용한다. 오래된 BinaryOutputStream 전체를 손보는 작업과 분리한다.

## 4. 작업자가 직접 실행할 검증

- 최신 전체 Java 21 production 의존성 타입 컴파일 및 모든 변경 명칭/참조 검색. 실제 아이템 presentation 및 packet assembly 메서드 원본/수정 실행 비교.
- 동일 시점·동일 item/owner/config 상태로 **wire bytes 완전 동등** 검증. 무기/방어구/기타, 미감정, 축복/저주/봉인, 일반·속성·특수 강화, 재질, 내구도/충전/시간, 세트/인형/컴패니언, viewer 직업·owner 차이, 옵션별 경계, 빈 값 및 한글/MS949 대체 문자. 기존 opcode/필드 존재 및 순서를 전부 비교.
- legacy full/compact 각각 0/1/254/255/256 이상, null item, null viewer, compact 초과, 옵션 쓰기 실패 및 rollback, packet capacity 부족/재시도, disconnect/lease reject/abort, nested assembly/reentrant writer. 이전 패킷 데이터가 누출되거나 다음 패킷이 손상되지 않아야 한다.
- protobuf field 18/19의 길이 0/1/127/128/255/256/16383/16384 등 실제 가능한 길이 경계, nested depth 및 frame limit. 정확한 message tag/length/field presence/trailer, decode equivalence 및 기존 packet과 byte-for-byte 비교.
- 로그인 다수 아이템과 snapshot range 분할, 창고/상점/거래/강화/아이템 획득·소모·정보 갱신, 동시 item mutation/owner 변경 및 SEND retry. 실제 클라이언트 옵션 표시와 기존 동작을 직접 확인한다. 게임 환경이 없으면 실제 production 기반 Java packet 회귀/통합 검증을 실행하고 인게임 미검증을 표시한다.
- 기존 네트워크 및 item/warehouse/receipt 회귀 재실행. 신규 DB/네트워크 스레드/큐/락 없이 기존 수명·순서 보존.

## 5. 성능 측정 및 완료 조건

- Java 21 동일 환경, 원본/직접 기록/필요 시 재사용 scratch 후보를 최소 5회 A/B 측정. 단일 상태 갱신, 일반 사냥 획득, 큰 tooltip, 로그인 다량 아이템, 상점/창고 열기, 동접 목표 5,000명 혼합.
- allocation/op, 객체/byte[] 생성 수, 복사량, CPU/op, 처리량, p99, GC, retained scratch 크기, SEND lease hold/wait 및 reject를 측정. 객체 생성 소스가 존재한다는 사실과 실제 JIT allocation 비용을 구분한다.
- 안전성 및 wire 동등성이 확인되고 실제 비용이 개선된 경로만 채택한다. 공통 경로의 경합 증가, snapshot 훼손, 표시 변경, 패킷 손상 등이 있으면 제외한다.
- 작업자가 실제 테스트 명령, 결과, byte 비교, 변경 파일/적용 commit, 성능 수치 및 미검증 항목을 제출한다. 테스트 계획만으로 완료 처리하지 않는다.

이번 커밋은 보고서만 등록한다. 최신 전체 SRC 전수검색, 실제 코드 수정, 전체 빌드, 인게임 및 allocation/성능 실측은 아직 실시하지 않았다.

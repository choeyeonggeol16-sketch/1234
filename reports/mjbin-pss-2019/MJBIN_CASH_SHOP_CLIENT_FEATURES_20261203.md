# MJBin 캐시 상점·결제 UI 및 클라이언트 기능 역분석 보고서
작성일: 2026-12-03 KST

## 1. 분석 대상과 검증
- 사용자 제공 MJ 프리서버의 mjlin.bin(2019) 및 실행 중 복호화된 코드 이미지. 정식 NC 본서버 바이너리로 확정하지 않는다.
- 원본: 8,354,488 bytes, SHA-256 9c82129efed1d93981782069e82de79869920769aa0f67bc621823.
- 복호화 이미지: mjlin_loaded_code_00400000_0180D000.bin, 21,024,768 bytes, SHA-256 256f7886e98d7d2c573ab76917f78e30dc4f34cb723a002d604602cdb2f6cbdb. 실제 파일을 Base64에서 복원한 결과 기존 보고서의 해시와 일치했다. x86 PE32.
- 이 보고서의 VA는 복호화 이미지 파일 오프셋 + 0x00400000으로 계산했다. 문자열 검색과 x86 디스어셈블로 확인한 사실을 기록한다.
- 실제 클라이언트 실행, 상점 서버 접속, 외부 결제 서비스 및 서버 구매 구현은 아직 검증하지 않았다. MainServer 서버 실행 파일이나 서버 코드가 확보된 것은 아니다.
- 공개 저장소에는 복호화 이미지의 재배포 권한과 민감정보 여부를 확인한 경우에만 원본 게시를 고려한다. 아래는 분석 문서이며 바이너리 게시 여부는 별도로 확인해야 한다.

## 2. 캐시 아이템 구매 UI

게임 이용 시간 결제(SC_APP_SERVER_PLAY_TIME)와 별개인 게임 내 상품 구매 시스템이다.

| 식별자 | 문자열 VA | 확인 범위 |
|---|---|---|
| LineageShop::CCashShop | 0x015948BC | RTTI 클래스 이름 |
| CIngameCashShopUI | 0x01594900 | RTTI 클래스 이름 |
| Lineage::GetCountNCoin | 0x01581ADC | RTTI 관련 문자열 |
| HyperActNCoinShop | 0x0158D6FC | RTTI 관련 문자열 |
| OpenCashShop | 0x011EFB0C | UI 액션 문자열 |
| OpenIngameShop | 0x011A38F0 | UI 관련 문자열 |
| CASH_SHOP_WINDOW | 0x01246B48 | 창 식별 문자열 |
| CurrencyData.xml | 0x011F3B3C | 재화 데이터 파일명 |

### 2.1 실제 UI 코드 연결
OpenCashShop 문자열을 참조하는 코드 VA 0x00964EF2에서 콜백 주소 0x009650C0과 문자열 주소 0x011EFB0C를 push한 뒤 가상 호출 [eax+0xA4]을 실행한다.

```asm
00964EE9 mov eax,[esi]
00964EEB mov ecx,esi
00964EED push 0x009650C0
00964EF2 push 0x011EFB0C
00964EF7 call dword ptr [eax+0xA4]
```

콜백 0x009650C0은 인자 [ebp+0xC]를 0x202와 비교해 bool을 반환한다. 따라서 액션 등록/이벤트 판정까지 확인했으나, 실제 창을 여는 전체 처리 함수로 단정하면 안 된다. 등록된 객체의 가상 함수 및 후속 UI 호출을 추적해야 한다. OpenIngameShop 문자열 참조는 0x0071A38C에서 확인했다. 이 역시 실제 창 전환 완료 증거는 아니다.

### 2.2 캐시 상점 CommonPacket 계열
문자열과 CommonPacket RTTI를 실제 이미지에서 확인했다. 추가로 등록 루틴(0x00A0B77B 부근부터, 반복 호출 0x00A0B4F0)에서 아래 이름과 내부 번호가 쌍을 이룬다. 아래 번호는 내부 등록값이며 실제 네트워크 wire opcode라는 의미가 아니다.

| 내부 등록값 | 이름 | 문자열 VA | 추정 역할 |
|---:|---|---|---|
| 1 | CS_SHOP_OPEN_REQ | 0x0120A790 | 상점 열기 요청 |
| 2 | SC_SHOP_OPEN_ACK | 0x0120A7A4 | 열기 응답 |
| 3 | SC_SHOP_POINTINFO_NOTI | 0x0120A7CC | 잔액/포인트 안내 |
| 4 | CS_SHOP_PURCHASE_GOODS_REQ | 0x0120A7E4 | 상품 구매 요청 |
| 5 | SC_SHOP_PURCHASE_GOODS_ACK | 0x0120A81C | 구매 응답 |
| 6 | CS_SHOP_QUERY_GOODS_REQ | 0x0120A838 | 상품 조회 |
| 7 | SC_SHOP_QUERY_GOODS_ACK | 0x0120A850 | 상품 조회 응답 |
| 8 | CS_SHOP_CLAIM_GOODS_REQ | 0x0120A868 | 상품 수령 요청 |
| 9 | SC_SHOP_CLAIM_GOODS_ACK | 0x0120A888 | 수령 응답 |

구매와 수령은 이름 및 등록 단계부터 분리된 메시지다. 다만 실제 구매 성공 후 보관함으로 지급하는지, 언제 수령하는지, 필드/거래 ID/결과 코드/프레이밍은 후속 분석 대상이다. 패킷 이름을 기준으로 서버 정책을 발명하지 않는다.

추가로 확인한 문자열:
- SC_GOODS_INVEN_NOTI (0x0119B28E)
- SC_SHOP_ERROR_NOTI (0x0120AAC8)
- CS_SHOP_SELECT_PASSWORD_REQ / SC_SHOP_SELECT_PASSWORD_ACK (0x0120AA88 / 0x0120AAA4)
- CS_SHOP_CHANGE_PASSWORD_REQ / SC_SHOP_CHANGE_PASSWORD_ACK (0x0120A8A8 / 0x0120A8F4)
- SC_SHOP_EMAILINFO_NOTI (0x0120A910)

상품 보관함, 오류 및 별도 상점 인증 관련 메시지가 존재한다. 실제 암호 처리나 결제 인증은 우회하거나 생략하지 말고, 승인된 테스트 환경에서만 정상 요청/실패 응답을 확인한다.

### 2.3 재화
CurrencyData.xml 주변에서 adena, item, berry, ncoin, tampoint, kaimo, pearl 문자열을 확인했다. GetCountNCoin, GetCountKaimo, GetCountPearl RTTI도 존재한다. 이 재화가 모두 동일 상점에서 결제 가능하다는 결론은 내리지 않는다. 상품별 재화 매핑과 실제 가격 정보는 별도 확인 대상이다.

## 3. 그 밖의 클라이언트 기능

아래는 복호화 이미지 문자열 재검색과 기존 복원 MainServer_Client.proto 필드 대조 결과다. 상세 실행 코드까지 복원되었다는 뜻은 아니다.

| 기능 | 실제 확인 근거 | 활용 후보 |
|---|---|---|
| 이벤트/보스 알림 | CNotificationSystem RTTI 0x01585FDC; SC_NOTIFICATION_INFO_NOTI / SC_NOTIFICATION_CHANGE_NOTI / CS_NOTIFICATION_TELEPORT_REQ | 알림 목록, 이벤트 시작·종료, NPC, 아데나 비용, 알림 ID 기반 이동 |
| 추천 사냥터 | SC_HUNTING_GUIDE_BOOKMARK_NOTI 0x0127C283 | 레벨, 지도 번호, x/y, 설명, 아이콘 |
| 업적 | SC_ACHIEVEMENT_COMPLETE_NOTI 0x01281F24; CS_COMPLETED_ACHIEVEMENT_REWARD_REQ 0x01281C39 | 진행량, 완료 시간, 보상 수령 및 선택 |
| 조건부 QuickMotion | QuickMotionSystem RTTI 0x015969C0; qmotioninfo.xml 0x012AF138; Inventory/ItemCount/Equip/Zone/MessageCode/StatusEffect 관련 타입 | 조건에 맞춘 UI/행동 연계 |
| 스마트 시전 | SmartCastSpell RTTI 0x01582BFC | 스킬 대상 UX |
| 대화 연출 | SC_DIALOGUE_MESSAGE_NOTI 0x0128299D | NPC 대사/음성/표시 시간 |
| 동영상 연출 | SC_PLAY_MOIVE_NOTI 0x01282A57 | movie_file, play_time_sec |

기존 복원 프로토콜: [MainServer_Client.reconstructed.proto](mainsrv_full_20261114/schemas/MainServer_Client.reconstructed.proto). 기존 UI 연구: [CLIENT_FEATURES_FOR_LEGACY_DLL_20261113.md](CLIENT_FEATURES_FOR_LEGACY_DLL_20261113.md).

## 4. RKern 연동 지침 (미구현, 설계 제안)
- 먼저 최신 RKern의 기존 상점, 상품 보관함, 재화, 클라이언트 프로토콜 구현 및 실제 사용하는 클라이언트 버전을 확인한다. MainServer protobuf와 CommonPacket 상점 메시지 계열을 혼동하지 않는다.
- 바이너리에서 실제 생성자/직렬화/역직렬화/등록 및 송수신 경로를 확인하여 wire ID, 필드 종류·순서·크기, 결과 코드, 상품 ID를 복원하고 정상 패킷 샘플로 검증한다. 내부 등록번호를 그대로 wire ID로 사용하지 않는다.
- 서버는 상품 가격, 재화, 구매 수량, 계정/캐릭터 권한 및 보유량을 자체 검증한다. 클라이언트 제공 가격/잔액을 신뢰하지 않는다.
- 구매와 수령이 별도인 경우, 기존 CacheD와 원자적 트랜잭션 및 receipt를 활용해 구매 중복, 응답 유실, 재접속, 동시 수령, 인벤토리 용량 부족, 서버 재시작에도 중복 지급·이중 차감·유실이 없도록 한다. 실제 외부 결제는 공식 승인된 결제 연동과 테스트 환경에서 별도 검증한다.
- 새 네트워크 워커/큐나 중복 계층을 만들지 않는다. 기존 CIO, CacheD, 인벤토리 동작을 유지한다.
- 구현 담당자는 최신 소스로 직접 테스트하고 패킷 캡처/실행 결과/실패 케이스를 제출한다. 실제 클라이언트로 상점 열기→조회→잔액→테스트 구매→상품 수령→인벤토리 갱신 및 오류 응답을 확인한다. 실제 돈이 청구되는 환경에서는 무단 시험하지 않는다.

## 5. 결론
캐시 상점 창과 상품 구매/조회/수령에 대응하는 CommonPacket 등록 경로가 실제로 존재한다. 특히 4/5 구매와 8/9 수령의 분리는 추가 복원 가치가 있다. 정확한 필드·실제 전송 opcode·외부 결제 처리·서버 저장 모델은 이번 분석에서 확정하지 않았다. UI 표시 기능과 정상 결제 보안·영속성을 구분하여 후속 연구할 것.

# NC 대조 — 시간제 착용 장비 타이머 통합 작업 지시서

- 작성일: 2026-12-02
- 기준 브랜치: `rkern/npc-hate-memory-20261202`
- 생산 코드 기준: `cb8d6c506aa1a070fd919a61e22eec024187619c` (컴패니언 회복 및 최신 NPC 메모리 개선 포함)
- NC 대조: Open_LU4_L2OFF 복원 소스 `abbb2e5f474d40cf12539a8e97fddc52474ed95e`
- 상태: 분석 및 구현 지시서만 작성. 생산 코드 수정·컴파일·부하 테스트 없음.

## 1. 작업 목적

현재 시간제 착용 장비 하나마다 CEquipmentTimer 객체와 별도 반복 예약이 필요하다. 캐릭터 단위로 시간제 착용 장비만 관리하고 기존 CIO Owner / Timing Wheel의 단일 예약으로 통합한다. 기존 1초 감소, 아이템 이름 갱신, 저장, 만료 삭제, 착용 해제 시 정지 동작은 보존한다. 신규 스레드, 큐, 락, 스케줄러를 추가하지 않는다.

## 2. NC 확인 사항

- [UserItem.cpp:1746–1799](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserItem.cpp#L1746): User::DecreaseEquippedItemDurationOnTimerExpired는 착용 슬롯 63개를 조회하고 processedItemIds로 동일 장비 중복 처리 방지. IsDuration / IsTickToExpire 판정 후 DecreaseDurationOneUnit, SaveDurationItem, 인벤토리 변경 및 패킷 처리.
- [UserItem.cpp:1801–1815, 2013–2017](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserItem.cpp#L1801): _AddEquipDurationItem 등록과 착용 시 duration commit tick 설정, 감소, 저장 경로.
- [Item.cpp:3128–3157](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L3128): CItem::SetDuration, DecreaseDurationOneUnit, SetDurationCommitTick, IsTickToExpire로 시간 상태 관리. commit tick은 15 단위로 올림하며 만료 검사에는 90의 나머지 조건 사용.
- [User.cpp:19410–19426](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L19410): _DelEquipDurationItem으로 시간제 장비 등록 제거.

NC의 장비 슬롯 순회나 std::set, 개별 tick 단위 및 저장/삭제 경계는 그대로 복사하지 않는다. 참고하는 핵심은 User 소유의 착용 시간 관리이다. RKern은 시간제 장비만 등록하고 기존 L1 동작을 유지하는 방향으로 적응한다.

## 3. RKern 실제 실행 경로

| 경로 | 확인 사항 |
|---|---|
| [L1ItemInstance.java:1068–1103](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L1068) | 장비마다 _equipmentTimer 보유. start에서 new CEquipmentTimer(pc, this), scheduleNext 호출. stop에서 취소. |
| [CEquipmentTimer.java:28–128](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/inventory/CEquipmentTimer.java#L28) | 1000ms 예약, sessionStamp·active·wheelPending, 세션 monitor와 inventory.tryBeginEquipmentChange, 착용·객체 동일성 검증, 시간 감소/삭제 및 재예약. |
| [CUserEquipment.java:178–184, 230–257](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L178) | 장비 적용 전에 타이머 등록 성공을 요구. 장비 적용 실패/해제 시 중단. 무기 교체에서 선등록 후 기존 장비 해제. |
| [CIOThreadCallback.java:448–456](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L448) | scheduleEquipmentTick은 기존 캐릭터 CIO Owner의 RAW_TIMER 예약을 이용. 별도 실행기 없음. |
| [L1PcInstance.java:1060–1064, 1874](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L1060) | 로그아웃의 stopEquipmentTimer는 인벤토리 전체 순회. |
| [L1ItemInstance.java:587–594, 991](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L587) | setRemainingTime은 notePersistenceChange 호출, 기록 컬럼 비교에 remainingTime 포함. |
| [CUserInventory.java:587–588, 602–665, 673–711](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L587) | COL_REMAINING_TIME은 이름 갱신 대상. updateItem(item,column)은 여기서 즉시 SQL 저장하는 메서드가 아님. saveItem은 CacheD로 저장 제출. |
| [L1PcInstance.java:3591–3613](https://github.com/choeyeonggeol16-sketch/1234/blob/cb8d6c506aa1a070fd919a61e22eec024187619c/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3591) | 기존 saveInventory / saveInventoryIfReady 저장 경로. |

현 구조는 이미 CIO wheel을 사용하므로 별도 타이머 스레드가 있는 것이 아니다. 개선 대상은 장비별 객체/예약, 반복적인 세션 및 장비 변경 gate 획득, 로그아웃 전체 순회 비용이다. 실제 절감량은 아직 측정하지 않았다.

## 4. 구현 지시

### A. CEquipmentTimer.java — 캐릭터 단위 관리

- 기존 클래스를 재사용하고 캐릭터/세션별로 필요할 때만 생성한다. 일반 장비나 시간제 장비 없는 PC에 불필요한 예약을 만들지 않는다.
- 등록된 시간제 착용 장비의 정확한 객체 참조 및 개별 다음 실행 deadline을 작은 재사용 배열 등으로 관리한다. 신규 entry 객체/박싱/임시 컬렉션을 매 tick 생성하지 않는다.
- 서로 다른 착용 시각을 보존하기 위해 캐릭터당 가장 이른 deadline 하나만 기존 scheduleEquipmentTick으로 예약한다. 무조건 기존 666ms UserTimerTask에 붙여 1초 감소 주기를 양자화하거나 일괄 감소시키지 않는다.
- 하나의 실행에서 기존 세션 monitor / inventory equipment gate를 획득하고, 도래한 항목만 처리한다. 장비별로 session stamp, 현재 소유권, 착용 상태 및 등록 세대 재검증.
- 현재처럼 도래한 회복/사용 시간 감소 단위는 1초 1회. 지연이나 gate busy 시 기존의 다음 1초 재시도 동작을 유지한다. 밀린 tick을 한 번에 차감하지 않는다. 다른 장비의 deadline을 불필요하게 변경하지 않는다.
- 장비별 정확한 등록 세대와 현재 예약의 세대를 구분해 이전 등록, 취소된 타이머, 늦은 callback이 새 착용에 영향을 주지 않도록 한다. 새로 앞당겨진 deadline 처리 및 낡은 wheel 예약 무효화 검증.
- 만료 삭제가 장비 해제/다른 장비 변경을 재진입 호출할 수 있으므로 순회 중 삭제·등록 변경에도 중복 처리 또는 누락이 없도록 한다.
- 예약 실패 시 최초 착용을 거부하는 기존 정책 및 활성 시간제 효과를 안전하게 중단하는 기존 정책을 유지한다. 실패한 타이머가 장비 효과를 무기한 남기거나 다른 장비를 잘못 해제하지 않도록 한다.

### B. L1ItemInstance.java / CUserEquipment.java

- startEquipmentTimer / stopEquipmentTimer의 모든 호출부와 선등록·실패 rollback을 추적한다. 필요 시 기존 메서드를 캐릭터 소유 등록/해제 위임으로 전환한다.
- 아이템마다 독립 CEquipmentTimer 생성 제거. 불필요한 per-item timer 상태는 수명/동시성 검증 후 정리한다. 단순 참조 필드 제거를 위해 새 전역 맵을 추가하지 않는다.
- 일반 장비, 남은 시간이 0인 시간제 장비, 양손/이도류, 슬롯 중복, 로그인 복원, 장비 교체, 세트 변신, 직업 변경, 거래/창고/삭제의 기존 동작을 그대로 보존한다.
- 등록은 중복 방지, 해제는 멱등적이어야 한다. 실패한 선등록이 기존 장비의 시간을 변경하거나 다른 소유자의 등록을 해제하면 안 된다.

### C. L1PcInstance.java

- stopEquipmentTimer의 인벤토리 전체 순회를 캐릭터의 등록된 시간제 장비 정리로 대체한다.
- 로그아웃 및 세션 재접속 시 이전 타이머/장비 참조를 확실히 제거한다. 기존 logout의 저장 순서, dirty 저장 및 CacheD 장벽을 유지한다.
- 전체 autosave 구조나 DB 스키마 변경은 이번 범위에 포함하지 않는다.

## 5. 필수 보존 사항

- 시간 차감: 기존 remaining > 1이면 remaining - 1 및 updateItem(COL_REMAINING_TIME), remaining <= 1이면 기존 DeleteItemAmount 경로. 다른 장비의 시간이 같이 차감되거나 음수가 되지 않도록 한다.
- 저장: setRemainingTime의 dirty 추적, saveInventory/saveInventoryIfReady, CacheD 처리 보존. 매초 SQL 저장을 새로 추가하거나 저장 횟수 감소를 검증 없이 주장하지 않는다.
- 패킷: 기존 COL_REMAINING_TIME의 SC_ItemName 갱신 유지. 패킷 변경·배치·생략은 별도 요청 범위이다.
- 기간제 아이템(CInventoryExpiry), 바닥 아이템 삭제 타이머, 조명 연료, 컴패니언/NPC/서먼 회복, 일반 네트워크·AI는 변경하지 않는다.
- 기존 scheduleEquipmentTick / CIO Owner / Timing Wheel 활용. 공통 실행기 변경은 반드시 필요성이 확인된 경우만 보고 후 진행.

## 6. 검증 항목

1. 일반 장비 0개 등록, 시간제 장비 1개 및 복수 장비. 같은 장비의 중복 등록·동일 슬롯 중복 실행 방지. 캐릭터당 유효한 반복 예약 최대 1개.
2. 착용 시각이 다른 장비들의 1초 간격 및 원래 남은 시간 변화 비교. 장비 스왑, 해제/재착용, 오래 지연된 tick, gate busy, 최초 예약 거절 및 재예약 거절.
3. 시간 만료(2→1→삭제), 삭제 시 장비 능력치 해제, 중복 삭제 방지. 만료 콜백에서 재진입으로 장비 목록 변경.
4. 로그인 복원, 로그아웃 직전 저장, 재접속, stale sessionStamp, 이전 등록 callback, 아이템 소유권 이전/객체 ID 재사용.
5. CacheD dirty/저장/실패 재시도, 거래/창고/강화/변신과 경합. 아이템 유실·복제·남은 시간 재설정·보너스 잔존 없음.
6. 장비 이름/남은 시간 표시 및 기존 인벤토리 패킷 동작 비교.
7. Java 21 전체 의존성 컴파일 및 기존 장비/인벤토리/타이머 회귀. 1~다수 시간제 장비 캐릭터 부하 비교로 wheel 예약 수, 실행 시간, 객체 수, GC, 락 획득 횟수를 측정.

완료 보고에는 실제 변경 파일과 테스트 결과, 미검증 항목을 기록한다. 성능 개선 실측 및 기존 동작 검증 전까지 적용 완료라고 주장하지 않는다.

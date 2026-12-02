# RKern / NC AutoEquipArrowOrBolt — 화살·스팅 선택 및 공격 경로 최적화

- 작성일: 2026-12-02 KST
- RKern 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 범위: 화살/스팅 선택, 소진 및 자동 전환, 관련 인벤토리 생명주기.
- 필수 요구: **NC의 클래스·함수 역할과 명칭을 따른다. 기존 게임 동작은 반드시 유지한다. 작업자는 실제 소스 수정 후 직접 컴파일하고 공격·소모·자동 전환·실패 복구 및 성능을 검증한다. 코드 작성 또는 테스트 계획만 제출하면 완료가 아니다.**

## 1. 실제 소스 대조

- [RKern CUserInventory.java 869~929](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/CUserInventory.java#L869-L929): getArrow()/getSting() → getBullet(0/15). _arrowId/_stingId에 저장한 class ID로 GetFirstItemByClassID를 호출하고, 미존재 시 선택값을 초기화하여 GetFirstItemByType으로 fallback. 자동 선택 시 SC_ItemName 및 SC_ServerMessage 452 송신.
- [CItemList.java 621~645](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/CItemList.java#L621-L645): class/type별 기존 인덱스 또는 작은 목록 순회. 이미 효율적인 검색 경로이므로 성능 향상 폭은 반드시 실측한다.
- [CAttackAction.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/action/CAttackAction.java): 883~891행에서 화살/스팅 조회, 소재·축복 설정. 953~955행의 발사 가능 조건 및 특수 무기 예외, 1568~1574행의 탄약 대미지, 1769~1792행의 DeleteItemAmount 소비 및 noPlayerCK 예외.
- [CUserEquipment.java 237~315](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/CUserEquipment.java#L237-L315): 무기 장착/해제 및 clearArrowSelection.
- [NC BRUserItem.cpp 17~50](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/BRUserItem.cpp#L17-L50): User::AutoEquipArrowOrBolt는 무기/탄약 유형과 crystal 조건을 확인하고, ST_LHAND가 비어 있으면 실제 아이템 index를 m_nSlotIndex[ST_LHAND] 및 m_iLastArrowIndex에 기록한다. ValidateChanged(VB_ITEMSKILL) 호출.
- NC의 확인된 장점은 선택한 탄약의 identity를 슬롯 상태에 보관하는 것이다. L2 crystal/볼트/왼손 슬롯 조건 및 전체 발사/재선택 정책을 L1에 임의 이식하지 않는다. NC의 전체 재선택 및 소비 경로는 아직 전수 복원하지 않았다.

## 2. NC 클래스 및 함수 명칭

| NC 역할/명칭 | RKern 적용 |
|---|---|
| CInventory | 기존 CInventory를 유지하고 PC 전용 확장은 CUserInventory에 둔다. |
| User::AutoEquipArrowOrBolt | 기존 PC 인벤토리/장비 소유 구조에서 AutoEquipArrowOrBolt 역할을 수행한다. |
| CItem 및 CItemFactory | 기존 L1ItemInstance 및 CObjectDB/월드 등록 경로를 활용한다. 탄약 변경만을 이유로 전체 CItem 이관을 강제하지 않는다. |
| CAttackAction | 기존 동명 클래스의 탄약 참조 호출만 정리한다. |
| m_iLastArrowIndex | 실제 인덱스를 보관할 경우 이 명칭을 사용한다. 직접 참조나 SmartID를 사용한다면 저장 표현과 맞는 명칭으로 구분한다. 스팅 상태 역시 기존 L1 선택 규칙을 유지한다. |

NC에는 이 역할만을 위한 별도 탄약 관리 클래스가 확인되지 않았다. 새 AmmoManager/ArrowController 등을 임의로 생성하지 않는다. 기존 NC 역할과 이미 일치하는 클래스는 유지하고, 변경한 메서드 및 호출부를 NC 명칭에 맞춰 일관되게 정리한다. CUserInventory, L1PcInstance 등 전체 범위의 이름 변경이나 패킷/DB 전반 리팩토링은 이번 탄약 최적화에 포함하지 않는다.

## 3. 구현 지시

1. 기존 _arrowId/_stingId는 template/class ID 선택값이다. 이를 무조건 object ID로 바꾸면 기존 getArrowItemId/getStingItemId, setArrow/setSting, UI 및 저장 의미가 바뀔 수 있다. 선택값과 선택된 실제 아이템 identity의 역할을 분리한다.
2. NC처럼 현재 선택된 탄약을 직접 이용하는 경로를 우선 검증한다. 후보 A: L1ItemInstance 직접 참조와 기존 소유/무효화 계약. 후보 B: 기존 generation-safe SmartID 또는 실제 슬롯 인덱스. 둘 중 allocation, retained heap, lookup CPU, 경쟁 조건이 가장 유리한 구현만 채택한다. 신규 클래스, 객체 풀, 큐, 스레드, 타이머, 락 금지.
3. fast path는 현재 인벤토리의 실제 동일 객체, 유효한 선택값 및 수량을 보장해야 한다. CItemList.GetFirstItemByClassID는 distinctTemplateClasses 상태에 따라 TEMPLATE/CLASS 인덱스를 구별한다. 동일 class ID의 여러 스택에서는 기존 첫 번째 행 선택과 같아야 한다. 단순히 같은 itemId이고 수량이 남았다는 이유로 과거 선택을 고정하지 않는다.
4. 소진, 삭제, 이동, 거래, 창고, 드롭/줍기, merge/분할, 템플릿 변경, 순서 변경, 로그인 로딩, CacheD receipt/replay/rollback, 직접 선택 변경, 무기 변경, clear 및 로그아웃의 모든 관련 변경에서 무효화를 보장한다. 더 앞선 동일 class ID 행이 생기면 기존 조회 결과가 바뀔 수 있다. 기존 mutation 경로를 이용하고 불변식이 보장되지 않으면 원래 조회로 fallback한다. stale 참조가 분리된 객체를 계속 붙잡지 않도록 정리한다.
5. 선택 탄약이 소진되면 기존 class ID 우선 및 type fallback 순서대로 다시 선택한다. 내부 캐시 갱신과 기존 자동 선택 알림을 구분한다. NC처럼 아이템 입수 즉시 장착하는 정책을 그대로 가져오면 기존 RKern의 선택 및 SC_ItemName/SC_ServerMessage 452 발생 시점이 달라질 수 있으므로 금지한다. 기존 메시지 시점 및 순서 유지.
6. 기존 CIO/인벤토리 실행 구조와 트랜잭션 보호를 활용한다. 선택 후 소비 전 거래/삭제/다른 owner 처리와 경합하는 모든 경로를 확인한다. 사용 가능 수량, 소유권 및 receipt 상태가 기존과 동일하게 검증되어야 한다. 성능을 위해 기존 검증이나 락을 임의 삭제하지 않으며 새로운 락을 붙이지 않는다.
7. CAttackAction의 기존 명중, 소재, 축복, 탄약 대미지, 공격 모션/패킷, 특수 무기 무탄약 예외, noPlayerCK, 실제 소비 위치와 수량을 유지한다. 기존 DeleteItemAmount의 count cache/weight/persistence/패킷 경로를 우회하지 않는다. 실패 공격에 대한 탄약 소비 및 난수 사용도 원본 동작과 동일해야 한다.
8. 기존 메서드/필드의 참조·호출을 전체 검색하고 제거할 중복 코드와 이름 변경 참조를 정리한다. 최신 소스에서 이미 수정된 부분은 유지한다. 변경 범위는 탄약 선택·공격 조회·필수 무효화 연결로 한정한다.

## 4. 수정 후 작업자가 직접 수행할 필수 검증

### 실제 컴파일 및 기능 회귀

- 최신 production Java 21 전체 의존성 타입 컴파일과 참조 검사. 기존 패킷과 저장 API의 호환성을 확인한다.
- 원본/개선판에서 동일한 인벤토리 상태와 입력으로 실제 getArrow/getSting 반환 객체 identity, 선택 class ID, 대미지 입력값, 수량, 패킷 및 예외 결과를 비교한다. 테스트가 mock만 사용했다면 실제 production 메서드 실행과 구분한다.
- 활/스팅 무기를 직접 사용하여 일반 공격과 자동 공격을 반복하고 발사 성공·실패·빗나감 등 기존 규칙에 따른 탄약 소비를 확인한다. 수량 1인 마지막 화살/스팅을 사용한 직후의 다음 발사, 동일 class ID 다음 스택, 다른 종류로 fallback, 탄약 없음, 특수 무탄약 무기를 모두 검증한다.
- 동일 ID 다중 스택 및 순서 변경, 수동 탄약 선택, 화살/스팅 전환, 무기 교체/해제, 변신, 장비 프리셋, 사망/부활, 로그아웃/재접속.
- 거래/창고/삭제/드롭/줍기, 스택 병합/분리, 템플릿 변경, receipt 대기·승인·거절·replay/rollback, 공격과 인벤토리 변경 경합, 동일 object ID 재사용. 유실/복제/음수 수량/잘못된 탄약 발사/참조 누수 0건.
- 실제 게임 실행이 가능한 환경에서 공격→소진→자동 전환→다음 공격을 끝까지 재현한다. 실제 서버/DB가 없으면 가능한 Java 통합·회귀 테스트를 직접 실행하고, 인게임 미검증이라고 명시한다. 실행하지 않은 검증을 통과로 기록하지 않는다.

### 성능 및 메모리 실측

- 동일 JVM/조건, 충분한 warmup, 원본/A/B 각 5회 이상 반복.
- 1/8/32/128/실제 인벤토리 크기, 동일 종류 다중 스택, cache hit/miss, 빈 탄약, 빠른 소진과 재선택, 거래 경합, 장시간 자동 공격 포함.
- 공격당 lookup 횟수, CPU/op, allocation/op, 처리량, p99, lock wait, retained heap 및 GC 확인.
- 5,000 PC 목표에 맞춰 활/스팅 혼합 장시간 부하 및 메모리 변화 측정. 가능한 테스트 환경 범위와 실제 실행 결과를 정확히 명시.
- 참조 캐시의 정확성이나 성능이 기존 검색보다 불리하면 채택하지 않는다. 원래 동작 유지가 최우선이다.

## 5. 완료 기준

작업자가 실제 변경 파일, 적용 커밋, 테스트 코드/명령, 실행 결과 및 A/B 측정값을 기록해야 한다. 기존 동작과 결과가 동일하고 불필요한 조회/할당 감소가 검증된 경우에만 완료. 이번 GitHub 커밋은 구현 지시 보고서이며 production 변경, 컴파일 및 공격/성능 테스트는 아직 수행하지 않았다.

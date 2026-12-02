# RKern / NC ItemAmountDataStruct — NPC 상점 구매 주문 객체 경량화

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96. 해당 브랜치 head 재확인 및 rkern/npc-hate-memory-20261202의 구매 주문 구현과 동일한 blob 확인.
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 목표: 비중첩 아이템 대량 구매 시 지급 수량만큼 미리 생성하는 중간 주문 객체 제거. 실제 아이템 생성, 개별 강화 난수, 재고 및 CacheD 원자적 지급은 그대로 유지.
- 범위: NPC 상점 구매 주문 표현 및 해당 호출부. 상점 판매/환불 신규 기능, 거래/창고, DB 및 네트워크 코어, 기존 게임 정책 개편은 제외한다.
- 상태: 구현 및 검증 지시 보고서. production 수정과 실제 테스트는 아직 수행하지 않았다.

## 1. NC 실제 구현

- [Inventory.h 110~164](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Inventory.h#L110-L164): ItemAmountData는 itemClassId와 int64 수량을 보관한다. ItemAmountDataStruct::Push는 요청 항목당 ItemAmountData 한 개를 생성하고 vector에 넣는다. NC가 주문 객체를 전혀 만들지 않는다는 뜻은 아니다.
- [UserPacket.cpp 580~810](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserPacket.cpp#L580-L810): User::OnBuyPacket은 요청 행의 class ID/amount를 먼저 Push하고 CheckSameStackableItem, CheckAddableMulti, 상품·재고·가격 검사를 수행한다. 중첩 가능 상품은 수량으로 조립하며 비중첩 상품은 마지막 지급 요청 조립 단계에서 amount회 반복해 수량 1인 행을 만든다.
- 가져올 것은 주문 행과 실제 지급 단위의 분리다. NC의 구매 수량 제한, 중복 요청 거부 규칙, 가격·세금·확률 공식 및 C++ 메모리 구조는 RKern에 임의 적용하지 않는다.

## 2. RKern 최신 소스 확인

- [L1ShopBuyOrderList.java 31~79](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/shop/L1ShopBuyOrderList.java#L31-L79): 상품 row, packages, packCount, quantity, 무게 및 세금 포함 금액을 검사한다. 현재 중첩 상품은 entries=1, amount=quantity이므로 이미 수량 단위 관리. 비중첩 상품은 entries=quantity, amount=1로 확장하여 동일 L1ShopBuyOrder를 수량만큼 생성한다.
- [L1ShopBuyOrder.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/shop/L1ShopBuyOrder.java): 상품 참조, count, orderNumber를 보관하는 중간 객체.
- [NpcShopSettlement.java 38~130](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/shop/NpcShopSettlement.java#L38-L130): 기존 L1InventoryTransaction 안에서 상품 검사, 지급 금액 staging, 재고/레이스 예약, ShopDelivery.create 및 tx.grant, 세금·마일리지와 commit 이후 통지를 수행한다.
- [ShopDelivery.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/shop/ShopDelivery.java): 실제 L1ItemInstance를 생성하고 템플릿, 축복·감정·포장, 상품 및 상점별 강화 정책을 적용한다. 현재 비중첩 주문마다 독립 강화 roll이 발생한다.
- [ShopStock.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/shop/ShopStock.java): 주문 row의 상품 identity를 검증하고 row별 getCount를 합산해 예약 수량을 계산한다.
- [NpcShopSettlement.java 181~258](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/shop/NpcShopSettlement.java#L181-L258): reserveRaceTickets는 orders.size()로 배열을 만들고 SKU 및 수량을 전달한다. taxOrderKey/stageTax는 기존 전체 가격과 세금 계산을 사용한다.

따라서 중첩 아이템과 CacheD 일괄 지급은 이미 구현되어 있다. 이번 최적화는 아직 남아 있는 비중첩 상품의 중간 주문 객체만 대상으로 한다.

## 3. 구현 방향 및 명칭

1. 기존 L1ShopBuyOrder/List를 NC ItemAmountData/ItemAmountDataStruct 역할에 맞춰 정리한다. 실제 책임에 맞는 경우 클래스/메서드 이름도 NC 방식으로 변경하고 전체 참조를 정리한다. 다른 기능이 이미 동일 명칭을 사용하는지 최신 전체 SRC에서 확인하고 중복 클래스를 생성하지 않는다.
2. 주문 단계에는 검증된 상품 row/상품 참조, 수량, 기존 중첩 여부 및 필요한 가격 정보를 보관한다. 요청 행당 하나의 주문 항목만 유지하거나 기존 구조를 primitive/flat array로 표현하는 후보를 비교한다. 비중첩 아이템 지급 수량만큼 주문 객체/박싱/임시 리스트 원소를 미리 생성하지 않는다.
3. 동일 상품을 100개 구매하는 유효한 단일 요청 행은 중간 주문 100개 대신 1개 또는 기존 primitive 구조의 한 항목으로 표현할 수 있다. 100개의 실제 지급 아이템/receipt 행을 하나로 합친다는 의미는 아니다. 중첩 아이템의 기존 수량 처리 경로는 그대로 유지한다.
4. NpcShopSettlement의 실제 지급 단계에서만 비중첩 수량만큼 반복한다. ShopDelivery.create가 지급 단위 수량을 명시적으로 받을 수 있도록 기존 메서드를 정리한다. 비중첩 상품에는 매회 수량 1을 전달하고 실제 L1ItemInstance 및 기존 tx.grant를 그대로 실행한다. 반복마다 새로운 주문 객체를 다시 생성하면 이번 개선이 무효가 되므로 금지한다.
5. 기존 요청 행 순서와 각 행 내부 지급 순서를 유지한다. 서로 다른 상품 row/가격/강화/판매 제한/packCount가 같은 itemId를 사용해도 임의 병합하지 않는다. 같은 row의 반복 요청도 기존 허용/거부 규칙, 세금 반올림, 강화 난수 순서가 유지됨을 증명하기 전에는 병합하지 않는다.
6. 분류의 기준은 기존 add에서 판정한 원래 offer.getItem().isStackable() 및 quantity다. 지급 시 race ticket converter 등으로 template이 바뀌더라도 원본 지급 단위를 임의 재해석하지 않는다. reload된 상품 identity와 revision 검사 유지.
7. ShopStock.reserve의 주문 row identity, 총 수량, 예약·소비·해제, 불명확 COMMIT 격리 정책을 유지한다. reserveRaceTickets 및 CBugRace 관련 배열/cardinality/수량 계약을 전수 확인한다. 압축 표현으로 인해 레이스 티켓의 원래 검증이나 예약 수량이 달라지면 해당 경로는 원래 순서를 직접 재현하거나 기존 경로 유지.
8. getList(), orders(), lastOffer(), readyFor(), getTotalWeightLong(), getTotalPrice(), getTotalPriceTaxIncluded(), getTaxCalculator(), ShopDelivery.create(), ShopStock.reserve(), reserveRaceTickets(), 구매 패킷 진입 및 afterCommitted 콜백을 포함하여 최신 SRC 모든 호출부를 확인한다. 기존 목록 길이를 지급 수량으로 해석하는 호출부를 누락하지 않는다. 리스트 호환을 위해 지급 수량만큼 주문 객체를 다시 생성하는 우회 구현 금지.
9. 기존 transaction 및 CacheD receipt 실행 구조, worker/queue/lock, commit 후 통지, 세금 및 재화 정책은 유지한다. 새로운 워커·락·큐·관리자·불필요한 객체를 추가하지 않는다. 실제 지급에 필요한 장비 객체나 receipt는 제거 대상이 아니다.

## 4. 기존 동작 보존 및 직접 검증

원본과 수정판의 실제 production 메서드를 실행하여 다음을 검증한다.

- 중첩/비중첩 단건·대량 구매, 수량 1/2/100 및 현재 MAX_SIZE 경계, packCount, 서로 다른 row 및 중복 row, 동일 itemId의 가격/강화 다른 상품, 유효하지 않은 row/수량/무게/가격/overflow/인벤토리 한도.
- 비중첩 상품은 원본과 동일한 수량의 count=1 지급 행을 생성해야 한다. 중첩 상품은 기존과 동일한 count로 지급. 감정·포장·축복·강화 및 race converter 결과 동일.
- 모든 기존 ShopDelivery 강화 정책에 대해 동일 난수 스트림으로 원본/개선판의 호출 횟수, 순서, 개별 강화 결과를 비교한다. 한 번 roll한 결과를 대량 구매 전체에 공유하지 않는다.
- ADENA/STOCK/CLAN/TAM/FEATHER/CHECK 등 현재 ShopPolicy별 지불 및 보상, 실제 지원 상점 정책, 마일리지, 세금/혈맹 자원/계정 자원 및 기존 UI 메시지 확인. 가격은 기존 주문 시점의 계산 결과와 정수 반올림을 보존한다.
- 재고 경합, 레이스 예약 및 예약 취소, 상점 catalog revision 교체, grant 중간 실패, CacheD admission 실패, COMMIT 실패/불명확 결과, ACK 지연·손실/receipt replay, 로그아웃·재접속·서버 재시작. 재화와 아이템의 누락/복제, 예약 누수, 중복 지급 0건.
- 실제 Java 21 전체 의존성 타입 컴파일 및 기존 NPC shop/stock/receipt/CacheD/아이템 지급 회귀 테스트 직접 실행. 가능하면 실제 MySQL·인게임 구매까지 확인하고, 환경이 없으면 해당 미검증 항목을 명시한다.

## 5. 성능 및 채택 기준

- 원본과 개선안을 동일 Java 21 환경에서 최소 5회 A/B 비교한다. 단건, 중첩 대량, 비중첩 1/10/100/최대 허용 수량, 다중 상품 혼합 및 동시 구매 부하.
- 중간 주문 객체 수, allocation/op, CPU/op, GC, 처리량, p99, receipt 행 수 및 실제 지급 아이템 수를 확인한다. 단건 경로가 불필요하게 무거워지거나 retained memory가 증가하지 않아야 한다.
- 무기 100개에 대한 주문 객체 100→1은 단일 주문 행을 유지하는 구현에서의 구조적 목표다. 전체 구매 객체/메모리 또는 전체 서버 성능이 100배 개선된다는 뜻은 아니다.
- 동등성과 실제 객체/CPU 비용 개선이 모두 확인된 구성만 채택한다.
- 작업자는 변경 파일 및 commit, 실행한 테스트 명령/결과, 원본/개선 A/B 실측, 미검증 사항을 제출한다. 계획만 작성하고 검증 완료로 보고하지 않는다.

이번 커밋은 보고서만 등록한다. 실제 production 변경, 최신 전체 SRC 타입 컴파일, MySQL/인게임 검증 및 성능 실측은 아직 하지 않았다.

# RKern / NC LookNeighbor — PC·NPC 이동 시 시야 경계 차분 최적화

- 작성일: 2026-12-02 KST
- RKern 대조 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스)
- 목표: PC/NPC 이동으로 실제 시야가 바뀌지 않는 일반 객체의 반복 AOI 검사 및 controller serializer 전달을 줄인다. 기존 인식, 몬스터 행동, 이동/공격 브로드캐스트 및 게임 동작은 반드시 유지한다.
- 범위: LocalWorldMap의 주변 객체 수집/인식, CWorld 이동 후 AOI 처리, 기존 CCreatureController 인식 이벤트 및 필수 복구 경로. 네트워크 송수신 코어, 큐/스레드 구조 및 전투 정책 개편은 제외한다.
- 상태: 구현 지시 보고서. 실제 코드 수정 및 직접 검증은 이후 작업자가 수행한다.

## 1. 실제 코드 대조

- [LocalWorldMap.java 597~805](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/LocalWorldMap.java#L597-L805): collectSightCandidates는 이전/새 위치의 셀 범위 합집합을 수집한다. 기존 groundCellSight 및 unchangedGroundCell로 바닥 아이템의 변하지 않은 시야를 제외한다. 일반 플레이어/creature는 이 경계 최적화를 적용받지 않는다.
- publishViewDelta에서 이동 객체 주변 PC에게 ReconcileSight(object,leaving)를 전달한다. 이동 객체가 PC일 경우 자신의 주변 객체들도 ReconcileSight로 전달한다. 이전/새 위치의 공간 수집과 실제 인식 판정은 분리되어 있다.
- [CWorld.java 647~715](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/CWorld.java#L647-L715): commitPcWalk/commitNpcWalk에서 점유·좌표·공간 인덱스 변경 후 기존 객체/identity lock 밖에서 reconcileMove를 호출한다.
- [CCreatureController.java 327~395, 660~675](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/action/CCreatureController.java): 기존 serializer EXEC_SIGHT를 통해 실제 시야를 재판정한다. 포화 시 기존 RefreshSight coalescing으로 복구한다. 신규 큐가 필요한 구조가 아니다.
- [L1PcInstance.java 6839~7011](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L6839-L7011): canSeeObject는 동일 map 객체 및 PC_RECOGNIZE_RANGE 기반 원래 화면 모양/거리로 판정. inSight/outOfSight/reconcileSight/refreshSight가 identity, ground 특례, known 상태를 처리한다. reconcileSight는 이미 known인 숨은 NPC도 approachPlayer를 실행한다.
- [L1NpcInstance.java 1595~1621, 1658](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L1595-L1621): SINK/Fly 출현 조건, 투명 상태 예외, HP 상태, 거리 및 공중 아이템 탐색. 단순 AOI 내부 객체 제외가 게임 동작에 영향을 줄 수 있는 실제 사례.
- [NC Creature.h 1961~1967, 2469, 2532~2536](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h): LookNeighbor, LookNeighborByNPC, LookItems, ResetNeighbor, 별도 LookNeighbor serializer 및 m_NeighborCreatureSet/m_NeighborItemSet.
- [NC SerializedMessage.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SerializedMessage.cpp): 이전 위치를 인수로 전달하는 LookNeighbor 작업 확인.
- [NC UserWorld.cpp 5112~5336](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserWorld.cpp#L5112-L5336): InSight/OutOfSight, 특수 container 및 가시성 검사, 인식 수 및 패킷 처리 역할.
- NC의 전체 LookNeighbor 내부 공간 순회 구현은 아직 확인하지 못했다. NC가 이 보고서와 동일한 경계 차분만 수행한다고 단정하지 않는다. 가져올 것은 인식 변화/주변 이벤트 역할의 분리이고, 정확한 2D 경계 차분은 RKern 자체 개선안이다.

## 2. 핵심 병목 및 목표

시야 안에서 일반 NPC가 한 칸 이동하면 주변 PC 수에 비례해 ReconcileSight 작업이 전달될 수 있다. PC 이동 시에도 주변 일반 객체의 반복 인식 작업이 발생한다. 예를 들어 NPC 100마리가 초당 2회 이동하고 각각 20명의 주변 PC에 대해 인식 검사가 전달되는 상황은 초당 4,000건의 검사 후보 규모다. 실제 부하·경합·후보 수·절감량은 실측해야 한다.

기존 바닥 아이템의 경계 차분 아이디어를 일반 PC/NPC로 확장하는 후보를 검증한다. 중요한 것은 단순 기하학적 변화가 아니라 실제 known identity/인식 동기화와 owner 이벤트까지 보존하는 것이다.

## 3. 구현 방침 및 NC 이름

1. 기존 LocalWorldMap, CWorld, CCreatureController 및 CKnownObjectContainer의 실행 소유 구조를 유지한다. NC의 LookNeighbor, InSight, OutOfSight, ResetNeighbor 명칭과 책임을 참고하여 기존 메서드의 이름을 정리한다. 필요 시 실제 역할이 일치하는 메서드만 개명하고 호출부 전수 정리. 새 AOI manager/별도 worker/queue/serializer/lock/타이머를 만들지 않는다.
2. 같은 map identity/terrain에서 정상 이동한 경우에 한해 이전 위치와 새 위치의 정확한 시야 범위 차분을 적용할 수 있는 후보를 검토한다. 기존 groundVisibleAt/groundCellSight의 좌표 관계와 PC_RECOGNIZE_RANGE=-1 화면 모양(단순 사각형 아님), 비대칭 여부, radius>=0, map 경계를 원본과 대조한다. 시야 기준은 관찰자→관찰 대상 방향으로 구분한다. 셀 단위 완전 내부/외부 판정은 수학적으로 동등한 경우에만 사용한다.
3. 관찰자에게 보내는 인식 작업(움직이는 NPC/PC에 대한 주변 PC 인식)과 움직이는 PC 자신의 인식 갱신은 별개다. 동일한 시야 경계 공식이라도 관찰 방향/비대칭 화면 모양/상태 변화와 identity를 각각 검증한다.
4. 기하학적으로 이전·현재 둘 다 내부이더라도 대상이 아직 known이 아니거나 정상 인식 패킷이 실패했으면 기존 반복 인식이 복구 역할을 할 수 있다. known 상태를 소유 스레드 밖에서 무단 변경하지 않는다. 인식 완료·동기화가 증명되는 경우에만 불필요한 작업을 제외한다. 동시 이동/가시성 변경/세션 교체/객체 ID 재사용 중 안정성을 보장할 수 없으면 기존 full reconciliation으로 fallback한다.
5. 시야 내부의 숨은 NPC approachPlayer, SINK/Fly, HP와 거리 조건, 공중 아이템 탐색, 투명 해제 이벤트, NPC onPerceive의 초기화/게임 로직을 제거하지 않는다. 단순히 경계 밖이거나 known이라는 이유로 해당 경로를 생략하지 않는다. 필요 시 기존 side effect를 별도 분류해 원본과 동일한 시점에 실행한다. 현재 시야 내 숨은 NPC의 접근 검사와 게임 상태 변경이 정확히 복원되기 전에는 일반화하지 않는다.
6. 로그인/맵 변경/텔레포트/삭제/월드 등록/인스턴스 동일 숫자 다른 terrain, 재접속/시야 초기화/재구축, 바닥 아이템 visibility epoch, 객체 교체 및 rejected SEND에 대한 복구는 기존 전체 인식 경로를 유지한다. 기존 serializer 포화 시 RefreshSight coalescing, ground repair, 실패 예외 처리도 유지한다. 인식 작업을 덜 전달해서 repair 기회를 없애지 않는다.
7. 원래의 이동 패킷 및 공격/스킬/외형/상태 broadcast 수신 범위를 변경하지 않는다. AOI 경계 최적화는 인식 작업 대상에만 적용하고 일반 이동 패킷 자체를 생략하지 않는다.
8. 기존 space index 및 thread-local scratch를 활용한다. 새로운 per-object 배열/객체/맵, per-step 임시 컬렉션, 캡처 람다, 새 큐/스레드/락 금지. 공간 셀 read lock 내부에서 PC/NPC owner 콜백 및 복잡한 게임 판정을 실행하지 않는다. 기존 lock 순서와 lock 외부 이벤트 전달을 보존한다.
9. 먼저 실제 최신 소스 및 이전 AOI 최적화(ground delta, sight refresh coalescing, known container, NPC 인덱스)를 확인한다. 이미 해결된 부분을 중복 수정하지 않는다. 확인 가능한 후보부터 독립 적용하고 기존 동작과 성능이 증명된 것만 채택한다.

## 4. 수정 후 작업자가 직접 검증

- 원본/개선판의 후보 수, 실제 인식 이벤트, 최종 known membership/identity, InSight/OutOfSight 패킷과 순서를 비교. 단순 경계 테스트만 하지 않는다. 각 방향 1칸 이동 및 셀 경계, 8방향, 화면 radius=-1/고정 radius, 화면 꼭짓점·비대칭 조건, map/instance 교체, 밀집 NPC/PC 및 바닥 아이템 혼합.
- NPC SINK/Fly 출현, 투명/GM invisible/숨김 전환, HP 조건, 접근 거리 경계, NPC AI 이벤트, 플레이어와 NPC 양방향 이동, 사망/부활/재소환, ID 재사용, 같은 ID replacement, 실제 movement/attack packet 및 상태 알림 원본 동등.
- 동시에 이동하는 두 캐릭터, NPC owner와 CIO owner 경합, 시야 이벤트 지연/재정렬, serializer 포화와 RefreshSight 복구, SEND 실패 및 재시도, disconnect/재접속/맵 이동, 객체 제거 중 이동. 유령 객체/누락/잘못된 제거/이중 생성 패킷 및 deadlock 0건.
- Java 21 전체 의존성 타입 컴파일 및 기존 AOI/occupancy/packet regression 재실행. 인게임 환경에서 NPC 추격·사냥·이동 및 시야 경계를 직접 재현한다. 실제 게임 환경이 없으면 production 기반 Java 통합 시험을 직접 수행하고 미검증 범위를 명시한다.
- 동일 환경 원본/개선 각 5회 이상 A/B. 밀집도 PC 1/20/100+, NPC 수 100/1000/실제 규모, 이동/정지 혼합, 기존 목표 5000 PC 및 대량 NPC, 바닥 아이템 밀집. 공간 셀 방문, 후보 수, ReconcileSight 실행/전달 횟수, serializer backlog/overflow, RefreshSight 빈도, CPU/move, p99, allocation/op, GC, retained heap 및 패킷 수 비교.
- 실제로 줄어든 작업 수와 CPU 개선이 확인되어야 한다. 오류가 있거나 시야 복구/게임 동작이 달라지면 해당 fast path는 채택하지 않는다. 작업자는 직접 실행한 테스트 명령, 결과, 변경 파일, 적용 커밋 및 A/B 수치를 제출한다.

이번 커밋은 보고서 등록만 완료한다. 최신 전체 SRC 변경, 실제 컴파일·인게임·부하 실측은 아직 수행하지 않았다.

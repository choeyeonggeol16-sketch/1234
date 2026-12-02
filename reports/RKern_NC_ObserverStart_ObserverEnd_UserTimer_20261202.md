# RKern / NC ObserverStart · ObserverEnd — 고스트 모드 타이머 통합

- 작성일: 2026-12-02 KST
- RKern 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인)
- NC 대조: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e
- 목표: 기존 리니지1 고스트 기능의 별도 EndGhostTask/TaskHandle 등록을 제거하고 NC 관전 모드처럼 기존 User timer에서 만료를 관리한다.
- 범위: 고스트 시작/종료/복귀 및 관련 타이머 호출부. 기존 2D 이동, 텔레포트, 점유, 게임 규칙, 네트워크 코어는 유지한다.
- 이번 커밋은 구현 및 검증 지시 보고서다. 실제 production 수정은 포함하지 않는다.

## 1. NC 실제 구현

- [UserPledge.cpp 143~277](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserPledge.cpp#L143-L277): User::ObserverStart는 기존 관전 상태/입장 조건을 검사하고 m_bIsObserving, m_vOriginalPositionBeforeObserving, m_nObservingStartTime, m_nObservingPeriod를 설정한다. User::ObserverEnd는 관전 상태를 해제하고 원래 위치로 복귀한다.
- [User.cpp 794~823](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L794-L823): 기존 User::TimerExpired 안에서 m_bIsObserving 및 CIOObject::IsInTime으로 만료를 판정하고 ObserverEnd를 호출한다. 관전 시간 안내도 같은 heartbeat에서 처리한다.
- 가져올 것은 기존 User timer와 관전 시작/종료/원위치 저장의 역할 및 명칭이다. NC의 CObserverRemains 생성, 3D 관전 위치, GM invisible 전환, 소환 금지, 과금 시간 정지, 관전 안내 메시지 등의 L2 고유 동작은 임의 이식하지 않는다.

## 2. 최신 RKern 확인

- [L1PcInstance.java 4240~4285](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L4240-L4285): beginGhost는 중복 진입 검사, 원래 x/y/map 저장, ghost/reserve 상태 변경, 기존 TeleportToLocation 실행 후 sec>0일 때 scheduleEndGhost 호출. endGhost는 _ghostHandle 취소를 시도하고 상태를 해제한 뒤 원래 위치로 텔레포트한다.
- [CIOThreadCallback.java 855~892](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L855-L892): scheduleEndGhost가 TaskHandle과 EndGhostTask를 만들고 GHOST_END 슬롯에 등록한다.
- [CIOThreadCallback.java 1353~1374](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L1353-L1374): EndGhostTask는 world SmartID와 sessionStamp 검증 후 기존 PC serializer에서 endGhost를 실행한다.
- beginGhost는 scheduleEndGhost 반환 Handle을 _ghostHandle에 저장하지 않는다. 그러나 CIO 측 세션 상태의 ghostHandle은 별도로 관리되며 GHOST_END 재등록 시 이전 핸들을 취소하고 세션 종료 시 정리한다(2034, 2349, 2541행). 따라서 전체 타이머 취소가 누락된다고 단정하지 않는다. 수동 종료 경로의 PC 필드와 CIO 소유 슬롯 불일치, 재진입 직전/직후 늦은 콜백, 이미 종료된 상태의 endGhost 재실행 가능성을 실제 재현하여 확인한다.
- 원래 heading을 복귀에 사용하지만 확인한 beginGhost는 _ghostSaveHeading을 저장하지 않는다. 전체 호출부 및 과거 동작 확인 후 별도 버그 여부를 검증한다. 의도된 고정 heading인지 확인 없이 게임 동작을 바꾸지 않는다.
- 기존 UserTimerTask와 runOnController는 USER_TIMER_TICK_MS=666L로 동작한다(82행, 1305~1345행). 기존 one-shot보다 최대 한 tick 이상의 만료 지연이 생길 수 있으므로 시간 경계를 검증해야 한다.

## 3. 구현 지시

1. NC 명칭 ObserverStart(), ObserverEnd(), IsObserving(), m_bIsObserving, m_nObservingStartTime/m_nObservingPeriod 또는 이에 대응하는 monotonic deadline 필드를 기존 L1PcInstance(User 역할)에 적용한다. isGhost/setGhost/isReserveGhost/setReserveGhost의 실제 의미와 호출을 전수 확인하고 별개 역할은 유지한다. packet opcode와 L1 클라이언트 프로토콜은 이름 변경 대상이 아니다.
2. 원래 좌표, map/instance identity, heading 및 기존 reserve 상태를 primitive 상태로 관리한다. sec<=0의 무기한 모드와 sec>0의 유한 모드를 구분한다. 매 tick 카운터를 감소시키는 방식 대신 실제 시간 비교를 사용한다. 시간 소스와 overflow 처리 및 기존 타이머 시작 시점/텔레포트 순서를 보존한다.
3. 기존 UserTimerTask.TimerExpired/runOnController의 적합한 phase에서 관전 만료를 검사한다. 비관전 PC는 빠른 조건 검사 후 반환. 관전 중 다른 phase의 예외로 만료 처리가 영구 누락되지 않아야 한다. 새로운 worker/queue/timer manager/lock/객체/래퍼를 추가하지 않는다.
4. 원래 one-shot 만료 시점과 666ms User tick 위상 차이를 측정한다. User heartbeat 자체의 등록/중단/지연/무인상점/ghost 상태 조건도 확인한다. 기존 관전 시간과 복귀 의미가 유지되지 않는 경우 단순 통합을 강제하지 않는다. 필요한 경우 기존 소유 wheel에서 allocation 없는 deadline 경로를 검토한다.
5. 기존 PC serializer의 소유 실행과 세션 identity를 재사용한다. 수동 종료, 만료, 신규 시작, 로그아웃, 맵 이동, 사망/부활과 경쟁해도 이전 관전 세대의 작업이 새 관전을 종료하거나 좌표를 덮어쓰지 않아야 한다. 종료 및 원위치 복귀는 한 번만 적용한다. 실패한 텔레포트의 처리/복구 규칙은 기존 실제 호출부 기준으로 정리한다.
6. 안전하게 통합되면 EndGhostTask, scheduleEndGhost, PC _ghostHandle, CIO ghostHandle/GHOST_END 전용 슬롯 및 모든 등록/취소 참조를 제거한다. 단, 다른 기능이 공유하는 TaskHandle, WheelTask, generic cancellation 및 세션 정리 로직은 건드리지 않는다.
7. 전체 최신 소스에서 beginGhost/endGhost/isGhost/setGhost/isReserveGhost/setReserveGhost/scheduleEndGhost/GHOST_END/_ghostSave* 및 관련 패킷·NPC 대화·공성/관전·GM 명령·텔레포트·로그아웃 경로를 전수 조사한다. 기존 고스트 기능의 공격/피격/이동/아이템/인식 제한 의미를 보존한다. NC 이름으로 변경한 뒤 호출과 참조를 모두 정리한다.

## 4. 작업자가 직접 검증

- 최신 전체 Java 21 의존성 타입 컴파일 및 호출부 전수 검색. 실제 production 관전 시작/종료/타이머 메서드 원본·개선 실행 비교.
- 유한/무기한, 중복 진입, 수동 종료, 만료, 종료 후 즉시 재진입, 이전 타이머 도착, timer admission 실패, 복귀 위치 및 heading, 텔레포트 실패/재시도. 기존 관전 목적지 및 복귀 동작이 동일해야 한다.
- 666ms User tick의 위상 전체, 지연/장시간 정지, 1초 및 실제 사용 duration, 만료 직전/직후, 시스템 시계 변경과 monotonic wraparound.
- 로그아웃/재접속/동일 ID 재사용, 세션 교체, 사망/부활, 다른 map instance, GM 명령, 무인상점 및 기존 상태 제한. stale callback, 중복 복귀, 잘못된 원위치, 영구 ghost, 기존 행동 제한 우회 0건.
- 기존 텔레포트/점유/AOI/serializer/스케줄러 회귀 실행. 실제 클라이언트에서 고스트 진입 및 복귀 검증. 인게임 환경이 없으면 실행 가능한 production 기반 테스트를 직접 실행하고 미검증 범위를 명시한다.
- 원본/개선 A/B 최소 5회. 실제 관전 사용 빈도 및 동시 관전, TaskHandle/EndGhostTask와 wheel entry 생성·등록 횟수, CPU 및 allocation/op, User heartbeat 추가 비용, 만료 지연 및 p99를 비교한다. 객체 감소와 동작 동등성 및 안전성이 확인된 경로만 채택한다.
- 작업자는 실제 변경 파일/커밋, 실행 명령/결과, 성능 수치 및 미검증 항목을 제출한다.

이번 커밋은 보고서 등록만 완료한다. 전체 호출부 조사, production 수정, 실제 빌드 및 인게임 검증은 후속 구현 단계에서 수행한다.

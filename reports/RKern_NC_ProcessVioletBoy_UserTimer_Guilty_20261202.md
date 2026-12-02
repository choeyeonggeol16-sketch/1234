# RKern / NC User::ProcessVioletBoy — 핑크네임 User 타이머 통합

- 작성일: 2026-12-02 KST
- RKern 최신 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인).
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e.
- 목표: PC마다 상주하는 AtomicInteger 및 핑크네임 전용 PinkTicker/CServerTimer를 제거하고, NC처럼 기존 User heartbeat와 primitive 시간 상태로 통합한다.
- 범위: PC 핑크네임 관리와 관련 호출부. 리니지1 PvP 규칙, 기존 30초 갱신 및 패킷, 컴패니언 별도 20초 동작 유지. 공통 네트워크, 일반 타이밍 휠, 스탯/장비/버프, 전투 공식 변경 금지.
- 상태: 구현 및 검증 지시 보고서. 생산 소스 변경은 이번 커밋에 포함하지 않는다.

## 1. NC 실제 구현 및 명칭

- [User.cpp 825~839](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L825-L839): User::TimerExpired에서 PvP 상태와 timestamp를 처리하고 ProcessVioletBoy()를 호출한다.
- [User.cpp 11245~11280](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L11245-L11280): User::ProcessVioletBoy는 m_data->m_nPKTimeStamp, 현재 시간 및 duration을 이용해 remaining을 계산한다. 만료 시 SetGuilty(0), 관계 변경 flag 갱신. 남은 시간에 따라 guilty 상태와 criminal rate를 갱신한다. 별도의 핑크네임 전용 tick 객체를 등록하는 경로가 아니라 기존 User 타이머에서 처리한다.
- [User.cpp 3573~3597](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/User.cpp#L3573-L3597): GetGuilty/SetGuilty/IsGuilty가 authoritative PvP guilty 상태를 관리한다.

가져올 것은 ProcessVioletBoy / PKTimeStamp / Guilty 상태 및 기존 User 타이머의 역할 분리다. NC의 60/120초, 2단계 보라색, criminal rate, 전장 이탈 정책, 비PK 서버 정책은 L1에 그대로 도입하지 않는다.

## 2. 최신 RKern 실제 확인

- [L1PcInstance.java 929~990](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L929-L990): _pinkNameTime은 PC 생성 시 new AtomicInteger(0), _pinkNameFuture는 전용 CServerTimer 참조. getPinkNameTime/DecrementPinkNameTime/SetPinkNameTime으로 카운터를 관리. _isPinkName은 별도 boolean.
- [L1PinkName.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1PinkName.java): 공격/지원 조건 통과 후 30초로 설정하고 기존 활성 타이머가 없으면 new PinkTicker(attacker)와 CServerTimer.fixedRateSignalOnShard(...,1000,1000)를 등록. 기존 활성 상태면 남은 시간을 재설정하고 패킷을 전송. PinkTicker는 사망 검사 및 초 단위 감소, CGameTime 기반 optional resend, 만료 시 stopPink/cancel 및 0 패킷 전송을 수행한다.
- [CServerTimer.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CServerTimer.java): 기존 wheel 위의 signal timer. 등록 시 CServerTimer 객체와 OWNER_SIGNALS permit 사용. 신규 전용 스레드는 아니지만 별도 등록과 반복 실행 비용이 존재한다.
- [CIOThreadCallback.java 1305~1345](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L1305-L1345): 기존 재사용 UserTimerTask.TimerExpired 및 runOnController가 있으며 sessionStamp/TaskHandle 확인 후 실행하고 재등록한다. USER_TIMER_TICK_MS=666L (82행). 따라서 핑크네임의 기존 1000ms 감소를 단순히 User tick마다 -- 하는 구현은 30초를 단축시키는 오류다.
- [L1PcInstance.java 6079~6084](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L6079-L6084): send_pink_name은 자기 자신에게 보내고 GM 여부에 따라 주변 broadcastFast. stopPink는 별도의 0 패킷 broadcast 의미를 가진다. onPerceive(1191~1196)도 남은 시간을 참조한다.
- [L1CompanionInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1CompanionInstance.java): 자체 m_pink_name_millis 및 20초 상태/표시(699~729, 1064~1072), PC에게 전달하는 onAction 호출(1265). 이를 PC 30초 정책과 혼합하거나 컴패니언마다 User 타이머를 새로 만들지 않는다.

## 3. 구현 지시 — NC 명칭으로 정리

1. PC의 authoritative guilty 상태를 기존 L1PcInstance(User 역할)에 통합한다. ProcessVioletBoy(), SetGuilty(), GetGuilty(), IsGuilty(), PKTimeStamp 계열의 primitive 필드를 실제 역할에 맞춰 적용한다. timestamp 단위 및 상태 표현은 Java 기존 timing wheel과 동시성 요구에 맞춘다. C++ 정수 크기/표현을 맹목적으로 복제하지 않는다.
2. 기존 L1PinkName의 적용 조건/호출 역할을 User 또는 기존 실행부에 통합한다. 독립 클래스를 유지해야 하는 이유가 없다면 L1PinkName, PinkTicker, _pinkNameFuture, get/setPinkNameFuture, DecrementPinkNameTime, AtomicInteger _pinkNameTime 및 생성부를 제거한다. 남은 시간 조회는 timestamp에서 계산하는 GetGuiltyRemainingTime 등 역할에 맞는 메서드로 정리한다. 기존 다른 기능이 사용하는 AtomicInteger나 CServerTimer 자체는 제거하지 않는다.
3. 기존 666ms UserTimerTask.TimerExpired/runOnController에서 ProcessVioletBoy를 실행한다. 핑크네임 미적용 PC는 primitive 상태 검사 후 바로 반환. 타이머마다 Runnable/Task/배열/객체 생성 금지. 별도 스레드, 큐, 반복 타이머, 신규 lock 추가 금지. 기존 타이머와 serializer를 재사용한다.
4. 현재 시간에서 남은 시간을 계산할 때 System.nanoTime 기반 단조 시간 또는 기존 CIO와 동일한 monotonic clock을 검토한다. 실제 게임 시간(CGameTime) 기반 optional 갱신과 현실 시간 만료를 혼용하지 않는다. 30초 유지, 매 재공격 시 원래 갱신 정책, 표시 초 반올림, 기존 ticker phase의 경계 차이 및 User heartbeat 지연을 측정한다. 기존 fixed-rate 감소가 실제 wall-clock 30초와 항상 같지는 않으므로 원본/개선 결과를 구분하고 승인되지 않은 시간 정책 변경을 하지 않는다. User 타이머만으로 원래 관찰 가능한 시점을 보존하지 못하면 기존 타이밍 휠의 할당 없는 deadline 처리 가능성을 검토하며, 검증 없이 불완전한 통합을 채택하지 않는다.
5. 동시 공격/지원/만료/사망은 외부 NPC/PC 실행부에서 발생할 수 있다. 일반 volatile timestamp 읽기/쓰기만으로 만료와 갱신의 경쟁을 해결했다고 판단하지 않는다. 기존 User serializer 또는 primitive VarHandle CAS 등 기존 실행 구조에 맞는 최소 비용 방식을 검증한다. 오래된 만료 처리 때문에 최신 30초 갱신이 삭제되거나 stale 0 패킷이 재적용 패킷 뒤에 전송되지 않도록 한다. 패킷 전송 및 주변 broadcast와 게임 상태 변경의 순서를 검증한다. 필요 시 기존 session epoch/identity와 이미 있는 복구 경로 활용.
6. 기존 공격/지원 적용 조건을 전부 유지한다. 일반/안전/특수존, 공성전 위치, 자기 자신, 결투 상대, 상대 lawful 음수, 핑크 상태인 상대 지원, PC/컴패니언/서먼 관련 기존 호출. 최초 적용 및 재공격 시 즉시 30초 통지, 현재 GM 처리, onPerceive에 전달되는 정확한 remaining, 만료 시 0 패킷과 사망/로그아웃 처리를 원본과 비교한다. NC의 추가 PvP 상태를 임의 도입하지 않는다.
7. 기존 PinkTicker의 optional resend 조건을 실제 실행 결과로 확인한다. CGameTime 단위와 새 핑크 연장 시점, 중간 1회 갱신, 0 통지의 횟수/순서를 원본과 비교한다. 불필요하다고 추정하여 제거하지 않는다. SEND 실패/포화, UserTimerTask의 다른 phase 예외 때문에 핑크 만료가 영구 중단되지 않는지 검증한다.
8. 전체 최신 SRC에서 L1PinkName, PinkTicker, _pinkNameTime, _pinkNameFuture, getPinkNameTime/SetPinkNameTime/DecrementPinkNameTime, isPinkName/setPinkName, send_pink_name, SC_PinkName, get_pink_name_remain_seconds, do_pink_name 및 모든 숫자 기반 호출을 전수 조사한다. 일반 공격/마법/지원/사망/부활/재접속/월드 인식/펫·서먼·컴패니언의 호출부와 PK 판정 코드 포함. 클래스/메서드 개명 후 참조 정리. COMPANION의 기존 20초와 독자적인 timestamp를 PC 30초로 덮어쓰지 않는다.
9. 기존 L1PcInstance 생성/로그인/로그아웃 및 PC session 재사용 규칙에 맞춰 초기화·정리한다. 이전 세션 또는 사망 상태의 UserTimerTask가 새 세션/부활 후 상태를 변경하지 않도록 한다. offline shop/ghost/teleport 등 User heartbeat 중단 가능 구간의 원래 핑크 동작을 확인하여 보존한다.

## 4. 작업자가 수정 후 직접 실행할 검증

- 최신 전체 SRC 전수검색 및 Java 21 의존성 타입 컴파일. 실제 production 메서드 및 기존 timer/serializer 호출 기반 테스트. NC 명칭 적용 후 구형 참조가 남지 않았는지 확인.
- 무핑크 PC, 최초 공격, 연속 공격, 만료 직전/동시 공격, 공격받는 상대/지원 조건, 결투, lawful, 안전/특수존/공성전/GM, PC/컴패니언/서먼. 기존 onAction/onHelp 각 overload 원본과 대조.
- 666ms User tick 위상 전체, 1000ms 원본 tick과 차이, 30초 구간, repeated refresh, 0초/경계, 장시간 정지 및 tick 지연, 서버 clock 조정, monotonic clock overflow 경계. 남은 시간/최종 만료/패킷 순서 및 횟수 확인.
- 사망 중 갱신/부활, 로그아웃 및 다른 캐릭터 재접속, 캐릭터 ID 재사용, 맵 이동, 기존 시야 진입 시 remaining, GM의 self/broadcast 차이. 컴패니언 20초 및 주인에게 전달하는 동작 유지.
- 2개 이상 PC/외부 실행부가 같은 대상에 동시에 갱신을 요청하거나 만료 처리와 경합하는 테스트. stale expire, 중복 timer/패킷, 유실된 갱신, 영구 핑크, 음수 remaining, session 교체 후 상태 오염 0건.
- SEND 실패, serializer backlog/reject, heartbeat exception, shutdown. 타이머 통합 후에도 상태가 영구 잔류하지 않아야 한다. 신규 fallback task/lock을 함부로 추가하지 않는다.
- 전체 PvP/공성/컴패니언/스킬/네트워크/스케줄러 회귀를 실제 실행하고 가능하면 인게임에서 상태와 패킷을 확인한다. 환경이 없으면 직접 실행 가능한 production 기반 테스트를 수행하고 인게임 미검증 범위를 명시한다.

## 5. 성능 검증 및 채택 조건

- Java 21 동일 조건에서 원본/개선 각 5회 이상 A/B. PC 1/100/1024/5000, 무핑크·일부·전원 핑크, 집중 PvP와 지속 갱신/만료 혼합.
- 측정: PC당 retained heap/JOL 또는 힙덤프, new AtomicInteger/PinkTicker/CServerTimer 및 wheel ticket 할당 수, wheel 등록·실행 횟수, OWNER_SIGNALS permit 사용, CPU/op, p99 및 패킷 수.
- 5000 PC라면 현재 PC 생성 경로의 AtomicInteger 5000개 제거가 구조적 목표다. 활성 핑크 PC 수만큼의 전용 ticker/timer 등록 제거 효과는 별도로 측정한다. 기존 User heartbeat에 추가되는 검사 비용도 포함해 실제 CPU 개선을 확인한다.
- 동등성과 안전성이 증명된 구성만 기본 경로로 채택한다. 소스상 객체 제거와 실제 할당·메모리 개선은 구분한다. 사용자에게 별도 JVM 옵션을 요구하지 않는다.
- 실제 변경 파일, 적용 commit, 직접 실행한 테스트 명령·결과·A/B 수치 및 미검증 항목 제출. 테스트 계획만 보고하거나 실행하지 않은 검증을 통과로 주장하지 않는다.

이 커밋은 보고서 등록만 완료한다. 실제 소스 수정, Java 21 전체 빌드, 인게임 및 성능 실측은 아직 실시하지 않았다.

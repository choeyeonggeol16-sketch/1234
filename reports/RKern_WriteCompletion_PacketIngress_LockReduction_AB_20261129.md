# RKern — WRITE 완료 Serializer 및 빈 PacketIngress 락 절감 실험

작성일: 2026-11-29 KST
상태: 소스 확인을 기반으로 한 구현·검증 지시서. 후보 코드 수정, 컴파일, 벤치마크는 아직 수행하지 않았다.

## 1. 기준 및 범위

- 운영 누적 기준: `rkern/gameplay-optimization-20261129` @ `ead7a586ed6c9b3bf439529ee6b7fd1b9b545479`.
- 해당 커밋의 CSocket, CExecutionSerializerFast, CIOSocket, CSelectorTransport, CIOThreadCallback 실제 소스를 재확인했다.
- 사용자가 더 최신 Selector 최적화 소스를 보유한 경우 그 커밋에 아래 문제가 여전히 존재하는지 먼저 대조하고, 동일 커밋에서 대조군과 후보를 분기한다.
- 별도 실험 브랜치 권장: `rkern/selector-write-completion-ingress-lock-ab-20261129` (보고서 작성 시 생성하지 않음).
- 수정 범위는 아래 두 후보로 제한한다. 기존 고정 Selector, 게임 실행권, 타이밍 휠, SEND 병합, 암호화, 방송, 패킷 정책 및 자원 수명을 그대로 유지한다. Mailbox, READ/SEND fusion, 풀, DB, NPC 등 다른 최적화를 섞지 않는다. 새 스레드·큐·클래스 및 패킷별 객체 할당 금지.
- 1번은 FIFO 티켓 관련 원자적 RMW 감소 후보이고, 2번은 빈 큐에서 실제 ReentrantLock 진입 생략 후보이다. 확인한 것은 실행 경로이며 병목의 크기와 개선 효과는 아직 실측하지 않았다.

## 2. 후보 W — 정상 WRITE 완료의 불필요한 FIFO 티켓 생략

### 2.1. 실제 호출 경로

- [CSelectorTransport.writeRawReady(), completeWrite() (383~435행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/transport/selector/CSelectorTransport.java#L383)
- [CSocket.onRawWrite(), publishWriteCompletion() (513~550행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CSocket.java#L513)
- [CSocket.tryRetireCommittedWriteAcrossUnpublishedSend() (600행 이후)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CSocket.java#L600)
- [CExecutionSerializerFast.serializeSocketCallback(), drainSocketCallbacks() (104~148행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CExecutionSerializerFast.java#L104)
- [CExecutionSerializerFast.drainSocketCallbacksOwnedReady(), drainSocketCallbacksAcquired() (155~296행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CExecutionSerializerFast.java#L155)
- [CSocket.drainWriteCompletion(), completeWrite() (654행, 1008행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CSocket.java#L654)

고정 Selector의 일반 송신은 WRITE 등록 시 버퍼를 보관하고, 실제 channel.write() 반환 이후 바이트 수를 completeWrite()로 전달한다. transport의 pending WRITE 상태를 정리한 뒤 CSocket.onRawWrite()로 진입한다.

기존 경로(Serializer 외부, FIFO 비어 있음, 이미 반환한 일반 WRITE):
```text
channel.write()
 -> completeWrite()
 -> CSocket.onRawWrite()
 -> publishWriteCompletion()
    WRITE_EVENT CAS(0 -> event)
    deferOwnerInlineWriteCompletion(): 해당하지 않음
    tryRetireCommittedWriteAcrossUnpublishedSend(): pending == 0이면 false
 -> serializeSocketCallback(SOCKET_WRITE_COMPLETE, event)
    SOCKET_PENDING CAS(+1)
    SOCKET_TICKET getAndAdd(+1)
    인자 및 callback slot release publication
    SOCKET_DRAINING CAS(0 -> 1)
 -> drainSocketCallbacksOwnedReady()
    FIFO slot acquire/clear, head 증가
    WRITE_EVENT CAS(event -> 0)
    drainWriteCompletion(event)
    SOCKET_PENDING getAndAdd(-1)
 -> 기존 소유권 반환 / ready 재검사
```

위 경우 완료 하나를 소비하기 위해 payload가 없는 WRITE_COMPLETE 제어 티켓을 발행하고 곧바로 같은 스레드에서 소비한다. 이미 serializer owner 내부 직접 실행, provider 호출 중 inline deferral, 미발행 예약 앞의 committed WRITE prefix 처리 등은 구현되어 있으므로 중복 구현하지 않는다.

### 2.2. 최소 변경 후보

첫 후보는 **transport 고정 owner의 성공한 일반 단일 WRITE 완료**만 대상으로 한다. gather, 실패, 종료, partial write 등은 우선 기존 경로를 그대로 유지한다. 실제 코드를 따라 안전한 단일 완료를 식별할 수 있는지 먼저 확인한다.

- `WRITE_EVENT.compareAndSet(0,event)`는 그대로 유지. 중복 완료를 차단하고 기존 single in-flight WRITE 계약을 보존한다.
- `_socketPosting` 및 inline 완료 보호는 그대로 유지한다. 기존 provider 호출이 아직 반환하지 않은 경로에는 적용하지 않는다.
- serializer가 이미 현재 스레드에 속한 경우 기존 직접 실행 경로를 재사용한다.
- idle fast path는 transport owner이며 정상 lease가 완료된 경우, `_closed/_closing`, `SOCKET_PENDING == 0`, `SOCKET_TICKET == _socketHead`, `SOCKET_START_PENDING == 0` 등으로 제한한다. `SOCKET_DRAINING.compareAndSet(0,1)`로 **기존** 실행권을 획득한 뒤 FIFO 및 상태 조건을 다시 검증한다. transport owner라는 이유만으로 serializer 또는 state lock을 건너뛰지 않는다.
- 안전한 직접 소비가 확정되면 기존 `WRITE_EVENT.compareAndSet(event,0)` 및 `drainWriteCompletion(event)`를 사용한다. `_socketOwner`, 재진입과 inline 완료 관련 상태를 기존 계약과 일치시킨다. 완료 티켓을 발행하지 않으므로 pending/head/ticket을 가짜로 증가시키거나 감소시키지 않는다.
- 기존 `drainSocketCallbacksAcquired()`를 finally에서 이용하여 선행/후속 작업 처리, 소유권 반환 및 release/recheck를 보존한다. 기존 volatile StoreLoad 경계를 약화하지 않는다.
- 획득 후 재검사에서 경쟁이 발견되면 직접 실행하지 않는다. **실행권을 획득한 후의 fallback**은 기존 미발행 SEND 뒤 committed WRITE prefix 처리 조건 및 FIFO 등록 경로와 같은 의미로 구현한다. 필요하면 기존 티켓 발행 부분을 소유권 내에서도 직접 실행 분기를 타지 않는 공통 helper로 분리한다. 이때 아직 실행 중인 serializer에 `serializeSocketCallback()`를 무조건 호출하면 direct 분기로 들어갈 수 있으므로 금지한다. 미발행 head 뒤에 완료를 무조건 넣어서 WRITE 회수가 정체되는 것도 금지한다.
- 이미 소비된 완료를 실행권 반환 후 재게시하지 않는다. 연속 두 WRITE의 encoded event 값이 동일할 수 있으므로 event 값 동일성만으로 완료의 동일성을 판정하지 않는다. close/prefix/inline 경로와 정상 FIFO 경로가 하나의 완료를 이중 소비하지 않는다는 사실을 경계 테스트로 입증한다. 재검사 실패 후 안전한 기존 경로 복귀를 증명할 수 없으면 후보를 폐기한다.

목표는 fast path 적중 시 SOCKET_PENDING 증가/감소와 SOCKET_TICKET RMW 및 ring slot 기록/소비를 줄이는 것이다. 기존 WRITE_EVENT CAS 2회, 실행권 CAS, `completeWrite()`의 `_stateLock`, 버퍼 풀 소유권, 송신 대기 바이트/프레임 회계는 변경하지 않는다.

### 2.3. 필수 정합성 검증

1. 정상 WRITE, 짧은 연속 WRITE, 같은 크기 완료 반복, 다음 WRITE 재진입 및 외부 SEND와 교차.
2. serializer CAS 직전/직후 및 재검사 전후에 foreign producer가 티켓을 예약·발행하는 경합. 미발행 head, SEND_START, 기존 prefix/inline 완료의 순서 및 진행 보존.
3. partial WRITE, gather, 실패, 0바이트, graceful close, abort, 동시 close/reconnect. 정상 경로만 적용하더라도 모든 기존 fallback을 회귀 검증한다.
4. 정확한 rolling cipher/전체 wire bytes/FIFO, 중복 완료 처리 없음, 이중 반환 및 lease 조기 반환 없음, 회계 음수 없음. SEND backpressure와 READ 재개 정상.
5. 다중 생산자, 포화 512-slot serializer(실제 admission 제한 504), 미발행 producer의 진행 및 종료 시 잔여 작업/lease 0.

별도 계측 회차에서 WRITE 완료 수, direct 적중 및 fallback 이유, WRITE_COMPLETE 티켓 수, 원자 연산 횟수, state lock 횟수, CPU/완료 및 CPU/응답을 기록한다. 정상 고정 Selector에서 적중률이 충분하지 않으면 변경을 채택하지 않는다.

## 3. 후보 Q — 빈 PacketIngress에서 poll()/isEmpty() 락 생략

### 3.1. 실제 호출 경로

- [CIOThreadCallback.enqueuePacketImmediate() (369~381행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L369)
- [CIOThreadCallback.CIOThread.signalWork(), preparePark(), finishPark() (1530~1559행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L1530)
- [CIOThreadCallback.CIOThread.packetIngress (1631~1635행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L1631)
- [CIOThreadCallback.CIOThread.runOwnerPass() (2347~2378행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L2347)
- [CIOThreadCallback.CIOThread.run(), 종료 drain (2390~2453행)](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L2390)
- [OpenJDK 21 ArrayBlockingQueue](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/java/util/concurrent/ArrayBlockingQueue.java): poll(), size() 및 isEmpty()가 이용하는 size 경로의 lock 확인.

기존 packetIngress는 bounded ArrayBlockingQueue이다. producer는 synchronized(owner)에서 running을 확인하고 offer()한 뒤 signalWork(true)를 호출한다. owner pass는 최대 MAX_PACKET_BURST=64를 poll()하고, 마지막에 isEmpty()로 backlog를 확인한다.

```java
for (int drained = 0; drained < MAX_PACKET_BURST && running; drained++) {
    PacketTask packet = packetIngress.poll();
    if (packet == null) break;
    // 기존 핸들러
}
turnSleepMs = lastWheelAtMs + WHEEL_TICK_MS - nowMs();
turnBacklog = !packetIngress.isEmpty();
```

큐가 비어 있으면 첫 poll()에서 ReentrantLock 1회, isEmpty()/size()에서 1회 진입한다. 즉 빈 owner pass마다 두 번의 락 획득이 발생한다. 이는 SocketChannel의 일반 READ 완료가 큐를 통과한다는 뜻이 아니다. 고정 Selector는 직접 패킷 처리하므로 빈 ingress pass의 비중과 실제 queue 이용률을 먼저 계측한다.

### 3.2. 최소 변경 후보

기존 ArrayBlockingQueue와 admission/shutdown monitor를 유지하고 `CIOThread`에 primitive volatile 작업 힌트 하나를 검토한다. 큐 자체를 교체하거나 없애지 않는다. 빈 경로에서 poll()/isEmpty()를 둘 다 생략하는 것이 목표다.

- 모든 성공한 offer가 publication 힌트를 갱신하도록 전체 호출부를 조사한다. 실패/거절 시 존재하지 않는 작업을 게시하지 않는다.
- 예시 프로토콜: `volatile boolean packetIngressMayHaveWork`. 생산자는 기존 synchronized(owner) 안에서 offer 성공 직후 true를 publish하고 기존 순서로 signalWork(true)를 호출한다. 소비자는 false이면 빈 큐의 두 락을 생략한다. true이면 기존 64개 budget으로 drain한다.
- false로 내리는 작업은 producer와 같은 synchronized(owner) 경계에서 실제 큐가 비었는지 재검사한 후 수행한다. 힌트를 단순히 false로 대입하거나 poll()==null만 믿고 끄지 않는다. producer가 동시에 offer했을 때 notification을 덮어써서 작업을 누락하는 race를 방지한다. 예시 방식의 busy-path 추가 monitor 비용도 측정한다. 더 저비용 프로토콜은 별도 검증 후보로 취급한다.
- producer가 offer 성공과 힌트 publication 사이에서 멈춰 있거나, 소비자의 힌트 조회와 preparePark() 사이에 새 작업이 도착할 수 있다. 기존 WAKE_GATE의 0/1/2 protocol, signalWork(), selector.wakeup(), unpark()를 그대로 보존하고 lost-wakeup 시험을 실시한다. 힌트가 false인 순간만으로 정확한 큐 공백이나 종료 완료를 판단하지 않는다.
- turnBacklog 및 shared-turn 조건에서 hint를 사용하더라도 기존 timer 진행, MAX_PACKET_BURST, 다음 pass 및 wakeup이 동등해야 한다. 기존 고정 owner 기본 실행 경로에서 먼저 검증한다.
- resize/bind와 shutdown은 실제 큐를 검사하고 실제 poll/cancel을 수행한다. 종료 시 힌트만 보고 drain을 건너뛰지 않는다. owner admission과 running=false의 기존 상호 배타성을 유지한다.
- `size()`, `isEmpty()`를 또 호출하여 빈 경로의 락을 되살리지 않는다. 작업이 있는 경우의 FIFO, bounded rejection, 정확히 한 번 run 또는 cancel, 버퍼 수명 보존.

### 3.3. 검증

- 큐 비어 있는 수백만 owner pass에서 poll/isEmpty 생략 횟수, CPU 절감 확인. 지속 TCP 부하와 실제 외부 ingress 부하를 분리하여 측정한다.
- 1/여러 producer, 빈 큐 전환 직전/직후, offer 후 hint publish 지연, hint clear 직전/직후, preparePark()/finishPark()와 동시 enqueue, selector blocking wait 중 enqueue의 작업 누락/지연 검증.
- FIFO, 최대 64개 drain, bounded capacity 및 거절, owner 중지와 enqueue 경쟁, 예외 후 다음 작업 실행, resize/bind/start/stop/restart, 모든 accepted task run-or-cancel exactly once.
- 게임 timer cadence, ingress 지연, 새 I/O 준비 이벤트 처리, 과도한 spin/wakeup 및 종료 시 잔여 큐/lease 0 확인.
- 빈 경로 락이 사라져도 busy-path 추가 락 때문에 외부 producer 집중 부하가 퇴행하면 채택하지 않는다.

## 4. 독립 A/B 시험 및 채택 기준

| 후보 | 변경 |
| --- | --- |
| A | 최신 기존 고정 Selector 그대로 |
| W | WRITE 완료 fast path만 |
| Q | 빈 PacketIngress fast path만 |
| WQ | W와 Q 각각 독립 검증에서 통과한 경우에만 결합 |

기존 암호화 TCP runner를 재사용한다.
[GameSendBenchmark.java](https://github.com/choeyeonggeol16-sketch/1234/blob/4f99cfc43463b5c87091aabce021378b97327858/rkern/docs/jproring_cio_integration_20261120/GameSendBenchmark.java) /
[run_game_ab.py](https://github.com/choeyeonggeol16-sketch/1234/blob/4f99cfc43463b5c87091aabce021378b97327858/rkern/docs/jproring_cio_integration_20261120/run_game_ab.py).

- 동일 Windows/JDK21/CPU 예산/고정 worker 수/암호화/응답 바이트/클라이언트로 교차 순서 독립 JVM 최소 5쌍. 1,024 연결 포화 W1/W8, 5,000 연결 혼합(활성 1,000 및 실제 offered rate 표시), 재접속, 외부 생산자 SEND 및 PacketIngress 활성 부하, 느린 수신자, 60초 이상 지속 혼합. 동일 측정 구간에서 서버 CPU 및 완료 응답 수를 집계하고 종료 비용을 분리한다.
- 비교 지표: 응답/초, 프로세스 CPU µs/응답, 전체 RTT p50/p99/p99.9, RECV/SEND 대기, 할당량, RSS, WRITE 호출/응답, 재전달/거절/오류, timer 지연. 계측 ON/OFF를 분리하고 추가 counter의 공유 atomic 비용을 성능 결과에 섞지 않는다.
- A와 후보의 wire 결과, 순서, 자원 수명 및 종료 정합성 동등성을 먼저 검증한다. 전체 Java 21 타입 컴파일과 관련 회귀 필수. race/유실/중복/교착/누수가 하나라도 나오면 중단한다.
- 기존 사용자 관측치 12.50µs 및 p99 0.61ms는 참고값이다. 다른 회차/부하의 결과를 동일 회차 대조군으로 사용하지 않는다. 1번/2번 각각 실제 성능 이득이 반복되고 다른 중요 부하에서 퇴행이 없을 때만 적용한다.
- 실험 결과에는 기준/후보 SHA, 변경 파일, 원시 CSV/JSON, 명령, 환경, 정합성 결과, 미검증 항목을 기록한다. 개선이 없다면 기존 소스를 유지한다.

이번 보고서는 1번 WRITE 완료 Serializer와 2번 빈 PacketIngress에만 한정된다. 운영 소스나 실험 브랜치를 변경하지 않았다.

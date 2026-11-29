# RKern — 일반 SEND 반복 _stateLock 진입 절감 실험 (4번)

작성: 2026-11-29 KST
상태: 실제 소스 대조를 기반으로 한 구현·A/B 검증 지시서. 아직 후보 구현, 컴파일, 성능 측정 없음.

## 1. 범위 및 기준

- 확인한 운영 누적 기준: `rkern/gameplay-optimization-20261129` @ `ead7a586ed6c9b3bf439529ee6b7fd1b9b545479`.
- 최신 사용자 수정본 또는 앞선 실험의 채택본이 별도로 존재할 수 있으므로, 실제 실험 시작 시 해당 최신 SHA를 고정하고 아래 호출 경로가 남아 있는지 대조한다. 같은 SHA에서 대조군과 후보를 분기한다.
- 실험 브랜치 권장: `rkern/selector-general-send-statelock-ab-20261129` (보고서만 작성하며 브랜치는 생성하지 않음).
- 이번 범위는 4번, 일반 `IPacketWriter` SEND의 중복 state lock 진입이다. 앞서 제안한 WRITE 완료 fast path(W), 빈 PacketIngress(Q), RECV fusion, mailbox, packet-size learning 및 다른 최적화를 동시에 변경하지 않는다.
- 기존 고정 Selector, 암호화, SEND 병합, broadcast 정책, 512슬롯 FIFO(504 admission 한도), backpressure, 버퍼 수명, CIO/NPC/CacheD 소유권을 보존한다. 새 스레드/공용 큐/클래스 및 패킷별 보조 객체 추가 금지.

## 2. 실제 실행 경로와 불필요한 락 후보

소스 기준:
- [CUserSocket.tryWritePacketInternal() 1752~1895](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L1752)
- [CUserSocket.stageOutboundFrameLocked() 1299~1369](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L1299)
- [CUserSocket.acceptStagedSend() 1419~1502](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L1419)
- [CUserSocket.claimSingleFlushOwnerLocked()/commitSingleFlushSendLocked() 1504~1567](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L1504)
- [CUserSocket.commitStagedOutboundFrameLocked() 1569~1650](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L1569)
- [CUserSocket.SendBurst.flush() 348행 이후](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java#L348)
- [CExecutionSerializerFast](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CExecutionSerializerFast.java)
- [CSocket.driveWriteOnce()/completeWrite()](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CSocket.java#L810)
- [IPacketWriter](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/packet/IPacketWriter.java), [CBytesPacket](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/packet/CBytesPacket.java), [Assemble](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/buffer/Assemble.java), [CIOBufferEx](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CIOBufferEx.java).

일반 단일 SEND(병합되지 않은 별도 lease)의 기존 경로:

```text
tryWritePacketInternal()
  _stateLock #1: 연결/byte/lease cap 확인
                 pending CAS, ticket 예약, _reservedDirect 증가
  unlock
  acquireSend() + beginPacket() + packet.writeData() + notePacketSize()
  _stateLock #2: 예약 회수, 병합 또는 stageOutboundFrameLocked()
                 bytes/frame 회계 및 SEND_ENQUEUE publication
  unlock
  finishStagedSend() -> serializer 실행
  _stateLock #3: acceptStagedSend()
                 staged 회수, header seal/lease publish, _writing/queue 연결
                 조건부 next-WRITE 선택
  unlock
  postWrite()/kickWrite() 또는 기존 burst 종료까지 보류
  ... 실제 SocketChannel.write() 및 완료 처리 ...
```

세 번은 해당 일반 경로의 코드상 진입 횟수이며 모든 송신 패킷이 항상 세 번 락을 잡는다는 뜻은 아니다. 이미 packed tail, action fast path, burst flush, staged WRITE selection 등 별도 최적화가 존재한다. WRITE 완료 락은 이번 후보에서 변경하지 않는다.

첫 번째와 두 번째 락이 분리되어 있는 이유는 임의의 packet.writeData()를 socket lock 밖에서 실행하면서 **인코딩 전에 payload FIFO 순번을 예약**하기 위해서이다. 두 락을 일괄 합쳐 임의 패킷 인코더를 락 안으로 넣으면 교착, 긴 보유 시간, 타 소켓 방송 재진입, 외부 생산자 정체가 발생할 수 있다.

고정 transport owner도 외부 NPC/방송/DB 완료의 SEND 및 close와 경합한다. peer.isOwnerThread()만으로 _stateLock 또는 serializer의 실행권을 생략해서는 안 된다.

## 3. 후보 S1 — 등록/채택을 동일 락에서 처리 (우선)

목표: 일반 SEND에서 안전한 경우 #2와 #3을 통합한다. 첫 번째 FIFO 예약 락과 락 밖 일반 인코딩은 그대로 유지한다. 목표는 3회→2회이며 실제 적중률을 측정한다.

### 3.1. 구현 정책

1. 기존 tryWritePacketInternal()의 admission, pending/ticket 예약 및 외부 인코딩을 변경하지 않는다. packed/tail, 실패, pool 고갈, shutdown 경합은 기존 경로로 보낸다.
2. 두 번째 _stateLock을 잡은 상태에서 정상 encode/검증과 stage를 기존 의미대로 완료한다. 이미 SEND_ENQUEUE가 발행되어 있다면, 해당 slot이 현재 _socketHead이며 lease가 정확히 일치하는지 확인한다.
3. 기존 `claimSingleFlushOwnerLocked()`와 `commitSingleFlushSendLocked()`의 안전 계약을 참고한다. 두 메서드는 현재 sole 8-byte action에 특화되어 있으므로 단순 조건 삭제로 일반 패킷에 확대하지 않는다. 일반 패킷 전용으로 검증 가능한 최소 분기 또는 공통 locked helper를 추출한다.
4. 최초 후보는 transport owner, 정상 단일 lease, 기존 producer lease 및 tail encoder 없음, no close, no read pause, 기존 WRITE/queued/gather 없음, 다른 staged/reservation 없음, 기존 completion/start event 없음, 현재 head의 예약 티켓 하나라는 제한 조건을 사용한다. `SOCKET_DRAINING.compareAndSet(0,1)`으로 기존 serializer token을 안전하게 획득한 뒤 head/ticket/pending/slot/lease 및 lifecycle을 재검증한다. _stateLock 밖에서 control 티켓이 예약될 수 있으므로 최초 조건만으로 확정하지 않는다.
5. 기존 `acceptStagedSend()`가 락 안에서 수행하는 staged 감소/pack pointer 정리/commit/accounting/WRITE 선택 부분을 공통 helper로 재사용한다. 콜백 링을 소비하는 경우 기존 head 이동 및 slot clear, _socketExecutingTicket, pending 감소 시점과 예외 처리 계약을 그대로 지킨다. 현재 티켓을 소비하기 전에 commit 성공/실패 처리와 소유권 이전 경계를 확정한다. 이미 발행된 슬롯을 외부 drainer가 소유하고 있으면 절대로 직접 소비하지 않는다.
6. 기존 SendBurst의 지연 송신 계약을 유지한다. burst owner/threshold가 송신 시작을 보류하면 기존과 동일하게 보류하며 즉시 postWrite하지 않는다. 기존 병합 기회를 없애거나 추가 write()를 유발하지 않는지 계측한다. 처음에는 해당 조건을 증명하지 못한 burst는 fallback으로 남긴다.
7. 실제 postWrite()/postGather()/kickRead()/사용자 drain callback/close notification은 기존처럼 _stateLock 밖에서 실행한다. 가능한 경우 기존 fused WRITE selection을 활용하고, partial/gather/foreign pending/inline completion 처리의 의미를 변경하지 않는다.
8. serializer token 획득 후 재검증 실패 시 해당 ticket을 임의 취소/재예약하지 않는다. 원래 SEND_ENQUEUE를 유지하고 락 해제 후 기존 `drainSocketCallbacksAcquired()` 경로에서 정상 소비하도록 한다. token 획득 성공 후 모든 정상/예외 경로에서 기존 release/recheck를 실행한다.
9. stage 성공은 SEND admission이며 delivery가 아니다. 이후 commit이 실패하면 기존 acceptStagedSend()와 같은 buffer/accounting 반환 및 연결 종료 처리와 반환값 의미를 유지한다. 이미 소유권이 넘어간 lease를 호출자가 다시 반환하게 하지 않는다.

S1의 성공 기준은 lock 횟수 감소뿐 아니라 기존 패킷 병합률, write()/response, FIFO, backpressure와 버퍼 수명의 보존이다. 단순히 acceptStagedSend() 안의 lock()을 삭제하거나 reentrant 호출로 감싸서는 실제 락 비용과 안전성이 개선된다고 가정하지 않는다.

## 4. 후보 S2 — 제한된 인코더의 예약/조립/등록 통합 (후순위, 독립 시험)

목표: #1/#2 자체를 한 번으로 줄일 가능성을 검증한다. S1과 독립적으로 먼저 비교한다. 일반 인코더를 lock 아래로 이동하는 변경은 금지한다.

최초 대상은 정확히 `packet.getClass() == CBytesPacket.class`인 소형 패킷으로 제한한다. 실제 CBytesPacket은 private final byte[]의 길이를 maximumWireBytes()로 알려 주고 본문을 Assemble.writeBytes()로 복사한다. subclass는 write/writeData/크기 동작이 다를 수 있어 제외한다. DirectTail 구현이라는 사실만으로 임의 인코더의 부수 효과 없음이 보장되지는 않는다.

- 정확한 wire 길이 및 소형 상한(예: 256B)을 실험 조건으로 먼저 설정한다. 큰 패킷, 문자열/Proto 인코더, 호출자 게임 상태 접근, 외부 callback, 반복/블로킹 가능 인코더는 기존 경로 유지.
- allocation/first-use/direct buffer 확보, 클래스 메타데이터 초기화 및 큰 copy가 _stateLock 보유 시간에 들어가지 않도록 설계한다. 기존 풀을 변경하지 않고 이를 보장하기 어려우면 S2 구현을 중단한다.
- 풀 lease를 먼저 준비하는 방식을 선택한다면 아직 payload FIFO admission이 발생한 것이 아니므로 외부 producer와의 순서 및 pool exhaustion/reject 의미를 명시적으로 검토한다. cap 검사 전에 풀을 소모하는 새 부작용, pre-admission 실패가 기존 경로의 결과를 바꾸는 경우를 허용하지 않는다. 준비한 lease는 실패/fallback/close에서 정확히 한 번 반환한다. 먼저 encode하여 후에 ticket을 얻는 방식으로 원래 예약 순서를 바꾸지 않는다.
- 기존 state lock 및 ticket admission 성공 후에만 실제 bounded bytes 복사를 수행한다. queue/byte/lease cap 재검사, _reservedDirect 및 pending/ticket 회계, 오류 취소와 stage를 기존 의미로 완료한다. 임의 lock-free plain field 변경은 금지한다.
- SEND 병합 및 cipher 순서 유지. 정상 작은 패킷에서만 락 1회 감소를 목표로 하고, hold time·외부 producer wait p99가 악화되는 경우 폐기한다.
- 실제 소스 호출부와 계측상 CBytesPacket 적중률이 낮거나 경계 동등성을 증명하지 못하면 S2를 채택하지 않는다. 기존 packet-size learning 제거는 별도의 5번이므로 이번 변경에 포함하지 않는다.

S2는 안전한 구현이 확인되었을 때만 수행하는 조건부 후보이며, 현재 정합성 증명이 완료된 알고리즘이나 성능 향상 보장이 아니다. S1만 통과하면 S1만 사용한다.

## 5. 필수 정확성 검증

- 동일 opcode/length/rolling cipher/전체 wire bytes 및 순번, 단일 응답/연속 응답/혼합 패킷, 일반 IPacketWriter와 CBytesPacket subclass/DirectTail 구분.
- 2개 이상 외부 producer + transport owner 동시 SEND. reservation 직전/직후, encode 도중, stage publication 전후, serializer CAS 직전/직후, 이미 claim된 head 및 unsealed head, SEND_START/WRITE_EVENT와의 경합.
- burst/packing, 16KiB/64KiB lease 경계, tail pinning, 실제 부분 WRITE/gather, slow reader, SEND/READ high-low watermark, 외부 SEND 폭주.
- 인코딩 예외, 용량 초과 retry, pool exhaustion, 504 ticket 한도, queue/byte cap, cancel ticket, 종료 중 인코딩/commit, graceful close/abort/reset/reconnect. accepted/rejected/closed 반환 의미 동등.
- FIFO head/ticket/pending 및 staged/reserved/writing/frame/byte 회계 음수·유실 없음. buffer use-after-release/중복 반환 0, 종료 시 모든 lease 회수와 callback 취소 완료.
- 콜백 재진입, 동시 close, encoder 실행 시 state lock 보유 여부, 락 순서 역전과 watchdog stall 확인. 모의 회귀뿐 아니라 실제 TCP에서 암호화된 wire 전체 검사 및 장시간 multi-producer stress 실행.
- 전체 JDK21 타입 컴파일, 기존 회귀 및 추가 경합 시험이 먼저 통과해야 한다. 하나라도 실패하면 성능 점수와 관계없이 해당 후보 중단.

## 6. 성능 A/B

| 구성 | 변경 |
|---|---|
| A | 최신 고정 Selector 그대로 |
| S1 | stage→accept의 중복 락만 통합 |
| S2 | 검증된 제한적 인코더의 예약→등록 락 통합만 |
| S12 | 각각 독립적으로 우세하고 정합성 검증을 통과한 경우만 결합 |

실제 CIOServer 경로를 사용한다. 간이 암호화 TCP echo만으로 해당 CUserSocket 락을 측정했다고 주장하지 않는다.
[GameSendBenchmark.java](https://github.com/choeyeonggeol16-sketch/1234/blob/4f99cfc43463b5c87091aabce021378b97327858/rkern/docs/jproring_cio_integration_20261120/GameSendBenchmark.java) /
[run_game_ab.py](https://github.com/choeyeonggeol16-sketch/1234/blob/4f99cfc43463b5c87091aabce021378b97327858/rkern/docs/jproring_cio_integration_20261120/run_game_ab.py) 재사용, 최신 개선 runner가 있으면 동일 기준에서 사용.

- 동일 Windows/JDK21/CPU 예산/worker 2개(추가 4개 별도)/JVM/프로토콜. 독립 JVM 교차 순서 최소 5쌍. 1,024 포화 W1/W8, 5,000 혼합 활성 1,000/16,000req/s 및 기존 혼합, 재접속, 외부 producer SEND/방송 부하, slow reader, 최소 60초 지속.
- bytes/general/mixed 응답 종류, 256B·4KiB, 작은 burst를 분리한다. 후보 fast path 적중/실패 조건과 실제 wire 응답 동일성을 확인한다. 응답 종류나 암호화·생성 비용을 후보에만 유리하게 바꾸지 않는다.
- **별도 계측 회차:** _stateLock 획득/응답(예약, commit, accept, flush, completion을 분리), contended 횟수·wait/hold time, fast path 적중률과 fallback 사유, Serializer ticket/RMW, 버퍼 풀 대여, write()/response, SEND 병합률, 외부 producer 지연. 측정 counter의 atomic 비용을 본 성능 시험에 넣지 않는다.
- **채택용 비계측 회차:** 처리량, 프로세스 CPU µs/응답, 전체 RTT p99/p99.9, READ/SEND 대기, allocation/response, RSS, 오류/거절, worker stall, 느린 수신자/타이머 진행. CPU 집계와 응답 분모의 측정 구간 일치, close 비용 분리.
- 락 진입 횟수 감소만으로 채택하지 않는다. 반복 실측에서 CPU/처리량 이득 및 중요한 부하에서 p99·외부 producer 정체·write 호출 회귀 없음이 확인된 경우만 채택한다. 이전 12.50µs/0.61ms 등 다른 회차의 결과는 동일 시험의 대조군으로 사용하지 않는다.
- W/Q 등 다른 최적화는 본 결과를 독립 검증한 후 채택된 코드끼리 다시 교차 측정한다. 기준/후보 SHA, 변경 파일, 실행 명령, 환경, 원시 CSV/JSON, 통과/실패 및 미검증 항목을 보고한다.

결론: 일반 SEND의 락이 실제 여러 번 들어가는 것은 확인했다. 안전한 첫 목표는 임의 인코더를 락 안으로 옮기는 것이 아니라 기존 FIFO 소유권 아래 stage/accept 경계를 통합해 한 번의 진입을 줄이는 것이다. 아직 운영 코드 및 실험 브랜치에 변경을 가하지 않았다.

# RKern Windows Java 21 FFM — NC 네트워크 전면 이관 설계 및 구현 지시서

작성: 2026-11-29  
대상: Windows x64 / Java 21 / Winsock overlapped I/O / IOCP  
RKern 기준: `rkern/gameplay-optimization-20261129`, `ead7a586ed6c9b3bf439529ee6b7fd1b9b545479`  
NC 비교: `luannbr/Open_LU4_L2OFF`, `abbb2e5f474d40cf12539a8e97fddc52474ed95e`  
기존 FFM 실측: `rkern/nc-ffm-windows-bench-20261127-d6edf7a6`, `69023892ae9b389ec3049d87aa8d65985b37cad5`

**목표:** 접속 입구부터 소켓 초기화, RECV, 프레이밍/암호, 패킷 실행, SEND/병합/방송, 내부 완료 메시지, 타이머, 접속 종료, 서버 종료까지 NC의 확인된 실행 구조와 명칭을 적용한 저할당 Windows 네트워크 엔진을 Java FFM으로 구현한다. `GetQueuedCompletionStatusEx`의 기본 최대 배치는 **32개 완료 항목**으로 한다. 기존 RKern 게임 규칙, 패킷 형식, CIO 소유권, CacheD 안전성 및 이미 최적화된 SEND/방송을 유지한다.

문서는 정적 소스 분석 및 구현 지시서다. 공개 NC 복원 소스의 portable transport와 원래 Windows 대상 경로를 구분했다. 이번에 생산 코드를 수정하거나 Windows 벤치마크를 새로 실행하지 않았다.

## 1. NC의 실제 접속 입구와 전체 호출 흐름

```text
L2Server startup
  GetIOThreadCount → InitIOThread → InitializeIOBufferPool
  CreateIOThread2(CIOThreadCallback)
  g_server.Run(userPort, CUserSocket::Allocate, ...)
      Server::Run
        CIOServer::Create
          socket → bind → listen
          WSACreateEvent → WSAEventSelect(FD_ACCEPT)
          CIOObject::RegisterWait
        CIOServer::OnWaitCallback
          WSAResetEvent → PostIOCompletion
        CIOServer::OnIOCallback
          accept → Server::CreateSocket
            address/admission → CUserSocket::Allocate
            register connection → SetAddress
          bind completion transport → Initialize
          OnCreate → OnRead → Read(0)

  IOThreadCallback::IOThread_common
      GQCS 계열 completion wait (원본 단건)
      CIOObject::OnIOCallback
        READ: ReadCallback → CUserSocket::OnRead
          frame → decrypt → packet policy → opcode callback
          처리 종료 후 Read(남은 바이트) / Read(0)
        WRITE: WriteCallback → CExecutionSerializerFast
          완료 head 정리 → 다음 SEND 등록
        TIMER/control: 해당 owner callback

  SEND: CSocket::Send / AsyncSend / AsyncSendConstBuffer
      CIOBufferEx → CExecutionSerializerFast → Encrypt → Write
      active head + pending tail → WSASend → IOCP WRITE completion
```

근거: [L2Server.cpp: IO worker 생성](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/L2Server.cpp#L2184), [listener 시작](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/L2Server.cpp#L2360), [Server::Run / CreateSocket](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Server.cpp#L55), [CIOServer::Create](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCL2Server.cpp#L530), [OnWaitCallback / OnIOCallback](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCL2Server.cpp#L654), [IOThread_common](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCL2Server.cpp#L933).

중요: L2Server 게임 접속 입구의 실제 클래스명은 **Server**(CServer 아님)이며 CIOServer를 상속한다. AuthD의 CServer/CIOServerEx와 혼동하지 않는다. 이 복원판 L2Server listener는 FD_ACCEPT 이벤트에서 일반 accept를 실행한다. 아래 구현 지시의 AcceptEx는 FFM·IOCP의 명시적인 개선 선택이지 NC 원본에서 확인한 AcceptEx 사용이라고 주장하지 않는다.

## 2. 최신 RKern 상태와 NC 대응 클래스명

현재 RKern에 이미 NC식 명칭과 상당수 실행 구조가 들어가 있다. 새 동일 이름 클래스나 별도 엔진 계층을 병렬로 만들지 말고 기존 생산 경로를 이관한다.

| NC 명칭 | 최신 RKern 대응 / 변경 지시 |
|---|---|
| Server | 기존 CIOServer의 게임 접속 정책 및 registry 역할을 NC Server 역할로 분리/이관할 필요가 있는 경우 정확한 이름 Server 사용. 공통 listener와 정책을 중복 소유하지 말 것 |
| CIOServer | 기존 core/connection/CIOServer와 CSelectorTransport listener 경계를 정리해 Winsock listener/accept/IOCP 연결 담당 |
| CIOThreadCallback / IOThreadCallback | 기존 CIOThreadCallback 및 CIOThread 재사용; 기존 owner loop의 native completion wait 교체 |
| CIOObject | 공통 완료 callback 역할. 기존 객체 계층/디스패치에 통합, 단순 이름 맞추려고 래퍼를 추가하지 않음 |
| CIOSocketEx / CIOSocket | 기존 CIOSocket 재사용. NC의 CIOSocket은 CIOSocketEx 템플릿 별칭이므로 Java에서 둘을 중복 생성하지 않음 |
| CSocket | 기존 CSocket의 framing / cipher / send / backpressure 보존 |
| CUserSocket | 기존 CUserSocket의 client opcode / 로그인·세션·로그아웃 정책 보존 |
| CExecutionSerializerFast | 기존 512슬롯 serializer 재사용; native WRITE 완료와 SEND 등록 동일 실행 규칙 |
| CIOBufferEx | 기존 pooled buffer lease와 직접 메모리 재사용. FFM 접근용 native 주소/segment 준비 |
| CAsyncSendConstBuffer | 기존 broadcast shared source 및 수신자별 cipher 경로 보존 |
| CIOCPMessage / CPacketEx / CCommPacket / CDBPacket | 내부 메시지의 실제 NC 역할. RKern 기존 CacheD/NPC/내부 전달 방식과 대응되는 경우에만 이 명칭·완료 처리를 적용 |
| SocketSecureKey / Assemble / Disassemble / UserPacketCallbackMap | 기존 구현 유지; 리니지1 wire/cipher/opcode는 변경 금지 |

현재 CSelectorTransport는 ServerSocketChannel, OP_ACCEPT, owner별 Selector, Connection/RawEndpoint/OwnerDriver/OwnerCommand를 제공한다. CIOSocket이 Connection에 의존하고 읽기 pump를 소유하며, CSocket이 framing과 SEND 상태를 맡는다. CUserSocket은 기존 UserPacketCallbackMap에서 직접 opcode callback을 실행한다. CIOThreadCallback.CIOThread는 owner wheel과 packetIngress를 drain하고 driver.advance/awaitWork를 호출한다. **교체 대상은 socket/accept/completion transport와 그 종속 호출이며 게임 로직 전체가 아니다.**

기존 값 확인:
- CIOConfig.MaxPacketsPerCompletion 기본값 32, ReadBufferSize 기본값 65,536.
- CIOBufferPool의 2바이트 헤더 및 최대 wire 0xffff.
- CExecutionSerializerFast 512 슬롯, reject headroom 8, ticket 및 callback publish, WRITE 완료 mailbox, 기존 READ/WRITE owner fusion.
- CSocket MAX_PENDING_WIRE_BYTES 2 MiB, GATHER_MAX_BYTES 64 KiB.
- CIOSocket.startRead에 한 개 READ lease, pump가 handler 종료 후 re-arm, CUserSocket.close의 IO drained/serializer/lease 해제 확인.

이 값들은 기존 구현 기준이며 NC 수치와 혼동하지 않는다.

## 3. FFM 초기화 및 접속 입구 구현

**기본안: AcceptEx를 공용 IOCP에 통합하고 별도 accept worker를 늘리지 않는다.** NC의 Server/CIOServer 역할 및 접속 허용 순서만 유지한다. 사용자 지정 GQCSEx 이외에 선택한 현대화 지점이다. 기존 11/27 FFM 시제품은 별도 accept thread와 일반 GQCS 사용이므로 그 결과를 새 설계의 실측으로 간주하지 않는다.

1. 서버 시작에서 `WSAStartup(0x0202)` 1회; x64 ABI 및 native library symbol 확인. Kernel32.dll/Ws2_32.dll을 공유 arena에 로드한다.
2. `CreateIoCompletionPort(INVALID_HANDLE_VALUE, NULL, 0, concurrency)`로 공용 completion port 생성. worker 수와 IOCP concurrency는 독립 개념; 기존 CIO worker 수를 기본 사용한다.
3. `WSASocketW(AF_INET, SOCK_STREAM, IPPROTO_TCP, ..., WSA_FLAG_OVERLAPPED)` → bind → listen. 현재 설정의 backlog/동시 접속 제한/IP 정책을 보존한다. NC의 listen(5) 및 주소 10.10/16 제한을 무조건 복사하지 않는다.
4. listener를 IOCP에 associate. `WSAIoctl(SIO_GET_EXTENSION_FUNCTION_POINTER, WSAID_ACCEPTEX)`로 AcceptEx, 주소 해석에는 GetAcceptExSockaddrs 확보. 함수 포인터는 해당 provider의 유효한 범위에서 캐싱한다.
5. 제한된 accept slot pool을 생성한다. 초기 outstanding AcceptEx는 별도 상수 32로 제안하며 8/16/32/64 비교 후 채택한다. **이는 Ex dequeue 32와 다른 수치**다. 각 slot의 accepted SOCKET, OVERLAPPED, 주소 버퍼를 재사용한다. 주소 버퍼는 sockaddr 최대 길이 + 16바이트씩 local/remote 예약; 실제 dwReceiveDataLength=0. 접속 후 첫 데이터가 없다는 이유로 accept slot이 고갈되지 않아야 한다.
6. AcceptEx immediate success 또는 ERROR_IO_PENDING이면 OS 완료 통지를 한 번만 기다린다. 즉시 실패는 해당 slot을 정리/재등록한다. 완료마다 상태·generation 확인, `SO_UPDATE_ACCEPT_CONTEXT`, 주소 추출, 기존 admission/IP/session limit 적용, CUserSocket 생성 및 owner 지정, accepted socket IOCP 연결, 기존 옵션/handshake 준비, OnCreate 및 첫 WSARecv.
7. accept slot은 completion 소비 이후만 재등록하고 accepted socket을 다음 연결에 그대로 넘기지 않는다. admission/association/버퍼 부족/종료 경쟁의 모든 실패에서 새 SOCKET과 slot 소유권을 정확히 반환한다. accept 폭주에는 공정성·bounded retry 적용.
8. listener close 이후 accept completion이 성공해도 신규 세션 공개 금지. 남은 accept cancellation completion을 모두 소비한 다음 slot arena 해제.

## 4. IOCP worker: GetQueuedCompletionStatusEx 최대 32개

사용자 지정 기본값: `COMPLETION_BATCH = 32`.

```c
BOOL GetQueuedCompletionStatusEx(
    HANDLE port, OVERLAPPED_ENTRY* entries,
    ULONG maxEntries, ULONG* removed,
    DWORD timeoutMs, BOOL alertable);
```

- worker당 native `OVERLAPPED_ENTRY[32]`, removed DWORD, captured error state를 시작 시 할당. Windows x64 예상 entry stride 32바이트이므로 1,024바이트. 루프마다 new/allocate/asSlice/배열/boxing 금지. FFM absolute offset 및 재사용 MethodHandle.invokeExact 경로.
- `ulCount=32, fAlertable=FALSE`. 32개를 채울 때까지 기다리는 API가 아니다. 준비된 1~32개 완료 항목을 받아 실제 removed개만 처리한다. ACCEPT, READ, WRITE, control 모두 이 배열에 들어올 수 있다.
- GQCSEx TRUE는 배열 내 각 I/O 성공을 보증하지 않는다. 각 real OVERLAPPED의 완료 상태를 확인하여 성공/실패/취소를 구분한다. Microsoft 문서가 안내하는 lpOverlapped가 가리키는 완료 상태를 사용한다. OVERLAPPED_ENTRY.Internal은 예약 필드이므로 그 값만 정상/오류 판정의 근거로 삼지 않는다. Windows x64 SDK 및 실패 주입으로 OVERLAPPED.Internal 상태 판독을 검증한다. 필요 시 아직 유효한 socket에 WSAGetOverlappedResult(FALSE)로 오류 확인; 이미 닫히거나 재사용된 SOCKET에 조회하지 않는다. per-entry 상태를 GQCSEx의 GetLastError로 대체하지 않는다.
- FALSE일 때 WAIT_TIMEOUT은 정상 idle 경로, ERROR_ABANDONED_WAIT_0/invalid handle은 종료 또는 fatal 상태와 구분. removed 값은 호출 전 초기화/실제 반환 조건 검증. GQCSEx TRUE인 전체 배치는 반드시 모두 소비한다.
- completion key는 숫자 slot/generation token. OVERLAPPED 주소로 ACCEPT/READ/WRITE op를 식별하고 key와 generation을 교차 검증한다. socket handle 값만으로 객체를 찾으면 close 이후 OS handle 재사용 ABA가 발생하므로 금지.
- synthetic control에는 별도 key namespace와 null OVERLAPPED를 쓰고 native I/O 완료와 혼합 해석하지 않는다. PostQueuedCompletionStatus 반환값을 반드시 검사.
- **소켓마다 READ 1개, WRITE 1개**만 outstanding. TCP 한 RECV 완료에 여러 프레임이 들어올 수 있으며 Ex batch32가 소켓마다 RECV 32개를 게시한다는 뜻이 아니다.
- **게임 프레임 처리 상한도 기존 32**를 유지한다. 한 READ에 33개 이상 도착하면 complete frame 경계에서 yield한 뒤 기존 owner continuation으로 재진입. 남은 완성 프레임을 소비하기 전 같은 buffer에 새 WSARecv를 게시하지 않는다. 배치32와 프레임32는 독립 제한.
- 큰 batch에서 wheel/timer 및 다른 세션이 굶지 않도록 owner pass마다 deadline 확인. 초저부하에서는 blocking wait, 준비된 backlog가 있으면 timeout 0. busy spin 기본 금지.
- 배치별 평균/최대 entries, 1-entry 비율, READ/WRITE/ACCEPT 분포, syscall/packet, CPU, p99를 계측한다. 채택 기본 32; 1/8/16/32/64는 개발 검증에서만 A/B. 사용자가 운영 JVM 옵션으로 실험을 반복할 필요 없게 한다.

## 5. NC 공용 완료 큐와 RKern 게임 소유권

NC IOThread_common은 공용 완료 큐에서 worker가 콜백을 직접 처리하고 약 50ms 주기 sync/timer를 확인한다. NC GetIOThreadCount는 CPU 개수 상한 16이다. 소켓 READ가 순차라는 사실만으로 서로 다른 캐릭터/NPC/타이머의 동일 게임 상태 변경까지 안전하다고 볼 수 없다.

RKern에서의 실행 계약:
- 기존 CIOThread 집합을 IOCP consumer와 기존 owner wheel 실행에 활용하는 것을 목표로 한다. NC처럼 공용 completion port를 우선 검증한다. 새로운 per-client thread, 별도 READ/SEND pool, 공용 packet worker pool을 임의 추가하지 않는다.
- completion이 해당 소켓의 owner CIO shard에 도착하면 기존 OnRead/WriteCallback 경로 직접 실행. 다른 shard가 수신하면 네트워크 op의 완료 결과만 기존 owner handoff/ingress 경계로 전달하고 해당 owner가 처리한다. 필요 시 재사용 op에 completion-ready 상태를 기록하고 기존 owner command를 사용한다. 패킷별 Runnable/복사 및 중복 serializer queue 금지.
- READ buffer는 완료를 dequeue한 worker가 아니라 최종 owner 처리 종료까지 유지한다. owner에서 프레이밍·암호·handler·재등록을 순서대로 수행. SEND completion도 기존 serializer의 FIFO와 active lease release를 유지한다.
- 공유 IOCP의 PostQueuedCompletionStatus는 특정 CIO shard를 지정하여 깨우지 못한다. 이 제약을 숨기지 않는다. 기존 owner mailbox의 admission/park handshake를 이관하고 coalesced wake, bounded wait 및 owner pass를 사용하여 잘못된 worker가 wake를 받아도 대상 owner 작업이 영구 대기하지 않도록 한다. 최초 shared-port 검증에서는 idle native wait 상한 1ms를 임시 안전 기준으로 삼고 실제 CPU/idle wake/p99를 측정한다. 고정 sleep으로 처리 지연을 숨기거나 wake 재게시 폭주를 만들지 않는다.
- 공용 IOCP + fixed owner handoff가 실제 부하에서 불리하거나 targeted wake 계약을 만족하지 못하면 **기존 CIO shard별 IOCP**를 대조 실험으로 구현 가능. owner affinity 및 한 worker당 Ex32는 동일. 동일 worker 수에서 shared vs owner-local를 측정하여 사용자에게 차이 보고 후 최종 채택한다. NC 공용 큐와 다른 구조인 점을 명시한다.
- CacheD worker, DB receipt, NPC owner 및 timer wheel은 그대로 유지. blocking JDBC/lock 대기/flush를 completion path에서 새로 도입하지 않는다. 기존 CIOShardContext와 session opcode 실행 계약을 깨뜨리지 않는다.

## 6. RECV 상세: CIOSocket → CSocket → CUserSocket

NC 근거: [CIOSocketEx::Read / ReadCallback](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L1521), [CUserSocket::OnRead](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocket.cpp#L1108), [직접 callback 및 다음 Read](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocket.cpp#L1240).
- CIOSocketEx는 read/write OVERLAPPED를 각각 보유하고 persistent CIOBufferEx의 빈 tail에 WSARecv를 게시한다. 완료 시 수신량 반영 → OnRead, 0바이트면 peer close.
- NC 2바이트 little-endian 길이는 header 포함. NC body 길이 1~20,478, 기본 buffer 20,480. header/body 분할 시 남은 데이터를 보존; buffer에 여러 프레임이 있으면 loop. decrypt 후 opcode/packet limit/session 상태 검사 및 직접 handler 실행.
- NC의 reference가 남은 read buffer는 새 buffer로 남은 부분을 복사한다. CCommSocket/DBSocket은 버퍼 참조를 잡고 내부 패킷을 IOCP에 재게시하기 때문이다.

FFM 구현:
- 기존 CIOSocket._reading 및 CIOBufferPool의 direct buffer lease 사용. 필요하면 공유 native slab의 MemorySegment에서 기존 ByteBuffer view를 생성하여 lease와 함께 캐싱; op마다 view 생성하지 않는다. WSARecv는 direct/native 주소만 전달.
- 읽기 구조체/flags/WSABUF는 op 수명 동안 유효. `WSARecv(s, wsabuf, 1, NULL, flagsPtr, ov, NULL)`. 빈 공간에만 게시; capacity 0으로 WSARecv를 잘못 호출하지 않는다.
- pending flag, generation, buffer 보유 및 submit ref를 native call 전에 publish. 호출 return보다 완료가 빨리 dequeue될 수 있음. accepted completion을 submitter와 consumer가 둘 다 retire하지 않도록 상태 기계 사용.
- `return 0` 또는 WSA_IO_PENDING(997)이면 OS 완료를 정확히 한 번 받는다. 다른 오류는 완료가 오지 않는 즉시 실패로 처리. WSARecv/WSASend callback routine=NULL, OVERLAPPED.hEvent=0, skip-on-success 미사용.
- SUCCESS+bytes=0은 실제 Winsock TCP EOF다. 현재 Selector의 0-byte no-progress 의미와 분리한다. EOF, reset, aborted를 동일 성공으로 해석하지 않는다.
- 기존 `CSocket.OnRead`의 offset-based compact 회피, single-frame fusion, read-pass send burst, _readYielded, send pressure pause/resume를 유지한다. read offset, write position, buffer capacity 정합성 검사. overlapping copy는 안전한 memmove/MemorySegment.copy semantics 사용.
- L1 frame 상한 0xffff, opcode table, extended opcode, encryption seed/advance, session gate, rate limit, handshake timeout을 유지. NC의 20,480 상한, L2 opcode 번호와 L2 cipher를 강제 복사하지 않는다. 2바이트 길이만 읽은 상태에서 opcode/extended opcode 접근 금지.
- 데이터가 완전히 소비된 경우 compact/copy 없이 cursor reset. partial header/body 및 64KiB 프레임은 기존 large buffer fallback을 보존. read buffer를 pool에 반환할 시점은 native 완료+파서+deferred consumer 모두 종료 후다.
- RECV hot path에는 객체 생성, CompletionHandler, Future, 람다, per-packet 큐, JNI DLL 없이 기존 state/primitive dispatch를 활용한다. 게임 payload 유지가 필요한 기존 코드만 예외.

## 7. SEND 상세: serializer, partial write, gather, 방송

NC 근거: [CSocket::Send / AsyncSend](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/Socket.cpp#L107), [AsyncSendConstBuffer](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/Socket.cpp#L159), [CIOSocketEx::AsyncWrite](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L1730), [WriteCallback](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L1834), [CExecutionSerializerFast](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/ExecutionSerializerFast.cpp#L37).

- NC CUserSocket 생성은 serializer 0x200=512 슬롯. 같은 실행 스레드에서 callback 재진입 시 즉시 수행, 타 스레드는 ticket/argument/function을 공개하고 첫 실행자가 FIFO를 drain. SEND 등록과 WRITE 완료가 같은 serializer에 들어간다.
- NC Send는 CIOBufferEx에서 헤더/본문을 조립하고, serializer 안에서 수신자별 output key로 암호화한다. 현재 write head가 없으면 즉시 WSASend; active head를 제외한 pending tail에는 capacity 내 병합, 아니면 다음 buffer 연결.
- NC 복원판 default buffer merge capacity는 20,480이다. 과거 바이너리 세대의 다른 상한을 동일한 버전 수치로 혼용하지 않는다.
- NC const broadcast source는 공유하되 수신자별 암호화/복사를 수행한다. 이미 전송 중인 head를 변경하지 않는다.

RKern FFM 적용:
1. 기존 CExecutionSerializerFast/CIOBufferEx/CUserSocket의 low-allocation send ticket, packed action, read pass burst, shared source를 그대로 활용. serializer ring 추가 생성 금지.
2. serializer 안에서 승인·순서·암호화·write head 선정. 현재 2MiB outstanding/reserved admission, 기존 mandatory/optional packet 정책, high/low-water pause/resume 유지. 카운터는 예약/queued/inflight/remaining bytes 기준을 명확히 분리.
3. `WSASend`는 한 연결에서 하나만 outstanding. 기존 gather를 native WSABUF 배열로 표현. 64KiB gather 상한 및 기존 buffer/segment 수 제한 유지. 처음부터 모두 native gather로 묶되 작은 단건의 추가 복사/배열 생성 금지. 실제 소켓에 성공적으로 등록되면 active lease와 native op 수명 고정.
4. WRITE completion은 serializer에서 retire. 부분 송신이면 transferred만큼 head/segment cursor와 outstanding bytes를 정확히 이동하고 **남은 데이터만 재등록**. 완료된 lease만 반환. 0-byte 성공은 zero-progress 정책에 따라 bounded close 또는 검증된 retry; 동일 bytes 무한 재전송 금지. 실패/취소는 전송 미확정 부분 포함 정산하고 소켓 종료.
5. immediate submission failure, serializer reject, partial, reset, close racing, pool exhaustion에서 모든 reservation/ref를 정확히 1회 반환한다. 오류가 난 head를 그대로 둔 채 큐가 멎는 상태 금지.
6. 송신 암호는 admission 된 프레임 순서에 따라 정확히 한 번 진행. 뒤에 있는 packet이 앞서 암호화/송신되는 일이 없어야 한다. partial retry에서 재암호화 금지. shared plaintext는 immutable이며 다수 수신자가 동일 ciphertext를 재사용한다고 가정하지 않는다.
7. 기존 방송의 CAsyncSendConstBuffer, CSharedPacketFormat, packed action, 공유 source lease/refcount 및 per-recipient 순서 유지. SEND 완료 전 broadcast source/암호화 buffer를 pool에 돌려주지 않는다.
8. 성능 개선은 native call 횟수, 실제 gather bytes, copy bytes, send pending peak, allocation rate 기준으로 확인. NC 코드를 닮게 한다는 이유로 RKern의 검증된 gather/packing을 제거하지 않는다.

## 8. 버퍼·native ABI·메모리 수명

NC 기본 CIOBufferEx는 20,480/8,192/32,768 특수화, per-thread CNewMwsrQueue 풀, refcount 0에서 원래 풀 반환을 사용한다. L2Server InitIOBufferPool은 기본 총 0x20000개의 default buffer를 thread count로 나눈다. payload만 약 2.5GiB에 달할 수 있으므로 크기를 그대로 preallocate하지 않는다. 참고: [CIOBufferEx::Alloc/Release](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L278), [InitializeIOBufferPool](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCL2Server.cpp#L351), [IOCSocketCore](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCSocketCore.cpp).

FFM:
- Java 21은 FFM preview (JEP 442). 빌드 `javac --release 21 --enable-preview`, 실행 `java --enable-preview --enable-native-access=ALL-UNNAMED ...`(unnamed module 기준). launcher/build에 반영한다. Java 22의 final FFM API를 그대로 붙여넣지 않는다. 추가 성능 옵션을 운영 사용자에게 수동 설정시키지 않는다.
- `Linker.nativeLinker()`, SymbolLookup.libraryLookup, FunctionDescriptor, invokeExact를 startup에서 구성. Winsock 오류는 captureCallState("WSAGetLastError"), Win32 오류는 captureCallState("GetLastError"). 기존 11/27 시제품의 verified Windows 호출 방식 재사용. blocking GQCSEx를 critical downcall로 지정하지 않는다.
- Windows x64 LLP64: SOCKET/ULONG_PTR 64-bit, HANDLE/OVERLAPPED*/pointer ADDRESS, int/BOOL/DWORD/ULONG 32-bit. INVALID_SOCKET은 all-ones 64-bit, NULL handle과 다르다. port handle을 closesocket으로 닫거나 SOCKET을 CloseHandle로 닫지 않는다.
- 예상 ABI: OVERLAPPED 32B alignment 8 (Internal 0, InternalHigh 8, Offset/OffsetHigh 16/20, hEvent 24); OVERLAPPED_ENTRY 32B alignment 8 (key 0, ov 8, Internal 16, bytes 24, tail padding 4); WSABUF 16B (len 0, pointer 8); sockaddr_in 16B. C SDK sizeof/offsetof 테스트에서 실제 확인한 후 Java layout과 일치하지 않으면 startup 실패. WSADATA 및 extension GUID 구조도 SDK 검증. Windows x86/ARM64는 별도 지원 선언 전 사용 금지.
- worker-local completion array/captured state는 confined arena, 소켓 operation/buffer/accept slot과 library lifetime은 shared arena 또는 검증된 장수명 pool. native kernel은 Java Arena scope를 알지 못한다. FFM downcall return 후에도 pending OVERLAPPED/WSABUF/data/flags는 살아 있어야 한다.
- 최대 연결 수, native slab, recv/send pool, operation slots, 예약 accept sockets에 하드 상한 및 admission 실패 정책. 슬롯 재사용 전에 completion 및 submit caller가 모두 빠졌는지 확인. generation token 및 소유자 확인. 종료 전 final arena close 금지.
- recv는 현재 small/large pool 정책을 유지하고 5,000×64KiB 전량 고정 배정이 필요한지 실제 사용량으로 검토. 5,000×64KiB만 약 312.5MiB이며 2개의 32B OVERLAPPED만은 약 312.5KiB다. syscall/latency 이득을 위한 제한된 off-heap 증가는 허용하되 retained heap 및 native committed bytes를 구분해 측정.
- 매 소켓 512 ticket 배열은 기존에 있으므로 추가하지 않는다. 새로운 memory pool/serializer가 동일 구조를 복제하는 경우 반려. 초기화·접속·실제 장수명 세션 객체 이외 hot path 할당 최소화.

## 9. 내부 통신, Timer 및 로그인/종료

- NC의 CCommSocket / CDBSocket은 프레이밍 후 CCommPacket / CDBPacket에 socket+buffer 참조를 잡고 PostObject로 완료 큐에 재게시한다. 이는 CUserSocket의 직접 호출과 별개다. [CommSocket::OnRead](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommSocket.cpp#L223), [DBSocket::OnRead](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DBSocket.cpp#L17238), [CIOCPMessage](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCPMessage.cpp).
- RKern CacheD가 같은 프로세스 내부에서 처리하는 작업에 가짜 소켓/packet encode/decode/새 IOCP queue를 만들지 않는다. 외부 통신 owner가 실제로 존재할 때만 CIOCPMessage 명칭 및 post contract를 적용한다. Post 실패 시 retained ref와 예약 상태를 되돌리거나 fail-closed.
- NC CIOObject timer dispatch 및 IOThreadNextSyncTime의 역할은 기존 CIO wheel로 유지. 사용자 로그인 timeout, partial frame timeout, idle/keepalive, read pressure, graceful drain deadline을 기존 scheduler/deadline 구조에 통합. NC의 50ms/80ms 등 타이머 수치를 L1에 강제하지 않는다.
- 로그인/인증 단계의 기존 L1 protocol, session 상태, IP 제한, packet filter, AuthD/CacheD loading sequence, disconnect cleanup 및 기존 로그 정책을 보존. NC의 L2 보안/빌링 규칙을 이식하지 않는다.
- close state machine: OPEN → GRACEFUL_DRAIN 또는 CLOSING → NATIVE_CLOSED → IO_DRAINED → RELEASED. 기존 _closing/_closed/socketLifecycle/session stamp를 이용해 동등한 전이를 구현. 별도 유사 상태를 중복 보관하지 않는다.
- Winsock 문서상 closesocket을 다른 Winsock 호출과 동시에 수행하면 안 된다. 짧은 native submit/close gate에서 신규 WSARecv/WSASend/setsockopt를 fence한다. 게임 callback/DB/queue wait는 이 gate 안에서 금지. close는 한 번만, handle 폐쇄 후 해당 값의 재사용 가능성 고려.
- closesocket은 pending IO를 취소하지만 반환 시점에 completion이 모두 소비되었다는 뜻이 아니다. accept/read/write 취소 완료도 끝까지 retire한다. generation, submission-ref, kernel-ref, queued serializer/ref 및 게임 owner handoff가 모두 종료된 뒤 pool 반환, CUserSocket close notify 한 번, 게임 로그아웃/CacheD owner release 계약 유지.
- 서버 종료: 신규 accept/admission 중단 → 기존 세션 graceful drain 또는 bounded forced close → listener/accepted socket close → 모든 pending native operation/completion 및 기존 queue drain → worker stop/join → CloseHandle(IOCP) → WSACleanup → arena 해제. 어느 worker가 control completion 여러 개를 한 번에 받더라도 나머지 worker가 영구 대기하지 않도록 stop flag+bounded wait 또는 검증된 wake baton 적용. 배치 중간의 STOP에서 뒤 항목을 유실하지 않는다. timeout에 outstanding memory를 강제 free하지 않는다; 진단 및 fail-closed 종료.

## 10. NC 그대로 복사하면 안 되는 것 / 원본과의 차이

| 확인된 NC/기존 문제 | FFM 필수 처리 |
|---|---|
| 단건 GQCS | 사용자 지시대로 GQCSEx 32, 개별 완료 성공/실패 검사 |
| FD_ACCEPT + accept | 역할은 그대로, AcceptEx 공용 IOCP로 개선하는 명시적 설계 선택 |
| serializer headroom 체크 후 ticket/count 증가, 이후 overflow 반환 및 미공개 slot spin | 기존 CAS 기반 admission, publication/cancel, bounded queue와 수명 보장. 미공개 티켓을 지나치거나 무기한 spin 금지 |
| WRITE transferred != head size에서 그대로 return | 부분 송신 offset 진행/재등록; 0-progress/오류 bounded 처리 |
| WRITE failure 또는 다음 WSASend 등록 실패 시 큐가 남을 수 있음 | 정확한 pending accounting과 close/release, 영구 stall 금지 |
| portable shim의 즉시 성공 시 synthetic post | 직접 Windows IOCP는 기본 설정에서 즉시 성공도 OS completion이 생김. 수동 중복 post 금지 |
| fixed buffer pool 및 20KiB L2 frame limit | RKern pool 및 0xffff L1 wire 보존 |
| 클라이언트/내부 패킷 실행 차이 | CUserSocket 직접/owner 순차, 실제 내부 메시지만 필요 시 재게시 |
| NC native reference 방식 | Java GC만 믿지 않고 native operation 생명주기 명시; no UAF/ABA |
| 원본 종료/이벤트 취소의 불확실한 경계 | 모든 완료 소비 및 join/arena 수명 보장 |
| shared IOCP와 고정 CIO owner의 충돌 | owner handoff/targeted wake 한계 검증, unsafe cross-shard game call 금지 |

추가 최적화 금지선: RIO 재도입, C++ transport DLL/JNI 의존, NIO.2/Selector와 FFM 중복 production I/O 처리, 무제한 큐/전송 buffer, 새 worker per connection, per-packet FFM segment/MethodHandle 생성, 실행 정책 확인 없이 기존 패킷 처리 변경. `FILE_SKIP_COMPLETION_PORT_ON_SUCCESS`는 기본 비활성. 실측상 필요하더라도 provider 지원·즉시 성공/실패/취소의 exact-once를 검증한 독립 실험으로만 검토.

## 11. 기존 실측과 새 검증 계획

11/27 기준 Windows JDK21 시제품은 단건 GQCS + 별도 accept thread였다. 보고서에서 확인한 수치:

| 동일 실험 내 비교 (5,000연결) | RKern Selector | 기존 FFM IOCP |
|---|---:|---:|
| 공유 워커 포화 | 102,819 req/s | 133,918 req/s |
| 공유 워커 포화 p99 | 654.31 ms | 1,019.22 ms |
| 고정 입력 80k/s, 8-frame 묶음 p99 | 197.7 µs | 189.7 µs |
| 별도 고정 Selector 포화 실험 | 246,383 req/s | 201,608 req/s |

서로 다른 러너의 포화 수치를 섞어서 속도 개선율을 계산하지 않는다. 같은 실험 안에서 비교한다. 이 결과는 실제 TCP 모의 핸들러이며 새 Ex32, AcceptEx, 실제 게임/cipher/broadcast가 반영된 수치가 아니다. [기존 측정 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/69023892ae9b389ec3049d87aa8d65985b37cad5/rkern/tests/network/nc_ffm_bench_20261127/README.md), [WinIocpCore.java](https://github.com/choeyeonggeol16-sketch/1234/blob/69023892ae9b389ec3049d87aa8d65985b37cad5/rkern/tests/network/nc_ffm_bench_20261127/WinIocpCore.java#L467).

구현 후 필수:
- JDK21 full dependency compile + Windows SDK ABI 검증 + 실제 Windows TCP. Linux 테스트만으로 Windows IOCP 통과 주장 금지.
- ACCEPT: bind/listen/동시 접속 제한, connect+즉시 close, 5,000/10,000 접속 storm, idle accepted client, 주소/port/counter, denied/failed socket, accept cancellation.
- RECV: 1-byte 단위 header/body, 여러 frame coalescing, 32/33/64/1000 frames, malformed/oversized, extended opcode length, cipher wire oracle, EOF/half-close/RST, zero-copy/compact, slow sender, backpressure. 동일 연결 packet order/exact-once 및 게임 owner 보장.
- SEND: partial/zero/error completion, 20 concurrent producer, 512-slot wrap/full/paused publisher, cross-owner callback, large/gather, byte admission/rollback, mandatory/optional, shared broadcast 수천 recipient, 동일 순서·암호 ciphertext 검증.
- Native lifetime: return-before-completion 및 completion-before-return, immediate error, cancellation, close/reconnect ABA, stale/duplicate synthetic completion, partial startup failure, accept and write errors, GQCSEx 한 배치에 성공+실패+control 혼합, 전체 배치 stop 처리, arena close 이후 접근 0.
- 반복 재접속 100k, 5,000연결 장시간 soak, shutdown while pending, handle count/RSS/native committed/pooled lease/refcount 원점 회복. 실제 게임 로그인/로그아웃과 CacheD receipt/owner replay 회귀.
- 성능 실험: 같은 Windows 물리/VM·CPU affinity·JDK·worker 수·payload·TCP 옵션·client generator·cipher·handler·broadcast 구성. 현재 최신 고정 Selector 대 FFM 단건 GQCS 대 FFM Ex32; AcceptEx/공유 vs owner-local 포트는 한 변수씩. Netty의 Windows 지원 transport와 비교하고 Linux native epoll 비교는 동일 Linux 환경에서만 수행한다(Windows FFM을 Linux Netty epoll 수치와 직접 비교하지 않는다).
- 1/16/1,024/5,000 연결, window1/8/256, 짧은 패킷/258B/4KiB/큰 프레임, fixed-rate 16k/80k 및 포화. 각 구성 최소 5회 무작위/교차 실행, 실패/생성기 병목/미달성 입력률 포함. req/s, CPU time/request, p50/p95/p99/p999, allocation/request, GC, context switch, completion batch fill, syscalls, bytes copied, pending highwater, timer deadline miss, native memory를 원본 CSV로 제출. 사용자 목표는 Netty보다 실질적인 성능 향상이며 처리량뿐 아니라 동일 입력률 지연 및 안전성을 만족해야 채택.

## 12. 구현 순서와 완료 정의

P0: 최신 소스 전체 참조 검사, 기존 CIOServer/CIOSocket/CSocket/CUserSocket/serializer/pool/CIOThreadCallback의 현재 계약 및 test 목록 확정. 이전 FFM 시제품의 실측 및 호출 ABI 활용.  
P1: Winsock/Kernel32 FFM binding, ABI 및 native lifetime tests, 공용 IOCP + GQCSEx32 worker. listener AcceptEx와 연결 등록까지.  
P2: 1 outstanding WSARecv + 기존 CSocket/CUserSocket parser/cipher + owner handoff/timing wheel. 기존 frame budget32.  
P3: 1 outstanding WSASend + existing serializer + partial/gather/shared broadcast, backpressure.  
P4: 로그인/close/release/timeout/내부 message/shutdown 전체 연결, failure injection, 실제 서버 회귀 및 race 검증.  
P5: 최신 Selector와 공정한 Windows 부하 비교, Ex32/owner placement 최적화. 안전성과 성능 검증된 경로만 기본 실행으로 채택. 기존 transport와 중복된 production 경로 제거는 기능 등가/안전성 확인 이후 수행. 사용자에게 변경/삭제 파일, 최종 커밋, 실제 Windows 측정값, 남은 미검증 사항 제공.

**완료 기준:** 접속 입구부터 실제 Windows FFM IOCP의 단일 production 경로가 동작하고, GetQueuedCompletionStatusEx 최대 32, 기존 게임 frame budget 32, 연결당 READ/WRITE 각 1개, NC식 명칭과 실행 책임, 기존 L1 wire와 CIO/CacheD 안전성, 명시적 native 수명 및 공정 실측을 모두 충족한다. 벤치마크 시제품에 이름만 변경하거나 별도 transport를 연결하고 끝내는 것은 불합격.

## 13. 근거 소스

### NC 고정 커밋
- [L2Server/src/L2Server.cpp#L2184](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/L2Server.cpp#L2184)
- [L2Server/src/Server.h#L28](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Server.h#L28)
- [L2Server/src/Server.cpp#L55](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Server.cpp#L55)
- [Shared/src/IOCL2Server.cpp#L338](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCL2Server.cpp#L338)
- [Shared/src/IOCL2Server.cpp#L933](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCL2Server.cpp#L933)
- [Shared/src/IOC.h#L278](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L278)
- [Shared/src/IOC.h#L1373](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L1373)
- [Shared/src/IOC.h#L1521](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L1521)
- [Shared/src/IOC.h#L1730](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.h#L1730)
- [Shared/src/ExecutionSerializerFast.cpp#L37](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/ExecutionSerializerFast.cpp#L37)
- [Shared/src/Socket.cpp#L159](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/Socket.cpp#L159)
- [Shared/src/IOCSocketCore.cpp#L283](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCSocketCore.cpp#L283)
- [L2Server/src/UserSocket.cpp#L1001](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocket.cpp#L1001)
- [L2Server/src/UserSocket.cpp#L1108](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocket.cpp#L1108)
- [L2Server/src/UserSocket.cpp#L1513](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSocket.cpp#L1513)
- [L2Server/src/CommSocket.cpp#L223](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CommSocket.cpp#L223)
- [L2Server/src/DBSocket.cpp#L17238](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DBSocket.cpp#L17238)
- [Shared/src/IOCPMessage.cpp#L22](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOCPMessage.cpp#L22)

### RKern 최신 기준
- [core/connection/CIOServer.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CIOServer.java)
- [core/transport/selector/CSelectorTransport.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/transport/selector/CSelectorTransport.java)
- [core/connection/CIOSocket.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CIOSocket.java)
- [core/connection/CSocket.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CSocket.java)
- [core/connection/CUserSocket.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java)
- [core/connection/CExecutionSerializerFast.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CExecutionSerializerFast.java)
- [core/connection/CIOBufferPool.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CIOBufferPool.java)
- [core/connection/CIOBufferEx.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CIOBufferEx.java)
- [core/config/CIOConfig.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/config/CIOConfig.java)
- [thread/CIOThreadCallback.java](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java)

### 공식 API 문서
- [Microsoft GetQueuedCompletionStatusEx](https://learn.microsoft.com/en-us/windows/win32/api/ioapiset/nf-ioapiset-getqueuedcompletionstatusex)
- [OVERLAPPED_ENTRY](https://learn.microsoft.com/en-us/windows/win32/api/minwinbase/ns-minwinbase-overlapped_entry)
- [CreateIoCompletionPort](https://learn.microsoft.com/en-us/windows/win32/fileio/createiocompletionport)
- [IOCP worker semantics](https://learn.microsoft.com/en-us/windows/win32/fileio/i-o-completion-ports)
- [AcceptEx](https://learn.microsoft.com/en-us/windows/win32/api/mswsock/nf-mswsock-acceptex)
- [WSARecv](https://learn.microsoft.com/en-us/windows/win32/api/winsock2/nf-winsock2-wsarecv)
- [WSASend](https://learn.microsoft.com/en-us/windows/win32/api/winsock2/nf-winsock2-wsasend)
- [WSAGetOverlappedResult](https://learn.microsoft.com/en-us/windows/win32/api/winsock2/nf-winsock2-wsagetoverlappedresult)
- [closesocket](https://learn.microsoft.com/en-us/windows/win32/api/winsock2/nf-winsock2-closesocket)
- [PostQueuedCompletionStatus](https://learn.microsoft.com/en-us/windows/win32/fileio/postqueuedcompletionstatus)
- [SetFileCompletionNotificationModes](https://learn.microsoft.com/en-us/windows/win32/api/winbase/nf-winbase-setfilecompletionnotificationmodes)
- [Java 21 FFM API](https://docs.oracle.com/en/java/javase/21/core/foreign-function-and-memory-api.html)
- [Java 21 Linker](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/foreign/Linker.html)
- [Java 21 Arena](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/foreign/Arena.html)

범위: 게임 접속 transport와 client socket의 전체 네트워크 수명, 내부 통신과 기존 CIO/CacheD 경계까지 분석했다. AuthD/NPC/LogD 각각의 전체 독립 프로토콜 및 모든 opcode handler 내부는 본 작업의 변경 범위가 아니다. 구현 시 최신 브랜치가 갱신되면 기준 SHA를 다시 확인한다.

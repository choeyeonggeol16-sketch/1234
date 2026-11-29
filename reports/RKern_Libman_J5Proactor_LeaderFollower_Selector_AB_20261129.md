# RKern — Libman식 Leader/Follower Selector 현대화 A/B 실험 지시서

작성일: 2026-11-29 KST. 상태: 구현·시험 지시서. 아직 후보 구현·빌드·성능 시험은 수행하지 않았다. 운영 브랜치 변경 금지.

## 1. 원본과 검증 범위

- [Alexander Libman의 2005-12-16 직접 설명](https://www.artima.com/forums/flat.jsp?forum=226&start=0&thread=138097): J5Proactor worker는 LEADER(준비 감지), HANDLER(실제 I/O와 완료 콜백), FOLLOWER(리더 선출 대기)를 순환한다. 이벤트를 확보한 리더는 먼저 다음 follower에게 실행권을 넘기고 자신이 I/O와 사용자 콜백을 직접 실행한다. 이 설명은 재확인했다.
- [Comparing Two High-Performance I/O Design Patterns](https://www.artima.com/articles/comparing-two-high-performance-io-design-patterns): 당시 그래프는 이전 JavaProactor이며 J5Proactor 자체의 결과가 아니다. 2007년 Libman은 이상적인 Reactor와 Emulated Proactor의 본질적 성능 우위는 없다고 설명했다.
- [JProactor 프로젝트](https://sourceforge.net/projects/jproactor/) / [배포 파일](https://sourceforge.net/projects/jproactor/files/) / [원본 소스 후보 경로](https://sourceforge.net/p/jproactor/code/HEAD/tree/trunk/jproactor/src/au/com/terabit/jproactor/). 우선 Demultiplexor.java, TCPAsynchChannel.java, AsynchChannel.java, OpRead.java, OpWrite.java를 확보해 검증한다. 이번 업로드 시 개별 원본 파일의 재접근이 실패했으므로 구체적인 lock/interest 구현이나 2005 J5Proactor ZIP과의 일치 여부는 미검증으로 남긴다. 앞선 대화에서 언급한 구체 메서드/클래스 구현을 확정 사실로 간주하지 않는다. GitHub 원본 미러는 검색에서 확인되지 않았다.
- 소스 확보 시 revision, SHA256, 라이선스, 실제 leader release와 I/O 호출 순서, 동일 소켓 중복 처리 방지, close/interest 경계를 기록한다. 코드 직접 복제보다 확인한 실행 정책을 독립 재구현하고 원본 라이선스를 검토한다.
- [기존 JProRing 설계](https://github.com/choeyeonggeol16-sketch/1234/blob/19b8ca835195ba4970d35f6fe9b5104c5a114817/reports/RKern_JProRing_Java21_MultiSelector_Design_20261119.md): 이전의 Leader/Follower 제외 판단을 동일 조건 실험으로 검증한다.

## 2. 기준선 및 목표

운영 누적 기준: rkern/gameplay-optimization-20261129 @ ead7a586ed6c9b3bf439529ee6b7fd1b9b545479.
최근 4-way 시험: rkern/actual-cio-four-way-20261129 @ 4f99cfc43463b5c87091aabce021378b97327858.
최신 사용자 수정본이 있으면 그 SHA를 다시 고정하고 그 한 기준에서 A/B 분기한다.

실험은 별도 브랜치 rkern/libman-leader-follower-selector-ab-20261129 권장(아직 생성하지 않음).
운영 코드, DB, NPC, 게임 규칙, 기존 SEND/암호화/방송을 임의로 변경하지 않는다. JNI/FFM/IOCP/RIO 도입 금지. Java 21 Selector/WEPoll 그대로 사용.

현 RKern 소스:
- [CSelectorTransport](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/transport/selector/CSelectorTransport.java): Owner.work, collect, schedule/unlink, Connection.turn, readRawReady/writeRawReady, completeRead/completeWrite.
- [CIOSocket](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CIOSocket.java): READ pump, 재등록, 송신 제출.
- [CSocket](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CSocket.java): 프레이밍, cipher, WRITE 완료.
- [CUserSocket](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/core/connection/CUserSocket.java): opcode, SEND burst.
- [CIOThreadCallback](https://github.com/choeyeonggeol16-sketch/1234/blob/ead7a586ed6c9b3bf439529ee6b7fd1b9b545479/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java): 논리적 소유 샤드, 타이밍 휠, ingress, shared-turn.

기존 Owner.work는 ready 소켓을 순서대로 실행하고 Connection.turn 내부에서 READ, 완료 콜백, 가능한 WRITE를 수행한다. 앞 소켓의 WRITE 동안 뒤 소켓 READ가 밀릴 수 있다. 사용자 계측의 401µs RECV 대기 p99, 앞 소켓 처리 78%, write 구간 58%는 배경 가설이다. 분모와 측정 범위를 구분하며 원시 로그를 이번 보고서에서 독립 검증하지 않았다.

## 3. A/B/C 구조

A: 기존 고정 Selector 그대로 (대조군).

    W0 -> Selector 0 -> A READ / callback / WRITE
    W1 -> Selector 1 -> B READ / callback / WRITE

B: 공유 Selector, Leader/Follower 직접 실행.

    W0: LEADER -> 소켓 A 실행권 확보 -> 리더 권한 반환
    W0: HANDLER -> A READ / callback / WRITE / completion
    W1: LEADER -> 소켓 B 실행권 확보 -> 리더 권한 반환
    W1: HANDLER -> B READ / callback / WRITE / completion
    완료 워커 -> FOLLOWER 또는 다음 LEADER

핵심은 I/O 전에 다음 리더에게 권한을 넘기고 이벤트를 얻은 워커 자신이 I/O와 완료 콜백을 실행하는 것. 영구 poller + 작업 큐, 고정 게임 owner에 재전달, 기존 논리 샤드 전체를 worker가 순차 독점하는 shared-turn을 B라고 부르지 않는다.

C: B의 현대화 후보. B를 정확히 동작시키고 실측한 뒤에만 추가한다. ReentrantLock 기반 선출과 CAS/park 기반 선출을 따로 비교한다. 선택된 이벤트의 재사용 storage, 작은 제한 배치, wakeup/interest 변경 합치기 등을 각각 한 변수씩 비교한다. 무조건 lock-free나 busy spin을 채택하지 않는다. 고정 Selector A와 같은 worker 수(우선 2, 추가 4/8) 및 CPU 예산에서 비교한다.

## 4. Java 21 현대화 및 안전성

- 기존 CSelectorTransport 및 Connection/CIOSocket API와 ByteBuffer lease를 최대한 재사용. 매 I/O당 Op 객체, Runnable, iterator 복사 배열, 박싱, 새 큐/worker를 추가하지 않는다. 테스트용 후보에서 반드시 필요한 상태만 추가한다.
- 한 시점에 한 리더만 selector를 poll하고 selected key, 등록/interest 변경을 관리한다. selector callback/리더 lock 안에서는 게임 핸들러 및 실제 read/write를 실행하지 않는다. readiness를 기록한 뒤 lock 밖에서 직접 완료 처리한다.
- connection별 실행 token과 generation으로 동일 소켓의 READ/WRITE/close/reuse 중복 실행 방지. 선출 lock과 connection 소유권은 별개이다. 실행 중 도착한 readiness/foreign SEND는 상태에 안전하게 병합하고 누락 없는 release/recheck 및 interest 재등록을 구현한다. OP_WRITE는 실제 backpressure 발생 시만 필요에 따라 유지. partial READ/WRITE, EOF, 0바이트, close와 동시 재등록을 검증한다.
- 워커가 모두 handler인 동안 별도 permanent poller를 만들지 않는다. 복귀한 워커가 선출 가능해야 하고 idle/wakeup/종료 경합에서 잃어버린 깨우기가 없어야 한다. CPU spin/컨텍스트 전환 비용을 측정한다.
- 기존 512-slot Serializer, rolling cipher, SEND 병합, 프레임 경계, 큐 cap 및 buffer lifetime을 보존한다. 서로 다른 소켓의 write를 한 syscall로 합칠 수 있다고 가정하지 않는다.
- **게임 소유권은 핵심 위험:** 현재 CIO는 논리 shard의 배타 실행과 affinity 검사를 전제로 한다. worker 번호만 바꾸거나 ThreadLocal shard 값을 위조하고 owner check를 무력화하지 않는다. 동일 소켓 직렬화와 동일 월드/캐릭터 상태 직렬화는 별개이다. 타이머, NPC, 외부 생산자, CacheD ACK 및 다른 유저 공격의 경합을 감사한다. 논리 shard 전체 실행권이 필요한 후보는 B-shard로 별도 표기한다.
- 첫 실험은 기존 암호화 TCP benchmark의 제한된 callback에서 실제 READ/WRITE/완료 병렬성을 비교한다. 실제 게임 핸들러는 필요한 소유권과 순서가 증명된 경우에만 연결한다. 증명하지 못하면 후보를 실험 전용으로 유지하며 운영 채택하지 않는다.
- shutdown: 신규 제출 차단, selector 깨우기, 진행 handler 완료/취소, 모든 worker join, 슬롯·버퍼·등록·대기 작업 회수 확인. 원래 close/drain/partial send 의미를 보존한다.

## 5. 시험 방법 (Windows 우선)

기존 [GameSendBenchmark.java](https://github.com/choeyeonggeol16-sketch/1234/blob/4f99cfc43463b5c87091aabce021378b97327858/rkern/docs/jproring_cio_integration_20261120/GameSendBenchmark.java) / [run_game_ab.py](https://github.com/choeyeonggeol16-sketch/1234/blob/4f99cfc43463b5c87091aabce021378b97327858/rkern/docs/jproring_cio_integration_20261120/run_game_ab.py) 재사용. 기준/후보의 패킷 크기, 암호화, opcode, 응답 종류, JVM, heap/direct cap, CPU, worker 수, warmup/measure, 클라이언트, connection lifetime 및 CPU 샘플 시점 동일. 기존 benchmark의 logical shard 검사는 무단 제거하지 말고 transport-only 진단과 production integration을 명확히 분리한다.

- 1,024 연결 포화: W1/W8, 기존 runner와 동일한 profile. 5,000 연결 혼합(활성 1,000) 및 전체 활성, 10,000 연결 추가 도전. 256B와 4KiB, burst/broadcast 모의 외부 송신, 편중 부하, 느린 수신자, 재접속 포함.
- 동일 Windows 호스트에서 A/B(/C) 교차 순서 독립 JVM 최소 5쌍. 충분한 예열 및 60초 이상 혼합 지속 시험, 이후 장시간 soak. Windows ETW/WPA는 별도 계측 회차로 running/ready/waiting 확인. Linux 보완은 같은 OS 내부 비교로만 해석.
- 응답/초, 서버 전체 CPU µs/응답, p50/p95/p99/p99.9, RSS, allocation/response, 오류/거절, worker별 실행 분포, select/read/write/wakeup/interest 호출 수, leader lock 경합/인계 횟수, CPU migration, ready->read 및 send->write 대기를 기록. 계측 ON/OFF 성능을 섞지 않는다. 5,000혼합 실제 활성 수 명시.
- 동일 connection에서 read/write/callback이 한 번만 처리되는지, 암호화 rolling state/순번/전체 wire bytes, multi-producer FIFO, partial write/read, close/reconnect, 잔여 work와 lease 0, shutdown join, 동시 타이머 진행, stale callback, starvation, 느린 핸들러 상황을 검증한다.
- 특히 다른 워커가 이미 write하는 동안 리더가 다른 소켓을 받아 READ하는 실제 동시성 계측을 확인한다. 단순 역할명 변경이나 추가 전달이 아닌지 기록한다.

## 6. 채택 조건

정합성 오류/누수/중복 처리/owner race가 하나라도 재현되면 운영 반영 중단. 동일 기준의 5,000 혼합 CPU 및 전체 RTT p99, 처리량과 1,024 포화 처리량에서 지속적인 이득을 우선 요구한다. 15µs/응답, READ 대기 p99 100µs 및 전체 RTT p99 1ms는 도전 목표이며 결과가 아니다. RECV 대기를 SEND 대기로 옮기거나 worker/CPU 예산 증가로 이긴 것을 채택 근거로 쓰지 않는다. 차이가 작거나 부하별 퇴행이 확인되면 기존 고정 Selector를 유지한다. 결과는 원시 CSV/JSON과 commit, 명령, 환경을 저장한 단일 보고서로 제출한다.


## 7. D — POSIX Proactor식 Dispatcher 발전형의 Java 21 적응

### 7.1. 원본 근거와 성능 자료

- [2005-11-25 논문](https://www.artima.com/articles/comparing-two-high-performance-io-design-patterns)의 결론은 Linux Java가 C++에 상당히 근접했다는 것이다. C++ 추월을 입증했다는 뜻은 아니다. [2005-12-16 저자 답변](https://www.artima.com/forums/flat.jsp?forum=226&start=0&thread=138097)에 따르면 해당 그래프는 J5Proactor 이전 버전이며 개선판은 멀티 CPU에서 더 빠르다고 설명했다. 개선판의 절대 수치와 C++ 추월 여부는 미확인이다.
- [JProactor 공개 배포 목록](https://sourceforge.net/projects/jproactor/files/)에서 1.0.3 이후 별도의 Java 발전판은 확인하지 못했다. 원본 ZIP/세부 소스의 미검증 상태는 1절과 같다.
- [New Proactor implementation for POSIX](https://docs.huihoo.com/ace_tao/proactor.html) §4.1~4.4, §5~7: 리더 대기 중에도 follower가 게시된 완료를 처리한다. 공통 완료 큐 우선 소비, follower 우선 통지, follower가 없을 때 leader 깨우기, callback을 공유 mutex 밖에서 실행하는 정책을 설명한다. 완료 결과의 재사용과 intrusive queue도 설명한다. §6.2의 타이머 스레드 제거는 TODO이며 구현 확인 사실이 아니다.
- D는 C++ 문서의 아이디어를 Java 21에 독립적으로 적응한 후보이다. J5Proactor보다 나중에 출시된 Java 버전이나 C++을 추월한 실측 구현이라고 부르지 않는다.

### 7.2. 후보 D1 — 유휴 follower의 유용한 작업 처리

B 또는 C 중 검증된 빠른 기준을 사용한다. 기존 worker만 사용한다. 별도 poller, 타이머 스레드, 게임 전달 큐 추가 금지. 기존 bounded mailbox 및 재사용 가능한 작업 상태의 소유권을 명확히 유지한다.

    Worker 0: LEADER -> Selector 대기
    Worker 1: FOLLOWER -> 기존 게시 작업 확인
      작업 있음: HANDLER -> 안전한 완료 처리 -> 다시 역할 선택
      작업 없음: 다음 LEADER 선출 대기
    Leader: ready 소켓 실행권 확보 -> leadership 반환
      -> 직접 read/write -> 기존 completion callback
      -> 다시 역할 선택

- follower가 처리할 수 있는 작업은 기존 소유권 정책에 맞는 완료/제어 작업으로 제한한다. affinity가 필요한 캐릭터 타이머, DB ACK, 월드 변경은 해당 논리 owner의 배타 실행권을 확보해야 한다. 단순 ThreadLocal 위조로 우회하지 않는다. 안전한 작업 분리가 증명되지 않으면 transport-only 실험으로 제한한다.
- 게시 시 공유 상태를 publish한 뒤 idle follower를 우선 깨운다. follower가 없고 leader가 대기 중이면 selector.wakeup(); 모두 실행 중이면 돌아오는 worker가 재검사하도록 한다. 작업이 selector interest/registration 등 리더 전용이면 follower 유무와 별개로 리더를 깨워야 한다.
- follower 선출/대기/통지와 queue publish 사이의 lost-wakeup 방지 프로토콜을 명시한다. 대기자 등록 후 재확인, shutdown wake-all, 중복 깨우기 계측. leader 선출과 connection 실행권은 독립된 상태이다.
- 실제 I/O, 사용자 callback, 장시간 작업은 dispatcher lock 밖에서 수행한다. 기존 FIFO/rolling cipher/partial write/backpressure/lease 수명/close 의미 보존. 실행 중 동일 소켓의 readiness는 원자적으로 병합하고 release-recheck한다.

### 7.3. 후보 D2 — 제한된 ready/completion 배치

D1이 안전하고 유효할 때만 별도 비교한다. 원본의 공통 완료 큐 아이디어를 참고하되 Selector readiness와 실제 I/O completion을 동일시하지 않는다. 리더는 준비 소켓을 기존 재사용 ready storage에 기록하고 leadership을 반환한다. 다음 worker는 준비된 소켓을 배타적으로 claim하여 실제 I/O와 기존 callback을 직접 수행한다. 별도 완료 작업 재전달이 기본 경로에 추가되면 안 된다.

- readiness와 게시 완료의 종류/순서/소유권을 구분한다. 기존 작업 저장 구조를 재사용할 수 없으면 실험 전용 bounded 구조의 비용을 별도 기록하고 운영 적용 전에 검토한다.
- batch 1/4/8/16을 한 변수씩 비교한다. queue 처리량이 높더라도 커널 폴링과 만료 타이머가 굶지 않도록 작업 budget과 시간 상한을 둔다. 읽기 우선 때문에 송신이 밀리거나 느린 소켓이 다른 연결을 막지 않는지 검증한다.
- 모든 worker가 handler일 때 별도 poller를 추가하지 않는다. 첫 복귀 worker의 선출 및 즉시 진행을 검증한다.
- 기존 CIO timing wheel은 그대로 유지한다. follower의 timer 담당은 안전한 소유권과 기존 tick/cancel 보존을 입증한 후에만 별도 실험한다.

### 7.4. 비교와 채택

A(고정 Selector), B(원형 Leader/Follower), C(현대화), D1(follower 작업/통지 최적화), D2(제한된 배치)를 같은 worker/CPU/프로토콜/부하로 비교한다. B/C/D는 구현 경로가 실제로 다른지 코드 및 계측으로 입증한다. 먼저 정합성 회귀를 통과시킨 뒤 5절의 Windows TCP 벤치마크를 수행한다. 각 후보의 결과를 별도로 기록하고 한 번에 합쳐 채택하지 않는다.

추가 측정: leader handoff/응답, wakeup/응답, follower 유휴율, 게시 완료 지연, ready 큐 체류 p99, lock hold/contended time, poll 공백, worker별 READ/WRITE 동시성, timer 지연. 응답당 CPU, 전체 RTT p99, 처리량, allocation 및 RSS를 기존 표와 함께 표시한다. 과거 고정 IOCP/공유 IOCP 측정값을 새 회차의 A/B 분모로 사용하지 않는다. 실측에서 우세하고 수명·순서·소유권 검증이 통과한 후보만 채택한다.

이번 추가는 설계 지시서이며 후보 코드 수정, 컴파일, 벤치마크 실행은 하지 않았다.

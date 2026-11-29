# RKern 이벤트 통합 후속 감사 — CBugRace 책임 분류 및 실제 오류 수정

기준: [gameplay-optimization 최신 커밋 a6daf0f](https://github.com/choeyeonggeol16-sketch/1234/tree/a6daf0f6b5aceddad86f2b3318717eb457bc5469) (2026-11-29 09:59 KST).
NC 기준: 공개 OFF 복원 소스 abbb2e5.
**이번 커밋은 수정 지시서만 작성한다. 구현 담당자는 최신 소스에서 아래 오류를 재현하고 실제 수정 및 회귀 검증까지 완료해야 한다. 단순 이름 변경이나 호출 이관만으로 완료 처리 금지.**

## 1. CBugRace — NC 원본과 대조하여 책임 재분류

사용자 확정 명칭: `BugRaceController` → `CBugRace`. CBugRace는 리니지1 적응 명칭이다. NC 원본의 이름이 CBugRace라고 주장하지 않는다.

### NC 확인 근거

- [MonRaceData.h L16–170](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.h#L16-L170): MONRACESTATUS, CMonRaceData(주자 ID, 이름, 속도, 상태, 전적), CMonRaceDB(경주 상태, 레이스 ID, 주자 목록, 배당, 순위, 티켓, 경주 패킷 및 정산 요청).
- [MonRaceData.h L174–235](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.h#L174-L235): CMonRacePacket(응답 및 티켓/아데나 처리), CMonRaceHTML(NPC 메뉴, 구매/판매, 결과 조회).
- [MonRaceData.cpp L938–1001](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.cpp#L938-L1001): ChangeRaceStatus가 준비, 판매, 판매 종료, 경기 시작, 결과 확정, 종료, 초기화를 담당한다.
- [MonRaceData.cpp L1237–1425](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.cpp#L1237-L1425): TimerCalled가 경기 시작 시각, 판매 종료, 출발, 주행, 결과 확인 및 정산 단계로 전환한다.
- [NPC.cpp L1473–1490](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/NPC.cpp#L1473-L1490): 실제 실행 진입점은 CNPC::TimerExpired → 경주 관리 NPC class 0x55 확인 → CMonRaceDB::CheckMonRaceKeeper → CMonRaceDB::TimerCalled. NC 경주가 CEventManager에 직접 등록된다고 잘못 설명하지 않는다.
- [MonRaceData.cpp L285–332](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.cpp#L285-L332): 판매 상태와 현재 race ID 확인 후 티켓 구매 요청. [L672–716](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.cpp#L672-L716): 결과 및 주자 전적 저장 요청.

NC는 경주 엔진과 데이터·응답·NPC UI의 책임을 나누며, 경주 데이터베이스 객체가 단순 SQL DAO가 아니라 경기 전체의 상태 소유자라는 점이 중요하다.

### RKern 목표 구조

```text
CEventManager / ET_MATCH ("bug-race")
  └─ CBugRace (L1 경기 상태 소유)
       ├─ 주자 데이터 / 경주 상태 (CMonRaceData 책임 참고)
       ├─ 기존 CInstanceWork / RunBug의 이동 실행
       ├─ 판매, 배당, 결과 확정 및 공지
       └─ 기존 CacheD 정산·결과 영속화 (BugRacePersistence 책임)
NPC HTML / 패킷 / 상점 / 아이템
  └─ CBugRace의 검증된 경기·티켓 인터페이스
```

- 기존 Controller/BugRaceController.java를 삭제하고 CBugRace.java로 변경. 경주 전용 패키지(예: model.character.combat.arena.bugrace)는 기존 패키지 구조와 맞춰 선택한다. BugRacePersistence가 package-private이므로 동일 책임 패키지로 함께 이관할 필요가 있는지 확인한다.
- 현재 [BugRaceController L58–105](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L58-L105)는 익명 CEvent를 ET_MATCH에 등록한다. CBugRace가 직접 이벤트 역할을 맡을 수 있는지 확인하고 불필요한 래퍼를 제거한다. 일정 등록은 하나만 남기며 NC NPC heartbeat를 별도로 추가하여 중복 실행시키지 않는다.
- CMonRaceData / CMonRacePacket / CMonRaceHTML에 실제 대응하는 기존 L1 데이터와 호출 경로를 찾아 정리한다. 데이터 차이마다 새 클래스 남발 금지. 기존 L1Racer, L1RaceTicket, BugRacePersistence, 아이템/상점/HTML 처리의 적정 책임을 확인하여 통합 또는 이관한다. 이름 변경은 사용자의 CBugRace 명칭을 우선하고 다른 명칭은 실제 원본 역할에 대응할 때만 적용한다.
- [GameServer L605–609](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/GameServer.java#L605-L609), [CWorldEvents L20–34](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CWorldEvents.java#L20-L34), 모든 NPC/상점/티켓 구매/환전/GM/아이템/테스트 호출, 설정 reload 및 동적 티켓 템플릿을 전수 추적한다. 기존 BugRaceController import/new/getInstance 등 참조 0 확인. 호환용 구형 클래스 금지.
- NC의 8주자, 20분 일정, L2 배당/패킷/좌표를 L1에 강제 적용하지 않는다. 기존 5주자, 경기 간격, 판매·환전·배당·경기장 규칙을 보존하면서 내부 실행 구조를 개편한다.

## 2. P0 — 시간제 사냥터 종료 및 귀환 누락

근거: [CFieldCycle L70–98, L111–144](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CFieldCycle.java#L70-L144), [CEventManager L63–110](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CEventManager.java#L63-L110), [L159–197](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CEventManager.java#L159-L197).

### F01 삭제·비활성화 시 실제 귀환이 실행되지 않음 (높음)

- SetEventEnable(false) → cancel → Stop(), 또는 ReloadAll에서 제거된 이벤트 → retire → Stop(). 현재 CFieldCycle.Stop은 opening과 lastClosure를 null로 만드는 데 그친다.
- 입장만 닫히고 해당 맵에 남은 접속자의 귀환 작업은 실행되지 않는다. 제거 후 ownsClosure는 GetEvent(id)가 존재해야 하므로 단순 Stop에 기존 evacuate 호출을 붙여도 실패한다.
- 수정: 운영 중 비활성화·삭제·폐장과 서버 전체 종료를 구분. 닫힘의 generation/identity 및 완료 전까지의 귀환 책임을 보존하고 먼저 신규 입장을 차단한다. 삭제된 event ID가 registry에서 사라져도 이미 승인된 closure가 정당하게 완료될 수 있도록 기존 상태/owner 실행 경로에서 수명을 보장한다.
- 정상적인 전체 서버 종료에서는 불필요한 전원 텔레포트를 강제하지 않고 기존 disconnect/save 흐름을 보존한다. 운영 중 이벤트만 닫는 것과 혼동하지 말 것.
- 동일 일정 reload 시 기존 open token을 보존하되, 새 정의에서 제외된 실제 맵 및 삭제된 입장 경로의 처리도 검증한다. 리로드 중 새 입장이 가능한 빈 구간, 기존 승인 후 늦은 도착, 새 opening과 이전 closure의 경쟁을 검사한다.

### F02 귀환 재시도 실패/텔레포트 실패 시 영구 잔류 (높음)

- CFieldCycle.evacuate L131–132는 completeSession 거부 후 CWorldWork.schedule의 반환값을 무시한다. 예약이 null이면 귀환이 사라진다.
- L128의 두 TeleportImmediately 호출이 모두 false이면 후속 처리도 없다. 실제 귀환 실패가 완료로 취급되지 않도록 해야 한다.
- DoTickAction L84–95는 opening을 null로 만들고 공지부터 실행하므로 공지/조회/제출에서 예외가 나면 다음 tick에서 같은 closure의 남은 유저가 자동 복구된다고 볼 수 없다.
- 수정: closure 단위 미완료 작업을 기존 bounded owner/timer 및 재시도 메커니즘에 연결한다. 예약 성공·owner 게시·실제 이동 성공을 구분하여 완료 확인을 한다. 무한 신규 task/queue, 1ms spin 금지. session stamp, 실제 map identity, opening identity, 이동 전후 상태를 검증한다.
- 재시도 중 다른 지역으로 이동/로그아웃/재접속한 PC나 새 opening의 정당한 입장자를 잘못 추방하지 않는다. 안내 공지·효과는 중복하지 않고 해당 맵만 조회한다.
- [CFieldCycleSystem L41–52](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CFieldCycleSystem.java#L41-L52) 및 TeleporterActionListener.enterField의 유료 입장/receipt 뒤 도착도 함께 검증. 기존 TeleportItemPayment/CacheD 비용 확정 경로 유지. 실패로 재화만 잃거나 정상 입장이 무효화되는 경우를 방지한다.

## 3. P0 — 지배의 탑 보스 예약 유실

근거: [CReservationNPCSpawnTimer L42–74](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/instance/dungeon/tower/bosscontroller/CReservationNPCSpawnTimer.java#L42-L74).

### F03 실제 스폰 완료 전에 dispatched를 확정 (높음)

- DoTickAction은 CInstanceWork.tryExecute가 true이면 즉시 dispatched = due.at()로 갱신하고 다음 일정으로 넘어간다.
- 대기 중 Reload가 실행되면 이전 worker는 GetEvent(ID) != this 조건에서 return. 새 이벤트는 Reload에서 이미 dispatched를 복사했으므로 그 시각을 건너뛴다. 즉, 승인된 작업과 실제 스폰 완료가 분리되지 않아 유실될 수 있다.
- 개별 spawn에서 예외가 발생해도 로그 후 해당 due를 완료로 취급하는 경로가 있다. 또한 Start가 빈 정의일 때 아무것도 하지 않으므로, 실제 reload 호출 경로가 있다면 기존 일정이 남는지도 확인한다.
- 수정: 원래 due identity, 대상 보스/맵 및 generation을 유지하면서 대기·실행·실제 완료를 구분한다. 기존 CInstanceWork와 스폰 소유자(CBossNpcMaker 및 기존 floor 실행)를 활용한다. 리로드 중 유효한 due는 신 generation에 인계하거나 기존 승인 작업의 확정 처리를 안전하게 인정한다. 정책상 삭제된 일정만 명시적으로 취소한다.
- 같은 due의 일부 보스만 성공한 경우 성공한 보스는 재스폰하지 않고 실패 대상만 재시도한다. alive NPC 조회만으로 check-then-spawn 경쟁이 해결됐다고 간주하지 않는다. GM 스폰/보스 부활/여러 예약과의 중복 실행을 검증한다.
- 주기 지연으로 여러 due가 지나갈 때 기존 L1의 허용 범위 및 복구 정책을 명시한다. 다음 일정 계산이 과거 due를 무조건 폐기하는지 검사한다.
- 별도 글로벌 스레드/스폰 큐 추가 없이 기존 owner에서 처리한다.

## 4. P0 — CBugRace 실제 오류 및 성능 리팩토링

### F04 큐 거부 시 1ms 재시도 폭주

근거: [BugRaceController L58–105](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L58-L105), [L271–323](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L271-L323).
- signalTick에서 CInstanceWork.execute 거부 시 tickInFlight=false로 복구하지만 nextRunAtMs를 미래로 갱신하지 않는다. 익명 이벤트는 persistence.canStartRace가 true일 때 Math.max(now+1,nextRunAtMs)를 반환하여 1ms 재예약이 반복될 수 있다.
- 명시적인 bounded backoff(기존 1초 수준의 실패 복구 계약 우선)와 admission 결과를 일치시킨다. 정상적인 주자 1ms 이동 이벤트와 거부 재시도는 구분한다.
- [L1035–1055](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L1035-L1055)의 rejectedDueMs 복구가 실제 rejected deadline에 맞춰 계속 실행되는지 검증한다. 경기 상태의 다음 시각이 멀더라도 실패한 주자 타이머가 영구 정지하면 안 된다.
- CacheD 정산 재시도도 유지하되 DB 지연 동안 월드 owner에서 blocking 대기하지 않는다.

### F05 부분 초기화 실패 후 PREPARE 진입 및 경기 정지 가능

근거: [BugRaceController L271–323](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L271-L323), [L324–360](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L324-L360).
- initRaceGame은 round 증가, 상태 초기화, NPC/상점/주자 초기화, 문 변경 등을 수행하며 Exception을 빈 catch로 삼킨다. 호출자는 정상 반환으로 보고 PREPARE로 진행한다.
- checkStartRace가 _nextRaceTime을 먼저 증가시키는 경로도 포함하여 초기화 실패를 성공으로 처리하지 않게 수정한다.
- 초기화의 완료/실패 경계를 명시하고 부분 생성 NPC, 티켓 SKU, 상점, 문/상태를 재실행 가능한 단위로 정리한다. 실패 후 같은 회차를 무조건 중복 생성하거나 건너뛰지 않는다. 성공한 초기화만 다음 단계와 판매를 허용한다.
- [MonRaceData.cpp L938–1001](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/MonRaceData.cpp#L938-L1001)의 명시적 ChangeRaceStatus 전환을 참고하되 L1 단계와 실제 부수효과를 보존한다.

### F06 결승·결과 저장·회차 수명

근거: [BugRaceController L945–991](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L945-L991), [L1006–1055](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L1006-L1055), [BugRacePersistence](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRacePersistence.java).
- goalIn은 호출마다 _ranking을 증가시키며 메서드 자체에 lane별 중복 확정 가드가 없다. RunBug의 실제 모든 goalIn 호출과 취소/재시도 경로를 추적해 중복 도착이 가능한지 확인하고 회차/주자별 exactly-once 결과를 보장한다. 실제 중복 호출이 발생했다고 단정하지 않는다.
- RunBug._epoch는 clockEpoch(서비스 start/stop)이며 경기 회차 ID가 아니다. 이전 회차의 이동/공지/결승 callback이 다음 회차를 수정할 수 없는지 검증하고 필요 시 round identity를 기존 상태에 포함한다.
- winner 공지 지연 callback이 현재 _round/_littleBugBear를 참조하는 부분은 확정된 회차/이름을 캡처하는 등 stale callback을 방지한다. 실제 scheduleRequired 실패 시 이미 확정된 경주 결과/전적과 공지를 분리하여 복구한다.
- _ranking, _complete, 배열·배당·티켓 상태의 실제 접근 스레드를 추적한다. packet owner, CInstanceWork, CacheD 간 race를 검증하고 기존 직렬화/최소 동기화로 해결한다.
- 기존 BugRacePersistence의 bounded pending history, 전적 저장, CacheD ordered retry, canStartRace gate 및 awaitPersistence를 보존한다. 결승 순위/전적/당첨금/티켓 소유권의 중복 확정 금지.
- 구매 수량, packCount 곱셈/합계 overflow, 배당 계산, 판매 종료 직전 구매·환전, 과거 경기표 재화, 영속화 실패를 감사하고 발견된 실제 문제를 수정한다. L1 기존 배당 공식 자체를 임의로 교체하지 않는다.
- RunBug의 동일 5x5 상수 배열 중복 생성 등 실제 불필요한 할당은 공유 불변 데이터로 정리할 수 있다. 주자 5개 및 기존 인스턴스 실행 구조 유지. 불필요한 객체/클래스 분리보다 실제 hot path, 수명과 할당 개선을 우선한다.

### F07 경주 종료 및 등록 수명

근거: [GameServer L545–609](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/GameServer.java#L545-L609), [BugRaceController L58–105](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/Controller/BugRaceController.java#L58-L105).
- CEventManager.Stop은 서버 종료 초기에 호출되지만 현재 경주 익명 CEvent에는 Stop override가 없고, BugRaceController.stop은 CInstanceWork/CWorldWork drain 이후에 호출된다. 개별 RunBug callback이 종료 중 계속 예약하는지 검증한다.
- CBugRace의 이벤트 stop/disable과 경주 admission stop을 연결한다. 이전 callback fence, 주자/카운트다운 취소, 승인된 경기 결과의 안전한 저장 및 기존 CacheD drain 순서를 보장한다. 운영 중 disable/re-enable 및 서비스 종료에서 중복 등록/경주 재개 오류를 방지한다.
- stop을 앞당기면서 확정된 결과가 소실되지 않도록 기존 persistence await 및 재시도를 유지하고, 경주 lock을 잡은 채 DB 대기하지 않는다.

## 5. P1 — 공통 manager의 추가 경계 검증

아래는 정적 검토에서 확인된 경로이며 실제 재현 여부와 수정 범위를 먼저 확인한다.

- [CEventManager L181–237](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CEventManager.java#L181-L237): 최초 wheel 등록 실패는 refused에 기록하나, 등록 후 CServerTimer가 worker admission 거부로 재예약하다 실패하여 discard되는 경우 manager가 timer != null로 남는 경로가 있는지 확인한다. [CServerTimer L119–162](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/network/thread/CServerTimer.java#L119-L162)에서 AddTimer 실패 시 discard. 실제 실패 재현 후 기존 timer admission/취소 계약을 사용하여 잃어버린 deadline을 복구한다. 네트워크 공통 코어를 광범위하게 바꾸지 않는다.
- [CEventTimer L20–29](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/event/CEventTimer.java#L20-L29), [CReservationAnnounceTimer L56–94](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/src/l1j/server/server/model/world/announcement/CReservationAnnounceTimer.java#L56-L94): 정상 reload에서 due/그룹 cursor가 초기화된다. 변경 없는 주기/일정/메시지의 남은 시간 및 회차 유지 여부를 확인한다. 변경된 정의는 명시된 정책에 맞게 다시 계산한다. 정상적인 GM 리로드 때문에 공지가 처음부터 반복되거나 누락되지 않아야 한다.
- 다른 기존 콘텐츠의 일정/DB 처리, 아즈모단 삭제, NPC 대사, 오라, 변신, 네트워크는 범위 밖이다. 이미 적용된 변경을 원복하지 않는다.

## 6. 완료 조건 — 이름 이관만으로 완료 금지

최신 HEAD 기준으로 전체 참조 조사:
```sh
rg -n 'BugRaceController|BugRacePersistence|CBugRace|RunBug|goalIn\(|on_buy_ticket|SaveAllRacer|L1RaceTicket|bug-race|EXECUTE_STATUS_|CFieldCycle|ownsClosure|CReservationNPCSpawnTimer' rkern
```
1. Java 21 전체 의존성 컴파일. 구형 BugRaceController 클래스 및 모든 참조 0. 이벤트 등록 1회, 새 worker/중복 queue/중복 timer 0.
2. 시간제 사냥터: 실제 PC가 있는 상태에서 disable, 삭제, 종료, 동일·변경 reload, 두 귀환 좌표 실패, owner/wheel admission 실패, 늦은 유료 입장, 재접속/맵 이동/재개방. 대상 맵 미처리 인원과 비용 유실 0, 불필요한 귀환·공지 중복 0.
3. 지배 보스: due 게시 직후 worker를 지연시킨 채 reload/disable, spawn 예외/부분 성공, 중복 예약, GM 스폰/기존 보스 생존. 유효 due 누락/중복 스폰 0.
4. CBugRace: 초기화 단계별 오류 주입, 5주자 완주, 중복 goalIn, 이전 회차 stale callback, 판매 마감과 구매·환전 경쟁, SQL/CacheD 장애 및 retry, 강제 종료/재시작, 서비스 disable/re-enable, 타이머 거부 지속. 실제 경주·티켓·당첨금·전적 동등성 및 중복 지급/차감 0. bounded backoff 및 실제 retry 횟수 측정.
5. 이벤트 회귀: [EventManagerRegression.java](https://github.com/choeyeonggeol16-sketch/1234/blob/a6daf0f6b5aceddad86f2b3318717eb457bc5469/rkern/tests/events/EventManagerRegression.java) 확장. 기존 테스트에는 시간 경계/열림 token/SQL reload/실행 격리가 있으나 실제 유저 귀환 및 스폰 대기 중 reload와 경주 결승 경쟁을 명시적으로 추가한다. JFR 할당/CPU 측정은 동일 부하로 비교하고 실행하지 않은 테스트는 실행했다고 보고하지 않는다.
6. 최종 보고에는 NC 원본 → L1 적용 책임 대응표, CBugRace 이름/패키지와 전체 호출 이관, 실제 수정한 버그 및 재현/회귀 결과, 변경 파일 목록, 미검증 부분을 기록한다. 실제 결함을 수정하지 않고 클래스 이동이나 이름 변경만 수행한 작업은 미완료다.

이 지시서는 a6daf0f의 정적 코드 리뷰 결과다. 전체 Java 컴파일, 실제 DB 및 게임 실행 검증은 이번 보고서 작성 단계에서 수행하지 않았다. 기존 보고서의 통합 방향을 유지하되 실제 확인한 후속 결함을 종결한다.

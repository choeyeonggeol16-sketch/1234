# RKern / NC CBotReportAgent — 자동사냥 신고 재사용 시간 경량화

- 작성일: 2026-12-02 KST
- RKern 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (브랜치 head 재확인)
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e
- 목표: 신고 재사용 시간에 사용하는 ReportDeley, CServerTimer, 종료 콜백과 참조 필드를 제거하고 NC와 같은 timestamp 기반 시간 판정으로 변경한다.
- 범위: 현재 리니지1 신고 기능의 재사용 시간 관리와 호출부. 신고 조건·횟수·대상·보상·처벌·캡차·DB 정책 변경 금지.
- 이번 커밋은 구현/검증 지시 보고서이며 production 수정은 포함하지 않는다.

## 1. NC 실제 구현 대조

[BotReportAgent.cpp 239~282](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/BotReportAgent.cpp#L239-L282)

- CBotReportAgent::SetStopBotReport(accountId, seconds)는 현재 시각 및 설정된 reportReuseDelaySeconds를 이용하여 PointInfo.m_tReportedTime을 갱신한다.
- CBotReportAgent::GetRemainDelay(accountId)는 저장된 신고 시각과 현재 시각의 차이로 남은 시간을 계산하며 0 미만은 0으로 반환한다. 미등록 계정의 초기값도 NC 코드에는 별도의 의미가 있으므로 이를 L1에 그대로 이식하지 않는다.
- CBotReportAgent::TimerExpired는 60초마다 날짜 변경에 따른 공유 신고 상태를 초기화한다. 개별 신고마다 재사용 시간이 끝날 때 실행할 전용 타이머를 등록하는 구조가 아니다.
- 가져올 것은 신고 timestamp, GetRemainDelay 및 SetStopBotReport의 역할이다. NC의 계정 단위 PointInfo/공유 agent, 신고 포인트, 날짜 초기화, 재사용 시간 설정 및 IP/혈맹 제한은 RKern의 기존 정책을 바꾸므로 임의 도입하지 않는다.

## 2. RKern 최신 소스 확인

- [L1PcInstance.java 270~312](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L270-L312)
  - startReportDeley()는 new ReportDeley(this)를 생성하고 CServerTimer.onceSignalOnShard(..., 100000L, () -> completeReportDeley(next))를 등록한다.
  - 성공 시 _reportdeley와 _reportDelayFuture를 교체하고 _isReport=false로 설정하며 이전 타이머를 취소한다.
  - 등록 실패 시 기존 상태를 보존한다. completeReportDeley는 task identity 검증 후 참조를 제거하고, 로그아웃 중이 아니며 살아 있을 때만 setReport(true)를 실행한다.
  - stopReportDeley는 참조와 타이머를 정리하지만 _isReport를 true로 변경하지 않는다. 기존 생명주기 및 호출 조건을 반드시 확인해야 한다.
- [ReportDeley.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/ReportDeley.java): PC 참조를 보유하는 Runnable이며 run()에서 completeReportDeley(this)를 호출한다.
- [CServerTimer.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CServerTimer.java): 기존 CIO wheel 위의 owner signal timer. 신고할 때 새 timer, Runnable, 캡처 콜백 및 타이머 등록/취소 비용이 발생한다. 별도 스레드가 만들어지는 것은 아니다.
- L1PcInstance의 로그아웃 및 무인상점 전환 정리부(1872, 1918행)에서 stopReportDeley를 호출하는 것도 확인했다.
- 신고 요청 진입점 전체는 현재 브랜치에서 전수 확인하지 못했다. GitHub 기본 브랜치 검색 결과가 없다는 이유로 미사용 코드라고 단정하지 않는다. 구현 전에 최신 SRC를 내려받아 실제 전체 호출부와 DB/script 연결을 직접 조사한다.

## 3. 구현 지시 — NC 명칭 및 timestamp 사용

1. 기존 PC 신고 상태를 관리하는 L1PcInstance(User 역할)에 NC 명칭 SetStopBotReport(), GetRemainDelay() 및 m_tReportedTime 또는 이에 대응하는 monotonic reuse deadline primitive 필드를 적용한다. 기존 isReport()/setReport()가 가진 허용 상태의 의미가 단순 재사용 시간과 별개인지 확인하고 정확한 의미를 보존한다. NC 이름은 역할에 맞추되 Java에 불필요한 CBotReportAgent 인스턴스/중복 관리자를 새로 만들지 않는다.
2. 성공적으로 신고 재사용 제한을 적용하는 기존 지점에서 100초 제한을 timestamp/deadline으로 기록한다. 반복 신고/갱신 시 기존 재설정 의미를 유지한다. 조회는 현재 시간과 deadline을 비교하여 남은 시간을 계산하고 0 미만이 되지 않게 한다. 기존 CIO의 monotonic clock 단위와 일치시키고 overflow 안전한 차이 비교를 적용한다. 캐릭터별 제한을 계정별로 바꾸지 않는다.
3. 신고 가능 여부를 확인할 때 시간을 계산하는 방식부터 적용한다. 시간이 경과했다는 이유만으로 별도 callback을 실행할 필요가 없는 경로는 기존 User heartbeat조차 추가하지 않는다. 기존 사망/부활/로그아웃 등 경계의 상태 정리가 실제로 필요한 경우에만 기존 User timer/생명주기 훅을 재사용한다.
4. 기존 completeReportDeley는 만료 시 PC가 사망했거나 로그아웃 중이면 신고 가능 상태를 복원하지 않는다. 무인상점 전환의 stopReportDeley도 단순 허용 복구가 아니다. 모든 setReport/isReport 호출과 사망·부활 후 재허용 경로를 확인하기 전에 isReport = now >= deadline 같은 무조건 허용 구현을 적용하지 않는다. 원본과 다른 영구 제한 또는 우회가 발견되면 재현 결과와 수정 근거를 분리 보고하고 의도된 정책을 확인한다.
5. 기존 begin/check/report 순서와 동시 신고 admission을 보존한다. 단순 check 후 별도 write는 동시에 여러 요청이 통과할 수 있다. 기존 PC serializer 또는 현재 동기화 경계를 활용하고, 필요한 경우 primitive CAS 등 기존 실행 구조에 맞는 최소 비용 방법을 검토한다. 기존 타이머 등록 실패 조건에 의존하는 동작도 확인한다. 스레드·큐·락·타이머·장수명 객체를 새로 만들지 않는다.
6. 최신 전체 SRC에서 ReportDeley, startReportDeley, completeReportDeley, stopReportDeley, _reportdeley, _reportDelayFuture, _isReport, isReport, setReport, /신고, 관련 패킷 및 캡차/신고 처리 호출부를 전수 검색한다. 실제 미사용인지, 설정/명령어/클라이언트 경로가 남아 있는지 확인한다. 클래스/메서드 개명 후 호출 및 참조를 모두 정리한다.
7. 동작 동등성이 검증된 경우 ReportDeley 클래스, _reportdeley/_reportDelayFuture, 전용 CServerTimer 생성 및 종료 콜백, 구형 스케줄/취소 경로를 제거한다. CServerTimer 공통 기능 및 다른 타이머는 변경하지 않는다. 신고 성공·실패 메시지, 처리 순서, 기존 재사용 시간 및 대상 검증은 그대로 유지한다.

## 4. 수정 후 작업자가 직접 검증

- 최신 전체 SRC 호출부 검색 및 Java 21 전체 의존성 타입 컴파일. 기존 신고 기능이 실제 사용되는 경로인지 우선 확인한다. 사용되지 않는 경우 삭제 여부를 임의로 결정하지 말고 발견 사항으로 보고한다.
- 최초 신고, 100초 이내 재시도, 99초/100초/101초 경계, 반복 갱신, 동일 PC의 동시 신고 요청, 신고 실패/거절/예외, 사망 직전/직후·만료 시 사망·부활, 수동 허용/제한 상태 변경을 원본과 개선판에서 직접 비교한다.
- 로그아웃/재접속, 동일 ID 교체, 무인상점 전환/복귀, 기존 stop 경로, 서버 종료·재시작, 기존 타이머 admission 실패/취소 및 만료 지연. 기존 정책에 없던 계정 공유/일일 초기화/DB 저장을 추가하지 않는다.
- 시스템 시각 변경, monotonic time wraparound, deadline 재설정과 동시 조회, 멀티스레드 admission, stale callback 또는 구형 timer 참조 잔존 여부를 검증한다.
- 실제 신고 처리, 캡차, 신고 제한, 로그인/로그아웃, scheduler 회귀 테스트를 실행한다. 인게임 환경이 없으면 실제 production 기반 Java 테스트를 직접 실행하고 미검증 범위를 표시한다.
- 원본/개선 동일 JDK21 환경에서 A/B 최소 5회. 신고 발생 시 객체 할당 수, CServerTimer 등록·취소 수, allocation/op, CPU/op, 동시 신고 처리량/p99 및 retained heap 비교. 신고 빈도가 낮으면 서버 전체 절감량은 작을 수 있으므로 실측과 구조적 제거를 구분한다.
- 실제 변경 파일, 적용 commit, 실행한 테스트 명령/결과, A/B 수치 및 미검증 항목을 제출한다. 검증 계획만 작성하고 통과했다고 보고하지 않는다.

이번 커밋은 보고서 등록만 완료한다. 실제 소스 수정, 전체 타입 컴파일, 인게임 신고 검증 및 성능 실측은 아직 실시하지 않았다.

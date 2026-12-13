# 매니저 창 메모리와 60초 서버 진단 검증

2026-12-13 KST · RKern · [소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/0d9b716a8f73d91b856d0da0ca8626320b833ad6.zip) · [88b8c45에서 바뀐 25개 파일](https://github.com/choeyeonggeol16-sketch/1234/compare/88b8c45a7516e43e7ece12d825ba63717b646fe1...0d9b716a8f73d91b856d0da0ca8626320b833ad6) · [파일별 SHA-256](logs/production.sha256)

**닫은 매니저 창이 수거되지 않는 현상을 재현하고 수정했다.** 창 크기를 바꿀 때는 그리기 방식에 따라 차이가 컸다. 소프트웨어 렌더링에서 화면 처리 스레드의 누적 할당량이 90.7% 줄었고 기본 Xvfb 설정에서는 거의 같았다. 운영 서버와 Windows 그래픽 환경에서의 효과는 미확인이다.

## 창 메모리 측정

| 80번 크기 변경 | 기존 `88b8c45` | 수정 `0d9b716` | 해석 |
|---|---:|---:|---|
| 소프트웨어 렌더링 누적 할당 | 249,633,032 B | 23,309,440 B | 90.7% 감소 |
| 기본 Xvfb 누적 할당 | 29,961,776 B | 30,032,400 B | 0.24% 증가 |
| 소프트웨어 렌더링에서 GC 후 힙 변화 | −1,211,104 B | −357,640 B | 양쪽 모두 예열 직후 이하 |
| 기본 Xvfb에서 GC 후 힙 변화 | −291,112 B | −242,896 B | 양쪽 모두 예열 직후 이하 |
| 종료 후 창 약한 참조가 해제된 경우 | 0/2 | 2/2 | 두 설정에서 모두 회수 확인 |

[측정 로그](logs/resize.txt) · [매니저 메모리 테스트](tests/ManagerMemoryCheck.java) · [진단창 수명 테스트](tests/ManagerProfileCheck.java)

- **크기 변경** — 실제 Swing 창에 로그 탭 10개를 각 280행씩 채웠다. 660×500부터 1240×940까지 크기를 바꾸며 8회 예열 후 80회 측정했다. Swing 이벤트 처리 스레드(EDT)의 할당량은 임시 객체까지 더한 값이다. 수거 후에도 그만큼의 힙이 남는다는 의미는 없다. 80회 결과만으로 장시간 사용 중인 모든 누수를 배제할 수 없다.
- **수정** — [chocco.ConfigureResize](../../src/l1j/server/swing/chocco.java)는 매니저와 관련 창의 컴포넌트에서 이중 버퍼를 끈다. 크기가 바뀔 때마다 대형 버퍼가 다시 만들어지는 비용을 줄였다. JVM 전역 그리기 설정은 유지했다. 소프트웨어 비교만 `-Dsun.java2d.xrender=false -Dsun.java2d.pmoffscreen=false`를 두 버전에 똑같이 적용했다. 실제 그래픽 드라이버에 따라 깜빡임과 할당량이 달라질 수 있다.
- **종료** — 닫힌 창으로 이어지던 정적 UI 필드, 메뉴 및 스크롤 연결과 [대기 로그](../../src/l1j/server/swing/ManagerLogBuffer.java)를 정리하고 감시 작업과 타이머를 종료한다. 이전 창을 늦게 닫아도 새 창의 참조와 로그가 유지되는지 검사했다. Xvfb의 마지막 포커스 영향을 분리하려고 리사이즈 시험에서는 양쪽 모두 포커스를 비활성화했다. 별도 시험에서는 일반 포커스 설정으로 매니저와 진단창을 열고 닫았다. 회수 확인용 강제 GC는 테스트 JVM에서만 호출했다.

## 진단 사용법과 이름

**성능 분석 → 60초 정밀 진단**을 누르면 한 번 측정한다. 수동으로 멈출 때는 **측정 종료**, 표시 갱신은 **다시 읽기**, 이전 표본 삭제는 종료 후 **초기화**를 쓴다. 시작 전과 종료 후의 메모리와 등록 수 변화를 비교하려면 종료 결과가 나타날 때까지 창을 열어 둔다. **보고서 저장**은 서버 실행 폴더의 `log/diagnostics/manual.txt`를 덮어쓴다.

OFF의 상태창과 보고서 이름을 참고해 Java 매니저에 맞췄다. 기존 진입점은 [chocco.DisplayCommon](../../src/l1j/server/swing/chocco.java), 새 진단창은 [CL2StatusWnd.OnRefresh](../../src/l1j/server/swing/CL2StatusWnd.java)다.

| 탭 | 클래스와 함수 | 해석 |
|---|---|---|
| 성능 순위 | [CProfile.ReportProfile](../../src/l1j/server/diagnostics/CProfile.java) | NPC AI, 이동, 공격, 스킬, 수신, 송신, DB 연결 대기의 표본 누적 경과 시간 상위 10개. 중첩 호출 시간 포함. AI 예약 지연에는 스케줄러 주기도 포함된다. |
| 월드 분포 | [CWorldReport.ReportClassWorkRefCount](../../src/l1j/server/diagnostics/CWorldReport.java) · [CClassWork](../../src/l1j/server/server/model/CClassWork.java) | 12종의 등록·해제·현재 수와 맵별 분포. JVM에 남은 객체 수와는 다르다. 유저가 있는 맵의 몬스터는 맵 전체 기준이다. |
| 메모리 · GC | [CReport.ReportMemory](../../src/l1j/server/diagnostics/CReport.java) | 힙, 비힙, 버퍼, 스레드, 클래스, GC 누계. 수집기가 집계한 시간은 서버 정지 시간과 다를 수 있다. |
| 패킷 · 전송 대기 | [CNetworkReport.ReportPacketBufferUsage](../../src/l1j/server/diagnostics/CNetworkReport.java) | 송신 대기량과 버퍼 풀, opcode별 처리 표본. 일부만 읽은 경우 표시한다. |
| 쿼리 통계 | [CQueryStat.QsReport · ResetQsData](../../src/l1j/server/diagnostics/CQueryStat.java) | 새로 대여한 연결 중 일부에서 SQL 그룹별 시간과 20ms 이상 실행, 실패를 센다. SQL 앞부분에서 만든 숫자 ID는 충돌할 수 있다. |
| 장애 기록 | [CCrashReport.OnException](../../src/l1j/server/diagnostics/CCrashReport.java) | 기본 예외 처리기로 넘어온 예외를 비동기로 요약한다. 기존 예외 처리기도 호출한다. JVM 치명 오류와 프로세스 강제 종료는 수집 대상에서 빠진다. |

## 서버 비용을 제한한 방법

- 정밀 진단은 기본 꺼짐이다. 동시 측정은 1개, 최장 60초다. 창을 닫으면 해당 창이 시작한 측정을 취소한다. 별도 만료 타이머가 있고, 마지막 결과 1개를 다음 측정이나 초기화까지 둔다. 진단창은 보고서 작업자 1개로 조회와 저장을 처리한다. 1초 타이머는 남은 시간을 표시하고 종료 시 결과를 갱신한다.
- 평소에도 월드 등록·해제, 맵 진입·이탈과 I/O 카운터 비용은 남는다. 기존 상태 작업자에서 상세 요약을 최대 5초에 한 번 갱신한다. 월드 전체 객체를 주기적으로 순회하지 않는다. 같은 맵 안의 이동은 맵별 집계를 건너뛴다. 월드 등록 카운터 배열의 원소는 48 KiB이며 맵별로 정수 4개와 배열 등 관리 비용이 더 든다. 새 카운터는 게임 객체 참조를 저장하지 않는다.
- 진단 중 호출 횟수를 집계한다. 실행 시간은 스레드 그룹별 첫 호출과 이후 약 1/64, DB 연결 대기는 약 1/16을 측정한다. 항목당 초당 최대 2,048개 표본과 키 256칸을 사용한다. 남는 항목은 기타로 합친다. 성능 수집 배열 원소는 122,592 B다. 경쟁 중 읽은 수치는 근사치이며 순위는 표본의 영향을 받는다.
- 소켓 전송 대기량은 최대 2,048개 또는 약 1ms를 기준으로 읽는다. 32개 단위로 시간을 확인하므로 정확한 시간 상한은 아니다. 수동 소켓 목록은 최대 512행을 표시한다. 새 진단 기능은 원본 패킷과 SQL 문장, 인자를 보고서에 남기지 않는다.
- JDBC 표본 연결은 초당 64개 속도로 보충하고 일시적으로 최대 8개를 허용한다. 집계는 128개 그룹과 초과 그룹으로 제한한다. 진단을 종료하면 새 표본을 받지 않는다. 이미 대여한 JDBC 프록시는 반환 전까지 남을 수 있다. 별도 옵션 `l1j.jdbc.trace`는 시험에서 껐다. 진단 보고서 조회 자체는 DB에 질의하지 않는다.
- 장애 파일은 최소 60초 간격으로 기록을 시도하며, 분 단위 시각에 따라 `log/diagnostics/incident-0.txt`부터 `incident-3.txt` 중 하나를 덮어쓴다. 최근 네 건을 순서대로 보장하지 않는다. 기록 작업자가 바쁘면 건너뛸 수 있다. 보고서 본문은 30,000자에 제한 안내를 더한 크기까지다. JVM 스레드가 256개 이하면 최대 24개에서 상위 3프레임만 읽는다. 자동 파일에 예외 메시지를 저장하지 않는다.

## 기존 버전과 비교한 처리 비용

[교차 측정 원본](logs/paired.txt) · [측정 스크립트](paired.py) · [단독 측정](logs/measure.txt)

단위는 **아래 작업 한 묶음당 측정 스레드의 추가 CPU 시간(ns)** 이다. 별도 JVM에서 이전 버전과 수정 버전을 번갈아 실행했다. 조건당 10회 예열 후 24쌍에 대해 각 쌍의 차이에서 중앙값을 구했다. 모든 열의 기준은 기존 `88b8c45`다.

| 작업 한 묶음 | 진단 전 | 진단 중 | 종료 후 |
|---|---:|---:|---:|
| 월드 등록 → 맵 진입 → 이탈 → 해제 | +68.07 | 미측정 | 미측정 |
| 비활성 소켓 수신 거절 및 2프레임 송신 준비 | +1.97 | +64.27 | −8.88 |
| AI 예약 처리, 막힌 이동, 시험 스킬, 면역 대상 공격 | −73.38 | +113.72 | −4.63 |
| H2 연결 대여, 준비, 실행, 반환 | +500.25 | +994.80 | +1,248.44 |

**부하가 0이라고 볼 수 없다.** 짧은 모의 작업이라 월드 한 묶음은 평소 27.2%, 패킷과 게임 처리 묶음은 진단 중 각각 86.5%, 18.8% 추가 CPU 시간이 관측됐다. 퍼센트는 쌍별 비율의 중앙값으로 계산했다. 실제 소켓 전송, 암호화, 운영 DB 지연, 다른 스레드의 비용은 포함되지 않는다. 운영 서버의 처리량 감소율로 환산할 수 없다. 음수는 개선으로 단정하지 않는다. 특히 H2는 반복 간 편차가 커서 종료 후에도 양의 차이가 관측됐다.

월드·패킷·게임 작업에서 측정 구간의 스레드 할당량은 양쪽 모두 0 B였다. H2는 1,024회당 중앙값이 기존 1,341,456 B에서 진단 중 1,342,096 B로 늘었다. 표본 프록시는 진단 중 24,576회 대여에서 47회, 종료 후 0회였다. 별도 32개 후보 필터 시험에서는 65,536회씩 12번 교차 실행했다. 스레드 할당량은 3개 조건 36구간 모두 0 B였고, 계측 코드가 없는 경우 대비 비활성 −35.25 ns, 활성 +20.05 ns였다. 창 생성, 보고서, 세션 시작 시의 메모리는 별도다.

실제 적용 시에는 동일한 접속 수와 맵 분포에서 진단 전·중·후의 AI 지연, 전송 대기량, DB 대기와 GC를 함께 확인하는 편이 좋다. 지속적으로 측정을 반복하는 운용은 검증하지 않았다.

## 검증 결과

| 확인 항목 | 결과와 로그 |
|---|---|
| 컴파일 | [Java 소스 1,687 → 1,695개](logs/build.txt), [양쪽 모두 기존 경고 6개](logs/compiler.txt). [테스트 10개 컴파일](logs/testcompile.txt). 최종 빌드의 2,732개 클래스가 [회귀 빌드](logs/classes.txt) 및 [별도 전체 빌드](logs/clean.txt)와 바이트 단위로 일치했다. |
| 창 동작 | [6개 탭, AI 호출 10,000회 집계, 저장, 60초 자동 종료, 수동 종료, 초기화, 창 닫기와 탭 변경 120회 통과](logs/ui.txt). 종료 화면은 시작 후 60,331ms에 확인했다. |
| 동시성 및 상한 | [8개 쓰기 스레드로 100만 회 호출, 초당 표본 2,048개 제한, 32차례 재시작 통과](logs/functional.txt). 월드 6개 쓰기 스레드의 등록·해제 3만 회, 17개 맵 153개 스택, SQL 1만 형태와 초과 그룹, 연결 시간 초과·롤백·종료, 패킷 처리 및 부분 집계도 통과했다. |
| 공개 인터페이스 | [기존 공개 타입 1,642개와 멤버 20,113개의 이름·타입 유지](logs/api.txt). 공개 타입 6개와 멤버 53개 추가. `chocco`의 정적 UI 필드 15개는 스레드 간 변경을 볼 수 있게 `volatile`을 붙였다. |
| 기존 동작 | [이전 검증 묶음의 JVM 실행 64회](logs/regression.txt), [동일 실행 안의 결과 대조 12개와 과거 고정 해시 14개](logs/audit.txt) 통과. 물약 36개, 명령 호출 112회, 타일 검증 3,665회도 통과했다. |
| 랭킹 패킷 | [기준 소스와 수정 소스에서 75프레임 비교](logs/ranking.txt). 두 버전에서 같은 날짜로 실행한 결과가 일치했다. |

초기 회귀 검사에서는 64회 동작 검사 후 기존 선언 비교기가 `volatile` 변경을 차이로 잡았다. [허용한 선언 15개](compatibility.py)를 정확히 대조하도록 임시 검사 사본을 수정했다. [직전 버전 전용 공개 API 검사](api.py)는 그 밖의 선언 손실이 없는지도 확인한다. 게임 동작 시험의 판정 기준은 유지했다. 최종 회귀 로그는 수정된 검사기로 처음부터 실행한 결과다.

이전 보고서의 랭킹 로그 해시는 `67e54f59…`, 이번 실행은 `26eb31cf…`였다. 시험이 서울·GMT·GMT−12의 날짜를 쓰며 한국 시각 21시에 GMT−12 날짜가 바뀐다. 이번 실행에서 시험 코드의 GMT−12만 GMT−13으로 옮겨 직전 날짜를 재현하자 양쪽 버전에서 이전 해시가 나왔다. [감사 스크립트](audit.py)는 랭킹 로그를 같은 실행의 두 빌드에서 직접 비교한다. 다른 고정 해시는 그대로 검사한다.

## 재현

Linux, Amazon Corretto 21.0.13.1, Python 3.12, Git, tar, Xvfb, xauth, 한글 글꼴을 사용했다. `JAVA_HOME`을 JDK 21 경로로 설정한다. 테스트 데이터와 과거 검증 코드를 읽으므로 전체 Git 이력이 필요하다. [의존성 목록](sha256.txt)의 공개 JAR만 Maven Central에서 받아 해시를 검사한다. 테스트 전용 맵과 로컬 ID, 메모리 H2를 이용하며 실제 서버를 기동하지 않는다. 운영 DB는 사용하지 않았다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/off-diagnostics-checks-20261213
test "$(git rev-parse HEAD:src)" = ca412b632fb318bb470cb3ee678b16fc13d43cc3
qa=reports/diagnostics
sha256sum -c "$qa/logs/production.sha256"
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -B "$qa/api.py" "$results"
xvfb-run -a python3 -Bu "$qa/compare.py" "$results" all
timeout 300 xvfb-run -a python3 -Bu "$qa/paired.py" "$results"
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -Bu "$qa/classes.py" "$results" "$regression"
python3 -Bu "$qa/audit.py" "$regression" regression-run.txt
xvfb-run -a python3 -Bu "$qa/ranking.py" "$results" "$regression"
```

날짜 경계, 글꼴, JDK, 디스플레이 설정, JIT와 실행 중인 다른 프로세스에 따라 수치가 달라질 수 있다. 동일한 환경에서 양쪽 결과를 함께 비교한다.

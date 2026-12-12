# 재현 방법

Linux, JDK 21, Python 3.10 이상, Xvfb를 사용한다. JDK는 `JAVA_HOME` 또는 PATH에서 찾는다. `xvfb-run`을 쓰려면 xauth도 필요하다. 각 실행은 별도 임시 폴더를 만들고 마지막에 경로를 출력한다.

보고서 브랜치를 복제한 저장소 루트에서 실행한다. 의존성 10개를 Maven Central에서 받아 SHA-256을 확인한다. 해당 파일을 미리 `reports/memory/lib`에 준비해도 된다. 테스트가 실행될 때는 별도의 외부 서비스가 필요 없다.

```bash
git worktree add --detach ../memory-before 551aa7146512618434c1af622427995cfa411315
python3 reports/memory/fetch.py
python3 reports/memory/inventory_scan.py /tmp/rkern-inventory.json
xvfb-run -a python3 reports/memory/run.py before ../memory-before
xvfb-run -a python3 reports/memory/run.py after .
```

- `before`는 기존 동작을 기록한다. 기존 문제가 재현된 경우도 스크립트가 성공으로 끝날 수 있다. 실제 수치는 로그에서 비교한다.
- `after`는 수정본을 검사한다. 새 체크포인트 메서드를 사용하는 RaceConcurrent만 수정본 전용이다. 각 JVM은 최대 힙 768 MiB를 사용하며 빌드에는 2 GiB를 지정했다. 동시에 실행하는 테스트 수는 환경 변수 JOBS로 지정할 수 있다.
- 이전 버전부터 수정되어 있던 창고, GM 지급, 필드 드롭 등의 테스트는 양쪽 모두 동일한 정상 기준으로 실행한다. 파일 안의 after 인수는 해당 회귀 시험의 기대 동작을 뜻한다.
- `production.log`는 전체 빌드 결과다. 테스트 빌드는 빈 sourcepath를 사용해 다른 버전의 소스를 암묵적으로 컴파일하지 않는다. 실행 시 테스트용 지형과 ID 초기화만 원본 클래스보다 앞에 놓는다. 실행마다 새 JVM, 작업 디렉터리, 메모리 DB를 쓴다.
- TimerTest의 정리 예외, RaceQuit의 외형 전송 예외, WarehouseTest의 1,001번째 행 오류는 의도한 조건이다. 예외 이후의 잔여 개수와 롤백, 프로세스 반환값까지 확인한다. GC 요청이 비활성화된 JVM에서는 약한 참조 결과가 달라질 수 있다.
- `inventory_scan.py`는 UTF-8 Java 소스에서 8개 종류의 문자열 패턴을 찾는다. 주석과 import도 매칭될 수 있다. 조회 대상 선별에 쓰며 누수 건수를 계산하지 않는다.

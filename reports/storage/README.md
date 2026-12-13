# RKern 저장 대기열, 계정·창고 메모리와 이벤트 명단 검증

[소스 18e7ac8 다운로드](https://github.com/choeyeonggeol16-sketch/1234/archive/18e7ac85576d332aca8688d7612681ae6436fa29.zip) · [직전 버전 12689dc와 비교](https://github.com/choeyeonggeol16-sketch/1234/compare/12689dcccdb3017f9e6d2b847984a983ab8392c3...18e7ac85576d332aca8688d7612681ae6436fa29) · [수정 전 기록](logs/before.txt) · [수정 후 기록](logs/after.txt)

## 로그아웃과 입장 처리 뒤 남던 참조

DB 작업의 성공 여부를 확정할 수 없을 때 로그아웃 처리가 무기한 대기할 수 있는 두 경로를 수정했다. 유령의 집에서는 늦게 도착한 참가 요청이 떠난 캐릭터를 다시 등록하는 문제를 막았다. 하딘 던전에서도 입장에 사용한 파티원 사본이 불필요하게 남는 시간을 줄였다. 운영 서버에서의 발생 빈도나 전체 힙 증가량은 측정하지 않았다.

| 재현한 순서 | 12689dc | 18e7ac8 |
|---|---|---|
| A의 DB 작업 결과가 불명확한 상태에서 B 단독 작업 뒤에 A·B, C·B 공유 작업이 차례로 대기 | C의 로그아웃 재개 0회, 대기자 남음 | 재개 1회, 대기자 해제 |
| C의 아이템 저장이 끝나면서 그 뒤의 C·A 공유 작업이 막힘 | C의 로그아웃 재개 0회, 대기자 남음 | 재개 1회, 대기자 해제 |
| 유령의 집에서 로그아웃 직후 이전 참가 요청이 도착한 뒤 같은 ID로 재접속 | 이전 객체 1개가 남아 1인인데도 준비 상태로 전환 | 이전 객체 0개, 1인 상태 유지 |
| 하딘 입장에 파티원 3명의 정보를 복사 | 입장 콜백이 끝나도 사본에 3명 참조 | 사본에 남은 참조 0개, 원래 파티 명단 유지 |

[CacheD.java](../../src/l1j/server/server/storage/CacheD.java)에서 공유 작업이 앞선 작업에 막혔는지 확인할 때 각 대기열의 직전 작업을 따라가도록 바꿨다. 맨 앞의 작업만 보면 중간의 A·B 연결을 놓친다. 일반 저장이 끝나는 시점에도 격리된 소유자와 로그아웃 대기자가 있으면 관련 소유자를 다시 확인한다. 콜백은 잠금을 푼 뒤 실행한다. **로그아웃은 재개하되 결과가 불확실한 DB 작업과 이에 의존하는 새 저장은 계속 차단한다.**

[소유자 검사](tests/OwnerDbCheck.java)는 기본 소유자와 추가 소유자, 앞선 단독 작업 유무, 공유 순서를 조합한 8가지와 실제 저장 작업 스레드의 완료 경로 1가지를 다룬다. C·B가 A·B보다 먼저 오면 C·B의 정상 완료를 기다렸고, 관계없는 D의 작업은 접수됐다. 독립된 대기열에 결과 불명 상태를 직접 주입했고 아이템은 저장 필드를 비워 SQL 실행 전에 반환시켰다.

[추가 검증](tests/extra/ChainDbCheck.java)에서는 소유자 16명과 작업 64개를 조합해 대기열을 512개 만들었다. 첫 번째 소유자의 결과를 불명확한 상태로 두고, 작업이 등록된 순서대로 연결을 따라가며 각 소유자의 맨 앞 작업이 막혀야 하는지 독립적으로 계산했다. [총 8,192건의 판정](logs/chain.txt)에서 차단을 놓친 횟수는 447 → 0건, 정상 작업을 잘못 차단한 횟수는 양쪽 모두 0건이었다. 2,044건으로 길게 연결한 별도 예시에서도 놓친 1건이 사라졌다. 이 수치는 모의 대기열에서의 판정 횟수다.

[CHauntedHouse.java](../../src/l1j/server/server/model/CHauntedHouse.java)는 명단 변경과 조회를 같은 잠금으로 보호하고 로그아웃을 시작한 객체의 재등록을 거절한다. 패킷은 잠금 밖에서 전송한다. [이벤트 검사](tests/SocialDbCheck.java)에서 실제 로그아웃 시작 처리와 명단 정리를 호출했다. 중복 참가 방지, 정상 2인 준비, 명단 순서, 이전 객체를 늦게 제거해도 재접속자가 남는 동작을 확인했다.

[Hadin.java](../../src/l1j/server/server/model/world/instance/dungeon/hadin/Hadin.java)의 최초 파티원 배열은 입장할 때만 쓰인다. 이전에는 진행 명단에서 제외된 유저도 이 배열에 남아 던전이 유지되는 동안 참조될 수 있었다. 입장 처리 직후와 조기 종료 시 배열을 비운다. [하딘 검사](tests/HadinDbCheck.java)에서는 정상 입장 선별, 스레드 중단, 도중 예외, 시작 전 정리 2회를 검사했다. 실제 전송을 차단한 상태에서 정상 선별 시 3명 중 로그아웃을 모사한 1명은 제외하고 2명의 순서를 유지했다.

## 저장 요청이 몰릴 때

- [한도 검사](tests/CapacityDbCheck.java)에서 처리 중인 3건과 같은 소유자에게 걸린 2,041건을 유지했다. 다른 소유자 4명의 요청까지 총 2,048건이 되자 일반 요청은 거절됐다. 유효한 세션의 최종 로그아웃은 1건만 추가로 접수됐다. 먼저 받은 2,041건이 순서대로 끝난 뒤 로그아웃이 실행됐고, 거절된 요청은 실행되지 않았다. 처리 후 미완료 작업, 활성 계정, 캐릭터, 아이템 소유자 수는 모두 0이었다. 전후 결과가 같아 한도와 예약 정책을 유지했다.
- [주기 저장 검사](tests/SaveDbCheck.java)에서 별도의 저장 준비 큐를 8,192건으로 채웠다. 거절 후 재예약, 캐릭터 저장 실패와 인벤토리 저장 지연 후 재시도, 종료 시 이미 받은 작업의 완료와 신규 접수 차단을 확인했다.
- [직전 검증의 1회 실패](https://github.com/choeyeonggeol16-sketch/1234/blob/95955c0e267536521246ff980491af891082ce25/reports/npclife/logs/prototype-cache.txt)를 따라 [기존 3,000건 검사](logs/cache.txt)를 속도 제한 없이 버전별 3회씩 실행했다. 6회 모두 통과했다. 한도를 채우면 같은 거절이 발생하지만 직전 실행에서 포화가 발생한 구체적인 원인은 확정하지 못했다.

## 계정과 창고의 메모리 사용량

[CAccount.java](../../src/l1j/server/server/storage/cached/CAccount.java)는 캐릭터 저장 정보 2개까지 계정 객체에 직접 보관한다. 세 번째가 들어오면 맵으로 전환하고 하나만 남으면 맵을 놓는다. 아래 수치는 계정 객체와 자체 인덱스의 크기다. 문자열과 캐릭터 저장 객체 자체는 제외했다.

| 계정에 연결된 저장 정보 | 수정 전 | 수정 후 |
|---|---:|---:|
| 없음 | 128 B | 144 B |
| 1개 | 256 B | 144 B |
| 2개 | 272 B | 144 B |
| 3개 | 272 B | 288 B |
| 16개에서 1개로 감소 | 368 B | 144 B |

[계정 검사](tests/AccountDbCheck.java)에서 무작위 등록·조회·해제 30,000회와 다른 계정, 같은 ID의 다른 객체, 오래된 삭제 요청을 확인했다. 기존 객체 1개를 등록·해제하는 10,000회 동안 측정된 임시 할당은 1,280,000 B에서 0 B로, 2개를 겹쳐 등록하면 2,080,000 B에서 0 B로 줄었다. 로그인 과정 전체의 할당량은 별도다.

[Warehouse.java](../../src/l1j/server/server/model/inventory/warehouse/Warehouse.java)는 창고를 불러올 때 정수 ID를 객체로 감싸는 대신 정수 집합으로 중복을 검사한다. [검사 코드](tests/ItemDbCheck.java)는 정상 입력의 끝에 중단용 항목을 넣어 SQL 진입 전에 멈춘다. 잘못된 행과 중복 ID는 거절되고 기존 창고와 월드의 객체는 유지됐다.

| ID 검사 1회당 임시 할당 | 수정 전 | 수정 후 |
|---|---:|---:|
| 1개 | 224 B | 120 B |
| 64개 | 4,192 B | 616 B |
| 512개 | 32,912 B | 4,200 B |
| 512개 뒤에 중복 1개 | 33,760 B | 5,032 B |

[CWareHouse.java](../../src/l1j/server/server/storage/cached/CWareHouse.java)에서는 저장 대기 ID와 소유자 변경 이력의 최초 정수 배열이 각각 33칸에서 3칸, 5칸으로 줄었다. 실제 소지품 인덱스는 33칸을 유지했다. 미확정 소유자 0을 포함한 256개 소유자 이력과 4,096개 항목을 끝까지 해제하는 동작을 확인했다.

**비용이 늘어나는 경우**도 있다. 빈 계정과 맵을 사용하는 계정은 기존보다 16 B 크다. 대기 항목을 한 번에 많이 넣으면 작은 배열을 키우는 비용이 든다. 대기 등록부터 해제까지 한 차례의 할당은 1개일 때 200 → 80 B, 2개일 때 200 → 120 B지만 10개일 때 200 → 264 B, 4,096개일 때 98,504 → 98,808 B였다. 운영 중 계정과 대기 건수 분포에 따라 전체 효과가 달라진다.

[측정 코드](tests/extra/FootprintDbCheck.java)와 [측정 기록](logs/footprint.txt)을 첨부했다. 객체 크기는 Java Instrumentation, 임시 할당은 현재 스레드의 할당 바이트 카운터를 사용했다. 계정 등록과 대기열은 예열 3회 후 5회 중앙값, 창고 ID 검사는 예열 1회 후 3회 최솟값이다. JVM 구성에 따라 달라지는 수치이며, 임시 할당 감소를 영구적인 누수 해소량으로 환산할 수 없다.

## 그 밖의 검토 결과

- [레이드](../../src/l1j/server/server/model/world/instance/raid/RaidObject.java)에서 참가 명단과 개설자 필드는 따로 관리한다. 참가자가 나가도 개설자 참조는 종료 정리까지 남을 수 있다. 포털 위치를 정하고 오류를 알릴 때 이 객체를 쓰므로 이번에는 변경하지 않았다.
- [오림 해상 던전](../../src/l1j/server/server/model/world/instance/dungeon/orim/OrimController.java)은 시작 10초 뒤 명단 크기로 몬스터 수를 정한다. 그 사이 이탈한 사람이 포함될 가능성이 있다. 종료 시 명단을 정리하며, 이탈 시점에 따라 난이도를 바꿀지에 대해서는 기존 규칙을 유지했다. 두 항목은 코드 검토 결과이며 실제 장애로 재현하지 않았다.

## 검증 결과와 한계

- [빌드](logs/build.txt)에서 전후 각각 Java 파일 1,686개를 컴파일했다. [컴파일 경고](logs/compiler.txt)는 각각 6개였다. [공개 API](logs/api.txt)는 타입 1,642개와 멤버 20,112개가 모두 동일했다. 직접 비교에 사용한 최종 클래스 파일 2,712개는 [별도 전체 빌드와 바이트 단위로 일치](logs/classes.txt)했다.
- [직접 비교 64종](logs/comparison.txt)은 이번 7종과 앞선 57종을 각각 전후 버전에서 돌린 결과다. 성공을 나타내는 PASS 행을 대조했고, 알려진 문제를 재현하는 테스트는 버전에 따라 서로 다른 기대값을 검증한다. 달라진 횟수와 메모리 수치는 OBSERVATION 행에 남겼다.
- [반복 검사](logs/repeat.txt)는 대기열 포화, 공유 작업, 유령의 집, 하딘의 4종을 버전당 두 차례씩 16개 JVM에서 추가 실행해 원래 출력과 대조했다.
- [기존 회귀 검사](logs/regression.txt)는 JVM 실행 64회, 물약 36건, 명령 호출 112회, 타일 검사 3,665건을 포함한다. [독립 대조](logs/audit.txt)에서 앞서 게시한 버전과 실행 항목과 결과가 일치했다. 고정한 14개 원본 결과의 SHA-256도 직접 계산해 비교했다.
- 중간 버전의 64회 검사와 14개 해시 대조가 끝난 뒤 바깥 실행 명령이 한 번 1을 반환했다. 검사와 가상 화면 실행기를 구분해 재실행한 결과는 둘 다 0이었다. 실행 환경에서 `set -e`와 명시적 `exit 0`만 조합해도 바깥 종료 코드 1이 재현됐다. 하딘을 포함한 최종 버전의 첫 전체 회귀 빌드는 동시 작업 중 javac의 300초 제한에 걸렸다. 동시 작업을 줄여 같은 제한으로 재실행했다. [최종 검사](logs/regression.txt)와 가상 화면 실행기는 각각 0으로 끝났지만 바깥 명령에는 다시 1이 표시됐다. 검사 종료 코드, 원본 해시, 클래스 파일을 별도 명령으로 다시 확인했고 이 검증은 0으로 끝났다.
- 운영 DB, 실제 클라이언트, 완전한 로그아웃과 입장료 처리, 실서버 장애 및 장시간 동시 접속 부하는 시험하지 않았다. 이 결과로 운영 데이터의 손실 여부나 전체 서버의 누수 유무를 단정할 수 없다.

## 재현 절차

Linux, Corretto 21.0.13.1, Python 3.10 이상, Git, tar, Xvfb, xauth를 사용했다. JDK 21 경로를 `JAVA_HOME`에 지정한다. 이전 커밋의 테스트를 불러오므로 Git 이력을 포함해 복제한다. [의존성 10개](sha256.txt)는 Maven Central에서 받아 SHA-256을 확인한다. 격리된 환경에서 맵과 ID 발급기를 대체한다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/storage-checks-20261213
test "$(git rev-parse HEAD:src)" = 006db2fc8f31f063add3c1473135321bb1ca2fb5
qa=reports/storage
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
python3 -Bu "$qa/compare.py" "$results"
python3 -Bu "$qa/chain.py" "$results"
python3 -Bu "$qa/repeat.py" "$results"
python3 -Bu "$qa/footprint.py" "$results"
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -Bu "$qa/classes.py" "$results" "$regression"
python3 -Bu "$qa/audit.py" "$regression" regression-run.txt
python3 -Bu "$qa/cache.py" "$results" "$regression"
```

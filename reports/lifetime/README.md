# RKern 펫·소환수 아이템 보존과 월드 객체 정리

[이전 소스 b3b708d](https://github.com/choeyeonggeol16-sketch/1234/tree/b3b708d531166be3716dac5f9975908ebd999365)에서 [수정 소스 8732040](https://github.com/choeyeonggeol16-sketch/1234/tree/87320409fb614f2d02d0d360ce75eacc407ac8ba)까지 [변경된 Java 파일 8개](https://github.com/choeyeonggeol16-sketch/1234/compare/b3b708d531166be3716dac5f9975908ebd999365...87320409fb614f2d02d0d360ce75eacc407ac8ba)를 검사했다. 이 보고서 브랜치의 `src` 트리는 수정 소스와 같은 `8bea29290a0013c408b185c932de08e315976976`이다.

**핵심 결과**는 아이템 이전 거절 뒤의 유실 방지와 로그아웃·경기 종료 시 남는 객체 정리다. 정상적으로 넘긴 묶음은 재시도에서 제외했다. 펫은 월드 타이머가 동작할 때 자동으로 재시도한다. 소환수는 다음 자연 복귀 요청을 기다린다.

**운영 반영 전에 확인할 사항**은 가방이 가득 찬 펫의 반납 위치다. 기존 일반 삭제 경로에서 사라지던 아이템을 훈련 종료 때와 같이 펫 발밑으로 보낸다. 다른 사용자가 주울 수 있는지는 서버의 기존 바닥 아이템 소유권 규칙에 따르며 실클라이언트로 확인하지 않았다. 이번 변경은 별도 브랜치에만 두었다.

## 재현한 문제

| 조건 | 이전 | 수정 후 | 검사 |
| --- | --- | --- | --- |
| 로그아웃 정리 대상 동행 NPC 4명과 인형 4개 | 각각 2개가 월드에 남음 | 각각 0개 | [소유 목록](tests/OwnerRosterCheck.java) |
| 첫 동행 NPC의 재생성 중 예외 | 동행 NPC 4명과 인형 2개가 남음 | 각각 0개 | [소유 목록](tests/OwnerRosterCheck.java) |
| 소환수 4마리 일괄 삭제 | 2마리 남음 | 0마리 | [소유 목록](tests/OwnerRosterCheck.java) |
| 같은 ID로 새 객체 등록 후 이전 객체가 제거 요청 | 교체한 객체도 목록에서 빠짐 | 새 객체 유지 | [소유 목록](tests/OwnerRosterCheck.java) |
| 펫 이펙트 ID 한 개에 4개를 동시 등록한 뒤 전체 삭제, 10회 | 월드에 30개 남음 | 0개 | [이펙트](tests/PetTriggerCheck.java) |
| 투견 경기 2회 정리 후 명단·탈락 팀·사망 콜백 | 12개·1개·12개 | 모두 0개 | [경기](tests/DogRetirementCheck.java) |
| 장비 교체 잠금 중 소환수의 자연 복귀 | 아이템이 사라지고 성공 알림을 시도함 | 소환수와 아이템 유지, 성공 알림 0건 | [복귀](tests/SummonCheck.java) |
| 펫 삭제 중 두 묶음의 첫 전달을 주인이 거절 | 1개만 전달 | 재시도 후 2개 전달 | [삭제](tests/PetRetirementCheck.java) |
| 가방이 가득 찼고 바닥도 첫 전달을 거절 | 0개 전달 | 재시도 후 바닥에 2개 전달 | [삭제](tests/PetRetirementCheck.java) |
| 오프라인 저장 요청 3건 중 두 번째를 한 번 거절 | 2건 수락, 1건 누락 | 재시도 후 3건 수락, 중복 0건 | [오프라인](tests/offline/PetOfflineCheck.java) |

위 숫자는 각 시험에서 남은 등록·참조 또는 처리된 묶음을 센 값이다. 서로 다른 문제를 합쳐 메모리 누수 개수로 계산하지 않았다. 월드 등록은 실제 `CWorld`에서 조회했다. 경기 명단과 콜백은 경기 객체를 보유한 상태에서 확인했다. 프로세스의 장기 힙 증가율과 GC 후 생존량은 측정하지 않았다.

## 동작과 예외 처리

- **소유 목록**의 삭제는 빈자리에 마지막 원소를 옮긴다. 예전 반복자는 앞으로만 이동해 그 원소를 건너뛰었다. [CSmallIntMap](../../src/l1j/server/server/model/CSmallIntMap.java)은 반복을 시작한 시점의 배열을 공유하고 다음 쓰기에서 분리한다. 콜백은 목록의 잠금을 풀고 호출한다. 반복자가 살아 있는 동안 이전 원소에 대한 참조가 유지될 수 있고, 읽기 뒤 첫 변경에 배열 복사 비용이 들 수 있다.
- [User](../../src/l1j/server/server/model/Instance/User.java)는 개체별로 정리 실패를 처리한다. [CFollower](../../src/l1j/server/server/model/Instance/CFollower.java)는 재생성 실패 시에도 기존 객체를 정리한다. 재생성 자체가 실패하면 해당 NPC 생성은 보장되지 않는다. 인형 동작 처리도 같은 반복자에서 존재 여부와 삭제 상태를 확인한다.
- [CPet](../../src/l1j/server/server/model/Instance/CPet.java)은 같은 이펙트 ID가 교체되면 이전 이펙트를 월드에서 정리한다. 삭제가 시작된 뒤 도착한 이펙트와 새 줍기 요청은 받지 않는다. 일반 반납 시 인벤토리에 들어갈 수 없는 묶음은 펫 위치에 놓는다. 받을 수 있다고 판단한 뒤 실제 이전이 일시 거절되면 원본에 남긴다. 훈련 종료 때는 기존 바닥 전달 경로를 유지한다.
- **펫의 재시도**는 첫 250ms 뒤부터 두 배씩 최대 8초 간격으로 예약한다. 같은 펫에는 한 번에 하나만 예약하며 월드의 세대가 포함된 ID를 사용한다. 거절이 계속되면 펫과 남은 아이템도 계속 남는다. 타이머를 받을 수 없는 경우 경고를 남기고 다음 명시적 삭제 요청에서 다시 시도할 수 있다. 서버 종료나 프로세스 재시작까지 보존을 보장하지 않는다.
- **오프라인 반납**은 해당 아이템이 여전히 원본에 있는지 확인하고 저장 요청 수락 후에만 그 묶음을 분리한다. 큐가 거절하면 나머지를 보관한다. 저장 요청을 수락한 이후의 SQL 커밋과 장애 복구는 검증 범위 밖이다.
- [CSummon](../../src/l1j/server/server/model/Instance/CSummon.java)은 묶음마다 전달 위치를 새로 결정한다. 첫 묶음이 바닥으로 가도 다음 묶음이 가방에 들어갈 수 있으면 주인에게 준다. 자연 복귀 중 이전이 거절되면 소환수를 유지하고 **다음 복귀 요청**에서 남은 묶음만 처리한다. 사망·시간 만료 등 다른 삭제 경로에 이 보존 규칙을 확대하지 않았다.
- [DogFightGame](../../src/l1j/server/server/model/character/combat/arena/dogfight/game/DogFightGame.java)은 경기 종료 시 명단과 콜백을 해제한다. 개체 삭제 후 알림에 실패해도 다음 개체를 처리한다. 월드에서 아직 빠지지 않은 개체가 있으면 예외를 전달하고 명단을 보관해 다음 정리 호출에서 재시도할 수 있게 한다.

## 측정과 검증 범위

- [빌드](logs/build.txt)와 [공개 선언 비교](logs/api.txt)에서 Java 21로 양쪽 1,685개 파일을 각각 컴파일했다. 기존 공개 타입 1,642개와 공개 멤버 20,106개를 유지했다. `CPet.pickupTargetItem(CItem)`은 부모 `CNPC`의 기존 메서드를 같은 서명으로 재정의했다. 양쪽에 기존 사용 중단 경고가 [6건씩](logs/compiler.txt) 있다.
- [비교 시험](logs/comparison.txt)은 이전·수정 버전에서 33개씩 독립 JVM으로 실행한다. 기능별 공통 `PASS` 줄을 대조하고 의도한 차이는 버전별로 예상한 값과 비교한다. [이전 관찰값](logs/before.txt)과 [수정 후 관찰값](logs/after.txt)에 이번에 추가한 8개 시험 결과를 실었다. [오류 주입 기록](logs/injected.txt)에는 의도적으로 거절하거나 예외를 발생시킨 실행이 포함된다.
- [작은 목록 시험](tests/RosterMapCheck.java)은 초기 용량 6종에서 무작위 연산 12만 회를 `HashMap`과 비교했다. 반복 중 쓰기 30가지와 수정본의 쓰기 스레드 1개·읽기 스레드 3개를 각 2만 회 검사했다.
- **목표 전파**는 소환수 4마리에게 `User.setPetTarget`을 3만 번 호출한 뒤 현재 스레드의 할당량 차이를 측정했다. 준비 4회 뒤 5회 중앙값은 수정 전 960,000바이트, 수정 후 720,000바이트로 측정됐다. [별도 JVM 반복 측정](logs/alloc.txt)에서는 각 버전을 5회씩 번갈아 실행했다. 다섯 JVM에서 얻은 중앙값의 범위는 이전 960,000바이트, 수정 후 0~720,000바이트였다. 다섯 값의 중앙값은 각각 960,000바이트와 0바이트였다. 모든 수신자가 27만 번씩 호출됐다. 이 숫자는 JIT 최적화와 실행 환경에 따라 변하며 전체 서버 메모리 절감량을 뜻하지 않는다.
- **펫의 이펙트 관리 필드**가 직접 참조하는 객체의 얕은 크기는 비어 있을 때 수정 전 64바이트에서 수정 후 16바이트로 줄었다. 펫 본체의 얕은 크기는 1,168바이트에서 1,176바이트로 늘었다. JVM 계측 에이전트로 측정했으며 컬렉션 내부 배열과 하위 객체 전체 크기는 포함하지 않았다.
- [기존 회귀 검사](logs/regression.txt)는 이전에 고정한 기능 모음으로 JVM 64회를 실행하고 동작 기록 14개를 `c5e0713`과 비교한다. 물약·소형 구조·타일 추가 검사 3개는 저장된 `835c198` 결과를 사용한다. 이 회귀 검사의 비교 기준과 이번 변경 전후 측정의 기준은 다르다.
- 인형과 동행 NPC는 실제 월드에 등록했다. 세션 전체를 종료하는 대신 이전 버전은 `quitGame`의 해당 순회를 분리해 재현했고 수정본은 추출한 `releaseOwnedActors`를 직접 호출했다. 맵과 ID 발급은 격리했다. 장비 잠금은 실제 인벤토리와 별도 스레드로 재현했다. 펫 반납은 실제 월드와 타이머에 전달 응답 대역을 결합했다. 오프라인 검사는 캐릭터 조회와 저장 요청 수락을 [테스트 대역](tests/offline/fixture)으로 대체했다. 실제 클라이언트·운영 DB·장시간 다중 접속은 시험하지 않았다.

## 재현

Linux, JDK 21, Python 3.10 이상, Git, tar, Xvfb와 xauth를 사용한다. 실행 환경은 Corretto 21.0.13.1과 Python 3.12다. 이전 보고서 브랜치의 고정 커밋을 `git archive`로 읽으므로 전체 브랜치를 포함한 복제본이 필요하다. `JAVA_HOME`을 JDK 21 경로로 설정한다.

```bash
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/actor-lifetime-checks-20261213
test "$(git rev-parse HEAD:src)" = 8bea29290a0013c408b185c932de08e315976976
qa=reports/lifetime
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/compare.py" "$results"
python3 -Bu "$qa/alloc.py" "$results"
python3 -Bu "$qa/api.py" "$results"
JOBS=3 xvfb-run -a python3 -Bu "$qa/regression.py"
```

[fetch.py](fetch.py)는 Maven Central의 의존성 10개를 [SHA-256 목록](sha256.txt)과 대조한다. [build.py](build.py)는 임시 디렉터리에 원본과 수정본을 각각 컴파일한다. [compare.py](compare.py)는 각 버전의 시험을 별도 디렉터리에서 실행한다. [api.py](api.py)는 `javap -public` 결과를 대조하고 [regression.py](regression.py)는 고정된 과거 검사 모음을 호출한다. [alloc.py](alloc.py)는 각 JVM에서 목표 전파 호출 수와 현재 스레드 할당량을 다시 측정한다. 실제 운영 설정과 DB 접속 정보는 필요하지 않다.

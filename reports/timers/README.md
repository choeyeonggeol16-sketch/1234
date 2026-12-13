# RKern 펫·소환수의 타이머 예약 실패 복구

[이전 소스 b6b2a40](https://github.com/choeyeonggeol16-sketch/1234/tree/b6b2a40af368bbe96bd7dbebbb518af15ef97da4)에서 [수정 소스 512d953](https://github.com/choeyeonggeol16-sketch/1234/tree/512d9531489186e949ffeb94bf5e5a3331decb5e)까지 [Java 파일 4개](https://github.com/choeyeonggeol16-sketch/1234/compare/b6b2a40af368bbe96bd7dbebbb518af15ef97da4...512d9531489186e949ffeb94bf5e5a3331decb5e)를 수정했다. 검증 브랜치와 소스 브랜치의 `src`는 `43c69cef1c707beb2ef62827698799df53acc333`으로 같다.

**타이머를 잠시 받을 수 없었다가 정상화됐을 때, 남은 아이템을 한 번씩 반납하고 월드 등록을 해제했다.** 이전 버전에서는 NPC와 월드 타이머가 모두 거절되면 예약 용량이 돌아온 뒤에도 다음 처리가 시작되지 않았다. 아래 시험은 일시적인 예약 실패를 다룬다. 프로세스가 종료된 뒤의 복구는 별도 문제다.

## 전후 결과

| 시험 | 이전 | 수정 후 |
| --- | --- | --- |
| [소환수 사망](tests/DualTimerCheck.java) 때 NPC와 월드 예약을 2.3초간 거절 | 복구 뒤 12초 관찰 종료까지 한 묶음과 소환수가 남음 | 복구 뒤 319ms 시점에 한 번 전달하고 월드와 주인 목록에서 제거 확인 |
| [일반 펫 반납](tests/PetCapacityCheck.java) 때 두 번째 묶음 거절, 예약 용량 2.25초 소진, 삭제 요청 6회 추가 | 3개 중 1개 전달, 펫과 나머지 2개가 남음 | 3개 모두 순서대로 전달, 펫 제거와 목걸이 재소환 제한 해제 확인 |
| 위 시험에서 추가 요청 직후 재시도 상태 | 예약 0건, 재시도 단계 5 | 대기 1건, 재시도 단계 1 |
| [훈련 종료](tests/extra/PetTrainingCheck.java) 시 첫 전달 예외와 재예약 거절 | 예약 예외 발생, 한 묶음이 원본에 남음 | 예약 용량 복구 후 한 번 전달하고 정리 |
| [펫 사망](tests/extra/PetDeathClockCheck.java) 때 60초 정리 예약 거절 | 예외 발생, 복구 후 재등록 0건 | 원래 기한으로 1건 재등록. 부활 후 이전 콜백을 실행해도 펫 유지 |

월드 시계가 예약 한 자리를 사용하는 상태에서 나머지 65,535개를 실제로 점유했다. 소환수 시험에서는 NPC 타이머를 담당하는 한 샤드의 신규 접수도 일시적으로 막았다. 두 시험 모두 예약을 복구한 뒤 수동으로 삭제를 요청하거나 반환 콜백을 실행하지 않았다. 측정 시간은 해당 실행에서 관찰한 값이다.

[이전 실행값](logs/before.txt) · [수정 후 실행값](logs/after.txt) · [훈련 종료 전후](logs/training.txt) · [사망과 대기열 시험](logs/extra.txt) · [의도적으로 발생시킨 예외와 경고](logs/injected.txt)

## 동작과 한계

- [CWorldWork](../../src/l1j/server/server/model/world/CWorldWork.java)는 게임 객체의 월드 등록 세대가 포함된 ID와 원래 만료 시각을 보관한다. 콜백은 객체를 그 ID로 다시 찾는다. 현재 펫·소환수 호출부에서 객체 자체를 예약에 담지 않는다.
- [CGameTime](../../src/l1j/server/server/model/gametime/CGameTime.java)의 기존 월드 점검이 약 1초마다 대기열에서 최대 64건을 꺼낸다. 전체 월드 순회나 전용 스레드가 추가되지 않는다. 재등록 중인 건은 대기 자리를 유지하며 다시 거절되면 뒤로 보낸다. 실제 인벤토리 처리는 월드 작업 스레드가 맡는다.
- [CSummon](../../src/l1j/server/server/model/Instance/CSummon.java)은 기존 NPC 타이머를 우선 사용한다. 수명 만료 또는 사망 후 반납 타이머를 거절하면 월드 타이머로 넘기고, 그마저 거절되면 대기열에서 재등록을 기다린다.
- [CPet](../../src/l1j/server/server/model/Instance/CPet.java)은 일반 반납, 훈련 종료 중단 후 정리, 사망 60초 후 정리에 복구 경로를 적용한다. 사망 예약은 월드 등록 ID와 생명 주기를 모두 확인한다. [실제 시간 시험](tests/extra/PetDeadlineLiveCheck.java)에서 처음 10초 동안 예약을 막았을 때 사망 요청 후 **60.275초**에 월드 해제를 관찰했다.
- [대기열 검사](tests/extra/ActorTimerQueueCheck.java)에서는 등록 실패가 콜백과 반환값으로 동시에 전달되고 재등록이 네 번 더 실패해도 실제 실행은 한 번이었다. 이미 등록된 예약과 대기 중인 예약 모두 같은 번호의 새 객체에 실행되지 않았다. 대기 8,192건과 추가 요청 한 건, 만료된 등록 64건씩 정리, 종료 시 대기 100건 해제를 확인했다.
- **복구 한도는 대기 8,192건이다.** 한도를 넘는 새 요청은 경고를 남기고 거절된다. 한도 초과, 서버 종료, 월드 시계 정지, 장기간 용량 부족에서는 자동 완료를 보장하지 않는다. 대기열은 메모리에만 존재한다. 종료 시험은 예약 자원 해제를 검증했다.

## 검증 범위

- [빌드](logs/build.txt)에서 Corretto 21.0.13.1로 각 버전의 Java 소스 1,685개를 컴파일했다. 수정본은 마지막 변경 파일을 재컴파일해 반영하고, 최종 소스를 별도의 빈 폴더에 다시 빌드했다. [클래스 2,711개의 SHA-256](logs/classes.txt)이 전후 비교와 회귀 검사에서 사용한 수정본과 각각 일치했다. [기존 컴파일 경고](logs/compiler.txt)는 각 6건이다.
- [공개 선언 검사](logs/api.txt)에서 기존 공개 타입 1,642개와 공개 멤버 20,108개를 유지했다. `CWorldWork`에 `scheduleActorTimer`와 `retryActorTimers`를 추가했다.
- [전후 비교 40종](logs/comparison.txt)은 각 버전에서 별도 JVM으로 실행했다. 기존 38종에 이중 거절과 펫 반납 용량 소진을 추가했다. 의도된 차이는 버전별 예상값과 비교하고 공통 통과 기록도 대조했다. 추가로 사망과 훈련 종료 각각을 전후 비교하고, 수정본에서 대기열 경계와 실제 60초 기한을 별도로 시험했다.
- [이전 기능 회귀 검사](logs/regression.txt)는 JVM 64회와 기존 동작 기록 14개를 검사한다. 기능별 비교 기준은 `c5e0713`이다. 물약, 소형 구조, 타일 추가 검사 3개는 저장된 `835c198` 결과와 대조한다.
- 월드 등록과 타이머, 목걸이 사용 제한은 실제 코드를 사용했다. 맵과 ID 발급은 격리했고 일부 거래 응답은 대역을 사용했다. 사망 기한 시험에서는 DB 저장이 완료된 상태를 설정했으며 훈련 종료 시험은 정리 단계를 호출했다. 실제 운영 DB, 클라이언트, 프로세스 재시작, 장시간 다중 접속은 검증하지 않았다.

## 재현 방법

Linux에서 JDK 21, Python 3.10 이상, Git, tar, Xvfb와 xauth를 사용한다. `JAVA_HOME`을 JDK 21의 경로로 설정한다. 지난 검사를 고정 커밋에서 읽으므로 이전 브랜치 이력을 포함한 복제본이 필요하다.

```bash
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/actor-timers-checks-20261213
test "$(git rev-parse HEAD:src)" = 43c69cef1c707beb2ef62827698799df53acc333
qa=reports/timers
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
python3 -Bu "$qa/compare.py" "$results"
python3 -Bu "$qa/extra.py" "$results"
python3 -Bu "$qa/extra.py" "$results" --training
JOBS=3 xvfb-run -a python3 -Bu "$qa/regression.py"
```

[fetch.py](fetch.py)는 Maven Central의 의존성 10개를 [SHA-256](sha256.txt)으로 확인한다. [build.py](build.py)와 [compare.py](compare.py)는 버전별로 격리된 디렉터리에 결과를 쓴다. [extra.py](extra.py)는 전후 비교에서 빌드한 보조 클래스를 사용한다. [api.py](api.py)는 `javap -public` 출력을 대조한다. [regression.py](regression.py)는 고정된 이전 검사 모음을 불러온다.

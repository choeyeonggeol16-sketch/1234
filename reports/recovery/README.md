# RKern 소환수 교체·로그아웃·시간 만료 검사

[8732040](https://github.com/choeyeonggeol16-sketch/1234/tree/87320409fb614f2d02d0d360ce75eacc407ac8ba)에서 [b6b2a40](https://github.com/choeyeonggeol16-sketch/1234/tree/b6b2a40af368bbe96bd7dbebbb518af15ef97da4)까지 [Java 파일 5개](https://github.com/choeyeonggeol16-sketch/1234/compare/87320409fb614f2d02d0d360ce75eacc407ac8ba...b6b2a40af368bbe96bd7dbebbb518af15ef97da4)를 수정했다. 검증 브랜치와 소스 브랜치의 `src` 트리는 모두 `8c09c624c580a1eae1d5ea9ae05f8febaeb699e9`다.

## 운영 동작이 달라진 부분

**기존 소환수의 반납이 끝나지 않으면 정령 교체를 보류한다.** 이전에는 자연 복귀에서 남겨 둔 아이템을 정령 교체 과정에서 지우고 다음 소환 단계로 넘어갔다. 이제 살아 있는 소환수를 제거하기 전에 남은 묶음의 전달 여부를 확인하고, 실제로 남아 있는 소환수 수를 다시 센다. 다음 교체 요청에서는 아직 전달되지 않은 묶음만 처리한다. 공성 지역에 들어가서 강제 해제할 때도 같은 원칙을 적용한다.

**로그아웃이 시작될 때의 최초 반납 기회는 유지했다.** 소환수가 죽은 상태로 전달을 기다리면 이전 사용자와의 연결을 끊는다. 이후 사망 처리 재시도는 기존의 오프라인 처리 규칙에 따라 소환수 위치의 바닥 인벤토리를 사용한다. 실제 바닥 아이템의 소유권과 회수 가능 시간은 운영 서버의 설정에 따른다.

**이전 사용자의 지연된 정리와 메뉴 명령은 현재 소유자의 소환수를 변경하지 않는다.** 일반 펫은 오프라인 저장 요청이 거절돼도 목걸이의 재소환 제한과 캐릭터 ID를 유지한다. 로그아웃이 끝난 사용자의 객체 참조와 더는 쓰지 않는 이동 작업은 정리한다.

## 재현 결과

| 시험 조건 | 이전 | 수정 후 |
| --- | --- | --- |
| 두 번째 묶음의 반납이 거절된 상태에서 정령 교체 | 한 묶음 소실, 다음 소환 단계 진입 | 소실 0개, 다음 단계 보류. 거절 해제 후 남은 묶음만 전달 |
| 공성 지역 진입 시 반납 거절 | 한 묶음 소실 | 소실 0개, 다음 검사에서 한 번 전달 |
| 소유자가 바뀐 뒤 이전 사용자의 로그아웃 정리 | 새 소유자의 소환수 삭제 | 기존 소환수와 새 소유자 연결 유지 |
| 사망한 소환수가 로그아웃 후 반납 대기 | 이전 사용자 참조 1개, 목록에 1개 | 양쪽 참조 0개, 남은 아이템은 타이머로 한 번 이전 |
| NPC 타이머가 재시도를 거절하고 월드 타이머는 작동 | 관찰 종료 때 소환수와 한 묶음 잔류 | 월드 타이머로 한 묶음 전달, 소환수 제거 |
| 시간 만료 때 첫 묶음만 기존 스택과 병합 불가로 설정 | 두 묶음 모두 사용자 가방으로 시도 | 첫 묶음은 바닥, 두 번째는 가방 |
| 전달 성공 응답 뒤 원본에 묶음이 남는 상황 | 완료 전 성공 알림 호출 1회 | 완료 전 0회, 이전 확인 후 호출 1회 |
| 펫의 오프라인 저장 요청을 세 번 연속 거절 | 이전 사용자와 취소된 이동 작업 참조 유지 | 두 참조 해제, 수락 전까지 기존 목걸이 재소환 차단 |
| 삭제 후 메뉴 명령과 이전 세션의 명령 | 예외 발생, 새 소환수 상태 변경 | 예외 0건, 새 소환수 상태 유지 |

[이전 실행값](logs/before.txt) · [수정 후 실행값](logs/after.txt) · [메뉴 명령 전후 비교](logs/callbacks.txt)

## 메모리와 할당량

[CSmallIntMap](../../src/l1j/server/server/model/CSmallIntMap.java)에 `forEachValue`를 추가했다. 반복 시작 시점의 배열과 길이를 확보한 다음 잠금을 풀고 콜백을 실행한다. [User.setPetTarget](../../src/l1j/server/server/model/Instance/User.java)은 목표를 별도 인자로 넘겨 순회마다 반복자 객체를 만들지 않는다. 목록을 바꿀 때는 기존처럼 공유 중인 배열을 복사할 수 있다.

소환수 4마리를 대상으로 한 번에 30,000회씩 목표를 전달했다. 각 JVM에서 준비 4회 후 5회 측정했으며 소환수마다 270,000회 호출됐는지 확인했다. 각 버전당 JVM을 5개씩 번갈아 실행해 현재 스레드의 할당량 중앙값을 비교했다.

| JVM 조건 | 이전 중앙값과 범위 | 수정 후 중앙값과 범위 |
| --- | --- | --- |
| [기본 JIT](logs/alloc.txt) | 0 B (0~720,000 B) | 5회 모두 0 B |
| [탈출 분석 끔](logs/noea.txt) | 5회 모두 720,000 B | 5회 모두 0 B |

기본 JIT가 기존 반복자 할당을 없애는 실행도 있다. 탈출 분석을 끈 실험은 그 최적화가 적용되지 않을 때의 비용을 확인한다. 이 수치로 전체 서버 힙 사용량이나 처리량 개선율을 추산할 수 없다. [콜백 시험](tests/TargetSnapshotCheck.java)에서 목록 잠금 미보유, 중첩 호출, 콜백 도중 추가·삭제·교체, 다른 스레드의 목록 초기화, 예외 전파를 확인했다.

## 검증과 한계

- [빌드](logs/build.txt)와 [공개 선언](logs/api.txt) 검사는 Corretto 21.0.13.1로 실행했다. 양쪽 Java 파일은 각각 1,685개다. 공개 타입 1,642개와 기존 공개 멤버 20,107개를 유지했다. 새 공개 메서드는 `CSmallIntMap.forEachValue` 한 개다. [기존 컴파일 경고](logs/compiler.txt)는 버전별 6건이다.
- 최종 메뉴 명령 수정은 해당 클래스를 다시 컴파일한 후 수정본 기능 시험에 반영했다. 독립된 빈 디렉터리에서 최종 전체 소스를 다시 빌드해 비교·회귀 시험에 사용한 클래스 2,710개를 각각 SHA-256으로 [대조했다](logs/classes.txt). 차이는 0개였다.
- [전후 비교 37종](logs/comparison.txt)은 이전 33종과 이번 4종을 각각 독립 JVM에서 실행했다. 별도 [메뉴 명령 검사](tests/commands/SummonCallbackCheck.java)도 양쪽에서 실행했다. 의도적인 차이는 버전별로 예상한 값과 비교하고 공통 통과 기록은 일치 여부를 확인했다.
- [기존 기능 회귀 검사](logs/regression.txt)는 JVM 64회를 실행하며 동작 기록 14개를 고정 기준 `c5e0713`과 대조한다. 물약·소형 구조·타일 3개는 별도로 `835c198`의 실행 기록과 비교한다.
- [소환수 검사](tests/SummonRecoveryCheck.java)는 실제 월드와 NPC 타이머에서 소유자 정리 메서드, 시간 만료 콜백, 정령 교체 분기를 호출했다. 정령은 다음 템플릿 선택 직전에 진입 여부를 확인한다. 아이템 거래 응답과 공성 지역 여부는 제어했다. [예약 거절 검사](tests/SummonTimerCheck.java)는 한 NPC의 예약 접수만 막고 실제 월드 타이머를 동작시켰다.
- [재접속 검사](tests/relog/PetRelogCheck.java)는 월드에 사용자와 펫을 등록하고 실제 목걸이 사용 제한을 조회한다. 로그아웃 완료 상태와 캐릭터 조회·저장 요청 수락은 대역을 사용했다. 실제 로그인 패킷, 운영 DB 커밋, 장시간 동접 부하는 검증하지 않았다.
- NPC 타이머와 월드 타이머가 동시에 거절되면 경고를 남긴다. 이때 자동 완료를 보장하지 않는다. 서버 재시작이나 강제 종료를 넘는 아이템 보존도 이 시험의 범위 밖이다.

## 재현

Linux에서 JDK 21, Python 3.10 이상, Git, tar, Xvfb, xauth가 필요하다. `JAVA_HOME`을 JDK 21 경로로 설정한다. 고정된 이전 테스트를 Git 이력에서 가져오므로 전체 브랜치를 포함한 복제본을 사용한다.

```bash
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/actor-recovery-checks-20261213
test "$(git rev-parse HEAD:src)" = 8c09c624c580a1eae1d5ea9ae05f8febaeb699e9
qa=reports/recovery
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
python3 -Bu "$qa/compare.py" "$results"
python3 -Bu "$qa/callbacks.py" "$results"
python3 -Bu "$qa/alloc.py" "$results"
python3 -Bu "$qa/alloc.py" "$results" --no-ea
JOBS=3 xvfb-run -a python3 -Bu "$qa/regression.py"
```

[fetch.py](fetch.py)는 Maven Central 의존성 10개의 [SHA-256](sha256.txt)을 확인한다. [build.py](build.py)와 [compare.py](compare.py)는 임시 디렉터리에 버전별 결과를 쓴다. [callbacks.py](callbacks.py)와 [alloc.py](alloc.py)는 전후 비교 때 빌드한 테스트를 사용한다. [api.py](api.py)는 `javap -public` 출력을 비교한다. [regression.py](regression.py)는 이전 검사 모음을 고정 커밋에서 불러온다.

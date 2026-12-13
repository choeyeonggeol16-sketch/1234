# NPC가 대상과 생명을 바꿀 때 남는 작업

[수정 소스 12689dc](https://github.com/choeyeonggeol16-sketch/1234/tree/12689dcccdb3017f9e6d2b847984a983ab8392c3) · [소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/12689dcccdb3017f9e6d2b847984a983ab8392c3.zip) · [0823286과 비교](https://github.com/choeyeonggeol16-sketch/1234/compare/0823286c30ad5bd4311730c4630ef3b04262351f...12689dcccdb3017f9e6d2b847984a983ab8392c3) · [이전 NPC AI 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/4b813dc8df8053555faa00a21123e98f2244035a/reports/npcai/README.md)

## 판정 요약

대상 교체와 취소를 끼워 넣은 25개 사례에서 이전 행동이 공격을 실행하거나 새 이동과 대기 상태를 바꾸던 결과가 모두 사라졌다. NPC가 부활하면 이전 생명에 접수한 효과 부여 요청을 걸러낸다. 이벤트 반납 예외가 발생해도 다른 NPC의 작업을 처리할 수 있도록 공용 슬롯을 회수한다. 공격 공식, 수치 설정 파일, 스폰과 순찰 데이터에는 변경이 없다.

| 관찰 대상 | 변경 전 | 최종본 |
|---|---:|---:|
| 공격·도주 중 이전 행동의 잘못된 처리 | 17/17 | 0/17 |
| 추격·대기 중 이전 행동의 잘못된 처리 | 8/8 | 0/8 |
| 위 25건 중 이전 대상 또는 취소된 행동의 기본 공격 호출 | 18회 | 0회 |
| 얼음 스킬 후속 처리에 이전 시전이 진입한 사례 | 6/6 | 0/6 |
| 부활 전에 접수한 일반 NPC 효과 부여 명령의 적용 호출 | 4/4 | 0/4 |
| 반납 예외를 넣은 한 실행에서 종료 후 누락된 공용 슬롯 | 4개 | 0개 |
| 같은 실행에서 종료 후 큐에 남은 작업 | 2건 | 0건 |
| 97개 스킬 처리 후 배회만 남은 큐의 유휴 배열 | 2,752 B | 0 B |

[변경 전 기록](logs/before.txt) · [최종본 기록](logs/after.txt) · [효과 부여 검사](logs/grant.txt) · [반복 검사](logs/repeat.txt)

공격 18회는 앞의 25건에 포함된다. 검사에서 콜백을 실행하는 순서를 의도적으로 고정했다. 공격은 서버의 `attackTarget` 호출을, 얼음 스킬은 후속 시전 처리 진입을 집계했다. 실제 HP 감소량과 운영 중 발생 빈도는 측정하지 않았다.

## 동작별 변경

### 공격과 이동

- [일반 공격·도주 검사](tests/CombatLifetimeCheck.java)는 명령 분기, 유효성 검사, 사거리, 방향 계산과 방향 변경 각각에 대상 교체·세대 변경·행동 교체를 넣었다. 이전 명령의 공격 15회를 차단했다. 도주 중 새 명령의 대기 시간을 덮거나 새 대상의 도주를 끝내는 2건도 막았다. 일반 공격 1회, 사거리 이탈, 이동 불가 시 1,000ms 대기, 15칸 도주 종료는 유지했다.
- [추격 검사](tests/ChaseLifetimeCheck.java)는 이미 다른 상대를 따라가는 도중 도착한 이전 틱, 공격 가능 위치 확인 중 변경, 대기에서 상대 추격으로 전환하기 직전의 취소를 포함한다. 기존의 777ms 진입과 555ms 재검사, 무효 대상 해제, 정상 추격 뒤 공격 1회를 보존했다.
- [얼음 스킬 검사](tests/IceLifetimeCheck.java)는 `CIceMan`의 시전자, 주 대상과 경로를 가로지른 캐릭터에 대해 월드 등록 식별자와 생명 세대를 확인했다. 캐릭터 번호·세션·생명 값이 같고 월드 등록만 바뀌는 두 사례도 분리했다. 정상 진입 2건, 기존 취소 조건 5건이 유지됐다. 사망 세대 변화는 시험에서 직접 재현했다.

OFF의 `NewActionMove.cpp`에서 틱과 종료 처리, `CreatureController.cpp`의 행동별 대상 관리, `NPC.cpp`의 만료 처리와 `DesirePQ.cpp`의 감쇠 구조를 참고했다. RKern에서 실제 판정에는 기존 행동 번호, 타이머 세대, 대상 객체, 월드 등록 식별자를 사용한다. 리니지1의 타일 이동, 시야, 스킬 선택 순서를 유지했다. OFF 원본 파일은 저장소에 추가하지 않았다.

### 사망과 부활

- [타이머 검사](tests/TimerLifetimeCheck.java)에서 `setDead(true)`와 `setDead(false)`를 직접 호출한 뒤 다시 사망시켰다. 전에는 첫 시체 예약이 이미 만료됐으면 두 번째 시체가 남았고, 아직 살아 있으면 두 번째 시체를 일찍 지웠다. 직접 생존으로 전환할 때 예전 시체 예약과 소화 대상을 취소했다. 13개 중 이전 생명에서 주운 3개가 뒤늦게 사라지지 않았다. 일반 `Die → DeathFinished → resurrect` 경로는 두 버전 모두 정상이며 직접 호출 사례가 실서버에서 발생했는지는 확인되지 않았다.
- [효과 부여 검사](tests/extra/GrantLifeCheck.java)는 일반 NPC에 SET, REPLACE, ELEMENTAL_FALL_DOWN, NPC_BERSERKERS를 대기시킨 뒤 부활시켰다. 이전 요청은 네 종류 모두 차단했고 새 요청은 각각 한 번 적용했다. 기존 효과 제거 두 방식은 유지했다. 이미 결제한 펫 버프가 인계되도록 `CPet`의 SET을 예외로 두었다. 펫은 이 분기 조건만 검사했고 결제 전 과정은 시험하지 않았다.
- [이벤트 검사](tests/InboxLifetimeCheck.java)는 사망 전에 받은 기여도 이벤트 5,000개의 순서, 공용 슬롯 4,096개와 예비 슬롯 512개를 채운 뒤 거절과 반환을 확인했다. 반납 콜백에 예외를 주입해 일반 처리에서 슬롯 하나가 사라지고, 종료 처리도 중단되는 경우를 만들었다. 이제 참조를 먼저 분리하고 예외를 기록한 뒤 `finally`에서 슬롯을 돌려준다. 종료 시 파괴된 NPC의 남은 효과도 정리했다. 시험에서는 담당 스레드의 큐 처리 메서드를 직접 실행해 순서를 통제했다.

## 행동 큐의 메모리와 재사용

[큐 검사](tests/DesireLifetimeCheck.java)에서 두 문제를 구분했다. 첫째, 번호가 없는 즉시 스킬 요청으로 교체했는데도 직전 스킬 번호 771이 남았다. 즉시 슬롯을 재사용하기 전에 기존 부가 정보를 비워서 0으로 복구했다. 이 현상은 공개 메서드를 직접 호출해 재현했으며 현재 게임 코드에서 같은 호출 경로는 확인하지 못했다.

둘째, 배회만 남은 뒤에도 커진 배열이 계속 큐에 붙어 있었다. 배열 용량이 64칸 이상이고 일반 행동이 배회 하나만 남으면 저장 공간을 반납한다. 한 번 반납한 뒤 같은 5초 감쇠 주기에 다시 커진 큐는 배열을 재사용한다. 이후 감쇠 검사가 실행될 때 여전히 배회만 남아 있으면 반납한다. 추가 타이머를 만들지 않으므로 큐를 다시 검사하지 않는 동안은 보유할 수 있다. 작은 큐는 계속 재사용한다.

| 스킬 후보 97개를 반복해서 채우고 비운 조건 | 기존 0823286 | 1차 수정 02f34ee | 최종 12689dc |
|---|---:|---:|---:|
| 첫 소진 직후 배열 | 2,752 B | 0 B | 0 B |
| 같은 주기 내 반복 사용 시 보유 배열 | 2,752 B | 0 B | 2,752 B |
| 다음 5초 감쇠 검사 시 유휴 배열 | 2,752 B | 0 B | 0 B |
| 준비 실행 후 같은 주기 1,000회당 추가 할당 중앙값 | 0 B | 5,680,000 B | 0 B |

[측정 코드](tests/extra/DesireCycleCost.java)와 [세 버전의 전체 수치](logs/cycle.txt)를 함께 제공한다. 버전마다 스킬 1·16·31·32·63·64·97개 조건에서 49,000번 채움과 소진을 반복했다. 가상 시각을 고정한 뒤 4,999ms와 5,000ms 경계를 직접 넘겼다. 후보가 남아 있으면 우선순위가 유지되는지도 확인했다. 배열 크기는 Java Instrumentation으로 측정하고 스레드 할당은 준비 2회 후 5회 중앙값을 구했다.

0 B는 해당 배열 또는 준비를 끝낸 반복 구간의 측정값이다. 큐 본체, 처음 키울 때와 다른 주기에 다시 키울 때의 할당은 남는다. 이 결과로 서버 전체 메모리 절감률이나 GC 시간, 실서버 누수 유무를 산정할 수 없다.

## 빌드와 회귀 검사

- [빌드](logs/build.txt)에서 변경 전후 Java 1,686개를 각각 컴파일했다. [기존 경고](logs/compiler.txt)는 각각 6개다. 별도 회귀 빌드와 최종본 [클래스 2,712개](logs/classes.txt)가 바이트 단위로 일치했다. [공개 타입 1,642개와 멤버 20,112개](logs/api.txt)의 선언도 동일했다.
- [전후 57종](logs/comparison.txt)은 이전 51종과 이번 6종의 공통 PASS 기록을 대조했다. 이전 오류 재현과 수정 성공은 버전별로 다른 기대값을 검증한 후 OBSERVATION으로 남겼다. 최종 대조에는 같은 0823286 빌드와 검사에서 얻은 기준 결과를 재사용했다. 아래 명령은 양쪽을 처음부터 실행한다.
- [반복 검증](logs/repeat.txt)은 공격, 추격, 타이머, 이벤트, 얼음 스킬 5종을 버전별로 두 차례씩 총 20개 JVM에서 추가 실행해 결과를 대조했다.
- [이전 동작 회귀](logs/regression.txt)는 64회 JVM 실행, c5e0713 기준 기록 14개의 해시 대조, 물약 36건, 명령 호출 112회와 타일 3,665개 검사를 포함한다. [독립 재검사](logs/audit.txt)에서 직전 NPC 검증과 64개 검사명·결과, 전후 비교 12개, 보조 검사 결과가 모두 일치했다. 고정된 해시 14개도 원시 로그 파일에서 다시 계산했다.
- **DB 작업 대기열** — 1차 수정본의 병렬 회귀 검사에서 [CacheOwnershipTest가 한 번 실패](logs/prototype-cache.txt)했다. 대기열이 가득 차 요청이 거절됐다. 두 버전의 CacheD 관련 클래스 9개는 바이트 단위로 같았다. [같은 검사 6회](logs/cache.txt)를 별도 JVM에서 순서대로 실행했을 때는 버전당 3회 모두 통과했다. 매번 3,000건을 처리했고 계정, 활성 사용자, 아이템 소유자 및 남은 작업이 모두 0건이었다. 최초 포화의 원인은 확정하지 못했다. DB 대기열 한도와 처리 정책은 그대로다.

## 재현 절차

Linux에서 Corretto 21.0.13.1, Python 3.10 이상, Git, tar, Xvfb와 xauth를 사용했다. JDK 21 경로를 `JAVA_HOME`에 지정한다. 고정 커밋의 검사와 중간 버전을 읽으므로 이력을 포함해 복제한다. [의존성 10개](sha256.txt)는 Maven Central에서 받아 SHA-256을 확인한다. 운영 DB와 실제 클라이언트 없이 맵과 ID 발급기를 격리했다. 장시간 동시 접속 부하는 시험하지 않았다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/npc-lifetime-checks-20261213
test "$(git rev-parse HEAD:src)" = 546bbdf80de968df7ea069b01990a1fcc1557982
qa=reports/npclife
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
python3 -Bu "$qa/compare.py" "$results"
python3 -Bu "$qa/grant.py" "$results"
python3 -Bu "$qa/repeat.py" "$results"
python3 -Bu "$qa/cycle.py" "$results"
JOBS=3 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -Bu "$qa/classes.py" "$results" "$regression"
python3 -Bu "$qa/audit.py" "$regression" regression-run.txt
python3 -Bu "$qa/cache.py" "$results" "$regression"
```

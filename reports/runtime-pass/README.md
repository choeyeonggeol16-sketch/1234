# 주변 객체, 길찾기, 아이템과 송신 메모리 검증

[기준본 6c4661b](https://github.com/choeyeonggeol16-sketch/1234/tree/6c4661b817f7bad05eacf66a9d97d87abffd629b/src)에서 이어서 [8384cee](https://github.com/choeyeonggeol16-sketch/1234/commit/8384cee9cf9e66d837420b7f4c93ec398d925688)로 변경했다. 이 브랜치의 `src`는 배포용 소스와 동일하다. 전체 1,697개 Java 소스 가운데 8개를 수정했다. 새 운영 기능과 별도 서버 작업을 추가하지 않았다.

## 측정 결과

아래 수치는 각 시험의 객체 크기 또는 호출 스레드에서 측정한 할당량이다. 항목별 단위가 달라서 합산할 수 없다. [전후 실행 로그](logs/runtime.txt)와 [전체 측정표](logs/metrics.tsv)에 변화가 없던 조건도 포함했다.

| 측정 범위 | 기준본 | 수정본 | 절감 |
| --- | ---: | ---: | ---: |
| 아이템 이름 및 설명 색인의 저장 공간 | 672,080 B | 325,480 B | 51.6% |
| 주변 객체 인식 목록에 플레이어 한 명 | 168 B | 56 B | 66.7% |
| 주변 객체 160개 중 플레이어 32명 | 2,280 B | 1,512 B | 33.7% |
| 두 경로 캐시를 사용한 탐색기 한 개 | 232,968 B | 223,752 B | 9,216 B |
| 아이템 180종을 가진 한 명의 거래 용량 검사 1회 | 10,280 B | 6,312 B | 38.6% |
| 각자 180종을 가진 두 명의 거래 용량 검사 1회 | 20,560 B | 6,360 B | 69.1% |
| 활성 효과 64개 중 4개를 선별해 저장할 때 1회 | 600 B | 72 B | 88.0% |
| 공유 송신 원본의 생성·회수 1회 | 112 B | 96 B | 16 B |
| 한글 MS949 변환 1회 | 432 B | 56 B | 376 B |

아이템 색인 수치는 키 문자열과 아이템 본체를 제외했다. 같은 시험에서 색인 관련 객체 수는 16,055개에서 4,373개로 줄었다. 주변 객체 목록은 컨테이너와 비어 있지 않은 내부 배열만 계측했으며 캐릭터 자체는 포함하지 않았다. 인코더는 사용한 스레드별로 하나를 유지한다. 캐시 사용량, 장시간 실행한 서버의 총 힙과 응답시간은 이 측정으로 추정하지 않았다.

## 실제 대조한 부분과 적용 범위

제공된 참고 자료의 [파일명과 SHA-256](references.sha256)을 기록했다. 아래 행 번호는 이번에 읽은 사본을 기준으로 한다. 기본 구조를 대조한 뒤 팩의 기존 데이터와 잠금 방식에 맞춰 Java로 구현했다. 압축 폭과 자료구조 선택은 이 팩의 측정에 따른 결정이다.

| 참고 자료 | 적용한 변경과 유지한 동작 |
| --- | --- |
| `ThreadLocalWorldMap.h` 218~225, 252~267, 332~345행과 `ThreadLocalWorldMap.cpp` 565~611행, `UserWorld.cpp` 1614~1627행 | `CKnownObjectContainer`는 첫 객체를 직접 보관한다. 두 번째부터 기존 해시 배치로 전환하고 플레이어 위치값은 표 용량에 따라 8·16·32비트로 저장한다. `CWorld`는 기존에 빌려 쓰는 32~512개 목록에서만 정순·역순을 확인해 불필요한 일반 정렬을 줄였다. 동일 ID의 원래 순서와 예외 시 반납을 유지한다. |
| `NewActionMove.cpp` 518~562, 3083~3113행과 `CMoveToTargetShareData.h` 8~15행 | `PathFinder`에서 추적 전환 상태와 소유자 식별값을 합치고, 탐색 세대·거리·첫 이동 방향을 셀당 정수 하나에 보관한다. 기존 AI 판단, 이동 우선순위, 경로 실패 처리와 이동 주기는 유지한다. |
| `ObjectDB.cpp` 291~300, 432~441행과 `Item.cpp` 1461~1464행 | `CObjectDB`의 이름 색인 3개에 기존 의존성의 배열 기반 해시 맵을 사용한다. 설명별 후보가 한두 건이면 불변 목록으로 바로 저장한다. 중복 이름의 최초 반환값과 제작 후보 순서를 보존한다. |
| `Inventory.h` 109~159행, `InventoryServer.cpp` 1489~1519행, `UserItem.cpp` 1498~1519행 | `CInventoryTransaction`에서 수량을 합산하는 임시 맵 하나를 거래 안에서만 사용한다. 소유자가 바뀔 때 합계를 초기화하며 기존 정수 범위, 수량 한도와 예외 순서를 유지한다. |
| `Creature.h` 1568~1569, 2565~2566행 | `SkillEffectContainer`는 활성 효과가 최대 64개일 때 저장할 위치만 표시해 필요한 크기의 배열을 만든다. 65개 이상은 기존 처리 경로를 유지한다. 필터 호출 횟수, 보호막 판정, 동시 변경 후 재시도도 동일하다. |
| `UserBroadcaster.cpp` 40~67, 88~105행, `UserBroadcast.cpp` 55~85행, `CreatureBroadcast.cpp` 145~175행 | `CAsyncSendConstBuffer.Source`의 참조 수를 객체 내부에서 원자적으로 갱신한다. `CSharedBroadcast`는 스레드별 MS949 인코더를 매번 초기화해 사용한다. 송신 순서와 버퍼 반납 조건, 잘못된 문자 처리 방식을 유지한다. |

## 검수 중 제외한 변경

- 공개 월드 조회에도 같은 정렬을 적용한 초기 실험은 128개 조회에서 임시 할당이 2,576 B에서 2,072 B로 감소했다. 같은 JVM에서 번갈아 수행한 33쌍의 시험에서 스레드 CPU 시간 비율이 정순 1.058, 역순 1.059, 혼합 1.075였다. 공개 조회는 원래 코드로 되돌렸다. [제외한 실험 결과](logs/excluded-world.txt)는 최종본의 측정과 분리했다.
- 일반 스킬 조회에서 분기 비용을 늘릴 수 있는 상태별 비트 검사 변경은 제외했다. 변경 가능한 NPC 이름은 갱신 시점에 따라 최초 일치 결과가 달라질 위험이 있어 기존 조회를 유지했다.
- 아이템 합산 맵은 첫 실험의 기본 채움 비율에서 97~98종 구간의 할당이 오히려 늘었다. 최종 비율 0.8로 바꾼 뒤 21개 조건을 다시 측정했다.

## 검증 기록

- [신규 시험 7종](logs/runtime.txt)에서 기준본에 맞춰 컴파일한 동일한 테스트를 양쪽 JVM에 실행했다. 주변 객체 2만 회 무작위 편집과 65,540명 삽입·제거, 4개 스레드의 동시 갱신, 월드 정렬 663건과 동시 조회 6,000건, 거리·첫 방향 4,620,800쌍과 세대 순환을 검사했다.
- 아이템 6,185건, 이름 5,676개, 설명 ID 3,580개의 결과와 순서를 대조하고 잘못된 데이터의 리로드 실패 후 기존 세대가 유지되는지 확인했다. 용량 검사는 실제 사용자·아이템과 시험용 거래 상태로 경계값, 소유자 전환과 예외 순서 31건을 확인했다.
- 상태 비교 90만 건과 동시 읽기 4만 회, MS949 변환 8,544건, 8개 스레드의 송신 원본 참조·반납 20만 회와 변환 실패 후 참조 해제를 검사했다.
- [빌드](logs/build.txt)와 [공개 선언 비교](logs/api.txt)에서 공개 타입 1,651개, 멤버 20,200개가 유지됐다. [기존 경고](logs/compiler.txt) 6건은 양쪽 모두 동일한 종류였다. [주석 및 import 검사](logs/source.txt)에서 전체 파일 경로와 첫 줄 한글 설명, 기존 설정 및 게임 데이터가 유지됐다.
- [기존 직접 비교 8종](logs/focus.txt)과 [저장·메모리 등 9종](logs/check.txt)을 다시 실행했다. [회귀 시험 64회](logs/regression.txt)는 고정된 이전 기준 실행 10회와 최종본 54회다. [기존 결과 감사](logs/audit.txt), [랭킹 75프레임](logs/ranking.txt), [독립 빌드의 클래스 비교](logs/classes.txt)도 확인했다.
- 시험은 격리된 JVM, 시험용 지도, H2와 일부 송신 대역을 사용했다. 실제 운영 DB나 운영 서버에서는 실행하지 않았다. 서버 장기 부하와 동시 접속 규모별 영향, 모든 타이밍 조합은 검증 범위 밖이다.

## 재현

Linux의 JDK 21과 Python 3, Git, tar, Xvfb와 xauth를 사용한다. `JAVA_HOME`을 JDK 21 경로로 지정하고 다른 브랜치의 고정 검증 커밋까지 포함한 전체 이력을 받은 상태에서 저장소 루트에서 실행한다. 아래 명령은 최종 코드만 검사한다. 제외한 실험은 포함하지 않는다.

```bash
set -euo pipefail
git switch rkern/runtime-pass-checks-20261214
test "$(git rev-parse HEAD:src)" = c3fe4656d747f35ffa85d631c1e8d414c765bcde
qa=reports/runtime-pass
sha256sum -c "$qa/logs/production.sha256"
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/source.py" "$results"
python3 -B "$qa/api.py" "$results"
xvfb-run -a python3 -Bu "$qa/runtime.py" "$results" | tee runtime-run.txt
python3 -B "$qa/metrics.py" runtime-run.txt
xvfb-run -a python3 -Bu "$qa/focus.py" "$results"
xvfb-run -a python3 -Bu "$qa/check.py" "$results" all
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -B "$qa/classes.py" "$results" "$regression"
python3 -B "$qa/audit.py" "$regression" regression-run.txt
xvfb-run -a python3 -B "$qa/ranking.py" "$results" "$regression"
```

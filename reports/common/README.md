# OFF 참고 검수와 서버 공통 처리 개선

2026년 12월 14일 · [기준본 c01474d](https://github.com/choeyeonggeol16-sketch/1234/commit/c01474d16cd6af990ffcbde46c15dd25d0a58684) · [수정본 8101ab5](https://github.com/choeyeonggeol16-sketch/1234/commit/8101ab56cc7b05ee5ac8dc73be388e114d3056a5) · [소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/8101ab56cc7b05ee5ac8dc73be388e114d3056a5.zip)

**로그아웃 시 저장할 아이템 하나가 거절되면 뒤의 정상 항목까지 누락되던 문제를 수정했다.** 저장 대기 중 아이템이 다른 캐릭터에게 넘어가면 이전 소유자의 저장 요청을 건너뛴다. 주변 방송과 버프 저장은 호출마다 만드는 임시 객체를 줄였고, NPC가 같은 대상을 계속 공격하는 경우에는 한 번의 판단 안에서 중복되는 검사를 줄였다.

## 검수 범위와 OFF 근거

[전체 소스 통계와 남은 호출 위치](logs/survey.txt) · [참고한 원본 6개의 해시](logs/references.sha256) · [수정 파일 35개의 해시](logs/production.sha256)

두 버전 각각 Java 1,696개를 정적 검색하고 빌드했다. 월드, 인스턴스 객체, NPC, 네트워크, 스킬, 아이템, 인벤토리, 저장소의 공통 경로를 골라 호출 순서와 참조 수명을 검토했다. 전체 파일을 한 줄씩 수동 검토하거나 모든 메모리 누수의 부재를 입증한 범위까지는 아니다. 매니저 창과 경주, 개별 던전 규칙은 변경하지 않았다.

Drive의 `Open_LU4_L2OFF-main` 폴더를 확인했다. 이번 조회에서 개별 C++ 파일을 다시 받지 못해 이전에 확보한 사본과 제공된 헤더를 사용했다. Drive 최신본과의 일치 여부 및 배포 출처는 확인하지 못했다. 원본 파일은 이 브랜치에 포함하지 않았다.

| 참고한 위치 | 확인한 구조 | RKern 반영 범위 |
| --- | --- | --- |
| `ThreadLocalWorldMap.cpp` 639–678, 1253–1268, 1385 부근과 `CreatureBroadcast.cpp` 163, 183, 222, 280행 | 공통 주변 방송으로 진입해 대상 범위를 필터링하고 같은 버퍼를 전송한 뒤 반환 | `CSharedBroadcast.BroadcastToNeighbor`와 수신자 목록의 재사용 범위 통합. 기존 공유 패킷 경로와 우리 팩의 화면·거리 규칙 유지 |
| `NPC.cpp` 13441–13448행과 `DesirePQ.cpp` 288–298행 | 즉시 행동과 일반 대기열의 최우선 행동 조회 | `CDesirePQ.GetTopDesire`로 현재 일반 공격의 재검사 범위 축소. 스킬·즉시 행동·아이템 등은 기존 판단 사용 |
| `Creature.h` 1568–1569행 | 버프 저장 대상 수집과 패킹 함수의 분리 선언 | `CharBuffTable.GetInfectedSkillsToDBSave`와 순서별 슬롯 구현. 자료구조는 Java용으로 설계 |
| `Post.cpp` 641–646, 683–704행 | 우편 처리 시 사용자 인벤토리에서 DB ID로 항목을 다시 확인 | 전체 저장의 개별 확인 원칙을 적용. 로그아웃 예외 처리와 CacheD 대기 후 소유권 검사는 우리 팩에서 재현한 문제에 맞춰 구현 |

## 1. 전체 인벤토리 저장

[실행 로그](logs/storage.txt) · [H2 재현 코드](tests/InventorySaveCheck.java)

`User.saveInventory()`가 전체 저장용 `CUserInventory.SendSaveItemInfo()`를 호출한다. 개별 항목에서 `RuntimeException`이 발생해도 뒤 항목을 처리하고 최초 예외를 다시 전달한다. `Error`는 즉시 전파한다. `CacheD.saveInventoryItem`은 인벤토리 연결과 캐릭터를 진입 시점과 기존 잠금을 얻은 뒤에 다시 확인한다. 잠금 안에서 인벤토리 잠금을 추가로 획득하지 않는다.

| H2에서 확인한 결과 | 기준본 | 수정본 |
| --- | ---: | ---: |
| 저장 도중 소유자가 바뀐 아이템의 새 소유자 수량, 초기값 1 | 156 | 1 |
| CacheD 잠금 대기 중 이전된 아이템의 새 소유자 수량, 초기값 1 | 158 | 1 |
| 같은 잠금 대기 시험에서 뒤 정상 항목 수량, 기대값 159 | 159 | 159 |
| `quitGame()` 중 저장 거절 뒤의 정상 항목 수량, 기대값 154 | 1 | 154 |
| 같은 로그아웃에서 기록한 실패 로그 수 | 2 | 1 |

전후 각 3개 JVM에서 결과가 일치했다. 잠금 대기는 스레드 상태가 실제로 BLOCKED인지 확인했다. 잘못된 세션 거절, 주기 저장, 치명 오류 전파, 작업 대기열 소진도 검사했다. H2 메모리 DB에서 실제 CacheD 쓰기를 사용했고 캐릭터 본체 저장은 대역으로 처리했다. 실패한 항목의 자동 재시도, 모든 거래의 원자성, 장애 복구까지 보장하지 않는다. SQL 일괄 처리와 주기 저장 정책은 바꾸지 않았다.

## 2. 주변 방송과 월드 조회

[21개 조건 요약](logs/summary.txt) · [방송 원시 로그](logs/broadcast.txt) · [목록 반환 검사](logs/neighbor.txt) · [반복문 비교](logs/loops.txt) · [월드 조회](logs/index.txt) · [덫과 그룹 스폰](logs/world.txt)

`getVisiblePlayer`, `getVisiblePlayerFast`, `getRecognizePlayer`를 점 표기로 호출하는 위치는 42개 파일 71곳에서 14개 파일 19곳으로 줄었다. 소스상의 호출 위치를 센 값이다. 남은 호출 중 `OnEffectThread`는 여러 틱 동안 목록을 보관하고, 일부 호출은 목록을 다른 메서드로 넘긴다. 이런 목록에는 동기 처리용 버퍼를 사용하지 않았다.

- 23개 파일의 동기 반복문 32곳에서 조회 반경과 반복문 본문 토큰이 일치했다. NPC 채팅, 문장 표시, 보물상자, 소환, 순간 이동, 스킬 처리 등에서 기존 순서와 중복 수신을 유지했다.
- `CWorld.CNeighborUsers`는 현재 스레드의 중첩 깊이별로 목록을 빌린다. 정상 종료와 예외 모두에서 역순 반환하고 사용자 참조를 지운다. 일반 조회는 512명, 기존 이동 전용 조회는 1,024명을 넘은 목록을 반환할 때 버린다. 여러 번 채운 목록은 마지막 크기가 작더라도 앞선 초과 여부를 기억한다.
- 월드 순서 5,697건, 이동 1,800회, 한 셀 2,050명, 8개 쓰기 스레드의 100라운드 결과가 일치했다. 중첩 NPC 삭제 중 재진입과 예외 전파도 비교했다. 덫과 그룹 스폰은 존재 여부만 조회하도록 바꿨고 38,790개 입력에서 결과가 같았다. 이 검사에서 실제 생성과 삭제는 호출 횟수로 검증했다.

| 일반 방송 수신자 | 기준본 B/회 | 수정본 B/회 | 할당 감소율 |
| ---: | ---: | ---: | ---: |
| 8 | 224 | 144 | 35.7% |
| 128 | 2,216 | 144 | 93.5% |
| 512 | 6,904 | 144 | 97.9% |
| 513 | 6,904 | 6,904 | 0% |
| 2,050 | 71,696 | 71,696 | 0% |

예열 후 `ThreadMXBean`으로 호출 스레드가 할당한 바이트를 측정했다. 독립 JVM 전후 3쌍의 중앙값이다. 512명일 때 보물상자에서 쓰는 중첩 알림 방식의 합성 시험은 8,992→144 B/회였다. 소켓 큐에 넣기 직전의 전송부에 [대역](tests/CUserSocket.java)을 썼다. 값은 실제 네트워크 송신량, 서버 총 힙 사용량, 장기 누수량과 구분해야 한다.

## 3. NPC 판단과 버프 저장

[AI 검사](logs/ai.txt) · [버프 검사](logs/buff.txt) · [NPC 이동 비교](logs/probe.txt) · [이동 실험 코드](probes/NpcMoveProbe.java)

`CNpcAI.selectAction`에서 `topState` 직후, 현재 대상과 일반 공격의 우선순위가 유지된 경우에만 대기열 전체 재검사를 줄인다. 다음 틱까지 대상을 캐시하지 않는다. 대기 이벤트, 대상 사망·교체, 공격 차단, 즉시 공격, 스킬 승인·거부 및 우선순위 변경을 별도 검사했다.

| 같은 대상을 공격하는 판단 300회 | 기준본 대상 생존 확인 횟수 | 수정본 |
| --- | ---: | ---: |
| 공격 후보 1명 | 1,500 | 900 |
| 8명 | 5,700 | 3,000 |
| 97명 | 59,100 | 29,700 |

위 수치는 계측한 대상의 `isDead()` 호출 횟수다. 전체 AI CPU 감소율은 측정하지 않았다.

버프 저장은 일관된 상태를 캡처한 뒤, 일반 스레드에서 저장 순서표와 비트 배열로 결과를 구성한다. 스레드당 첫 사용 시 약 1.1 KiB의 숫자 배열을 보관한다. 플레이어나 결과 배열 참조는 보관하지 않는다. 중복된 효과와 일회성 가상 스레드는 기존 정렬을 사용한다. 변신·반지·버서커, 저장 도중 상태 변경, 결과 독립성, 병렬 캡처 16,000회를 확인했다.

| 저장 버프 수 | 기준본 B/캡처 | 수정본 B/캡처 |
| ---: | ---: | ---: |
| 0 | 0 | 0 |
| 1 | 152 | 112 |
| 8 | 384 | 304 |
| 32 | 1,248 | 976 |
| 128 | 4,720 | 3,664 |
| 250 | 9,112 | 7,080 |

각 조건은 예열 후 5,000회 측정했다. 버프 1개와 8개에서는 첫 측정의 소요 시간이 소폭 늘었다. 할당 감소가 모든 조건의 응답 속도 개선을 뜻하지 않는다.

**제외한 변경**은 PC 이동의 전용 조회를 모든 NPC 이동에 적용하는 실험이다. 임시 클래스에서만 실행했다. 512명일 때 두 번의 교차 측정에서 실행 시간 비율이 기존의 1.42배와 1.40배였다. 두 방식에 같은 크기의 버퍼를 제공해도 1.47배였고 1,025명이 분산된 상황에서는 기존 조회를 다시 하느라 약 2.1배가 걸렸다. 따라서 기존 NPC 이동 처리를 유지했다.

## 4. 빌드와 회귀 검사

[빌드](logs/build.txt) · [경고](logs/compiler.txt) · [테스트 컴파일](logs/compile.txt) · [공개 선언](logs/api.txt) · [클래스 비교](logs/classes.txt) · [회귀 검사](logs/regression.txt) · [교차 확인](logs/audit.txt) · [참조 회수](logs/retention.txt) · [랭킹 패킷](logs/ranking.txt)

- Corretto 21.0.13.1에서 양쪽 모두 1,696개 파일을 컴파일했다. 기존 경고는 전후 각 6개다. 기존 공개 타입 1,649개와 공개 멤버 20,173개가 유지됐다. 공개 타입 1개와 멤버 11개가 추가됐다. 독립 빌드 두 개에서 수정본 클래스 2,738개의 해시가 일치했다.
- 변경 전용 검사는 25개 JVM으로 실행하고 소스 커밋 후 같은 검사를 한 번 더 실행했다. 방송 중앙값과 저장 결과가 일치했다. 별도 과거 회귀 검사 64회는 고정 기준본 `c5e0713` 10회와 수정본 54회 구성이다. 과거 결과 14개의 해시를 재검증했다. 명령 112건, 물약 36건, 타일 단언 3,665건도 통과했다. 랭킹은 `c01474d`와 수정본을 같은 날짜에 비교하고 시간대 조건을 바꿔 75프레임씩 확인했다.
- 기존 메모리 검사는 [첫 실행](logs/initial-test.txt)에서 교체된 내부 필드 `lists`를 찾지 못해 중단됐다. [임시 테스트 어댑터](compatibility.py)가 수정본에 대해서만 `levels` 각 단계의 `players`를 확인하도록 바꾼 뒤 전체 회귀 검사를 다시 실행했다. 65명이 참여하는 중첩 조회 500회 후 참조 잔류가 없었고 월드에서 제거한 객체 66개의 약한 참조가 모두 해제됐다.
- 운영 서버와 운영 DB에 접속하지 않았다. 실제 부하에서의 장기 힙 추세, 지연 시간 분포, 운영 DB의 잠금 경합은 별도 관찰이 필요하다.

### 재현 방법

Linux, JDK 21, Python 3, Git, tar, Xvfb, xauth를 사용한다. `JAVA_HOME`을 지정한다. 과거 QA 브랜치의 테스트를 고정 커밋에서 가져오므로 전체 이력이 필요하다. [의존성](sha256.txt)은 해시를 대조한다. 일반 검사는 운영 설정이나 실행 중인 서버 없이 임시 디렉터리에서 동작한다. 실험으로 제외한 NPC 이동 비교는 별도 명령으로 구분했다.

```bash
set -eo pipefail
git clone -c core.autocrlf=false https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/off-common-checks-20261214
test "$(git rev-parse HEAD:src)" = 96c387e2299f51e9e1cbe0452f70d29d2947f943
qa=reports/common
sha256sum -c "$qa/logs/production.sha256"
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -B "$qa/survey.py" "$results"
python3 -B "$qa/loops.py"
python3 -B "$qa/api.py" "$results"
mkdir -p "$results/logs"
for mode in compile ai storage buff neighbor broadcast world index
do
    xvfb-run -a python3 -Bu "$qa/check.py" "$results" "$mode" | tee "$results/logs/$mode.txt"
done
python3 -B "$qa/summary.py" "$results/logs"
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -B "$qa/classes.py" "$results" "$regression"
python3 -B "$qa/audit.py" "$regression" regression-run.txt
xvfb-run -a python3 -B "$qa/ranking.py" "$results" "$regression"
xvfb-run -a python3 -B "$qa/check.py" "$results" probe
```

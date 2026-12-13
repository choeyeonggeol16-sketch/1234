# RKern 던전과 레이드의 참조 정리 및 설정 검증

[소스 b448e81 다운로드](https://github.com/choeyeonggeol16-sketch/1234/archive/b448e81d58de8a31f2241eabdd48eeaf0b29135f.zip) · [18e7ac8 이후 변경 6개 파일](https://github.com/choeyeonggeol16-sketch/1234/compare/18e7ac85576d332aca8688d7612681ae6436fa29...b448e81d58de8a31f2241eabdd48eeaf0b29135f) · [수정 전 기록](logs/before.txt) · [수정 후 기록](logs/after.txt)

## 적용 전 확인할 설정

파푸리온 소환 ID 5개는 `config/mjraid.properties`에서 빠진 항목만 기본값이 달라진다. 설정 파일에 직접 지정한 ID는 유지한다. 실제 운영 설정 파일은 저장소에 없어 확인할 수 없었다. 아래는 파일을 읽을 수 있고 해당 키가 생략된 경우다. 파일 자체가 없는 경우의 로딩 절차는 그대로다.

| 키 | 이전 기본값 | 새 기본값 | 함께 배포되는 NPC 정의 |
|---|---:|---:|---|
| Fafu5ColorPearlId | 4039001 | 14212121 | 오색진주 |
| FafuMyst5ColorPearlId | 4039002 | 14212122 | 신비한오색진주 |
| FafuTornarId | 4039003 | 14212123 | 토르나르 |
| FafuSael1Id | 4039004 | 14212124 | 저주받은사무엘무녀 |
| FafuSael2Id | 4039005 | 14212125 | 저주받은사무엘무녀 |

[로더](../../src/l1j/server/server/model/world/instance/raid/loader/RaidLoadManager.java)가 읽은 ID를 [팩의 NPC 목록](../../src/script/definitions/npc.tsv)에 대해 조회했다. 기본값으로 조회된 템플릿은 0개에서 5개로 늘었다. 이전 번호를 명시한 서버에는 기존 값이 계속 적용되므로 해당 ID에 맞는 NPC 정의가 있어야 한다. 개별 키 5개와 전체 덮어쓰기, 별도 소환 주기도 검사했다.

설정 파일의 잘못된 유니코드 이스케이프를 16번 읽어 매번 파싱 예외를 일으켰다. 해당 임시 파일을 가리키는 열린 파일 디스크립터는 검사 직후 **16개에서 0개**로 줄었다. 예외가 생겨도 입력 스트림을 닫는다. 이전 코드에서 가비지 수집이 일어난 뒤의 개수는 측정하지 않았다. [설정 검사](tests/extra/SpawnIdCheck.java) · [결과](logs/settings.txt)

## 이탈, 입장 취소, 타이머 거절

| 검사 | 18e7ac8 | b448e81 |
|---|---|---|
| 글루디오 입장 취소 후 로비의 NPC 참조 | 28개 | 0개 |
| 글루디오의 모든 NPC 역할을 채운 뒤 정리 | 34개 | 0개 |
| 파푸리온 삭제 타이머 거절 직후 월드에 남은 임시 NPC | 10개 | 0개 |
| 레이드 개설 후 개설자 전용 필드가 직접 보유한 User | 1개 | 0개 |
| 오림 4명 중 1명 로그아웃, 1명 입장 이동 중 | 초기 인원 4명, 이후 이동 중 유저 제외 | 초기 인원 3명, 이동 중 유저 유지 |
| 오림 방어 함정에 이탈자만 서 있는 경우 | 작동 | 작동하지 않음 |
| 오림에서 사망자 선택 후 다음 전투 시작 | 종료된 스레드 재시작 실패 | 새 스레드로 실행 |
| 오림 이전 회차 스레드가 다음 파티 입장 뒤 실행 | 새 파티원 선택 | 선택 없이 종료 |

**글루디오** — [방 정리 코드](../../src/l1j/server/server/model/world/instance/dungeon/gludio/CGludioDungeon.java)에서 NPC 목록 외에 수정구와 방어벽 27개의 참조도 함께 비운다. [재현 검사](tests/DungeonZoneCheck.java)는 입장 취소 시점의 방을 구성하고 실제 정리 경로를 호출했다. 중복 정리, 같은 맵 번호로 재입장, 이전 구역의 뒤늦은 콜백, 사용 중인 맵의 정리 보류, 플레이어 동료 보호를 확인했다.

**파푸리온** — [임시 NPC 정리](../../src/l1j/server/server/model/world/instance/raid/objects/RaidFafurion.java)에서는 예약 거절 시 방금 만든 NPC만 회수한다. 한 개체의 삭제가 실패해도 나머지를 정리하고 원래 예외를 전달한다. [타이머 검사](tests/FafurionZoneCheck.java)에서 실제 타이머 예약 가능량 32,768개를 모두 선점했다. 거절 경로와 별도로 정상 650ms 지연 삭제도 시험했다. 양쪽 모두 정상 삭제 시 10개가 사라지고 보스는 살아 있었다. 전후 같은 NPC를 사용하기 위해 이전 버전만 ID 5개를 명시하고, 수정본은 새 기본값을 사용했다.

**레이드** — [개설 처리](../../src/l1j/server/server/model/world/instance/raid/RaidObject.java)에서 포털 생성과 입장 승인에 필요한 동안만 개설자를 직접 보유한다. 승인 뒤에는 약한 참조로 같은 세션을 찾고, 참조가 사라지면 개설 당시 이름을 진단에 쓴다. 실제 참가 명단에 속한 플레이어는 계속 명단에 남는다. [검사](tests/RaidZoneCheck.java)에서 약한 참조를 직접 비워 이름 표시를 검증했다. GC로 전체 캐릭터가 회수됐다는 의미는 아니다. 포털 좌표, 중복 예약과 취소, 뒤늦은 도착, 같은 ID 재접속, 기존 명단의 순서와 읽기 전용 상태도 확인했다.

**오림** — [참가자 명단](../../src/l1j/server/server/model/world/instance/dungeon/orim/OrimController.java)에서 비어 있거나 로그아웃을 시작한 항목을 제거한 뒤 최초 인원을 정한다. 이동 중인 유저를 유지하되 다른 맵의 좌표로 함정을 작동시키지 않는다. 이후 단계에서 최초 난이도를 다시 계산하지 않는다. [전투 스레드](../../src/l1j/server/server/model/world/instance/dungeon/orim/OrimFight.java)는 처음 배정된 던전을 확인하고 종료 시 참가자와 NPC 참조를 해제한다. [명단·함정 검사](tests/OrimZoneCheck.java)와 [실제 스레드 시작·종료 검사](tests/FightZoneCheck.java)에서 빈 명단, 사망, 로그아웃, 강제 예외, 이전 회차의 지연 실행을 다뤘다.

## 반복 할당

오림 내부는 참가 명단을 읽을 때 기존 배열을 사용하고, 참가자가 빠질 때 새 배열을 만든다. 외부에 반환하는 명단은 계속 복사본이다. 레이드는 입장·이탈 직후의 크기에 맞춰 새 명단을 한 번 할당한다. 기존 명단을 읽고 있던 스레드에는 그 시점의 참가자 순서가 남는다.

| 현재 스레드의 할당량 | 수정 전 | 수정 후 |
|---|---:|---:|
| 오림 4인 명단 검사 50,000회 합계 | 1,600,000 B | 0 B |
| 레이드 0명에서 추가 1인 입장 후 이탈 | 112 B | 72 B |
| 레이드 1명에서 같은 동작 | 120 B | 96 B |
| 레이드 8명에서 같은 동작 | 216 B | 152 B |
| 레이드 31명에서 같은 동작 | 536 B | 336 B |

오림은 공격 함정 위치가 없는 상태로 참가자를 확인하는 경로를 30,000회 예열했다. 레이드는 기존 캐릭터를 재사용하고 입장과 이탈을 한 쌍으로 2,500번씩 실행해 한 쌍의 평균을 구했다. 양쪽 모두 다섯 표본의 중앙값을 표시했다. [반복 실행 기록](logs/comparison.txt)에도 수치를 남겼다. 명단이 바뀌면 여전히 새 배열을 만들며, 레이드 개설 시 약한 참조 하나를 추가한다. 측정한 범위는 각 메서드를 실행한 스레드에 한정된다. 전체 서버에서의 절감량과 장기적인 누수 여부는 별도로 확인해야 한다.

## 검증 범위

- [컴파일](logs/build.txt)에서 양쪽 모두 소스 1,686개를 처리했고 [기존 경고](logs/compiler.txt)는 각 6개였다. [공개 API](logs/api.txt)의 타입 1,642개와 멤버 20,112개가 일치했다. 비교 검사에 사용한 최종 클래스 2,712개는 [독립 전체 빌드](logs/classes.txt)와 바이트 단위로 일치했다.
- [전후 비교](logs/comparison.txt)는 새 5종과 직전 저장·이벤트 검사 7종으로 구성했다. 각 테스트가 버전에 맞는 기대값을 확인하고 공통 PASS 행을 대조한다. 차이는 OBSERVATION 행으로 기록했다. 새 5종은 버전별 두 번씩 추가로 총 20개 JVM에서 실행했다. 반복 검사에서는 할당 바이트 수를 제외한 출력을 대조했다.
- [설정 파일 검사](logs/settings.txt)는 위 12종과 별도로 실행했다. 임시 디렉터리에 만든 파일만 사용했다.
- [기존 회귀 검사](logs/regression.txt)는 JVM 64회, 물약 36건, 명령 호출 112회와 타일 검사 3,665건을 포함한다. [독립 검증](logs/audit.txt)에서는 직전 보고서와 결과를 대조하고 14개 원본 결과의 SHA-256을 다시 계산했다.
- 맵과 ID 발급기는 검사 전용으로 격리했다. 운영 DB와 소켓, 실제 입장료 결제, 전체 던전 진행, 장시간 접속 부하는 시험하지 않았다. 오림 명단 검사는 던전 스레드의 시작을 대체했고 레이드 입장 검사는 순간이동과 포털 생성 지점을 대체했다. 게임 서버에 배포하지 않았다.

## 재현

Linux에서 JDK 21, Python 3.10 이상, Git, tar, Xvfb, xauth를 사용한다. 측정 환경은 Corretto 21.0.13.1이다. `JAVA_HOME`에 JDK 경로를 지정하고 저장소 이력을 포함해 복제한다. [외부 의존성 10개](sha256.txt)의 SHA-256을 확인한다. 파일 핸들 측정에는 Linux의 `/proc/self/fd`가 필요하다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/encounters-checks-20261213
test "$(git rev-parse HEAD:src)" = 97b9abe7192c46d7406450dd7348b64982e1414a
qa=reports/encounters
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
python3 -Bu "$qa/compare.py" "$results"
python3 -Bu "$qa/settings.py" "$results"
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -Bu "$qa/classes.py" "$results" "$regression"
python3 -Bu "$qa/audit.py" "$regression" regression-run.txt
```

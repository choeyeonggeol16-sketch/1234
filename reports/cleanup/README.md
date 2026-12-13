# Java 중복 로직과 주석·가져오기 정리

누적본 [b49d242](https://github.com/choeyeonggeol16-sketch/1234/commit/b49d2428043eb855955278a5c38c9e544e73c000)에서 시작했다. [최종 소스 6c4661b](https://github.com/choeyeonggeol16-sketch/1234/tree/6c4661b817f7bad05eacf66a9d97d87abffd629b/src)와 이 검증 브랜치의 `src`는 동일하다. 실행 로직을 바꾼 파일은 23개다. 최종 Java 파일 수는 1,697개로 유지했고 총 20,317행이 줄었다. 기존 설정·데이터 등 Java 외 170개 파일의 내용은 동일하다.

## 변경 내역

| 커밋 | 변경 |
| --- | --- |
| [975a0f6](https://github.com/choeyeonggeol16-sketch/1234/commit/975a0f6212783788c1be00e0288e5ef810881329) | 패킷 작성, 경로 탐색, 아이템 저장과 변경 판정, 함정과 스트림 초기화 등 17개 파일의 공통 로직을 추출했다. |
| [01efca6](https://github.com/choeyeonggeol16-sketch/1234/commit/01efca6637a9974ede06a8b730c790f0a30c7b8a) | Java 소스별 첫 줄 한글 설명만 남기고, 주석 처리한 코드와 본문 주석을 제거했다. 패키지 경로를 가져오기 선언으로 옮겼다. |
| [e568dec](https://github.com/choeyeonggeol16-sketch/1234/commit/e568dec403d4be66a500974029c33b4b5e90325a) · [6c4661b](https://github.com/choeyeonggeol16-sketch/1234/commit/6c4661b817f7bad05eacf66a9d97d87abffd629b) | 펫과 캐릭터의 SQL 바인딩, 지도 방향 판정, 아이템 속성 표시와 NPC 대화 분기를 6개 파일에서 추가 정리했다. 불필요해진 import도 제거했다. |

## 주석과 import 검증

- [소스 검사 결과](logs/format.txt)에서 모든 Java 파일의 첫 줄에 고유한 한글 설명이 있고 본문 주석은 0개다. 주석 정리 직전과 직후 문자열·문자 리터럴 131,602개의 원문과 순서를 대조했다. 두 시점의 소스를 같은 JDK로 `-g:none` 빌드한 결과 클래스 2,741개가 바이트 단위로 같았다. 이 비교에는 로직을 수정한 앞뒤 커밋을 섞지 않았다.
- 컴파일러가 해석한 타입을 기준으로 본문의 패키지 경로 1,768곳을 줄였다. 내부 타입명과 충돌한 네 곳은 `isISOControl`과 `doInfection` 메서드의 정적 import로 처리했다. 와일드카드 830건을 없애고 최종 import 16,547건을 확인했다. 파일 내 중복 선언은 0건이다. 켜기·끄기 안내 문자열과 설정 키는 그대로 뒀다.
- GPL 2 이상 82개와 GPL 3 이상 1개는 설명 옆에 버전·무보증·위치를 명시했다. [NOTICE.txt](../../src/NOTICE.txt)에 파일별 고지 원문을 연결해 두었다. 기존 고지와 대조할 때 줄 끝 공백만 제외했다.

## 중복 검사 범위

[검사 프로그램](Methods.java)은 Java 구문 트리에서 본문 최상위 문장이 4개 이상이거나 표준화한 본문이 200자 이상인 메서드와 생성자를 비교한다. 기준본에서 일치한 6쌍 중 5쌍을 통합했다. 최종 24,203개 본문에서 남은 한 쌍은 `RaidNpcSpawn.setBounds`와 `Rectangle.set`이다. 네 좌표의 대입 형태는 같지만 각 클래스의 서로 다른 필드를 갱신한다. 두 클래스의 상속과 필드 구조는 유지하고 레이드 내부의 생성자와 위치 변경 경로만 합쳤다.

부분적으로 반복되는 구간도 따로 검토했다. 패킷의 개별 필드 선언, 데이터 배열, 독립적인 호출 규약은 보존했다. 짧은 코드나 표현이 다른 유사 로직까지 모두 식별했다고 보장할 수는 없다.

## 동작 검증

| 검증 대상 | 확인한 결과 |
| --- | --- |
| [빌드](logs/build.txt) · [공개 선언](logs/api.txt) · [컴파일 경고](logs/compiler.txt) | 기준본과 최종본 모두 컴파일 성공. 공개 타입 1,651개, 공개 멤버 20,200개가 일치했다. 두 빌드에 기존 사용 중단 예정 API 경고가 각각 6건 있었다. |
| [직접 비교](logs/focus.txt) | 기준본에서 한 번 컴파일한 8개 테스트를 양쪽에 실행했다. 각 테스트의 표준 출력과 해시가 일치했다. |
| 패킷과 표시 | 프레임 413개, 거절된 쓰기 5건의 회수, 전송 시점과 예약 크기를 확인했다. 속성 표시 55,120건에서 속성값 범위와 공백을 포함한 원래 표시를 유지했다. |
| 이동과 지형 | 직선 이동 152,765건과 그래프 13개를 비교했다. 지형 262,144종, 경계·문·잘못된 방향을 포함한 통과 판정 2,278,970건이 독립 계산과 일치했다. 워밍업 후 측정한 반복 구간의 추가 할당은 0바이트였다. |
| 아이템과 펫 | 아이템 18개 변경 조건 및 SQL 22개 열, 펫 등록 21개와 중복 키 갱신 39개의 매개변수를 검증했다. 펫 저장 중 각 위치에서 오류가 발생하는 60가지 경우도 확인했다. |
| 기타 | 레이드 위치 지정 1만 건, 장비 조건 160조합, 함정 발동 순서, 스트림 재사용 500회를 확인했다. |
| [캐릭터 저장과 NPC 대화](logs/blocks.txt) | 정수 바인딩 30·6·9회 반복문을 펼치면 원래 파일과 일치한다. NPC 대화는 동일 분기가 유일한 호출부의 앞 단계에서 이미 처리되며 명령 문자열이 유지되는지 소스로 확인했다. |
| [기존 9종](logs/check.txt) | 아이템 생성·불러오기·상태 보유, 인벤토리, 생명체, 이벤트, AI, 버프 등을 양쪽 빌드에서 검사했다. 반복을 포함해 JVM 26회를 실행했다. |
| [회귀 시험](logs/regression.txt) · [독립 감사](logs/audit.txt) | 고정된 과거 기준 실행 10회와 최종본 54회를 합쳐 JVM 64회 통과. 기존 결과 14개 해시와 이번 양쪽 비교 12건도 검증했다. |
| [랭킹](logs/ranking.txt) · [클래스 비교](logs/classes.txt) | 시차를 바꾼 경우까지 랭킹 75프레임을 비교했고 별도 빌드로 얻은 최종 클래스 2,741개가 일치했다. |

시험은 격리된 JVM, 테스트 지도, H2와 송신 대역을 사용했다. 스킬 조건은 실제 시전 직전까지 검사했다. 캐릭터 저장 반복문과 NPC 대화의 중복 분기는 정적으로 대조했다. 운영 서버, 실사용 DB, 실제 접속자의 장시간 부하 환경에서는 실행하지 않았다. 측정한 할당량은 해당 반복 구간에 한정된다.

## 재현

Linux에서 Corretto 21.0.13.1, Python 3, Git, tar, Xvfb와 xauth를 사용했다. `JAVA_HOME`은 JDK 21 경로로 설정한다. 이 저장소의 검증 브랜치를 전체 이력과 함께 받은 뒤 루트에서 실행한다. 기존 테스트의 고정 커밋이 다른 브랜치에도 있어 모든 원격 브랜치 이력이 필요하다. [의존성 해시](sha256.txt)와 [소스 해시](logs/production.sha256)를 제공한다.

```bash
set -euo pipefail
git switch rkern/source-clean-checks-20261214
test "$(git rev-parse HEAD:src)" = 5dbd94681410745d78bce4f31b0da056ee478b23
qa=reports/cleanup
sha256sum -c "$qa/logs/production.sha256"
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/format_check.py"
python3 -Bu "$qa/blocks.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -B "$qa/api.py" "$results"
xvfb-run -a python3 -Bu "$qa/focus.py" "$results"
xvfb-run -a python3 -Bu "$qa/check.py" "$results" all
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -B "$qa/classes.py" "$results" "$regression"
python3 -B "$qa/audit.py" "$regression" regression-run.txt
xvfb-run -a python3 -B "$qa/ranking.py" "$results" "$regression"
```

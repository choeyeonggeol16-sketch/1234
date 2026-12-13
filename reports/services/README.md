# RKern 예약 공지와 생활 기능의 메모리 개선

[소스 c87ec72 내려받기](https://github.com/choeyeonggeol16-sketch/1234/archive/c87ec72053babeefc97db57ec874377c9dfdacb8.zip) · [f9bbd11 이후 8개 파일의 변경](https://github.com/choeyeonggeol16-sketch/1234/compare/f9bbd1154c30e08d0818d1b365d78fe8b8b88c21...c87ec72053babeefc97db57ec874377c9dfdacb8) · [수정 전](logs/before.txt) · [수정 후](logs/after.txt)

기존 설정을 유지하면 공지 4개가 종전대로 동작한다. 행사 기간에만 표시할 공지가 있을 때 [예시 파일](servermacro.example.tsv)의 두 열을 추가할 수 있다. 낚시 보상과 소모 규칙, 기억 장소의 슬롯 수와 패킷 형식, 우편과 퀘스트의 DB 형식은 유지했다. 던전 코드는 변경하지 않았다.

## 기간 지정 공지 사용법

[servermacro.example.tsv](servermacro.example.tsv)는 기본 공지 4개와 예시 행사 1개가 들어 있는 **검사용 파일**이다. 운영 중인 파일에 별도로 편집한 공지가 있다면 그 내용을 유지한 채 아래처럼 열만 추가한다.

1. `src/script/definitions/servermacro.tsv`의 `@columns` 끝에 탭으로 구분한 `startDate`, `endDate`를 함께 붙인다. 맨 위에 한글 항목 설명이 있으면 거기에도 두 열을 추가한다. `@keys`는 그대로 둔다.
2. 상시 공지에는 두 칸 모두 `0`을 넣는다. 기간 공지에는 **Unix 시각을 정수 초 단위**로 넣는다. 예시 파일의 `1893492000`부터 `1893499200`까지는 한국 시각 2030년 1월 1일 19시부터 21시 직전까지다.
3. 같은 번호의 기간 공지는 시작과 종료 시각, 반복 간격을 통일한다. `delay` 단위는 기존과 같은 초다. 예시의 1,800초 간격에서는 19시, 19시 30분, 20시, 20시 30분에 두 문구를 교대로 한 번씩 보낸다.
4. 변경한 서버 코드가 적용된 뒤 관리자 명령 `.리로드 매크로`로 갱신한다. 기존 네 열만 있는 파일도 계속 지원한다. 새 열 두 개가 모두 비어 있거나 둘 다 0이면 상시 공지로 처리한다.

시작 시각은 포함하고 종료 시각은 제외한다. 도중에 서버가 켜지면 다음 예정 시각을 기다린다. 실행이 늦어진 경우 밀린 회차를 한 번만 처리하고 원래 시간표를 따른다. 종료된 묶음은 메시지 목록과 함께 제외하며 마지막 묶음까지 끝나면 다음 타이머를 등록하지 않는다. 원본 TSV는 자동으로 지우지 않는다.

기존 공지는 경과 시간, 기간 지정 공지는 실제 시각을 사용한다. 두 종류를 각각 `reservation-announcements`와 `reservation-announcements-calendar`로 등록하고 한 번에 갱신한다. 각 종류 안에서 예정 시각과 번호 순서로 처리한다. 두 종류가 동시에 실행될 때의 상호 순서는 보장하지 않는다. 같은 정의를 다시 읽으면 남은 회차와 다음 문구를 이어 간다. 날짜 열 하나만 지정한 경우, 뒤집힌 기간, 범위 초과, 소수 입력과 같은 잘못된 설정은 거부하고 기존 공지를 유지한다.

## OFF 구현과 대조한 내용

제공된 `Open_LU4_L2OFF-main/L2Server/src`의 구현과 헤더를 참고했다. 아래 변경은 RKern의 자바 구현에 맞췄다. 외부 서버 원본 파일은 이 저장소에 포함하지 않았다.

| 참고한 파일과 동작 | RKern에 적용한 부분 | 팩에서 유지한 규칙 |
|---|---|---|
| `ReservationAnnounceTimer.cpp`의 기간 검사, 마지막 전송 시각 산정과 만료 제거 | 선택적 기간, 시작 기준의 반복 시각, 종료 후 목록 해제 | 기존 초 단위 간격과 한 회에 한 문구, 기존 전송 종류와 스케줄러 |
| `Fishing.cpp`와 `Fishing.h`의 `CFishingDB::FindFishingRod`, `CFishingRodInfo`, `CFishingDistributionInfo` | 낚싯대 정의에 보상 분포를 직접 연결하고 충전 확인에 앞서 찾은 정의를 사용 | 일반·특수 추첨 경계, 장비 교환과 미끼, 관리자 경험치표의 첫 일치 규칙 |
| `Post.cpp`의 `CPostInfoForUser::Clear`, 목록 수정과 잠금 | 목록을 무효화할 때 세 폴더 참조를 지우고 뒤늦은 읽기 결과의 재등록 방지 | 개인·혈맹·보관함 분리, 30초 캐시 판정, 송신 지연과 세션 구분 |
| `UserBookmark.cpp`의 `OnLoadList`, `_FindSlot`, `SendList` | 슬롯을 재구성하며 단축키를 한 번에 수집하고 표시 순서가 맞으면 정렬 생략 | 0부터 시작하는 최대 100개, 단축키 5개, 동일 단축키의 첫 항목 우선, MS949 형식 |
| `QuestManager.cpp`의 `GetQuest`, `User.h`의 `m_acceptedQuest`, `QuestData.h`의 `UserQuestProgress` | 이미 분리된 공용 정의와 사용자 진행도를 유지하고, 사용자별 배열에 RKern 전용 16비트 표현 추가 | 범위를 넘으면 기존 64비트 행으로 전환해 큰 ID와 음수 단계도 보존 |

단축키 비트 계산과 16비트 저장, 같은 경험치 구간의 병합은 이 팩의 데이터에 맞춘 최적화다.

## 재현한 효과

| 조건 | f9bbd11 | c87ec72 |
|---|---:|---:|
| [우편함](tests/PostServiceCheck.java) 세 폴더를 무효화한 직후 캐시에 남은 헤더 | 140개 | 0개 |
| 빈 우편함 생성 1회당 할당 | 64 B | 48 B |
| [기억 장소](tests/BookmarkServiceCheck.java) 100개 로드 시 단축키 값 조회 | 700회 | 100회 |
| 기억 장소 100개 목록 전송 1회당 할당 | 55,328 B | 9,800 B |
| [퀘스트](tests/QuestServiceCheck.java) 기본 ID 38개의 배열 데이터 | 304 B | 76 B |
| 기본 퀘스트 38개를 한 번에 반영할 때의 할당 | 320 B | 96 B |
| 범위를 벗어난 단계가 포함된 같은 크기 퀘스트 목록을 한 번에 반영할 때의 할당 | 320 B | 320 B |
| [낚시](tests/FishServiceCheck.java) 보상 분포가 사용하는 정수 칸 | 138개 | 92개 |
| 경험치표의 메모리 내 구간 | 84개 | 35개 |

- **우편**은 기존에도 30초가 지나면 해당 목록을 다시 쓰지 않았지만, 무효화 후에도 헤더가 다음 조회까지 남아 있었다. 목록을 게시하는 구간과 비우는 구간만 같은 잠금 안에 뒀다. 동시 무효화 2만 회와 이전 데이터 게시 시도 1만 회를 확인했다. 대기 중인 응답이 자체 보유한 참조는 이 수치에서 제외했다.
- **기억 장소**는 두 정렬 조건에서 0~100개 목록의 패킷 202개를 대조했다. 단축키 중복·누락, 재배치, 길이와 인코딩 경계, 전송 실패도 검사했다. 전송당 할당은 약 82.3% 줄었다. 길이 계산과 쓰기에서 이름을 두 번 인코딩하므로 CPU 비용은 별도 확인이 필요하다.
- **퀘스트**는 ID 1~255와 단계 0~255를 작은 배열로 보관한다. 목록에 큰 ID나 음수 단계 등이 하나라도 있으면 처음부터 큰 배열을 만들며, 접속 중 그런 값이 추가되면 한 번 확장한다. 중복·잘못된 입력, 완료·초기화, 무작위 진행도 변경 2만 회를 확인했다.
- **낚시**는 낚싯대 10종에 보상표 8개를 연결했다. 일반 추첨 입력 10만 건과 특수 입력 1만 5천 건, 종류와 레벨 650쌍에서 결과 해시가 전후 일치했다. 인접한 경험치 계수가 모두 같고 구간이 끊김 없이 이어질 때만 합친다. 입력 순서, 중첩과 공백, 재로딩 실패도 검사했다.
- **[기간 지정 공지](tests/AnnounceServiceCheck.java)**는 시작·종료 경계, 늦은 실행, 재시작 시각, 동일 설정 재로딩, 두 시계의 분리와 잘못된 설정 7종을 검사했다. 예시의 4회 실행 순서와 종료 후 남은 예약 묶음이 0개인 것도 확인했다. 시간과 순서는 실제 이벤트 메서드에 모의 시각을 전달해 검증했다.

할당량은 Corretto 21.0.13.1의 스레드 할당 카운터에서 측정했다. 우편함 생성은 예열 5천 회 후 1만 회 평균, 기억 장소 전송은 예열 500회 후 1천 회 평균이며 모의 소켓의 복사를 포함한다. 퀘스트 목록은 2,048회씩 두 차례 예열하고 5회에 걸친 회당 평균의 중앙값을 썼다. 보상표 칸 수와 배열 내용의 크기는 객체 전체 크기를 나타내지 않는다. 서버 전체 메모리나 장시간 가동 시 누수율로 환산할 수 없다.

## 검사 범위와 한계

- [JDK 21 컴파일](logs/build.txt)에서 수정 전과 후 각각 자바 소스 1,686개를 처리했다. [기존 경고](logs/compiler.txt)는 각 6건이다. 수정 전 결과는 동일한 기준 소스 및 검사 환경 아카이브를 확인한 뒤 재사용했다. 최종 클래스 2,714개는 [별도 빌드](logs/classes.txt)와 바이트 단위로 일치했다. [공개 선언 비교](logs/api.txt)에서는 타입 1,642개와 멤버 20,113개가 동일했다.
- [전후 비교 16종](logs/comparison.txt)은 신규 5종, 직전 커뮤니티 검사 6종, 저장 검사 5종으로 구성했다. 버전별 기대값을 검사한 뒤 공통 PASS 행을 비교했다. 변경된 수치와 추가 기능은 OBSERVATION 행에서 확인할 수 있다. 신규 5종은 각 버전에서 두 차례 더 실행해 20개 JVM에서 반복 검사했다. 반복 검사에서 할당량 숫자는 달라질 수 있다. [파티 배열 및 시야 검사](logs/slots.txt)도 별도로 실행했다.
- [기존 회귀 검사](logs/regression.txt)는 JVM 64회, 물약 36건, 명령 호출 112회와 타일 검사 3,665건을 포함한다. [검증 기록](logs/audit.txt)은 직전 보고서 결과와 대조한 내용 및 기존 출력 14개의 SHA-256을 담고 있다.
- 맵과 ID 발급기를 검사 전용으로 대체했다. 기억 장소와 기존 친구·보스 알림 검사는 모의 소켓을 썼다. 운영 DB, 실제 클라이언트의 공지 수신, 낚시 시작부터 아이템 지급·저장까지의 전체 과정과 장시간 부하는 검증하지 않았다. 운영 서버에 배포하지 않았다.

## 재현 방법

Linux에서 JDK 21, Python 3.10 이상, Git, tar, Xvfb와 xauth를 사용한다. `JAVA_HOME`에 JDK를 지정한다. 이전 버전의 고정된 테스트를 가져오기 위해 Git 이력을 포함해 복제한다. [외부 의존성 10개](sha256.txt)의 SHA-256을 확인한다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/off-services-checks-20261213
test "$(git rev-parse HEAD:src)" = efbbf7935128c39a090b7261c8c2c6380e757b6c
qa=reports/services
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
xvfb-run -a python3 -Bu "$qa/compare.py" "$results"
xvfb-run -a python3 -Bu "$qa/slots.py" "$results"
JOBS=2 JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -XX:+UseSerialGC" xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -Bu "$qa/classes.py" "$results" "$regression"
python3 -Bu "$qa/audit.py" "$regression" regression-run.txt
```

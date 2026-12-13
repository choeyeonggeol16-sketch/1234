# RKern 상점·친구·파티·혈맹 메모리와 접속 종료 처리

[소스 f9bbd11 내려받기](https://github.com/choeyeonggeol16-sketch/1234/archive/f9bbd1154c30e08d0818d1b365d78fe8b8b88c21.zip) · [b448e81 이후 자바 파일 9개 변경](https://github.com/choeyeonggeol16-sketch/1234/compare/b448e81d58de8a31f2241eabdd48eeaf0b29135f...f9bbd1154c30e08d0818d1b365d78fe8b8b88c21) · [수정 전 기록](logs/before.txt) · [수정 후 기록](logs/after.txt)

이번 범위에서 확인한 문제는 **필요가 끝난 객체 참조가 남는 경우**와 **같은 결과를 만들면서 임시 메모리를 반복 할당하는 경우**로 나뉜다. 운영 서버의 힙이 끝없이 늘어나는 현상이나 서버 전체 메모리 절감률은 확인하지 않았다. 던전 로직과 설정은 변경하지 않았다.

## 참조가 남는 상황을 재현한 결과

| 검사 | 수정 전 | 수정 후 |
|---|---|---|
| [일반 파티 생성](tests/GroupLiveCheck.java) 도중 초대자가 로그아웃 | 상대방의 파티 명단에 초대자 1명 잔류 | 파티 생성을 취소하고 양측 연결과 기존 분배 방식 복구 |
| [채팅 파티 가입](tests/GroupLiveCheck.java) 도중 접속 종료 | 기존 2명 외에 로그아웃한 1명 잔류 | 기존 2명과 파티장 유지 |
| [관리자 화면 갱신](tests/LogoutLiveCheck.java) 지연 | 로그아웃 알림 2건 모두 캐릭터 객체 참조 | 두 알림 모두 이름 문자열만 보관 |
| [보스 이동 알림](tests/OfferLiveCheck.java) 무응답 | 기한이 지난 뒤에도 다음 주기 검사에서 알림 1개 잔류 | 검사 후 0개, 기한 안의 알림 유지 |

- 가입 검사는 파티 API를 직접 호출하고 캐릭터에 파티를 기록하기 직전 실제 로그아웃 시작 처리를 실행했다. 일반 초대 응답에는 별도 사후 검사가 있다. 실제 플레이 중 발생 빈도는 측정하지 않았다. 응답자가 중간에 로그아웃한 경우에도 양측 연결이 비어 있는지 검사했다.
- 관리 화면 검사는 `quitGame()`의 실제 Swing 이벤트를 보류하고 그 안에 저장된 객체를 확인했다. 정상 처리와 대기 중 이름이 바뀌는 경우 모두 화면 인원수와 삭제 대상을 검사했다. 이벤트를 등록한 직후 검사를 멈춰 저장 작업은 실행하지 않았다.
- 보스 알림은 캐릭터당 최대 하나다. 기존 10초 유효기간을 유지하고 캐릭터의 기존 주기 작업에서 만료된 참조를 지운다. 기본 주기는 666ms이고 실제 해제 시간은 작업 지연에 따라 달라진다. 타이머를 추가하지 않았다. 만료 처리 직전에 새 알림이 들어오더라도 기존 알림만 지울 수 있다. 새 알림을 등록하는 도중 기존 알림이 사라지면 세션과 수신 조건을 다시 확인한 뒤 빈 자리에 한 번만 재시도한다. 검사에서는 만료 시각을 직접 설정해 주기 처리, 교체 순서, 수신 해제, 세션 변경을 재현했다.

## 요청을 처리하는 동안의 임시 할당량

| 검사 조건 | 수정 전 | 수정 후 | 감소율 |
|---|---:|---:|---:|
| [친구 128명](tests/FriendLiveCheck.java) 목록 전송 1회 | 60,376 B | 4,960 B | 91.8% |
| [혈맹원 128명 중 2명 접속](tests/PledgeLiveCheck.java) 명단 조회 1회 | 552 B | 40 B | 92.8% |
| [상점 검색](tests/MarketLiveCheck.java) 첫 페이지 1회 | 656 B | 352 B | 46.3% |
| 같은 검색 10페이지 1회 | 4,168 B | 1,848 B | 55.7% |
| [8인 파티](tests/GroupLiveCheck.java) 파티장 변경 2,000회 합계 | 1,424,000 B | 1,184,000 B | 16.9% |

JDK 21의 스레드 할당 카운터를 사용했다. 수치는 첫 비교 실행에서 측정한 값이며, 가비지 컬렉션 뒤 남은 힙 크기와는 다르다. [반복 실행 기록](logs/comparison.txt)에는 추가 측정값도 있다.

- **친구 목록**은 ID로 이미 찾은 위치에서 이름을 갱신한다. 전송할 때 이름마다 별도 바이트 배열을 만드는 대신 인코더의 기존 임시 공간을 쓴다. 전송 길이 계산과 쓰기에 인코딩을 두 번 하므로 CPU 시간 개선은 단정할 수 없다. 빈 목록, 한글, 한자, 이모지, 잘못된 유니코드, 255·256바이트 이름과 전송 실패 처리를 대조했다. 측정값은 예열 500회 뒤 1,000회 평균으로 모의 소켓의 복사 비용도 포함한다.
- **혈맹**은 접속 후보 수를 초기 배열 크기에만 쓴다. 도중에 접속자가 늘어나면 공간을 늘리고 원래 명단 순서와 멤버 검증을 유지한다. 4,096회 조회를 한 묶음으로 측정해 5회 중앙값을 회당 값으로 환산했다. 전원이 접속한 혈맹에는 같은 감소율을 적용할 수 없다.
- **상점 검색**은 3만 건 상한을 기존 순서대로 먼저 적용한다. NPC 매물을 갱신할 때 정렬해 두고 조회 시 개인상점 매물과 합친다. 갱신 비용이 늘어날 수 있다. 개인 매물 196개와 NPC 매물 1,024개를 넣고 검색한 뒤 개인상점을 닫은 경우도 검사했다. 검색어·유형·페이지와 두 가지 정렬 경로를 조합한 JSON 480개의 SHA-256이 전후 일치했다. 표에는 JSON 직렬화 이전 검색 호출만 포함했다. 예열 후 400회씩 3회 중 최소값을 사용했다.
- **파티**는 파티장만 달라질 때 기존 파티원 배열과 읽기 전용 목록을 재사용한다. 20회 변경 중 확인된 배열과 목록은 각각 21개에서 1개가 됐다. 파티장 변경 자체는 새로운 명단 객체로 구분하며, 실제 탈퇴와 재가입은 새 자리를 부여한다. 할당량은 예열 4,000회 후 5회 중앙값이다.

## 검증 범위

- [빌드](logs/build.txt)에서 수정 전후 각각 자바 소스 1,686개를 컴파일했다. [경고](logs/compiler.txt)는 양쪽 모두 6건이다. [공개 선언 비교](logs/api.txt)에서 타입 1,642개와 기존 멤버 20,112개가 유지됐고 `BossTeleportInvites.expirePending(User)` 한 개만 추가됐다. [독립 빌드 결과](logs/classes.txt)는 최종 클래스 파일 2,712개가 바이트 단위로 일치했다.
- [전후 비교 11종](logs/comparison.txt)은 새 검사 6종과 이전 저장 검사 5종이다. 버전별로 예상 결과를 검사한 뒤 공통 PASS 행을 대조했다. 변경된 동작과 수치는 OBSERVATION 행에서 볼 수 있다. 새 6종은 각 버전에서 두 번씩 더 실행해 JVM 24회에서 할당량 수치를 제외한 결과를 다시 대조했다. 비교 실행은 JVM 옵션 `-XX:TieredStopAtLevel=1`을 사용했다.
- [독립 파티 검사](logs/slots.txt)는 이전 전투 검사에서 파티 표식, 탈퇴 후 자리 이동, 재가입, 세션 교체와 시야 확인 중 멤버 변경 등을 다시 실행했다.
- [기존 회귀 검사](logs/regression.txt)는 JVM 64회와 별도의 물약 36건, 명령 호출 112회, 타일 검사 3,665건을 포함한다. [독립 검증](logs/audit.txt)에서 직전 보고서의 결과와 비교하고 원본 출력 14개의 SHA-256을 다시 계산했다.
- 검사에는 전용 맵과 ID 발급기를 사용했다. 친구와 보스 알림은 [모의 소켓](tests/wire/CUserSocket.java)을 사용하며 다른 검사에는 이 소켓을 넣지 않았다. 운영 DB, 실제 클라이언트 연결, 서버 장시간 부하 및 보스 이동 전체 과정은 시험하지 않았다. 운영 서버에 배포하지 않았다.

## 재현

Linux에 JDK 21, Python 3.10 이상, Git, tar, Xvfb와 xauth를 준비한다. 이번 측정은 Corretto 21.0.13.1에서 실행했다. `JAVA_HOME`에 JDK 경로를 지정한다. 이전 검사와 기준 소스를 가져올 수 있도록 전체 Git 이력을 포함해 복제한다. [외부 라이브러리 10개](sha256.txt)는 사용 전에 SHA-256을 확인한다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/community-checks-20261213
test "$(git rev-parse HEAD:src)" = 6896f063a5791192e464266f5ecdc26e3a349f00
qa=reports/community
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -Bu "$qa/api.py" "$results"
xvfb-run -a python3 -Bu "$qa/compare.py" "$results"
xvfb-run -a python3 -Bu "$qa/slots.py" "$results"
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -Bu "$qa/classes.py" "$results" "$regression"
python3 -Bu "$qa/audit.py" "$regression" regression-run.txt
```

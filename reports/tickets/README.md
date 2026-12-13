# 투견 티켓 메모리와 부팅 시 아이템 보존 검증

2026-12-14 · [비교 기준 2a08eb1](https://github.com/choeyeonggeol16-sketch/1234/commit/2a08eb1c04aa4fd74983372ec492816f039d3685) → [수정본 c01474d](https://github.com/choeyeonggeol16-sketch/1234/commit/c01474d16cd6af990ffcbde46c15dd25d0a58684) · [소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/c01474d16cd6af990ffcbde46c15dd25d0a58684.zip)

투견 경기를 8,000번 취소한 뒤 **미판매 티켓 24,000장의 원본 템플릿과 이름이 모두 회수됐다.** 부팅 순서대로 경주표를 정리하고 투견표를 복원했을 때 6개 저장 위치의 표본이 모두 남았다. 기존 매니저 창은 변경하지 않았다. 운영 서버와 운영 DB에는 접속하지 않았다.

## 메모리 측정

[실행별 로그](logs/retention.txt) · [회차 생성·취소](tests/TicketCancelCheck.java) · [직접 발급](tests/TicketRetentionCheck.java)

| 2코너 4,000회와 4코너 4,000회 취소 | 기준본 | 수정본 |
| --- | ---: | ---: |
| 전체 아이템 색인 수 | 6,185 → 30,185 | 6,185 → 6,185 |
| 기타 아이템 색인 수 | 4,418 → 28,418 | 4,418 → 4,418 |
| GC 뒤 회수한 템플릿 / 이름 | 0 / 0 | 24,000 / 24,000 |
| 같은 세션의 전체 ID 재조회 성공 | 24,000 | 24,000 |
| 전체 조회 후 남은 템플릿 | 24,000 | 128 |
| 아이템 리로드 후 다시 전부 조회했을 때 남은 템플릿 | 24,000 | 128 |
| 취소 후 재조회 전 힙 증감 중앙값 | +8,720,144 B | −3,872 B |

JDK 21, Serial GC, 최소 힙 256 MiB, 최대 힙 512 MiB에서 전후 각 3회씩 별도 JVM으로 측정했다. 측정용 약한 참조 목록은 시작 전에 할당했다. GC를 2회 요청한 뒤 원본 참조의 회수 여부와 힙 사용량을 확인했다. 수 KiB의 음수는 측정 변동 범위다. 같은 템플릿을 두 색인에서 참조했으므로 참조 48,000개를 객체 48,000개로 세지 않았다.

직접 등록만 24,000번 하고 회차를 종료하지 않은 별도 시험에서는 힙 증감이 +7,450,424 B에서 +1,877,152 B로 줄었다. 이름은 조회를 위해 남고 템플릿은 24,000개 모두 회수됐다. 이 시험에서는 이름과 복사 속성, 중복 등록, 이미 지급된 아이템의 독립성도 검사했다.

## 동작과 호환성

- `CObjectDB.ItemData`에서 동적 투견표를 정적 맵 두 곳에 추가하던 쓰기를 제거했다. `CDogFightTickets`는 진행 중인 코너와 판매한 번호의 이름을 보관하고 템플릿은 약하게 참조한다. 종료·취소 시 미판매 코너의 이름을 해제한다. 이후 그 번호의 조회에는 기존 리로드용 일반명인 `#N회차 투견티켓`을 쓴다. 실제 4코너 경기의 회차와 일반명의 번호는 다를 수 있다.
- `DogFightTicketIdManager`는 이번 부팅의 발급 구간과 과거 보유 번호 집합으로 복원 여부를 판별한다. 일반명으로 복원한 템플릿 캐시는 세대별 128칸이다. 같은 세션에서 팔린 번호별 이름은 리로드까지 유지하며, 당첨 이력과 실제 보유 아이템은 별도로 남는다. 이들 전체에 128개 제한을 적용하지 않는다.
- 전체 정적 목록과 필터 열거에 투견표가 섞이지 않는다. 번호별 조회는 `GetItem`, `getTemplate`, `findItemId(int)`, `findItemIdByName(int)`를 쓴다. 구형 수동 등록 번호도 검증했다.
- 24,000개 발급 후 두 번 리로드한 시험에서 매번 두 정적 맵에 각각 추가되던 24,009개가 0개로 줄었다. 새 카탈로그 공개 직후 보유 번호 갱신 전의 표본 조회는 0/5에서 5/5로 바뀌었다. 새로 부팅하면 일괄 발급한 24,000개 중 저장된 2개만 복원됐다.
- 버그베어 경주표는 8,000,001부터 11,999,999까지 발급한다. 일반 아이템 번호를 건너뛴다. 한 경기분인 20개가 모자라면 재시작까지 신규 경주를 중지한다. 투견표는 12,000,000부터 발급하며 단건·일괄 모두 일반 아이템 번호 30,001,111을 건너뛰었다.
- 부팅 시 기존 5개 테이블에서 경주표를 정리하되 정적 정의와 투견 대역을 제외한다. 특수창고는 기존처럼 경주표 삭제 대상에서 제외한다. 투견표 복원은 특수창고를 포함한 6개 테이블을 읽는다. 과거 삭제된 행을 복구하거나 구버전에서 이미 같은 ID로 발급한 표를 구별하는 마이그레이션은 포함하지 않는다.

[호환성 로그](logs/compat.txt) · [시나리오 코드](tests/DogFightCompatibilityCheck.java)

| 검증 항목 | 기준본 | 수정본 |
| --- | ---: | ---: |
| 경주표 정리 후 투견표 보존과 조회 | 1/6 | 6/6 |
| 정적 아이템 4종을 6곳에 저장한 표본 보존 | 4/24 | 24/24 |
| 3장 구매 비용 / 정산 지급 | 1,500 / 2,634 | 1,500 / 2,634 |
| 과거 당첨 3장과 낙첨 2장 정산 / 중복 지급 | 2,628 / 0 | 2,628 / 0 |

구매 시험은 실제 구매·회차 정산·판매 메서드를 호출한다. 인벤토리 저장과 알림을 격리하고 구매 시험에서만 [동기식 CacheD 대역](tests/CacheD.java)을 사용했다. H2가 지원하지 않는 이력 저장문 한 개는 같은 매개변수 순서의 `REPLACE VALUES`로 변환했다. 비동기 저장 순서나 운영 MySQL의 잠금 시간은 측정하지 않았다.

## 지연과 실패 시험

[격리 시험 코드](tests/TicketIsolationCheck.java) · [결과](logs/isolation.txt)

- 기존 정리 범위에 든 실제 정적 아이템 109종을 6개 저장 위치에 넣었다. 수정 후 654행 모두 보존됐다.
- 갱신 스레드의 DB 연결 획득을 멈춘 상태에서 4개 스레드가 `GetItem`을 500,000번 호출했다. 추가 연결 요청은 0건이었다. 한 테이블을 사용할 수 없을 때 직전 보유 번호 집합을 유지했고, 복구 후 변경분을 반영했다. 첫 부팅 때는 이전 집합이 없어 읽을 수 있는 테이블만 반영한다.
- 다음 번호 저장을 실패시켰을 때 단건과 일괄 모두 번호를 공개하지 않았고, 회차도 증가하지 않았다. 30초 이상의 지연을 둔 재시도 타이머가 등록되고 취소되는지 확인했다. 복구 후 발급을 직접 호출해 직전 번호부터 이어지는지 검사했다. 부팅 때부터 번호를 읽을 수 없다면 발급을 중지한다.
- 결제 완료와 회차 종료의 두 순서, 이전 등록의 뒤늦은 해제도 검사했다. [별도 구매 거절·병합 결과](logs/ticket-refusals.txt)에서 각각 200회 후 남은 월드 객체는 0개였다.

## 빌드와 재현

[빌드](logs/build.txt) · [경고](logs/compiler.txt) · [테스트 컴파일](logs/compile.txt) · [API](logs/api.txt) · [클래스 비교](logs/classes.txt) · [회귀 로그](logs/regression.txt) · [교차 검증](logs/audit.txt) · [랭킹 패킷](logs/ranking.txt)

수정 전후 각각 Java 1,696개를 컴파일했다. 기존 경고는 양쪽 모두 6개다. 공개 타입 1,648개와 멤버 20,170개가 유지됐다. 수정본을 독립적으로 두 번 컴파일한 클래스 2,736개의 해시가 일치했다. 티켓 전용 25회와 기존 회귀 64회가 통과했다. 회귀 검증은 고정된 과거 기준본 10회와 수정본 54회로 구성하며, 티켓 전용 전후 비교의 기준은 `2a08eb1`이다.

Linux, JDK 21, Python 3, Git, tar, Xvfb, xauth가 필요하다. `JAVA_HOME`에 JDK 경로를 지정하고 이력과 QA 브랜치를 받을 수 있는 계정으로 실행한다. [의존성 해시](sha256.txt)와 [변경 파일 해시](logs/production.sha256)를 확인한다.

```bash
set -eo pipefail
git clone https://github.com/choeyeonggeol16-sketch/1234.git rkern-test
cd rkern-test
git switch rkern/off-tickets-checks-20261214
test "$(git rev-parse HEAD:src)" = a1003da74277d98c0cd37bddf0808bb92b594d85
qa=reports/tickets
sha256sum -c "$qa/logs/production.sha256"
python3 -B "$qa/fetch.py"
python3 -Bu "$qa/build.py" | tee build-run.txt
results=$(awk '/^Results / {print $2}' build-run.txt)
python3 -B "$qa/api.py" "$results"
xvfb-run -a python3 -Bu "$qa/check.py" "$results" all
JOBS=2 xvfb-run -a python3 -Bu "$qa/regression.py" | tee regression-run.txt
regression=$(awk '/^Results / {print $2}' regression-run.txt)
python3 -B "$qa/classes.py" "$results" "$regression"
python3 -B "$qa/audit.py" "$regression" regression-run.txt
xvfb-run -a python3 -B "$qa/ranking.py" "$results" "$regression"
```

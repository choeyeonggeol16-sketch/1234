# RKern · L1 타입 전환과 중복 정리

[소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/2b732e77904ddfcd9720014bbbd6ae0a92c6151d.zip) · [전체 변경](https://github.com/choeyeonggeol16-sketch/1234/compare/c5e07130bcdd2141901469e5b542c8dbeee865b9...2b732e77904ddfcd9720014bbbd6ae0a92c6151d) · [이름 변경표](types.tsv) · [통합된 클래스](merged.tsv) · [실행 결과](logs/verify.txt)

이전 RKern 작업본 `c5e0713`에서 출발해 `2b732e7`로 정리했다. **서버 소스에 `L1`으로 시작하는 Java 타입과 대소문자만 다른 중복 파일명은 모두 0개다.** 소스 브랜치 `rkern/off-features-20261213`에는 `src/`만 들어 있다. 검증 브랜치 `rkern/off-features-checks-20261213`에는 같은 소스와 이 보고서가 들어 있다. `main`과는 별도다.

## 적용 전에 확인할 사항

- JDK 21로 기존 빌드 출력을 비운 뒤 전체를 다시 컴파일한다. 예전 클래스 이름을 참조하는 외부 플러그인은 변경표를 적용해 다시 빌드한다. 구형 클래스 파일과 Java 객체 직렬화 데이터의 호환성은 확인하지 않았다.
- `l1j` 패키지 경로, `l1j.server.swing.chocco` 실행 진입점, 기존 맵 캐시 식별자와 저작자 표기는 유지했다. 구형 NPC·트랩 설정을 읽는 문자열에도 예전 이름이 일부 남아 있다.
- DB 스키마 변경은 없다. 데이터 파일은 [npc.tsv](../../src/script/definitions/npc.tsv) 5,000행과 [trap.tsv](../../src/script/definitions/trap.tsv) 83행의 구현 이름 열만 바꿨다. 나머지 열과 행 순서는 원본과 같다. 구형 정의와 새 정의의 ID별 분류 결과가 일치했다.
- 실서버와 실제 게임 클라이언트로 접속하거나 운영 DB에 쓰지 않았다. 적용 전 별도 환경에서 로그인, 맵 이동, 창고 수령과 파티 모집을 확인하는 편이 좋다.

## 이름과 역할

사용자가 제공한 OFF 서버 자료에서 역할이 맞는 이름을 참고했다. RKern 고유 기능은 역할을 나타내는 이름을 붙였다. 아래의 모든 이름이 OFF 원본과 일대일로 대응하는 것은 아니다.

| 기존 타입 | 적용 타입 | 역할 |
| --- | --- | --- |
| `L1PcInstance` | `User` | 플레이어 |
| `L1Character` | `CCreature` | 플레이어와 NPC의 공통 기반 |
| `L1NpcInstance` / `L1Npc` | `CNPC` / `CNPCClassConst` | 월드 NPC와 정의 데이터 |
| `L1ItemInstance` / `L1Item` | `CItem` / `CItemConstInfo` | 보유 아이템과 정의 데이터 |
| `L1MonsterInstance` / `L1Clan` | `CMonster` / `CPledge` | 몬스터와 혈맹 |
| `L1Type` | `CObjectType` | 객체 종류 비트 마스크 |

기존 `L1*.java` 155개 중 137개는 이름을 바꿨고 18개는 카드 처리에 통합했다. 별도 파일이 없던 `L1NullMap`, `L1ShopSellOrder`까지 합해 타입 157개를 정리했다. [이름 변경표](types.tsv)는 패키지별 총 150건으로, 이 중 139건이 `L1` 타입이다. 나머지에는 기존 `CItem`, `User` 등과 충돌하던 타입, `GameL1TowerInstance`가 포함된다. [통합표](merged.tsv)는 개별 파일이 사라진 28건의 이전 이름과 담당 클래스를 기록한다.

객체 종류를 읽는 `getL1Type()`은 `getObjectTypeMask()`로, `L1Type.L1TYPE_PC` 같은 상수는 `CObjectType.PC` 형태로 바꿨다. 이전 `NeigeCard` 계열의 진입점은 `CCardCollectSystem`으로 모였다. [공개 멤버 검사](api_check.py)는 통합표의 28건을 제외한 파일 1,669개에서 이름을 대응시킨 기존 공개 선언 17,769건이 존재하는지 확인한다. 중첩 타입 전체나 외부 바이너리 호환성을 검사하는 도구는 아니다.

## 중복 검사 결과

| 검사 범위 | 기존 | 적용 |
| --- | ---: | ---: |
| Java 파일 | 1,697 | 1,684 |
| 선언 이름이 `L1`으로 시작하는 타입 | 157 | 0 |
| 대소문자를 구분하지 않은 동일 Java 파일명 묶음 | 8 | 0 |
| 본문이 같고 300자 이상인 메서드 묶음 | 33 | 0 |
| 본문이 같고 120자 이상인 메서드 묶음 | 98 | 3 |

[SourceAudit.java](SourceAudit.java)가 JDK 21 구문 트리의 메서드 및 생성자 본문을 문자열로 변환해 비교한다. 120자 집계에 300자 집계가 포함된다. 메서드 비교에서만 내장 리소스인 `AppCenterPackedAssets*`와 `AppCenterAssets.java`를 제외했다. 이름이 다르거나 일부만 같은 로직, 120자 미만 본문까지 전부 가려낼 수는 없다.

[남은 세 묶음](logs/short-new.log)에서 텔레포트 결과 변환은 업적과 도감의 서로 다른 열거형을 반환한다. 랭킹의 `prepareRead`는 강화와 킬 랭킹 각각의 데이터 객체를 만들고 같은 전송 코드에 넘긴다. 두 창고의 `present`는 같은 방식으로 대상을 고르지만 쓰는 테이블과 지급 규칙이 다르다. 이 진입점들은 각각 유지했다.

[기존 120자 목록](logs/short-old.log) · [적용 120자 목록](logs/short-new.log) · [기존 300자 목록](logs/audit-old.log) · [적용 300자 목록](logs/audit-new.log)

## 게임에서 달라지는 부분

[파티 모집](../../src/l1j/server/server/model/CPartyRoomRegistry.java)은 기존 파티 초대와 별개로 모집자를 찾는 게시판이다. 혼자이거나 빈자리가 있는 파티의 파티장이 글 한 개를 등록할 수 있다. 등록·갱신 때 전체 채팅 조건을 확인하고 조회 시 차단 목록을 적용한다. 귓속말과 파티 초대는 기존 방식대로 진행한다.

| 명령 | 동작 |
| --- | --- |
| `.파티모집 40 60 용의 계곡` | 40~60레벨 모집. 허용 범위는 1~99이고 제목은 40자까지다. |
| `.파티모집 갱신` / `.파티모집 취소` | 최신순 첫 자리에 올리며 유효 시간 연장 / 즉시 삭제 |
| `.파티찾기` | 현재 레벨에 맞는 글을 최신순으로 15개씩 표시 |
| `.파티찾기 전체 1 용의` | 레벨 제한 없이 제목과 모집자 이름에서 검색해 1쪽 표시 |

유효 시간은 마지막 등록·갱신 후 10분이다. 만료된 글은 다음 게시판 작업에서 정리하며 로그아웃 시 해당 접속의 글을 지운다. 글에는 플레이어·파티 객체를 보관하지 않는다. 서버 재시작 시 글은 사라진다. [파티 검사 기록](logs/PartyBoardTest.txt)에는 운영자 권한 두 단계와 일반 이용자 명령 경로, 파티장 변경, 재접속, 4개 스레드의 2,400회 작업 결과가 있다.

## 검증 결과

두 소스를 별도 폴더에서 새로 빌드했다. [기준판](logs/build-before.txt)과 [적용판](logs/build-after.txt) 모두 오류 0건, 기존 API 사용 중단 경고 6건이다. [통합 검사](logs/verify.txt)는 기준판 10회와 적용판 54회, 총 **64회 JVM 실행**을 통과했다. 별도로 실행한 [보조 검사 3종](logs/extra.txt)도 통과했다.

| 대상 | 결과 |
| --- | --- |
| [NPC·트랩](logs/CatalogEquivalence.txt) | NPC 36종과 트랩 7종의 ID별 분류가 같았다. 구형 이름과 예외적인 대체 처리도 확인했다. |
| [카드](logs/CardCheck.txt) | 관련 Java 파일을 29개에서 9개로 정리했다. 5,488개 사례에서 추첨, 선택, 지급, 알림 순서 등 기록이 바이트 단위로 일치했다. |
| [아이템 사용](logs/RouteCheck.txt) | 4개 분기 클래스를 통합했다. 634개 ID와 14개 조건 조합, 총 8,876건의 호출 기록이 같았다. |
| [정의 로더](logs/RowsCheck.txt) | 25쌍에서 110,070건을 DB와 TSV 두 방식으로 각각 읽었다. 버전당 220,140회 호출과 SQL 오류 48건에서 결과가 같았다. 던전 좌표 2건은 합성했다. |
| [출석·도감](logs/RewardRows.txt) | 실제 87행과 없는 아이템 1건, SQL 예외 11건의 처리와 출력 바이트가 일치했다. 로그의 없는 아이템 경고는 이 입력에서 나온다. |
| [화면 데이터](logs/PacketCheck.txt) | 18종 메시지 1,507건, 캐시 5건, 연금술과 제작 목록 8건의 출력 총 52,123바이트가 같았다. |
| [스탯·탐](logs/WindowCheck.txt) · [랭킹](logs/RankingTest.txt) | 스탯 1,260건, 탐 50건, 세 시간대 설정의 랭킹 75건을 대조했다. |
| [스킬 종료](logs/EffectCheck.txt) | 34개 스킬 ID의 플레이어와 그 외 대상별 반환값, 보정 해제, 알림 호출 순서가 같았다. |
| [보조 검사](extra/README.md) | 물약·피리·탑 36건, 구슬 명령 112회, 주간 도감과 리스너, 타일 점유·NPC 행동 등 3개 검사의 출력이 이름 전환 직후 `835c198`에서 기록한 해시와 일치했다. 타일 검사 3,665개 단언에는 동시 점유 경쟁 500회가 포함된다. |
| 회귀 검사 | 이전 메모리 회귀 27회 통과. 기존 동작 14건은 [기준 출력 해시](previous.sha256)와 일치했다. 추가 경매 스냅샷 검사도 통과했다. |

### 창고 지급 시 DB 연결 사용

[변경 전](logs/GiftTest-before.txt)과 [변경 후](logs/GiftTest-after.txt)를 H2·HikariCP에서 대조했다. 두 창고 모두 지급 대상 조회를 마치고 연결을 반환한 뒤 쓰기 거래를 시작한다. 동시에 사용한 연결 수는 최대 2개에서 1개로 줄었다. 풀을 연결 1개로 제한한 실험에서 기존에는 4건 모두 시간이 초과됐고 수정 후 4건 모두 완료됐다. 일반 풀에서 각 테이블 2,010행의 해시, 식별 플래그와 롤백 결과가 같았다.

이 결과는 연결 대기 문제의 재현과 수정에 해당한다. 장시간 운영 중의 모든 메모리 누수나 성능 문제까지 검증하지는 않았다. DB 조회 일부는 JDBC 대역을 사용했고 카드·아이템 검사에서는 난수, 예약, 저장과 전송 일부를 대역으로 대체했다. 테스트용 ID 발급기와 맵 데이터를 사용했다. 실클라이언트 표시, 실제 MySQL과 다중 사용자 부하는 확인 범위 밖이다.

## 재현 방법

Linux, Corretto JDK 21.0.13.1, Python 3.12.14, Xvfb에서 실행했다. 검증 브랜치를 일반 Git 작업 트리로 체크아웃하고 저장소 루트에서 실행한다. `JAVA_HOME`과 `PATH`는 같은 JDK 21을 가리키도록 설정한다. 검증용 Java 파일은 서버 컴파일 경로에 넣지 않는다.

```sh
git fetch origin rkern/off-features-checks-20261213
git switch --detach FETCH_HEAD
git fetch origin rkern/off-gameplay-20261213 rkern/memory-report-20261213 rkern/off-verification-20261213 rkern/off-gameplay-checks-20261213
python3 -B reports/features/fetch.py
JOBS=3 xvfb-run -a python3 -Bu reports/features/verify.py
```

첫 줄의 `Results` 다음 경로가 기준판과 적용판을 컴파일한 임시 디렉터리다. 다음 명령에서 `RESULTS`에 그 경로를 사용한다.

```sh
python3 -B reports/features/extra/run.py "$RESULTS"
java -Xmx1200m reports/features/SourceAudit.java "$RESULTS/baseline/src" baseline 120
java -Xmx1200m reports/features/SourceAudit.java src final 120
java -Xmx1200m reports/features/SourceAudit.java "$RESULTS/baseline/src" baseline 300
java -Xmx1200m reports/features/SourceAudit.java src final 300
```

[fetch.py](fetch.py)는 Maven Central에서 검증용 라이브러리를 받고 [SHA-256 목록](sha256.txt)을 확인한다. [verify.py](verify.py)는 Git 기록에서 `c5e0713`의 소스와 `be805e9`, `def6750`, `3fa8917`의 이전 회귀 테스트를 꺼낸다. Git 기록이 없는 배포 ZIP만으로는 이 절차를 실행할 수 없다. 검사 코드 안의 구형 타입명은 기준판 컴파일에 쓰이고 적용판에서만 변환된다.

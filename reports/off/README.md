# RKern 상점·혈맹·출석·경주 적용 결과

[배포용 src ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/379fa6e977b2bcd500cf24e892aaa3ae645cb85f.zip) · [변경 코드](https://github.com/choeyeonggeol16-sketch/1234/commit/379fa6e977b2bcd500cf24e892aaa3ae645cb85f) · [전후 대조 로그](comparison.txt) · [기존 회귀 시험 결과](regression.txt)

기준 커밋은 `1b0c5aa`, 배포용 커밋은 `379fa6e`다. OFF 소스의 실제 클래스 선언과 역할을 확인해 RKern Java 코드 13개 파일에 반영했다. 이번 작업은 5개 영역에 클래스를 7개 추가했다. 기존 스크립트, DB 스키마, 아이템 ID, 보상표, 경험치와 가격 설정은 그대로다. 배포본에는 Java 소스와 기존 리소스가 들어 있는 `src`만 포함된다.

## 적용한 구조와 유지한 동작

|OFF 참조 파일|RKern에 적용한 클래스|유지한 동작|
|---|---|---|
|BuySellListManager|[BuySellListCache](../../src/l1j/server/server/model/shop/BuySellListCache.java)|NPC별 매입·판매 목록 등록, 조회, 전체 및 개별 갱신을 맡는다. 가격 계산과 재고 예약·해제는 기존 CBuySell이 담당한다.|
|PrivateStoreMarket|[CPrivateStoreMarket](../../src/l1j/server/server/appcenter/CPrivateStoreMarket.java)|상점별 목록과 상품별 판매자를 함께 관리한다. RKern은 표시 이름으로 검색하므로 이름에 따라 묶고 판매자와 행 번호로 중복 상품을 구분한다. 결과 범위를 채우면 개인상점 검색을 멈추고 NPC 상품을 합친다.|
|PledgeMember, PledgeMemberList|[CPledgeMember](../../src/l1j/server/server/model/CPledgeMember.java), [CPledgeMemberList](../../src/l1j/server/server/model/CPledgeMemberList.java)|기존 L1Clan.ClanMember의 공개 필드·생성자는 유지하고 상위 클래스를 CPledgeMember로 변경했다. 명부 순서, 동명이인 첫 일치, 대소문자 구분, 온라인 판정과 전송 순서를 유지한다. 이름으로 탈퇴시키는 경로의 두 번째 탐색을 제거했다.|
|VipAttendance|[VipAttendanceDB](../../src/l1j/server/server/model/Attendance/VipAttendanceDB.java)|일반·PC방 2개 그룹만 사용한다. 보상 목록과 전송 데이터를 한 번에 교체하며 기존 일자·수량과 직렬화 형식을 유지한다.|
|MonRaceData|[CMonRaceData](../../src/l1j/server/server/model/world/event/bugrace/CMonRaceData.java), [CMonRaceDB](../../src/l1j/server/server/model/world/event/bugrace/CMonRaceDB.java)|참가자와 코스, 배당 설정을 분리했다. 경주 진행, 운영자 조작과 티켓 정산은 CBugRace에서 처리한다.|

**동시 재로딩 시 달라진 점**은 출석 보상 전송의 일관성이다. 기존에는 첫 목록을 보낸 직후 설정을 갱신하면 이전 일반 목록과 새 PC방 목록을 한 번에 받았다. 이제 전송 중인 두 목록은 이전 버전으로 마치고 다음 요청부터 새 목록을 보낸다. 보상 종류와 수량은 바뀌지 않는다. 출석 패킷 생성자는 새 클래스에서 사용하도록 공개했다.

## 대조한 결과

|검사|결과|
|---|---|
|NPC 상점|스크립트 7,683행과 NPC 252개를 대조했다. 상품 순서, 판매 3,716건, 매입 3,936건, 가격 검증 메시지 128건의 해시가 일치했다. 동시 등록·교체 10만 회와 조회 40만 회를 통과했다.|
|개인상점|검색 2,880건에서 100,850행의 순서와 필드가 일치했다. 별도로 2,510개 상점에서 3만 행 상한과 20개 폐점 뒤 NPC 120행이 포함되는 것까지 확인했다. 전부 닫은 뒤 결과는 0행이었다.|
|혈맹|2만 회 변경과 쓰기 3개·읽기 2개 스레드로 명부와 온라인 판정을 검사했다. 사용한 JVM에서 혈맹·명부·회원 객체 자체 크기는 두 버전 모두 184·72·32바이트였다. 참조 대상의 메모리는 제외했다.|
|출석|기본 일반 41일 2,098바이트, PC방 40일 2,767바이트와 사용자 지정 2종의 결과가 바이트 단위로 일치했다. 각 목록 로드 실패 시 이전 데이터도 유지됐다.|
|경주|참가자 20명, 트랙 5개, 속도와 배당, 설정 오류 10종을 대조했다. 71경기 후 판매된 25개 표와 매입 정보가 유지됐으며 불필요한 표는 0개였다.|
|빌드·회귀|Java 21 전체 빌드는 1,682개에서 1,689개가 됐다. 양쪽 모두 오류 0개, 기존 경고 6개였다. 수정본에서 이전 메모리 회귀 시험 27개를 모두 통과했다.|

## 재현

검증 브랜치의 저장소 루트에서 실행한다. Linux, JDK 21, Python 3.10 이상을 사용했다. `fetch.py`는 Maven Central에서 의존성을 받아 SHA-256을 확인한다. 두 빌드를 순차 실행하려면 JOBS를 1로 둔다.

```bash
git worktree add --detach ../rkern-before 1b0c5aa13db00e47b62c17e473a3ab9d3cd9c91a
python3 reports/off/fetch.py
JOBS=2 python3 reports/off/compare.py ../rkern-before .
```

전체 빌드 두 개와 테스트 클래스를 별도 폴더에 둔다. 각 시험은 새 JVM을 사용하며, 출력한 임시 경로에서 각 버전의 표준 출력과 오류 로그를 확인할 수 있다. 비교에는 로컬 테스트 지형, 메모리 ID 초기값, H2를 사용했다. 경로 시뮬레이션에서만 난수 시드를 고정하고 경주 이동 예약을 기록했다. 실제 서버의 동시 접속·실시간 이동, 운영 MySQL 결제와 게임 클라이언트는 시험하지 않았다.

[이전 회귀 시험 실행 방법](https://github.com/choeyeonggeol16-sketch/1234/blob/be805e9003165c5e0a36fcc747275f75de1a6bd9/reports/memory/REPRODUCE.md)의 after 대상으로 새 배포본을 지정하면 메모리 시험을 다시 실행할 수 있다.

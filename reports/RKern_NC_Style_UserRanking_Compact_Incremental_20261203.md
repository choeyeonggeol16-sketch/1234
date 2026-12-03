# RKern NC 방식 개인 랭킹 경량화 및 변경분 순위 갱신 구현 지시서

- 작성일: 2026-12-03 KST
- 분석 기준: [RKern focus-wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), NC 비교 기준: [Open_LU4_L2OFF 복원본](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 범위: 개인 경험치 랭킹, 전체/직업별 순위, 랭킹 관련 조회/버프/패킷/경험치 물약의 직접 호출부. K/D, 혈맹 랭킹, 전투, 네트워크 코어, CacheD 공통 코어는 별도 작업.
- 사용자 요구: 기존 레벨 제한, 전체 TOP 200, 직업별 TOP 100 기준으로 개선 검토. 실제 운영 config/mj_rank.properties를 먼저 확인한다. 소스 기본값은 전체 200, 직업별 200, 최소 레벨 60, 갱신 60초이므로 운영 설정을 확인하지 않고 범위를 변경하지 않는다.
- 상태: 정적 소스 비교 및 구현 계획. 생산 코드 수정, 컴파일, 성능 실측, DB/인게임 테스트는 아직 수행하지 않았다. **구현자는 반드시 독립적으로 실제 검증을 실행하고 결과를 제출한다.**

## 1. 현재 구현과 비용

- [RankUserLoader.java L59~96](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/rank/loader/RankUserLoader.java#L59): characters에서 최소 레벨/캐릭터 차단 여부를 조회한 후 후보마다 isBanAccounts()가 추가 DB 커넥션 및 accounts.Banned 조회를 실행한다. N+1 조회가 발생한다. GM은 먼저 제외된다. 계정 미존재/NULL/조회 실패 시의 현재 의미를 조사하고 차단 우회가 없도록 처리한다.
- [SC_TOP_RANKER_NOTI.java L83~140](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/SC_TOP_RANKER_NOTI.java#L83): 대상 캐릭터마다 패킷 클래스 1개와 전체/직업별 Ranker 2개를 유지한다. 오프라인 기록도 포함된다. 같은 이름과 직업 등 중복 상태가 있다.
- [RankUserLoader.java L180~213](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/rank/loader/RankUserLoader.java#L180): 전체 랭킹 후보 스냅샷을 복사하고 dummy 후보를 더해 정렬한다. 1024개 이상에서는 createStream()이 기본 ForkJoinPool의 parallelStream()을 사용한다.
- [RankBusiness.java L177~225](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/rank/business/RankBusiness.java#L177): 전체 정렬 후보를 검사하고 각 순위, rating, 근접 순위 알림, 버프를 갱신한다. 표시 상한을 넘으면 해당 순위 카운터는 상한+1에 고정되므로 모든 후보에 대한 정확한 하위 순번은 필요하지 않다. 단, 상한 다음 후보와의 근접 경험치 판정 및 하위 후보의 알림/개인 조회 의미가 있으므로 TOP 목록만 남기는 식으로 삭제하면 안 된다.
- [SC_TOP_RANKER_NOTI.java L291~345](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/packets/Protocol/MainServer/Proto/SC_TOP_RANKER_NOTI.java#L291): 온라인 대상 get_exp()가 실시간 PC 경험치를 _exp에 복사하고 compareTo()가 이를 호출한다. 새 방식은 비교 중 변하는 경험치를 읽지 말고 일관된 갱신 스냅샷 기준으로 정렬한다. 기존 동률 규칙을 먼저 확인한다.
- [RankBusiness.java L155~175](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/rank/business/RankBusiness.java#L155): 기존에 페이지별 encoded byte[]를 캐싱하므로 이를 활용하고 동일한 패킷 캐시를 중복 구현하지 않는다.
- 합성 예시: 랭킹 후보가 30,000개라면 위 세 종류의 객체는 약 90,000개(다른 객체 제외). 정확한 retained heap/실제 후보 수는 운영 DB와 JVM 측정이 필요하다. 5,000 동접은 랭킹 대상 수와 다르다.

## 2. NC 실제 확인 사항

[CPledgeRanking.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/PledgeRanking.h), [CPledgeRanking.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/PledgeRanking.cpp)에 ID→점수 map과 내림차순 multiset이 존재한다. Insert/Remove/Update는 해당 ID와 점수만 수정한다. Update는 이전 점수 하나를 지운 후 새 점수를 삽입한다. Load는 CacheD에서 일괄 조회하고 GameServer는 DB 응답을 받는다. GetRanking은 std::distance를 이용하므로 순위 조회는 선형일 수 있다. NC의 중복 Insert edge case 및 동률 정책을 그대로 옮길 필요는 없다. 이 코드는 혈맹 랭킹의 확인된 구조이지 NC 개인 경험치 TOP200 시스템의 동일 구현이라는 뜻은 아니다. RKern은 이를 참고하여 데이터 지향적 Java 구현과 기존 L1 게임 규칙을 결합한다.

## 3. 목표 구조와 이름

- 기존 RankUserLoader / RankBusiness의 관리 책임을 정리하고 NC식 명칭 CUserRanking(랭킹 인덱스/관리), 필요 시 CUserRankingDB(로딩 책임)로 최소 통합 검토. 이는 RKern용 제안명이다. 기존 프로토콜 이름 SC_TOP_RANKER_NOTI/ACK, SC_MY_RANKING_ACK는 변경하지 않는다.
- 모든 유효 후보는 ID, EXP, 직업, 이름 참조, 필요한 이전 순위/flags 등 경량 데이터로 유지. 오프라인 후보도 보존. 불필요한 패킷 객체/Ranker 중복 상태 및 강한 PC 참조를 제거하거나 기존 세션 수명 정책으로 대체.
- 전체 TOP200, 8개 직업별 TOP100(실제 config 확인) 기준 최대 1,000개 표시 항목. 중복 캐릭터는 별도 객체로 복제하지 않는다. 단 정확성에 필요한 하위 후보/이전 TOP/근접 비교/표시 제한+1 상태는 유지한다.
- 전체 데이터 보관 비용 O(N)은 필요한 최소 데이터로 줄이고, 표시 캐시와 실시간 게임 객체 수를 분리한다. 랭킹 진입/이탈이 가능하도록 후보 전체의 EXP를 관리하거나 그와 동등하게 정확한 후보 소스를 확보한다.

## 4. 구현 방향

### 4.1 DB 로딩

- characters와 accounts를 JOIN(또는 한 SQL의 EXISTS/NOT EXISTS)하고 필요한 필드만 SELECT. 기존 캐릭터 레벨/차단/GM 및 account 차단 정책을 SQL에서 동등하게 필터한다. 계정 미존재, 중복, NULL, 대소문자/collation, 실패 정책을 테스트. 단순 INNER JOIN이 기존 미존재 계정 처리와 같다고 가정하지 않는다.
- 초기화/리로드는 완성된 새 스냅샷을 원자적으로 공개하며 기존의 정상 동작 중 부분 초기화/실패 상태가 공개되지 않게 한다. 기존 DB/CacheD 접근 책임과 실행기 사용. 로그인 및 live EXP가 DB의 오래된 값으로 덮이지 않도록 검증.

### 4.2 랭킹 정렬

- 경험치가 증가/감소/설정되면 기존 EXP 변경 지점에서 dirty 표시만 한다. 매 공격/경험치 획득마다 트리 삭제/삽입 금지. 기존 갱신 주기에 변경분을 모아 캡처하고 순위 갱신. 직업 변경, 레벨 제한 통과/이탈, GM/차단 변경, 생성/삭제, 오프라인 전환, 개명, 랭킹 ON/OFF 및 리로드도 포함.
- NC식 정렬 인덱스의 변경분 갱신과, primitive 후보 배열의 주기별 TOP-K 부분선택/heap 방식(전체 정렬을 피하는 방식)을 동일 부하로 비교한다. D(변경 후보)가 많은 사냥 환경에서는 증분 트리 갱신이 전체/부분 선택보다 비쌀 수 있다. 측정으로 더 좋은 방식을 선택. Java TreeSet 노드/박싱/불필요한 객체를 무조건 추가하지 않는다. 전체/직업별 이중 인덱스가 필요한지 검토.
- 전체 200명 및 직업별 100명 표시 목록을 산출하되 표시 밖 순위는 현재 상한+1 의미 보존. 기존 이전 순위, rating/class_rating, 근접 상하위 flags와 5% EXP 비교, 경계 후보, lastTopRanker, rank potion 기준 EXP, dummy 정책, 동률, 패킷 has-bit/페이지/버전을 동일하게 유지.
- 주기적 갱신 사이 경험치와 순위의 시점 의미를 유지. 동시에 경험치가 변하는 상황에서 dirty 표식을 잃지 않는다. 기존 CWorldWork와 RankBusiness generation/refresh coalescing 활용; 새 스레드, 큐, 전역 락 금지. 실패/재제출 때 stale 상태를 공개하지 않는다.

### 4.3 버프 및 패킷

- 랭킹 진입/이탈, rating/직업 변경, 로그인/재접속, 실제 버프 불일치 복구 대상만 동기화. 단순히 변경된 TOP 캐릭터만 처리해 이전 TOP 이탈자의 버프나 보호 아이템이 남지 않게 한다. 기존 syncBuff()의 정합화 기능은 유지하고 기존 캐릭터 상태 소유 실행 경로를 따른다.
- SC_TOP_RANKER_NOTI/Ranker 상주 객체를 경량 도메인 상태로 대체하고 실제 패킷은 기존 direct serialization 및 페이지 캐시로 조립. 필드 presence/직렬화 순서/패킷 바이트 및 캐시 version 일관성 검증. 기존 200명 제한, 100명 페이지 기준을 지킨다.
- [RankBusiness.java L235~322](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/rank/business/RankBusiness.java#L235)의 랭킹 경험치 물약은 현재 rank cutoff/경험치 기준 및 기존 아이템+EXP receipt 원자성을 보존. 순위 데이터 최적화에 따라 거래 안전성을 변경하지 않는다.
- createStream()/parallelStream() 호출을 전수 확인하고 기존 실행기 내에서 필요한 대상만 명시적 순회하도록 정리한다. 랭킹 버프 해제는 필요한 온라인/기존 buff 대상 우선. ForkJoinPool 제거만을 위해 새로운 worker를 만들지 않는다.

## 5. 구현 담당자 필수 검증 (테스트를 작성만 하지 말고 반드시 직접 실행)

1. 최신 실제 배포 SRC/커밋/ZIP SHA256 및 config를 기록. focus-wave 이후 수정이 반영된 버전에서 진행. 전체 RankUserLoader/RankBusiness/SC_TOP_RANKER_NOTI/Ranker/RankBuff/ACK 및 EXP/레벨/직업/차단/로그인/삭제/개명 호출 그래프 조사. 변경 파일과 이전 보고서 중복 여부 기록.
2. 기존 정렬 결과를 독립 oracle로 사용하여 0/1/199/200/201 및 직업별 99/100/101명 경계, 8직업, 동률, EXP 0/최대/증감, 오프라인/온라인, 신규/삭제, 차단/GM, 최소 레벨 경계, 직업 변경, dummy, 근접 경험치 5% 경계, 이전 순위 및 버프 등급을 비교. 실제 config가 다르면 해당 상한도 테스트. 임의로 기존 테스트 기대값 변경 금지. 동률에서 기존 순서가 정의되지 않았다면 정책을 별도로 기록하고 임의 변경을 확정하지 않는다.
3. 진입/이탈, 랭킹 OFF/ON, 리로드 실패, 동시에 EXP 변경, 로그인/로그아웃/세션 교체, 갱신 중 재요청/거부/예외, 데이터 공개 경쟁, 이전 세대 결과 무시, 버프 중복/누락 및 보호 아이템 수량을 검증.
4. 기존/신규 패킷 바이트 비교(전체/직업/개인, 비랭커, version 일치/불일치, 페이지/has-bit). 실제 클라이언트로 랭킹 창과 표시/버프를 확인. 랭킹 경험치 물약 사용/거절, COMMIT/실패/ACK 유실 및 재접속을 확인.
5. MySQL에서 기존 N+1 SQL 횟수와 JOIN 후보 SQL 횟수, 동일 결과 집합, EXPLAIN 및 로딩/리로드 시간 측정. 실제 계정/캐릭터 차단 조건 등가성 및 실패 처리 검증.
6. JDK21 동일 환경에서 기존 전체 sort, 증분 ordered index, TOP-K 부분선택 후보 A/B/C. 후보 1천/5천/3만/10만, 변경률 0/1/10/50/100%, 동일 EXP 동률 다수, 집중 사냥 및 5천 동접 합성 부하. 처리량, CPU/갱신, p99, allocation/op, retained heap, EXP hot path 추가 비용, lock contention 비교. 워밍업/반복/seed/명령/raw 결과 제출. 가장 빠르고 안전한 방식만 적용. 가상의 성능 수치나 운영 동접 보장 금지.
7. **전체 JDK21 의존성 컴파일, 기존 회귀 및 신규 실제 생산 코드 회귀 실행 필수.** 테스트 생략·단순 구문 검사만으로 완료 처리 금지. DB·실제 클라이언트 미검증은 명확히 분리하고 실패는 수정 후 재검증한다.

## 결론

현재 N+1 DB 로딩과 전체 후보의 중복 패킷 상태를 제거하고, 기존 L1 TOP 표시 정책에 맞게 변경분 중심으로 순위를 계산한다. NC의 확인된 순위 인덱스 패턴을 참고하되 Java에서 실제 비용을 비교한 후 선택한다. 랭킹 기능/버프/경험치 물약의 기존 동작과 DB 안전성을 보존한다.

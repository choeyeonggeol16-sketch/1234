# RKern / NC CSetting — 귀환 및 사망 복귀 좌표 경량화

- 작성일: 2026-12-02 KST
- RKern 최신 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인)
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e
- 목표: NC처럼 귀환 좌표를 값으로 전달하고 Java에서는 primitive packed location으로 표현하여 귀환/사망 복귀 시 임시 int[] 생성 및 중복 좌표 배열 생성을 제거한다.
- 범위: 기존 리니지1 귀환·사망 복귀 목적지 결정, 해당 테이블/명칭 및 호출부. 텔레포트 실행/점유/네트워크/공성/아지트 자체의 게임 정책 변경은 제외한다.
- 상태: 구현 및 검증 지시 보고서. 이번 커밋에 production 변경은 포함하지 않는다.

## 1. NC 실제 구현과 가져올 구조

[NC Setting.cpp 390~501](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Setting.cpp#L390-L501)

- RandomRestartPoint는 기존 vector<FVector>에서 난수로 위치를 선택하여 FVector 값을 반환한다.
- CSetting::RestartPointGroup::GetNormalRestartPoint / GetChaoRestartPoint는 선택한 FVector를 값으로 반환한다.
- CSetting::GetRestartPointGroup는 위치·종족에 따라 territory 규칙, 맵별 그룹, 마지막으로 거리 기반 후보 그룹을 선택한다.
- CSetting::GetRestartPoint는 field cycle의 복귀 위치와 그룹별 귀환 규칙을 적용하고 선택한 FVector 값을 반환한다.
- 이 경로는 반환용 힙 배열을 매번 생성하는 Java식 좌표 전달 구조가 아니다. NC의 전체 서버 경로가 무할당이라는 뜻은 아니다.
- 가져올 것은 CSetting, RestartPointGroup, GetRestartPointGroup, GetRestartPoint의 역할과 값 기반 좌표 전달이다. NC의 3D FVector, PK에 따른 격리, 종족 제한, nearest group 및 field cycle 규칙을 L1에 새로 도입하지 않는다.

## 2. RKern 최신 실제 구현

- [Getback.java 108~215](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Getback.java#L108-L215): GetBack_Location/getBackLocation은 반환용 int[3]을 먼저 만들고 맵별 Bucket.find에서 구역 규칙을 찾는다. townId가 설정되면 이미 만든 배열 대신 L1TownLocation.getGetBackLoc에서 만든 다른 배열을 반환한다.
- GetBack_Restart는 별도로 int[3]을 만들며 GetBackRestartTable의 map-specific 결과가 없으면 getBackLocation의 결과로 대체한다. 혈맹 소유 성/아지트가 있으면 다시 성/아지트 좌표 배열로 대체한다.
- [L1TownLocation.java 349~376](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1TownLocation.java#L349-L376): townId별 공유 Point[] 및 map 정보를 이용하나 반환 시 int[3]을 생성한다. 미등록 town은 기존 Silver Knight Town 후보에서 난수 선택한다.
- [L1CastleLocation.java 246~296](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1CastleLocation.java#L246-L296), [L1HouseLocation.java 188~258](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/world/residence/L1HouseLocation.java#L188-L258): 성/아지트 복귀 위치를 int[3]으로 반환한다. 미등록 ID의 기본값과 기존 특수 성/마을 정책 유지 필요.
- [GetBackRestartTable.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/datatables/GetBackRestartTable.java), [L1GetBackRestart.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/templates/L1GetBackRestart.java): 맵별 재시작 설정 테이블 및 템플릿. 기존 Getback의 Bucket에 있는 일반·구역 귀환 규칙과는 별개 우선순위를 갖는다.
- [L1PcInstance.java 1595](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L1595): GetBack_Location 호출부 확인. 이외 전체 호출부는 최신 SRC를 받아 전수 조사한다.
- 기존 map→Bucket 인덱스 및 townId별 배열 조회는 이미 적용되어 있으므로 다시 만드는 작업이 아니다. 현재 발견한 비용은 주로 임시 반환 배열이다.

## 3. 구현 지시 — NC 명칭과 값 기반 구조

1. 기존 Getback의 로딩 및 귀환 설정 조회 역할을 CSetting에 통합한다. 이미 같은 이름의 클래스가 다른 패키지에 있는지 전체 SRC에서 확인하고 불필요한 중복 클래스를 만들지 않는다.
2. 기존 Bucket 및 규칙 데이터의 실제 책임에 맞춰 RestartPointGroup / RestartTerritory 등 NC 명칭을 검토한다. 이름 변경만을 위해 새 객체/래퍼를 만들거나 클래스 수를 늘리지 않는다. GetBackRestartTable/L1GetBackRestart도 CSetting의 관련 설정으로 통합 가능한지 기존 reload/호출 계약을 확인한 후 정리한다. 다른 기능에서 공유하는 L1TownLocation/L1CastleLocation/L1HouseLocation 전체를 CSetting으로 이전할 필요는 없다.
3. CSetting::GetRestartPointGroup, GetRestartPoint 및 리니지1의 주문서 귀환과 사망 복귀를 구분할 수 있는 명확한 메서드/overload로 정리한다. 예: GetEscapePoint와 GetRestartPoint. GetEscapePoint는 L1 적응 이름이지 확인한 NC 원래 메서드명은 아니다. 기존 GetBack_Location의 bScroll_Escape가 미사용인 상태도 확인하고 의미를 무단 변경하지 않는다.
4. 귀환 좌표는 기존 프로젝트의 packed position/location helper를 우선 재사용한다. 적합한 helper가 없다면 x/y/map을 long 하나에 손실 없이 저장하는 primitive encode/decode만 구현한다. x/y 범위, short mapId의 부호 및 unsigned 해석, 0 좌표, 음수/비정상 값, 동적 instance mapId의 실제 사용 범위를 전체 확인한다. 16비트 마스킹으로 조용히 잘라내면 안 된다. 전체 값의 손실 없는 표현을 보장할 수 없으면 검증된 대체 primitive 전달 방식 사용. 새 Location 객체, record, ThreadLocal 임시 배열 또는 공유 mutable int[]로 바꾸어 할당 제거를 가장하지 않는다.
5. 마을/성/아지트/restart table 결과를 값으로 직접 반환한다. 호환성 때문에 반드시 남겨야 하는 int[] API가 있다면 경계에서만 변환하고 모든 실제 귀환 hot path가 구형 배열 API를 호출하지 않도록 한다. 기존 랜덤 좌표 Point 템플릿은 공유 유지할 수 있다. 템플릿 자체를 매회 생성하지 않는다.
6. 원본 선택 순서와 난수 호출 순서 보존:
   - 일반 귀환: null PC fallback, 파티에 속한 사망 PC refresh, map bucket 없음/규칙 없음 fallback, 기존 구역 우선순위, GameRandom.nextInt(3), elf/darkelf/town override, 0 x/y fallback.
   - 원본은 town override가 발생해도 그 전에 nextInt(3)를 호출한다. 배열 제거와 함께 이 난수 호출을 임의 삭제하지 않는다. 동일 난수 스트림 및 호출 순서로 좌표 결과를 비교한다.
   - 사망 복귀: null PC fallback은 33437,32812,4; map-specific restart table 우선 반환; 없으면 일반 귀환을 계산한 뒤 혈맹 성 우선, 없으면 아지트 override; 예외 fallback의 원래 의미 유지. 기존 일반 귀환 fallback 33442,32798,4와 혼동하지 않는다.
   - 일반 귀환에서 PC 종족/마을 조건, 성/아지트 미등록 ID의 0 좌표, 마을 미등록 시 은기사 마을 후보 및 난수 정책을 보존한다.
7. return 배열이 호출부에서 직접 수정되는 경우도 전수 확인한다. 위치를 수정한 뒤 텔레포트하는 원래 의미를 primitive local 값으로 재현한다. 실제 텔레포트 API, 비용/아이템 소비 트랜잭션, 사망 복귀, 혈맹 소유권 조회와 파티 refresh 등의 기존 부수 효과를 보존한다.
8. 설정 reload, 최초 로딩, 구역 겹침 및 bucket publication 동시성은 기존 계약을 유지한다. 귀환 좌표만 변경하는 작업에서 새 worker/queue/lock/timer/캐시/장수명 객체 추가 금지. 기존 테이블 및 인덱스 활용.
9. 전체 최신 SRC에서 Getback, GetBack_Location, GetBack_Restart, getBackLocation, readGetbackInfoInto, loadGetBack, GetBackRestartTable, L1GetBackRestart, getRestartInfo, getGetBackLoc, getCastleLoc, getHouseLoc 및 관련 startup/reload/귀환 주문서/스킬/사망 후 재접속/GM 명령/텔레포트 호출을 검색한다. NC 명칭 적용 후 구형 클래스·호출·참조 및 중복 helper를 정리한다. 기존 동작이 남아 있는 다른 성/아지트/마을 기능은 변경하지 않는다.

## 4. 작업자가 수정 후 직접 검증

- 최신 전체 SRC 전수 검색, Java 21 전체 의존성 타입 컴파일 및 production 메서드 원본/수정판 등가성 테스트.
- 실제 귀환 설정의 모든 mapId, territory 경계/겹침/default, 종족별 위치, null PC/누락 map/누락 rule, 잘못된 좌표, 0 좌표, townId 전체 및 미등록 ID, 성·아지트 전체 및 미등록 ID, 혈맹 없음/혈맹 데이터 없음/성+아지트 동시 소유, map-specific override 우선순위.
- 동일 난수 스트림으로 원본/수정 결과 x/y/map 및 호출 횟수·순서 검증. 사망 PC party.refresh 횟수, 예외 시 fallback, 기존 호출부의 좌표 수정 및 텔레포트 목적지 동일성 확인.
- packed value encode/decode의 실제 좌표·mapId 전 범위, 음수/부호/경계, 0값, overflow 및 invalid sentinel, instance mapId를 확인. 손실 및 중복 표현 0건.
- 기존 귀환 주문서/귀환 스킬의 소비·실패/재시도, 사망 후 재시작·재접속, 성/아지트 귀환, 특수맵, GM 이동, 파티·혈맹, 설정 reload 동시 귀환, 텔레포트/점유/AOI 회귀 실행. 실제 인게임 검증을 우선하며 환경이 없으면 production 기반 테스트를 직접 실행하고 미검증 항목을 구분한다.
- 원본/개선 동일 JDK21 조건에서 A/B 최소 5회. 일반 귀환, 마을 override, 사망 복귀 table hit/miss, 성/아지트 override, 다양한 map/지역 규칙 및 동시 귀환 부하. int[] allocation count, allocation/op, CPU/op, GC, throughput 및 p99 측정. JIT escape analysis가 원본 배열을 제거했는지 JFR/할당 실측으로 확인한다.
- 검증된 실제 성능 개선과 동작 등가성만 채택한다. 구조적으로 배열을 제거하더라도 서버 전체 성능 개선 폭은 실측 전 확정하지 않는다.
- 변경 파일/commit, 직접 실행한 검증 명령 및 결과, A/B 수치, 미검증 항목을 제출한다. 계획만 작성하고 실제 검증을 완료했다고 보고하지 않는다.

이번 커밋은 보고서만 등록한다. 실제 코드 변경, 전체 참조 전수 확인, Java 21 전체 빌드, 인게임 및 성능 검증은 구현 단계에서 수행한다.

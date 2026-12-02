# RKern / NC CLogFormatter — 로그 레코드 할당 경량화

- 작성일: 2026-12-02 KST
- RKern 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인)
- NC 비교 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e
- 목표: 기존 LogD에서 로그 한 건마다 생성되는 Object[] varargs, boxing, Item/MapName 중간 객체 및 중복 문자열 조립을 제거한다.
- 범위: LogD의 기록 캡처/표현/포맷과 전용 호출부. 기존 아이템 거래·지급·CacheD 트랜잭션, 게임 상태, 네트워크, 공통 작업 실행부 변경 금지.
- 이번 커밋은 보고서만 등록한다. production 변경/검증 완료를 의미하지 않는다.

## 1. NC 실제 구현

- [Shared/src/LogFormatter.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/LogFormatter.h): CLogFormatter::WriteLog/WriteAuditLog는 logId, actor/target DB ID, account ID, 좌표, 숫자 필드, 문자열 필드 및 itemId를 구체적인 타입의 인자로 받는다.
- [Shared/src/LogFormatter.cpp 70~130](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/LogFormatter.cpp#L70-L130): 실제 WriteLog 본체에서 LogRecordBuilder에 타입별 Append를 수행하고 WriteLogFormatterLine으로 전달한다. [668~684행](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/LogFormatter.cpp#L668-L684)의 WriteLog2_1은 고정 numeric 인자를 WriteLog1_1로 전달한다.
- 가져올 것은 정해진 타입의 로그 필드와 한 곳에서의 조립 역할이다. NC도 문자열 조립 및 자체 저장 경로 비용이 존재한다. 전체 무할당이라고 주장하지 않으며 NC 로그 포맷, LogD 외부 소켓, 숫자 ID 정책을 새로 도입하지 않는다.

## 2. 최신 RKern 실제 구현

- [CLogD.java 38~151](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/logd/CLogD.java#L38-L151): 모든 publish(Kind, Object... fields)는 Object[]를 구성하고 CLogRecord를 만들어 writer.offer한다. int/long을 전달하는 SHOP, LEVEL 등의 경로는 boxing도 발생할 수 있다.
- addItemAction(118~127행)은 item(item,count)로 CLogRecord.Item을 만들고 new CLogRecord.MapName(pc.getMapId())를 추가한다. publish의 Object[]와 CLogRecord를 포함하면 소스상 객체 4개가 기록 캡처 경로에 존재한다.
- [CLogRecord.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/logd/CLogRecord.java): Item.toString()에서 별도 StringBuilder와 문자열을 만들고 MapName.toString()에서 맵 이름을 조회하고 문자열을 조립한다. format()은 또 다른 StringBuilder, 시간 변환, FileKey 및 Line을 구성한다.
- [CLogWriter.java 150~242](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/logd/CLogWriter.java#L150-L242): audit/general bounded MPSC queue를 소비하여 날짜 및 파일별 Batch로 모으고 UI와 UTF-8 파일에 기록한다. 명시된 retry와 UncertainAppend 정책, 진단 카운터가 이미 존재한다.
- 기존 LogD는 이미 비동기 캡처와 배치 파일 쓰기를 사용한다. 스레드 구조나 파일 writer를 다시 만드는 것이 아니다.

## 3. 구현 지시 — NC 명칭 및 typed capture

1. CLogD의 기존 공개 API와 capture/offer 의미를 유지하면서 WriteLog/WriteAuditLog 등 역할에 맞는 NC 명칭의 typed 경로로 정리한다. 기존 CLogRecord를 하나의 immutable typed record 또는 실제 kind별 payload가 최소화된 구조로 개선한다. Object... fields, Object[] 숫자 boxing, CLogRecord.Item/MapName 중간 wrapper 생성 제거. 불필요한 클래스/객체 수 증가 금지. 하나의 거대한 union 형태로 모든 로그에 쓰지 않는 필드를 넣어 retained heap를 늘리지 않도록 실제 측정으로 선택한다.
2. 기록 시점의 item objectId, enchant, item name, stackable, count 및 mapId를 primitive/immutable String 필드에 직접 캡처한다. actor/account/name 역시 기존 시점 그대로 복사한다. 로그 처리 스레드가 live PC 또는 아이템 객체를 나중에 읽지 않도록 한다. mutable 참조나 공유 임시 배열/ThreadLocal/재사용 가능한 객체를 큐에 잘못 전달하는 구현 금지.
3. 기존 CLogRecord의 포맷 역할은 NC CLogFormatter 명칭으로 통합한다. 기록 worker에서 단일 builder로 아이템 표기 및 맵 이름을 직접 append하여 Item.toString의 중간 builder/string을 줄인다. mapId에 대한 맵 이름 조회 시점, 예외 fallback, null 처리 및 부호 있는 short 표기는 기존 동작 유지. 시간 변환/날짜 파일 분류 역시 동일하게 보존한다.
4. 기존 모든 kind별 문자열, 구분자, CRLF, UTF-8, 숫자 부호/자리수, 이름 길이와 surrogate boundary, CR/LF 이스케이프, itemId/enchant/stack count, UI 분류 및 순서, audit/general lane 분류를 바꾸지 않는다. 콘솔의 raw text와 다른 kind의 singleLine 처리를 혼동하지 않는다. 기존 log format 및 파일명을 유지한다.
5. queue capacity, offer/reject/drop 정책, audit/general 우선순위, 배치 및 retry/UncertainAppend, captureFailed/fileFailures/unconfirmedWrites/uiFailures 진단, 종료 drain/abandon을 그대로 유지한다. 기존 LogD writer 스레드와 MPSC queue를 재사용한다. 신규 thread/queue/lock/로그 DB/로그 전송 네트워크는 추가하지 않는다. audit 저장 보장을 과장하지 않는다.
6. CLogD.addItemAction, addTrade, addCheckTrade, addPrivateShop, addWarehouse, addShop, addEnchant, addLevel, addChat, addWhisper, addCommand, addConnection, addError, addCmd 및 모든 publish와 CLogRecord 사용처를 최신 전체 SRC에서 전수 확인한다. 전용 호출부 개명은 모두 정리하되 게임 로직은 변경하지 않는다. 기존 기록 필드 및 누락 처리의 의미를 보존한다.
7. producer 측 아이템 로그의 4개→1개는 레코드 표현상 목표다. 날짜 변환/문자열/파일 batch/UI 등에 필요한 객체까지 무조건 없앤다는 뜻은 아니다. 로그의 정확성 및 메모리 안정성을 희생해 pool을 도입하지 않는다.

## 4. 작업자가 수정 후 직접 실행할 검증

- 최신 전체 SRC 참조 전수 검색 및 Java 21 전체 의존성 타입 컴파일.
- 실제 CLogD 및 CLogWriter에서 원본/수정판 모든 Kind의 파일 출력과 UI payload를 동일 시간/zone 및 입력으로 바이트 비교한다. null/한글/Unicode surrogate/제어 문자/긴 문자열/음수 강화/0 강화/최대 count/long price/잘못된 맵 ID/맵 테이블 예외/날짜 변경을 포함한다.
- 캡처 이후 아이템 소유권/이름/수량/강화가 변경되거나 PC 로그아웃/캐릭터 재접속이 발생해도 큐의 과거 로그가 달라지지 않아야 한다.
- 다중 producer(1/8/20 이상), audit/general 혼합, 큐 포화, drop 계수, IOException 재시도, partial append/UncertainAppend, UI 오류, shutdown/drain/timeout/abandon 및 날짜 rollover 테스트. 원본보다 로그 누락/중복/순서 문제를 증가시키지 않는다.
- 아이템 획득/삭제/거래/강화/창고/상점/채팅/접속 등 기존 기록 흐름을 실제 테스트한다. 가능한 인게임 검증을 실시하고 환경 부재 시 미검증 범위를 명시한다.
- 동일 Java 21 환경 원본/개선 최소 5회 A/B. producer allocation/op, Object[]/Item/MapName/boxing/record 실제 할당 수(JFR 등), consumer allocation/op, retained queue heap, CPU/op, 처리량/p99, GC와 실제 파일 byte count 비교. 단일 레코드가 지나치게 커져 일반 채팅 등의 메모리를 악화시키지 않도록 검증한다.
- 작업자는 실제 변경 파일, commit, 실행 명령/결과, A/B 실측 및 미검증 항목을 제출한다. 테스트 계획만 제출하고 통과로 보고하지 않는다.

이번 커밋은 보고서 등록만 완료한다. 최신 전체 호출부 조사, production 수정, 전체 빌드, 인게임 및 성능 검증은 후속 구현 단계에서 수행한다.

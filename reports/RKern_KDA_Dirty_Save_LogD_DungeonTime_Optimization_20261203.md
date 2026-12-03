# RKern K/D 변경분 저장 · PvP LogD 통합 · 던전 시간 경량화 구현 지시서

- 작성일: 2026-12-03 KST
- 분석 기준: [focus-wave 누적 SRC c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), 작성 직전 브랜치 HEAD 및 주요 생산 메서드 재확인.
- 대상: Kda/KdaLoader, K/D 사망 로그, DungeonTimeUserInformation 및 단건 시간 저장 경로. 사용자 요청의 세 항목 전부 포함.
- 목적: PvP 사망 경로의 전체 DB 저장과 동기 파일 I/O 제거, 캐릭터별 던전 시간 관리 상주 객체 및 반복 할당 절감.
- 상태: 정적 소스 분석 및 개선 지시. 구현, 전체 컴파일, DB 장애 테스트, JFR 및 실제 인게임 성능 실측은 미수행. 생산 코드 수정 없음.
- 작업 시작 전 실제 최신 배포 SRC와 SHA256/커밋을 확보할 것. focus-wave와 cgeodata/enchant 계열은 이력이 다르므로 날짜만 보고 이전 SRC로 덮어쓰지 않는다.

## 1. 최우선: KdaLoader — PvP 킬마다 전체 K/D 저장 제거

### 1.1 확인된 문제

[Kda.java L153~157](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/Kda.java#L153)에서 유효 PvP 킬이 발생하면 사망자 death 및 공격자 kill을 각각 증가시킨 뒤 KdaLoader.getInstance().store()를 호출한다.

[KdaLoader.java L124](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/KdaLoader.java#L124)의 store()는 synchronized 메서드이며 전체 _kdas.values() 순회, bot 및 pending owner apply 필터, Kda별 잠금, Row 객체 생성, ArrayList 구성, CacheD ordered retry job 제출을 수행한다. persistRows()는 전체 캡처 행에 대해 UPSERT batch를 수행한다.

_kdas는 서버 초기화 시 tb_kda 전체 행을 로드하므로 대상 규모는 현재 동접자 수만이 아니라 로딩된 전체 캐릭터의 K/D 기록 수에 비례한다. 예를 들어 저장 가능한 기록 10,000개라면 유효 킬 1회에 최대 10,000개의 Row 및 UPSERT 행을 준비한다. 이는 코드로부터 도출한 비용 예시이지 운영 실측이 아니다. 실제 DB 실행은 CacheD에 제출되므로 킬마다 SQL을 동기 실행한다고 잘못 설명하지 않는다. 그러나 전체 메모리 캡처 및 잠금은 호출 경로에서 발생한다.

### 1.2 NC 비교

[NC CDB::SendSaveCharacterInfo](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L517)는 개별 User의 DBID를 기준으로 PK/duel 등 캐릭터 데이터를 보낸다. [CKillPVPPointChecker](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/KillPVPPointChecker.cpp)도 해당 유저의 제한 정보를 CDB로 저장한다. 이들은 유저 단위 변경 저장이라는 설계 근거이지 NC가 RKern의 사용자 정의 K/D 랭킹이나 유료 초기화와 같은 기능을 구현했다는 증거는 아니다.

### 1.3 구현 방향

- 정상 PvP에서 변경된 공격자/사망자만 immutable 저장 이미지로 캡처하고 기존 CacheD ordered retry 경로로 제출. 두 유효 행을 동일 배치 트랜잭션으로 기록하는 현재 성질을 유지한다. 동일 object ID/참조인 경우 중복 처리 정책을 검증.
- 기존 store()를 단순 삭제하거나 이름만 바꾼 전체 스캔으로 대체하지 않는다. 전체 호출부와 public Kda 필드(kill, death, name, isChartView, isBot 등)의 직접 변경을 전수 조사. 일반 킬, 유료 초기화, onInit/올삭제/킬삭제1/데스삭제1, GM 명령, 개명, 최초 install, chart 표시 변경, Pride 데스 복구, 캐릭터 삭제/전환, 서버 종료/리로드를 포함한다.
- 특히 [PrideLoadManager.use_item()](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/item/pride/PrideLoadManager.java#L136)은 death를 직접 감소시키므로 전체 저장 제거 이후에도 변경 저장이 누락되지 않도록 정리한다. 이 기능의 아이템/DB 정산 안전성을 훼손하지 않는다.
- 변경 추적이 필요한 경우 dirty ID 및 revision으로 제한된 캡처/저장 구조를 기존 owner와 CacheD에 통합한다. dirty 표시를 admission 성공만으로 무조건 삭제하지 않고 COMMIT/재시도/실패/후속 변경을 고려. pending owner apply로 제외된 행이 영구 누락되지 않도록 복구 경로 보장. 캐릭터가 더 이상 유효하지 않은 경우 이전 이미지를 재저장하지 않는다.
- 기존 KdaLoader.orderKey()는 "$kda-store-global" 레인을 사용하고 storeCommittedReset()은 동일 레인과 캐릭터 키를 사용하는 구조다. 전체 저장 제거와 레인 변경은 별개 작업. **현재 순서 보장을 유지하며** 과거 이미지가 유료 초기화 COMMIT 뒤에 재진입하여 복구된 카운터를 덮어쓰지 않도록 한다. 캡처와 제출의 순서, 두 캐릭터 동시 변경, reset receipt replay 시점을 검증. 편의상 독립 캐릭터 레인으로 분리하지 않는다.
- 기존 loader 모니터→Kda 모니터 순서를 확인. Kda 락을 보유한 채 loader 락을 얻는 역순을 만들지 않는다. 새로운 전역 락/워커/큐를 추가하지 않는다. 두 행을 위한 단순 저장 이미지가 충분하면 별도 dirty 자료구조도 불필요하게 추가하지 않는다.
- KdaChartUpdator.createSnapshot()/sort 등 랭킹 목록 산출과 DB 변경분 저장을 분리한다. 랭킹 산정 자체에 필요한 전체 순회는 유지. 보호 모드, 사냥/공성 지역, 중복 킬 제한, lastDeathMs/lastKillMs/lastKillId 갱신, 혈맹 포인트 및 수배/Pride 처리 등 기존 게임 동작 유지.
- 서버 종료, 명시적 전체 저장 등 실제 전체 처리가 필요한 경로는 필요성 확인 후 유지. 정상 킬에서 전체 저장 호출은 제거. 새 테이블이나 SQL 스키마 개조는 원칙적으로 필요하지 않다.
- 생산 수정 후보: KdaLoader.java, Kda.java 및 확인된 K/D 변경 호출부. PrideLoadManager와 reset 호출부는 필요한 최소 범위만 변경.

### 1.4 필수 독립 검증

- 일반 킬, 무효 킬, 보호모드, 봇, missing Kda, 동일 상대 연속 킬, 동시 다수 킬, 공성, 신규 캐릭터 등록, 개명/차트 표시 변경/초기화/Pride 복구 및 캐릭터 제거를 원본과 대조. 카운터/패킷/랭킹/아이템 처리 결과 동일.
- 10,000개 이상 합성 K/D 행에서 정상 PvP 1회 저장 대상이 실제 변경 행(일반적인 두 비봇 캐릭터의 경우 2개)인지 SQL batch 행 수 및 캡처 객체 수를 계측. 정상 경로에서 _kdas 전체 순회가 실행되지 않는 것을 증명.
- SQL 실패/rollback, 제출 거부, 재시도, ACK 유실, pending owner apply, 유료 초기화 직전/직후 킬, 역순 캡처 시도, 동시 초기화, 서버 재시작과 종료 flush 테스트. 이전 이미지로 인한 counter 회귀/누락/중복 금지.
- JDK21 동일 조건 A/B: PvP 처리 CPU/op, 캡처 allocation/op, CacheD 제출량, queue depth, DB batch 행 수, DB CPU/시간, p99, lock contention. 실제 MySQL 테스트와 모의 테스트를 구분.

## 2. Kda.java — 별도 동기 사망 로그를 기존 CLogD로 통합

### 2.1 확인된 문제 및 NC 비교

[Kda.java L179~203](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/Kda.java#L179)의 킬데스기록()은 SimpleDateFormat, Calendar, 문자열과 StringBuffer를 만들고 FileWriter/PrintWriter로 킬데스기록/킬데스기록.txt 파일을 직접 열어 append 후 close한다. 이 호출은 일반 PvP kill 처리 경로 안에 남아 있다.

이미 [CLogD](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/logd/CLogD.java), [CLogRecord](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/logd/CLogRecord.java), [CLogFormatter](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/logd/CLogFormatter.java), CLogWriter가 존재하며 기존 비동기/운영 로그 처리 구조를 갖추고 있다. NC [UserSkill.cpp L108](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSkill.cpp#L108)의 사망 기록은 CLogFormatter::WriteLog2_1을 이용하며, [Shared/src/LogFormatter.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/LogFormatter.h)는 타입별 로그 형식의 근거다.

### 2.2 구현 방향

- 기존 CLogD에 PvP 사망용 타입 및 진입점을 통합하고 CLogWriter에서 날짜/문자열 변환 및 파일 기록 수행. Kda.java의 별도 FileWriter/PrintWriter/Calendar/SimpleDateFormat hot path 제거.
- 로그 제출 시점의 시간(epoch millis), 피해자/공격자 이름, 맵 표시값을 캡처. 작업에 살아 있는 PC/세션/인벤토리 참조를 보관하지 않는다. record 1개 등 필요한 최소 할당만 허용.
- 기존 로그 내용, 날짜 포맷 MM-dd HH:mm:ss, Config.TIME_ZONE, 파일명과 디렉터리, 문자 인코딩 및 줄바꿈을 유지하거나 기존 운영 로그 경로로 통합할 경우 외부 로그 조회/운영 도구의 호환성을 먼저 검증. 임의 삭제/기록 범위 변경 금지.
- 기존 예외 처리와 로그 비필수 성격을 보존. 현재 CLogD writer의 bounded queue/거부/실패/종료 flush 정책을 확인하고 손실 가능성이 있으면 명시한다. 필요한 기록 보존 수준을 낮추면서 무조건 best-effort로 넘기지 않는다. 게임 스레드에서 blocking fallback file write 금지. 기존 큐 이외 새 로그 스레드/큐 금지.
- 일반 PvP와 특수 맵 분기의 기존 기록 유무 유지. K/D 영속화는 LogD와 독립적으로 기존 CacheD에서 보장한다.

### 2.3 필수 검증

- 기존/신규 로그 출력을 고정 timestamp 및 동일 공격자/피해자/맵 이름으로 비교. 한글, 특수문자, 시간대, 날짜 전환, 긴 이름, 동시 사망, 파일 생성/권한 오류를 검증.
- burst/queue full, writer 장애/재개, 종료 시 flush 및 기록 순서/유실 정책을 확인. PvP 정상 처리에 디스크 대기나 로그 예외가 영향을 주지 않는지 검사.
- PvP 호출 경로에서 FileWriter/PrintWriter 및 formatter 객체 생성 제거를 확인. JFR로 호출 스레드 allocation, 파일 I/O 대기, p99, writer throughput 및 queue drop/실패 계측.
- 기존 CLogD typed logging 작업을 중복하거나 전체 로그 모듈을 재작성하지 않는다.

## 3. DungeonTimeUserInformation — 캐릭터별 시간 데이터 및 단건 저장 경량화

### 3.1 확인된 문제

[L1PcInstance.java L5725](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L5725)는 PC 생성 시 DungeonTimeUserInformation을 즉시 생성한다. [DungeonTimeUserInformation.java L16~20](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/instance/dungeon/time/DungeonTimeUserInformation.java#L16)에는 캐릭터/계정용 HashMap이 각각 생성된다. 5,000개 PC 인스턴스 기준 HashMap 객체 10,000개와 holder 5,000개에 해당한다. 빈 HashMap의 내부 테이블까지 즉시 할당된다고 단정하지 않는다. 정확한 메모리는 JVM 레이아웃 및 데이터 분포에 따라 측정.

DungeonTimeProgressLoader.update(CharacterTimeProgress/AccountTimeProgress)는 단건 저장에도 timerId/remain 값 각각의 int[1]을 생성한다. [DungeonTimeProgressLoader.java L260~269](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/instance/dungeon/time/loader/DungeonTimeProgressLoader.java#L260). DungeonTimeProgress<T>의 캐릭터 owner는 Integer generic이며 timerId도 HashMap<Integer,...>에서 boxing 가능성이 있다.

기존 DungeonTimeUpdator는 이미 제한 던전의 맵별 PC 조회 및 visited 중복 방지를 사용한다. 이를 전역 조회나 별도 스레드로 변경하지 않는다.

### 3.2 구현 방향

- PC별 DungeonTimeUserInformation과 두 Map의 지연 생성 검토. 던전 기록이 없으면 읽기/빈 목록 조회/reset 경로에서 불필요한 holder/map을 만들지 않는다. 로딩 및 실제 최초 입장/진행에서만 필요한 상태를 생성.
- 실제 timer 수가 적으면 기존 클래스를 유지하며 primitive ID 기반의 compact 배열(또는 기존 primitive 자료구조)로 치환. 데이터가 실제로 많아지는 경우에만 확장. 계정/캐릭터 타입 및 서로 다른 우선 검색/삭제 순서를 유지. 메모리/CPU 비교 없이 무조건 구조를 변경하지 않는다.
- get_progress(info)는 info의 account-share 타입으로 구분, get_progress(int)는 account 우선, remove_dungeon_progress는 character 우선이라는 현재 차이를 그대로 보존. get_character_progresses/get_account_progresses의 detached snapshot 의미와 기존 반환 타입/호출자 요구사항 검증. 공유 mutable 배열 노출 금지.
- generation refresh/initialize에서 이전 일일 reset 데이터를 폐기. lazy holder가 오래된 generation의 DB 로딩 결과를 다시 활성화하지 않도록 한다. Map/holder가 null인 경우 login restore, reset, logout save, delete, 시간 연장 포션, UI 패킷 등의 모든 호출부를 안전하게 처리.
- 계정 공유 시간을 캐릭터 로컬 상태로 잘못 변경하거나 반대로 새 공유 정책을 임의 도입하지 않는다. 동일 계정 다중 세션, 계정별/캐릭터별 CacheD order key, 기존 RESET read/write lock 및 generation 검사 유지.
- 단건 update는 기존 loader 내 scalar 저장 경로로 전환: owner, timerId, remainSeconds, expectedGeneration을 제출 전에 캡처한다. 두 개의 int[1]은 불필요하며 다건/로그아웃 저장은 기존 batch의 필요에 따라 유지. 지연 Runnable이 mutable DungeonTimeProgress를 뒤늦게 읽지 않도록 한다.
- 시간 감소, 신규 진행 생성시 저장, 매 60초 및 만료시 저장, 만료 이동/메시지, reset 이후 이동 정책과 UI 시간 단위는 변경하지 않는다.
- NC [CDB::RequestUpdateUserInzonePoint](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L3386)는 유저 단위의 인스턴스 관련 데이터 저장 참고 경로다. RKern의 시간제 던전/계정 공유 정책과 동일한 구현으로 확인한 것은 아니며 위 최적화는 RKern 자료구조 및 실제 저장 경로 개선안이다.
- 최소 수정 후보: L1PcInstance 던전 API 부분, DungeonTimeUserInformation, DungeonTimeProgressLoader. 진행 클래스 및 나머지 호출부는 필요할 때만 변경. CIO, reset DB 트랜잭션, 다른 타이머/캐시 구조 재설계 금지.

### 3.3 필수 독립 검증

- 던전 미사용 PC, 캐릭터/계정 진행 0/1/여러 개, 동일 timerId에 양쪽 저장, 조회/삭제 우선순위, 로그인 스냅샷, 포션 연장, UI, 매분 저장, 0초 만료 및 텔레포트, 일일 reset 전후를 원본과 대조.
- 다중 세션 동일 계정, reset과 DB update 교차, 오래된 generation write, logout/login 교차, 동시 tick 및 전송 실패, CacheD 지연/거부/SQL 실패/재시작. 이전 세대의 시간이 복원되거나 정산/시간 제한이 우회되지 않는지 확인.
- 단건과 다건 저장 SQL 파라미터 및 order key가 기존과 동일한지 검증. 실제 SQL 실행 테스트 포함.
- JDK21 동일 JVM에서 미사용 5,000 PC 및 실제 기록 분포의 before/after 객체 수/retained heap, boxing/allocation/op, map lookup CPU, reset/restore/save p99를 측정. 단건 업데이트에서 int[1] 두 개가 사라졌는지 JFR/실제 할당 계측.

## 4. 공통 완료 조건 및 적용 순서

1. K/D 변경분 저장을 가장 먼저 처리하고 DB 순서/실패 복구 검증을 완료한다.
2. K/D 동기 파일 기록을 기존 LogD에 통합한다.
3. 던전 시간 객체 및 단건 저장 할당을 개선한다.

세 항목을 독립적으로 변경하고 최신 누적 SRC에 성능/안정성이 검증된 결과만 반영한다. 모든 기존 게임 규칙을 유지하며 불필요한 새 클래스, worker, queue, global lock, 중복 인덱스를 추가하지 않는다.

구현 담당자는 반드시 JDK21 전체 의존성 컴파일, 기존 회귀 및 신규 실제 생산 코드 테스트를 직접 실행할 것. 테스트 작성이나 모의 성공을 실제 MySQL/인게임 검증으로 포장하지 않는다. 동일 조건 A/B, 워밍업/반복/환경/실행 명령 및 raw 결과, 실제 DB 장애 및 인게임 미검증 항목을 제출한다. 기존 코드의 오류나 정책 불일치는 범위 확대 없이 분리 보고한다.

최종 보고에는 기준 SHA, 실제 변경 파일, 기존/수정 실행 결과, 메모리/CPU/DB 비용, 미검증 항목을 기록한다. 목표 동접 5,000명은 부하 테스트 기준이며 운영 실측 동접으로 주장하지 않는다.

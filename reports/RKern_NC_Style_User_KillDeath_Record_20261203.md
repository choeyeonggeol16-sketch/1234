# RKern 개인 킬·데스 관리 NC 방식 이관 지시서

- 작성일: 2026-12-03 KST
- 기준: [RKern focus-wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [Open_LU4_L2OFF 복원본](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 범위: 기존 일반 PvP 누적 킬·데스 관리와 그 직접 호출부만. NC의 결투/콜로세움/혈맹 공성/포인트 시스템을 신규 도입하지 않는다. 던전 타이머, 네트워크, NPC AI, 일반 전투, 기존 사망 페널티 및 별도 LogD 작업은 범위 밖.
- 이전 [K/D 변경분 저장·LogD·던전 시간 보고서](https://github.com/choeyeonggeol16-sketch/1234/blob/8a4ba86b869d9508b1190222efec556ac8582253/reports/RKern_KDA_Dirty_Save_LogD_DungeonTime_Optimization_20261203.md)의 1번 K/D 저장 항목을 이 문서로 구체화한다. 이미 구현된 개선을 되돌리거나 중복 적용하지 않는다.
- 상태: 정적 분석 및 구현 지시서만 추가. 생산 코드 변경, 컴파일, DB 및 부하 테스트 미수행. 구현자는 실제 최신 누적 SRC와 SHA256/커밋을 먼저 확보한다.

## 1. NC에서 실제 확인한 구조

| NC 소스 | 확인된 동작 | RKern 적용 원칙 |
|---|---|---|
| [CDuelUserInfo.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DuelUserInfo.h#L15) | 개인/파티 결투 기록의 win/lose/draw를 int 필드로 보유, 직접 증가 | 캐릭터 단위 primitive 카운터와 명시적인 변경 메서드 |
| [CDuelUserInfo.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DuelUserInfo.cpp#L175), [CDB::RequestSaveDuelRecord](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/DB.cpp#L2930) | 해당 User의 기록을 DBID와 함께 CDB로 전송 | 변경된 캐릭터의 레코드만 CacheD에 제출 |
| [CPledge::UpdateSiegeKillDeathPoint](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Pledge.cpp#L3538) | 공격자/피해자 혈맹의 킬/데스 int 카운터를 각각 atomic 증가하고 해당 혈맹 ID 및 두 카운터만 전송 | 일반 PvP에서도 영향을 받은 대상만 갱신/저장. 전체 데이터 스캔 제거 |
| [Cleft.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Cleft.cpp#L1136) | 해당 전장 참여자의 death/kill 증가, 변경된 두 참여자의 상태를 구성하여 방송 | 실제 변경된 개인 기록만 갱신 |
| [CUCRecordBoardData](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UndergroundColosseum.cpp#L108) | IncDeathCount/IncKillCount로 개인 전장 기록 변경 | 필드 직접 수정 대신 단일 변경 책임 |
| [User::LogWhenPCDie](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/UserSkill.cpp#L97) | 사망의 종류와 공격자/피해자 정보를 로그로 전달 | 기존 로그 책임과 K/D 기록 저장 책임 분리. 별도 LogD 변경은 이전 보고서 범위 |

NC 원본의 일반 필드 PvP 누적 킬·데스 랭킹이 RKern의 Kda와 완전히 동일하다고 확인된 것은 아니다. CPledge의 공성 기록은 혈맹별이며 CDuelUserInfo는 결투, Cleft/UC는 전장 전용이다. 이번 작업은 확인된 카운터 소유권/변경 대상 저장 패턴을 기존 L1 킬데스에 적용하는 것이며, NC의 다른 게임 규칙을 복제하지 않는다.

## 2. 현재 RKern 문제

- [Kda.java L39~84](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/Kda.java#L39): objid/name/kill/death/lastDeathMs/lastKillMs/lastKillId/isBot/isChartView를 보유하며 초기화·킬·데스 조정·게임 부수효과가 섞여 있다. 여러 곳에서 public 필드를 직접 변경할 수 있다.
- [Kda.java L153~157](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/Kda.java#L153): 유효 PvP 후 victim.death와 killer.kill 증가, KdaLoader.store() 호출.
- [KdaLoader.java L124~135](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/KdaLoader.java#L124): _kdas 전체를 순회하고 비봇/저장 가능 행마다 Row를 생성한 뒤 전역 K/D CacheD 레인에 전체 UPSERT batch 제출. 킬 1회가 전체 누적 캐릭터 기록 수 N에 비례한다. SQL은 CacheD에서 실행하지만 스냅샷과 락 비용은 호출부에 남는다.
- [KdaLoader.java L137](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/KdaLoader.java#L137): 유료 초기화 receipt의 owner replay 이후 단건 저장 경로가 이미 존재한다. 이를 제거하거나 순서를 변경하면 오래된 기록이 초기화 결과를 덮어쓸 수 있다.
- [PrideLoadManager.java L136](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/item/pride/PrideLoadManager.java#L136): 아이템 사용으로 death를 직접 감소시키는 별도 변경 경로가 있다.
- [KdaChartUpdator.java L86](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/combat/statistics/chart/KdaChartUpdator.java#L86): 랭킹을 만들기 위한 전체 스냅샷/정렬은 저장과 다른 책임이다. 실제 필요한 랭킹 처리는 보존한다.

## 3. 목표 구조 및 명칭

기존 Kda/KdaLoader의 책임을 NC식으로 명확히 정리한다. 클래스 수를 늘리지 않고 기존 두 클래스를 활용/정리한다. NC와 동일한 일반 필드 킬데스 클래스명이 확인되지 않았으므로 다음은 RKern용 NC 네이밍 적응안이다.

| 기존 | 권장 명칭 | 역할 |
|---|---|---|
| Kda | CUserKillDeathInfo | 유저별 primitive kill/death, 반복 킬 제한 시각/상대 ID, 기존 표시/식별 상태 및 직접 변경 책임 |
| KdaLoader | CUserKillDeathDB | 기존 기록 로딩/ID 조회, 변경된 기록의 캡처와 CacheD 저장 제출, 랭킹 조회용 기존 데이터 제공 |

NC 원본 클래스인 CDuelUserInfo나 CUCRecordBoardData라는 이름을 일반 누적 킬데스에 그대로 붙여 의미를 왜곡하지 않는다. 실제 클래스명 변경 시 기존 Kda/KdaLoader 이름의 중복 래퍼를 남기지 말고 import, 참조, 빌드/테스트, getKDA 등의 전체 호출부를 함께 정리한다. 이미 최신 SRC에 동등한 NC식 이름이 도입되었으면 이를 우선 사용한다. SQL 테이블 tb_kda와 기존 누적 데이터는 그대로 유지하며 이름 변경을 이유로 새 테이블/마이그레이션을 만들지 않는다.

### 3.1 변경 책임

- 공격자와 피해자의 기록은 현재 캐릭터 ID에 대응하는 기존 한 개 레코드를 사용한다. PC마다 중복 상태나 AtomicInteger 래퍼를 추가하지 않는다.
- 현재 public 필드 수정 경로를 전수 조사하고 필요한 변경만 IncKillCount, IncDeathCount, ResetKillDeathCount, RestoreDeathCount 등의 명시적 메서드로 통합한다. 이름은 NC 방식에 맞춘 제안이며 실제 호출 정책에 따라 최소화.
- 킬 증가 및 데스 증가를 원래 PvP 인정 분기 안에서 수행한다. 기존 중복 킬 제한, 시간 비교, 사망/공성/특수 맵, 보호 모드, 봇 제외, 혈맹 포인트, Pride, 수배, 알림/랭킹 표시 순서 등 게임 동작은 유지한다.
- NC의 atomic 증가 표현을 Java로 무조건 복사하지 않는다. 현재 Kda 락, CIO 소유 실행 및 교차 캐릭터 변경/유료 초기화와의 경쟁을 분석하고 primitive 카운터의 안전한 갱신/가시성을 보장하는 최소 동기화를 선택한다. 불필요한 새 락 또는 synchronized 중첩 금지.
- 기존 기록의 수명(오프라인 랭킹 포함)을 유지한다. 기록 전체를 PC 인스턴스에만 옮겨 오프라인 랭킹 또는 재접속 데이터가 사라지지 않도록 한다.

### 3.2 저장 책임

정상 킬의 논리 흐름은 다음과 같다.

```text
기존 PvP 인정 및 페널티 분기
    -> 공격자 kill / 피해자 death 변경
    -> 해당 1~2개 기록의 불변 이미지 캡처
    -> 기존 CacheD K/D ordered 레인에 제출
    -> 기존 UPSERT 트랜잭션 / 실패 재시도
    -> 기존 알림 및 랭킹 처리 (실행 순서 보존)
```

이는 목표 책임 구조이며 실제 메서드 실행 순서는 최신 생산 코드와 등가가 되도록 구현한다.

- 정상 킬에서 전체 _kdas 순회/store()를 호출하지 않는다. 두 개의 유효한 별도 비봇 레코드라면 정확히 두 행만 캡처/저장한다. 동일 ID, 봇, 미등록, pending replay 등 예외는 기존 정책과 안전한 후속 저장으로 처리.
- CUserKillDeathDB(기존 KdaLoader)에서 현재 CacheD API를 재사용한다. 새로운 DB 서버, 전용 스레드, 큐, 전역 레인, per-user 락 객체, ORM 계층 추가 금지.
- 기존 store()의 전체 캡처/제출 모니터 및 "$kda-store-global" orderKey가 유료 초기화의 순서 보장에 사용됨을 고려한다. 단순히 캐릭터별 lane으로 바꾸거나 모니터를 삭제하지 않는다. 정상 킬 1~2행 batch 트랜잭션을 유지하고, 단건 유료 초기화는 기존 receipt 및 owner replay 순서에 결합한다.
- 저장 이미지는 변경 시점에 값으로 캡처하며, DB 실행 시점에 mutable record/PC 상태를 다시 읽지 않는다. 절대값 UPSERT 재시도가 이전/후속 이미지의 순서를 깨뜨리지 않도록 검증한다. SQL 증분 UPDATE로 변경하는 경우 ACK 유실 중복 증가 문제가 발생할 수 있으므로 기존 receipt 없이 임의 도입하지 않는다.
- 전체 저장에 의존하던 다른 변경 경로(최초 설치, 이름 변경, chart 공개 설정, GM 초기화, 유료 reset, Pride 복구, 캐릭터 삭제/전환, 로그아웃/서버 종료/리로드)를 찾아 모두 변경 저장으로 연결한다. pending owner apply로 skip된 레코드가 영구 누락되지 않게 한다.
- 변경분 저장 추적은 기존 CacheD retry로 충분하면 별도 dirty 인덱스를 추가하지 않는다. 필요성이 입증되면 bounded dirty admission과 revision/ack 기반으로 구현한다. admission 성공만으로 변경을 분실하거나 실패를 무시하지 않는다.
- 랭킹 스냅샷/정렬과 실제 저장은 별개. 랭킹이 전체 캐릭터를 읽는 것이 필요한 경우 유지하되 정상 킬마다 그 전체 순회 또는 전체 DB 저장을 강제로 실행하지 않는다. 기존 랭킹 주기/표시/동률 정책을 유지한다.
- SQL 및 CacheD의 확정성은 유지하며 로그는 영속 카운터를 대체하지 않는다.

## 4. 구현자 필수 독립 검증

1. 최신 전체 SRC에서 Kda/KdaLoader 및 public 필드의 read/write, store/storeCommittedReset/orderKey, SQL tb_kda, GM 명령, item action, 랭킹, 캐릭터 lifecycle 호출부를 전수 검색한다. 기존 보고서만 보고 변경하지 않는다. 발견 목록 및 변경 이유를 기록한다.
2. 기존/변경 실제 생산 메서드에서 유효 킬, 무효 킬, 반복 킬, 동시 PvP, 공격자/피해자 동일·누락, 봇, 보호모드, 특수 맵 및 공성의 카운터·패킷·부수효과를 동일하게 비교한다. NC 공성/결투 기능을 추가하지 않는다.
3. 개명, 신규 기록, 유료 초기화, GM 초기화, Pride 데스 복구, chart 설정, 재접속, 오프라인 랭킹, 캐릭터 삭제/이름 변경 및 서버 종료 후 재시작을 검증한다. 이전 누적 기록을 초기화하지 않는다.
4. 유료 reset/킬 동시 실행, 이전 이미지 지연, DB 실패/rollback, CacheD 제출 거부/재시도/ACK 유실, pending owner replay, 종료 flush에서 카운터 유실·중복·과거 값 덮어쓰기 방지. 기존 락 순서와 교착 검증. 실제 MySQL 테스트와 모의 테스트 구분.
5. 합성 K/D 기록 10,000개 이상(현재 운영 캐릭터 수라고 주장하지 않음)에서 일반 킬 1회가 전체 순회 없이 정확히 두 유효 행을 제출하는지 계측한다. 기존/개선 CPU/op, allocation/op, SQL batch 행 수, CacheD 대기열, DB 처리시간, p99를 비교한다. 5,000 동접 목표 부하 및 공성 집중 킬 케이스를 추가. 결과는 실제 측정한 값만 기재.
6. JDK21 전체 의존성 컴파일, 기존 회귀 및 신규 실제 생산 코드 테스트를 직접 실행한다. 클래스명 변경 시 모든 참조 정리 및 잔여 호환 래퍼/중복 구현 검사. 미검증 DB/인게임 영역을 명확히 보고.
7. 최신 누적 소스의 기존 사용자 변경을 보존하고 이번 킬데스 관련 생산 파일만 변경한다. 로그·던전 시간·일반 네트워크·NPC 작업을 합치지 않는다. 기준 SHA, 변경 파일, 테스트 실행 명령/결과, 실측 및 미검증 범위를 제출한다.

## 결론

NC에서 확인된 개인/혈맹별 primitive 기록, 직접 카운터 갱신, 변경된 소유자만 DB 전송하는 방식을 RKern의 기존 일반 PvP 킬·데스에 적용한다. 일반 킬의 저장 비용은 전체 N개 기록을 읽는 방식에서 최대 두 유효 레코드 캡처/저장으로 바꾸는 것이 목표다. 기존 K/D 랭킹·누적 데이터·유료 초기화 및 게임 규칙은 유지하고, NC에 없는 기능을 새로 추가하지 않는다.

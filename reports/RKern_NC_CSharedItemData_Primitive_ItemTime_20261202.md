# RKern / NC CSharedItemData — 아이템 시간 데이터 primitive 경량화

- 작성일: 2026-12-02 KST
- RKern 최신 확인 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인).
- NC 대조 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스).
- 범위: 아이템의 lastUsed/endTime 메모리 표현, 시간 변경 감지, 관련 호출부 및 DB 입출력 변환.
- **기존 DB 테이블/컬럼/자료형/데이터 그대로 유지. DDL, SQL 마이그레이션, 기존 데이터 일괄 변환 금지.**
- 상태: 설계 및 검증 지시서. 이번 커밋에는 production 코드 수정이 없다.

## 1. NC 실제 구조

- [SharedFactory.h 950~975](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/SharedFactory.h#L950-L975): CSharedItemData는 m_nCount, m_nClassID, m_nDamaged 등 아이템 상태와 std::int32_t m_nDuration을 직접 보관한다.
- [Item.cpp 2462~2467](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L2462-L2467): CItem::GetDuration은 template duration 조건을 검사하고 m_data->m_nDuration을 반환한다.
- [Item.cpp 3138~3157](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.cpp#L3138-L3157): SetDurationCommitTick / IsTickToExpire / SetInitialDuration은 primitive 기간 및 tick 값으로 처리한다.
- 가져올 구조는 아이템의 시간 관련 상태를 값으로 직접 저장하는 원칙이다. NC의 duration은 기간 값이며 RKern의 lastUsed/endTime은 절대 시각이다. NC의 15초/90초 정책이나 32비트 범위를 L1에 이식하지 않는다.

## 2. RKern 확인 결과

- [L1ItemInstance.java 218~232](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L218-L232): Timestamp _lastUsed, _endTime과 지연 생성된 LastStatus 참조가 존재한다.
- [L1ItemInstance.java 263~276](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L263-L276): notePersistenceChange가 CItemList에 변경을 통지한다. hasMutablePersistenceTimes는 두 Timestamp 중 하나라도 null이 아니면 true를 반환한다. 기존 getter/setter가 mutable Timestamp alias를 노출하기 때문에 setter 외부에서 변경될 수 있다.
- [L1ItemInstance.java 531~575](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L531-L575): CopyTimestamp는 getTime과 getNanos를 복제한다. CopyItemAttributesFrom / 복제 경로 일부에서 객체 복사 또는 참조 공유가 발생한다.
- [L1ItemInstance.java 596~602](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L596-L602), [768~776](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L768-L776): 실제 getter/setter 변경 대상.
- [L1ItemInstance.java 842~884](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L842-L884): LastStatus의 lastUsed/endTime은 persisted image이며 updateAll에서 각각 CopyTimestamp를 수행한다. updateLastUsed 및 updateEndTime도 동일하게 복제한다.
- [L1ItemInstance.java 962~1008](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java#L962-L1008): getLastStatus는 이미 lazy 생성이다. getRecordingColumns는 기존 snapshot monitor 안에서 시간 값 Objects.equals 및 COL_DELAY_EFFECT/COL_END_TIME을 판정한다. LastStatus 자체를 무조건 삭제하거나 persisted image 비교를 생략하면 안 된다.
- [CItemList.java 93~103](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/CItemList.java#L93-L103): hasMissedPersistenceChange는 ownership/revision이 일치하고 columns==0이어도 mutable time이 존재하면 clean candidate를 제거하지 않는다. 따라서 시간 객체의 외부 변이 가능성을 제거하면 기존 revision 방어를 유지하면서 깨끗한 아이템을 후보에서 퇴역시킬 수 있다. 현재 모든 후보가 매번 SQL을 실행한다는 뜻은 아니다.

## 3. 구현 지시

### A. primitive 시간 필드

1. L1ItemInstance의 lastUsed/endTime과 LastStatus의 대응 필드에서 상주 Timestamp 객체를 제거한다. Java 내부 API는 GetLastUsedMillis / SetLastUsedMillis / GetEndTimeMillis / SetEndTimeMillis 등 실제 단위가 분명한 이름을 사용한다. 나노초 보존이 필요하면 EpochSecond/Nano 명칭을 사용한다. GetDuration처럼 절대 시각과 기간을 혼동하지 않는다.
2. 모든 호출부 및 실제 권위 SQL dump의 TIMESTAMP/DATETIME 정밀도, NULL 허용, driver 시간대, 기본값과 레거시 값을 확인한다. 기존 SQL의 실제 자료형 변경 금지. Java 내 사용 시점에도 Timestamp.getNanos/equals 정밀도가 필요한지 검사한다.
3. 모든 값과 기존 중간 연산이 밀리초 범위로 정확히 표현되는 것이 확인되면 epochMillis long 2개를 직접 보관한다. 그렇지 않으면 epochSecond long + nanoOfSecond int 등 손실 없는 primitive 표현을 채택한다. 양쪽 값의 null 존재 여부도 유지한다. 검증되지 않은 0/-1 sentinel, 2038년 한계, 정밀도 절삭, long overflow, negative epoch 오류 금지. 필요 시 null 여부를 기존 상태 bit에 포함하거나 primitive 존재 플래그를 사용한다.
4. 단일 long으로 표현할 수 없는 다중 필드 상태의 읽기/쓰기 및 snapshot 생성은 기존 소유 실행 및 lock 규약에서 일관되게 수행한다. volatile 필드 여러 개만으로 atomic snapshot이라고 가정하지 않는다. 새 per-item 객체, 새 lock, 새 worker, 새 queue를 추가하지 않는다.
5. getRemainingTime 및 장비/소모품 연료 시간, 기간제 절대 종료 시각, 마지막 사용 시각은 별도 의미를 가진다. 기존 만료 및 reuse 정책을 변경하지 않는다.
6. 외부 setter에 전달된 Timestamp 또는 getter로 반환된 Timestamp에 setTime/setNanos 등을 호출하여 아이템 상태를 변경하는 경로를 전수 조사한다. 해당 호출을 명시적 primitive setter로 이관하고 notePersistenceChange를 반드시 실행한다. 호환용 getter가 필요하면 경계에서만 독립 값을 반환한다. 기존 alias를 통한 변이가 silently 사라져 게임 로직/저장이 누락되지 않아야 한다.
7. 아이템 분할, 복제, 창고/상점/거래 이동, 교환, 보물상자 lastUsed, 기간제 보상 및 장비 만료 등 실제 호출부에서 primitive 값을 직접 전달한다. Timestamp 재생성 후 setter로 넣는 왕복을 hot path에 남겨두지 않는다.
8. LastStatus는 기존 lazy 구조와 persisted image 역할을 보존한다. 시간 필드 updateAll/updateLastUsed/updateEndTime에서 primitive copy, getRecordingColumns에서 null 및 전체 정밀도 비교를 수행한다. 기존 column bit 및 monitor의 의미 유지. LastStatus는 client presentation cache가 아니다.

### B. DB 저장 후보 정리

A의 모든 mutable alias 제거와 변경 통지 경로 검증이 통과한 뒤에만 CItemList의 hasMutablePersistenceTimes 예외 분기를 제거한다. 기존 candidate ownership, identity, revision 일치, columns==0 확인은 유지한다. 시간 필드 변경 즉시 후보 등록, rollback/이전 값 복원, 늦은 ACK에 따른 persisted image 재변경 및 후보 재등록은 기존 경로를 사용한다. clean 상태 후보 삭제와 동시에 발생한 mutation을 놓치지 않도록 기존 monitor/revision 경계를 확인한다.

후보 축소가 실제 DB round trip을 줄이는지는 저장 처리 흐름을 측정해야 한다. 우선 확정된 효과는 clean timed-item 후보 잔류 및 불필요한 비교의 제거 가능성이다.

### C. DB/CacheD 호환

- 기존 테이블명/컬럼명/SQL 자료형/저장된 레코드 유지. SQL DDL/데이터 마이그레이션 없음.
- JDBC 읽기 경계에서는 기존 getTimestamp와 null/시간대 처리 의미를 유지하여 primitive로 변환한다. 쓰기 경계에서 기존 setTimestamp/SQL NULL 규약에 맞게 재구성한다. 필요 시 검증된 다른 JDBC API를 검토하되 driver 의미가 동일해야 한다.
- CacheD 저장 snapshot, receipt preimage 검증(CTransaction.verifyItemPreimage), revision, ACK, 실패 및 재시도에서 시간 데이터가 정확히 보존되도록 모든 호출부를 갱신한다. 기존 receipt 포맷/DB 계약을 불필요하게 변경하지 않는다. 호환성 경계에서 기존 Timestamp/문자열 인코딩이 요구되면 그 경계에서만 변환한다.
- 아이템 사용과 lastUsed 갱신의 원자성, 기간 만료에 따른 삭제 트랜잭션, 확정성, 장애 복구, 재접속/재시작, 중복 방지 유지. 저장 완료 전 persisted image를 성공 처리하거나 실제 변경을 숨기면 안 된다.
- 최신 권위 DB dump 및 전체 호출부/CacheD 실동작은 이번 보고서에서 검증하지 않았다. 구현자는 먼저 실제 스키마와 참조를 확인해야 한다. 정밀도나 null을 손실 없이 처리할 수 없는 경우 해당 최적화는 보류한다.

## 4. 필수 검증

1. null, epoch 0, 음수 epoch, 2038년 이후, millisecond 경계, 서로 다른 nanoOfSecond, 최대 실제 DB 시각, 시간대/DST, JDBC round-trip 비교. 원본 값과 persisted image 비교 결과 및 column bits 동일.
2. 기존 getter/setter alias 변이, 복제/분할, 아이템 이동, 일반/기간제 장비, lastUsed 기반 reuse 및 소비 아이템, 저장 후 재로그인, 만료 직전/정확한 만료/만료 직후의 동작 회귀. 기존 동작이 달라지는 부분은 수정 전에 근거와 영향 보고.
3. 실제 최신 SRC 전수 검색: getLastUsed/getEndTime/setLastUsed/setEndTime/CopyTimestamp/LastStatus의 공개 시간 필드, setTime/setNanos, SQL mapping 및 reflection/직렬화. 상주 객체 제거가 완료됐는지 확인.
4. 후보 등록/퇴역 시험: 변경 없음/시간만 변경/이전 값 복원/늦은 ACK/rollback/후보 퇴역과 동시 mutation/소유 인벤토리 변경. 비교 비용을 줄이면서 dirty item 누락 0건 보장.
5. Java 전체 의존성 컴파일 및 기존 테스트, 실제 MySQL/CacheD transaction, 중복 지급 방지, ACK 유실, 재접속/프로세스 재시작. DB migration 없이 기존 데이터를 읽고 저장한 결과 비교.
6. 동일 JVM 옵션, 동일 아이템 개수 및 기간제 비율에서 heap histogram/JOL/retained heap, JFR 할당률, 저장 후보 개수, 스캔 시간, SQL 실행 수, GC를 A/B 측정. 상주 객체만 제거하고 DB IO 안전성/전체 메모리/성능이 악화되면 채택하지 않는다.

## 5. 예상 효과와 제한

시간 값이 non-null인 아이템과 persisted snapshot에 각각 존재하는 Timestamp 객체, update 및 복제 과정의 Timestamp allocation을 줄일 수 있다. clean timed item의 지속적인 저장 후보 보관도 줄일 수 있다. 하지만 null인 아이템에는 기존 Timestamp 객체가 없으며, 모든 아이템에 primitive 필드를 추가하면 shallow size 증가가 발생할 수 있다. 따라서 일반 아이템 비율이 높은 운영 데이터에서 순절감 여부를 반드시 측정한다. 필요하면 기존의 적절한 lazy item extension 재사용 가능성을 검토하되 신규 wrapper를 무조건 생성하지 않는다.

이번 보고서는 실제 소스 대조와 설계 지시다. production 변경, DB 변경, 성능 실측, 전체 호출부 감사 및 통합 테스트는 수행하지 않았다. 기존 아이템 정책, 네트워크, NPC, 일반 DB 구조는 변경하지 않는다.

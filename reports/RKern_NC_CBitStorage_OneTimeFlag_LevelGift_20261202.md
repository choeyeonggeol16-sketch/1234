# RKern NC CBitStorage 기반 레벨 보상 완료 플래그 경량화 보고서

- 작성일: 2026-12-02 (KST)
- 범위: 레벨 보상 수령 상태의 PC별 메모리 표현만 변경하는 설계/검증 지시서. 실제 production 소스 변경 없음.
- RKern 확인 기준: `b71fbe106ca1f92ca7a914cde50af0312578a993`.
- NC 비교: 앞선 분석에서 제시된 SharedFactory.cpp의 CBitStorage / GetOneTimeFlag / SetOneTimeFlag. 이번 재조회는 404로 실패했으므로 NC의 내부 비트 폭, 구조체 레이아웃 및 세부 동기화는 재검증하지 못했다. 아래 128비트 구성은 RKern에 맞춘 설계이다.

## 1. 결론

현재 최대 레벨은 99이며, 일반 레벨 보상 완료 상태는 1~99 비트로 표현할 수 있다. `L1PcInstance`의 상주 `java.util.BitSet`과 내부 `long[]` 대신 인스턴스 내 primitive long 2개를 직접 사용한다. NC 스타일 메서드 이름은 `GetOneTimeFlag(int level)`, `SetOneTimeFlag(int level)`로 제안한다. 별도의 CBitStorage Java 클래스/인스턴스, 배열, 래퍼, off-heap 저장소, 스레드, 큐는 만들지 않는다.

기존 DB ledger의 level 0은 일반 보상 레벨이 아니라 마이그레이션 완료 표시다. 기존 `_levelGiftMigrated`는 이번 변경에서 그대로 유지한다. 비트 0은 예약하며 일반 보상 조회/설정에서 사용하지 않는다. `_levelGiftSnapshotLoaded`, `levelGiftRetryPending`도 그대로 유지한다.

## 2. 확인한 실제 RKern 코드

- [L1PcInstance.java 3774~3780](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3774-L3780): 모든 PC에 `private final java.util.BitSet _settledLevelGifts = new java.util.BitSet();`가 생성된다.
- [ExpTable.java](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/datatables/ExpTable.java): `MAX_LEVEL = 99`.
- [readLevelGiftSnapshot / applyLevelGiftSnapshot 3787~3830](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3787-L3830): DB-worker가 `character_level_gifts`에서 int[] snapshot을 읽고 NULL/범위 오류를 거절한다. apply 시 전체 snapshot 검증 후 기존 플래그를 교체하며 0번은 별도 migration 상태로 복원한다.
- [settleOutstandingLevelGifts 3837~3884](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3837-L3884): 세션 소유권/거래/CacheD admission 확인, 미정산 보상과 기존 QUEST_END 분류, `L1InventoryTransaction.begin(this, giftKey)`.
- [트랜잭션 및 COMMIT 3908~3983](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/Instance/L1PcInstance.java#L3908-L3983): legacy 검증 SQL, ledger INSERT, 실패 콜백, 성공 콜백에서 수령 플래그 설정 및 완료 메시지. 현재 코드의 중복 키 거부 의도를 유지한다.
- NC 참고 재조회 대상: [SharedFactory.cpp](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/SharedFactory.cpp). 이번 접근 불가로 원본의 정확한 필드 배치나 크기를 확정하지 않는다.

## 3. 구현 지시

기존 `_settledLevelGifts`를 제거하고 다음 형태로 교체한다. 실제 적용 전에는 최신 누적 source commit에서 호출부 전체를 다시 확인한다.

```java
private long _oneTimeFlagsLow;
private long _oneTimeFlagsHigh;

private static void CheckOneTimeLevel(int level) {
    if (level < 1 || level > ExpTable.MAX_LEVEL || level >= 128) {
        throw new IllegalArgumentException("Invalid level gift: " + level);
    }
}

private boolean GetOneTimeFlag(int level) {
    CheckOneTimeLevel(level);
    return level < 64
            ? (_oneTimeFlagsLow & (1L << level)) != 0L
            : (_oneTimeFlagsHigh & (1L << (level - 64))) != 0L;
}

private void SetOneTimeFlag(int level) {
    CheckOneTimeLevel(level);
    if (level < 64) {
        _oneTimeFlagsLow |= 1L << level;
    } else {
        _oneTimeFlagsHigh |= 1L << (level - 64);
    }
}
```

- 1~63: low word, 64~99: high word. 63번의 부호 비트도 정상적인 비트로 취급하고 마스크 결과는 `!= 0L`로 검사한다.
- Java long shift는 거리의 하위 6비트만 사용하므로 범위 검증을 생략해 128 이상이 다른 유효 비트에 alias되는 일이 없어야 한다. 향후 최대 레벨이 127을 넘으면 구현/설정 검증에서 명시적으로 실패시키고 저장소를 재설계한다. 현재 MAX_LEVEL=99는 충분하다.
- `applyLevelGiftSnapshot(int[])`: NULL/전체 입력 범위 검증을 기존처럼 먼저 수행한다. 지역 long 두 개와 지역 migration boolean에 새 값을 누적한 후 기존 소유 실행 경로에서 함께 반영하고 마지막에 snapshot-loaded를 설정한다. 잘못된 행 하나가 있더라도 기존 플래그/마이그레이션 상태를 일부 변경하지 않는다. 빈 snapshot은 두 word를 0으로 교체한다. 이전과 동일하게 중복 행은 메모리에서 동일 비트로 합쳐진다.
- `settleOutstandingLevelGifts()`: 기존 `_settledLevelGifts.get(lv)`를 `GetOneTimeFlag(lv)`로 교체한다. COMMIT 성공 콜백의 legacy/due `set(lv)`를 모두 `SetOneTimeFlag(lv)`로 교체한다. 기존 migration 성공 플래그, 알림 발행 순서, 오류 및 재시도 조건은 그대로 유지한다.
- `readLevelGiftSnapshot()`의 SQL, 기존 int[] snapshot 전달 규약과 호출자, legacy quest 확인 및 보상 정책은 이번 범위에서 변경하지 않는다. 로그인 시 임시 배열 최적화는 별도 작업이다.
- 기존 CIO 소유권/DB-worker 인계와 COMMIT 콜백 게시 규약을 그대로 사용한다. 실제 모든 reader/writer가 기존 직렬화 또는 안전한 인계에 속하는지 추적하여 확인한 후 적용한다. 두 long 각각의 접근만으로 snapshot 전체 원자성이 보장된다고 가정하지 않는다. 새 volatile/CAS/락을 임의 추가하지 않으며, 기존 소유권 위반이 확인되면 구현을 멈추고 별도 보고한다.

## 4. CacheD 및 중복 지급 방지 불변 조건

`character_level_gifts` 테이블 및 행 기반 ledger 형식 변경 금지. 보상 아이템과 ledger는 기존 단일 L1InventoryTransaction/CacheD receipt로 처리한다. 중복 키 제약, legacy QUEST_END FOR UPDATE 검증, level 0 migration marker, 기존 admission 및 로그아웃/세션 검사 유지. INSERT IGNORE, upsert, DB 선행 플래그 변경, COMMIT 전 수령 상태/완료 메시지 게시 금지. 실패/rollback 시 두 long에 미확정 수령 상태가 남으면 안 된다. ACK 유실/재접속/재시작은 기존 durable ledger 복구 경로를 따라야 한다. 최신 권위 SQL dump 자체는 이번에 재검증하지 않았으므로 실제 PK/unique 제약은 적용 전 검증한다.

## 5. 검증 및 채택 기준

1. Java 21 기준 기존 BitSet과 모든 1~99 비트의 조회/설정 결과 비교. 1, 63, 64, 65, 99 및 서로 다른 word의 조합, 중복 설정, 빈 snapshot, snapshot 교체(이전 비트 삭제) 시험.
2. 잘못된 입력 -1, 일반 플래그의 0, 100, 127, 128, Integer.MAX_VALUE, NULL snapshot과 정상/비정상 혼합 snapshot을 거부하고 기존 상태가 보존되는지 확인. DB snapshot의 level 0은 별도로 정상 마이그레이션 처리한다.
3. legacy migration, 신규 보상, 직업별 보상, 레벨 다운/재상승, 인벤토리 용량 실패, 동시 수령/동시 로그인, DB 중복 키, SQL rollback, CacheD ACK 유실 및 재접속/재시작 검증. 성공 COMMIT 이전 메모리 플래그 변경 금지, 성공 후 중복 보상 금지.
4. 최신 source 전체 검색에서 `_settledLevelGifts` 참조 0건 확인. 전체 Java 컴파일 및 기존 회귀 실행. 다른 BitSet은 범위 밖이므로 제거하지 않는다.
5. 동일 JVM 옵션 및 캐릭터 보상 분포로 5,000 PC 유지 상태에서 JOL/heap histogram/heap dump 및 JFR 측정. 해당 BitSet 및 그 내부 long[]의 개수, PC shallow size 증가분, 전체 retained heap 차이, 생성 할당률/GC, 조회와 snapshot 적용 시간 비교.

## 6. 예상 효과 및 제한

PC 5,000명 기준 상주 BitSet 5,000개 + 내부 backing long[] 5,000개, 총 10,000개 객체를 제거할 수 있다. high word를 사용하는 캐릭터의 과거 backing array 확장 및 그에 따른 할당도 방지된다. 대신 L1PcInstance에 16바이트 primitive 필드가 추가되고 기존 참조 필드가 사라진다. 실제 순절감은 JVM 객체 헤더, compressed oops, 정렬 및 기존 배열 길이에 따라 달라지므로 실측 전 확정하지 않는다. PC별 수령 상태가 비어 있는 경우에도 현재 기본 BitSet은 배열을 확보하는 반면 두 long 구현은 별도 heap 객체가 없다. CPU/GC 개선 크기는 측정 후 판단한다.

이번 보고서는 소스 정적 확인과 설계 제안이다. 실제 production 변경, 전체 컴파일, DB/CacheD 실서버 테스트, JOL/JFR 측정은 아직 수행하지 않았다. 네트워크, 일반 퀘스트, 아이템, 다른 캐릭터 상태는 변경 범위 밖이다.

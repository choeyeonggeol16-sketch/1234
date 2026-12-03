# RKern — PC/NPC TileOccupancy 초기 용량 및 만료 이동 예약 메모리 최적화

- 작성일: 2026-12-03 KST
- 기준: [Focus Wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [CGeoData 0a493728a45c53c2043f54bb223184c7b8b88053](https://github.com/choeyeonggeol16-sketch/1234/commit/0a493728a45c53c2043f54bb223184c7b8b88053). 양 브랜치 HEAD와 관련 소스를 확인했다. 서로 다른 이력이므로 최신 통합 배포 SRC를 확인하고 기존 변경을 보존한다.
- NC 참고: [Open_LU4_L2OFF 복원 소스](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e).
- 목표: 맵별 과다한 점유/예약 초기 용량을 줄이고 만료된 예약 entry의 잔류 및 성장 후 불필요한 배열 상주를 방지한다.
- 범위: TileOccupancy, TileOccupancyNpc와 직접 관련 호출부. 기존 L1 2D 8방향 이동, 공격 위치 예약, PC/NPC 교차 점유, 통행 및 충돌 정책, CIO/NPC 실행 구조를 유지한다.
- 상태: 실제 소스 감사 및 구현 지시서. 현재 메모리 누수 확정, 힙덤프/실측, 생산 코드 변경 및 통합 테스트는 하지 않았다.
- **우선순위 높음. 기존 길막/전투/이동/텔레포트 동작과 세대 안전성이 완전히 보존되어야 한다. 구현자는 필수 독립 검증을 직접 수행하며, 핵심 검증 실패 또는 게임 성능 악화 시 적용 금지.**

## 1. 실제 현재 코드와 메모리 비용

Focus Wave 기준:

| 소유 구조 | 초기 용량 | 코드 |
|---|---:|---|
| PC grid | 2048 | [TileOccupancy.java L85~90](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L85-L90), [L291](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L291) |
| PC reserves | 512 | 같은 MapContext 생성자 |
| NPC cells | 256~4096 | [TileOccupancyNpc.java L73~77](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java#L73-L77), [L293](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java#L293) |
| NPC reserves | 1024 | 같은 MapContext 생성자 |

모두 Agrona Long2LongHashMap, loadFactor 0.5, missingValue 0L. Context 자체는 지연 생성되지만 한 번 만들어지면 점유 및 예약 map을 함께 생성한다. NPC 초기 점유 용량은 width*height/8을 256~4096으로 제한한 값이며 실제 개체 수와 관계없다.

큰 맵에 양쪽 context가 생성된 경우 요청 초기 용량 합계 7680. 슬롯당 key/value long 2개=16바이트라고 계산한 초기 payload 예시는 122,880바이트(120KiB)이다.

| 양쪽 context가 생성된 큰 맵 수 (가정) | 초기 payload 추정 |
|---:|---:|
| 100 | 11.72 MiB |
| 500 | 58.59 MiB |
| 1000 | 117.19 MiB |
| 2000 | 234.38 MiB |

실제 Agrona 버전의 capacity 반올림, 배열 레이아웃, Java 객체 헤더, rehash threshold 및 추가 성장에 따라 달라진다. 맵 개수 및 양쪽 context 존재 비율은 운영 데이터로 확인한다. 위 수치는 실제 힙 측정 결과가 아니다.

CGeoData 브랜치의 [PC L86~87/L288](https://github.com/choeyeonggeol16-sketch/1234/blob/0a493728a45c53c2043f54bb223184c7b8b88053/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L86)과 [NPC L73~74/L279](https://github.com/choeyeonggeol16-sketch/1234/blob/0a493728a45c53c2043f54bb223184c7b8b88053/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java#L73)에도 별도 점유/예약 map 생성 구조가 있다. 양 브랜치의 map generation 및 retirement 계약은 동일하다고 가정하지 않는다. Focus Wave의 더 엄격한 terrain identity 검증을 훼손하지 말 것.

## 2. 만료 예약 entry 잔류와 장시간 운영 문제 후보

- [PC reserveInternal/releaseReserve/getReservedBy L215~258](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L215-L258), [NPC L216~259](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java#L216-L259).
- 예약 값은 상위 32비트 objectId와 하위 32비트 만료 millisecond를 보관한다. 기존 최소 TTL은 140ms. signed int 차이로 만료를 판단한다.
- getReservedBy는 만료 시 0을 반환하지만 그 경로 자체에서 entry를 삭제하지 않는다. reserveInternal/checkAndPutReserve는 동일 좌표 예약을 덮어쓸 수 있고 releaseReserve, clear 및 맵 퇴역에서 제거하는 경로는 이미 존재한다.
- 따라서 정상 호출부가 항상 명시적으로 해제한다면 실제 잔류는 적을 수 있다. 반대로 이동 취소/실패/사망/타겟 변경 등에서 해제가 누락되거나 다시 방문하지 않는 좌표라면 만료 entry가 계속 남아 map.size 및 backing array가 증가할 수 있다. 실제 누적/증가 원인은 전수 호출 감사와 힙/JFR/장시간 부하로 확정한다.
- 만료 entry가 매우 오래 남는다면 하위 32비트 시간의 signed modular 비교가 약 2^31ms(24.86일) 범위를 넘어서 잘못 유효하게 해석할 가능성도 있다. 실제 TTL/최장 보관 시간, clock jump 및 wrap 경계를 테스트한다. 해결을 이유로 기존 TTL이나 시간 기준을 검증 없이 변경하지 않는다.
- clear()는 기존 map의 clear 호출이다. 실제 사용 중인 Agrona 버전에서 backing capacity가 자동 반환되는지 확인한다. entry 수 감소와 실제 배열 용량 감소를 별도로 측정한다.

## 3. NC 구조와 구분

[NC CWorldPlaneCollision](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/WorldCollision.h#L75-L112)은 3D 월드의 plane collision 및 spatial link 구조를 보관한다. NC CGeoData/InstantZone의 terrain과 collision 분리 구조는 기존 별도 보고서에서 다뤘다.

이번 수정은 NC에 RKern과 같은 타일별 예약 HashMap이 존재한다는 전제가 아니다. L1 고유 타일/점유/예약 동작을 유지하면서 실제 Java 메모리 비용을 개선하는 설계다. NC의 3D collision 구조를 그대로 이식하거나 기존 L1 길막 판정을 제거하지 않는다.

## 4. A단계 — 초기 용량/지연 생성

1. 모든 맵 context의 실제 점유 개체 수 및 reserve 수, capacity, 생성 여부 및 생존 시간을 계측한다. 일반 맵, 대형 사냥터, 소규모 던전, 인스턴스, 보스방의 분포를 분리한다.
2. 초기 점유 용량 16/32/64 등을 현행과 비교한다. 대형/밀집 맵에서 반복 resize가 심해지는 경우 실제 예상 population 또는 검증된 분포로 적정 초기값을 선택한다. 무조건 모든 맵을 동일한 작은 값으로 강제하지 않는다.
3. reserve map은 최초 유효 예약 시 기존 MapContext의 write lock 안에서 지연 생성하는 방식을 우선 검토한다. null은 예약 없음으로 처리한다. 단순 조회, 이동 예약 없는 맵, release 및 clear에서 불필요하게 생성하지 않는다. 동시 최초 생성/퇴역/읽기와 write lock publication을 검증한다.
4. 점유 map과 예약 map의 별도 책임, objectId=0 sentinel 및 전체 32비트 objectId/64비트 좌표 key 의미 유지. 신규 per-tile 객체, 박싱, lock, worker 또는 queue 추가 금지.
5. 기존 PC/NPC context 자체의 지연 생성과 read-only peekContext, terrain generation identity, retireMap을 유지한다. 불필요하게 생성되었다는 이유만으로 활성 context를 분리/삭제하면 기존 동시 실행의 소유권 보호가 깨질 수 있다. 일반 활성 맵 context 임의 퇴역 금지.

## 5. B단계 — 만료 entry 정리 및 배열 반환

1. 기존 reserve 등록/덮어쓰기/명시적 취소/release/clear 및 맵 삭제 호출을 조사하고 실제 만료 entry가 얼마나 남는지 재현한다. 정상 이동 완료 시 즉시 해제 정책과 기존 취소 시점은 보존한다.
2. getReservedBy의 만료된 entry를 정리하는 후보: 기존 read lock에서 값을 읽고 해제한 뒤 필요할 때 write lock을 얻어 현재 packed 값과 현재 시각을 재확인한 후 제거한다. read lock을 보유한 채 write lock으로 재진입하지 않는다. 그 사이 다른 owner 또는 동일 owner가 갱신한 유효 예약을 삭제하지 않는다. 호출자가 사용하는 반환값과 기존 선형화 의미를 분석한다. 만료 조회에 매번 write lock을 추가해 이동 hot path가 악화되면 별도 bounded 정리로 분리한다.
3. 조회된 좌표만 정리하면 다시 방문하지 않는 예약은 여전히 남는다. 기존에 있는 관리 실행 흐름 또는 예약 mutation 경로에서 충분히 작은 budget의 정리 작업을 수행하는 방식을 비교한다. 새 전용 스레드/타이머/worker/queue, per-reservation timer/node는 추가하지 않는다. 기존 관리 실행을 사용할 경우 직접 호출부를 확인하고 기존 소유권/주기를 보존한다.
4. bounded sweep 구현은 map mutation, Agrona remove의 cluster 이동, rehash/compact로 인해 cursor가 유효하지 않을 수 있다. 실제 라이브러리 구현을 확인하고 iteration 중 안전한 제거 및 재개를 검증한다. 여러 번의 부분 처리에서 영원히 검사되지 않는 entry가 없어야 한다. 모든 맵의 전체 예약을 매 tick 스캔하지 않는다. 맵이 유휴 상태여도 정리/retire 정책이 메모리 잔류를 방치하지 않는지 검증한다.
5. reserve map이 안전하게 비었을 때는 기존 write lock으로 null 반환을 검토한다. 반복 예약/해제에 따른 churn을 방지하는 정책을 A/B 비교한다. map이 크게 성장 후 감소하면 실제 Agrona의 compact/재구축 지원 여부와 비용을 검증한 뒤 hysteresis를 둔 축소를 고려한다. 점유 map은 현재 유효 점유를 유지한 상태에서 축소해야 한다. 매 이동/삭제마다 rehash/trim하거나 대형 맵을 장시간 write-lock으로 막지 않는다.
6. wall-clock 역행/전진, low32 wrap, long-running server, 오래된 stale entry를 검증한다. 기존 시간 표현으로 안전한 최대 보관 시간이 증명되지 않으면 wrap 문제를 별도 결함으로 보고하고 정확한 deadline 표현 또는 동등한 안전한 정리 방식을 비교한다. 시간 범위를 무리하게 축소하지 않는다.
7. A(초기 용량/지연 생성), B1(만료 정리), B2(용량 반환)를 각각 독립적으로 시험한다. 핵심 이동 경로의 성능이 악화되는 구성은 채택하지 않는다.

## 6. 변경 금지 및 동시성 조건

- [PC coordinate cross gate L22~74](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L22-L74): PC/NPC 공용 좌표 gate, source/destination gate 순서와 peer check 유지.
- [NPC getLiveReservedBy L42~51](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java#L42-L51): 죽은 owner의 예약 정리 및 재조회 의미 유지. world lookup을 MapContext StampedLock 내부로 옮겨 새로운 교착 경로를 만들지 않는다.
- [NPC claimLandingTile L351 이후](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java#L351): 린드 착지의 특정 PC 타일 겹침 예외 보존.
- [WorldCollisionHash L43](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/WorldCollisionHash.java#L43), [L1WorldMap.removeMap L88~101](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/map/L1WorldMap.java#L88-L101): 기존 terrain unpublish 및 정확한 맵 generation 점유 context 퇴역 유지. 이전 context의 늦은 callback이 새 맵 예약/점유를 삭제하지 못하도록 검증.
- NPC 공격 자리 선점, 좁은 1대1 통로, 펫/서먼/컴패니언 길막, 타겟 변경, 랜덤워크 3~6칸 후 6초 휴식, 기존 지오데이터/LOS 및 문 충돌 판정을 변경하지 않는다.
- 예약 제거는 유효한 실제 점유 제거와 다르다. 좌표 예약이 만료되었다는 이유로 NPC/PC 실제 점유를 삭제하지 않는다. 죽음/이동/퇴역 시 정상 점유 해제의 기존 계약을 보존한다.
- 새 전역 락/스레드/큐/공통 네트워크 수정 금지. 성능 때문에 안전성 제거 금지. 기존 클래스/메서드 이름을 유지하되 중복 내부 코드의 통합은 실제 책임과 동작이 같은 경우에만 검토한다.

## 7. 구현 담당자 필수 독립 검증

1. 실제 최신 통합 SRC, commit/ZIP SHA256, 의존성/Agrona 버전을 고정한다. 실제 Java 21 전체 컴파일, 기존 테스트 실행, 모든 reserve/occupy/move/release/cancel/retire 호출 경로 목록 작성.
2. 원본/변경본 비교: 예약 없음, 최초 예약, 동일 owner 갱신, 다른 owner 거부, 정확한 TTL 경계, 만료 후 재예약, 명시적 취소, 이동 실패/성공, 서로 다른 좌표, objectId 재사용, 0 sentinel, clock jump/low32 wrap 및 장기 잔류. 이전 예약만 제거되고 유효한 새 예약은 보존되는지 확인한다.
3. 동시성: PC↔NPC 동일 타일 이동 경쟁, 2 NPC/2 PC 경쟁, 역방향 이동, 예약 갱신과 sweep/lookup cleanup 동시, null map 최초 생성/반환 경쟁, compact 중 lookup/put/remove, 맵 교체/삭제 및 재사용. deterministic interleaving과 장시간 stress에서 중복 점유, 잘못된 차단, lost reservation, stale release, deadlock 0건.
4. 실제 게임: 20마리 이상 동시 추격/공격 자리 인계, 1대1 길막/타겟 변경, 몬스터끼리 길막과 랜덤워크, 펫/서먼/컴패니언, PC 이동 및 PSS, 텔레포트, 사망/부활, 문/지형/LOS, 린드 착지, 인스턴스 종료·같은 ID 재생성, 로그아웃 및 서버 재시작을 원본과 비교한다.
5. 실제 누적 재현: 명시적 해제 없는 만료 좌표를 10만~100만 개 이상 순차 등록하는 별도 stress, 일반 게임의 정상 예약/이동 부하와 구분. 예약 만료 후 재방문하지 않는 좌표 및 유휴 맵, 반복 생성/삭제 인스턴스, 24시간 이상 soak 및 가상 시계 장기 시험. map.size/capacity와 만료/유효 entry 수를 시간별로 기록하고 메모리가 안정되는지 확인한다.
6. 메모리 A/B: 실제 100/500/1000개 등 활성 맵 분포, PC 1000/5000명 및 NPC 5만/10만 개의 별도 stress, 초기/고수위/정리 후 retained heap. JOL/힙덤프/histogram/JFR, map backing long[] 용량, map/context 수, allocation/GC를 기록한다. 실제 수치와 가정 시나리오를 구분한다.
7. CPU/지연 A/B: 동일 JVM/GC/하드웨어/부하에서 기존/A/B1/B2/검증된 조합을 최소 5회 반복. 이동·점유·예약 조회/갱신 비용, map rehash/compact 시간, StampedLock 및 coordinate gate contention, CIO/NPC tick p95/p99/max 지연, 이동/전투 처리량, GC를 기록한다. 대형 맵 및 예약 폭주에서 tail latency 악화 여부를 확인한다.
8. **채택 기준:** 기존 점유 및 예약 결과, 이동/AI/전투/맵 격리 회귀 0건. 만료 entry의 무기한 잔류를 막되 유효 예약 제거 0건. 실제 총 retained heap 개선 및 게임 응답성 유지가 입증된 단계만 적용한다. 실측 실패/미검증 단계는 제외하고 보고한다.

## 8. 결론 및 제한

초기 용량 감소는 다수의 작은 맵에서 유리할 가능성이 있고, reserve lazy allocation은 예약이 없는 맵의 비용을 제거할 수 있다. 만료 entry 잔류 및 backing array 고수위 문제는 장시간 운영 메모리 증가 후보이므로 우선 실측한다. 기존 명시적 해제에 의해 실제 운영에서 누적이 발생하지 않을 수도 있다. 실제 힙덤프와 호출 경로 검증 전 누수 또는 수백 MiB 절감을 확정하지 않는다.

이번 커밋은 보고서 한 개만 추가한다. 실제 생산 소스 및 DB는 변경하지 않았다.

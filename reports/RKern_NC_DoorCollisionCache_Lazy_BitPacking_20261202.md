# RKern 문 충돌 캐시 지연 생성 및 비트 압축 개선 보고서

- 작성일: 2026-12-02 (KST)
- 범위: 문 충돌 캐시만. 실제 Java 소스는 수정하지 않는 설계/검증 지시서.
- RKern 확인 기준: `b71fbe106ca1f92ca7a914cde50af0312578a993`
- NC 비교 기준: `luannbr/Open_LU4_L2OFF@abbb2e5f474d40cf12539a8e97fddc52474ed95e` (LU4 OFF 복원 소스).

## 1. 결론

현재 RKern은 모든 L1V1Map 생성 시 문 닫힘 여부를 저장하는 native memory를 전체 타일 수만큼 확보한다. 문이 전혀 없는 맵도 동일한 비용을 부담한다. 최초 유효한 양수 문 충돌 등록까지 이 메모리를 할당하지 않도록 바꾸고, 추가로 타일당 1 byte를 1 bit로 압축하는 별도 A/B 검증을 수행한다. 이동/공격 경로의 저비용 O(1) 직접 조회는 유지한다.

우선 A: 지연 생성만 적용한 경로의 동작 등가성과 성능을 검증한다. B: 지연 생성 + bit packing을 검증한다. 비트 압축은 경로 판정 비용과 동시성 검증 결과에 따라 채택한다. 실행 시 사용자가 별도 JVM 옵션을 바꿀 필요는 없어야 한다.

## 2. 실제 소스 근거

- [RKern L1V1Map.java](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/map/L1V1Map.java)
  - 23~32행: `Arena.ofAuto()`, 지형 MemorySegment, `volatile MemorySegment _closedDoorCache`, `TLongIntHashMap closedDoorCounts`, byte acquire/release VarHandle.
  - 93, 141, 157행: 원본 맵 두 생성자와 복사 생성자가 `initDoorCache()` 호출.
  - 659~671행: width * height native byte 할당, 타일별 acquire/release 조회·저장.
  - 679~713행: 조회 시 null 허용; 현재 synchronized `AdjustClosedDoor()`는 null이면 바로 반환한다. 이 부분을 수정하지 않고 생성자 할당만 제거하면 모든 문 충돌이 누락된다.
  - 699~712행: 중첩 충돌 횟수는 이미 primitive TLongIntHashMap으로 지연 생성하며, 0↔양수 전환 때만 캐시와 door version을 갱신한다.
  - 468~488, 570~572, 718~800, 946~977, 1044~1193행: 화살, 존재 여부, ray trace, 일반 지오 이동, NPC 대각선 우회 경로. 확인한 읽기 경로는 이미 캐시 null을 허용한다.
- [RKern L1Map.java](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/map/L1Map.java#L133-L174): 외부 API 및 AtomicInteger door version 유지.
- [RKern L1WorldMap.java](https://github.com/choeyeonggeol16-sketch/1234/blob/b71fbe106ca1f92ca7a914cde50af0312578a993/rkern/src/l1j/server/server/model/map/L1WorldMap.java): 인스턴스 복제·등록·세대별 제거 경로. 서로 다른 맵 세대의 동적 상태가 섞여서는 안 된다.

### NC 비교

- [NC CInstantZone 정의](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.h#L454-L547): CollisionCheckMap, AreaOnOffMap, DoorMap 등 개별 인스턴스에 필요한 상태를 별도로 보관한다.
- [NC InitArea / InitDoor / Activate](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.cpp#L3456-L3625): 충돌/영역 상태 조회, 해당 인스턴스에서 필요한 문 객체만 복제하여 zone ID 지정 후 월드에 등록한다.

NC에서 확인한 구조적 원칙은 정적 지형과 인스턴스별 문/충돌 상태의 분리다. NC가 타일당 1비트 캐시를 사용한다고 확인한 것은 아니다. 비트 압축과 지연 할당은 L1의 기존 2D 타일 캐시에 맞춘 RKern 최적화이며, NC의 전체 지형 및 문 처리 구현과 동일하다고 주장하지 않는다.

## 3. 구현 지시

### A. 최초 충돌 등록 시 지연 생성

1. 세 생성자의 `initDoorCache()` 호출을 제거한다. 캐시는 초기 null로 유지한다.
2. `AdjustClosedDoor(x,y,delta)`의 기존 synchronized writer 구간을 유지한다. 새 락, 스레드, 큐, per-tile 객체를 추가하지 않는다.
3. 기존 좌표 범위 검증을 유지한 뒤 최초 상태를 검사한다. 카운트 맵 미생성 상태의 delta <= 0은 기존대로 무시한다. 정상적인 최초 양수 delta일 때만 필요한 native memory와 카운트 맵을 준비한다. 할당 실패 시 카운트만 갱신되거나 잘못된 캐시가 발행되지 않도록 준비 순서를 정한다.
4. 최초 충돌의 카운트와 캐시 비트를 갱신한 뒤 완성된 segment를 volatile 필드에 게시한다. 이어서 기존 door version을 증가시킨다. null 참조를 캡처한 기존 읽기 작업은 이전 상태를 관찰할 수 있으므로 기존 경로 버전 검증 및 실행 순서와의 호환성을 시험한다. 전체 이동/문 변경의 새로운 선형화 보장을 주장하지 않는다.
5. 후속 갱신은 현재와 동일한 0↔양수 전환 조건에서만 캐시/버전을 갱신한다. 이미 카운트 맵이 있는 상태의 음수 underflow 예외 동작, 0 delta, 범위 밖 좌표 동작을 보존한다.
6. 모든 문이 다시 열려도 캐시를 반복적으로 제거하거나 재할당하지 않는다. 맵 수명 동안 1회 확보 후 재사용한다. `Arena.ofAuto()`와 독자의 segment 참조 수명을 유지하며 임의의 조기 close 또는 별도 arena 도입을 하지 않는다. 맵 제거 시 기존 참조가 해제된 뒤 회수되는 방식은 동일하다.
7. 기본 맵과 인스턴스 맵의 캐시는 공유하지 않는다. 전체 지형 공유, 점유 자료구조, 문 객체 생성·삭제 로직 개편은 이번 범위 밖이다.

### B. 타일 1 byte → 1 bit (별도 성능 검증)

기존 `MemorySegment`와 byte VarHandle을 재사용하는 packed-byte 방식을 첫 후보로 한다. 타일 번호의 하위 3비트로 해당 비트를 결정하고 나머지로 byte index를 계산한다.

```java
// 개념 코드: 기존 선언·좌표 검증·동기화 및 예외 정책과 통합할 것.
long tiles = (long) _mapWidth * _mapHeight;
long bytes = (tiles + 7L) >>> 3;

long tile = tileOffset(ix, iy);
long index = tile >>> 3;
int mask = 1 << (int) (tile & 7L);
int bits = ((byte) DOOR_TILE.getAcquire(door, index)) & 0xff;
boolean closed = (bits & mask) != 0;

// writer: 기존 AdjustClosedDoor synchronized 범위 안에서만 실행
int updated = newClosed ? (bits | mask) : (bits & ~mask);
DOOR_TILE.setRelease(door, index, (byte) updated);
```

- `rawDoorLocal()` 읽기/쓰기 내부에만 주소/마스크 변환을 집중하고 기존 호출부의 판정 의미는 변경하지 않는다.
- 같은 byte에 있는 다른 문 비트를 보존한다. 모든 쓰기가 기존 단일 synchronized writer 안에서 이루어지는지 전체 참조 검색으로 증명해야 한다. 그 전제하에서는 별도 CAS 루프가 불필요하다.
- 기존 acquire/release 메모리 가시성, volatile segment publication, 중첩 카운트, door version을 유지한다.
- Java 21 FFM VarHandle의 실제 접근 좌표 및 segment bounds를 컴파일·실행으로 확인한다. 인덱스/용량 계산은 long으로 수행하고 마지막 부분 byte를 올림 처리한다.
- 조회마다 객체, slice, 배열, boxing, 해시 검색 또는 락을 추가하지 않는다. bit packing이 이동·ray trace hot path에서 회귀하면 지연 생성만 채택한다.

## 4. 예상 절감 (문 캐시 payload만)

T = width × height. 기존 T bytes, 지연 생성 A는 문 충돌 미등록 맵 0 bytes / 등록 맵 T bytes, B는 미등록 맵 0 bytes / 등록 맵 ceil(T/8) bytes.

| 맵 크기 | 기존 캐시 | 문 없는 맵 개선 후 | 문 등록 맵 bit packing | 등록 맵 절감 |
|---|---:|---:|---:|---:|
| 256×256 | 64 KiB | 0 | 8 KiB | 56 KiB |
| 512×512 | 256 KiB | 0 | 32 KiB | 224 KiB |
| 1024×1024 | 1 MiB | 0 | 128 KiB | 896 KiB |

예: 512×512 맵 100개가 모두 문 충돌 미등록 상태라면 기존 door cache 25 MiB를 절약한다. 모두 문이 등록되면 bit packing으로 25 MiB → 3.125 MiB, 21.875 MiB 절약한다. 타일 수가 8의 배수인 맵에서 등록된 캐시 payload 감소율은 87.5%다.

이 수치는 지형 segment, 카운트 맵, 객체/allocator 오버헤드 등을 제외한 계산값이다. 실제 전체 맵 수, 크기, 문 배치 분포와 NMT/RSS는 아직 측정하지 않았다. 힙덤프만으로 off-heap payload 절감량을 판단하지 않는다.

## 5. 필수 검증

- 최신 작업 브랜치가 b71fbe1 이후 변경되었다면 그 최신본을 우선 사용하고 아래 대상 코드가 아직 동일한지 대조한다.
- 전체 소스에서 AdjustClosedDoor, rawDoorLocal, bumpDoorVersion, isClosedDoorCached, isExistDoor, isMovePassableGeo, isMovePassableGeoNpc, isRayTraceable, isArrowPassable, 문 생성/열림/닫힘/파괴/삭제, 경로 캐시 버전 참조를 전수 확인한다. 실제 문 객체 클래스 및 모든 외부 호출부는 이 보고서 작성 시점에 전수 확인하지 못했다.
- 원본/A/B 동작 대조: 문 없는 맵, 최초 문 생성/닫힘, 열림/재닫힘, 문 제거, 중첩된 문 두 개를 순차 해제, 0 delta 및 잘못된 음수 등록, 범위 밖 좌표, 비트 경계 7/8 및 마지막 타일, 서로 다른 맵과 인스턴스 ID 재사용. 카운트/bit/version이 원본과 같은 논리 상태여야 한다.
- 8방향 이동 및 NPC 대각선 중간 타일 검사, 화살/공격 ray trace의 기존 최종 타일 예외 포함 동일 판정. 지형 벽 bit 및 점유 정책 변경 금지.
- 복수 writer + reader 반복 시험: 같은 byte의 서로 다른 비트 동시 변경, 첫 게시 직후 조회, 반복 open/close, 문 버전 기반 경로 무효화, 맵 제거 중 독자의 기존 참조 수명.
- 원본/A/B Java 21 실제 클래스 컴파일 및 회귀; 테스트 harness와 실제 게임에서 문을 열고 닫으며 이동/추격/투사체 검증.
- 동일 크기/문 분포/조회 비율에서 최소 5회 반복 A/B/C(원본/A/B). 맵 초기화 시간, native payload, RSS/NMT(지원되는 추적 범위 확인), 순수 문 조회/8방향 이동/ray trace 처리량, CPU/op 및 지연 분포를 비교한다. warmup 및 동일 환경 필수. 유의한 hot path 회귀가 있으면 B를 채택하지 않는다.
- 실제 소스 수정 범위는 원칙적으로 L1V1Map.java 하나. 호출부 수정이 필요하다는 근거가 있는 경우에만 최소 변경하고 이유를 기록한다. 다른 월드/네트워크/NPC AI/DB 구조를 변경하지 않는다.

## 6. 현 상태

소스 기반 설계 보고서만 작성했다. production 코드를 수정하지 않았으며 컴파일, 실전 회귀, 메모리 실측, 성능 향상 검증은 아직 수행하지 않았다. 차후 작업은 A/B 구현 및 검증으로 시작한다.

# RKern NC 방식 CGeoData / CInstantZone 정적 지형 공유 및 인스턴스 상태 분리

- 작성일: 2026-12-03 KST
- 분석 기준: [focus-wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [cgeodata 0a493728a45c53c2043f54bb223184c7b8b88053](https://github.com/choeyeonggeol16-sketch/1234/commit/0a493728a45c53c2043f54bb223184c7b8b88053), [NC Open_LU4_L2OFF 복원본](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e). 작성 직전 두 브랜치 HEAD 재확인. 두 브랜치는 서로 다른 이력을 가지므로 최신 배포 SRC에 필요한 변경이 모두 반영되었는지 확인한 뒤 작업한다.
- 목표: 인스턴스마다 전체 정적 지형 native memory를 복제하지 않고, 공용 CGeoData를 참조하며 실제 변경된 통행·문·충돌 상태만 독립적으로 유지한다.
- 범위: 지형 저장/맵 복제/인스턴스 생명주기와 이에 직접 연결되는 이동·LOS·문 캐시의 호환성 검증. 전투 수식, NPC AI 정책, 네트워크, DB 및 던전 게임 규칙은 변경하지 않는다.
- 상태: 소스 대조 및 구현 지시서. 생산 코드 변경 및 실측 미수행.
- **절대 적용 조건: 기존 게임 동작과 던전 격리가 유지되어야 한다. 실제 JDK21 전체 컴파일, 원본/변경 비교, 동시성, 인게임 및 성능 검증을 구현 담당자가 직접 실행한다. 불합격 또는 핵심 미검증 상태의 구현은 운영에 적용하지 않는다.**

## 1. NC 원본에서 확인된 구조

| NC 실제 클래스/메서드 | 확인된 동작 |
|---|---|
| [CWorld::Inst / InitGeo](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/WorldCommon.cpp#L40) | 공용 world의 m_geo에 CGeoData를 생성한다. |
| [CGeoData](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/GeoData.h#L222) | 지오데이터 소유 클래스이며 복사 생성자/복사 대입이 삭제되어 있다. |
| [CInstantZoneManager::CreateInstantZone](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.cpp#L2000) | zone template Copy 및 private container 확보로 인스턴스를 생성한다. |
| [CInstantZone 복사 생성자](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.cpp#L888) | m_const를 공유하고 충돌/지역 설정을 복사한다. 실행 중인 creature/item/door/user 목록은 새로 시작한다. 전체 지오데이터 복제 경로가 아니다. |
| [CInstantZone / CInstantZoneConst](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.h#L455) | 인스턴스별 객체, 문, 사용자, 지역 및 충돌 활성화 상태를 관리하고 공용 const 정의를 참조한다. |
| [CInstantZone::InitDoor](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.cpp#L3566) | CDoor를 복제한 뒤 SetInZoneID(Id()), 해당 zone에 등록한다. |
| [CInstantZone::Activate](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/InstantZone.cpp#L3613) | InitArea → InitDoor → InitNPC 순서로 실행 상태를 구성한다. |
| [CWorldObject::IsInRange](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CWorldObject.cpp#L147) | 좌표 거리와 GetInZoneID를 함께 판정한다. 별도의 ignoreZone 인자 경로도 존재한다. |
| [CGeoData::CanSee](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/GeoData.cpp#L1862) | 공용 지형의 projectile 선 판정 후 world plane collision에 inZoneId를 전달한다. |
| [CWorldPlaneCollision 계열 구현](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/WorldCollision.cpp) | 충돌 활성 여부를 해당 CInstantZone::GetCollisionCheck로 확인하는 경로가 존재한다. |

핵심: NC는 공용 지오데이터와 인스턴스별 실제 객체/충돌 상태를 분리한다. CGeoData 전체가 절대로 수정되지 않는다는 뜻은 아니다. RKern에서는 공용으로 사용하는 정적 타일 payload만 immutable/read-only로 만들고, 현재 변경 가능한 데이터는 별도 상태로 분리하는 방식으로 적응한다. NC의 3D 지형, private container, 네이티브 잠금 구조를 L1 Java 서버에 무비판적으로 복제하지 않는다.

## 2. 현재 RKern에서 확인한 문제

- [focus-wave L1V1Map.java L148](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/map/L1V1Map.java#L148) / [cgeodata L1V1Map.java L147](https://github.com/choeyeonggeol16-sketch/1234/blob/0a493728a45c53c2043f54bb223184c7b8b88053/rkern/src/l1j/server/server/model/map/L1V1Map.java#L147): 복사 생성자에서 _mapArena.allocate(width*height,1) 및 _map.copyFrom(source._map)을 수행한다. 인스턴스마다 전체 타일 MemorySegment가 중복된다.
- [focus-wave L1V1Map.java L405](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/map/L1V1Map.java#L405): setPassable은 기존 byte 타일의 0x80(BITFLAG_IS_IMPASSABLE)을 set/clear한다. 따라서 원래 mutable _map 참조를 그대로 공유하면 원본 및 다른 인스턴스의 통행 상태가 오염된다.
- [focus-wave L1V1Map.java L665~708](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/map/L1V1Map.java#L665): 닫힌 문 캐시는 처음 유효한 AdjustClosedDoor에서 width*height 바이트를 지연 할당한다. closedDoorCounts는 중첩 문 collision reference count를 보유한다. [cgeodata L696](https://github.com/choeyeonggeol16-sketch/1234/blob/0a493728a45c53c2043f54bb223184c7b8b88053/rkern/src/l1j/server/server/model/map/L1V1Map.java#L696)도 전체 byte 캐시를 할당한다. 기존 별도 문 캐시 최적화 보고서와 중복 구현하지 않는다.
- [L1V1Map.java L725](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/map/L1V1Map.java#L725), L951/L1044 등은 LOS 및 이동용 최적화에서 raw MemorySegment를 직접 읽는다. cgeodata 쪽에도 raw 접근이 존재한다. setPassable만 바꾸어서는 등가가 되지 않는다.
- [L1WorldMap.java L62~104](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/map/L1WorldMap.java#L62): tryCloneMap은 numeric ID를 예약하고 복사 후 게시, removeMap(expected)는 객체 identity를 확인해 해당 세대만 제거하고 점유/함정을 퇴역시킨다.
- [CInstantZoneManager.java L137~159](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/instance/CInstantZoneManager.java#L137): 기존 원본 맵을 빌리는 borrowed 방식과 새 ID로 복제하는 방식이 이미 구분된다. [retire L193](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/world/instance/CInstantZoneManager.java#L193) 등 기존 정리 책임을 유지한다.
- [WorldCollisionHash.java L44~47](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/WorldCollisionHash.java#L44), [TileOccupancy.java L275~308](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancy.java#L275), [TileOccupancyNpc.java](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/character/TileOccupancy/TileOccupancyNpc.java): PC/NPC 점유·예약은 이미 개별 map ID와 L1Map 객체 세대 단위로 관리된다. 이를 공용 지형의 baseMapId로 변경하면 안 된다.
- [PathNodeWorld.java L150/L473](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathNodeWorld.java#L150), [PathFinder.java L685~731](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathFinder.java#L685): 정적 그래프 lookup과 활성 여부가 mapId에 의존한다. 인스턴스 ID와 baseMapId를 무조건 치환하면 기존 그래프 사용 조건/경로가 달라질 수 있다.

## 3. 클래스 이름 — NC 원본 이름 우선 적용

| 현재 역할 | 목표 이름/책임 |
|---|---|
| CGeoData (focus-wave에는 기존 정적 CanSee 진입점 존재) + L1V1Map의 타일 backing storage | **CGeoData**: NC 이름 그대로 공용 정적 지형의 소유 및 조회. 기존 CanSee API와 최신 지오데이터 수정 내용을 보존/통합한다. 같은 이름의 중복 클래스 금지. |
| 인스턴스 설정 | **CInstantZoneConst**: NC 원본 명칭. 기존 설정이 여러 인스턴스에서 실제로 중복되는 경우에만 immutable 공용 정의 책임을 기존 구조에서 추출/통합한다. 이미 동등한 정의가 있으면 새 클래스 없이 정리한다. |
| CInstantZone | **CInstantZone**: 그대로 유지. 고유 zone/map ID, 실제 인스턴스 상태 및 수명 관리. |
| CInstantZoneManager | **CInstantZoneManager**: 그대로 유지. 생성·예약·공개·퇴역. |
| CDoor/CDoorDB | **CDoor/CDoorDB**: 기존 NC 이름 유지. 문 개폐/충돌 상태는 해당 인스턴스 소유. |
| WorldCollisionHash | **CWorldCollisionHash**: NC식 이름 변경이 필요한 경우 이번 직접 충돌 호출부에 한정해 전 참조를 정리한다. 기존 점유 알고리즘 및 예약 의미는 수정하지 않는다. 단 이름 변경만으로 리스크가 크면 기존 책임을 유지하고 별도로 기록한다. |
| L1Map / L1V1Map / L1WorldMap | 기존 L1 map ID 및 게임 API의 어댑터/등록 책임. CGeoData와 중복된 지형 소유는 제거하되 L1 호환 어댑터를 즉시 없애거나 CWorld와 이름 충돌을 만들지 않는다. NC에 없는 per-map wrapper를 원본 클래스라고 주장하지 않는다. |

클래스명은 NC의 실제 원본 역할과 맞추고, 기존 클래스/호출부를 통합한다. 명칭만 바꾼 이중 wrapper를 남기지 않는다. 위에서 CInstantZoneConst는 선택적인 공용 정의 책임, CWorldCollisionHash는 필요 시 이름 정리이며 무조건 새 클래스나 범위 밖 전역 리팩토링을 요구하지 않는다. 사용자의 지형 공유 요청과 직접 관련 없는 호출부/AI 정책은 변경 금지.

## 4. 구현 방향

### A. CGeoData 공용 정적 지형 (가장 먼저 독립 적용)

- 원본 맵의 width/height/좌표 원점 및 실제 타일 payload를 보유하는 공용 CGeoData를 사용한다. 동일 지형을 참조하는 인스턴스는 새로 width*height MemorySegment를 allocate/copy하지 않는다. segment는 read-only로 공개하며 mutable 원본 alias를 통한 수정도 금지한다.
- 각 인스턴스는 독립 L1Map 객체, 고유 map ID, baseMapId, 지역/맵 속성, 기존 world publication identity를 유지한다. 원본 L1Map 객체 자체를 모든 인스턴스에 반환하지 않는다.
- 기존 mapId==4 특수 경계 및 좌표 변환, x-major 배치, signed byte/비트 처리, null map 및 out-of-range 반환 의미를 보존한다. baseMapId와 실제 mapId의 의미를 혼동하지 않는다.
- 공용 데이터의 수명은 참조 중인 인스턴스보다 길어야 한다. 기존 Arena.ofAuto 사용 또는 최신 방식에 맞는 ownership을 유지한다. 원본 맵 교체/리로드 후 구세대 인스턴스는 자신의 기준 지형을 안전하게 계속 사용하거나 기존 정책에 따라 퇴역한다. 한 인스턴스 제거 시 공유 segment가 닫히거나 use-after-close가 발생하면 안 된다.
- 정적 데이터 자체를 수정하는 관리/로딩 호출부가 있으면 전수 확인. 필요한 경우 새 template generation 또는 안전한 COW 처리. 기존 복사 시점 의미와 달라지는 live propagation 금지.

### B. setPassable의 동적 상태 분리

- 0x80 비트의 실제 변경 책임을 각 map generation에 유지한다. 다른 정적 타일 비트는 공유한다.
- 타일별 독립 bitset/희소 override/page COW 후보를 비교한다. 변경 없는 인스턴스에는 동적 배열을 불필요하게 생성하지 않는다. 원본 지형의 0x80 초기값이 켜진 경우 clear도 가능해야 한다. 단순 OR 블록 bitset만으로 setPassable(true)를 누락하지 않는다.
- 기존 복사 생성자가 source의 당시 0x80 변경을 함께 복사한다는 의미를 보존한다. 원본→복제 A→복제 B 등 복제 체인, 복제 이후 원본 수정, 이미 변경된 원본의 복제, source 변경과 복제 경쟁을 테스트한다. 각 독립 snapshot의 기존 의미가 보존되어야 한다.
- 현재 accessTile/rawTileLocal/getTile/getOriginalTile/isTileBlocked/isPassable/isUserPassable/isArrowPassable, isRayTraceable/직선 이동/대각선 및 직접 MemorySegment 접근을 전수 조사한다. 정적 정보만 필요한 읽기와 현재 유효 통행 상태를 필요한 읽기를 분리하되 기존 판정식을 변경하지 않는다. 모든 raw 접근 경로가 해당 instance overlay를 적용해야 하는지 실제 기존 의미와 비교한다.
- getRawTiles/copyRawTilesTo 및 맵 캐시 저장은 기존과 동일한 논리 타일 스냅샷을 반환. 공유 원본만 반환하여 변경 bit가 누락되지 않게 한다.
- 기존 acquire/release, map publication 및 변경 가시성을 보존. 동적 bitset word의 병렬 read-modify-write에서 다른 타일 갱신이 유실되지 않도록 검증. 새 per-tile 객체/락, 전역 락, 스레드, 큐 금지.
- 기본 맵에 변경 overlay가 없는 경우의 hot path와 변경이 있는 인스턴스 경로를 각각 측정한다. 무조건 복잡한 sparse lookup을 모든 타일 조회에 추가하지 않는다.

### C. 문 상태, 점유 및 인스턴스 생명주기

- 기존 closedDoorCounts의 중첩 충돌 참조 수와 doorVersion, 닫힌 문 캐시를 인스턴스마다 독립 유지한다. tile당 byte 대신 bitset/희소 cache는 기존 별도 문 캐시 보고서의 검증 결과를 우선 재사용한다. 이미 적용되었다면 재작업하지 않는다.
- 문 캐시의 direct reads/writes 및 raw LOS, 열림/닫힘 전후 경계를 모두 검증. 다른 instance의 동일 좌표 문과 원본 문은 간섭 금지.
- PC/NPC 점유, reservation, AOI, 바닥 아이템, 함정, 문, 지역 속성, 몬스터 스폰 및 타이머는 실제 map identity/generation 단위로 유지. 공용 CGeoData의 ID를 동적 상태의 키로 사용 금지.
- CInstantZoneManager의 clone/borrow 구분, 기존 ID 예약 및 중복 방지, failed-create rollback, drain/evacuation, pending corpse/ground receipt, map retirement, trap retirement, 동일 숫자 ID 재사용 정책을 보존.
- 공유 정적 지형은 다른 zone이 참조하면 유지. 해당 인스턴스의 overlay와 실행 상태만 제거. 원본 맵 borrowed run의 기존 해제 정책을 복제 인스턴스와 섞지 않는다.
- PathNodeWorld 정적 그래프는 실제 동일 template generation/geometry일 때 공유 가능성을 별도 비교한다. 기존 PathNodeMaps 활성화 조건과 graph 없는 맵의 fallback을 보존. 경로 결과/waypoint cache/doorVersion/동적 이동 판정은 실제 인스턴스 기준. 그래프 공유를 이번 필수 변경으로 강제하지 않는다. 기존 길찾기 workspace 최적화와 분리해서 테스트.

## 5. 메모리 계산 예시 — 실측이 아님

동일 1024×1024 타일의 인스턴스 100개, 모두 문 캐시를 실제 생성, 모두 별도 동적 통행 bitset이 필요한 경우:

| 항목 | 현재 payload | 개선 후보 payload |
|---|---:|---:|
| 인스턴스 정적 지형 | 100 MiB | 공용 1 MiB (원본 포함 기준) |
| 인스턴스 문 캐시 | 100 MiB | 12.5 MiB |
| 인스턴스 동적 통행 | 기존 타일에 포함 | 12.5 MiB |
| 합계 예시 | 200 MiB | 26 MiB |

비교에서 현재 원본 1 MiB 및 객체/참조 count/hash/페이지 헤더 등은 생략했다. 원본과 모든 인스턴스 합산의 정확한 수치는 실제 할당을 계측한다. 문 bitset이 이미 적용된 빌드는 기존 기준부터 달라진다. 위 수치는 단순 계산상 약 87% 절감 후보이며 운영 실측이 아니다. 실제 변경 타일 밀도/문 수/인스턴스 수/원본 수, native memory와 Java heap을 따로 측정한다.

## 6. 구현자 필수 검증 — 실패 시 적용 금지

1. 실제 최신 배포 SRC/커밋/ZIP SHA256 및 모든 copyMap/cloneMap/tryCloneMap/borrow, setPassable/raw tile/door/LOS/점유, CInstantZone 관련 호출부를 전수 조사한다. 기존 focus-wave/cgeodata 및 이전 보고서 변경의 통합 여부를 확인한다. 기존 사용자 변경을 되돌리지 않는다.
2. 원본 생산 코드의 전체 타일 복제를 독립 oracle로 사용한다. 고정 seed/실제 맵 표본에서 모든 타일 및 8방향 이동, 대각선, NPC/PC/화살/마법 LOS, 직접 이동/경로 판정, 원점/경계/특수 map ID, 통행 bit set/clear, 원본 dirty 복제, 복제의 복제, raw snapshot 바이트를 비교한다. 기존 동작 차이는 임의로 정상 처리하지 않는다.
3. 동일 지형의 A/B 인스턴스 및 원본 맵에서 동일 좌표에 각각 PC/NPC/문/함정/아이템을 생성. A만 문 닫기/열기, 중첩 문 count, A만 setPassable 및 이동 예약/해제, A만 몬스터 공격/시야/스폰/아이템 줍기. B 및 원본에 통행·공격·시야·AOI·점유·아이템·문 상태가 전혀 전파되지 않아야 한다.
4. 실제 던전에서 생성→진입→파티 이동→문 개폐→NPC 추격/공격→드롭/보상→시간 종료→퇴장→제거→재입장을 확인. 다수의 동일 던전 동시 실행, 기존 borrowed 던전, 맵별 설정/인스턴스별 난이도/지역 속성, 리로드와 진행 중 dungeon의 기존 규칙을 검증한다.
5. 동시 복제/원본 변경, 동일 word의 다른 tile 동시 갱신, 문 변경과 LOS/이동 경합, ID 예약 실패, 텔레포트 실패, 퇴역 중 pending receipt, trap cleanup, 즉시 ID 재사용, old callback/release, 원본 리로드/교체, GC 및 native memory lifetime을 테스트. 새 generation 오염, stale reference, use-after-close, memory leak 금지. 실제 인게임 전투와 던전 생성/해제 soak 필수.
6. JDK21 전체 의존성 컴파일 및 기존 geodata/LOS/NPC 이동/던전/CacheD receipt 관련 회귀를 직접 실행한다. 동일 지형에서 공격 가능한 자리가 막히거나 막힌 문을 공격/통과하는 회귀를 재현 검사한다. 20마리 NPC 동시 추격/공격 및 실제 게임 플레이 확인.
7. A=기존 전체 복제, B=공유 지형+독립 overlay, C=bitset/희소/COW 후보 및 문 캐시 후보를 각각 동일 조건에서 A/B 측정. 작은/큰 맵, 1/10/100/500 인스턴스, 변경 타일 희소/밀집, 문 0/다수, 동시 5천 PC/5만 NPC 목표 합성 부하. 지형 native memory 할당량/실제 RSS/heap retained bytes, 생성 및 제거 시간, tile access/LOS/이동 CPU/op, p99, GC, 경합, 반복 생성/삭제 후 잔존 메모리 측정. 필요하면 JFR/JOL 및 JVM NMT 지원 범위와 실제 native allocation 계측을 병행한다. native 메모리 반환과 프로세스 RSS의 차이를 구분한다.
8. **기존 동작 동일 + 안정성 검증 + 실측 이점**을 충족한 변경만 적용한다. 일반 월드 hot path가 느려지거나 던전 격리·경로 결과가 달라지면 수정 후 재검증하거나 제외한다. 테스트 작성만 하고 완료 처리 금지. 실행 명령, 환경, fixture/seed, 반복/워밍업, raw 결과, 실패/미검증 범위 및 실제 변경 파일을 제출한다. 실제 클라이언트 및 필요한 DB 환경이 없으면 운영 적용 완료로 주장하지 않는다.

## 결론

NC의 CGeoData / CInstantZone / CInstantZoneManager / CDoor 책임을 따르고, 공용 지형 데이터만 공유한다. 독립적인 맵 ID, 통행 override, 문, 점유, 객체 및 세대 수명은 기존 L1 구조에 남긴다. CGeoData 중복 구현이나 무조건적인 클래스 추가 없이 정리한다. 전체 지형 복제 제거를 우선 검증하고, 문 캐시 및 그래프 공유는 독립적으로 성능과 동작을 입증한 뒤 적용한다. **기존 던전이 정상 작동하는 것이 최우선이다.**

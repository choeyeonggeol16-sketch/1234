# RKern / NC CWorldObject — 월드 오브젝트 좌표 내장 및 전체 참조부 이관

- 작성일: 2026-12-02 KST
- RKern 최신 기준: rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96 (head 재확인).
- NC 기준: luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e (LU4 OFF 복원 소스).
- 목표: L1Object를 NC의 실제 월드 오브젝트 역할에 맞춰 CWorldObject로 정리하고, 각 인스턴스의 상주 L1Location 객체를 제거한다. 전체 호출부/상속/참조/테스트를 함께 이관한다.
- 이번 커밋은 설계 및 구현·검증 지시서이다. 실제 production 소스 수정 없음.
- DB 스키마/저장 데이터/네트워크 프로토콜/AI 정책 변경 금지.

## 1. NC 실제 구조와 정확한 명칭

- [CWorldObject.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CWorldObject.h#L13-L37): CWorldObject는 CObject를 상속하는 월드 오브젝트 기반 클래스이며 virtual FVector GetPos() const를 제공한다.
- [Creature.h 1431](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Creature.h#L1431), [Item.h 252](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Item.h#L252): CCreature와 CItem은 CWorldObject를 상속한다.
- [SharedFactory.h 176~199](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/SharedFactory.h#L176-L199): CSharedObject는 FVector m_Pos를 구조체 내부 값으로 보관한다.
- [SharedFactory.cpp 177~179](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/SharedFactory.cpp#L177-L179): CSharedObject::GetPos는 m_Pos를 값으로 반환하며 SetPos는 position을 직접 대입한다.
- [CWorldObject.cpp 145~160](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CWorldObject.cpp#L145-L160): 월드 오브젝트의 위치 조회 및 거리 계산에 GetPos가 사용된다.

정확한 역할 대응은 RKern L1Object → NC CWorldObject이다. CSharedObject는 NC의 좌표 저장 방식 참고 대상이지, RKern의 월드 기반 클래스 자체와 동일하지 않다. Java에서는 별도 CSharedObject나 FVector 객체를 인스턴스마다 생성하지 않고 CWorldObject에 좌표 값을 직접 넣는다. NC의 3D 좌표, 공유 메모리 팩토리, C++ 상속 계층 전체를 새로 도입하지 않는다.

## 2. RKern 실제 확인 근거

- [L1Object.java 216~240](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Object.java#L216-L240): private L1Location _loc = new L1Location() 때문에 기반 클래스의 모든 실제 인스턴스가 별도 좌표 객체를 확보한다. 월드 등록용 _clusterPosition 및 _clusterTerrain은 별개로 존재한다.
- [L1Object.java 242~294](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Object.java#L242-L294): publishClusterPosition, isPublishedIn, map identity 및 등록 좌표 관리. 등록 좌표를 실제 객체 좌표와 임의 통합하면 안 된다.
- [L1Object.java 320~392](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Object.java#L320-L392): getX/getY/setX/setY/getLocation/setLocation 및 거리 함수가 _loc에 위임한다. getLocation은 복사본이 아닌 live mutable reference이다.
- [L1Location.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Location.java): Point 상속, L1Map 참조, 위치 복사/변경, 맵 객체 identity 기반 equals, 랜덤 좌표 생성. [Point.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/types/Point.java): int _x/_y, 8방향 좌표 변화, Chebyshev/Manhattan/직선 거리 및 기존 화면 판정.
- [L1Map.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/map/L1Map.java): newNull()은 공유 L1NullMap 반환. 기존 null map 객체를 재사용한다.
- [L1Character.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/L1Character.java), [L1ItemInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1ItemInstance.java), [L1DollInstance.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1DollInstance.java): 실제 L1Object 상속 확인. NPC/PC는 L1Character 계층을 통해 영향받는다.
- [CWorld.java 498~735](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/CWorld.java#L498-L735): trap 등록(530), actor 위치 이동(577), object 위치 전환(626), PC 이동(669), NPC 이동(707), 실패 복원(735)에 getLocation().set(...)을 사용한다. 반환만 복사본으로 바꾸면 실제 이동/복구가 깨진다.
- [LocalWorldMap.java 590](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/LocalWorldMap.java#L590): 실제 공간 인덱스 등록 좌표 및 terrain 게시.
- [L1GroundInventory.java 34](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/inventory/L1GroundInventory.java#L34): getLocation().set(x,y,terrain)으로 실제 위치 설정.
- 최신 tree 목록에서 기존 CWorldObject.java 및 CSharedObject.java 파일은 발견되지 않았다. 클래스 선언/중첩 타입의 명칭 충돌까지는 적용 전 전체 SRC에서 검사한다.

## 3. 구현 지시 — CWorldObject 이름 및 inline 위치

1. model/L1Object.java를 model/CWorldObject.java로 실제 rename한다. 클래스 선언, 상속, 생성자, 타입, 메서드 매개변수/반환 타입, import, generic, 배열, cast, instanceof, class literal, reflection, 테스트를 모두 이관한다. 호환 목적의 L1Object extends CWorldObject 같은 빈 중복 기반 클래스를 남기지 않는다. 다른 NC 클래스 이름 변경은 이번 범위가 아니다.
2. CWorldObject의 _loc 및 eager new L1Location을 삭제한다. 예시 표현:

```java
private int _x;
private int _y;
private L1Map _map = L1Map.newNull();
```

기존 값 범위 및 맵 세대 identity를 그대로 보관한다. L1Map을 map ID만으로 대체하지 않는다. NC식 SetPos(int x, int y), SetPos(int x, int y, L1Map map) 및 기존 getX/getY/getMap 등 primitive 접근자를 직접 필드에 연결한다. 이 시그니처는 L1 2D/Java 적응 형태다. 기존 short/int mapId 변환과 null map 검증은 호출 경로별 의미를 유지한다.
3. getLocation().set/forward/backward/setX/setY/setMap 등 mutable 참조 변경을 모두 명시적인 SetPos/좌표 setter로 이관한다. 읽기 용도는 직접 좌표/맵 접근 또는 무할당 거리/통행 판정으로 전환한다. getLocation을 호출할 때마다 new L1Location을 생성하는 방식은 금지한다. live mutable alias를 값으로 바꾸면서 실제 위치 갱신이 소실되어서는 안 된다.
4. L1Location/Point 자체는 모든 사용처가 월드 오브젝트인지 확인할 때까지 무조건 삭제하지 않는다. 귀환 위치 설정, 스폰 기준점, 스킬 좌표, 맵 지역 등 오브젝트와 독립적인 좌표 데이터가 필요한 곳은 그대로 유지하거나 실제 책임에 맞는 값 기반 API로 이관한다. 명시적인 위치 snapshot이 필요한 비-hot-path 경계에만 별도 복사 허용. 필요 없는 FVector/Location wrapper, ThreadLocal 좌표, 공용 mutable 위치 객체, per-object lock, 배열 생성 금지.
5. 거리 함수는 CWorldObject 내부에서 기존 Chebyshev/Manhattan/Euclidean 및 화면 범위 판정과 동일한 산술/경계로 직접 처리한다. 기존 Point의 방향 테이블/좌표 연산을 재사용할 수 있는 부분을 확인하고 중복을 최소화한다. 정확도, 기존 정수 연산 및 맵 동일성 검사, L1 8방향 규칙을 무단 변경하지 않는다.
6. _clusterPosition, _clusterTerrain, publishClusterPosition, isPublishedIn과 LocalWorldMap packing은 현재 등록된 위치 및 공간 인덱스의 일관성 유지용이다. 실제 위치 필드와 의미가 다르므로 제거하거나 하나로 합치지 않는다. CWorld의 기존 monitor, CIO owner, 이동 admission, 타일 점유, map identity, publish/rollback 순서 유지. 기존 동기화가 보호하는 범위 밖으로 위치 쓰기를 옮기지 않는다.
7. Serializable 및 기존 저장/복구 경계를 확인한다. 기존 serialized L1Object 클래스명/필드 구조에 의존하는 실제 데이터가 존재하면 호환성 계획을 먼저 세운다. DB schema/SQL DDL/데이터 migration은 금지한다. DB에 저장하는 x/y/mapId의 의미 및 값은 동일하게 유지한다.

## 4. 전체 참조부 수정 범위 (필수)

현재 보고서에서 확인한 호출 예시는 전수 목록이 아니다. 실제 구현자는 최신 전체 SRC를 받아 다음 참조를 모두 검색·분류하고, 최종 변경 파일 및 남은 예외 목록을 제출한다.

- 타입 전체: L1Object 단어 단위, fully qualified name, import, extends, instanceof, cast, generic, 배열, class literal, reflection/직렬화 문자열, 테스트와 빌드 스크립트. 주석/문서의 역사적 언급은 실행 참조와 구분한다.
- 좌표 API: getLocation(), setLocation(...), _loc, new L1Location, Point 변환 및 직접 호출뿐 아니라 local variable/field에 저장한 live alias의 후속 set/forward/backward/equals/거리 계산.
- CWorld, LocalWorldMap, 맵 전환/동적 인스턴스, occupancy, AOI/known object, NPC spawn/despawn/respawn, 이동·추격·랜덤워크, 공격 거리·스킬·광역 타겟, 인형/서먼/컴패니언, 문/트랩, 지상 아이템 및 인벤토리, 텔레포트, 패킷 좌표와 저장 snapshot.
- live 좌표를 비동기 callback, 타이머, 캐시 또는 자료구조에 보관하는 호출은 실제로 현재 좌표 참조가 필요한지 과거 snapshot이 필요한지 판별한다. 하나의 임시 객체를 여러 실행 경로에 공유하지 않는다.
- 기존 API가 L1Location 또는 Point를 받는 경우 사용 의미를 확인한 후 좌표 primitive overload 또는 CWorldObject 직접 접근으로 이관한다. 맵 identity/세대 및 검사 순서 유지. 불필요한 복사와 변환을 만드는 호환 래퍼를 일반 경로에 남기지 않는다.

## 5. 검증과 채택 조건

- 전체 Java 21 의존성 컴파일. 생산 코드의 구형 L1Object 타입 및 _loc 상주 필드 참조 0건, getLocation live alias의 미이관 경로 0건, CWorldObject 이름 중복 0건 확인. 독립 좌표 데이터로 유지하는 L1Location 사용처는 별도 분류한다.
- 생성/등록/이동/텔레포트/맵 변경/실패 rollback/사망/부활/재스폰/로그아웃/인형·펫·서먼·지상 아이템에서 실제 좌표와 게시된 공간 인덱스를 비교한다. 동일 ID의 다른 terrain instance, map 제거/재생성, 지오/점유, 화면 경계, 이동 중 타겟 유효성 및 방송 순서 검증.
- 기존 L1 2D 8방향 이동, 공격거리, 맵 판정, NPC 랜덤워크 및 길막/타겟 전환 정책은 변경하지 않는다. 기존 CWorld 실행 순서 및 롤백을 포함하는 동등성 검증을 수행한다. 반복 전투/이동 및 동시 접속 soak도 실행한다.
- JOL, heap histogram/heap dump 및 JFR을 동일 JVM 옵션·동일 몬스터/아이템 개수로 측정한다. 50,000 / 100,000 / 500,000 / 1,000,000 객체에서 L1Location 상주 수, CWorldObject 및 하위 클래스 shallow size, 전체 retained heap, 좌표 관련 allocation rate, 이동/전투 CPU 및 GC를 비교한다.
- 50,000개 NPC면 해당 좌표 객체 최대 50,000개, 500,000개 월드 오브젝트면 최대 500,000개를 제거할 수 있다. 기존 map 객체는 공유되는 것이므로 별도 제거량에 포함하지 않는다. 예시로 기존 L1Location이 24바이트이고 inline으로 인한 소유자 크기 증가가 8바이트라면 순절감 16바이트/객체(500,000개 약 7.63 MiB)다. 이는 측정값이 아니다. 실제 JVM 헤더, compressed references, 하위 클래스 alignment 및 유지해야 하는 snapshot 비용을 반영한다.
- 성능 개선을 이유로 동작/동시성/점유/저장 안전성을 희생하지 않는다. 객체 수 감소와 전체 retained heap 및 hot-path allocation이 실제 개선되는지 확인하고, 실패하면 수정 경로를 재검토한다.

## 6. 작업 상태 및 제한

NC 역할 및 RKern의 상주 객체, 실제 mutable 좌표 변경 지점을 정적 대조했다. 전체 SRC 호출부 전수 조사/변환, 컴파일, JOL/JFR, 실제 인게임 및 DB 회귀는 이번 보고서에서 수행하지 않았다. production 수정은 구현 단계에서 최신 누적 source를 기준으로 진행하며, 모든 참조부를 일관되게 이관한 결과와 검증을 제출해야 한다. 별도의 네트워크, 스폰 정책, DB 또는 다른 시스템 변경은 하지 않는다.

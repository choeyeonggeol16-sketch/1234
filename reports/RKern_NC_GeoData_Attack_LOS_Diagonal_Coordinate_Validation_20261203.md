# RKern 공격 시야(LOS) 오류 분석 및 NC 방식 검증·구현 지시서

- 작성일: 2026-12-03 (KST)
- 목적: 공격 가능한 위치에서 공격이 막히거나 방향에 따라 결과가 달라지는 현상의 원인 확인 및 최소 수정
- 분석 기준: RKern `05cf4ccfa334ac12d59ff5bc934dc0f559860180` (`rkern/npc-hate-memory-20261202`), NC 비교 기준은 Open_LU4_L2OFF 복원 코드
- 작업 상태: 분석 및 가상 타일 판정식 검증만 완료. 제품 코드 수정 없음. 실제 클라이언트/맵 재현 미완료.
- 구현자는 **현재 최신 배포 소스(12월 3일 enchant 누적 SRC 포함)를 먼저 확보하고 SHA256 및 기준 커밋을 기록한 후 아래 분석과 실제 최신 코드를 대조할 것.** 분석에 사용한 이전 소스를 통째로 덮어쓰지 말 것.

## 1. 사용자 증상 및 범위

정상적으로 공격이 가능해 보이는 위치인데 간헐적으로 공격되지 않는다. 좌표 오프셋 오류인지, 공격 시야 판정인지, 무기 사거리/명중/이동 경쟁인지 분리해야 한다. 실제 문제가 발생한 map ID, 공격자/대상 좌표 및 무기 정보는 아직 확보하지 않았다. 따라서 이 보고서의 확인된 코드 결함 후보와 실제 사용자 증상의 인과관계를 구분한다.

이번 작업은 **공격 시야 및 공격 판정 좌표**에 한정한다. 이동, NPC 점유, 추격, 랜덤워크, 네트워크, CacheD, 스킬 효과/밸런스 등 별개 구조를 리팩토링하지 않는다. 기존 MemorySegment 1바이트 타일 저장, 문 캐시, CIO 실행 모델을 유지한다.

## 2. 실제 RKern 소스 분석

### 2.1 대각선 방향별 비대칭

`model/map/L1V1Map.java`의 `isRayTraceable()`은 Bresenham 정수 경로를 순회하고 `isArrowStepPassableRaw()`로 방향별 공격 통행 비트를 검사한다. 기존 `isArrowPassable(x,y,heading)`에도 동일한 비대칭 식이 있다. 현재 확인된 저장 규칙은 동쪽 경계 0x04, 북쪽 경계 0x08이며 이동용 0x01/0x02와 구별된다.

| heading | 기존 조건 |
|---|---|
| N(0) | 출발 타일 0x08 |
| NE(1) | 북쪽 인접 타일 0x04 OR 동쪽 인접 타일 0x08 |
| E(2) | 출발 타일 0x04 |
| SE(3) | 남쪽 인접 타일 0x04 |
| S(4) | 도착 타일 0x08 |
| SW(5) | 도착 타일 0x04 OR 0x08 |
| W(6) | 도착 타일 0x04 |
| NW(7) | 서쪽 인접 타일 0x08 |

대각선에서 출발-중간-도착의 두 경계를 모두 검증하지 않으며 방향별 결과가 달라질 수 있다.

재현용 2×2 타일 배치:

```text
A(0,0) --- B(1,0)
  |          |
C(0,1) --- D(1,1)
```

A=0x04, B=0x00, C=0x00, D=0x08이면 A→B의 동쪽 경계와 B→D의 남쪽 경계가 모두 열린다. 그러나 기존 SE A→D 및 NW D→A 검사 모두 false다.

반대로 A=0x00, B=0x00, C=0x08, D=0x08이면 C→B(NE)와 B→C(SW)가 기존 식에서 모두 true다. 하지만 두 직교 경로 모델에서는 연속 두 경계를 통과할 수 없다.

**중요:** 두 직교 경로 모델은 NC 로직을 L1의 경계 비트 의미에 대응시킨 검증 후보일 뿐, 실제 L1 클라이언트 정답임을 아직 증명하지 않았다. 기존 L1 대각선 규칙의 의도 및 실제 맵/클라이언트 기준 확인 없이 일괄 교체하지 말 것.

### 2.2 Bresenham의 방향 의존 경로

현재 strict 비교(`e2 > -dy`, `e2 < dx`)는 tie에서 다음처럼 서로 다른 중간 타일을 선택한다.

```text
(0,0) -> (2,1): (0,0),(1,0),(2,1)
(2,1) -> (0,0): (2,1),(1,1),(0,0)
```

한 방향에서만 열리는 셀이 있으면 결과가 달라질 수 있다. 단순히 OR로 완화하거나 역방향 검사를 삭제하면 기존 차단 규칙이 무너질 수 있다. 대칭적인 경로 생성/경계 처리 후보를 실제 맵에서 비교하고, 모서리에서의 허용 정책을 명시한 뒤 선택할 것. 양방향 검사가 기존 L1 규칙상 필요한 경우 유지한다.

### 2.3 공격 좌표 시점 혼합

`model/character/action/CAttackAction.java`의 AttackTargetDataType.initialize()에서 _targetX/_targetY를 저장한다. calcHitPcAttack()은 다음을 실행한다.

```java
if (!_pc.glanceCheck(_targetX, _targetY)
        || !_target.glanceCheck(_pc.getX(), _pc.getY())) {
    return false;
}
```

정방향은 저장된 대상 좌표, 역방향은 대상의 실시간 출발 좌표를 사용한다. 사거리 및 화면 검사는 또 현재 L1Location을 사용한다. actionPc()의 활 경로는 같은 양방향 검사를 다시 수행하며 결과에 따라 명중을 취소할 수 있다. 동일 공격 중 이동/텔레포트/문 변경이 발생하면 서로 다른 시점의 위치를 평가할 가능성이 있다.

또한 L1Character.glanceCheck() 및 L1Object/L1Location의 좌표 접근은 개별 x/y 읽기이며, 단순히 두 int를 지역 변수로 복사하는 것만으로 동시 이동에 대해 일관된 스냅샷이 보장되는 것은 아니다. 실제 이동 작성 경로, CIO 소유권, 위치 갱신 원자성, 맵 객체/인스턴스 generation을 먼저 확인할 것. 기존 실행 구조를 우선 사용하며 새 전역 락/워커/큐를 만들지 않는다.

### 2.4 문·맵 경계

현재 ray는 Bresenham이 직접 방문한 중간 타일의 닫힌 문을 검사한다. 대각선 보조 타일의 문은 검사하지 않는다. 마지막 목적지의 닫힌 문은 예외 허용한다(문 자체를 공격하기 위해 도입된 동작). 기존 테스트 DoorCollisionCacheRegression에는 대각선 보조 타일 양쪽이 닫혀 있어도 isArrowPassable이 true인 사례를 의도적으로 보존하는 검사가 있다. 따라서 해당 규칙 변경은 기존 테스트를 무작정 삭제하거나 기대값만 바꾸지 말고, 클라이언트와 의도된 충돌 정책 근거를 제출해야 한다.

일반 대상이 닫힌 문 타일에 있는 경우까지 허용할지, 실제 공격 대상이 문인 경우만 예외인지 구분하고 기존 문 공격 동작을 보존할 것. 닫힌 문 시작/끝/중간 위치, 지도 경계 및 맵 4 특수 유효 범위, 인스턴스 지도 동일 ID 재사용을 포함한다. 0x80 임시 통행 불가 비트와 실제 투사체 벽 비트를 혼동하지 말고, 몬스터/PC 점유만으로 원거리 공격이 잘못 차단되지 않도록 한다.

### 2.5 좌표 저장 및 로딩

TextMapReader.read()의 map[x][y], L1V1Map 생성자 및 CachedMapReader의 x-major flat 배치, tileOffset = localX * height + localY는 서로 일치한다. 분석 소스에서 X/Y 전치 오류는 발견하지 못했다.

별도 후보: TextMapReader의 StringTokenizer는 연속 쉼표의 빈 토큰을 보존하지 않으며, 부족한 열/행은 기본 0으로 남긴다. 실제 map 파일에 빈 항목/누락 행 또는 잘못된 원점이 있으면 국소 좌표/지형 불일치 가능성이 있다. CachedMapReader는 소스 mtime을 검사하나 원점/크기 메타데이터의 최신 정의 일치 여부를 별도로 검증할 필요가 있다. 실제 문제가 있는 맵 파일과 캐시를 비교하기 전에는 원인이라고 단정하지 않는다. 파서 변경은 실제 입력 문제가 확인될 때 별도 수정한다.

## 3. NC 소스 비교

- CGeoData::CanSee(): SingleLineCheckForProjectile 후 필요 시 CWorldPlaneCollision의 동적 충돌 판정.
- SingleLineCheckForProjectile(): 높이 보정된 probe를 구성하고 최대 네 번의 SingleLineCheckWithFlyTopDown 호출을 AND로 연결한다. NC도 단일 방향 검사만 하는 것이 아니다.
- SingleLineCheckWithFlyTopDown(): 대각선 진행 시 X→Y 두 구간을 먼저 확인하고, 실패하면 Y→X 두 구간을 확인한다. 수평 통행 및 수직 높이 검사를 각각 수행한다.
- GetNextHorizontalCellOnSight(): 필요한 경우 역방향 연결도 확인한다.
- 이동 MoveStraight()의 대각선 규칙과 투사체 LOS 규칙은 동일하지 않다.

NC는 3D 높이/셀 구조를 사용하므로 L1의 2D 타일에 그대로 복제하지 않는다. 가져올 것은 대각선 경계 검증의 일관성 및 지형과 동적 충돌의 분리 원칙이다.

## 4. 실제 수행한 검증 (분석 단계)

2026-12-03에 기준 커밋에서 직접 읽은 기존 방향별 판정식을 JavaScript 정수 비트 모델로 재현하였다. A/B/C/D 각각 0,4,8,12의 네 값, 4^4=256개 배치를 대각선 축별로 전수 조사했다. 비교 기준은 양쪽 직교 경로 중 하나가 두 경계를 모두 통과하는 모델이다. 문, 높이, 실제 맵 및 게임 서버 실행은 포함하지 않았다.

| 대각선 축 | 배치 수 | 정/역 방향 불일치 | 기존 AND 차단 / 후보 허용 | 기존 AND 허용 / 후보 차단 |
|---|---:|---:|---:|---:|
| SE/NW | 256 | 128 | 48 | 0 |
| NE/SW | 256 | 96 | 0 | 32 |

이는 합성 타일 모델에서의 정확한 결과이며 실전 오류율이 아니다. 별도로 현재 Bresenham tie 좌표 예시의 순회 결과도 재현했다. Java 21 전체 통합/실제 MemorySegment 성능 시험이나 10만 회 무작위 테스트를 수행했다고 주장하지 않는다.

## 5. 구현 지시 및 필수 독립 테스트

**구현 담당자는 이 보고서의 후보 로직을 그대로 정답으로 간주하지 말고 최신 소스로 독립적으로 재현·테스트한 뒤 구현해야 한다. 아래 검증을 직접 실행하고 결과 및 실패 케이스를 제출할 것. 테스트를 작성만 하고 통과했다고 보고하지 말 것.**

### 5.1 원인 분리 재현 (수정 전)
- 실제 최신 소스와 최신 맵 데이터로 실패를 재현한다. 정지 대상과 이동 대상, 근접/활/스팅/키링크, PC→NPC 및 PC→PC, NPC 추격 도착 후 공격을 구분한다.
- 개발/테스트 전용 제한 로그로 map ID 및 맵 인스턴스 identity, 공격자/대상 x/y, 저장 좌표와 현재 좌표, 무기 사거리, LOS 정/역 실패 타일/heading/비트, 문 상태/버전, 공격 거부 단계 및 명중 실패 여부를 기록한다. 실제 공격 거부와 정상 확률 miss를 구분한다.
- 운영 hot path에 영구 로그, 객체 생성, 문자열 조합을 추가하지 않는다. 테스트 계측은 검증 후 제거한다.
- 동일한 맵의 원본 텍스트, cache, MemorySegment 좌표별 값을 대조한다. 파일의 행/열 개수와 빈 토큰, 원점/크기를 점검한다.

### 5.2 지형 단위 테스트
- 2×2 타일 256개씩 두 대각선 축을 기존 및 후보 **실제 생산 메서드**로 검사하고 위의 예시를 재현한다. 8방향 모두 회귀, 0거리, 맵 끝 및 map 4 예외를 포함한다.
- 직선 기울기 2:1, 1:2, 3:2 및 회전/반사/역방향, 모서리, 좁은 통로, 빈 방/완전 차단 벽을 검사한다. 대칭성만을 유일한 정답 기준으로 삼지 않고 통행 경계의 독립 oracle 및 실제 L1 클라이언트 예상 동작으로 검증한다.
- 가능하면 고정 seed 100,000개 이상 가상 경로 비교를 수행한다. 이전/후보의 결과 차이를 집계하고 변경된 판정의 이유를 분류한다. 결과가 다른 지형을 실제 맵에서 확인할 수 있도록 좌표/타일 덤프를 남긴다.
- 문 열림/닫힘, 보조 타일 하나/둘 모두 닫힘, 중간 문, 문 자체 공격, 일반 대상, 다중 문 참조 카운트, 지도 복제/재사용을 시험한다. 기존 DoorCollisionCacheRegression와 AttackPositionRegression 전체 실행. 기존 정책과 달라지는 테스트는 근거와 변경 이유를 명시할 것.
- 0x04/0x08 공격 비트와 0x01/0x02 이동 비트 및 0x80 동적 통행 금지 비트를 구분한다. 문을 포함한 벽 너머 공격 허용 여부 및 기존 정상 공격 차단 여부를 모두 확인한다.

### 5.3 실제 전투/동시성 테스트
- 정지 및 이동 중인 공격자/대상, 대각선 이동, 대상이 공격 직전 타일을 바꾸거나 문이 닫히는 상황, 텔레포트/인스턴스 교체/사망/대상 교체를 검증한다.
- 공격 단계가 동일한 위치 기준을 사용하도록 수정 후보를 만들되, 유효성 재검사는 실제 상태가 변했을 때 안전하게 수행한다. 맵 identity/라이프사이클/동시 갱신을 고려한다. 문 버전만으로 모든 지형 변경을 검출한다고 가정하지 않는다.
- 명중·데미지·반격·독/발동·화살 소모·공격 애니메이션·실제 HP 차감 순서와 실패 시 부작용을 확인한다. swingOnly/safe-zone visual 등 calcHit를 생략하는 경로도 보존한다.
- 실제 리니지1 클라이언트와 최소 여러 대표 맵에서 8방향 공격 위치를 반복 시험한다. 사용자 실패 좌표가 확보되면 그 케이스를 최우선 회귀에 추가한다. 클라이언트 및 실제 맵에 접근할 수 없다면 명시적으로 미검증 처리한다.

### 5.4 성능 및 완료 조건
- Java 21 전체 의존성 컴파일, 기존 테스트 및 신규 회귀를 실제 실행한다.
- 기존 MemorySegment를 유지하고 타일마다 새 객체, 박싱, 임시 배열/컬렉션을 추가하지 않는다. 별도 워커/큐/전역 락을 추가하지 않는다.
- 기존/개선 후보의 실제 ray/attack 처리량, CPU/op, 할당량(JFR 가능 시)을 같은 조건으로 비교하고 raw 결과 및 실행 명령, JDK 버전, 반복 횟수를 제출한다. 정확성을 우선하며 성능 개선 수치를 추정해서 기재하지 않는다.
- 무조건 사거리 늘리기, LOS 한 방향 삭제, OR로 전체 경로 완화, 무조건 벽 무시, 기존 테스트 삭제를 금지한다.
- 원인 재현 및 독립 검증 결과에 따라 필요한 생산 파일만 수정한다. 주요 후보는 L1V1Map.java, L1Character.java, CAttackAction.java이며 API 변경이 꼭 필요할 때만 L1Map.java 등 호출부를 수정한다. 실제 맵 로딩 문제가 확인되면 별도 보고 후 범위를 결정한다.
- 기준 버전, 변경 파일, 정확한 수정 이유, 테스트 명령/결과, 실전 미검증 항목을 보고한다. 최신 전체 SRC에 필요한 변경만 반영하고 이전 기능/사용자 수정은 유지한다.

## 6. 소스 근거

- [RKern L1V1Map.java — LOS 및 대각선](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/map/L1V1Map.java#L715)
- [RKern L1Character.java — glanceCheck](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/L1Character.java#L914)
- [RKern CAttackAction.java — 명중 시야/사거리](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L962)
- [RKern CAttackAction.java — 활 재검사](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/server/model/character/action/CAttackAction.java#L1761)
- [RKern TextMapReader.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/src/l1j/server/TextMapReader.java#L43)
- [RKern DoorCollisionCacheRegression.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/tests/world/DoorCollisionCacheRegression.java#L97)
- [RKern AttackPositionRegression.java](https://github.com/choeyeonggeol16-sketch/1234/blob/05cf4ccfa334ac12d59ff5bc934dc0f559860180/rkern/tests/world/AttackPositionRegression.java)
- [NC GeoData.cpp — CanSee / projectile](https://github.com/luannbr/Open_LU4_L2OFF/blob/main/Shared/src/GeoData.cpp#L1862)
- [NC GeoData.cpp — diagonal sight](https://github.com/luannbr/Open_LU4_L2OFF/blob/main/Shared/src/GeoData.cpp#L2075)

결론: 메모리 저장 구조를 바꿀 문제가 아니라 공격 LOS 경계 처리, 방향 의존 경로, 공격 좌표 시점의 불일치를 우선 검증할 문제다. 실제 L1 클라이언트와 맵에 맞는 판정이 확정되기 전에는 무리한 완화나 일괄 변경을 하지 않는다.

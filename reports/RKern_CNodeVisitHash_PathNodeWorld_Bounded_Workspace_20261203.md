# RKern NC CNodeVisitHash 방식 길찾기 작업 공간 경량화 — 실제 검증 필수

- 작성일: 2026-12-03 KST
- 기준: [RKern focus-wave c5e983aeb678d29b4ab3e7c038d363c404c73f86](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e983aeb678d29b4ab3e7c038d363c404c73f86), [NC Open_LU4_L2OFF 복원본](https://github.com/luannbr/Open_LU4_L2OFF/tree/abbb2e5f474d40cf12539a8e97fddc52474ed95e). 작성 직전 해당 브랜치 HEAD 확인.
- 범위: PathNodeWorld의 SearchWorkspace 방문 기록, 목적지 판정 및 open heap의 retained capacity만. 이전에 논의한 L1IntRegistry 및 맵 공유 최적화는 이번 보고서의 변경 범위가 아니다.
- 상태: 정적 분석/구현 지시서만 작성. 생산 코드 변경, 성능 실측, 실제 NPC 이동/인게임 테스트 미실행.
- **경로 결과, 추격 동작 및 성능 회귀가 있으면 적용 금지. 구현 담당자가 실제 원본/수정 A/B 및 독립 회귀 검증을 반드시 직접 실행한다.**

## 1. 확인한 현재 메모리 문제

[PathNodeWorld.java L61~62](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathNodeWorld.java#L61)는 기존 그래프 캐시와 스레드별 ThreadLocal<SearchWorkspace>를 사용한다. [L150~156](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathNodeWorld.java#L150)에서 ws.begin(graph.nodeCount())를 호출하고, [L1086~1115](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathNodeWorld.java#L1086)에서 전체 그래프 노드 수까지 배열을 2의 거듭제곱으로 확장한다.

```java
int[] seen;
double[] bestG;
int[] goalMark;
```

배열 payload 합계는 슬롯당 16바이트다. 이 세 배열은 커진 뒤 일반 경로에서 축소되지 않는다. openNode/openFirst/openDepth/openG/openH도 high-water capacity를 유지한다. 실제로 길찾기를 실행한 장수명 스레드마다 가장 큰 작업 배열이 남을 수 있다. 직접 이동(moveStraight)이 성공하면 이 graph workspace 경로에 진입하지 않는다는 점도 측정에 반영한다.

| 가정한 그래프/배열 | 작업 배열 payload |
|---|---:|
| 100,000 노드 (131,072 슬롯) | 2 MiB/스레드 |
| 1,000,000 노드 (1,048,576 슬롯) | 16 MiB/스레드 |
| 위 100만 노드 그래프를 실제로 사용한 16 스레드 | 256 MiB |
| 대안 8,192 hash slots × (int key + int epoch + double G) | 128 KiB/스레드 |
| 대안 16,384 hash slots | 256 KiB/스레드 |

모두 배열 헤더/heap/open heap/후보 배열/정적 그래프를 제외한 계산 예시다. 실제 운영 그래프 노드 수, worker별 high-water 및 필요 해시 용량은 미측정이다. 이를 운영 절감량으로 주장하지 않는다.

## 2. NC의 실제 CNodeVisitHash

[Path.h L55~86](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Path.h#L55)와 [Path.cpp L109~153](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Path.cpp#L109)에서 다음 구조를 확인했다.

- HASH_SPACE = 262143, MAX_POOL = 4200.
- 스레드별 g_NodeVisitHash[16]; 고정 HashDelegate 테이블 및 방문 노드 pool.
- Reset()은 PoolCount=0 및 Touch 증가로 초기화한다.
- Visit(index, distance, update)는 hash bucket의 세대와 충돌 chain을 검사하며, 더 좋은 거리인 경우에만 갱신한다. update=false는 읽기 판정이며 노드를 새로 등록하지 않는다.
- [CPathNodeWorld::PathFind L664~778](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Path.cpp#L664)는 직접 이동을 먼저 검사하고, 목적지 후보 최대 16개를 비교하며, 기존 스레드의 visit hash를 재사용한다. open queue는 별도 priority_queue다.

NC의 고정 테이블 자체도 약 2 MiB의 HashDelegate payload와 별도 pool을 갖는다. 그 크기(262143/4200) 또는 경계 부족 시 동작을 무비판적으로 복사하지 않는다. 핵심은 전체 그래프 크기와 분리된 방문 기록과 epoch 재사용이다.

## 3. 단계별 구현 방향

### A. goalMark 제거 후보

현재 [findGraphPath L490~550](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathNodeWorld.java#L490)는 goalCandidate[0..goalCount)의 각 노드를 그래프 크기의 goalMark 배열에 표시한 후 popRecord 결과를 확인한다. 실제 CANDIDATE_SECTORS는 16이다.

- 기존 goalCandidate 배열에서 유효 prefix만 검사하는 NC 방식과 작은 goal lookup 방식을 비교한다. goalMark 전체 그래프 배열 제거가 목표.
- 순서/중복/유효 후보 개수/노드 ID 0을 올바르게 처리한다. 이전 탐색의 남은 후보를 읽지 않는다.
- CPU 비용이 상승할 수 있으므로 기존 직접 배열 판정과 반드시 비교한다. 필요 시 방문 hash의 별도 goal flag를 검토하되 방문 등록/갱신 의미를 오염시키지 않는다.

### B. SearchWorkspace 방문 기록 — CNodeVisitHash 적응

- 기존 SearchWorkspace/ThreadLocal 소유 구조 안에 primitive int[] nodeIds, int[] touch, double[] distances(또는 측정상 더 좋은 동등 자료구조)를 재사용한다. 클래스 이름 CNodeVisitHash는 NC 참고 명칭이며 기존 작업 공간 내 책임으로 통합하거나 필요한 최소 구성만 사용한다.
- Open addressing + generation stamp 또는 NC식 primitive chain/pool 방식 등 후보를 측정한다. 기존 primitive 직접 배열 구현도 기준으로 유지한다. 일반 경로에서 boxing, 객체 노드, HashMap<Integer,Double>, 새 작업별 배열/락을 추가하지 않는다.
- Begin/Reset은 현재 탐색의 size와 generation을 초기화하며 정상 탐색마다 배열을 전부 지우지 않는다. epoch wrap 시 명확히 초기화하고 stale 노드/거리 참조를 방지한다. 맵 교차 및 동일 ID 다른 그래프에도 이전 탐색 값이 사용되지 않아야 한다.
- Visit의 기존 Java 의미를 정확히 보존한다: 미방문이면 true(only update=true 등록), 이미 방문이면 newG < oldG일 때만 true, update=false는 기존 거리/등록 상태를 변경하지 않음. NC의 비교 표현으로 바꾸면서 NaN 등 double 경계의 기존 의미를 실수로 바꾸지 않는다. 거리 정밀도 double 유지.
- 초기 용량은 실제 방문수 분포로 결정. 8192/16384는 테스트 후보이지 강제 설정이 아니다. 400/1000은 expansion 제한이며 방문 등록 수/heap push 수의 상한이 아니다. 기존 코드의 expanded++ > maxExpansions 경계, start 후보, 각 노드의 edgeCount, 더 짧은 경로의 재삽입을 고려한다.
- hash가 찰 때 현재 세대의 실제 항목만 안전하게 재해시/확장하고 실패/정상 탐색 제한을 임의로 변경하지 않는다. 검증된 graph degree 및 확장 제한을 이용해 합리적 초기/retained 상한을 산정하되 고정 capacity로 유효 노드 방문을 누락하거나 무한 probe를 유발하지 않는다.
- 전체 그래프 nodeCount에 비례한 할당이 기본 경로에서 없어져야 한다. 작은 그래프에서 기존 밀집 배열이 더 빠르고 메모리도 적다면 실측 기반 dense/sparse 선택 허용. 무조건 hash 채택 금지.

### C. open heap high-water 관리

[SearchWorkspace L919~924 및 ensureOpen L1101](https://github.com/choeyeonggeol16-sketch/1234/blob/c5e983aeb678d29b4ab3e7c038d363c404c73f86/rkern/src/l1j/server/server/model/ai/core/PathNodeWorld.java#L1101)는 node/first/depth(int) 및 G/H(double) 배열을 확장하고 재사용한다. 슬롯당 payload 28바이트이며, 중복 push 때문에 peak openSize는 expansion limit과 같지 않다.

- 기존 pushRecord/popRecord/copyRecord/setRecord의 heap 정렬, f=g+h 및 동점 처리, neighbor 방문 순서, 첫 waypoint 선택 그대로 유지. 배열 구조 및 보존 용량만 변경 대상으로 삼는다.
- 실제 탐색 중 필요한 만큼 확장하고, 정상적인 반복 탐색은 재할당 없이 재사용한다. 이례적으로 크게 확장된 해시/heap은 탐색이 완전히 끝난 뒤 peak와 일정 기간의 재사용 빈도를 기준으로 축소 또는 퇴역을 검토한다. 모든 정상 탐색 직후 trim/재생성 금지.
- 모든 return/exception 경로의 작업 공간 수명 확인. 열린 탐색 중 trim 금지. 기존 스레드 소유 구조만 활용; 새 타이머, 워커, 큐, 전역 락 및 NPC별 작업 배열 금지.
- 큰 작업을 계속 수행하면 축소/재확장 thrashing이 발생할 수 있으므로 hysteresis/유휴 정책 또는 초과 용량의 별도 임시 보관 방식을 실측 비교한다. 강제 System.gc() 금지. GC와 실제 retained heap 감소를 구분.

## 4. 절대 변경하지 않을 것

- 기존 PathGraph/PathMaker/캐시 파일 포맷, 맵 좌표/8방향 이동 및 통행/문/점유 정책, NC 적응된 MoveStraight 및 candidate 검색, 추격·길막·랜덤워크·공격 자리 정책.
- 일반 400, 장거리 1000 및 실제 호출자의 사용자 지정 maxExpansions 값과 기존 경계, 성공/실패/NO_PATH, expandedCount, reachedNode, resultFirst, 첫 목적지 계산.
- 기존 스레드 배치, NPC/CIO 실행 구조, 전투 및 네트워크. 이전에 수정한 지오데이터 및 NPC 행동을 되돌리지 않는다.

## 5. 구현자 필수 검증 — 테스트 작성만 하고 종료 금지

1. 실제 최신 배포 SRC/커밋/ZIP SHA256을 기록. PathNodeWorld 전체 호출 그래프 및 최신 cgeodata 등 브랜치의 변경 여부를 확인하고 실제 최신 누적 소스에만 적용한다. 기존 NPC 이동/추격 회귀 테스트를 확보한다.
2. 원본 production SearchWorkspace/PathNodeWorld를 독립 oracle로 사용한다. visit/update=false/true, 동일·개선·악화 G, ID 0/높은 ID, 충돌/재해시, 최대 부하, epoch wrap, 맵 교체, 동점 heap, 빈/최대 goal 후보, stale goal 및 예외 경로를 재현. 탐색 결과 좌표, 실패 이유, expansion 수, pop/neighbor 순서 및 첫 waypoint를 비교한다.
3. 실제 맵 cache/graph에서 direct, 장애물, 좁은 통로, 문 열림/닫힘, 타겟 이동, 접근 실패, 좌우 왕복, 몬스터 길막/우회/공격 전환, 랜덤워크 및 텔레포트/맵 이동을 검증. 같은 지형 스냅샷/입력에서 기존 결과와 동일해야 한다. 20마리 동시 전투 및 다수 NPC 추격 soak를 실제 게임 실행에서 확인한다.
4. 실제 graph별 nodeCount/degree, 고유 방문수, peak openSize, 확장 횟수/용량, 호출 스레드 수를 계측한다. 작은 맵 반복→큰 맵 탐색→작은 맵 반복 및 장시간 정상/혼합 부하를 수행하여 high-water 메모리 상주가 실제 줄었는지 확인한다. JFR/힙 덤프/JOL 등으로 retained bytes 및 allocation rate를 기록.
5. JDK21 동일 환경에서 A=기존 dense, B=goalMark 제거만, C=방문 hash 적응, D=heap/oversize 퇴역 후보를 독립 및 조합 A/B 비교한다. 충분한 warmup/반복/동일 seed/동일 graph. 400/1000/기타 실제 호출 제한, 방문 분포/해시 충돌, 큰/작은 맵, 동시 1/실제 전체 워커, 5천 PC·5만 NPC 목표 합성 부하. CPU/search, searches/sec, p50/p99/p999, allocation/search, GC, retained heap, hash probe, resize 횟수 측정. 합성 부하를 운영 실측으로 주장하지 않는다.
6. **성능 및 안전성 모두 합격한 방식만 적용.** 기존 직접 배열 접근보다 hash가 느리면 상주 메모리 이득과 CPU 비용을 검토하고 개선 후보를 다시 측정한다. 기존 게임 동작·탐색 결과 불일치, 성능 회귀, capacity overflow, 지연 급증, 반복 할당 증가가 해결되지 않으면 적용하지 않는다.
7. Java21 전체 의존성 컴파일, 기존 이동/NPC/지오데이터 회귀 및 신규 production 메서드 검증을 직접 실행한다. 실제 게임 클라이언트 검증과 soak 없이 운영 배포 완료로 주장하지 않는다. 실패를 삭제하거나 기대값 변경으로 숨기지 않는다. 명령/환경/fixture/seed/반복/raw 결과 및 미검증 범위를 제출한다.

## 6. 적용 순서와 결론

A 목적지 배열 제거 → B 방문 기록의 실제 사용량 기반 재사용 구조 → C 이례적 peak 용량 퇴역을 독립 검증한다. 현재 구조의 빠른 밀집 배열 접근을 존중하며 실제 측정상 유리한 경우만 변경한다. 원래 길찾기 결과와 NPC 전투 동작을 유지하는 것이 우선이다. 이번 작업은 PathNodeWorld 작업 메모리에 한정하며 L1IntRegistry, 지형 공유 및 일반 게임 코드는 수정하지 않는다.

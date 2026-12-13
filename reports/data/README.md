# RKern 데이터 구조와 메모리 실측

[적용 소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/52eec587016961c0f3afe14cde79c269cfbd79c9.zip) · [변경된 Java 파일 11개](https://github.com/choeyeonggeol16-sketch/1234/compare/2b732e77904ddfcd9720014bbbd6ae0a92c6151d...52eec587016961c0f3afe14cde79c269cfbd79c9) · [측정 요약](logs/comparison.txt) · [기존 기능 회귀](logs/regression.txt) · [보조 검사](logs/extra.txt)

기존 작업본 `2b732e7`과 적용본 `52eec58`을 각각 새로 빌드했다. **스프라이트·드롭·아이템 이름·옵션 네 자료구조의 측정값 합계는 6.23 MiB에서 2.89 MiB로 53.7% 줄었다.** 맵별 시뮬레이션, 사용자 도감, 파일을 읽으면서 일시적으로 할당한 양은 이 합계에서 제외했다. 서버 전체의 힙 사용량이나 프로세스 상주 메모리는 계측하지 않았다.

소스 브랜치는 `rkern/off-data-20261213`이다. 검증 브랜치 `rkern/off-data-checks-20261213`에는 같은 `src/`와 이 보고서, 재현 도구가 들어 있다. DB 스키마와 `src/script`는 그대로다. 운영 서버 배포나 실제 클라이언트 접속 시험은 하지 않았다.

## 서버에서 공유하는 데이터

| 측정 대상 | 기존 바이트 | 적용 바이트 | 감소율 | 기록 |
| --- | ---: | ---: | ---: | --- |
| SPR 인덱스와 타이밍 데이터 | 3,358,920 | 2,095,944 | 37.6% | [기존](logs/SpriteCheck-before.txt) · [적용](logs/SpriteCheck-after.txt) |
| 일반·아데나 드롭 정의 | 1,197,736 | 366,792 | 69.4% | [기존](logs/ObjectDbCheck-before.txt) · [적용](logs/ObjectDbCheck-after.txt) |
| 아이템 이름 검색용 맵과 목록 | 1,336,000 | 459,120 | 65.6% | [기존](logs/ObjectDbCheck-before.txt) · [적용](logs/ObjectDbCheck-after.txt) |
| 아이템 특수 저항·관통 옵션 | 643,240 | 104,440 | 83.8% | [기존](logs/ItemStatsCheck-before.txt) · [적용](logs/ItemStatsCheck-after.txt) |
| **네 항목 합계** | **6,535,896** | **3,026,296** | **53.7%** | **3,509,600바이트 절감** |

각 JVM에서 Java Instrumentation으로 해당 객체와 배열을 측정하고 같은 참조는 한 번만 셌다. 이름 인덱스에서는 문자열과 아이템 본체를 제외했다. 드롭은 NPC별 연결 객체를 제외하고 불변 정의와 배열, 행을 셌다. 옵션은 `SpecialStats`와 전용 배열, 공용 열거형 배열까지 포함했다. SPR은 로드가 끝난 시점의 인덱스와 그 인덱스에서 참조하는 데이터가 대상이다.

### OFF 자료를 참고한 부분

- **[드롭과 이름 검색](../../src/l1j/server/server/datatables/CObjectDB.java)** — `NPC.h`의 `CNPCClassConst`·`ItemDropStruct`와 `ObjectDB.cpp.bin`의 이름별 원형 조회를 참고했다. RKern은 이미 NPC별 드롭 정의를 공유하고 있었다. 이번에는 서로 다른 NPC끼리도 아이템 ID, 최소·최대 수량, 확률이 모두 같은 행을 공유한다. 27,785개 행은 값 3,696종으로, NPC 1,941종의 목록은 아데나와 순서가 같은 정의 1,391개로 합쳐졌다. 참조는 원래 순서와 개수대로 남겨 반복 추첨을 유지했다. 임시 중복 검사표는 리로드가 끝나면 보관하지 않는다.
- **이름 검색** — 아이템 6,185개의 이름 5,676종 중 344종만 여러 항목을 가진다. 첫 항목은 직접 참조하고 동명 항목에만 목록을 만든다. 공백을 제거한 조회는 기존 순서의 첫 항목을 반환한다. 조회 결과 목록을 바꿔도 내부 원본은 유지된다.
- **[SPR 조회](../../src/l1j/server/server/model/character/animation/loader/CSpriteTimingTable.java)** — OFF 객체 등록부의 ID 범위 확인과 배열 접근 방식을 응용했다. 0~29,094로 이어지는 ID는 배열을 쓰고, 음수나 범위가 큰 외부 정의는 해시맵을 쓴다. 빈 슬롯 위치와 시간이 모두 같은 배열은 공유하고 수정할 때 복사한다. 동작 배열 수는 9,736개에서 3,346개로 줄었다. SPR 29,095개와 동작 79,091개의 시간 비트, 합성 레벨별 설정, 동시 수정, 실패한 리로드를 검사했다.
- **[아이템 옵션](../../src/l1j/server/server/utils/SpecialStats.java)** — `Item.h`의 `CItemConstInfo`와 같은 정의 단위를 유지했다. 옵션이 없는 6,100개 아이템은 값 배열을 만들지 않는다. 값이 있는 85개만 한 배열에 두 종류의 값을 보관한다. 장착·해제 수치, 툴팁, 예외와 동시 초기화를 대조했다.

## 맵별 점유·이동 예약

OFF `CWorld.h`에서 지형과 플레이어 밀도를 별도로 다루는 점을 참고했다. RKern [타일 점유 저장소](../../src/l1j/server/server/model/character/TileOccupancy/TileOccupancyContext.java)는 지형 면적에 맞춰 작은 표로 시작하고 기존 자동 확장을 사용한다. 면적이 512×512 타일 이상이면 기존 시작 용량을 유지한다. 잠금·점유 판정·예약 만료 규칙은 유지했다.

| 각각 독립된 모의실험 | 기존 | 적용 | 감소율 |
| --- | ---: | ---: | ---: |
| 설정 수량 기준 NPC 34,238개, 292개 맵 | 18.34 MiB | 4.99 MiB | 72.8% |
| 같은 292개 맵에 플레이어 1명씩 | 11.47 MiB | 2.43 MiB | 78.8% |

[기존 측정](logs/TileCapacity-before.txt) · [적용 측정](logs/TileCapacity-after.txt)

`mapids`의 면적과 `spawnlist`, `spawnlist_npc`의 수량을 사용했다. 맵별로 서로 다른 좌표에 ID를 넣고 조회했다. 합계에는 맵별 점유 컨텍스트, 잠금, 점유·예약 해시맵과 저장 배열만 포함된다. 실제 NPC 객체, 동시 접속자 분포, 지형 데이터, 그룹 배수와 이동 경로는 포함하지 않았다.

NPC 표가 커진 맵은 1개에서 8개, 전체 확장 횟수는 2회에서 10회로 늘었다. 128×128 맵에 4,096개를 동시에 등록하거나 2,048×2,048 맵에 8,192개를 등록한 경우에는 두 버전의 최종 용량이 같았다. 작은 맵도 붐비면 메모리 절감 폭이 줄어든다.

[기본 JVM 반복](logs/tile-repeats.txt)과 [CPU 한 개에 고정한 반복](logs/tile-batch.txt)에서 버전당 6번씩, 순서를 교차해 실행했다. 매번 표가 충분히 커진 후 점유·예약·조회·해제를 반복했다. 기본 실행에서는 128×128 플레이어 표의 두 조건에서 주기당 중앙값이 약 14~15% 길어졌다. CPU 한 개에 고정하고 백그라운드 컴파일을 끈 실행에서는 같은 두 조건이 166.4→168.5ns, 179.05→179.3ns였다. 시간 편차가 있어 실서버 속도 개선이나 지연 불변을 단정할 수 없다. 초기 확장 시 지연과 운영 중 동시 이동 부하는 이 시간 측정에 포함되지 않는다.

## 캐릭터별 몬스터 도감

OFF `MonsterBook.h`의 `UserMonsterBook::BookData`는 ID별로 카드에 접근한다. RKern의 ID 범위와 3단계 도감 규칙을 유지하기 위해 [BookIndex](../../src/l1j/server/server/model/monsterbook/BookIndex.java)는 사용 중인 ID를 64개 단위의 비트로 표시하고 실제 값은 ID 순서대로 연속 배열에 둔다. 전체 저장과 로그인 전송 때마다 키 배열을 복사해 정렬하는 작업이 사라졌다. 새 ID를 중간에 삽입할 때는 뒤쪽 참조를 이동한다.

| 주간 덱을 제외한 재로딩 직후의 도감 1개 | 기존 바이트 | 적용 바이트 | 감소율 |
| --- | ---: | ---: | ---: |
| 빈 도감 | 72 | 72 | 0% |
| 진행 10개, 업적 10개 | 1,400 | 1,336 | 4.6% |
| 진행 100개, 업적 100개 | 13,896 | 8,704 | 37.4% |
| 진행 637개, 업적 1,911개 | 154,048 | 95,144 | 38.2% |

[기존 도감](logs/BookIndexCheck-before.txt) · [적용 도감](logs/BookIndexCheck-after.txt) · [기존 전송](logs/BookWireCheck-before.txt) · [적용 전송](logs/BookWireCheck-after.txt)

임의·경계 ID 삽입 5,000회, 전체 및 변경분 저장, 병합, 재적용과 초기화를 검사했다. 소켓을 대역으로 바꿔 수집한 126개 전송 프레임 573,545바이트의 해시도 같았다. 도감이 가득 찬 조건의 절감량을 모든 접속자에 곱해 적용할 수는 없다.

## 정의 파일을 읽을 때의 임시 할당

[정의 로더](../../src/l1j/server/server/model/item/CDefinitionScript.java)는 키 한 열은 문자열 자체로, 두 열은 불변 목록으로 검사한다. 부호를 제외한 18자리 이하의 ASCII 정수만 직접 읽는다. 소수, 지수, 긴 숫자는 원래의 `BigDecimal` 변환으로 넘긴다.

- [전체 대조](logs/AllDefinitions-after.txt)에서 TSV 132개, 184,784행, 1,909,485셀의 값·널 여부·순서가 [기존 결과](logs/AllDefinitions-before.txt)와 일치했다. 잘못된 형식, 중복 키, 재저장, 숫자 경계도 검사했다.
- [기존](logs/ScriptCheck-before.txt)과 [적용](logs/ScriptCheck-after.txt)에서 SPR·드롭 관련 대형 파일 4개 135,971행을 읽었다. 각 표를 2회 예열하고 5회 측정한 뒤 표별 중앙값을 합했다. `ThreadMXBean`으로 본 읽기 스레드의 누적 할당량은 **132,892,648→101,135,176바이트로 23.9% 감소**했다. 일시적으로 생성됐다가 회수되는 객체도 포함하므로 상시 점유량이나 최고 사용량과 합산하지 않았다.

## 검증 범위

- 기준판 Java 1,684개와 적용판 1,685개를 새로 컴파일했다. [기존](logs/build-before.txt)과 [적용](logs/build-after.txt) 모두 오류 0건, 기존 API 사용 중단 경고 6건이다.
- [직접 비교 8종](logs/comparison.txt)이 통과했다. [공개 선언 검사](logs/api.txt)에서도 `javap -public` 기준 공개 타입 1,642개와 멤버 20,105개가 같았다.
- [이전 회귀 검사](logs/regression.txt)는 이전 보고서의 `c5e0713` 기준판 10회와 이번 적용판 54회로 총 64회 JVM을 실행했다. 적용판에는 메모리 회귀 27회가 포함된다. [보조 검사 3종](logs/extra.txt)은 물약·명령·타일 동작을 검사했다. 타일 검사는 동시 점유 경쟁 500회를 포함한 단언 3,665건을 통과했다.
- 드롭 리로드 실패 시 이전 정의가 유지되는지 확인하기 위해 아데나 입력 오류를 일부러 넣었다. SPR도 잘못된 설정을 시험했다. 이때 테스트 폴더의 표준 오류 기록에 로드 실패가 출력될 수 있다.
- 실제 서버 데이터 대신 저장소의 정의 파일과 일부 합성 입력을 사용했다. ID 발급기, 지도, 소켓, 일부 DB 작업은 테스트 대역 또는 H2로 격리했다. 실서버 힙 덤프, 장시간 GC 지연, 실제 클라이언트나 운영 DB 동작은 측정하지 않았다. 이번 결과는 메모리 절약에 관한 것이며 새 메모리 누수를 발견한 것으로 해석하지 않는다.

## 재현

Linux, Corretto JDK 21.0.13.1, Python 3.12.14로 실행했다. 전체 Git 이력이 있는 검증 브랜치에서 저장소 루트를 기준으로 실행한다. `JAVA_HOME`은 JDK 21을 가리켜야 한다. [fetch.py](fetch.py)는 Maven Central에서 필요한 JAR을 받고 [목록](sha256.txt)의 SHA-256과 대조한다. 배포용 소스 ZIP에는 이력과 검사 코드가 들어 있지 않다.

```sh
git clone --branch rkern/off-data-checks-20261213 https://github.com/choeyeonggeol16-sketch/1234.git rkern-check
cd rkern-check
python3 -B reports/data/fetch.py
python3 -Bu reports/data/compare.py | tee comparison.log
results=$(awk '/^Results / {print $2}' comparison.log)
python3 -B reports/data/api.py "$results"
python3 -B reports/data/repeat_tiles.py "$results"
```

CPU 고정 시험은 이 환경에 허용된 CPU 2를 사용했다. 다른 환경에서는 허용된 CPU 번호를 사용한다.

```sh
taskset -c 2 python3 -B reports/data/repeat_tiles.py --batch "$results"
```

이전 회귀 검사를 포함하려면 `dcd2e9d`의 [이전 검사 세트](https://github.com/choeyeonggeol16-sketch/1234/tree/dcd2e9dd6fe4a266eef66103364c4fe075c76d46/reports/features)와 그 보고서에서 참조하는 브랜치 이력이 필요하다. 일반 클론은 해당 이력을 함께 가져온다. [regression.py](regression.py)가 이전 검사 파일을 임시 폴더에 꺼내 현재 소스에 실행한다.

```sh
JOBS=3 xvfb-run -a python3 -Bu reports/data/regression.py
```

[compare.py](compare.py)가 출력하는 임시 경로 아래에 버전별 컴파일 결과와 각 검사의 `out.txt`, `out.err`가 남는다. JVM 설정과 시스템 부하에 따라 바이트 수와 실행 시간은 달라질 수 있다.

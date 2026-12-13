# RKern 추가 메모리 실측

[소스 ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/d43b09a3840bd9126643b2faaa99e9280a286276.zip) · [기준판과 변경 코드 비교](https://github.com/choeyeonggeol16-sketch/1234/compare/52eec587016961c0f3afe14cde79c269cfbd79c9...d43b09a3840bd9126643b2faaa99e9280a286276) · [직접 비교 로그](logs/comparison.txt) · [기존 기능 회귀 로그](logs/regression.txt)

기준판 `52eec58`과 적용판 `d43b09a`을 비교했다. **NPC 문자열·몬스터 스킬·일반 포탈·상점 카탈로그 네 항목의 측정값 합계가 2.26 MiB에서 1.48 MiB로 34.4% 줄었다.** 네 항목을 각각 격리해 측정해 합산한 값이다. 몬스터별 행동 큐, 파일을 읽는 동안의 임시 객체와 누적 할당량은 따로 측정했다. 서버 전체 힙, 프로세스 상주 메모리, 누수량은 측정하지 않았다.

소스 브랜치 `rkern/off-density-20261213`과 검증 브랜치 `rkern/off-density-checks-20261213`의 `src/`는 같다. Java 파일 6개를 수정했다. DB 스키마와 스크립트 파일은 그대로다.

## 로딩 후 남는 데이터

| 측정 범위 | 기존 바이트 | 적용 바이트 | 감소율 | 로그 |
| --- | ---: | ---: | ---: | --- |
| NPC 원형의 문자열 4종과 내부 배열 | 904,032 | 308,776 | 65.8% | [전](logs/NpcTextCheck-before.txt) · [후](logs/NpcTextCheck-after.txt) |
| 몬스터 스킬 테이블·슬롯·이름 | 568,320 | 538,440 | 5.3% | [전](logs/MobSkillCheck-before.txt) · [후](logs/MobSkillCheck-after.txt) |
| 일반 포탈 인덱스·배열·출구 | 201,152 | 119,984 | 40.4% | [전](logs/PortalCheck-before.txt) · [후](logs/PortalCheck-after.txt) |
| 상점 카탈로그·행·재고·목록·인덱스 | 694,312 | 586,880 | 15.5% | [전](logs/ShopDataCheck-before.txt) · [후](logs/ShopDataCheck-after.txt) |
| **합계** | **2,367,816** | **1,554,080** | **34.4%** | **813,736바이트 절감** |

JDK의 `Instrumentation.getObjectSize`로 대상 객체와 참조 배열을 측정하고 같은 객체는 한 번만 셌다. NPC 본체, 포탈의 공용 열거형, 상점의 외부 캐시·아이템 본체·거래 정책은 제외했다. 숫자는 JVM과 객체 정렬 설정에 따라 달라질 수 있다.

### OFF 자료에서 참고한 구조와 RKern 동작

- **[NPC 원형](../../src/l1j/server/server/datatables/CObjectDB.java)** — OFF `NPC.h`의 `CNPCClassConst`를 참고했다. NPC 5,000종의 이름, 표시 문자열 ID, 구현 유형, 크기 중 텍스트가 완전히 일치하는 값만 공유한다. 네 열에서 참조하는 문자열 객체가 17,405개에서 5,773개로 감소했다. 공유용 맵은 한 번의 로딩 안에서만 쓴다. 원형과 복사본의 필드를 따로 바꾸고, 재로딩 성공 및 실패 시 이전 참조의 값도 확인했다.
- **[몬스터 스킬](../../src/l1j/server/server/datatables/MobSkillTable.java)** — 원형별 스킬 목록을 구성할 때 이미 정렬된 마지막 행동 번호로 배열 크기를 결정한다. 크기를 세는 임시 맵을 제거했다. 같은 몬스터 이름은 공유하되 외부에서 변경 가능한 스킬 항목은 독립적으로 유지했다. 1,727종의 슬롯 3,536개에서 빈 슬롯 234개를 보존했고, 18개 필드와 거리별 발동 판정이 일치했다.
- **[일반 포탈](../../src/l1j/server/server/model/Dungeon.java)** — `TeleportManager.h`의 `TelPos`를 참고했다. 기존 64비트 입구 키로 출구를 한 번 조회한다. 목적지 좌표·맵·방향·선박 조건이 모두 같은 경우만 출구를 공유해 출구 객체 2,884개를 2,210개로 줄였다. 시각 3개와 승선권 7종 조합 60,564건 및 미등록 좌표 8,652건을 대조했다. 중복 키가 들어오면 마지막 행이 적용된다. 무작위 포탈은 변경하지 않았다.
- **[상점](../../src/l1j/server/server/model/shop/CBuySell.java)** — `BuySellListManager.h`의 거래 목록 구조를 참고했다. 첫 매입 행을 ID로 바로 조회하고, 같은 아이템에 다른 강화 단계가 있을 때만 추가 인덱스를 만든다. 이 경우 조회가 한 번 더 필요할 수 있다. 상점 252곳의 정의 7,683행을 읽어 판매 3,716건과 매입 3,936건의 순서와 가격을 대조했다. 합성 데이터로 강화 단계, 중복, 가격 상한, 재고 처리와 리로드도 확인했다.

## 몬스터별 행동 큐

[행동 큐](../../src/l1j/server/server/model/npc/ai/CDesirePQ.java)의 스킬 처리에서 값만 저장하고 읽지 않던 배열 2개와 즉시 시전 필드 4개를 제거했다. 공개 메서드의 인수와 유효성 검사, 우선순위에 사용하는 플래그와 가중치, 일반 공격 데이터는 유지했다.

| 큐 1개의 본체와 전용 배열 | 기존 바이트 | 적용 바이트 | 감소율 |
| --- | ---: | ---: | ---: |
| 기본 순찰 | 144 | 120 | 16.7% |
| 일반 스킬 요청 1개 | 392 | 304 | 22.4% |
| 공격 1개와 스킬 요청 97개 | 6,048 | 4,968 | 17.9% |

[기존 큐](logs/DesireCheck-before.txt) · [적용 큐](logs/DesireCheck-after.txt)

기본 순찰은 서버의 몬스터 객체를 생성해 검사했다. 스킬 요청은 공개 API로 합성했다. 즉시 시전·중복 처리·실패·만료·힙 확장과 삭제를 확인하고 무작위 이벤트 5,000건의 결과를 대조했다. 운영 서버의 큐 생성 수와 스킬 등록 빈도는 측정하지 않았다.

## 로딩 중 메모리와 검색 비용

[정의 로더](../../src/l1j/server/server/model/item/CDefinitionScript.java)는 헤더의 열 수만큼 행 배열을 한 번 만든다. 빈 필드와 한 자리 숫자를 재사용한다. 이스케이프가 없는 행은 바로 윗행의 같은 열과 길이 및 내용이 일치할 때 문자열을 재사용한다. 각 행은 독립된 배열을 가져서 한 행만 수정할 수 있다. 열 수를 먼저 확인한 뒤 이스케이프를 해석하며 대소문자가 섞인 열 이름도 기존과 같이 조회한다.

| 표 하나를 열어 둔 상태의 행 배열·문자열·문자열 내부 배열 | 기존 바이트 | 적용 바이트 | 감소율 |
| --- | ---: | ---: | ---: |
| NPC | 18,056,168 | 3,994,176 | 77.9% |
| 몬스터 배치 | 8,192,312 | 2,308,760 | 71.8% |
| SPR 동작 | 26,399,128 | 13,913,912 | 47.3% |
| 일반 드롭 | 13,674,472 | 6,127,480 | 55.2% |

[기존 입력 데이터](logs/FieldsCheck-before.txt) · [적용 입력 데이터](logs/FieldsCheck-after.txt)

이 표는 커서를 닫기 전의 행 데이터만 센 값이다. 열 인덱스와 메타데이터는 제외했다. 일반 로더가 표를 차례로 열고 닫으므로 네 행을 더해 최고 메모리 사용량으로 볼 수 없다.

### 실행 스레드의 누적 할당량

각 실험에서 2회 예열한 뒤 5회 측정한 중앙값을 사용했다. `ThreadMXBean.getCurrentThreadAllocatedBytes`는 중간에 회수되는 객체도 포함한다. 각 행은 측정 범위가 서로 겹칠 수 있다.

| 측정 조건 | 기존 바이트 | 적용 바이트 | 감소율 |
| --- | ---: | ---: | ---: |
| 전체 TSV 132개 열기·행 순회·닫기 | 174,927,464 | 90,850,776 | 48.1% |
| SPR·드롭 파일 4개의 수치 변환 포함, 표별 중앙값 합계 | 99,506,008 | 60,209,656 | 39.5% |
| 몬스터 스킬 전체 리로드 | 9,562,152 | 2,913,296 | 69.5% |
| 공백 제거 NPC 이름 검색에서 없는 이름 100번 조회 | 38,168,000 | 0 | 100% |

[수치 변환 전](logs/ScriptCheck-before.txt) · [수치 변환 후](logs/ScriptCheck-after.txt) · [스킬 리로드](logs/MobSkillCheck-after.txt) · [이름 검색](logs/NpcTextCheck-after.txt)

NPC 검색은 매번 새 문자열을 만들던 `replace`를 제거하고 저장된 이름에서 일반 공백만 건너뛰며 비교했다. 원래 순서대로 첫 번째 결과를 반환하며 입력 키의 공백은 자동으로 제거하지 않는다. 이름 3,234개와 공백 제거 키 3,212개의 결과를 검증했다. 0바이트는 예열 후 같은 미등록 이름으로 5,000개 원형 전체를 훑은 이 JVM의 측정값이다. 검색은 여전히 선형 탐색이다.

### 읽기 시간

[반복 측정](logs/timing.txt)은 메모리 계측과 별개로 한 CPU에 고정하고 JVM을 버전당 6번씩 교차 실행했다. 각 JVM에서 전체 파일을 4번 예열한 다음 7번 열고 순회하고 닫았다. 각 실행의 중앙값에서 다시 중앙값을 구했다. 경과 시간은 177.581 ms에서 155.243 ms로, 읽기 스레드 CPU 시간은 130.770 ms에서 108.282 ms로 줄었다. 파일 캐시가 예열된 조건이며 운영 서버 전체 기동 시간이나 요청 지연으로 환산할 수 없다.

## 검증 범위

- [기존 빌드](logs/build-before.txt)와 [적용 빌드](logs/build-after.txt)는 각각 Java 소스 1,685개, 컴파일 오류 0건, 기존 사용 중단 경고 6건이었다. [공개 선언 비교](logs/api.txt)에서 타입 1,642개와 멤버 20,105개가 일치했다.
- [직접 전후 비교 14종](logs/comparison.txt)이 모두 통과했다. [기존 정의](logs/AllDefinitions-before.txt)와 [적용 정의](logs/AllDefinitions-after.txt)의 184,784행, 1,909,485셀의 값·순서·널 여부에 대한 SHA-256이 일치했다. 별도 생성한 20,000개 필드에서도 이스케이프, 빈 값, 널, 유니코드와 재순회를 확인했다. 잘못된 열 수, 잘못된 이스케이프, 중복 키, 숫자 경계와 저장 후 재로딩도 검사했다.
- [이전 회귀 검사](logs/regression.txt)에서 `c5e0713` 기준판 10회와 이번 적용판 54회로 총 64회 JVM을 실행했다. 기존 동작 로그 14개가 일치하고 보조 검사인 물약, 명령, 타일 점유도 통과했다. 이 비교는 직전 소스 기준의 14종과 별개다.
- 일부 DB, ID 발급, 지도, 소켓, 시간, 승선권과 이동 처리는 H2 또는 테스트 대역으로 격리했다. 잘못된 입력을 넣는 검사에서는 의도한 중복·로딩 실패 로그가 발생할 수 있다. 실제 클라이언트 접속, 운영 DB, 장시간 부하와 GC 지연은 시험하지 않았다.

## 재현

Linux, JDK 21, Python 3 환경에서 `JAVA_HOME`을 JDK 경로로 지정한다. [기존 검사](https://github.com/choeyeonggeol16-sketch/1234/tree/d14a28fd8de72c4a6bd599e3e6b2978e28c74382/reports/data/tests)와 회귀 검사 파일은 고정한 커밋에서 꺼내므로 전체 이력이 있는 일반 클론을 사용한다. [fetch.py](fetch.py)가 Maven Central에서 의존성을 받아 [SHA-256](sha256.txt)을 확인한다.

```sh
git clone --branch rkern/off-density-checks-20261213 https://github.com/choeyeonggeol16-sketch/1234.git rkern-check
cd rkern-check
python3 -B reports/density/fetch.py
python3 -Bu reports/density/compare.py | tee comparison.log
results=$(awk '/^Results / {print $2}' comparison.log)
python3 -B reports/density/api.py "$results"
JOBS=2 xvfb-run -a python3 -Bu reports/density/regression.py
taskset -c 2 python3 -Bu reports/density/repeat.py "$results"
```

[직접 비교](compare.py)는 출력한 임시 경로에 빌드 결과와 검사별 표준 출력·오류를 남긴다. [회귀 검사](regression.py)는 Xvfb가 필요하다. [시간 측정](repeat.py)의 CPU 번호 2는 실행 환경에서 허용된 번호로 조정한다.

# RKern 제작·도감·경매·혈맹 가입·아이템 공지 검증

[배포용 src ZIP](https://github.com/choeyeonggeol16-sketch/1234/archive/c5e07130bcdd2141901469e5b542c8dbeee865b9.zip) · [코드 변경 30개 파일](https://github.com/choeyeonggeol16-sketch/1234/commit/c5e07130bcdd2141901469e5b542c8dbeee865b9) · [비교 결과](logs/comparison.txt) · [이전 기능 검증](logs/previous.txt) · [메모리 회귀 결과](logs/regression.txt)

기준판 `379fa6e`와 적용판 `c5e0713`을 각각 빌드했다. **이번 6개 영역 비교, 이전 기능 검증 8건, 메모리 회귀 27건을 모두 통과했다.** 운영 중에 보이는 차이는 잘못된 제작 파일의 리로드 실패를 운영자에게 알리는 부분이다. 진행 중인 작업이 참조하는 이전 확률·보상표를 보존하고, 제작 목록과 입찰 정보도 한 번에 교체한다.

사용자가 제공한 OFF 서버의 클래스명과 역할을 참고해 기존 RKern Java 구현을 분리했다. 최상위 Java 파일 8개를 추가하고 기존 22개를 수정했다. 데이터 스크립트, SQL 스키마, 아이템 지급 확률, 도감 단계 수는 그대로다. 배포판은 `src/`만 포함한다. 검증판은 같은 소스에 이 보고서와 재현 코드를 더했다.

## 적용한 코드와 확인한 동작

| 기능 | 담당 클래스 | 원본과 대조한 범위 |
| --- | --- | --- |
| [제작](logs/RecipeCheck.txt) | [CRecipeDB](../../src/l1j/server/server/packets/Protocol/MainServer/Proto/CRecipeDB.java) | 실제 정의의 NPC 116명, 목록 항목 1,178개, 제작 확률 240개를 확인했다. 레시피 0·1·173·1,024·40개인 합성 파일 각각에서 중복 ID의 마지막 값, 전송 순서, 개수·크기별 분할, 종료 패킷까지 바이트가 일치했다. |
| [몬스터 도감](logs/MonsterBookCheck.txt) | [TrophyTable](../../src/l1j/server/server/model/monsterbook/TrophyTable.java), [MonsterBookRewardDB 내부 RewardData](../../src/l1j/server/server/model/monsterbook/MonsterBookRewardDB.java) | 우리 팩의 3단계, 카드 637개, NPC 612종, 복수 카드가 있는 NPC 25종, 주간 연결 42개를 유지했다. 수량 경계 11,466건과 단계 전환 1,911건에서 완료, 예약·취소·재시도·중복 방지를 확인했다. 완료 시각을 고정한 저장 데이터 15,629·23,883·32,742바이트 및 보상 순서가 일치했다. |
| [아지트 경매](logs/AuctionEquivalence.txt) | [CAuctionAgit](../../src/l1j/server/server/model/world/residence/CAuctionAgit.java), [AuctionInfo](../../src/l1j/server/server/model/world/residence/AuctionInfo.java) | 7개 매물에서 연속 입찰 2회, 거절 9건, 정산 5건을 비교했다. 낙찰 2건, 재등록 2건, 기존 소유 유지 1건으로 결과가 같았다. 이전 입찰자 환불, 판매대금과 소유권도 같았다. |
| [혈맹 가입](logs/JoinCheck.txt) | [CPledgeJoinSystem](../../src/l1j/server/server/model/CPledgeJoinSystem.java) | 가입 UI와 무인 NPC의 공통 판정을 분리했다. 직접 가입·간부 승인·암호 조건, 설정 저장과 복구, 응답 전에 접속 상태가 바뀐 경우 등 37개 시나리오의 응답과 콜백 순서가 일치했다. |
| [상자 공지](logs/BoxCheck.txt) | [ItemAnnounceDB](../../src/l1j/server/server/model/item/ItemAnnounceDB.java), [RandomBoxItemAnnouncer](../../src/l1j/server/server/model/item/RandomBoxItemAnnouncer.java) | 상자 14종 × 보상 64종 × 지급 조건 4종 × 공개 설정 2종과 예외 20건, 총 7,188건을 비교했다. 개인 통지 8,980건, 방송 대상 3,142건, 난수 호출 3,601건, 유도한 경고 3건이 같았다. 지급 확정 전과 실패 시에는 공지가 없었다. |
| [강화·변환 공지](logs/EnchantCheck.txt) | [ItemEnchantAnnouncer](../../src/l1j/server/server/model/item/enchant/ItemEnchantAnnouncer.java) | 일반 강화 1,920건, 아이템 변환 96건을 비교했다. 일반 강화는 변경 후 +10부터 공지하며 문구에는 변경 전 수치를 쓴다. 일반은 채팅 후 녹색 공지, 변환은 녹색 공지 후 채팅 순서다. 설정과 변환별 플래그, 개별 채널 실패 시 후속 동작도 확인했다. |

## 리로드와 동시 처리

- 제작 파일을 읽고 전송할 목록까지 만들면 한 번에 교체한다. 수정본에서 101회 교체하는 동안 두 읽기 작업이 총 600번 대조했다. 각 버전의 조회 결과와 패킷이 일치했고, 이미 전송 중이던 목록도 유지됐다. NPC별 목록과 제작 확률의 독립 리로드는 유지했다.
- 0바이트 파일, 잘못된 최상위 태그, 손상된 끝부분과 길이가 부족한 레시피를 시험했다. 이 경우 이전 목록을 유지한다. 헤더가 정상인 0개짜리 목록은 허용한다. 첫 로드에 실패해도 기존처럼 종료 패킷을 준비한다. 모든 비정상 입력에 대한 검증을 보장하지 않는다.
- 제작 확률표와 도감 보상표는 참조자가 사용을 끝낼 때까지 읽을 수 있다. 교체한 도감 보상표를 정리한 뒤 기존 참조로 읽은 1등급 보상 수는 0개에서 1개로 바뀌었다. 실패한 리로드에서는 기존 표가 유지됐다.
- 입찰 금액과 입찰자 이름·캐릭터 번호·혈맹 번호를 한 객체로 공개한다. 쓰기 2개와 읽기 2개가 각각 합계 50만 회씩 동작하는 동안 필드가 섞인 경우는 없었다. 실제 입찰 시 DB에서 재확인하는 절차는 유지했다.

## 메모리 측정

| 측정 조건 | 기준판 | 적용판 |
| --- | ---: | ---: |
| 도감 로드 완료 후 637개 카드가 참조하는 서로 다른 임계값 객체 | 637개 | 4개 |
| [상자 4개·보상 6개 고정 설정에서 방송 대상이 아닌 보상 확인 10만 회](tests/BoxAllocation.java) | 99,316,072바이트 | 0바이트 |
| [경매 250건 중 미참여자 확인 1만 회](tests/AuctionSnapshotTest.java) | 20,880,000바이트 | 560,000바이트 |

도감은 한 번의 로드 안에서 같은 값만 공유한다. 상자 공지는 동일한 설정 문자열을 다시 파싱하는 작업을 없앴다. 경매는 목록 복사 후 순회하던 방식과 같은 게시물에서 직접 순회하는 방식을 적용판 JVM 안에서 비교했다.

바이트 수는 Java 21의 `ThreadMXBean`으로 예열 후 측정한 해당 스레드의 일시 할당량이다. 상자 0바이트는 이 실행에서 해당 구간의 측정값이다. JVM 최적화와 환경에 따라 달라진다. 이 수치로 서버 전체 힙 사용량이나 장시간 메모리 누수 해소 여부를 판단할 수 없다.

## 검증 환경과 한계

- Linux, Amazon Corretto 21.0.13.1, Python 3.12.14를 사용했다. 전체 Java 파일은 1,689개에서 1,697개로 늘었다. 양쪽 모두 컴파일 오류 0개, 기존 경고 6개였다. `javap -public`으로 변경한 기존 최상위 파일 22개의 공개 멤버 280개가 유지된 것을 확인했다. 비교 시 동기화 수식어는 제외했다.
- 운영용 `data/craftinfo.dat`가 제공된 소스에 없어 레시피 파일만 생성했다. NPC와 확률은 저장소의 TSV를 읽었다. 경매는 H2 MySQL 모드에서 저장 엔진 메타데이터 조회만 대체했다. 운영 MySQL의 동시 트랜잭션과 잠금 대기는 검증하지 않았다.
- 독립 JVM에서 시험용 지도와 ID 초기값을 사용했다. 혈맹·상자·강화 시험의 외부 저장, 전송 또는 예약 작업은 해당 시험별 대역을 사용했다. 도감 보상은 단계 전환과 정의를 확인했다. 실서버 접속, 실제 아이템 지급·과금, 클라이언트 화면, 장시간 부하 시험은 수행하지 않았다.

## 재현

검증 브랜치의 저장소 루트에서 실행한다. Maven Central에서 내려받는 라이브러리는 [고정된 SHA-256 목록](sha256.txt)으로 확인한다. `JOBS=1`로 두면 순차 실행한다.

```bash
git worktree add --detach ../rkern-before 379fa6e977b2bcd500cf24e892aaa3ae645cb85f
python3 reports/gameplay/fetch.py
JOBS=2 python3 reports/gameplay/compare.py ../rkern-before .
```

[비교 실행기](compare.py)는 각각 전체 빌드 후 시험별로 JVM을 분리한다. 출력하는 임시 폴더에 버전별 로그와 도감 저장 바이트가 남는다. 오류 조건 시험에서 의도한 로그는 표준 오류에 기록된다. 도감 비교에서는 임계값 객체 수와 이전 보상표 정리 후 항목 수의 차이를 명시적으로 검사한 뒤 다른 출력을 대조한다.

기존 [기능 비교 실행기](https://github.com/choeyeonggeol16-sketch/1234/blob/def6750f413f6a0783a6d5e84bca8317477a8aed/reports/off/README.md)는 이전 기능 도입 전인 `1b0c5aa`와 이번 적용판을 대조했다. [메모리 회귀 실행기](https://github.com/choeyeonggeol16-sketch/1234/blob/be805e9003165c5e0a36fcc747275f75de1a6bd9/reports/memory/REPRODUCE.md)는 이번 적용판을 `after` 대상으로 실행했다.

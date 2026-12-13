# NPC 구현 이름 정리 검증

[기준 8384cee](https://github.com/choeyeonggeol16-sketch/1234/commit/8384cee9cf9e66d837420b7f4c93ec398d925688)에서 [소스 3aeee4a](https://github.com/choeyeonggeol16-sketch/1234/commit/3aeee4a1049738597bad0fcc9c9620393af0c04e)로 변경했다. Java 4개 파일만 수정했다. 내장 NPC 정의 파일과 운영 DB는 변경하지 않았다.

## 결과

| 항목 | 확인 결과 |
|---|---|
| 이름 분기 | 129개 중 41종의 짧은 이름과 Instance 이름 82개 삭제. 나머지 47개 매핑 동일 |
| NPC 정의 | 5,000건, 36종. ID별 생성 타입, 창고, 아이템 수령, 직접 생성 허용, 몬스터 판정의 해시 일치 |
| 주요 판정 | 상점주 1,259건, 상인 64건, 창고 59건, 아이템 수령 허용 2,993건, 직접 생성 허용 4,659건 |
| 실제 객체 생성 | 대표 13종과 도플갱어, 미등록 이름의 기본 처리, 전용 생성 경로 4종 검사. ID 조회로 타워 8건, 표지판 17건, 특수 메신저 2건 검사 |
| 배치 정의 | 전체 2,931건과 상인 전용 1,213건의 배치 ID, NPC 번호, 수량, 상인 구분 일치. 수량 0을 포함한 상인 ID 1,382개 일치 |
| 외부 파일 | 제거한 82개 이름 모두 템플릿 등록 거부. 잘못된 리로드 후 이전 목록 유지. 정상 파일로 재시도 성공 |
| 아이템 | 6,185건의 이름과 설명 ID 조회, 제작 결과 조회, 실패 후 기존 색인 유지 확인 |
| 빌드 | 양쪽 Java 1,697개 컴파일 성공. 각각 오류 0건, 같은 기존 경고 6건. 공개 타입 1,651개와 멤버 20,200개 선언 유지 |

[실행 로그](logs/checks.txt) · [빌드](logs/build.txt) · [이전 경고](logs/before-javac.txt) · [수정 후 경고](logs/after-javac.txt) · [공개 API](logs/api.txt) · [주석과 import](logs/source.txt)

## 외부 정의 파일 주의사항

`-Drkern.definition.npc` 지정 파일과 실행 폴더의 `script/definitions/npc.tsv`가 내장 파일보다 우선한다. `CNPCClassConst.setImpl`에서 대소문자와 관계없이 처음 두 글자가 `L1`인 값을 거부한다. 최초 로딩이 실패하면 입력을 수정하고 서버를 다시 시작해야 한다. 별도 JVM에서 잘못된 첫 행을 넣어 오류 원인에 `NPC 1 has an obsolete impl: L1Merchant`가 표시됨을 확인했다. 외부 파일과 운영 서버는 직접 확인하지 않았다.

기본 열 순서라면 아래 명령으로 외부 파일을 수정하지 않고 대상 행과 NPC 번호, 구현 이름을 볼 수 있다.

```sh
awk -F '\t' 'NR>3 && tolower($5) ~ /^l1/ {print NR,$1,$5}' script/definitions/npc.tsv
```

옛 `L1Merchant`는 `CShopKeeper`, `L1NpcShop`은 `CMerchant`에 해당한다. 접두사만 일괄 치환하면 상인 역할이 바뀔 수 있다. `ResolveNPCType`을 직접 호출하는 경우 미등록 문자열의 기본값은 기존과 같이 몬스터다. 팩의 NPC 로더는 템플릿 설정 단계에서 먼저 검사한다. 별도 함정 테이블과 패키지 이름은 변경 범위에 포함하지 않았다.

## 재현

검증 브랜치의 저장소 루트에서 JDK 21, Python 3, Git, tar, Xvfb와 xauth를 사용한다. 기준 소스와 기존 검증 자료 커밋 `d14a28f`, `a593368`이 로컬 Git에 있어야 한다. 빌드 전에 Maven Central 의존성의 SHA-256을 확인한다.

```sh
set -e
q=reports/objectdb-names
python3 "$q/fetch.py"
log=$(mktemp)
python3 -u "$q/build.py" > "$log"
a=$(awk '/^Results /{print $2}' "$log")
python3 "$q/source.py" "$a"
JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 python3 "$q/api.py" "$a"
xvfb-run -a python3 -u "$q/verify.py" "$a"
```

컴파일은 실제 소스 전체를 사용했다. 실행 검증은 로컬 ID 공급기와 테스트 맵을 쓰는 격리 JVM에서 진행했다. 상인 배치 검사는 이벤트 설정을 켜고 정의를 읽는 단계까지 진행했다. 실제 월드에 스폰하거나 운영 서버에서 부하를 측정하지 않았다. 로그의 `PASS failed reload`는 일부러 손상된 아이템 파일을 넣은 테스트가 통과했다는 의미다.

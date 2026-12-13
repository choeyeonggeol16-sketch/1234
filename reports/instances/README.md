# RKern 인스턴스 타입과 참조 수명 검증

기준 [3e324a1](https://github.com/choeyeonggeol16-sketch/1234/tree/3e324a1dacf9047353a7871f56523a68a4196737)에서 [이름과 호출부 변경](https://github.com/choeyeonggeol16-sketch/1234/commit/a5077cd55a60bb5352730158811b68537dc8edd8)과 [참조 해제 및 할당 개선](https://github.com/choeyeonggeol16-sketch/1234/commit/b3b708d531166be3716dac5f9975908ebd999365)을 분리했다. [소스 브랜치](https://github.com/choeyeonggeol16-sketch/1234/tree/rkern/off-instances-20261213)와 이 보고서의 `src` 트리는 `af2dc7603cddac9f9dd2eace7b476d75ea0bb918`이다.

## 클래스와 호출부

첫 커밋에서 Java 파일 1,685개 중 133개와 NPC 정의 파일 1개를 변경했다. 타입명 16개를 바꾼 곳은 선언·생성자·가져오기·타입 검사·일반 참조를 합해 701곳이다. 이 수에는 같은 줄에서 여러 번 사용한 이름도 포함된다. 타입 이름에 `Instance`가 남은 선언은 0개다. [치환 전수 검사](logs/audit.txt)와 [패키지별 대응표](names.tsv)에서 확인할 수 있다.

| 역할 | 이전 | 적용 |
| --- | --- | --- |
| 펫 | `CCompanion` | `CPet` |
| 수호탑 | `CTower` | `CControlTower` |
| 간판 | `CSignboard` | `CSignBoard` |
| 경기 안내 | `MessengerInstance` | `CMessenger` |
| 경기견 | `DogFightInstance` | `CDogFightFighter` |
| 이동 이펙트 | `EffectTriggerInstance` | `CEffectTrigger` |
| 제작 재료 내역 | `TemporaryRemovedItemInstance` | `RemovedItemData` |
| 배틀타워 | `CInstanceTower` | `CBattleTower` |
| 인스턴스 작업과 이벤트 | `CInstanceWork`, `CInstanceEvents` | `CInstantZoneWork`, `CInstantZoneEvents` |
| 관찰자와 등록부 | `InstanceObserver`, `AbstractInstanceObservable` | `IInstantZoneObserver`, `CInstantZoneObservable` |
| 글루디오 던전 | `GludioInstanceDungeon` | `CGludioDungeon` |
| 경비병과 캐시 상점 | `CGuardNpc`, `CNpcCashShop` | `CGuardNPC`, `CNPCCashShop` |
| 인형 활성 상태 | `DollActivationInfo` | `CDollActivationInfo` |

제공된 OFF 헤더에 `CPet`, `CControlTower`, `CSignBoard`가 선언돼 있다. 나머지는 팩 안에서 맡는 역할에 맞춰 이름을 정했다. Java 구현과 패킷은 RKern 코드를 유지했다. `model.Instance`는 기존 패키지 경로다. `getInstance()`와 `newInstance()` 등 객체 획득·생성 메서드는 유지했다.

- [메서드 3개](methods.tsv)도 함께 변경했다. 인벤토리에서 특정 개체를 보유했는지 검사하는 `HasItemInstance`는 `Have`가 됐다. 메신저 패킷의 오타가 있던 두 이름은 `newNameChat`, `sendNameChat`으로 통일했다.
- [NPC 정의](../../src/script/definitions/npc.tsv)는 간판 17행과 수호탑 8행에서 `impl` 열만 바뀌었다. [팩토리](../../src/l1j/server/server/datatables/CObjectDB.java)는 이전 이름 5개를 문자열로도 받는다. 기존 L1 별칭도 유지했다. 펫은 전용 생성 경로만 허용한다.
- 버경장 50000063과 투견장 50000064의 `CMJMessenger`는 이전과 동일하게 일반 몬스터로 생성된다. 이 두 NPC는 `CMessenger` 타입을 요구하는 경기 안내 경로에 들어가지 않는다. 이를 합치면 게임 동작이 달라져 분류를 유지했다. [실제 생성 검사](tests/ActorFactoryCheck.java)
- 외부 Java 확장 모듈은 변경된 타입·메서드명을 적용해 다시 빌드해야 한다. 이전 클래스명을 기록한 Java 직렬화 데이터의 복원은 확인하지 않았다. 이름의 대소문자만 바뀐 파일도 있어 새 출력 폴더에 전체 빌드하는 편이 안전하다.

## 수호탑의 참조 해제

[수호탑](../../src/l1j/server/server/model/Instance/CControlTower.java)이 마지막 공격자를 필드에 저장하던 코드를 제거했다. [배틀타워](../../src/l1j/server/server/model/world/instance/shared/CBattleTower.java)는 알림을 보내는 동안만 공격자를 인자로 전달한다. 경기 객체를 참조하는 리스너 목록은 사망 처리에서 한 번 분리하고, 직접 삭제 시에도 정리한다. 콜백은 탑의 잠금을 해제한 뒤 등록 순서대로 실행한다.

| 재현 조건 | 이전 공격자 참조 | 이전 리스너 수 | 변경 후 공격자 참조 | 변경 후 리스너 수 |
| --- | --- | ---: | --- | ---: |
| 배틀타워 사망 | 남음 | 0 | 없음 | 0 |
| 사망 후 삭제 | 남음 | 0 | 없음 | 0 |
| 사망 알림 예외 | 남음 | 3 | 없음 | 0 |
| 사망 없이 직접 삭제 | 없음 | 2 | 없음 | 0 |
| 수호탑 65007 사망 | 남음 | 해당 없음 | 없음 | 해당 없음 |
| 보조탑 81190 사망 | 남음 | 해당 없음 | 없음 | 해당 없음 |

[이전](logs/TowerCheck-before.txt) · [변경 후](logs/TowerCheck-after.txt) · [검사 코드](tests/TowerCheck.java)

[GC 재현 로그](logs/retention.txt)와 [재현 코드](extras/TowerReachabilityCheck.java)에서는 탑 300개를 의도적으로 강하게 참조한 채 공격자 100명, 직접 삭제한 탑의 리스너 100개, 예외가 난 리스너 100개를 약한 참조로 추적했다. Serial GC를 요청한 뒤 이전 버전에서는 각각 100개씩 남았고 변경 후에는 세 그룹 모두 0개였다. 이는 탑이 다른 곳에서 계속 참조될 때의 결과다. 운영 중 탑의 잔류 빈도와 전체 힙 증가량은 측정하지 않았다.

피해 차단, 균열 전환 체력, 알림 순서, 공격자 동일성, 예외 전파를 대조했다. [동시성 검사](extras/TowerRetirementCheck.java)에서는 4개 스레드의 동시 사망 처리와 콜백 내부의 재진입 삭제를 100회, 등록·삭제 경쟁을 100회 실행했다.

## 이펙트 알림의 일시 할당

[CEffectTrigger](../../src/l1j/server/server/model/world/instance/shared/CEffectTrigger.java)는 이동과 동작을 알릴 때 기존 월드의 스레드별 시야 목록을 빌려 쓰고 `finally`에서 반환한다. 범위 10가지, 수신자 순서, 중첩 호출, 예외 후 반환을 비교했다.

| 32명, 한 표본당 12,000회 | 이전 누적 할당량 | 적용 누적 할당량 | 감소율 |
| --- | ---: | ---: | ---: |
| 이동 | 4,992,000 B | 384,000 B | 92.3% |
| 동작 | 5,245,560 B | 672,000 B | 87.2% |

[이전 측정값](logs/TriggerCheck-before.txt) · [적용 측정값](logs/TriggerCheck-after.txt) · [측정 코드](tests/TriggerCheck.java)

한 JVM 안에서 작업별 2회 예열 후 5개 표본의 중앙값을 사용했다. `ThreadMXBean`으로 측정한 호출 스레드의 누적 할당량이다. 이동에는 월드 위치 갱신이 포함된다. 소켓이 없는 관찰자 대역으로 수신자를 순회했고 실제 네트워크 전송은 제외했다. 이 값으로 서버 전체 메모리 절감률을 추정할 수 없다.

## 검증과 한계

- JDK 21로 [이전](logs/build-before.txt)과 [변경 후](logs/build-after.txt)의 Java 파일을 각각 1,685개씩 새로 컴파일했다. 오류 0건, 기존 사용 중단 경고 6건이다.
- [공개 API](logs/api.txt)를 이름 대응표로 대조했다. 공개 타입은 1,642개로 유지됐다. 배틀타워에서 상속하던 `deleteMe()`를 직접 재정의해 공개 선언이 20,105개에서 20,106개로 늘었다. 리스너 등록은 동기화했다. 외부 하위 클래스에서 접근할 수 있었던 protected 필드 `_lastattacker`는 삭제됐다.
- [전후 비교 25종](logs/comparison.txt) 중 이번 추가 검사는 [팩토리 별칭과 생성 조건 27개](logs/ActorFactoryCheck-after.txt), [탑](logs/TowerCheck-after.txt), [이펙트](logs/TriggerCheck-after.txt), [제작 재료 25개 단언](logs/CraftSlotCheck-after.txt)이다. 나머지 21종은 앞선 런타임과 데이터 검사를 재사용했다. [NPC 분류](logs/CatalogEquivalence.txt)와 [구형 정의를 읽은 결과](logs/LegacyCatalog.txt)에서 NPC 5,000개와 함정 83개의 역할별 해시가 일치했다.
- [패킷·동시성 추가 검사](logs/extra.txt)에서는 경기견 3개, 메신저 2개, 이펙트 1개, 펫 2개의 패킷 836바이트를 인코딩했다. 전후 SHA-256이 8개 모두 일치했다. 경기견 사망 처리 33회 호출에서 사망 콜백과 동작 알림 대역이 한 번씩 호출됐다.
- [기존 기능 회귀](logs/regression.txt)는 기준판 `c5e0713`에서 10회, 변경판에서 54회 JVM을 실행했다. 기존 결과 14개가 일치했다. [NPC 수명 검사](logs/NpcLifecycle.txt)에서 3종 각각 200회, [복제 맵](logs/ZoneTest.txt)에서 관찰자와 예약 취소 각각 200회를 시험했다. 두 검사에서 추적한 약한 참조 대상은 GC 후 모두 회수됐다.
- 테스트는 별도 JVM에서 지도, ID 발급기, 소켓, 일부 DB에 대역이나 H2를 사용했다. 운영 DB와 실제 클라이언트 연결, 장시간 운영 부하, 실서버 배포는 포함하지 않았다.

## 재현

Linux와 JDK 21, Python 3.10 이상을 사용한다. `JAVA_HOME`을 JDK 경로로 지정한다. 과거 검사를 커밋별로 가져오므로 모든 브랜치 이력을 포함해 복제한다. 화면 없는 환경에서는 마지막 검사에 Xvfb가 필요하다.

```sh
git clone --branch rkern/off-instances-checks-20261213 https://github.com/choeyeonggeol16-sketch/1234.git rkern-check
cd rkern-check
d=reports/instances
python3 -B "$d/fetch.py"
python3 -Bu "$d/compare.py" > comparison.log
results=$(awk '/^Results / {print $2}' comparison.log)
python3 -B "$d/audit.py" "$results"
python3 -B "$d/api.py" "$results"
python3 -B "$d/extra.py" "$results"
python3 -B "$d/retention.py" "$results"
JOBS=3 xvfb-run -a python3 -Bu "$d/regression.py"
```

[의존성](sha256.txt)은 다운로드 뒤 SHA-256으로 확인한다. [이름 대조](audit.py)는 첫 커밋을 치환표로 재구성해 전체 소스와 비교하고, 이후 변경이 탑 2종과 이펙트 1종에만 있는지 검사한다. [전후 비교](compare.py)와 [과거 검사 변환](adapt.py)은 팩토리에 실제 각 버전의 데이터를 입력한다. 비교용 해시에서는 NPC 구현명 두 개만 이전 표기로 맞춘다. 패킷 해시는 이름 변환 없이 인코딩된 바이트로 계산한다.

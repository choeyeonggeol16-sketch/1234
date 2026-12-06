# RKern 메모리 누수 점검 · 2026-12-07

최신 전체 SRC인 `c81ba8363d64dff6bf25a61375e0394e870aa9d8` (`download/src-only-20261207-dedup-phase2`, 08:18 KST)를 검사했다. Java 21 전체 소스 1,670개를 컴파일했고 기존 경고 6개가 나왔다. 월드 등록·해제, 몬스터 사망·드롭, 광역 전투 버퍼, 서버 관리자 창, 캐시·스케줄러 수명을 확인했다. 운영 힙 덤프와 GC 이후의 연속 표본은 이번 검사에 없어서, 운영 중 누수의 규모와 스크린샷에서 본 몬스터 증가 원인은 확정할 수 없다.

## 재현 결과

### NPC 광역 물리 공격 도중 예외가 나면 워커가 캐릭터를 계속 참조한다

`CSkillAction2.physicalAttack`은 대상을 워커의 `ThreadLocal` 배열 `AOE_BUF`에 담고, 공격을 실행하는 구간에서만 `finally`로 해당 슬롯을 지운다. 대상 수집 도중 예외가 나면 이미 담은 슬롯이 남는다. 다음 호출도 자신이 사용한 슬롯만 지우므로 더 높은 슬롯은 이후 소규모 공격이 성공해도 남을 수 있다. [CSkillAction2 44](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/npc/ai/action/CSkillAction2.java#L44) [CSkillAction2 754–854](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/npc/ai/action/CSkillAction2.java#L754-L854)

로컬 Java 21에서 실제 공격 메서드를 실행했다. 첫 PC를 배열에 담은 후 두 번째 PC의 시야 확인에 예외를 주입했다. 월드에서 첫 PC를 제거하고 작업 스레드를 살려 둔 상태에서 GC를 세 번 요청했을 때 첫 PC의 약한 참조가 살아 있었다. 해당 스레드의 `ThreadLocal`을 제거하고 GC를 요청하자 수거됐다. 재현된 보유 경로는 `워커 스레드 → ThreadLocal → L1Character[] → 월드에서 제거된 PC`다. 운영에서 대상 수집 예외가 얼마나 발생하는지는 확인되지 않았다.

수정 시 대상 수집부터 공격 실행까지 같은 `try/finally` 범위에 넣는다. 배열이 중간에 커져도 최종 배열에서 참조를 비우는지, 예외 후 작은 광역 공격을 한 뒤에도 참조가 없는지 검증한다.

### NPC 삭제 중 시야 알림 예외가 나면 후속 정리가 건너뛰어진다

`L1NpcInstance.deleteMe`는 `_destroyed`를 먼저 켜고 월드에서 빼낸 뒤 주변에 삭제 알림을 보낸다. 그 구간에서 예외가 전파되면 뒤의 `removeAllKnownObjects`, 그룹 제거, `dispose`가 실행되지 않는다. `dispose`에는 인벤토리와 NPC 상태 정리가 있다. [L1NpcInstance 1563–1627](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/Instance/L1NpcInstance.java#L1563-L1627) [CWorld 245–280](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/CWorld.java#L245-L280)

실제 삭제 경로에서 시야 관찰자의 `removeKnownObject`에 예외를 주입했다. 월드 등록은 제거됐고 관찰자 쪽 몬스터 참조도 사라졌지만, 몬스터 쪽 관찰자 참조는 남았다. 인벤토리 종료 플래그가 설정되지 않았고 같은 인스턴스의 `deleteMe`를 재호출해도 결과가 같았다. 삭제 정리 누락은 재현했다. 해당 몬스터가 이후에도 GC 루트에 연결되어 남는지는 이 시험에서 확인되지 않았다.

수정 시 알림 실패와 삭제 완료를 분리하고, 어느 알림에서 예외가 나도 시야·그룹·인벤토리 정리가 실행되도록 한다. 월드·NPC 그룹·타이머에 중복 제거가 일어나지 않는지도 함께 검증한다.

### 관리자 아이템 지급 창을 닫아도 창과 캐릭터가 쌓인다

관리자 화면은 지급 창을 열 때마다 `new Give(pc)`를 호출한다. `Give`는 PC를 필드에 보관하고 지급 성공과 취소 시 `setVisible(false)`만 호출한다. 창의 X 버튼도 기본 동작으로 창을 숨긴다. 캐릭터 정보 창 `infomation`도 매번 새로 생성되고 자체 닫기 동작에서 숨기기만 한다. [chocco 900–941](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/swing/chocco.java#L900-L941) [Give 18–32](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/swing/Give.java#L18-L32) [Give 162–180](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/swing/Give.java#L162-L180) [infomation 23–39](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/swing/infomation.java#L23-L39) [infomation 843–846](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/swing/infomation.java#L843-L846)

가상 디스플레이에서 실제 지급 창을 40회 열고, 20회는 취소 버튼, 20회는 창 닫기 이벤트로 닫았다. GC를 세 번 요청한 뒤 화면에서 닫힌 지급 창 40개와 연결된 PC 40개가 모두 남았다. 창을 `dispose()`한 비교 시험에서는 PC 39개가 수거됐고 마지막 PC 1개의 잔존 경로는 확인하지 못했다. 이 수치는 로컬 지급 창 재현 결과다. 캐릭터 정보 창은 구현에서 같은 숨김 동작을 확인했다.

수정 시 두 창의 모든 닫기 경로에서 `dispose()`하고 캐릭터 필드와 대기 조회가 창을 계속 잡는지 함께 검증한다. 창을 많이 열었다 닫는 관리자 사용 환경에서는 이 경로를 먼저 고칠 수 있다.

## 몬스터 수가 계속 오를 때 우선 확인할 경로

- **파티 드롭 재시도.** `_pendingPartyDrop`가 남아 있으면 몬스터 삭제·소멸 요청이 보류된다. 남은 아이템을 바닥으로 옮기는 복구가 계속 실패하면 250ms부터 최대 30초 간격으로 다시 시도한다. 재시도 간격 상한은 있고 전체 기한은 없다. 재시도 등록 자체가 거부돼도 시체 인벤토리를 보존한다. 그래서 실패한 시체가 여러 마리 쌓이면 각각 원본 인벤토리와 정산 작업을 계속 잡을 수 있다. 운영에서 먼저 `Retaining unpaid party drop`, `Party drop remainder recovery failed`, `Party drop retry not admitted` 로그를 대조한다. 수정 시 아이템 유실·복제가 없도록 안전하게 인계한 뒤 시체를 해제해야 한다. [L1MonsterInstance 631–660](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L631-L660) [L1MonsterInstance 914–1046](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/Instance/L1MonsterInstance.java#L914-L1046)
- **NPC AI 명령 대기.** 등록·해제·깨우기 큐의 원소에는 `L1NpcInstance`가 직접 들어간다. 처리 지연으로 대기열이 늘면 월드에서 이미 빠진 NPC도 큐 소비까지 남을 수 있다. 코드에 소비와 객체별 중복 억제가 있으므로 유입을 멈춘 뒤 대기가 줄어드는지부터 본다. [CNPCServer 197–226](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/npc/ai/CNPCServer.java#L197-L226) [CNPCServer 765–775](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/npc/ai/CNPCServer.java#L765-L775) [CNPCServer 939–981](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/npc/ai/CNPCServer.java#L939-L981)
- **인스턴스 맵 종료.** 퇴장 대상이 아직 있거나 바닥 아이템 정리가 실패하면 `DRAINING`에서 재확인할 때까지 맵과 관련 상태가 남는다. 운영에서 오래 머문 인스턴스가 있는지 확인할 경로다. [CInstantZoneManager 183–228](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/world/instance/CInstantZoneManager.java#L183-L228)
- **컴패니언 캐시.** DB에서 읽은 컴패니언 정보와 이후 등록 정보를 ID별로 보관한다. 값이 들고 있는 것은 ID, 이름 등이며, 살아 있는 인게임 `L1CompanionInstance`를 직접 잡는 구조는 확인되지 않았다. 저장 행 수와 캐시 엔트리 수를 대조해야 누적된 데이터와 불필요한 캐시 엔트리를 구분할 수 있다. [CompanionInstanceCache 13–84](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/character/companion/instance/CompanionInstanceCache.java#L13-L84)

## 정상 경로와 운영 판별 기준

- **일반 몬스터 2,000회 생성·삭제.** 외부 DB 없이 시험용 맵에 실제 `L1MonsterInstance`를 등록하고 삭제했다. 월드 객체 조회, 템플릿 인덱스, 타일 게시 상태가 매 회 정리됐고 최종 등록 수가 시작값과 일치했다. 장시간 실제 사냥과 드롭 장애는 이 시험의 범위 밖이다. [CWorld 238–280](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/CWorld.java#L238-L280) [CWorld 1285–1296](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/model/CWorld.java#L1285-L1296)
- **로그와 계정 캐시.** 관리자 로그는 대기 1,024개 및 256 Ki 문자, 화면 문서는 64 Ki 문자 및 300줄 상한이 있다. JVM에서 보인 Swing 문자열·문서 객체 전체를 이 로그 하나에 귀속할 근거는 없다. CacheD 계정·캐릭터 캐시도 코드에 각각 16,384개 상한이 있다. [ManagerLogBuffer 11–67](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/swing/ManagerLogBuffer.java#L11-L67) [CacheD 45–54](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/storage/CacheD.java#L45-L54) [CacheD 1965–1985](https://github.com/choeyeonggeol16-sketch/1234/blob/c81ba8363d64dff6bf25a61375e0394e870aa9d8/src/l1j/server/server/storage/CacheD.java#L1965-L1985)
- **운영에서 구분할 숫자.** 비슷한 접속자·스폰 수에서 GC 직후의 `L1MonsterInstance`, `L1PcInstance`, `Integer` 수를 시간 간격을 두고 비교한다. `L1MonsterInstance`가 GC 뒤 기준으로 돌아오면 화면에서 보인 증가는 주로 생성 후 수거를 기다린 양이다. 같은 부하에서 GC 직후 수가 계속 오른다면 힙 덤프의 `Path to GC Roots`와 retained size로 어떤 큐·스레드·월드 인덱스가 잡고 있는지 확인한다. `Integer`가 GC 뒤 줄어도 많이 생성된다면 JFR 할당 표본으로 생성 호출을 찾는다.

수정 우선순위는 일상 동작에서 재현된 관리자 창 해제, 광역 공격 버퍼 정리, NPC 삭제 완료 보장 순이다. 몬스터가 계속 쌓이는 운영 증상은 파티 드롭 실패 로그와 GC 이후 잔존 수의 상관부터 확인한다. 이 커밋은 점검 보고서다.

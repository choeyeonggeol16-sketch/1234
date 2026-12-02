# RKern / NC CBoss — 일반 NPC의 보스 전용 상주 필드 제거

- 작성일: 2026-12-02 KST
- 기준: `rkern/latest-20261202-045007 @ 6be2842eb65b090fbd641ddb9e414ea7da482b96` (head 재확인)
- NC 비교: `luannbr/Open_LU4_L2OFF @ abbb2e5f474d40cf12539a8e97fddc52474ed95e`
- 범위: L1NpcInstance의 보스 전용 필드·접근자 및 관련 참조부만. 이번 커밋은 구현·검증 지시 보고서이며 production 소스는 수정하지 않는다.

## 1. NC 실제 구조

- [Boss.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Boss.h): CBoss : public CNPC. 보스 특화 상태 m_nPledgeID 및 m_bIsFieldBoss를 CBoss에 둔다.
- [ReservationNPCSpawnTimer.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/ReservationNPCSpawnTimer.h#L19-L34): CReservationInfo에 예약 종류, 예약 시각, 생존 시간, NPC ID, 좌표, 방향 및 인스턴스 ID를 보관한다. CReservationNPCSpawnTimer가 예약을 관리한다.

가져올 원칙은 일반 NPC의 런타임 상태와 보스 전용 상태 및 예약 설정의 분리다. NC의 보스 혈맹 정책이나 예약 스폰 규칙을 L1에 그대로 이식하는 작업은 아니다. RKern은 이미 대응 관리부가 있으므로 이름 맞추기만을 위해 새 CBoss 객체·서브클래스·관리자 등을 추가하지 않는다.

## 2. RKern 실제 제거 후보

[L1NpcInstance.java 2645~2753](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L2645-L2753)에 다음 10개 필드가 존재한다.

| 필드 | 타입 |
|---|---|
| boss_time | long |
| boss_yn | int |
| boss_onoff | int |
| boss_effect | int |
| boss_type | int |
| boss_hour | int |
| boss_minute | int |
| boss_name | String |
| boss_msg | String |
| yn_msg | String |

일반 몬스터, 상점 NPC 등 보스가 아닌 인스턴스에도 필드 슬롯이 존재한다. 압축 객체 참조가 4바이트인 경우 선언 필드의 합은 long 8 + int 6×4 + 참조 3×4 = 44바이트다. null 참조가 존재한다고 String 객체까지 매번 생성된다는 뜻은 아니다.

현재 해당 블록에서는 각 필드의 선언 및 getter/setter가 확인된다. 전체 SRC의 외부 호출·reflection·직렬화 참조에 대한 전수 조사는 아직 하지 않았으므로 10개가 모두 미사용이라고 확정하지 않는다.

## 3. 기존 관리 구조 재사용

- [CBossNpcMaker.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/npc/spawn/boss/CBossNpcMaker.java#L250-L305): 보스 생성·월드 등록·생존시간에 따른 삭제 타이머·출현 공지의 실제 경로가 이미 존재한다.
- [CBossNpcMaker.java 348~370](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/npc/spawn/boss/CBossNpcMaker.java#L348-L370): announceSpawn이 CNpcSpawnDefine.getMentMessage()를 직접 참조하며, 초대는 BossTeleportInvites에 definition을 전달한다.
- [CNpcSpawnDefine.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/npc/spawn/boss/CNpcSpawnDefine.java): 보스 NPC ID, 스폰 좌표/맵, 시간·요일, 보스 이름, 공지 및 초대 메시지, 표시 효과 등의 설정을 보유한다.
- [BossTeleportInvites.java](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/npc/spawn/boss/BossTeleportInvites.java#L29-L93): Spawn record가 world, smartId, CBossSpawnKey, definition, 맵 객체 및 초대 만료 시각을 보관한다. 실제 NPC 생존·세대·맵 및 설정 일치 여부를 확인한다.

따라서 보스 예약 정보나 설정값을 일반 NPC에 복제할 필요가 있는지 먼저 확인하고, 미사용이면 삭제한다. 살아 있는 보스의 개별 런타임 상태가 실제 필요한 경우에만 현재 보스 관리 구조의 정확한 소유자에게 이관한다.

## 4. 구현 지시 — 최소 변경

1. 직전 최신 누적 SRC 전체에서 10개 필드명 및 모든 `get_boss_*`, `set_boss_*`, `get_yn_msg`, `set_yn_msg` 참조를 전수 조사한다. 클래스 외부 읽기·쓰기·빌더 명령·HTML/스크립트·reflection·직렬화·테스트·DB 매핑까지 검사한다. 다른 클래스에서 우연히 같은 이름을 쓰는 경우를 구분한다.
2. 실행 참조가 없는 필드와 getter/setter는 함께 삭제한다. 설정 복사나 호환용 setter가 남아 있다면 실제 필요성을 확인한 후 호출부를 정리한다. 값은 사용되지 않는데 no-op 접근자만 남기지 않는다.
3. 실제 사용되는 보스 설정은 CNpcSpawnDefine/CBossNpcMakerDB 및 기존 스폰 설정에 연결한다. 예약 시각과 재스폰 상태는 기존 CRespawnTimer/CNpcRespawnStore, 공지·초대 상태는 기존 보스 공지·BossTeleportInvites 경로를 우선 이용한다. 각 값의 의미와 수명, key, reload generation, 동적 맵, 중복 스폰 여부를 확인하고 서로 다른 보스 인스턴스의 상태가 혼합되지 않게 한다.
4. 실제 per-boss 상태를 공유 설정으로 잘못 옮기지 않는다. 필요한 경우 기존 보스 관리부가 소유하는 상태에만 배치한다. 기존 CNPC/몬스터 생성 팩토리·상속을 불필요하게 변경하지 않는다. 새 전용 worker, 스레드, 큐, per-NPC wrapper, 락, 일반 NPC용 보스 참조 필드 추가 금지.
5. 인접한 `_homeRnd`, getHomeRnd(), setHomeRnd()는 보스 전용 필드 목록에 포함되지 않는다. 일반 스폰·이동·귀환 등 다른 기능에 필요한 상태와 무관한 코드는 보존한다.
6. 기존 DB 테이블·컬럼·데이터·스폰 설정·CacheD 저장 규약 변경 금지. 이번 변경은 Java의 런타임 필드 정리이며, 최신 권위 DB와 실제 관련 매핑은 적용 전에 확인한다. DB 계약상 추가 변경이 필요한 참조가 발견되면 독단적으로 변경하지 말고 별도 보고한다.

## 5. 검증 및 채택 기준

- 전체 의존성을 갖춘 Java 21 컴파일 및 전수 참조 검증. 제거 대상으로 확정한 필드 및 accessor의 미정리 실행 참조 0건.
- 일반 몬스터·상점 NPC·경비 NPC·펫·서먼·컴패니언 생성 및 동작 회귀. 보스 스폰 설정과 무관한 동작이 달라지지 않아야 한다.
- 보스 고정/랜덤 스폰, 동시 동일 NPC ID 스폰, 인스턴스 맵, 생존시간 종료, 사망/삭제/재스폰, 서버 재시작 및 설정 reload, 출현 공지·사운드·초대·텔레포트 응답, 초대 만료 및 stale 응답, 실패 시 rollback 확인.
- 기존 CRespawnTimer/CBossNpcMakerDB/CNpcRespawnStore의 재스폰 중복 방지 및 persistence 의미 유지. 기존 이벤트 UI 및 보스 출현 관련 메시지·표시 효과 유지.
- 같은 JVM 옵션에서 JOL 클래스 레이아웃, 실제 NPC 수별 heap histogram/retained heap, 생성 비용 및 GC를 비교한다. 5만 NPC × 44바이트 = 2,200,000바이트(약 2.10 MiB)는 필드 합산 추정치일 뿐이다. 실제 순절감은 정렬·패딩·하위 클래스 배치 및 최종 삭제한 필드 수에 따라 달라진다. 별도 객체를 추가해 이득을 상쇄하지 않는다.

## 6. 완료 상태

NC와 RKern 구조 및 실제 공지/초대 경로를 정적으로 대조했다. 전체 참조부 감사, production 코드 변경, Java 컴파일, DB 및 인게임 회귀, JOL/heap 실측은 아직 수행하지 않았다. 최종 구현자는 삭제/이관한 필드와 참조부 및 검증 결과를 제출해야 한다.

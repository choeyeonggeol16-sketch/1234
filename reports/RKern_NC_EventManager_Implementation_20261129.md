# RKern 월드 이벤트 일정 통합

기존 CIO 타이밍 휠의 `CServerTimer`와 `CWorldWork`를 사용한다. `CEventManager`에서 정의, 이벤트 조회, 활성화, 리로드, 종료와 다음 실행 시각을 관리한다. 실제 경기 진행, 보스 스폰, 선박 처리, 혈맹 랭킹 SQL은 각 소유자가 실행한다. [구현 지시서](https://github.com/choeyeonggeol16-sketch/1234/blob/c372841b8bdf37b8ec5e617b4384664bcd3edbce/reports/RKern_NC_EventManager_Unification_Remove_Azmodan_20261129.md)

| 기존 책임 | 구현 |
| --- | --- |
| MinuteScheduler, AbstractDateScheduler, DateSchedulerLoader | `model.world.event.CEventManager`, `CEvent`, `CWorldEvents` |
| 시간제 사냥터, NPC 입구, 배틀필드 | `TimePeriodInfo`, `CEvent_World`, `CFieldCycleSystem`, `CFieldCycle`, `CEventMatch` |
| DominanceTimeController | `CReservationNPCSpawnTimer`와 기존 층별 보스 실행부 |
| ShipTimeController | `CShipController`, `CShipAction` |
| ServerMacroLoader, 자동공지 | `CReservationAnnounceTimer`, `CAnnounceTimer` |
| 버그베어, 투견, 무한대전 | `CEventManager` 일정과 기존 경기 소유자. 투견과 무한대전 등록은 `CEventMatchMgr` |
| 혈맹 랭킹, 상점, 아지트와 정산 | 공통 예약과 lifecycle. 아지트의 deadline 및 게임 시간 정산은 기존 소유자가 처리 |

공개 OFF 복원본의 매니저 및 월드 이벤트 인터페이스를 명칭의 기준으로 삼았다. `CWorldEvents`는 RKern의 초기 등록을 모으는 Java 클래스다. 버그베어의 상태 진행과 영속 저장은 기존 `BugRaceController`와 `BugRacePersistence`가 처리한다. [GameEventSystem.h L119–184](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/GameEventSystem.h#L119-L184) · [GameEventSystem.h L1130–1212](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/GameEventSystem.h#L1130-L1212) · [FieldCycle.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/FieldCycle.h) · [EventMatch.h](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/EventMatch.h#L118-L248)

시간제 사냥터는 KST 일정의 개방과 종료에만 예약한다. 기간이 겹치면 마지막 종료까지 입장할 수 있다. 종료하면 먼저 입장을 닫고 해당 맵의 플레이어를 각 세션 소유자에서 귀환시킨다. 유료 입장은 기존 영수증을 사용하며, DB 차감 직전에 개방 상태와 목적지를 재검사한다. DB 일정이 없는 입구에는 기존 rodun 설정을 사용한다. GM 액션 리스너 리로드는 새 DB 정의를 읽는 데 실패하면 기존 설정을 유지한다. `Net.sql`은 그대로 사용한다.

검증 범위는 Java 21 전체 빌드, 시간 창과 DST 단위 회귀, 임시 MariaDB의 실제 Net.sql 로드, 열려 있는 사냥터의 정상 및 SQL 실패 리로드, 로컬 세션을 이용한 텔레포트와 기존 기능 회귀다. 전체 게임 클라이언트 플레이, 운영 서버 반영, 5,000명 동시접속 A/B 성능 측정은 별도 검증이 필요하다.

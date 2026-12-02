# NC 대조 — 컴패니언 자연 회복 Owner 통합 작업 지시서

- 작성일: 2026-12-02
- 기준: `rkern/latest-20261202-045007`, 생산 코드 기준 커밋 `8ed5426356e408aaa1737a645fb81bce7f150c08`
- NC 비교 대상: Open_LU4_L2OFF 복원 소스 `abbb2e5f474d40cf12539a8e97fddc52474ed95e`
- 상태: 소스 대조 및 구현 지시만 작성. 생산 코드 변경, 컴파일, 성능 측정, 인게임 검증 없음.

## 1. 결론

일반 몬스터와 서먼의 HP/MP 자연 회복은 이미 CNPCServer의 NPC별 deadline 방식으로 구현되어 있다. 재구현하지 않는다. PC의 666ms Heartbeat도 유지한다.

수정 대상은 컴패니언 전용 추가 회복의 전역 순회 경로뿐이다. 기존 NPC Owner / intrusive Timing Wheel에 편입하여 CWorldWork의 전역 회복 작업과 관련 중복 실행 방지 상태를 없앤다. HP가 최대인 경우 MP 추가 회복까지 건너뛰는 기존 문제를 함께 수정한다. 훈련시간 초기화는 보존한다.

## 2. NC 확인 사항

- [L2Server CreatureServer.cpp:276, 3668–3729, 677, 9579](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/CreatureServer.cpp#L276): CCreature의 공통 Heartbeat 기본 666ms, 최초 667~1332ms 랜덤 분산. 정상 활성 처리 중 5틱마다 OnRegenTimer 호출. HP와 MP는 별개 조건으로 회복.
- [L2Server NPC.cpp:1473](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/NPC.cpp#L1473): CNPC::TimerExpired가 CCreature::TimerExpired를 호출.
- [L2Server NPC.cpp:6049](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/NPC.cpp#L6049): 일반 월드, 휴면 허용, 주변 사용자 없음, 살아 있음 조건에서 3000ms 후 재검사. 휴면 시 공통 Heartbeat의 나머지를 건너뜀.
- [L2Server Pet.cpp:847, 2015, 2117](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2Server/src/Pet.cpp#L847): CPet → CSummon → CNPC → CCreature의 공통 타이머 경로. 펫 전용 상태는 파생 처리.
- [Shared IOC.cpp:1010–1055](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.cpp#L1010): AddTimer는 현재 실행 스레드의 타이머 큐에 만료 기록 등록. [259–295](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/Shared/src/IOC.cpp#L259)의 만료 처리로 연결.
- [L2NPC NPC.cpp:1419](https://github.com/luannbr/Open_LU4_L2OFF/blob/abbb2e5f474d40cf12539a8e97fddc52474ed95e/L2NPC/src/NPC.cpp#L1419): AI 타이머는 Serializer를 경유하는 별도 행동 주기. L2Server의 회복 Heartbeat와 혼동하지 않는다.

NC의 666ms Heartbeat, 3330ms 회복 주기, 휴면 정책을 RKern 전체 NPC에 그대로 추가하지 않는다. 기존 L1 회복 주기와 AI 행동 예약이 기준이다.

## 3. RKern 확인 사항

| 항목 | 실제 소스 경로 | 판단 |
|---|---|---|
| 일반 NPC/몬스터 | [L1NpcInstance.java:3046–3122](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/Instance/L1NpcInstance.java#L3046) | _regenSmartId, _nextHprAt, _nextMprAt로 템플릿 회복 관리. HP/MP 독립 조건. 유지. |
| NPC 실행기 | [CNPCServer.java:1018–1025, 1084–1118](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/npc/ai/CNPCServer.java#L1018) | 기존 4개 Owner, 20ms wheel. npcRegenerationDeadlineMs를 AI·Action·채팅·삭제 deadline과 합쳐 스케줄링. 유지. |
| 월드 등록/회수 | [CWorld.java:280–345](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/CWorld.java#L280) | installObject에서 StartRegeneration, 제거/교체 시 StopRegenerationIfUnregistered. 유지. |
| 서먼 | [L1SummonInstance.java:30, 64–89, 106–165, 339–375](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/Instance/L1SummonInstance.java#L30) | L1NpcInstance 상속. 두 생성 경로 모두 storeAndEnterWorld → StartRegeneration. 소환·테이밍·좀비의 실제 템플릿 회복 설정에 따라 실행. 삭제는 super.deleteMe 경유. 별도 수정 불필요. |
| 컴패니언 | [L1CompanionInstance.java:65, 297–306, 818–824, 919–925](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/Instance/L1CompanionInstance.java#L919) | 동일한 기본 NPC 회복 경로 + 전역 추가 회복. 추가 회복량 max(스킬 HPR + 스탯 HPR, 1), MP +1. |
| 전역 추가 회복 | [CompanionRegenerator.java:58–75, 111–124](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/character/companion/instance/CompanionRegenerator.java#L58) | CGameTime 초 리스너 → CWorldWork.execute(this) → getAllCompanions 순회. HP 최대이면 MP 회복도 누락. 이 경로만 제거. |
| 회복 주기 설정 | [CompanionSettings.java:104–106](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/character/companion/CompanionSettings.java#L104) | RegenerationTickSeconds를 DB에서 로드. 기존 설정값을 보존; 실제 운영 DB 값은 확인하지 않음. |
| PC | [CRegenController.java:28–43, 109–167](https://github.com/choeyeonggeol16-sketch/1234/blob/8ed5426356e408aaa1737a645fb81bce7f150c08/rkern/src/l1j/server/server/model/character/scheduler/CRegenController.java#L109) | 666ms heartbeat와 L1 상태별 회복 카운터. 유지. |

서먼의 구조적 연결은 확인됨. 각 서먼 템플릿의 실제 HPR/MPR 데이터가 모두 양수라는 뜻은 아니다. 일반 NPC 회복은 템플릿 간격과 양이 양수일 때에만 예약한다.

## 4. 구현 지시 — 변경 예정 생산 파일 3개

### A. L1NpcInstance.java

- 기존 StartRegeneration / StopRegeneration / npcRegenerationDeadlineMs / tickRegeneration의 수명·Owner 검증을 재사용한다.
- 컴패니언 전용 추가 회복 deadline을 기존 NPC deadline 최소값에 포함한다. 템플릿 HPR/MPR이 모두 비활성인 컴패니언도 추가 회복이 유효하면 wheel에 등록되어야 한다. 두 기본 deadline이 0이라는 이유로 추가 회복을 종료하지 않는다.
- 컴패니언 전용 deadline은 가능하면 L1CompanionInstance에만 둔다. 모든 NPC에 666ms heartbeat, 추가 상태 객체, 공통 필드, 개별 Future를 부과하지 않는다.
- 기존 NPC monitor / Owner 직렬화와 smartId 검증을 이용한다. 새로운 락, 워커, 큐, 회복 클래스는 추가하지 않는다.
- 기본 템플릿 회복은 기존대로 유지. 컴패니언 전용 추가 회복의 주기와 양은 독립적으로 유지하며, 기존 두 경로가 모두 유효했던 경우 정상적인 추가 회복을 실수로 삭제하지 않는다.
- 삭제, 사망, 부활, 변신, 객체 교체, 재등록 후 낡은 deadline이 실행되지 않도록 기존 수명 처리에 함께 연결한다. HP 회복 콜백이 생명주기·템플릿을 바꾸면 후속 MP 회복을 중단한다.

### B. L1CompanionInstance.java

- 기존 do_update_regen_tick의 HP 회복량 계산을 그대로 보존하되, HP 부족 시에만 적용하고 MP 부족 시 MP +1을 독립 처리한다. MP는 기존 changeNpcMp 경로처럼 일관된 clamp 및 생명주기 보호를 사용한다.
- 마스터 없음, 파괴, 사망, 사망 정산 진행, 잘못된 world smartId에서는 실행하지 않는다.
- RegenerationTickSeconds 설정을 그대로 사용. 정상 양수 설정은 long 밀리초로 환산하고, 0/음수의 기존 동작(초 리스너마다 조건 충족)을 조사하여 호환 처리하거나 명시적으로 검증한다. NC의 3330ms를 강제하지 않는다.
- 기존 전역 회복은 서버 초 카운터에 위상이 맞춰져 있었다. 개별 deadline의 최초 위상을 분산할 경우 첫 회복 시점 차이가 생길 수 있으므로 설계 선택을 기록하고 검증한다. 연속 회복 간격은 기존 설정을 보존한다. 중복 등록, 과거 만료 일괄 보상 지급 금지.

### C. CompanionRegenerator.java

- 전역 회복 Runnable, 회복 전용 AtomicBoolean, 누적 초 카운터, getAllCompanions 회복 순회, CWorldWork.execute(this) 제거.
- 기존 CGameTime 등록과 do_traning_initialized의 매일 훈련시간 초기화, 공지, DB 갱신 유지. 기존 초기화 호출부 호환 확인.
- getAllCompanions API 자체는 삭제하지 않는다. 저장 등 다른 기능에서 사용된다.
- do_update_regen_tick 및 CompanionRegenerator의 모든 호출부를 검색해 중복 회복 경로가 없는지 확인.

CNPCServer, 일반 몬스터, 서먼, PC 회복, AI/공격/이동, 네트워크, DB 스키마는 변경 대상에서 제외한다. 추가 변경이 꼭 필요하면 근거를 먼저 기록한다.

## 5. 필수 검증

1. HP 부족/MP 부족, HP 최대/MP 부족, HP 부족/MP 최대, 둘 다 최대. 회복량·clamp·필요 없는 상태 패킷 여부.
2. 기본 NPC HPR/MPR 없음, 둘 중 하나만 있음, 둘 다 있음. 컴패니언 추가 회복 예약 누락·중복 없음. 몬스터/서먼의 기존 템플릿 회복 결과 동일.
3. 소환, 소환 해제, 로그아웃, 사망, 부활, 변신, 객체 ID 재사용 및 낡은 smartId. AI 정지 중에도 유효한 회복 실행, 파괴/사망 이후 회복 금지.
4. HP 회복 중 상태 변경, 외부 공격과 경쟁, MP drain과 경쟁. lost update 및 사망 이후 회복 방지.
5. 긴 지연, wheel catch-up, 반복 등록, 설정 경계값 및 최초 위상. 회복 폭주 금지.
6. 훈련시간 초기화 및 관련 공지/DB 처리의 기존 동작 유지.
7. 전체 Java 21 의존성 컴파일, 기존 NPC/컴패니언/서먼 회귀, 다수 NPC·컴패니언 부하 전후 비교. 전역 회복 작업 제출 제거, 신규 스레드/큐/락 없음 확인.

실제 수정 및 검증 결과가 나오기 전에는 성능 향상이나 완료를 주장하지 않는다.

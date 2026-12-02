# 포우 슬레이어·트리플 애로우 — World worker 경유 제거 지시

- 기준: RKern `6be2842eb65b090fbd641ddb9e414ea7da482b96`, 2026-12-02.
- 범위: 멀티히트 작업 실행 경로만 변경한다. 게임 동작 수정 및 다른 시스템 리팩토링 금지.
- 이 문서는 작업 지시서이며 production 수정본이 아니다.

## 확인된 현재 코드

[CSkillEffectActivation.java 939~1005](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/CSkillEffectActivation.java#L939-L1005): 트리플/포우 모두 3회, 80ms 간격. [4025~4139](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/skill/CSkillEffectActivation.java#L4025-L4139): 시전당 Runnable 하나를 재사용하지만 CWorldWork.execute/scheduleRequired를 경유하여 공격을 실행한다. 스킬당 전용 스레드를 새로 생성하는 것은 아니다.

## 작업 지시

- 포우/트리플의 CWorldWork 실행 및 예약 경유만 제거하고 기존 CIO 타이밍 휠 및 캐릭터 Serializer를 재사용한다. 다른 기능이 사용하는 CWorldWork 자체와 worker pool을 삭제하지 않는다. 새로운 worker/스레드/작업 큐/스케줄러를 만들지 않는다.
- [CIOThreadCallback.scheduleActionTimer](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CIOThreadCallback.java#L2662-L2685), [CThreadLocalTimer](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/network/thread/CThreadLocalTimer.java#L347-L357)의 기존 timer ID/generation 전달 및 serializer admission 재시도 경로를 사용한다. 필요 시 멀티히트 전용 timer ID와 generation을 기존 구조에 분리해 추가한다. 기존 TIMER_ACTION의 generation을 덮어쓰지 않는다.
- [CCreatureController](https://github.com/choeyeonggeol16-sketch/1234/blob/6be2842eb65b090fbd641ddb9e414ea7da482b96/rkern/src/l1j/server/server/model/character/action/CCreatureController.java#L1121-L1186)의 현재 Action을 3타 완료까지 점유하지 않는다. 기존 이동·평타·자동공격·다음 스킬의 실행 가능 시점과 pending 처리 정책을 유지한다. 타격별 Runnable 추가 및 per-hit timer wrapper 할당을 피하고 기존 타이머 노드 재사용 경로를 우선 이용한다.
- 기존 3타, 기준 시각으로부터 0/80/160ms 목표 deadline, 늦은 타격의 catch-up, 기존 무기/변신/대상/맵/사망 검사, token 교체에 따른 이전 시전 무효화, 공격 경로 t.onAction(a), 스킬 비용 및 재사용 제한, 약점 노출 충전 소비·이펙트·패킷·사운드를 유지한다. 매 타격에서 스킬 전체를 다시 시전하지 않는다. 정상 시전의 runSkill → useConsume → sendGrfx → setDelay 흐름을 추적하고 첫 타격을 handler 내부에서 무조건 동기 호출해 순서를 바꾸지 않는다. 최초 타격은 기존 비동기 시작 의미를 고려하여 시전 완료 후 serializer 전달이 가능한지 확인한다.
- 기존 코드가 사망/맵 불일치 등 일부 return 후에도 남은 타격 예약을 수행하는 동작 및 포우 충전의 평타 간섭 가능성은 이번 범위 밖이다. 발견만 보고하고 사용자 승인 없이 정책 수정 금지.
- stale session/actor identity, 타이머 admission 실패 및 overload retry, 재시전, 로그아웃/재접속, target ID 재사용, 타격 중 예외, 타이머의 중복/유실 여부를 검증한다. 기존과 달라질 수 있는 실행 순서는 숨기지 않고 비교 결과를 제출한다. 기존 owner에서 다른 actor에 직접 mutation하는 경로의 안전성을 확인한다.
- 실제 구현 전 최신 누적 SRC의 호출부 전수 확인 및 전체 Java 컴파일, 실제 3연타/이동/PSS/평타/재시전/포우 약점 노출 동등성 검증을 수행한다.

**수정 대상은 포우/트리플의 World worker 경유뿐이다. DB, 스킬 밸런스, 전투 공식, 일반 Action 및 다른 World 작업은 변경하지 않는다.** 현재는 정적 소스 대조만 완료했고 실행 회귀 및 실게임 검증은 완료되지 않았다.

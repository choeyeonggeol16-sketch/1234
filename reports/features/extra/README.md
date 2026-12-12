# 추가 동작 비교

JDK 21과 Python 3을 사용합니다. 저장소 루트에서 `reports/features/verify.py`가 출력한 Results 디렉터리를 첫 번째 인자로 전달합니다. 각 검사는 임시 폴더와 별도 JVM을 사용하며, 검사 이름을 생략하면 세 가지를 차례로 실행합니다.

```sh
python3 reports/features/extra/run.py "$RESULTS" potions
python3 reports/features/extra/run.py "$RESULTS" smaller
python3 reports/features/extra/run.py "$RESULTS" tile
```

실행 대상은 Results의 `after/production`과 `after/memory`입니다. 의존성은 `reports/features/lib`, 게임 데이터는 현재 체크아웃의 `src`에서 읽습니다.

기준 해시는 커밋 `835c198560bbcedb681ca3e7f127d9cc10a437c4`에서 별도로 실행한 세 검사의 출력을 사용했습니다. 스크립트는 현재 결과의 줄바꿈을 LF로 맞춰 저장한 SHA-256과 비교합니다. 기준 버전은 다시 실행하지 않습니다.

| 검사 | 검사 범위 | 해시 입력 |
|---|---|---|
| potions | 물약 효과와 전송 실패, 피리, 탑 이동 제한 36건. 전송은 테스트 대역 사용 | PotionCheck 표준 출력 전체 |
| smaller | 주간 도감 보상, NPC 대화, 구슬 명령 112회. 일부 로더와 패킷은 테스트 대역 사용 | Smaller 표준 출력 전체 |
| tile | 점유·예약, 이동, NPC 동작, 동시 점유 경쟁 등 3,665개 단언 | TileTest에서 `PASS `로 시작하는 행 |

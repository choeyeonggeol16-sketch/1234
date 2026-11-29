# Libman식 Selector 실험 결과

고정 Selector를 운영 기준으로 유지한다. Libman식 리더·팔로워에서 소켓별 병렬 I/O는 확인했다. 5,000 혼합 부하의 처리량은 비슷했고 응답당 CPU와 포화 처리량은 기존 고정 Selector가 유리했다.

## 구현과 기준

- A는 운영 누적 커밋의 `CSelectorTransport`와 고정 owner다. B는 공용 Java 21 Selector 위에서 readiness를 가져간 워커가 선출 락을 먼저 풀고 직접 읽기·쓰기와 완료 콜백을 실행한다. 소켓당 실행권과 완료 세대를 검사하고 리더가 관심 이벤트와 등록 정리를 맡는다.
- C는 B에서 리더가 blocking select에 들어갈 때만 완료 게시자가 `wakeup()`하도록 바꾼다. 완료 목록 확인과 대기 표시를 하나의 잠금에서 처리한다. 두 후보는 실험 디렉터리에 있으며 동일한 암호화·프레임·버퍼 테스트 콜백을 사용한다.
- 운영 기준 커밋은 `ead7a586ed6c9b3bf439529ee6b7fd1b9b545479`다. A/B 실행은 `69694ed9c284bbac3b1a4a67eeada7cb333d6ead`, A/B/C 실행은 `61de86c44dd0881b6550b2a13f73f7d2ec1f5b65`다. [실험 지시서](https://github.com/choeyeonggeol16-sketch/1234/blob/ee038ae29bbef4a769472b58a20638e084c878bd/reports/RKern_Libman_J5Proactor_LeaderFollower_Selector_AB_20261129.md)

## Windows A/B

Windows Server 2025, Java 21 Temurin, `sun.nio.ch.WEPollSelectorImpl`을 사용했다. 기본은 양쪽에 워커 2개와 JVM CPU 설정 2개를 줬으며 4워커 행만 양쪽 설정을 4개로 맞췄다. 5초 예열, 10초 측정과 독립 JVM 교차 실행을 사용했다. 각 쌍은 같은 러너에서 실행했다. 10,000연결은 임시 포트 사용량에 맞춰 2·2·1쌍으로 나눴다.

| 부하 | 비교 쌍 | 초당 응답 A → B | 실제 송신부터 RTT p99 A → B (ms) | 서버 CPU A → B (µs/응답) | B가 RTT p99에서 앞선 쌍 |
|---|---:|---:|---:|---:|---:|
| 1,024 전원 활성 · 창 1 · 256 B | 5 | 34,265 → 27,934 | 50.88 → 58.67 | 14.52 → 33.85 | 1/5 |
| 1,024 전원 활성 · 창 8 · 256 B | 5 | 120,035 → 100,359 | 105.57 → 129.19 | 4.41 → 8.98 | 0/5 |
| 5,000 중 1,000 활성 · 초당 16,000건 · 64 B | 5 | 15,997 → 15,997 | 0.61 → 0.77 | 12.50 → 19.63 | 2/5 |
| 5,000 전원 활성 · 창 1 · 256 B | 5 | 38,650 → 22,188 | 220.95 → 296.89 | 14.14 → 35.04 | 1/5 |
| 1,024 전원 활성 · 창 8 · 4 KiB | 5 | 81,772 → 74,068 | 122.76 → 130.61 | 11.53 → 13.43 | 0/5 |
| 10,000 중 1,000 활성 · 초당 16,000건 · 64 B | 5 | 15,998 → 15,996 | 1.53 → 4.78 | 23.34 → 42.39 | 0/5 |
| 5,000 혼합 · 60초 지속 | 1 | 15,999 → 15,999 | 1.49 → 2.02 | 25.23 → 38.58 | 0/1 |
| 5,000 혼합 · 양쪽 워커 4개 | 5 | 15,997 → 15,996 | 1.25 → 5.44 | 23.83 → 46.78 | 0/5 |

5,000 혼합 부하의 예정 송신 시각 기준 p99는 2.71 → 2.93ms였다. 응답당 할당량은 16.0 → 63.7 B였다. 별도 계측 회차에서 다른 워커의 쓰기 중 읽기를 시작한 횟수는 76,526건이었다. 계측 회차는 성능 중앙값과 분리했다. [Windows A/B 원본 로그와 아티팩트](https://github.com/choeyeonggeol16-sketch/1234/actions/runs/46261634194)

## Windows A/B/C

동일 러너에서 세 구성을 순환 순서로 실행했다. 5,000 혼합 부하는 임시 포트 사용량에 맞춰 2·2·1회로 분할했다. 표는 구성별 5회 중앙값이다. 깨우기는 준비·종료 구간을 포함한 전체 호출 수를 인계 횟수로 나눴다.

| 부하 | 초당 응답 A → B → C | RTT p99 A → B → C (ms) | 서버 CPU A → B → C (µs/응답) | 인계 1,000건당 wakeup B → C |
|---|---:|---:|---:|---:|
| 5,000 혼합 | 15,998 → 15,997 → 15,998 | 1.64 → 0.77 → 0.91 | 17.97 → 27.64 → 28.42 | 941.1 → 381.0 |
| 1,024 포화 · 창 8 | 310,014 → 236,974 → 233,472 | 43.24 → 50.16 → 49.67 | 1.78 → 3.65 → 3.71 | 960.7 → 621.5 |

5,000 혼합에서 C의 인계당 깨우기는 B 대비 59.5% 줄었다. C의 RTT p99가 A보다 낮았던 쌍은 1/5였고 B보다 낮았던 쌍은 1/5였다. [Windows A/B/C 원본 로그와 아티팩트](https://github.com/choeyeonggeol16-sketch/1234/actions/runs/46261844326)

## 검증과 범위

Windows 부하 시험은 A/B 74회, A/B/C 30회 완료했다. 전 회차에서 암호화 응답 바이트와 순서를 대조했고 소켓과 버퍼 대여가 모두 0으로 돌아왔다. 세 구성 모두 분할 프레임, 느린 수신자, 절반 종료, 연결 리셋 128회, 리스너 시작 3회 및 종료 회귀를 통과했다.

이 실험은 운영 소스와 같은 고정 `CSelectorTransport`를 독립 바인딩해 공통 테스트 콜백으로 비교했다. 실제 월드 핸들러, 논리 샤드 소유권, 타이머와 외부 게임 생산자의 순서에 대한 운영 검증은 별도다. ETW 스케줄링, CPU 이동과 읽기·송신 대기의 세부 시간은 이 행렬에서 계측 범위에 포함되지 않았다. 지속 시험은 60초 한 쌍이다.

## 원본과 재현

SourceForge JProactor SVN r103에서 다섯 파일을 받아 HEAD와 일치함을 확인했다. `Demultiplexor`가 선출 락을 푼 뒤 `dispatchEvents`를 호출하고, `TCPAsynchChannel`이 I/O와 이후 관심 이벤트를 처리하는 순서를 확인했다. 파일 헤더는 Terabit Public License를 명시한다. 라이선스 본문은 해당 트리 경로에서 확인하지 못했다. 후보는 이 실행 정책을 독립 구현했다. [SVN r103 소스 트리](https://sourceforge.net/p/jproactor/code/103/tree/trunk/jproactor/src/au/com/terabit/jproactor/)

| 원본 파일 | SHA-256 |
|---|---|
| `Demultiplexor.java` | `513751743974ad22ec23f52db440c9a04105a22ee0c361508791f1ac3e521267` |
| `TCPAsynchChannel.java` | `970ff32e7d30c2db00c9e8b4cc6564debfa3868d8e1536dd00454fbb60af49e1` |
| `AsynchChannel.java` | `777a349705747567c325e28f39458c04268e9d3dbec80768c297d1f3a7fe4435` |
| `OpRead.java` | `4d1d8d839de1f51fb244381d11fed29ccf8e31e70ea866db040647803e09c8eb` |
| `OpWrite.java` | `d42b937f40cabf19f98f3eadd991bfd476184e4b373f1c5dca54834e555c87fd` |

저장소 루트에서 Java 21과 Python 3.12로 실행한다. 출력 폴더에는 각 회차의 `results.jsonl`, `environment.json`, 서버·클라이언트·GC 로그가 저장된다.

```powershell
python rkern/docs/libman_selector_ab_20261129/run_libman_ab.py --profile mixed-5000 --output out/mixed-ab
python rkern/docs/libman_selector_ab_20261129/run_libman_ab.py --profile w8-1024 --compare-wakeups --output out/w8-abc
python rkern/docs/libman_selector_ab_20261129/run_libman_ab.py --verify-only --compare-wakeups --output out/wire
```

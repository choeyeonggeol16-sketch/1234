# RKern 테스트 적용본 · 2026-12-14

쇼크 스턴을 포함한 표시 효과 12종을 바꾼 [da44cfe](https://github.com/choeyeonggeol16-sketch/1234/commit/da44cfe6f11a7cea964b66a5a443243682921c2a) 기준이다. 매니저창의 제목은 `Lineage Server`이고 성능 분석에서 여는 진단창의 제목은 `서버진단`이다. 실행 스크립트나 IDE에서 메인 클래스를 직접 지정할 때는 `l1j.server.swing.CServerManager`를 사용한다. SQL은 [DB 폴더](DB/)에 따로 모았다.

**12월 13일 누적본 `34e2d5b` 이후의 DB라면 이번 변경에 추가로 실행할 SQL은 없다.** 버전이 불확실하면 [DB 적용 순서](DB/README.md)에 따라 먼저 `DB/00_check.sql`만 실행한다.

## 적용 순서

1. 기존 테스트 서버를 중지하고 소스와 실행 폴더, DB를 백업한다. 기존 설정, 라이브러리, 맵을 유지한다.
2. 기존 프로젝트의 `src`를 통째로 교체한다. 예전 Java 파일과 컴파일된 클래스가 섞이지 않도록 출력 폴더를 비우고 JDK 21, UTF-8, `--enable-preview --release 21`로 클린 빌드한다. `src/script`가 빌드 결과의 `script/` 경로에 들어가게 한다. 실행 시에도 Java 21의 `--enable-preview`를 사용한다.
3. 실행 폴더의 `script/definitions` 또는 `-Drkern.definition.npc`, `-Drkern.definition.trap`에서 외부 파일을 쓰면 해당 파일이 내장본보다 우선한다. 기본 파일은 `src/script/definitions/npc.tsv`와 `trap.tsv`로 갱신한다. 커스텀 파일은 ID별로 `impl`과 `type`만 대조해서 설정을 보존한다. `npc_ai_param.tsv`는 기본값을 사용하면 별도 복사가 필요 없다.
4. 기존 테스트 DB로 기동한다. 쇼크 스턴을 맞은 캐릭터와 관전자 화면에서 표시 시작, 기절 해제, 시야 재진입을 확인한다. 서버의 기절 시간과 클라이언트의 효과 재생 길이는 다를 수 있다.

외부 `npc.tsv`에 구형 클래스명이 남으면 로딩이 중단될 수 있다. 쇼크 스턴의 `81162` 행은 `impl=CEffect`, `gfxid=15101`이다. `L1Merchant`는 `CShopKeeper`, `L1NpcShop`은 `CMerchant`이므로 접두사를 일괄 치환하지 않는다.

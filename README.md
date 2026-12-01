# Minigame Template

Semion TD의 라이브러리 구성을 Minecraft 26.3으로 포팅한 서버 전용 Fabric 모드 템플릿이다. 운영 설정은 포함하지 않으며, 게임 로직은 아래 마법 프로토타입뿐이다.

## 개발 환경

| 항목 | 버전 |
|---|---|
| Minecraft | 26.3 |
| Java | 25 |
| Gradle Wrapper | 9.7.1 |
| Fabric Loom | 1.18.2 (`net.fabricmc.fabric-loom`) |
| Fabric Loader | 0.20.1 |
| Fabric API | 0.166.2+26.3 (sigil 0.4.0 요구 버전) |
| 매핑 | 비난독화 Minecraft, 별도 매핑 의존성 없음 |

Java 25를 설치하고 `JAVA_HOME`을 해당 JDK로 설정한다. Gradle은 포함된 Wrapper로 실행한다.

```sh
./gradlew test runGameTest build --console=plain --no-daemon
```

Windows에서는 `gradlew.bat`를 사용한다. 배포용 JAR은 `build/libs/minigame-template-1.0-SNAPSHOT+26.3.jar`다. `-sources.jar`는 소스 배포용이다.

`test`는 모드 메타데이터와 진입점, 마법진 연출 곡선, 스프라이트 자산 규격을 확인하고, `runGameTest`는 전용 서버에서 라이브러리 로딩과 주문의 시전·재사용·취소·중단·명중을 검사한다. GameTest는 Fabric API의 기본 빈 구조물을 사용하며 별도 맵이 필요 없다. 원본과 같은 GameTest 설정에 `eula = true`가 포함되어 있으므로 실행 전 Minecraft EULA를 확인한다.

개발 서버는 다음 명령으로 실행한다. 처음 실행하면 `run/eula.txt`에서 EULA 동의 여부를 직접 설정하고 다시 실행한다.

```sh
./gradlew runServer --console=plain
```

이 템플릿은 `environment: server`다. 클라이언트 화면이나 바닐라 클라이언트 접속 검증은 포함하지 않는다.

2026-11-11 최신 버전 반영 검증: minigame-lib 2.1.0+26.3, GCB-server 1.2.1+26.3, Fabric Loader 0.20.1, Fabric API 0.164.0+26.3, Polymer 0.18.4+26.3으로 `./gradlew --refresh-dependencies build`(JUnit, GameTest 필수 2개 포함)가 성공했다. 클라이언트 접속·렌더링은 검증하지 않았다.

2026-09-29 포팅 검증: `test runGameTest build` 성공(JUnit 1개, 필수 GameTest 2개). 배포 JAR과 외부 필수 모드만 설치한 별도 Minecraft 26.3 서버에서도 시작과 `polymer generate-pack` 성공을 확인했다. JAR의 Java 바이트코드 버전은 69(Java 25)이며, 중첩 JAR까지 49개 아카이브에서 기존 `net/minecraft/class_*` 참조는 발견되지 않았다. 클라이언트 접속·렌더링과 각 라이브러리의 모든 기능은 검증하지 않았다.

## 마법 프로토타입

[sigil](https://repo.biryeong.kim/releases/org/zuttomae/sigil/) 0.4.0+26.3으로 만든 시전형 주문 24종이 6개 분파(화염·얼음·땅·번개·공허·빛)에 T1~T4로 하나씩 들어 있다. 시전하면 눈앞(땅 분파는 앞쪽 지면)에 마법진이 안쪽부터 차례로 그려지고, 완성되는 틱에 주문이 나간다. 단계가 높을수록 마법진이 크고 halo가 붙는다. 시전 바와 스킬 바(쿨타임)는 minigame-lib DisplayHud로 화면에 그린다.

플레이어는 분파마다 적성(0~100, 기본 50)이 있고, 한 분파에 장착한 스킬의 비용 합(T1 10, T2 20, T3 35, T4 50)이 적성을 넘지 않는 한 그 분파 스킬을 여러 개 낄 수 있다. 키는 4개다.

- 분파·적성·마법서(전체 화면 UI 포함)·상태 효과·스킬표, 실제 클라이언트 캡처, 검증하지 못한 항목: [docs/magic-schools.md](docs/magic-schools.md)
- 공통 구조, 시전 수명주기, 마법진, HUD, 입력: [docs/magic-prototype.md](docs/magic-prototype.md)
- 경기 배경음악: [docs/audio.md](docs/audio.md). 주문 소리는 바닐라 소리를 쓴다
- 외부 자산 출처: [docs/third-party-assets.md](docs/third-party-assets.md)

```sh
./gradlew runServer --console=plain
```

접속 후 누구나 `/마법책` 또는 `/magic book`(마법서: 적성 확인과 스킬 배치, 리소스팩이 있으면 전체 화면), `/magic book classic`(상자 화면 마법서), `/로드아웃` 또는 `/magic loadout`(배치 확인·변경, 예: `/로드아웃 q scintilla`)을 쓸 수 있다. PvP는 `/대기실`, `/참가`, `/나가기`, `/귀환`, `/대전`으로 짧게 쓴다([docs/pvp.md](docs/pvp.md#짧은-명령)). 관리자는 `/magic staff`(지팡이 지급), `/magic aptitude <player> <분파|all> <0..100>`(적성 변경), `/magic dummies [수]`(앞쪽에 허수아비), `/magic clear`(정리)를 쓴다. 지팡이를 주 손에 들면 좌클릭·우클릭·Q·F가 스킬 키 4개가 되고, 웅크린 채 스킬 키를 누르면 시전을 취소한다. GCB-mod 클라이언트는 좌클릭·우클릭·Q를 GCB 키 신호로, 나머지 클라이언트와 F는 바닐라 패킷으로 받는다. 마법진과 주문 형태는 Polymer 리소스팩의 글꼴 스프라이트라서 팩을 받지 않은 클라이언트에는 파티클과 소리만 보인다.

마법진·효과 텍스처는 `tools/vfx/gen_sprites.py`가 만든 결과물을 커밋해 둔 것이다. 모양을 바꾸려면 스크립트를 고쳐 다시 실행한다(Pillow, NumPy 필요. 실행법은 파일 머리말).

## 마법 대전 (PvP 프로토타입)

레드와 블루 두 팀이 위 주문으로 싸우는 팀 데스매치다. 언제든 들어가고 나올 수 있다. 경기마다 맵 템플릿(`부서진 학원 안뜰`, 엄폐물이 있는 대칭 맵)으로 임시 레벨을 열고, 모두 나가면 그 레벨을 지운다. 들어갈 때 인벤토리·위치·게임 모드를 맡아 두었다가 나갈 때 돌려준다. 자기 기지 안에서는 마법서 배치를 바로 바꿀 수 있고, 기지 밖에서 바꾸면 새 주문에 5초 조율이 걸리며, 맞은 뒤 3초 동안은 바꿀 수 없다.

PvP 대기실 "별빛 테라스"에는 `/pvp join` 또는 `/대기실`로 들어간다. 접속 시 자동 이동은 이제 마법학교(아래 입학 시험)가 맡고, PvP 대기실로 보내던 예전 동작은 `-Dmagicalschool.pvpAutoLobby=true`로 켠다. 대기실에서는 모두 무적이고, 주문을 자유롭게 쓰고 마법서 배치도 바로 바꿀 수 있다. 동쪽 훈련장 허수아비 7개는 맞은 피해(마지막·최대·합계·DPS)와 걸린 상태를 머리 위에 보여 준다. 북쪽 포털로 걸어 들어가면 경기에 참가하고, 경기에서 `/pvp leave`를 입력하면 대기실로 돌아온다.

경기 중에는 배경음악이 반복해서 나온다(minigame-lib 음악 재생, 경기에서 나가면 멈춤).

규칙, 맵 설계, 실기 캡처, 검증하지 못한 항목: [docs/pvp.md](docs/pvp.md)

PvP 대기실: [docs/pvp-lobby.md](docs/pvp-lobby.md)

## 입학 시험 (협동 로그라이크 프로토타입)

서버에 접속하면 곧바로 마법학교 "아스트랄 마법학교"로 간다(`-Dmagicalschool.autoLobby=false`로 끈다). 학교에서는 모두 무적이고 주문을 연습할 수 있다. 관리자가 `/시험 시작`으로 시험을 열면 모두가 개회식 시네마틱을 보고 학생회장 앞에 모인다. 그 뒤 자유롭게 돌아다니다가 시험의 문에 들어가면 준비 완료가 되고, 모두 준비하면 10초 뒤(또는 관리자의 `/시험 출발`, `/시험 출발 전원`으로 바로) 출발한다. 출발하면 참가자 전원이 함께 세 층을 돈다. 입장 인원은 서버의 `max-players` 설정을 따르고, 전투 난이도는 방이나 보스전에 들어갈 때의 인원에 맞춘다. 층마다 방 8개를 지나면 보스가 등장하고 문에는 바로 다음 방의 정보만 뜬다. 목표 시간은 30분이다. 방을 지날 때마다 각인·주문·적성 카드를 골라 그 판만의 빌드를 만들고, 다른 사람이 건 상태 이상에 내 원소를 얹으면 원소 반응이 터진다. 모두가 함께 쓰는 결계가 0이 되면 불합격이다. 학생회장 앤드리스트와의 대화, 브리핑, 보스 등장은 minigame-lib 시네마틱 대화로 나온다. 짧은 명령은 `/학교`, `/시험 참가`, `/시험 취소`, `/시험 나가기`, `/시험 고르기 <번호>`, `/시험 전공 <전공> [부전공]`이다.

구현 범위, 명령, 확인한 것과 못 한 것: [docs/pve-prototype.md](docs/pve-prototype.md). 기획서: [docs/design/pve-roguelike.md](docs/design/pve-roguelike.md)

## 라이브러리

2026-09-24의 `steve-td` / `s3-release` 구성(기준 커밋 `d35a4b3502e086a4d62b9df14da5ff511f23233a`)에서 출발해 26.3 호환 버전으로 갱신했다. 기존 JAR 포함 방식은 유지하며, BIL에 필요한 Permissions API를 추가로 포함한다.

`repo.biryeong.kim/releases`에서 `kim.biryeong:minigame-lib:2.4.1+26.3`, `kim.biryeong:GCB-server:1.3.0+26.3`(`gradle.properties`의 `gcb_server_version`), `net.mcbrincie.apel:apel:0.1.5+26.3`, `org.zuttomae:sigil:0.4.0+26.3`을 사용한다. sigil은 JAR에 포함되며 Fabric API 0.166.2+26.3 이상을 요구하므로 배포 서버의 Fabric API도 그 이상이어야 한다. GCB-server는 Packet Tweaker를 더 이상 포함하지 않는다.

BIL `2.2.0+26.3-rc-3`은 공식 GitHub Releases에서 가져온다. RC 표기 빌드를 명시적으로 사용하며, 정식 Minecraft 26.3에서 검증한다. 이 JAR에 빠진 `me.lucko:fabric-permissions-api:0.7.0`은 별도로 포함한다. 일부 라이브러리는 26.1·26.2 표기 버전을 사용한다. 이전 조사 근거는 [의존성 조사](docs/26.3-dependency-audit.md)에 기록했다.

- Polymer: core, virtual-entity, resource-pack, resource-pack-extras, autohost, blocks
- 화면·텍스트: SGUI, DialogUtils, Sidebar API, Server Translations, Adventure, MiniMessage, Placeholder API
- 월드·이벤트·모델: Fantasy, Map Templates, Stimuli, Avatar Renderer, Map Canvas API, Blockbench Import Library, Minigame Lib, GCB-server, APEL
- 기타: Player Data API, FactoryTools, Resourceful Lib, YACL, Hypersistence TSID, SQLite JDBC
- 개발·검증: Carpet, JUnit 5

전체 좌표와 버전은 `build.gradle`, `gradle.properties`에서 확인한다. `include(...)`로 선언한 의존성은 JAR 안에 넣으며, `implementation`만 선언한 모드는 배포 서버에도 설치해야 한다. 외부 설치 대상은 Fabric API, Polymer 6개 모듈과 공통 의존성, FactoryTools, Resourceful Lib, YACL, Apel이다. Gradle 개발 실행에서는 의존성을 자동으로 가져온다. Carpet은 개발 실행 전용이며 배포 JAR에는 넣지 않는다.

Friends & Foes, Flowery Mooblooms와 두 Polymer 패치는 제외했다. 원본의 게임 코드·유료 에셋·DB·인증 정보·`run/mods` JAR도 복사하지 않았다.

## 새 프로젝트로 바꾸기

1. GitHub의 **Use this template**으로 저장소를 만든다.
2. `gradle.properties`의 `archives_base_name`, `maven_group`, `mod_version`과 `settings.gradle`의 프로젝트 이름을 바꾼다. `archives_base_name`은 모드 ID로도 사용하므로 소문자·숫자·밑줄·하이픈을 사용한다.
3. `MinigameTemplate.java`의 클래스·패키지·`MOD_ID`를 바꾸고 `src/main/resources/fabric.mod.json`의 이름·설명·진입점·저장소 주소를 맞춘다.
4. 테스트 패키지와 `src/gametest/resources/fabric.mod.json`의 ID·의존 모드 ID·진입점도 변경한다. 테스트 모드 ID는 새 모드 ID 뒤에 `-gametest`를 붙인다.
5. 위 검증 명령을 실행한다. 이후 게임 코드를 추가한다.

원본의 `All-Rights-Reserved` 정책을 유지했다. 공개 재사용을 허용하려면 `LICENSE`와 `fabric.mod.json`의 라이선스를 함께 변경한다. 외부 라이브러리는 각각의 라이선스를 따른다.

## Git과 배포

Gradle Wrapper는 추적하고 빌드 산출물·개발 월드·로그·환경 변수 파일·키 저장소는 제외한다. Maven 출판 설정은 준비되어 있지만 출판 대상과 자격 증명은 넣지 않았다. `build`나 `jar`는 운영 서버에 배포하지 않는다.

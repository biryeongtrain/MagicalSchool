# 소리와 배경음악

주문 소리(영창·발동·적중·폭발·상태 효과)는 바닐라 소리를 여러 개 겹쳐 쓴다. 마법 대전 경기 중에는 사용자가 준 곡 "Magical Girl"이 반복해서 흐른다.

## 주문 소리

2026-11-26에 합성음과 CC0 녹음으로 만든 전용 효과음 78개를 넣었다가, 들어 보니 별로여서 같은 날 되돌렸다. 지금은 그 전과 같은 바닐라 소리를 쓴다(`Targeting.sound`). 영창 소리는 분파마다 하나(`Spells.chargeSound`)이고, 짧은 시전일수록 높은 음으로 낸다. 취소되면 불 꺼지는 소리가 난다. 생성기(`tools/sfx/`), 녹음 원본, 자막도 함께 지웠다. 되돌린 뒤 실기에서 이그니스·글라시에스·풀구르를 시전해 클라이언트에 바닐라 소리 요청(blaze.shoot, glass.break, lightning_bolt.impact 등)만 들어오고 `magicalschool:` 소리는 없음을 확인했다.

## 경기 배경음악

![경기에 참가한 플레이어](images/login-lobby.png)

| 항목 | 상태 | 근거 |
|---|---|---|
| BGM이 `stream: true`이고 길이 176.55초, 서버가 jar 안의 파일에서 같은 길이를 읽음 | 확인 | `MusicAssetsTest`, `PvpGameTest.matchMusicLengthIsReadFromTheBundledTrack` |
| 경기 참가 시 MUSIC 분류로 재생 시작, 176.6초 뒤 다시 재생, 대기실로 나가면 바로 멈춤 | 확인(재생 요청까지) | Copper Golem vision client의 `GET /sounds`(2026-11-26). 한 번 반복까지만 봤다 |
| 귀로 들은 음량 균형 | **미검증** | 스피커로 듣지 않았다 |

- `pvp/PvpMusic`이 minigame-lib 2.4.1의 `MusicService.playSound`로 재생한다. 경기에 들어온 플레이어마다 따로 재생하므로, 누가 중간에 들어와도 다른 사람의 곡이 처음으로 돌아가지 않는다.
- 라이브러리는 곡을 정확한 길이만큼 한 번 재생하고 완료를 알린다. 완료되면 아직 경기에 있는 플레이어에게 다시 재생해 반복한다. 팩을 아직 받지 못한 플레이어는 라이브러리가 건너뛰므로, 다음 반복부터 들린다.
- 재생 직전에 MUSIC 분류의 소리를 한 번 멈춰 바닐라 배경음악과 겹치지 않게 한다.
- 경기에서 나가거나(대기실로 돌아가기 포함) 접속을 끊거나 경기가 닫히면 멈춘다. 쓰러져 있는 동안에는 계속 나온다. 대기실에는 배경음악이 없다.
- 음량은 0.7이고, 클라이언트의 "음악" 음량 설정을 따른다.
- 곡 파일은 사용자가 준 파일을 바꾸지 않고 넣었다(`assets/magicalschool/sounds/bgm/magical_girl.ogg`, SHA-256 `3aaed338…9aef2a3c`). 라이선스는 **[확인 필요]**: 공개 배포 전에 확인해야 한다([third-party-assets.md](third-party-assets.md)).

## 입학 시험 배경음악

| 구간 | 곡 |
|---|---|
| 시험장 브리핑 | Snap |
| 1층 | Magical Girl |
| 2층 | Dragon Flame |
| 3층 | Checkmate |

시험도 minigame-lib의 `MusicService.playSound`를 사용한다. 클라이언트가 리소스팩을 적용하면 현재 구간 곡을 재생한다. 같은 층에서 방이 바뀌어도 곡은 이어지며, 곡이 끝나면 현재 구간 곡을 다시 요청한다. Snap은 브리핑 컷신에서도 흐른다. 보스 등장 컷신이 끝나면 해당 층의 곡이 다시 시작한다. 결과 발표와 퇴장 시에는 바로 멈춘다.

## 고친 것

- 상태 효과 갱신(`Statuses.tick`)이 `ConcurrentModificationException`으로 서버를 멈췄다. 동상이나 산산조각 피해로 대상이 죽거나 쓰러지면, 사망 처리와 `Statuses.clear`가 같은 루프 도중에 `ENTRIES`에서 항목을 지웠기 때문이다. 반복자 대신 `ENTRIES.remove(entity)`를 쓰는 것만으로는 고쳐지지 않는다: 다음 `next()`에서 같은 예외가 난다. 지금은 항목 목록의 복사본을 돌면서, 피해 뒤에 항목이 그대로인지 다시 확인하고, `ENTRIES.remove(entity, entry)`로 지운다. 회귀 테스트 `MagicGameTest.frostbiteThatKillsDoesNotBreakTheStatusLoop`는 예전 코드에서 이 예외를 재현하고, 고친 코드에서 통과한다.

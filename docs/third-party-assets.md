# 외부 자산과 참고 자료

## 직접 쓰는 자산

| 자산 | 라이선스 | 원본 위치 | 사용처 |
|---|---|---|---|
| Kenney Particle Pack 1.1 (`magic_01`, `magic_02`, `magic_03`, `twirl_02`, `scorch_01`) | CC0 1.0 | `tools/vfx/third_party/kenney-particle-pack/` | `gen_sprites.py`가 읽어 흰색 점묘 스프라이트로 변환한다. |
| Pretendard (Bold, SemiBold, Medium) | SIL OFL 1.1 | 사용자 로컬 설치본(`~/Library/Fonts`), 라이선스와 해시는 `tools/vfx/third_party/pretendard/` | `ui_font.py`가 래스터화해 마법서 UI 비트맵 글꼴을 만든다. 라이선스는 리소스팩에 `assets/magicalschool/texts/pretendard-OFL.txt`로 동봉한다. 파생 글꼴 이름은 예약 이름 'Pretendard'를 피해 `magicalschool:ui_*`로 붙였다. |
| "Magical Girl", "Dragon Flame", "Checkmate" (Kirara Magic) | **[확인 필요]** 사용자가 제공한 파일. 라이선스와 재배포 조건을 아직 확인하지 못했다. | `kirara-magic_magical_girl.ogg`, `kirara-magic_dragon_flame.ogg`, `kirara-magic_checkmate.ogg` | 입학 시험 1~3층 BGM. "Magical Girl"은 대전에도 사용. |
| "Snap" | **[확인 필요]** 사용자가 제공한 파일. 라이선스와 재배포 조건을 아직 확인하지 못했다. | `cute-girls-doing-cute-things_-Snap_-_OH7xZlxE5Wo_.ogg` | 시험장 브리핑 BGM. |
| 학생회장 NPC 스킨 andlist(`andlist.png`, 서명된 프로필 `andlist_profile.json`) | **[확인 필요]** minigame-lib 저장소의 GameTest 리소스에서 복사했다. 스킨 저작자·사용 허락을 확인하지 못했다. | `src/main/resources/magicalschool/skins/` | 학교 NPC, 대화 초상화, 3층 앤드리스트 모델. SHA-256 png `96c3a1d1…3af8`, json `64e26603…684f` |
| BetterModel 3.5.1 플레이어 리그 `steve.bbmodel` | MIT. 원문은 `META-INF/licenses/bettermodel-player-rig.txt`에 동봉했다. | [BetterModel 3.5.1](https://github.com/toxicity188/BetterModel/releases/tag/3.5.1) | `tools/models/andlist.py`에서 앤드리스트의 팔 피벗과 모션을 편집한다. |

- 받은 곳, 확인일, 파일별 SHA-256은 `tools/vfx/third_party/kenney-particle-pack/PROVENANCE.md`에 있다.
- `ThirdPartyAssetsTest`가 파일 해시를 PROVENANCE와 대조한다. 생성기도 같은 검사를 하고, 다르면 멈춘다.
- 변환 결과와 용도:
  - `magic_02` → `halo_nodes8`: T3·T4 마법진의 바깥 halo
  - `magic_01` → `halo_nodes5`: T4의 두 번째 halo(반대 방향 회전)
  - `magic_03` → `halo_star`: T4 안쪽 halo
  - `twirl_02` → `swirl`: 공허 장판의 소용돌이
  - `scorch_01` → `scorch`: 땅 분파 지면 흔적
- CC0이라 출처 표기 의무는 없지만, 출처를 남기기 위해 이 문서와 PROVENANCE를 둔다.
- 배경음악 파일 네 개는 `assets/magicalschool/sounds/bgm/`에 원본 OGG 그대로 동봉한다. 공개 배포 전 라이선스 확인이 필요하다.

## 참고만 한 자료

ArtStation·Sketchfab의 마법진 작품은 구성(바깥 고리·룬 띠·안쪽 기하 도형·중심 문장의 겹침, 단계별 halo 추가)만 참고했다. 그림과 텍스처는 가져오지 않았고, 모든 마법진·문장은 `tools/vfx/gen_sprites.py`가 새로 그린다. Sketchfab CC-BY 모델은 이번 작업에서 쓰지 않았다.

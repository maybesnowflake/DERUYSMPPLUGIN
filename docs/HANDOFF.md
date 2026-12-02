# DeruyPlugin 인수인계 (최종 갱신 2026-12-02, Claude)

다른 Claude 세션과 Codex가 이어서 작업할 때 먼저 읽는 문서다. 작업 규칙은 [CLAUDE.md](../CLAUDE.md)(Claude), [AGENTS.md](../AGENTS.md)(Codex).

## 현재 상태

- `main` = **v1.9.0** (PR #12). 테스트 135개 통과.
- 서버 녹화(Flashback 형식) 기능은 1.6.0 → 1.8.0에서 만들었다. 다른 기능(LifeSteal, KOTH, 현상금, 빙고, 역할/PvP, 운송 열차, 랜덤 이벤트 등)은 1.5.1까지 완료.

| 버전 | PR | 내용 |
|---|---|---|
| 1.6.0 | #7 | 서버 녹화 하이라이트: 플레이어끼리 때리면 1분 전부터, 이벤트(KOTH·드래곤 등) 동시 녹화 |
| 1.7.0 | #8 | 전투 태그 트리거, `/camera` CCTV 카메라, 킬캠, 추적 카메라, 편집 묶음(EDL) |
| 1.7.1 | #9 | 소리·파편·폭발을 근처 녹화 플레이어에게서 나눠 받기(카메라·본인 소리) |
| 1.8.0 | #10 | 카메라 자리에 보이지 않는 관전자(CameraEar)를 둬 사람 없어도 소리 받기 |
| 1.9.0 | #12 | `/deruy stats` 시즌 기록(`timeline/SeasonStats`, stats/*.md·csv), `/deruy menu` 관리 메뉴(`misc/AdminMenu`, 기존 명령을 performCommand 로 실행, 좌·우 클릭만) |

## 서버 녹화 구조 (`src/main/java/com/deruy/plugin/replay/`)

- `format/` — Flashback zip 쓰기(`ReplayArchive`), 검사(`ReplayVerifier`), 편집 묶음(`EditBundle`). Flashback 소스는 형식 확인용으로만 읽었고 코드는 복사하지 않음(All rights reserved).
- `buffer/` — 30초 구간(`Segment`), 플레이어별 버퍼(`PlayerBuffer`: 선행 녹화·하이라이트 창·킬캠 클립), 청크 내용 주소 저장(`ChunkStore`).
- `nms/` — Paper 내부 클래스 사용(mojmap, `tools/install-paper-dev.sh` 로 설치).
  - `PacketTap`: 플레이어 네티 파이프라인에서 패킷 복사
  - `PlayerRecorder`: 플레이어 시점 녹화(스냅샷 + 패킷)
  - `CameraRecorder`: 가상 시점. 매 틱 엔티티·블록 차이 계산, 5초마다 청크 재비교
  - `SoundShare`: 소리 계열 패킷 공유(해시 중복 제거)
  - `CameraEar`: 접속 없는 관전자 모드 가짜 플레이어. 탭 목록·접속 메시지·서버 목록에서 숨김, 몹 스폰·잠자기 제외, 사라질 때 playerdata 삭제
- `ReplayService` — 트리거, 카메라 수명, 내보내기, `/deruy replay status|list|save|verify`.
- `misc/Online` — **플러그인 코드는 `Bukkit.getOnlinePlayers()` 대신 `Online.players()`** (카메라 관전자 제외). 새 접속/퇴장 리스너에는 `Online.isFake(p)` 가드.
- `misc/ChunkHolds` — 운송 열차와 카메라가 같이 쓰는 청크 티켓 사용 수 관리.
- 설정: `config.yml` 의 `replay:` (pvp, killcam, follow, events, camera-ear). 카메라 관전자는 월드 규칙 `spectatorsGenerateChunks` 를 false 로 바꿈(`keep` 이면 안 건드림).

## 검증 방법 (지난 세션 기준)

- `mvn -B clean package` (처음이면 `tools/install-paper-dev.sh` 먼저).
- 로컬 Paper 1.21.11 + mineflayer 봇 + RCON 으로 싸움·TNT·종소리를 만든 뒤 `/deruy replay verify <파일>`(서버 코덱으로 모든 패킷 디코드). RCON 으로 실행하면 결과가 안 보이므로 OP 봇 채팅으로 실행.
- 6명 전투 시 MSPT 평균 약 6ms.
- **Flashback 클라이언트로 직접 재생한 적은 아직 없다.** (샘플 `sample_pvp_BotA.zip`)

## 알려진 한계

- 카메라 관전자는 `/list` 인원과 다른 플러그인(Essentials 등)에는 플레이어로 보일 수 있음.
- 같은 효과가 3틱 안에 완전히 같은 바이트로 반복되면 하나로 합쳐질 수 있음(중복 소리 방지를 택함, PR #9 댓글 참고).
- 추적 카메라는 실서버에서 시험하지 않음.
- Paper 버전이 1.21.11이 아니면 녹화만 꺼지고(로그 경고) 나머지 기능은 동작.

## 남은 일

**Fsixel이 할 일**
- Flashback으로 녹화 파일 재생 확인(화면·소리).
- 서버에 1.9.0 적용: `plugins/` 의 기존 JAR 교체 후 재시작(`/reload` 금지). config.yml 수정 불필요.
- GitHub 릴리스 v1.6.0~v1.9.0: 클라우드 세션에서는 릴리스 생성이 막혀 있음(API 거부). 저장소가 공개라 비공개 릴리스는 불가 → **초안(Save draft)** 으로 올리기로 안내함. JAR·노트는 Fsixel에게 전달함.

**고르면 만들 후보 (아직 만들지 않음, Fsixel 선택 대기)**
1. 같은 싸움 묶어 내보내기: 참가자 전원 시점 + 근처 카메라를 한 폴더로, 시간 맞춤 정보 포함
2. 트리거 추가: 하트 뺏김, 같은 팀 공격(배신), 보스 처치, 희귀 아이템 획득
3. `/replay always <플레이어>`: 접속 내내 녹화(디스크 상한 필요)
4. voicechat 음성 녹음: SimpleVoiceChat API 로 마이크 음성+위치를 받아 오디오 파일로. 가짜 플레이어로는 못 들음(음성은 별도 클라이언트 접속). **서버 사람들에게 녹음 고지 필요**
- 제외하기로 한 것: 수동 하이라이트 키, 디스코드 알림, 녹화 표시.

## 다른 프로젝트 남은 일 (Fsixel_youtube 저장소 기준, 2026-11-26 확인)

- ARG 1화「수상한 거래」: 영혼도시 문 여는 방법 미정, 인게임 통과 시험·촬영, `gol.png`·바벨 페이지·R 오디오, DisHost 새 계정 전 구간 시험 — `project/arg/STATUS.md`, `HANDOFF_NEXT.md`
- 마크 인증 사기 쇼츠 v2 3편: 출력 완료, 청취·업로드 초안 남음 / 본편: 대본 최종 승인 대기, 내레이션 13개 미확보 — `project/minecraft_exploit/PROGRESS.md`
- Project Horizon: 음성 받으면 FPS 대사·끝인사 교체, Subnautica 39곡은 구매 계정 필요 — `project/project_horizon/PROGRESS.md`
- 네더포탈 10초: `copy_to_mineimator.ps1` PC에서 실행 — `project/nether_portal10s/PROGRESS.md`
- LifeSteal 할 일 13개가 1.5.1에 다 들어갔는지 코드 대조 필요.

## 작업 방식 (Fsixel 선호)

- 짧게 답하고 다음 할 일은 바로 진행. 꼭 필요하거나 애매한 것만 질문.
- Claude가 못 하는 PC 작업은 Codex에게(PC 연결 세션의 `codex` MCP).
- Codex 리뷰: PR에 `@codex review` 댓글 → `codex-review-state:v1` 댓글로 상태 확인. GitHub Codex는 리뷰만 되고 일반 질문 답변은 안 됨(클라우드 환경 없음).
- 클라우드 세션 GitHub API: `curl https://api.github.com/...` 는 프록시가 인증(토큰 헤더 없이). 릴리스 생성은 막혀 있음.

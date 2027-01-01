# 변형 모드용 확장 지점

[English](extension-points.md) | **한국어**

변형 모드는 SC:R 모드의 소스로 빌드하고 자체 모드 id와 jar를 가진 모드입니다. [SC:R Enhanced](https://github.com/fogofwarlabs/sc4j-scr-enhanced)가 변형 모드입니다. 확장 지점은 변형 모드가 구현하는 SC:R 모드의 인터페이스입니다. SC:R 모드의 소스를 바꾸지 않고 동작을 더하거나 바꿉니다.

- [변형 모드의 빌드](#변형-모드의-빌드)
- [등록](#등록)
- [확장 지점 목록](#확장-지점-목록)
- [호출 순서](#호출-순서)
- [게임 플러그인](#게임-플러그인)
- [로컬 클라이언트](#로컬-클라이언트)
- [플레이어 대기](#플레이어-대기)
- [시뮬레이션 플러그인](#시뮬레이션-플러그인)
- [stat modifier](#stat-modifier)
- [플러그인의 상태](#플러그인의-상태)
- [식별](#식별)
- [제한](#제한)

각 메서드의 설명은 인터페이스의 Javadoc에 있습니다.

## 변형 모드의 빌드

Gradle 플러그인 `org.fogofwarlabs.sc4j.scr.patch`(`build-logic/`)가 변형 모드를 빌드합니다. 변형 모드의 저장소는 `scr` 폴더에 SC:R 모드를 둡니다. 예를 들어 커밋을 고정한 git 서브모듈로 둡니다.

| 변형 모드의 경로 | 내용 |
|---|---|
| `scr/` | SC:R 모드 |
| `src/mod/` | 변형 모드의 클래스와 리소스 |
| `overlay/<module>/src/main/...` | SC:R 모드의 파일을 대체하거나 추가하는 파일. 예: 매니페스트 `sc4j-mod.json` |
| `overlay.lock`, `overlay-base/` | 각 오버레이 파일이 대체하는 SC:R 모드 파일의 해시와 사본 |

빌드는 SC:R 모드의 메인 소스를 복사하고, 그 위에 오버레이를 덮은 뒤, `src/mod`와 함께 컴파일합니다. 변형 모드의 클래스는 SC:R 모드의 모든 public 클래스를 쓸 수 있고, 오버레이 파일은 어떤 클래스든 대체할 수 있습니다.

| 방법 | `scr`를 업데이트한 뒤 |
|---|---|
| 확장 지점 | 인터페이스가 같으면 변형 모드가 그대로 컴파일됨 |
| 오버레이 | 대체한 파일이 바뀌었으면, 그 변경을 오버레이 파일에 병합할 때까지 빌드가 멈춤 |

확장 지점은 그 범위 안에서 편한 방법입니다. 나머지는 오버레이로 바꿉니다. 둘을 함께 쓸 수 있습니다.

## 등록

확장은 매개변수 없는 public 생성자를 가진 클래스입니다. `src/mod/resources`의 리소스 `META-INF/services/<인터페이스의 전체 이름>`에 한 줄에 하나씩 클래스 이름을 적습니다.

- 줄의 순서가 확장 순서입니다.
- SC:R 모드는 각 클래스를 한 번 생성합니다. 여러 확장 지점에 적힌 클래스도 인스턴스는 하나입니다.
- SC:R 모드 자체에는 등록된 확장이 없습니다.

## 확장 지점 목록

| 인터페이스 | 패키지 | 확장 대상 |
|---|---|---|
| `ScrDataExtension` | `org.fogofwarlabs.sc4j.scr.data.extension` | 허용하는 최대 시나리오 크기, 맵 파일 확장자 추가 |
| `ScrContentExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | 설치된 데이터와 각 게임의 표: 추가 유닛 종류, 무기, 그래픽, 바꾼 값 |
| `ScrSimulationExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | 게임 정의, 시뮬레이션 플러그인, EUD 메모리, 일시 정지 규칙, 사람 슬롯의 컴퓨터, 저장된 게임의 배치 |
| `ScrGameExtension` | `org.fogofwarlabs.sc4j.scr.game.extension` | 게임 플러그인을 통한 게임의 표시와 로컬 입력 |
| `ScrNetworkExtension` | `org.fogofwarlabs.sc4j.scr.net.extension` | LAN 참가 버전, 플레이어 대기 대화 상자의 카운트다운, 엔진에서 실행하는 Beacon.Link 게임의 규칙 |
| `ScrClientExtension` | `org.fogofwarlabs.sc4j.scr.client.extension` | 표시하는 맵 텍스트와 채팅 텍스트, 대화 상자 컨트롤의 텍스트, 채팅 줄의 커서 키, 슬래시 명령 |

한 확장 지점에 확장이 여러 개일 때:

| 인터페이스 | 확장이 여러 개일 때 |
|---|---|
| `ScrDataExtension` | 가장 큰 시나리오 크기를 적용하고, 맵 파일 확장자는 모두 사용 |
| `ScrContentExtension` | 확장 순서대로 모두 호출하고, 각 확장은 앞 확장이 쓴 값을 읽음 |
| `ScrSimulationExtension` | 모두 정의를 확장하고 메모리 소스와 플러그인을 생성. 일시 정지 규칙과 저장된 게임의 배치는 첫 번째 것을 적용. 사람 슬롯의 컴퓨터는 확장 하나만 허용해도 됨 |
| `ScrGameExtension` | 각자 플러그인을 생성 |
| `ScrNetworkExtension` | 첫 번째 규칙과 첫 번째 카운트다운을 적용. 참가 버전 두 개가 서로 다르면 오류 |
| `ScrClientExtension` | 텍스트 presenter와 키의 텍스트는 첫 번째 것을 적용. 명령은 모두 등록. 커서 키는 확장 하나만 허용해도 됨 |

## 호출 순서

실행 시작:

1. `ScrClientExtension.createTextPresenter`
2. `ScrContentExtension.extendInstalledData`: 설치된 데이터를 읽은 뒤
3. `ScrSimulationExtension.extendDefinition`: SC:R 시뮬레이션과 콘텐츠를 등록한 뒤
4. `onRunOpened`
5. `onClientStarted`: 실행에 클라이언트가 있을 때
6. `ScrClientExtension.registerCommands`

`onRunOpened`, `onClientStarted`, `onRunClosed`, `getLaunchOptions`는 `ScrRunListener`의 메서드이고, `ScrGameExtension`과 `ScrSimulationExtension`이 이 인터페이스를 확장합니다. 게임 확장을 먼저, 시뮬레이션 확장을 다음에 호출합니다. `onRunClosed`는 역순으로 호출합니다. `getLaunchOptions`는 실행이 열리기 전에도, 여러 번 호출될 수 있습니다.

게임 생성:

1. `ScrSimulationExtension.createMemorySource`
2. `ScrSimulationExtension.createPlugin`
3. `ScrGameExtension.createPlugin`
4. `ScrContentExtension.extendGameData`: Use Map Settings 맵의 설정을 적용하기 전

게임이 닫힐 때 SC:R 모드는 게임 플러그인을 닫고 나서 시뮬레이션 플러그인을 닫습니다. 각각 확장 순서의 역순입니다. 새 게임, 리플레이, 불러온 저장 게임은 각각 새 플러그인을 가집니다.

## 게임 플러그인

`ScrGameExtension.createPlugin`은 `ScrGamePlugin` 또는 `null`을 반환합니다. 게임 플러그인은 로컬 컴퓨터가 표시하는 것을 바꾸고 로컬 입력을 받습니다. 시뮬레이션 상태는 바꾸지 않습니다.

`ScrGamePlugin`에는 모든 플러그인이 받는 메서드 `onAddressSpaceCreated`, `onFramePlayed`, `close`가 있습니다. 역할마다 이를 확장하는 인터페이스가 있습니다.

| 역할 | 용도 | 같은 역할의 플러그인이 여러 개일 때 |
|---|---|---|
| `ScrInputPlugin` | 키, 마우스 버튼, 채팅 줄, 명령 카드 버튼, 카메라 입력 차단 | 한 플러그인이 입력을 소비할 때까지 순서대로 전달. 카메라 입력 차단과 재개 때 포인터 유지는 플러그인 하나로 충분 |
| `ScrImagePlugin` | 스프라이트 이미지의 그래픽, 프레임, 그리기 함수 | 첫 번째 답 |
| `ScrTerrainPlugin` | 지형 타일의 그림, 탐험한 타일의 밝기 | 첫 번째 답 |
| `ScrConsolePlugin` | 콘솔의 표시 여부, 배치, 그림, 자원 아이콘 | 콘솔을 숨기거나 플레이 화면을 전체 높이로 하는 것은 플러그인 하나로 충분. 나머지는 첫 번째 답 |
| `ScrOverlayPlugin` | 게임 화면 위의 그림, 도형·텍스트·그림 목록 | 그림은 첫 번째 것, 목록은 모든 플러그인의 것 |
| `ScrSoundPlugin` | 게임 사운드의 파일 | 첫 번째 답 |
| `ScrMessagePlugin` | 일시 정지와 재개 메시지의 텍스트 | 첫 번째 답 |
| `ScrWaitDialogPlugin` | 플레이어 대기 대화 상자의 줄과 추가한 컨트롤 | 줄은 첫 번째 것. 누름은 한 플러그인이 소비할 때까지 순서대로 전달 |

역할이 여러 개인 플러그인은 인터페이스 여러 개를 구현하는 객체 하나입니다. 확장은 이 객체를 한 번 반환합니다.

```java
public final class DarkMapExtension implements ScrGameExtension {
    private static final class DarkMapPlugin implements ScrInputPlugin, ScrTerrainPlugin {
        private boolean dark;

        @Override
        public boolean onChatInput(String text) {
            if (!text.equals("dark")) {
                return false;
            }

            this.dark = !this.dark;

            return true;
        }

        @Override
        public int findExploredFogLevel() {
            return this.dark ? 0 : -1;
        }
    }

    @Override
    public ScrGamePlugin createPlugin(Game game) {
        return new DarkMapPlugin();
    }
}
```

채팅 줄 `dark`는 탐험했지만 보이지 않는 타일을 로컬 컴퓨터에서만 검은색으로 바꾸거나 되돌립니다.

`Game.getGamePlugins()`는 게임의 플러그인을 전체와 역할별로 반환합니다.

## 로컬 클라이언트

`Game.getLocalClient()`는 게임의 `ScrLocalClient`를 반환합니다. 로컬 컴퓨터가 표시하는 것, 로컬 입력, 로컬 플레이어를 위한 요청이 들어 있습니다. `ScrClientExtension.registerCommands`는 실행 중인 게임의 로컬 클라이언트를 주는 supplier를 받습니다.

| Getter | 내용 |
|---|---|
| `getLocalView`, `getLocalDisplay`, `getCameraZoom` | 화면 위치, 마우스 위치, 마지막으로 그린 게임 화면, 확대 |
| `getLocalInterface`, `getLocalKeyStates`, `getLocalSelection` | 마우스 버튼, 채팅 모드, 키, 선택 |
| `getMessageLines`, `getStatTextOverrides`, `getButtonStates` | 메시지 영역, 바꾼 `stat_txt` 문자열, 명령 카드 버튼 |
| `getModCommandSubmitter`, `getPauseRequester`, `getSaveRequester` | 모드의 명령, 일시 정지와 재개, 리플레이의 저장 게임 |

이 값은 네트워크 게임의 컴퓨터마다 다르므로 시뮬레이션 플러그인은 이 값으로 결정하지 않습니다. `getModCommandSubmitter`, `getPauseRequester`, `getSaveRequester`, `getCameraZoom`은 `null`을 반환할 수 있습니다. 예를 들어 클라이언트가 없는 게임에서 그렇습니다. 클라이언트와 세션은 플러그인을 생성한 뒤에 이 값을 제공하므로, 플러그인은 쓸 때마다 읽습니다.

## 플레이어 대기

네이티브 세션의 게임에서는 한 플레이어의 턴이 2.5초 동안 오지 않으면 플레이어 대기 대화 상자가 열립니다. 그 플레이어가 아직 게임을 불러오는 중일 때도 같습니다. 대화 상자는 45초를 센 뒤 "Drop Players"를 활성화합니다. `ScrNetworkExtension.findWaitCountdownSeconds`는 다른 카운트다운을 초 단위(`0` 이상)로 반환하거나, 45초를 쓰려면 `null`을 반환합니다. SC:R 모드는 시작한 게임마다 한 번 호출합니다.

- 이전 대화 상자가 닫힌 뒤 2분 안에 다시 열린 대화 상자는 이전 대화 상자의 마지막 값보다 2초 적은 값에서 시작하며, `0`보다 작아지지 않습니다.
- 카운트다운은 로컬 클라이언트에만 적용됩니다. 한 게임의 클라이언트끼리 카운트다운이 달라도 됩니다.
- 모든 플레이어는 자기 클라이언트의 카운트다운이 끝나면 버튼을 누를 수 있습니다. 누르면 응답하지 않는 플레이어가 모든 클라이언트에서 같은 턴에 제외되며, 아직 게임을 불러오는 플레이어도 제외될 수 있습니다. 응답하는 플레이어가 응답하지 않는 플레이어보다 적거나 로컬 네트워크가 오프라인이면 대신 버튼을 누른 플레이어가 게임을 나갑니다.
- 로비와 미션 브리핑은 이 카운트다운을 사용하지 않습니다.
- 엔진에서 실행하는 게임은 규칙의 시간(`ScrNetworkRules.getWaitingTimes`)을 사용합니다.

## 시뮬레이션 플러그인

`ScrSimulationExtension.createPlugin`은 `ScrSimulationPlugin` 또는 `null`을 반환합니다. 시뮬레이션 플러그인은 시뮬레이션에 참여하며, 네트워크 게임의 모든 컴퓨터와 모든 리플레이에서 같은 위치에 실행됩니다.

| 메서드 | 용도 |
|---|---|
| `onFrameStarted` | 매 프레임 트리거 전에 호출 |
| `onEvent` | `UnitCreatedEvent`, `UnitDiedEvent` 같은 일이 일어날 때 호출 |
| `decide` | `OrderDecision`, `TargetAcquisitionDecision`, `WeaponDamageDecision`의 값을 변경 |
| `onModCommand` | 플레이어가 mod command submitter로 보낸 명령을 받음 |
| `allowsSave`, `allowsReplay` | 저장이나 리플레이를 거부. 플러그인 하나만 거부해도 됨 |

event와 decision은 패키지 `org.fogofwarlabs.sc4j.scr.game.extension.simulation`에 있습니다. decision은 확장 순서대로 모든 플러그인을 거칩니다. event 때문에 게임을 바꾸는 플러그인은 다음 `onFrameStarted`에서 바꿉니다. 플러그인은 게임의 난수 생성기에서 수를 뽑지 않습니다.

게임 플러그인은 mod command로만 시뮬레이션을 바꿉니다. `getModCommandSubmitter()`로 명령을 보내면 모든 컴퓨터의 시뮬레이션 플러그인이 같은 프레임에 받습니다.

## stat modifier

엔진의 stat modifier는 유닛의 값을 바꿉니다. `ScrSimulationExtension.extendDefinition`에서 게임의 콘텐츠에 추가합니다.

```java
@Override
public void extendDefinition(GameDefinition.Builder definition) {
    definition.getContent().addModifier(Stat.HIT_POINTS, (query, value) -> query.getPlayer().getIndex() == 7 ? value * 2 : value);
}
```

플레이어 8의 유닛은 최대 체력이 두 배입니다.

| stat | modifier가 받는 값 |
|---|---|
| `Stat.HIT_POINTS` | 최대 체력, 1/256점 단위 |
| `Stat.TOP_SPEED` | 속도 업그레이드, 스팀팩, 인스네어를 적용한 속도, 프레임당 1/256픽셀 단위 |
| `Stat.ACCELERATION` | 같은 효과를 적용한 가속도 |
| `Stat.WEAPON_RANGE` | 원본의 보너스를 더한 최대 사거리, 픽셀 단위 |
| `Stat.WEAPON_DAMAGE` | 업그레이드를 적용한 무기의 공격력, 점 단위 |
| `Stat.ARMOR`, `ScrStats.SHIELD_ARMOR` | 업그레이드를 적용한 방어력, 1/256점 단위 |
| `Stat.SIGHT_RANGE`, `Stat.TARGET_ACQUISITION_RANGE` | 업그레이드를 적용한 범위, 타일 단위 |
| `ScrStats.MAXIMUM_ENERGY` | 업그레이드를 적용한 최대 에너지, 1/256점 단위. 영웅에는 적용하지 않음 |
| `ScrStats.HANGAR_CAPACITY` | 인터셉터나 스캐럽의 수. 격납고가 있는 종류에만 적용 |
| `ScrStats.SPEED_UPGRADE`, `ScrStats.COOLDOWN_UPGRADE` | 원본의 업그레이드가 있으면 `1`, 없으면 `0`. 결과가 `0`보다 크면 유닛이 그 업그레이드를 가짐. 속도 업그레이드가 있거나 항상 업그레이드된 속도로 움직이는 종류에만 적용 |

- `Stat.WEAPON_COOLDOWN` 같은 다른 엔진 stat의 modifier는 효과가 없습니다.
- `StatQuery.findUnit()`은 유닛을 반환합니다. `Stat.WEAPON_DAMAGE`에서는 `null`을 반환합니다.
- 콘텐츠에 없는 종류의 유닛에서는 `StatQuery.findUnitType()`이 `null`을 반환하고, 유닛 stat이면 `findSubject()`도 `null`을 반환합니다. EUD 트리거가 그런 종류를 쓸 수 있습니다.
- 바뀐 속도와 가속도는 게임이 유닛의 이동을 다시 계산할 때 적용됩니다: `MovementSystem.recalculateSpeed(unit)`.
- 확장이 여러 개면 modifier는 확장 순서대로 실행되고, 각각 앞 modifier의 결과를 받습니다. modifier는 한 프레임에 여러 번 실행되며 상태를 바꾸지 않습니다.

modifier가 읽는 유닛별 값은 유닛 풀의 컬럼에 둡니다(`GameDefinition.Builder.addColumn`).

## 플러그인의 상태

게임 스냅샷은 리플레이 탐색과 롤백에 쓰입니다. 플러그인은 엔진의 인터페이스로 스냅샷에 참여합니다.

| 인터페이스 | 게임 플러그인 | 시뮬레이션 플러그인 |
|---|---|---|
| `SnapshotContributor` | 모든 컴퓨터에서 같은 상태 | 프레임 사이에 유지하는 상태 |
| `LocalSnapshotContributor` | 로컬 컴퓨터에 따라 다른 상태 | - |
| `StateHashContributor` | - | 상태 해시에 들어가는 상태 |

- `SnapshotContributor`가 없는 게임 플러그인은 게임을 복원해도 자기 상태를 그대로 유지합니다.
- `SnapshotContributor`가 없는 시뮬레이션 플러그인이 있으면 게임의 스냅샷을 만들 수 없습니다. 상태가 없는 시뮬레이션 플러그인도 이 인터페이스를 구현하고 아무것도 쓰지 않습니다.
- 저장된 게임은 변형 모드의 저장 배치(`createSaveLayout`, `findSaveLayout`)가 있을 때만 플러그인의 상태를 담습니다.

## 식별

`ScrSimulationExtension`이 있는 변형 모드는 SC:R 모드가 실행하지 않는 게임을 실행합니다. SC:R 모드와 다른 LAN 참가 버전(`ScrNetworkExtension.findJoinVersion`)이 필요하며, 없으면 LAN 로비가 열리지 않습니다. 시뮬레이션 확장이 없는 변형 모드는 SC:R 모드의 LAN 참가 버전을 그대로 쓸 수 있습니다.

## 제한

- `ScrContentExtension`은 유닛 종류, 무기, 이미지, 스프라이트, flingy, iscript, 초상화, 명령 아이콘, 와이어프레임을 추가할 수 있습니다. 명령(order), 업그레이드, 기술의 수는 고정입니다.
- 메뉴 화면과 옵션 대화 상자에는 확장 지점이 없습니다. 변형 모드는 오버레이로 바꿉니다.
- 엔진 방(`ScrNetworkRules`)에는 Beacon.Link가 필요합니다. LAN 게임은 네이티브 로비와 세션을 유지합니다.

# Cross-Platform Application Architecture

## Design Position

`a13n-go` uses Kotlin Multiplatform for shared application logic and Compose Multiplatform for the shared UI on Android, iOS, and desktop. The application connects to Harness UI (HUI) through one Kotlin client whether HUI runs on the local device, on the local desktop, or on a remote host.

Platform-specific capabilities remain in the platform application modules. Mobile device control is the only capability family extracted as a reusable cross-platform package because Android, iOS, and HarmonyOS each provide a distinct implementation of the same product capability.

Desktop applications run their local runtime and native system integrations directly. Desktop does not load or depend on the mobile capability package.

## Package Boundaries

The accepted package set is intentionally small:

| Package/module | Owns | Does not own |
| --- | --- | --- |
| `a13n-go-core` | Shared domain models, application state, use cases, pagination, history grouping, message projection, business errors | HTTP, WebSocket, Compose UI, platform APIs |
| `a13n-go-hui` | HUI REST/WebSocket binding, request/response DTOs, authentication headers, endpoint handling, HUI error mapping | Android/iOS/Desktop APIs, UI state presentation |
| `a13n-go-ui` | Compose Multiplatform screens, components, themes, navigation, Markdown and tool rendering | Platform services, local runtime startup, mobile device control |
| `a13n-mobile` | Mobile capability contract and Android/iOS/HarmonyOS implementations | Desktop features, general chat UI, HUI transport |
| `androidApp` | Android host, permissions, local HUI runtime, WebView, Android system integrations, Android mobile wiring | Desktop/iOS/HarmonyOS implementations |
| `iosApp` | iOS host, lifecycle, local or remote runtime integration, iOS system integrations, iOS mobile wiring | Android/Desktop/HarmonyOS implementations |
| `desktopApp` | Windows/macOS desktop host, local HUI runtime, windows, files, browser, tray/menu and system integration | Mobile capability package |
| `harmonyApp` | HarmonyOS host, lifecycle, permissions, HarmonyOS runtime integration and Harmony mobile wiring | Android/iOS/Desktop implementations |

No separate `protocol`, `client-api`, `runtime-api`, or `platform-api` package is created for this architecture. The HUI binding is one package (`a13n-go-hui`); platform host code remains in the platform application module; mobile capability is one package with platform-specific implementations.

## Dependency Direction

```text
a13n-go-core
    ^
a13n-go-hui
    ^
a13n-go-ui

androidApp  -> a13n-go-ui + a13n-go-hui + a13n-mobile
iosApp      -> a13n-go-ui + a13n-go-hui + a13n-mobile
desktopApp  -> a13n-go-ui + a13n-go-hui
harmonyApp  -> a13n-go-hui + a13n-mobile
```

The arrows indicate that the consuming application depends on the package above it. `a13n-go-core` is the shared business authority. `a13n-go-hui` is the HUI transport boundary. `a13n-go-ui` is a consumer of those boundaries, not their owner.

The platform applications may provide callbacks or concrete host objects to `a13n-go-ui` for browser launch, file selection, clipboard, notification, and window behavior. These callbacks do not require a separate platform API package unless a repeated contract becomes independently reusable.

## HUI Client Boundary

`a13n-go-hui` is the Kotlin binding for HUI communication. “Remote” is not part of its contract: local loopback HUI and remote HUI use the same client behavior after endpoint and credentials are resolved.

```text
Android local runtime  ─┐
Desktop local runtime  ─┼─> a13n-go-hui ──> HUI HTTP/WebSocket API
Remote HUI endpoint     ─┘
```

The package owns:

- HUI REST request and response models.
- HUI HTTP requests and authentication headers.
- HUI WebSocket live streams.
- Endpoint and credential handling.
- HUI-specific error classification.
- Attachment request/download protocol.

`a13n-go-core` owns the application-level meaning of conversations, messages, operations, history and errors after the HUI client maps wire responses into the shared model.

## Mobile Capability Boundary

`a13n-mobile` is a capability package, not a general plugin marketplace. It contains one stable conceptual contract and one implementation per mobile platform:

```text
a13n-mobile
├── common capability contract
├── Android implementation
├── iOS implementation
└── HarmonyOS implementation
```

The capability contract must describe supported operations and availability explicitly. It must not assume Android Accessibility or MediaProjection semantics on other platforms.

Examples of capability families include:

- app discovery and launch;
- visible-screen observation;
- validated tap, swipe, type and key actions;
- screenshot capture;
- voice input/output;
- session pause, resume and end;
- platform permission and consent flow.

Each platform implementation owns its native mechanism:

| Platform | Native capability owner |
| --- | --- |
| Android | AccessibilityService, MediaProjection, Shizuku/ADB where available, foreground services, notifications and Android permissions |
| iOS | CoreDevice, XCTest or other approved foreground mechanisms, iOS permissions and lifecycle |
| HarmonyOS | ArkTS/Harmony system actions, Harmony permissions and lifecycle, with only the capabilities supported by the platform |

Unsupported operations are removed from the capability set or returned as an explicit unsupported result. A platform must not claim an operation merely because another platform implements it.

Desktop does not depend on `a13n-mobile`. Desktop controls its own local runtime and system integrations directly in `desktopApp`.

## Platform Composition

### Android

```text
androidApp
├── a13n-go-ui
├── a13n-go-core
├── a13n-go-hui
└── a13n-mobile/android
```

Android owns Activity and lifecycle integration, permissions, local HUI startup, WebView behavior, and the native mobile session bridge.

### iOS

```text
iosApp
├── a13n-go-ui
├── a13n-go-core
├── a13n-go-hui
└── a13n-mobile/ios
```

iOS owns lifecycle, browser/file/notification integration and the native mobile implementation. Remote HUI support is the initial baseline; an iOS local runtime is a separate capability and does not block the shared UI.

### Windows and macOS

```text
desktopApp
├── a13n-go-ui
├── a13n-go-core
└── a13n-go-hui
```

Windows and macOS share the desktop UI and application behavior. Platform-specific host code is limited to window chrome, packaging, system menus, tray behavior, file integration, notifications, startup, updates and other OS integration.

The desktop runtime follows the existing `a13n-desktop` model: start or connect to HUI, expose the native window, and manage the local process lifetime. It does not require a generic plugin support layer.

### HarmonyOS

```text
harmonyApp
├── a13n-go-core
├── a13n-go-hui
└── a13n-mobile/harmony
```

HarmonyOS owns the ArkUI or Compose-compatible host, lifecycle and system integrations. If the selected Compose Multiplatform Harmony target is not sufficiently stable, HarmonyOS may use a native ArkUI shell while continuing to reuse `a13n-go-core`, `a13n-go-hui`, and `a13n-mobile/harmony`. This fallback does not change the contracts of the other platforms.

## Migration Ownership

The current Android sources map as follows:

| Current source | Target owner |
| --- | --- |
| `ChatContent.kt` domain models | `a13n-go-core` |
| `NativeChatState.kt` | `a13n-go-core` |
| `WorkspaceItems.kt` | `a13n-go-core` |
| `ChatApi.kt` DTOs and transport | `a13n-go-hui` |
| `ChatLive.kt` | `a13n-go-hui` |
| `ChatRichText.kt` | `a13n-go-ui` |
| `ChatTranscriptUi.kt` | `a13n-go-ui` |
| `ChatHistoryUi.kt` presentation | `a13n-go-ui`; grouping rules in `a13n-go-core` |
| `ChatStepIcon.kt` | `a13n-go-ui` |
| `LocalRuntime.kt` | `androidApp` |
| `NativeBridge.kt` | `a13n-mobile/android` |
| `mobile/*` | `a13n-mobile/android` |
| `MainActivity.kt` | `androidApp` |
| `RefreshableWebView.kt` | `androidApp` |

The migration moves one complete vertical slice at a time. The first slice should move pure chat rendering and HUI client contracts without moving local runtime, WebView, permissions, or mobile control.

## Non-Goals

This architecture does not require:

- a cross-platform replacement for Android's local Debian runtime;
- a universal mobile-control implementation with identical behavior on every platform;
- a dynamic desktop plugin marketplace;
- separate API packages for every abstraction boundary;
- a HarmonyOS implementation to constrain the common UI before its toolchain is ready.

## Invariants

1. `a13n-go-core` compiles without Android, iOS, HarmonyOS or desktop framework imports.
2. `a13n-go-ui` does not directly access platform APIs or native mobile services.
3. `a13n-go-hui` is the only shared package that binds to the HUI HTTP/WebSocket interface.
4. Desktop applications do not depend on `a13n-mobile`.
5. Mobile capability availability is platform-reported and observable by the UI.
6. Local and remote HUI endpoints use the same `a13n-go-hui` contract.
7. Android runtime startup remains an Android host concern and does not enter `commonMain`.
8. HarmonyOS-specific limitations do not weaken or alter Android, iOS or desktop contracts.
9. New reusable interfaces are added to an existing package first; a new package requires an independent ownership or release boundary.

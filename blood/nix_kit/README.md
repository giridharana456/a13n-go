# nix_kit — Blood helper for Nix AI

A small [Blood](https://github.com/anomalyco/blood) 0.0.28 package (native binary, ~220 KB) used as quick local tooling around Nix AI replies:

- `nix_kit brief "text"` — first two sentences (quick read)
- `nix_kit words "text"` — word count
- `nix_kit plain "text"` — strips simple Markdown markers for clean read-aloud text

Build/test with the Blood compiler:

    blood check .
    blood test .
    blood build . --release -o nix_kit

Blood 0.0.28 targets Linux/macOS/Windows native and WebAssembly; it has no Android target, so the Nix AI APK itself stays Kotlin/Android. The binary attached to the release is built for Linux x86_64 and is not part of the APK.

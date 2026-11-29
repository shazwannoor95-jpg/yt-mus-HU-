# Resume YTM Head Unit in a new Codex workspace

Clone [yt-mus-HU-](https://github.com/shazwannoor95-jpg/yt-mus-HU-) and open its `main` branch. Read [AGENTS.md](../AGENTS.md), the [implementation status](FULL_PORT_IMPLEMENTATION_STATUS.md) and the [parity matrix](FULL_PORT_PARITY_MATRIX.md) before editing.

## Current checkpoint

The published [0.4.54 APK](../downloads/ytm-head-unit-0.4.54-debug.apk) comes from `29c4b43e92b8bd6e3a34fde34b68ccc03346b2b3`. SHA-256 is `2f5523ce73d3b73f224cbc7e79b1fafa5e3abe6079d17031a378959435d6a16b`. The release build passed 133 host tests. The user verified two real videos inside Now Playing and confirmed that **Next** stayed in Video mode on the permitted runtime. The next pending task is the black loading stage and oversized Play image before the first video frame. Keep the old upstream revision for interpreting older audit evidence and use the newer pin for future work.

- Original ytm-rs for new work is `da34821c5f2b3275db1696abfe768a42cf9b4bb7`.
- Historical ytm-rs audit baseline is `99d404b9d78d0edb72361eb8c5c465ae6af57979`.
- Google authentication and lyrics engine locks apply. iDash checkouts are read-only references.

## Restore the external repositories

[The repository manifest](../tools/repositories.tsv) pins the Git repositories discovered in the previous workspace, including upstream, REA, Craft Anything, Rust Anything, Port Skills, Playwright MCP, research projects and skills.

```sh
# Run from the YTM checkout. Use a directory outside that checkout.
./tools/restore-repositories.sh /workspace/ytm-tools
# Or restore just the repos needed for this checkpoint.
./tools/restore-repositories.sh /workspace/ytm-tools ytm-rs-original rea craft-anything
```

The script gets exact commits in detached checkouts. Each checkout has its own origin. Existing checkouts are reused when their origin and commit match. Installed binaries, runtime caches, credentials, connector state and the signing key are not transferred. Read the installed repository's local docs or SKILL.md before use. The other account may need access to the iDash references, a Java and Android toolchain, and whatever optional connector services it uses.

## Verified tool versions from the old workspace

| Tool | Version or install source |
|---|---|
| REA | npm package `rea-agents@6.10.1` and the pinned repo |
| Craft Anything | Upstream release CLI `0.6.1` |
| Rust Anything | npm package `rust-anything@5.0.2` |
| Port Skills | npm package `@port-labs/port-skills@1.0.12` and the pinned skills |
| Playwright MCP | npm package `@playwright/mcp@0.0.86` with a compatible Chromium |
| HyperFrames | npm package `hyperframes@0.9.106` |
| Agent Reach | Local installation from the pinned source, `1.6.1` |
| Blender MCP | Local installation from the pinned source, `mcp-for-blender 2.3.4` |
| Higgsfield | npm package `@higgsfield/cli@1.2.2`; the remote MCP needs its own authentication |

Use local npm prefixes or isolated Python tool environments as appropriate. The manifest restores source checkouts. Read compatible skill folders directly or register them with the new Codex environment. The existing scan-tool URLs and workflow are in AGENTS.md.

## Build and signing

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0 and Gradle 8.11.1. Set the Android SDK path in the new environment and run `gradle :app:testDebugUnitTest :app:assembleDebug`. The build's APK is under `app/build/outputs/apk/debug/`. The package is `my.ytmhu`, min API 27.

The published APK can be installed as an update over builds using the same certificate. For a newly built APK to update an existing installation, supply the original project signing key securely in the new environment. Gradle uses `build/debug.keystore` when present. A freshly generated debug key will produce a different signer. Never commit a keystore or clear the existing app as part of the handoff.

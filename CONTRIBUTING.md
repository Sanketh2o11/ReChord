# Contributing to ReChord

ReChord is an independent Android music player. Contributions are welcome.

## Before you start

- Use `rechord` as the base branch and PR target.
- Open an issue for bugs or feature proposals; keep pull requests focused and explain what changed and how you tested it.
- Do not include credentials, private account data, or security vulnerability details in public issues or pull requests. See [SECURITY.md](SECURITY.md) for reporting guidance.
- Preserve existing copyright, license, and upstream attribution notices. See the [README](README.md) attribution and [LICENSE](LICENSE).

## Build and test

Use JDK 17, Android SDK platforms 36 and 37, the NDK and CMake 3.22.1. Run Gradle from the repository root:

```bash
bash gradlew :app:assembleDevDebug -Pbitchord.bundleWear=false
bash gradlew :app:testDevDebugUnitTest -Pbitchord.bundleWear=false
```

Include relevant test results in your pull request. If you could not run a check, say so; do not imply it passed.

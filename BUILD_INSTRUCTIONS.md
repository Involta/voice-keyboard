# Build instructions

## Requirements

- Ubuntu 26.04 x86_64.
- RAM: 2 GB or more.
- Free disk space: 15 GB or more.

## Build

```bash
git clone https://github.com/Involta/voice-keyboard.git
cd voice-keyboard
./build.sh
```

## Output

- APK: `out/involta-voice-<version>-<build>.apk`
- Build log: `out/build.log`
- If no signing key is set, the APK is signed with a debug key.

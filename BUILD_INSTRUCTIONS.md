# Build instructions

## Requirements

- Ubuntu 26.04 x86_64.
- RAM: 6 GB or more (8 GB recommended).
- Free disk space: 25 GB or more.

## Build

```bash
git clone https://github.com/Involta/voice-keyboard.git
cd voice-keyboard
./build.sh
```

On the first run the script shows the Android SDK licenses: read them and answer `y` to accept.
The first build takes about 1 hour 25 minutes on 4 CPU cores.

## Output

- APK: `out/involta-voice-<version>-<build>.apk`
- Build log: `out/build.log`
- If no signing key is set, the APK is signed with a debug key.

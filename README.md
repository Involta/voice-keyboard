# Involta Voice Keyboard

[Русский](README.ru.md)

**An Android keyboard with offline Russian voice input.** Speech is recognized on the phone itself by the GigaAM v4 RNNT model, and text appears as you speak. Your voice is never sent anywhere and never stored.

- Android 8.0+ (API 26), arm64-v8a
- Languages: Russian (ЙЦУКЕН) and English (QWERTY)

## Features

**Voice input**
- Streaming recognition: words appear while you speak, not after you finish.
- Hotwords: a terms dictionary and your personal words help rare words and names get recognized correctly.
- While recording: ⌫ erases the last word, ↵ breaks the line at the moment it is pressed, double space adds a period, and recording can be paused.
- After "Stop" you can edit the text with the keyboard. "Next" inserts it into the original field.
- Variant drum in edit mode: tap any word to see its word forms and replacements.

**Keyboard**
- Suggestions and autocorrect in Russian and English. The Russian dictionary has about 3.3 million word forms, and autocorrect takes into account where on the key you touched.
- The on-device SAGE neural network complements autocorrect by fixing typos based on the surrounding words in the sentence.
- Undo autocorrect with ⌫ or a left swipe. The keyboard learns from your corrections.
- Gestures: swipe down hides the keyboard, sliding along the space bar moves the cursor.
- Debug mode: swipe left on the keyboard to open a panel above it with your key touches, suggestion candidates and the reason autocorrect did or did not fire.
- Shift and Caps Lock, automatic capital at the start of a sentence, ё and ъ on long press, emoji, themes, landscape mode.

## How it differs from other keyboards

| | Involta Voice Keyboard | Keyboards with cloud recognition | Offline keyboards based on Whisper |
|---|---|---|---|
| Works offline | yes | no or partly | yes |
| Voice stays on the phone | yes | no | yes |
| Text appears as you speak | yes, streaming model | yes | usually no, text comes after a pause |
| Model trained specifically on Russian | yes (GigaAM) | unknown | multilingual model |
| Your own terms and words (hotwords) | yes | no | no |
| Fix a word with a tap (drum) | yes | no | no |
| Open source | yes | no | depends on the project |

## Building

**Build system requirements**
- Ubuntu 26.04 x86_64.
- RAM: 2 GB or more.
- Free disk space: 15 GB or more.

**Run**
```bash
git clone https://github.com/Involta/voice-keyboard.git
cd voice-keyboard
./build.sh
```

**Output**
- APK: `out/involta-voice-<version>-<build>.apk`
- Build log: `out/build.log`
- If no signing key is set, the APK is signed with a debug key.

## Licenses

Our own code is licensed under the [GNU General Public License v3.0](LICENSE). Third-party components have their own licenses (sherpa-onnx, ONNX Runtime, GigaAM, SAGE, the Leipzig and OpenCorpora dictionaries, the Inter and Volki fonts); see `third_party/`.

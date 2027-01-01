# Involta Voice Keyboard

[Русский](README.ru.md)

## ⬇️ [Download the latest APK: version 1.2 (build 339)](https://github.com/Involta/voice-keyboard/releases/download/v1.2/involta-voice-1.2-339.apk)

**An Android keyboard with offline Russian voice input.** Speech is recognized on the phone itself by the GigaAM v4 RNNT model, and text appears as you speak. Your voice is never sent anywhere and never stored.

- Android 8.0+ (API 26), arm64-v8a
- Languages: English and Russian

## Features

**Voice input**
- Streaming recognition: words appear while you speak, not after you finish.
- **My replacements** saves words and phrases on your device. Correct a word in a paused draft and tap **Always replace**, or add a rule in settings. Rules apply to new speech when you pause or tap **Next**. You can undo the replacements for one recording without deleting the rules.
- Hotwords: a terms dictionary and your personal words help rare words and names get recognized correctly.
- While recording: ⌫ erases the last word, ↵ breaks the line at the moment it is pressed, double space adds a period, and recording can be paused.
- After "Stop" you can edit the text with the keyboard. "Next" inserts it into the original field.
- Variant drum in edit mode: drag up or down on any word to see its word forms and replacements.

**Keyboard**
- Suggestions and autocorrect in Russian and English. The Russian dictionary has about 3.3 million word forms, and autocorrect takes into account where on the key you touched.
- The on-device SAGE neural network complements autocorrect by fixing typos based on the surrounding words in the sentence.
- Swipe left to undo, swipe right to redo. The keyboard learns from your corrections.
- [Gestures](#gestures) for moving the cursor, typing symbols and hiding the keyboard.
- Debug mode: hold the 0 key to open a panel above it with your key touches, suggestion candidates and the reason autocorrect did or did not fire.
- Shift and Caps Lock, automatic capital at the start of a sentence, ё and ъ on long press, emoji, themes, landscape mode.

## Gestures

### Keyboard

<table>
<tr>
<td align="center" valign="top" width="50%"><b>Undo</b><br>Swipe left on the keys. The last words, corrections and pasted text go away one step at a time. An autocorrected word first goes back to what you typed.</td>
<td align="center" valign="top" width="50%"><b>Redo</b><br>Swipe right on the keys. Whatever you undid comes back in the same order.</td>
</tr>
<tr>
<td align="center"><img src="docs/media/keyboard-undo.gif" width="260" alt="Undo"></td>
<td align="center"><img src="docs/media/keyboard-redo.gif" width="260" alt="Redo"></td>
</tr>
</table>

<br>


<table>
<tr>
<td align="center" valign="top" width="33%"><b>Move the cursor</b><br>Slide along the number row.</td>
<td align="center" valign="top" width="33%"><b>Type a symbol in one move</b><br>Press ✳, slide to the symbol and release. The letters come back by themselves.</td>
<td align="center" valign="top" width="33%"><b>Extra letters</b><br>Hold a letter, slide to the one you need and release. In Russian, hold <b>е</b> for <b>ё</b> and <b>ь</b> for <b>ъ</b>.</td>
</tr>
<tr>
<td align="center"><img src="docs/media/keyboard-cursor.gif" width="220" alt="Move the cursor"></td>
<td align="center"><img src="docs/media/keyboard-symbol.gif" width="220" alt="Type a symbol in one move"></td>
<td align="center"><img src="docs/media/keyboard-hold.gif" width="220" alt="Extra letters"></td>
</tr>
</table>

<br>


<table>
<tr>
<td align="center" valign="top" width="33%"><b>Hide the keyboard</b><br>Swipe down on the keys.</td>
<td align="center" valign="top" width="33%"><b>Open settings</b><br>Hold the globe key. A short tap switches the language.</td>
<td align="center" valign="top" width="33%"><b>Debug mode</b><br>Hold the 0 key to open the panel, swipe left on the panel to close it.</td>
</tr>
<tr>
<td align="center"><img src="docs/media/keyboard-hide.gif" width="200" alt="Hide the keyboard"></td>
<td align="center"><img src="docs/media/keyboard-settings.gif" width="200" alt="Open settings"></td>
<td align="center"><img src="docs/media/keyboard-debug.gif" width="200" alt="Debug mode"></td>
</tr>
</table>

<br>


### Voice input: while recording

Turn on **Voice input gestures** in the settings. The ⌫ and ↵ buttons are then hidden, and swipes replace them.

<table>
<tr>
<td align="center" valign="top" width="50%"><b>Delete the last word</b><br>Swipe left.</td>
<td align="center" valign="top" width="50%"><b>New line</b><br>Swipe down. The next words go to the new line.</td>
</tr>
<tr>
<td align="center"><img src="docs/media/voice-input-erase-word.gif" width="220" alt="Delete the last word"></td>
<td align="center"><img src="docs/media/voice-input-new-line.gif" width="220" alt="New line"></td>
</tr>
</table>

<br>


### Voice input: editing the text

These always work after you pause the recording. Swipes on the keys undo and redo here too, including dictated text.

<table>
<tr>
<td align="center" valign="top" width="33%"><b>Change a word</b><br>Drag up or down on a word, stop at the right form and release. The list also has Delete and Replace.</td>
<td align="center" valign="top" width="33%"><b>Select words</b><br>Drag sideways from a word. Whole words are selected.</td>
<td align="center" valign="top" width="33%"><b>Move the cursor</b><br>Slide along the number row.</td>
</tr>
<tr>
<td align="center"><img src="docs/media/voice-input-word-forms.gif" width="220" alt="Change a word"></td>
<td align="center"><img src="docs/media/voice-input-select.gif" width="220" alt="Select words"></td>
<td align="center"><img src="docs/media/voice-input-cursor.gif" width="220" alt="Move the cursor"></td>
</tr>
</table>

<br>


## How it differs from other keyboards

| | Involta Voice Keyboard | Keyboards with cloud recognition | Offline keyboards based on Whisper |
|---|---|---|---|
| Works offline | yes | no or partly | yes |
| Voice stays on the phone | yes | no | yes |
| Text appears as you speak | yes, streaming model | yes | usually no, text comes after a pause |
| Model trained specifically on Russian | yes (GigaAM) | unknown | multilingual model |
| Your own terms and words (hotwords) | yes | no | no |
| Fix a word with a gesture (drum) | yes | no | no |
| Open source | yes | no | depends on the project |

## Licenses

Our own code is licensed under the [GNU General Public License v3.0](LICENSE). Third-party components have their own licenses (sherpa-onnx, ONNX Runtime, GigaAM, SAGE, the Leipzig and OpenCorpora dictionaries, the Inter and Volki fonts); see `third_party/`.

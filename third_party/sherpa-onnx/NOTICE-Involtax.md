# sherpa-onnx: changes made by Involtax

## Chain of authors

1. **k2-fsa/sherpa-onnx** — original project, Xiaomi Corporation and the sherpa-onnx contributors,
   https://github.com/k2-fsa/sherpa-onnx, Apache License 2.0 (`LICENSE` in this directory).
2. **ai-babai/sherpa-onnx** — fork with streaming GigaAM-v4 support (`model_type gigaam_v4`),
   https://github.com/ai-babai/sherpa-onnx, commit
   [`411c7c3ed6232348add92537fdfd61f7f5b6588d`](https://github.com/ai-babai/sherpa-onnx/tree/411c7c3ed6232348add92537fdfd61f7f5b6588d)
   (version 2.0.3), Apache License 2.0.
   Archive: https://github.com/ai-babai/sherpa-onnx/archive/411c7c3ed6232348add92537fdfd61f7f5b6588d.tar.gz,
   sha256 `fe65abc166974694672b07915bbbc02c486b326e80a8a37d9a9b592097ffbf6d`.
3. **Involtax** (2026) — the changes listed below, under the same Apache License 2.0.

This directory holds only the part of the fork needed for the Android arm64-v8a build:
`CMakeLists.txt`, `cmake/`, `sherpa-onnx/CMakeLists.txt`, `sherpa-onnx/csrc/`, `sherpa-onnx/jni/`,
`sherpa-onnx/kotlin-api/`, `sherpa-onnx/c-api/`, `build-android-arm64-v8a.sh`, `LICENSE`, `README.md`.
Everything else of the fork (Python, iOS, Flutter, .NET, WebAssembly, examples, scripts) is left out.
No git history is included.

The sources are already modified; there is no patch step in the build.
`tools/check-third-party.py` verifies that only the files below differ from the fork's archive.

## Changed files

- `third_party/sherpa-onnx/sherpa-onnx/csrc/online-recognizer-gigaam-v4-impl.cc`

## What was changed

`online-recognizer-gigaam-v4-impl.cc` — streaming GigaAM-v4 RNNT recognizer:

- **modified_beam_search** in addition to greedy_search: a beam of `max_active_paths` hypotheses,
  frame-synchronous as in the NeMo decoder (up to `kMaxSymbols` symbols per frame and hypothesis;
  blank finishes the frame; equal token sequences in the same state keep the best score);
  the predictor runs lazily per hypothesis.
- **Hotwords** for modified_beam_search: phrases from `hotwords_file` / `hotwords_buf`, encoded with
  `bpe_vocab` (simple-sentencepiece) when `modeling_unit` is `bpe`, scored with `ContextGraph`;
  the bonus of partially matched hotwords is dropped at the end of input.
- **Per-token log-probabilities** (`ys_probs`) of the best hypothesis are returned in the result.
- `CreateOnlineGigaAmV4` accepts `decoding_method = modified_beam_search` (needs
  `max_active_paths >= 1` and no LM) besides `greedy_search`.

The file has a header "Modified by Involtax, 2026" under the original author lines, and every
changed region is enclosed in `// Involtax: begin` … `// Involtax: end` (a region that replaced
upstream lines says how many). The original author lines are unchanged.

Originally these changes were kept as `gigaam-v4-stream-beam.patch`
(sha256 `5a2eaa281b95ca9261c11b190793fe228ceac6c43b13b8f566e3ae73fd884c0c`) in the
gigaam-stream-android repository; one comment of the patch was translated into English.

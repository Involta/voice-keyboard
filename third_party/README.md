# third_party

Sources of the native speech engine (sherpa-onnx for Android arm64-v8a) and of everything its CMake
build would otherwise download. They are stored here as plain files, without the authors' git
history. `tools/build-sherpa.sh` builds from these directories with FetchContent fully disconnected,
so the native build needs no network.

Exact archive URLs and sha256 are in [`sources.lock`](sources.lock);
`python3 tools/check-third-party.py` re-downloads the archives and checks that every file here is
identical to them, except the files listed in
[`sherpa-onnx/NOTICE-Involtax.md`](sherpa-onnx/NOTICE-Involtax.md).

| Directory | Author / source | Version | sha256 of the archive | License | Changes |
|---|---|---|---|---|---|
| `sherpa-onnx/` | [ai-babai/sherpa-onnx](https://github.com/ai-babai/sherpa-onnx), fork of [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | commit `411c7c3ed6232348add92537fdfd61f7f5b6588d` (2.0.3); only the parts needed for Android | `fe65abc166974694672b07915bbbc02c486b326e80a8a37d9a9b592097ffbf6d` | Apache-2.0 | Involtax, see [NOTICE-Involtax.md](sherpa-onnx/NOTICE-Involtax.md) |
| `kaldi-native-fbank/` | [csukuangfj/kaldi-native-fbank](https://github.com/csukuangfj/kaldi-native-fbank) | v1.23.3 | `1f14b426da8701b6e14acf6c72e7517f42710d7239dc2868e6610b8fc46ae4b0` | Apache-2.0 | none |
| `kaldi-native-io/` | [csukuangfj/kaldi_native_io](https://github.com/csukuangfj/kaldi_native_io) | v1.23.2 | `8c0eadd3aa2d9cafe62e82c2e3075a57bc41cac7e83f9553671413f07b070426` | Apache-2.0 | none |
| `kissfft/` | [mborgerding/kissfft](https://github.com/mborgerding/kissfft) | commit `febd4caeed32e33ad8b2e0bb5ea77542c40f18ec` | `497103e664168ebe39580b757adbe616f6cf85a16572af581ca7bc42d0ab13fd` | BSD-3-Clause | none |
| `openfst/` | [csukuangfj/openfst](https://github.com/csukuangfj/openfst) (OpenFst) | v1.8.5-2026-11-21 | `9ea090fd9b17cf4edfbc47ab49f0645d1b70eb48cd21047c1897509c379a9ef1` | Apache-2.0 | none |
| `utf8proc/` | [JuliaStrings/utf8proc](https://github.com/JuliaStrings/utf8proc) | v2.12.0 | `f564011d38b2888d583d510b08e69ffa15aa117155db1b9b49ef1dfe1fa25111` | MIT + Unicode data license (`LICENSE.md`) | none |
| `kaldifst/` | [k2-fsa/kaldifst](https://github.com/k2-fsa/kaldifst) | v1.9.2 | `8007cfde794f6c5e287d0e5e22753c1cf3503c9b02512fbcd6dc5d75e5b41fa2` | Apache-2.0 | none |
| `kaldi-decoder/` | [k2-fsa/kaldi-decoder](https://github.com/k2-fsa/kaldi-decoder) | v0.5.0 | `0c5a4f61971cd00a6030edb63eafb8834f9d83cdead0cfa58b6b5152a53b5049` | Apache-2.0 | none |
| `kaldi-hmm-gmm/` | [csukuangfj/kaldi-hmm-gmm](https://github.com/csukuangfj/kaldi-hmm-gmm) | v1.3.5 | `18a2345c2e235befa5a8a8fd0b35ceaa34db7e174bc9620774152bc09736c5a7` | Apache-2.0 | none |
| `simple-sentencepiece/` | [pkufool/simple-sentencepiece](https://github.com/pkufool/simple-sentencepiece) | v0.7 | `1748a822060a35baa9f6609f84efc8eb54dc0e74b9ece3d82367b7119fdc75af` | Apache-2.0 | none (sherpa-onnx's `cmake/simple-sentencepiece.cmake` removes threading in the build copy at configure time, as upstream does; the files here stay as is) |
| `json/` | [nlohmann/json](https://github.com/nlohmann/json) | v3.12.0 | `4b92eb0c06d10683f7447ce9406cb97cd4b453be18d7279320f7b2f025c10187` | MIT | none |
| `websocketpp/` | [zaphoyd/websocketpp](https://github.com/zaphoyd/websocketpp) | commit `b9aeec6eaf3d5610503439b4fae3581d9aff08e8` | `1385135ede8191a7fbef9ec8099e3c5a673d48df0c143958216cd1690567f583` | BSD-3-Clause (`COPYING`) | none |
| `asio/` | [chriskohlhoff/asio](https://github.com/chriskohlhoff/asio) | asio-1-24-0 | `cbcaaba0f66722787b1a7c33afe1befb3a012b5af3ad7da7ff0f6b8c9b7a8a5b` | BSL-1.0 (`asio/LICENSE_1_0.txt`) | none |
| `eigen/` | [libeigen/eigen](https://gitlab.com/libeigen/eigen) | 5.0.1 | `e9c326dc8c05cd1e044c71f30f1b2e34a6161a3b6ecf445d56b53ff1669e3dec` | MPL-2.0 (`COPYING.*`) | none |

Who needs what: sherpa-onnx's `CMakeLists.txt` fetches kaldi-native-fbank, kaldi-native-io, kissfft,
openfst, utf8proc, kaldifst, kaldi-decoder, kaldi-hmm-gmm, simple-sentencepiece, json, and (because
`SHERPA_ONNX_ENABLE_WEBSOCKET` is on by default, as in the fork's own Android script) websocketpp and
asio; kaldi-native-fbank, kaldi-decoder and kaldi-hmm-gmm fetch eigen. hclust-cpp, portaudio,
googletest, pybind11 and the TTS dependencies are not used by this configuration (TTS, speaker
diarization, tests, Python and binaries are off) and are not included.

// sherpa-onnx/csrc/online-recognizer-gigaam-v4-impl.cc
//
// Copyright (c)  2026  sherpa-onnx contributors
//
// Modified by Involtax, 2026.
// Based on ai-babai/sherpa-onnx @ 411c7c3ed6232348add92537fdfd61f7f5b6588d
// (https://github.com/ai-babai/sherpa-onnx), a fork of k2-fsa/sherpa-onnx
// (https://github.com/k2-fsa/sherpa-onnx). License: Apache-2.0 (see LICENSE).
// What was changed: modified_beam_search for streaming GigaAM-v4 RNNT
// (beam of max_active_paths hypotheses, up to kMaxSymbols symbols per frame),
// hotwords via ContextGraph (phrases encoded with bpe_vocab), and per-token
// log-probabilities (ys_probs) of the best hypothesis in the result.
// Each changed region is marked "Involtax: begin" / "Involtax: end";
// see third_party/sherpa-onnx/NOTICE-Involtax.md.

#include "sherpa-onnx/csrc/online-recognizer-gigaam-v4-impl.h"

#include <algorithm>
#include <array>
#include <cstdint>
// Involtax: begin
#include <fstream>
// Involtax: end
#include <iterator>
#include <memory>
// Involtax: begin
#include <sstream>
// Involtax: end
#include <stdexcept>
#include <string>
// Involtax: begin
#include <tuple>
#include <unordered_map>
// Involtax: end
#include <utility>
#include <vector>

// Involtax: begin
#include "sherpa-onnx/csrc/context-graph.h"
#include "sherpa-onnx/csrc/file-utils.h"
#include "sherpa-onnx/csrc/hypothesis.h"
#include "sherpa-onnx/csrc/macros.h"
#include "sherpa-onnx/csrc/math.h"
// Involtax: end
#include "sherpa-onnx/csrc/online-recognizer-impl.h"
#include "sherpa-onnx/csrc/onnx-utils.h"
#include "sherpa-onnx/csrc/session.h"
#include "sherpa-onnx/csrc/symbol-table.h"
#include "sherpa-onnx/csrc/text-utils.h"
// Involtax: begin
#include "sherpa-onnx/csrc/utils.h"
#include "ssentencepiece/csrc/ssentencepiece.h"
// Involtax: end

namespace sherpa_onnx {
namespace {

constexpr int32_t kMelBins = 64;
constexpr int32_t kChunk = 64;  // 640 ms in 10 ms mel frames
constexpr int32_t kSubsampling = 4;
constexpr int32_t kEncoderDim = 768;
constexpr int32_t kPredictionDim = 320;
constexpr int32_t kBlank = 1024;
constexpr int32_t kMaxSymbols = 10;

FeatureExtractorConfig GigaAmFeatures() {
  FeatureExtractorConfig c;
  c.feature_dim = kMelBins;
  c.low_freq = 0;
  c.high_freq = 8000;
  c.snip_edges = true;
  c.frame_length_ms = 20;
  c.remove_dc_offset = false;
  c.preemph_coeff = 0;
  c.window_type = "hann";
  c.round_to_power_of_two = false;
  c.is_gigaam = true;
  return c;
}

std::string FrontendPath(const std::string &encoder) {
  for (const std::string suffix :
       {"_stream_step.int8.onnx", "_stream_step.int4.onnx",
        "_stream_step.fp16.onnx", "_stream_step.onnx"}) {
    if (EndsWith(encoder, suffix)) {
      return encoder.substr(0, encoder.size() - suffix.size()) +
             "_stream_frontend.onnx";
    }
  }

  throw std::invalid_argument(
      "GigaAM-v4 encoder must be named *_stream_step[.int8|.int4|.fp16].onnx");
}

enum class Head { kUnknown, kE2e, kRaw };

Head NamedHead(const std::string &path, const std::string &e2e,
               const std::string &raw) {
  if (EndsWith(path, e2e)) return Head::kE2e;
  if (EndsWith(path, raw)) return Head::kRaw;
  return Head::kUnknown;
}

bool IsRawModel(const OnlineModelConfig &config) {
  const auto tokens =
      config.tokens_buf.empty()
          ? NamedHead(config.tokens, "tokens.e2e.txt", "tokens.raw.txt")
          : Head::kUnknown;
  const auto decoder = NamedHead(config.transducer.decoder, "_e2e_decoder.onnx",
                                 "_raw_decoder.onnx");
  const auto joint =
      NamedHead(config.transducer.joiner, "_e2e_joint.onnx", "_raw_joint.onnx");
  Head head = Head::kUnknown;
  for (const auto candidate : {decoder, joint, tokens}) {
    if (candidate == Head::kUnknown) continue;
    if (head != Head::kUnknown && head != candidate) {
      throw std::invalid_argument(
          "GigaAM-v4 decoder, joint, and tokens must use the same head");
    }
    head = candidate;
  }
  return head == Head::kRaw;
}

int64_t ReadEncoderLength(const Ort::Value &length) {
  if (!length.IsTensor()) {
    throw std::runtime_error("Unexpected GigaAM-v4 encoder length tensor");
  }
  const auto info = length.GetTensorTypeAndShapeInfo();
  if (info.GetElementType() != ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64 ||
      info.GetShape() != std::vector<int64_t>{1}) {
    throw std::runtime_error("Unexpected GigaAM-v4 encoder length tensor");
  }
  return length.GetTensorData<int64_t>()[0];
}

float *CheckedFloatData(Ort::Value *tensor, size_t count,
                        const char *diagnostic) {
  if (!tensor->IsTensor()) {
    throw std::runtime_error(diagnostic);
  }
  const auto info = tensor->GetTensorTypeAndShapeInfo();
  if (info.GetElementType() != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT ||
      info.GetElementCount() != count) {
    throw std::runtime_error(diagnostic);
  }
  return tensor->GetTensorMutableData<float>();
}

class Session {
 public:
  Session(Ort::Env &env, const std::string &path,
          const Ort::SessionOptions &options, size_t inputs, size_t outputs)
      : session_(env, SHERPA_ONNX_TO_ORT_PATH(path), options) {
    if (session_.GetInputCount() != inputs ||
        session_.GetOutputCount() != outputs) {
      throw std::invalid_argument("Unexpected GigaAM-v4 ONNX graph: " + path);
    }
    GetInputNames(&session_, &input_names_, &input_ptrs_);
    GetOutputNames(&session_, &output_names_, &output_ptrs_);
  }

  std::vector<Ort::Value> ZeroState(size_t start) const {
    Ort::AllocatorWithDefaultOptions allocator;
    std::vector<Ort::Value> state;
    for (size_t i = start; i < input_ptrs_.size(); ++i) {
      auto type = session_.GetInputTypeInfo(i);
      auto info = type.GetTensorTypeAndShapeInfo();
      auto shape = info.GetShape();
      // The predictor's batch axis is symbolic even in the one-stream export.
      for (auto &dim : shape) {
        if (dim < 0) dim = 1;
      }
      if (info.GetElementType() == ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT) {
        auto value = Ort::Value::CreateTensor<float>(allocator, shape.data(),
                                                     shape.size());
        Fill(&value, 0.0f);
        state.push_back(std::move(value));
      } else if (info.GetElementType() == ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64) {
        auto value = Ort::Value::CreateTensor<int64_t>(allocator, shape.data(),
                                                       shape.size());
        Fill(&value, int64_t{0});
        state.push_back(std::move(value));
      } else {
        throw std::invalid_argument("Unsupported GigaAM-v4 state tensor type");
      }
    }
    return state;
  }

  std::vector<Ort::Value> Run(const std::vector<Ort::Value> &inputs) const {
    return session_.Run({}, input_ptrs_.data(), inputs.data(), inputs.size(),
                        output_ptrs_.data(), output_ptrs_.size());
  }

 private:
  mutable Ort::Session session_;
  std::vector<std::string> input_names_, output_names_;
  std::vector<const char *> input_ptrs_, output_ptrs_;
};

template <typename T, size_t N>
Ort::Value Tensor(T *data, size_t count, const std::array<int64_t, N> &shape) {
  auto memory =
      Ort::MemoryInfo::CreateCpu(OrtDeviceAllocator, OrtMemTypeDefault);
  return Ort::Value::CreateTensor<T>(memory, data, count, shape.data(), N);
}

void AppendState(std::vector<Ort::Value> *destination,
                 std::vector<Ort::Value> *state, size_t start = 0) {
  for (size_t i = start; i < state->size(); ++i) {
    destination->push_back(View(&(*state)[i]));
  }
}

void KeepState(std::vector<Ort::Value> *state, std::vector<Ort::Value> *outputs,
               size_t start) {
  state->assign(std::make_move_iterator(outputs->begin() + start),
                std::make_move_iterator(outputs->end()));
}

// Involtax: begin
// A beam hypothesis while one encoder frame is decoded: done once it took
// blank (or kMaxSymbols symbols) at this frame.
struct Candidate {
  Hypothesis hyp;
  bool done = false;
  int32_t num_symbols = 0;
};

// Involtax: end
struct Stream : OnlineStream {
  // Involtax: begin (replaces 2 upstream lines)
  Stream(const FeatureExtractorConfig &config, ContextGraphPtr context_graph)
      : OnlineStream(config, std::move(context_graph)) {}
  // Involtax: end

  std::vector<Ort::Value> frontend, encoder, predictor;
  int32_t encoded_frames = 0;
};

class Recognizer : public OnlineRecognizerImpl {
 public:
  Recognizer(const OnlineRecognizerConfig &config, bool raw)
      : OnlineRecognizerImpl(config),
        options_(GetSessionOptions(config.model_config)),
        frontend_(env_, FrontendPath(config.model_config.transducer.encoder),
                  options_, 6, 6),
        encoder_(env_, config.model_config.transducer.encoder, options_, 58,
                 58),
        decoder_(env_, config.model_config.transducer.decoder, options_, 3, 3),
        joiner_(env_, config.model_config.transducer.joiner, options_, 2, 1),
        symbols_(config.model_config.tokens_buf.empty()
                     ? config.model_config.tokens
                     : config.model_config.tokens_buf,
                 config.model_config.tokens_buf.empty()),
        endpoint_(config.endpoint_config),
        enable_endpoint_(config.enable_endpoint),
        blank_penalty_(config.blank_penalty),
        // Involtax: begin (replaces 1 upstream line)
        raw_(raw),
        beam_(config.decoding_method == "modified_beam_search"),
        max_active_paths_(config.max_active_paths) {
        // Involtax: end
    if (!symbols_.Contains("<blk>") || symbols_["<blk>"] != kBlank ||
        symbols_.NumSymbols() != kBlank + 1) {
      throw std::invalid_argument(
          "GigaAM-v4 tokens must have 1024 pieces followed by <blk> 1024");
    }
    for (int32_t id = 0; id < kBlank; ++id) {
      if (!symbols_.Contains(id)) {
        throw std::invalid_argument("Missing ID in GigaAM-v4 token table");
      }
    }
    // Involtax: begin
    if (beam_) InitHotwords(config);
    // Involtax: end
  }

  std::unique_ptr<OnlineStream> CreateStream() const override {
    // Involtax: begin (replaces 1 upstream line)
    return std::make_unique<Stream>(GigaAmFeatures(), hotwords_graph_);
    // Involtax: end
  }

  bool IsReady(OnlineStream *s) const override {
    const int32_t ready = s->NumFramesReady();
    const int32_t remaining = ready - s->GetNumProcessedFrames();
    return remaining >= kChunk || (remaining > 0 && s->IsLastFrame(ready - 1));
  }

  void DecodeStreams(OnlineStream **streams, int32_t n) const override {
    for (int32_t i = 0; i != n; ++i) {
      if (IsReady(streams[i])) Decode(static_cast<Stream *>(streams[i]));
    }
  }

  OnlineRecognizerResult GetResult(OnlineStream *stream) const override {
    auto *s = static_cast<Stream *>(stream);
    const auto &decoded = s->GetResult();
    OnlineRecognizerResult r;
    r.segment = s->GetCurrentSegment();
    r.num_trailing_blanks = decoded.num_trailing_blanks;
    r.tokens.reserve(decoded.tokens.size());
    r.timestamps.reserve(decoded.tokens.size());
    for (size_t i = 0; i < decoded.tokens.size(); ++i) {
      auto piece = symbols_[decoded.tokens[i]];
      if (piece == "<unk>") piece = raw_ ? " " : " ⁇ ";
      r.text += piece;
      r.tokens.push_back(std::move(piece));
      r.timestamps.push_back(decoded.timestamps[i] * 0.04f);
    }
    // Involtax: begin
    r.ys_probs = decoded.ys_probs;  // log-probabilities of the best hypothesis tokens (modified_beam_search)
    // Involtax: end
    r.text = ApplyInverseTextNormalization(Trim(r.text));
    r.text = ApplyHomophoneReplacer(std::move(r.text));
    return r;
  }

  bool IsEndpoint(OnlineStream *stream) const override {
    auto *s = static_cast<Stream *>(stream);
    return enable_endpoint_ &&
           endpoint_.IsEndpoint(
               s->GetNumProcessedFrames(),
               s->GetResult().num_trailing_blanks * kSubsampling, 0.01f);
  }

  void Reset(OnlineStream *stream) const override {
    auto *s = static_cast<Stream *>(stream);
    if (!s->GetResult().tokens.empty()) ++s->GetCurrentSegment();
    s->ResetFeatures();
    s->frontend.clear();
    s->encoder.clear();
    s->predictor.clear();
    s->SetResult({});
    s->encoded_frames = 0;
  }

 private:
  // Involtax: begin
  // Hotwords (one phrase per line) for modified_beam_search, encoded with
  // bpe_vocab when modeling_unit is bpe.
  void InitHotwords(const OnlineRecognizerConfig &config) {
    if (config.hotwords_buf.empty() && config.hotwords_file.empty()) return;
    if (!config.model_config.bpe_vocab.empty()) {
      bpe_encoder_ = std::make_unique<ssentencepiece::Ssentencepiece>(
          config.model_config.bpe_vocab);
    }
    std::istringstream buf(config.hotwords_buf);
    std::ifstream file;
    if (config.hotwords_buf.empty()) {
      file = OpenInputFile(config.hotwords_file);
      if (!file) {
        throw std::invalid_argument("Open hotwords file failed: " +
                                    config.hotwords_file);
      }
    }
    std::istream &is = config.hotwords_buf.empty()
                           ? static_cast<std::istream &>(file)
                           : static_cast<std::istream &>(buf);
    std::vector<std::vector<int32_t>> hotwords;
    std::vector<float> scores;
    if (!EncodeHotwords(is, config.model_config.modeling_unit, symbols_,
                        bpe_encoder_.get(), &hotwords, &scores)) {
      SHERPA_ONNX_LOGE("Failed to encode some GigaAM-v4 hotwords, see above");
    }
    hotwords_graph_ =
        std::make_shared<ContextGraph>(hotwords, config.hotwords_score, scores);
  }

  // Involtax: end
  void Decode(Stream *s) const {
    auto &processed = s->GetNumProcessedFrames();
    const int32_t remaining = s->NumFramesReady() - processed;
    const int32_t complete = remaining / kChunk * kChunk;
    // Drain complete chunks before padding the EOF remainder.
    int64_t count = complete > 0 ? complete : remaining;
    const int64_t padded = (count + kChunk - 1) / kChunk * kChunk;
    auto frames = s->GetFrames(processed, static_cast<int32_t>(count));
    std::vector<float> mel(kMelBins * padded);
    for (int32_t t = 0; t < count; ++t) {
      for (int32_t bin = 0; bin < kMelBins; ++bin) {
        mel[bin * padded + t] = frames[t * kMelBins + bin];
      }
    }

    if (s->frontend.empty()) {
      s->frontend = frontend_.ZeroState(2);
      s->encoder = encoder_.ZeroState(2);
    }

    // EOF pads the physical chunk, while both graphs see the true length.
    std::vector<Ort::Value> inputs;
    inputs.push_back(Tensor(mel.data(), mel.size(),
                            std::array<int64_t, 3>{1, kMelBins, padded}));
    inputs.push_back(Tensor(&count, 1, std::array<int64_t, 1>{1}));
    AppendState(&inputs, &s->frontend);
    auto front = frontend_.Run(inputs);
    KeepState(&s->frontend, &front, 2);

    inputs.clear();
    inputs.push_back(View(&front[0]));
    inputs.push_back(View(&front[1]));
    AppendState(&inputs, &s->encoder);
    auto encoded = encoder_.Run(inputs);
    KeepState(&s->encoder, &encoded, 2);
    DecodeEncoderOutput(encoded[0], ReadEncoderLength(encoded[1]), s);
    processed += static_cast<int32_t>(count);
    // Involtax: begin
    const int32_t ready = s->NumFramesReady();
    if (beam_ && processed >= ready && ready > 0 && s->IsLastFrame(ready - 1)) {
      FinalizeHotwords(s);
    }
    // Involtax: end
  }

  void Predict(int64_t token, Stream *s) const {
    if (s->predictor.empty()) {
      s->predictor.emplace_back(nullptr);
      auto state = decoder_.ZeroState(1);
      for (auto &value : state) s->predictor.push_back(std::move(value));
    }
    std::vector<Ort::Value> inputs;
    inputs.push_back(Tensor(&token, 1, std::array<int64_t, 2>{1, 1}));
    AppendState(&inputs, &s->predictor, 1);
    s->predictor = decoder_.Run(inputs);
  }

  // Involtax: begin (replaces 1 upstream line)
  // Joint logits (blank penalty applied) of one frame and predictor output.
  std::vector<Ort::Value> Joint(std::array<float, kEncoderDim> *frame,
                                Ort::Value *predicted, float **logits) const {
  // Involtax: end
    std::vector<Ort::Value> inputs;
    inputs.push_back(Tensor(frame->data(), frame->size(),
                            std::array<int64_t, 3>{1, kEncoderDim, 1}));
    auto *prediction =
        // Involtax: begin (replaces 1 upstream line)
        CheckedFloatData(predicted, kPredictionDim,
        // Involtax: end
                         "Unexpected GigaAM-v4 predictor output");
    inputs.push_back(Tensor(prediction, kPredictionDim,
                            std::array<int64_t, 3>{1, kPredictionDim, 1}));
    auto scores = joiner_.Run(inputs);
    // Involtax: begin (replaces 3 upstream lines)
    *logits = CheckedFloatData(&scores[0], kBlank + 1,
                               "Unexpected GigaAM-v4 joint output");
    (*logits)[kBlank] -= blank_penalty_;
    return scores;
  }

  int32_t Join(std::array<float, kEncoderDim> *frame, Stream *s) const {
    float *logits = nullptr;
    auto scores = Joint(frame, &s->predictor.front(), &logits);
    // Involtax: end
    return std::max_element(logits, logits + kBlank + 1) - logits;
  // Involtax: begin
  }

  // Predictor step of a beam hypothesis: consumes its last token (or the
  // initial blank); until then nemo_decoder_states precede that token.
  void Predict(Hypothesis *h) const {
    int64_t token = h->ys.empty() ? kBlank : h->ys.back();
    std::vector<Ort::Value> inputs;
    inputs.push_back(Tensor(&token, 1, std::array<int64_t, 2>{1, 1}));
    if (h->nemo_decoder_states.empty()) {
      auto state = decoder_.ZeroState(1);
      for (auto &value : state) inputs.push_back(std::move(value));
    } else {
      for (auto &value : h->nemo_decoder_states) {
        inputs.push_back(View(&value.value));
      }
    }
    auto outputs = decoder_.Run(inputs);
    h->nemo_decoder_out = std::move(outputs.front());
    outputs.erase(outputs.begin());
    h->nemo_decoder_states = Convert(std::move(outputs));
  }

  // modified_beam_search, frame-synchronous as in the NeMo decoder: up to
  // kMaxSymbols symbols per frame and hypothesis. Each hypothesis proposes
  // its top max_active_paths tokens (ranked with the hotword continuation
  // bonus; the context-graph score itself is added once via ForwardOneStep);
  // blank finishes the frame. Equal token sequences in the same state keep
  // the best score (Viterbi), then the best max_active_paths survive.
  void BeamFrame(std::array<float, kEncoderDim> *frame, int32_t timestamp,
                 Stream *s) const {
    constexpr int32_t kVocab = kBlank + 1;
    auto &result = s->GetResult();
    const auto &graph = s->GetContextGraph();
    std::vector<Candidate> cur;
    if (result.hyps.Size() == 0) {
      cur.push_back({Hypothesis({}, 0, graph ? graph->Root() : nullptr)});
    } else {
      cur.reserve(result.hyps.Size());
      for (auto &p : result.hyps) cur.push_back({std::move(p.second)});
    }

    auto active = [](const Candidate &c) { return !c.done; };
    while (std::any_of(cur.begin(), cur.end(), active)) {
      std::vector<Candidate> next;
      for (auto &c : cur) {
        if (c.done || c.num_symbols >= kMaxSymbols) {
          c.done = true;
          next.push_back(std::move(c));
          continue;
        }
        if (!c.hyp.nemo_decoder_out.value) Predict(&c.hyp);
        float *logp = nullptr;
        auto joint = Joint(frame, &c.hyp.nemo_decoder_out.value, &logp);
        LogSoftmax(logp, kVocab);
        std::vector<float> ranks(logp, logp + kVocab);
        if (c.hyp.context_state != nullptr) {
          for (const auto &arc : c.hyp.context_state->next) {
            if (arc.first >= 0 && arc.first < kBlank) {
              ranks[arc.first] += arc.second->token_score;
            }
          }
        }
        auto top = TopkIndex(ranks.data(), kVocab, max_active_paths_);
        for (int32_t token : top) {
          Candidate n{c.hyp, false, c.num_symbols};
          n.hyp.log_prob += logp[token];
          if (token == kBlank) {
            n.done = true;
            ++n.hyp.num_trailing_blanks;
          } else {
            n.hyp.ys.push_back(token);
            n.hyp.timestamps.push_back(timestamp);
            n.hyp.ys_probs.push_back(logp[token]);
            n.hyp.num_trailing_blanks = 0;
            n.hyp.nemo_decoder_out = CopyableOrtValue();  // consumed lazily
            ++n.num_symbols;
            if (graph != nullptr) {
              auto res =
                  graph->ForwardOneStep(n.hyp.context_state, token, false);
              n.hyp.log_prob += std::get<0>(res);
              n.hyp.context_scores.push_back(std::get<0>(res));
              n.hyp.context_state = std::get<1>(res);
            }
          }
          next.push_back(std::move(n));
        }
      }

      std::unordered_map<std::string, size_t> index;
      std::vector<Candidate> merged;
      for (auto &c : next) {
        auto key = c.hyp.Key() + (c.done ? std::string("#done")
                                         : "#" + std::to_string(c.num_symbols));
        auto it = index.find(key);
        if (it == index.end()) {
          index.emplace(std::move(key), merged.size());
          merged.push_back(std::move(c));
        } else if (c.hyp.log_prob > merged[it->second].hyp.log_prob) {
          merged[it->second] = std::move(c);
        }
      }
      const size_t keep =
          std::min(merged.size(), static_cast<size_t>(max_active_paths_));
      std::partial_sort(merged.begin(), merged.begin() + keep, merged.end(),
                        [](const Candidate &a, const Candidate &b) {
                          return a.hyp.log_prob > b.hyp.log_prob;
                        });
      merged.resize(keep);
      cur = std::move(merged);
    }

    Hypotheses hyps;
    for (auto &c : cur) hyps.Add(std::move(c.hyp));
    result.hyps = std::move(hyps);
  }

  // Exposes the best hypothesis (raw score incl. hotword bonus) as the result.
  void KeepBest(Stream *s) const {
    auto &r = s->GetResult();
    if (r.hyps.Size() == 0) return;
    auto best = r.hyps.GetMostProbable(false);
    r.tokens = std::move(best.ys);
    r.timestamps = std::move(best.timestamps);
    r.ys_probs = std::move(best.ys_probs);
    r.context_scores = std::move(best.context_scores);
    r.num_trailing_blanks = best.num_trailing_blanks;
  }

  // End of input: drop the bonus of partially matched hotwords.
  void FinalizeHotwords(Stream *s) const {
    const auto &graph = s->GetContextGraph();
    auto &r = s->GetResult();
    if (graph == nullptr || r.hyps.Size() == 0) return;
    Hypotheses hyps;
    for (auto &p : r.hyps) {
      auto h = std::move(p.second);
      auto res = graph->Finalize(h.context_state);
      h.log_prob += res.first;
      h.context_state = res.second;
      hyps.Add(std::move(h));
    }
    r.hyps = std::move(hyps);
    KeepBest(s);
  // Involtax: end
  }

  void DecodeFrame(std::array<float, kEncoderDim> *frame, int32_t timestamp,
                   Stream *s) const {
    if (s->predictor.empty()) Predict(kBlank, s);
    auto &result = s->GetResult();
    for (int32_t n = 0; n < kMaxSymbols; ++n) {
      const int32_t token = Join(frame, s);
      if (token == kBlank) {
        ++result.num_trailing_blanks;
        break;
      }
      result.tokens.push_back(token);
      result.timestamps.push_back(timestamp);
      result.num_trailing_blanks = 0;
      Predict(token, s);
    }
  }

  void DecodeEncoderOutput(const Ort::Value &encoded, int64_t valid,
                           Stream *s) const {
    if (!encoded.IsTensor()) {
      throw std::runtime_error("Unexpected GigaAM-v4 encoder output");
    }
    const auto info = encoded.GetTensorTypeAndShapeInfo();
    const auto shape = info.GetShape();
    if (info.GetElementType() != ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT ||
        shape.size() != 3 || shape[0] != 1 || shape[1] != kEncoderDim ||
        valid < 0 || valid > shape[2]) {
      throw std::runtime_error("Unexpected GigaAM-v4 encoder output");
    }
    const auto *data = encoded.GetTensorData<float>();
    for (int32_t i = 0; i < valid; ++i) {
      std::array<float, kEncoderDim> frame;
      for (int32_t d = 0; d < kEncoderDim; ++d) {
        frame[d] = data[d * shape[2] + i];
      }
      // Involtax: begin (replaces 1 upstream line)
      if (beam_) {
        BeamFrame(&frame, s->encoded_frames + i, s);
      } else {
        DecodeFrame(&frame, s->encoded_frames + i, s);
      }
      // Involtax: end
    }
    s->encoded_frames += static_cast<int32_t>(valid);
    // Involtax: begin
    if (beam_) KeepBest(s);
    // Involtax: end
  }

  Ort::Env env_{ORT_LOGGING_LEVEL_ERROR};
  Ort::SessionOptions options_;
  Session frontend_, encoder_, decoder_, joiner_;
  SymbolTable symbols_;
  Endpoint endpoint_;
  bool enable_endpoint_;
  float blank_penalty_;
  bool raw_;
  // Involtax: begin
  bool beam_;
  int32_t max_active_paths_;
  std::unique_ptr<ssentencepiece::Ssentencepiece> bpe_encoder_;
  ContextGraphPtr hotwords_graph_;
  // Involtax: end
};

}  // namespace

std::unique_ptr<OnlineRecognizerImpl> CreateOnlineGigaAmV4(
    const OnlineRecognizerConfig &config) {
  // Involtax: begin (replaces 1 upstream line)
  if ((config.decoding_method != "greedy_search" &&
       config.decoding_method != "modified_beam_search") ||
  // Involtax: end
      config.model_config.provider_config.provider != "cpu") {
    throw std::invalid_argument(
        // Involtax: begin (replaces 1 upstream line)
        "GigaAM-v4 online supports the CPU provider and greedy_search or "
        "modified_beam_search");
  }
  if (config.decoding_method == "modified_beam_search" &&
      (config.max_active_paths < 1 || !config.lm_config.model.empty())) {
    throw std::invalid_argument(
        "GigaAM-v4 modified_beam_search needs max_active_paths >= 1 and no LM");
        // Involtax: end
  }
  return std::make_unique<Recognizer>(config, IsRawModel(config.model_config));
}

}  // namespace sherpa_onnx

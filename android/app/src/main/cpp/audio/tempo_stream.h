#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace gbastudio {

// Stereo PCM overlap-add at 48 kHz. Align each grain with the tail of the
// previous grain before crossfading. Advance on the nominal tempo clock.
class TempoStream {
 public:
  void Reset() {
    input_.clear();
    output_.clear();
    tail_.clear();
    position_ = 0;
  }

  const std::vector<int16_t>& Push(const int16_t* samples, size_t frames, int speed) {
    input_.insert(input_.end(), samples, samples + frames * 2);
    output_.clear();
    const int available = static_cast<int>(input_.size() / 2);
    while (position_ + (tail_.empty() ? 0 : kSearch) + 2 * kHop <= available) {
      const int start = tail_.empty() ? position_ : Align(available);
      for (int frame = 0; frame < kHop; ++frame) {
        for (int channel = 0; channel < 2; ++channel) {
          const int sample = input_[(start + frame) * 2 + channel];
          const int prior = tail_.empty() ? sample : tail_[frame * 2 + channel];
          output_.push_back(static_cast<int16_t>(
              (prior * (kHop - frame - 1) + sample * (frame + 1)) / kHop));
        }
      }
      tail_.assign(input_.begin() + (start + kHop) * 2,
                   input_.begin() + (start + 2 * kHop) * 2);
      position_ += kHop * speed;
    }
    const int drop = std::clamp(position_ - kSearch, 0, available);
    input_.erase(input_.begin(), input_.begin() + drop * 2);
    position_ -= drop;
    return output_;
  }

 private:
  static constexpr int kHop = 768;
  static constexpr int kSearch = 288;
  static constexpr int kStride = 6;

  int Align(int available) const {
    int best = position_;
    double bestScore = 0;
    const auto compare = [&](int start) {
      if (start < 0 || start + 2 * kHop > available) return;
      double dot = 0;
      double energy = 1;
      for (int frame = 0; frame < kHop; frame += kStride) {
        for (int channel = 0; channel < 2; ++channel) {
          const double sample = input_[(start + frame) * 2 + channel];
          dot += sample * tail_[frame * 2 + channel];
          energy += sample * sample;
        }
      }
      const double score = dot / std::sqrt(energy);
      if (score > bestScore) {
        best = start;
        bestScore = score;
      }
    };
    compare(position_);
    for (int offset = kStride; offset <= kSearch; offset += kStride) {
      compare(position_ - offset);
      compare(position_ + offset);
    }
    const int coarse = best;
    for (int offset = 1; offset < kStride; ++offset) {
      if (coarse - offset >= position_ - kSearch) compare(coarse - offset);
      if (coarse + offset <= position_ + kSearch) compare(coarse + offset);
    }
    return best;
  }

  std::vector<int16_t> input_;
  std::vector<int16_t> tail_;
  std::vector<int16_t> output_;
  int position_ = 0;
};

}  // namespace gbastudio

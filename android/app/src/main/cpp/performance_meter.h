#pragma once
// Readings for the launcher's performance meter (MeterView.java), one per second: frames shown, the longest
// frame of that second and its number. Counted at each Present, so the meter shows what the player sees.
// The GPU share is -1: DXVK does not time the GPU here, and the meter then leaves it out.
#include <chrono>
#include <cstdint>
#include <mutex>

class PerformanceMeter {
public:
    struct Reading { float fps = 0, worstMs = 0, gpuPercent = -1, number = 0; };

    void frame() {
        const auto now = std::chrono::steady_clock::now();
        std::lock_guard<std::mutex> lock(mutex_);
        if (frames_ == 0 && last_ == std::chrono::steady_clock::time_point{}) { start_ = last_ = now; return; }
        const auto gap = now - last_;
        last_ = now;
        if (gap > worst_) worst_ = gap;
        ++frames_;
        const auto elapsed = now - start_;
        if (elapsed < std::chrono::seconds(1)) return;
        const float seconds = std::chrono::duration<float>(elapsed).count();
        reading_.fps = float(frames_) / seconds;
        reading_.worstMs = std::chrono::duration<float, std::milli>(worst_).count();
        reading_.number += 1;
        frames_ = 0;
        worst_ = {};
        start_ = now;
    }

    Reading reading() {
        std::lock_guard<std::mutex> lock(mutex_);
        return reading_;
    }

private:
    std::mutex mutex_;
    std::chrono::steady_clock::time_point start_{}, last_{};
    std::chrono::steady_clock::duration worst_{};
    unsigned frames_ = 0;
    Reading reading_;
};

inline PerformanceMeter performanceMeter;

#pragma once
#include <array>
#include <algorithm>
#include <cstdint>
struct AndroidRenderMode {uint32_t width,height;};
inline std::array<AndroidRenderMode,6> androidRenderModes(uint32_t width,uint32_t height,uint32_t initialWidth,uint32_t initialHeight) {
    // Native and supersampling steps (the height decides; the width keeps the aspect ratio).
    auto scaled=[&](uint32_t percent){uint32_t h=(height*percent/100u)&~1u;
        uint32_t w=height?static_cast<uint32_t>((uint64_t(h)*width/height+1)&~1ull):0;
        return AndroidRenderMode{std::max(320u,w),std::max(240u,h)};};
    return {AndroidRenderMode{width,height},scaled(117),scaled(125),scaled(133),
        AndroidRenderMode{1280,720},AndroidRenderMode{initialWidth,initialHeight}};
}

// Bloodframe's independent MAKO-FG V1.34 package reader (MIT).
#pragma once
#include "sha256.hpp"
#include <array>
#include <bit>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <stdexcept>
#include <vector>

namespace Bloodframe::Mako {
struct Model {
    std::array<float, 211> weights{};
    std::vector<uint32_t> transport;
};
inline std::vector<uint8_t> readFile(const std::filesystem::path& path, size_t limit) {
    std::ifstream f(path, std::ios::binary | std::ios::ate);
    const auto size = f.tellg();
    if (!f || size <= 0 || uint64_t(size) > limit)
        throw std::runtime_error("MAKO-FG: missing or oversized file: " + path.string());
    std::vector<uint8_t> data(static_cast<size_t>(size));
    f.seekg(0);
    if (!f.read(reinterpret_cast<char*>(data.data()), size))
        throw std::runtime_error("MAKO-FG: truncated file");
    return data;
}
inline Model readModel(const std::filesystem::path& directory) {
    // Exact released two-layer mixture head. Reject other versions rather than guessing layouts.
    const auto bytes = readFile(directory / "weights.bin", 914);
    size_t offset = 0;
    auto take = [&](size_t count) {
        if (count > bytes.size() - offset) throw std::runtime_error("MAKO-FG: truncated weights");
        const auto* result = bytes.data() + offset;
        offset += count;
        return result;
    };
    auto u32 = [&]() {
        const auto* p = take(4);
        return uint32_t(p[0]) | (uint32_t(p[1]) << 8) | (uint32_t(p[2]) << 16) | (uint32_t(p[3]) << 24);
    };
    if (std::memcmp(take(8), "MFGTVQ\0\0", 8) != 0 || u32() != 2)
        throw std::runtime_error("MAKO-FG: unsupported weight format");
    Model model;
    size_t weight = 0;
    for (int layer = 0; layer < 2; ++layer) {
        const char* name = layer == 0 ? "mixture.0" : "mixture.2";
        if (u32() != 9 || std::memcmp(take(9), name, 9) != 0)
            throw std::runtime_error("MAKO-FG: unsupported layer name");
        const uint32_t inputs = layer == 0 ? 22 : 8, outputs = layer == 0 ? 8 : 3;
        if (u32() != inputs || u32() != outputs || u32() != 1 || u32() != uint32_t(layer == 0))
            throw std::runtime_error("MAKO-FG: unsupported layer shape");
        for (uint32_t i = 0; i < inputs * outputs + outputs; ++i) {
            const float value = std::bit_cast<float>(u32());
            if (!std::isfinite(value)) throw std::runtime_error("MAKO-FG: nonfinite weights");
            model.weights.at(weight++) = value;
        }
    }
    if (offset != bytes.size() || weight != model.weights.size())
        throw std::runtime_error("MAKO-FG: unexpected weight payload");
    if (sha256(bytes) != "0169b959f5d09789fb920bd5c0fbade8df560afdf1f9b580d01770bdb0b4f85f")
        throw std::runtime_error("MAKO-FG: weights differ from the supported V1.34 release");
    const auto shader = readFile(directory / "transport.spv", 1u << 20);
    if (shader.size() < 20 || shader.size() % 4) throw std::runtime_error("MAKO-FG: invalid transport SPIR-V");
    model.transport.resize(shader.size() / 4);
    std::memcpy(model.transport.data(), shader.data(), shader.size());
    if (model.transport[0] != 0x07230203) throw std::runtime_error("MAKO-FG: invalid SPIR-V magic");
    if (sha256(shader) != "e3538ff85fec5c4d2adb45964419e7960cb90456b2315fff26456d0506c94f9c")
        throw std::runtime_error("MAKO-FG: transport differs from the supported V1.34 shader ABI");
    return model;
}
} // namespace Bloodframe::Mako

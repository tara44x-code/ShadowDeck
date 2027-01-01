#pragma once

#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

/// The user's own Lossless.dll, which is only ever read.
class Shaders {
public:
    /// @throws std::runtime_error when the file is not usable
    explicit Shaders(const std::string& path);

    /// @returns SPIR-V for one of the engine's shader names
    /// @throws std::runtime_error when it cannot be translated
    [[nodiscard]] std::vector<uint8_t> get(const std::string& name) const;
private:
    std::unordered_map<uint32_t, std::vector<uint8_t>> resources;
};

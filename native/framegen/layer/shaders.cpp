#include "shaders.hpp"

#include "../dxbc/dxbc/dxbc_modinfo.h"
#include "../dxbc/dxbc/dxbc_module.h"
#include "../dxbc/dxbc/dxbc_reader.h"

#include <spirv/unified1/spirv.hpp>

#include <algorithm>
#include <cstring>
#include <fstream>
#include <iterator>
#include <map>
#include <stdexcept>

namespace {
    // Resource numbers as in lsfg-vk 1.0.0, of the lighter "performance" model of LSFG 3.1.
    const std::unordered_map<std::string, uint32_t> NUMBERS{{
        { "p_mipmaps", 255 },
        { "p_alpha[0]", 290 }, { "p_alpha[1]", 291 }, { "p_alpha[2]", 292 }, { "p_alpha[3]", 293 },
        { "p_beta[0]", 298 }, { "p_beta[1]", 299 }, { "p_beta[2]", 300 }, { "p_beta[3]", 301 }, { "p_beta[4]", 302 },
        { "p_gamma[0]", 280 }, { "p_gamma[1]", 282 }, { "p_gamma[2]", 283 }, { "p_gamma[3]", 284 }, { "p_gamma[4]", 285 },
        { "p_delta[0]", 280 }, { "p_delta[1]", 286 }, { "p_delta[2]", 287 }, { "p_delta[3]", 288 }, { "p_delta[4]", 289 },
        { "p_delta[5]", 281 }, { "p_delta[6]", 294 }, { "p_delta[7]", 295 }, { "p_delta[8]", 296 }, { "p_delta[9]", 297 },
        { "p_generate", 256 },
    }};

    /// Just enough of the format of Windows programs to reach their raw resources. Every read is checked.
    class Dll {
    public:
        explicit Dll(std::vector<uint8_t> content) : bytes(std::move(content)) {
            if (u16(0) != 0x5A4D) throw std::runtime_error("Lossless.dll is not a Windows library");
            const uint32_t header = u32(0x3C);
            if (u32(header) != 0x00004550) throw std::runtime_error("Lossless.dll is not a Windows library");
            const uint16_t sectionCount = u16(header + 6), optionalSize = u16(header + 20);
            const uint32_t optional = header + 24;
            const uint16_t kind = u16(optional);
            if (kind != 0x10B && kind != 0x20B) throw std::runtime_error("Lossless.dll has an unknown format");
            const uint32_t directories = optional + (kind == 0x20B ? 112 : 96);
            const uint32_t resourceAddress = u32(directories + 2 * 8);
            if (!resourceAddress) throw std::runtime_error("Lossless.dll has no resources");

            for (uint32_t i = 0; i < sectionCount; i++) {
                const uint32_t at = optional + optionalSize + i * 40;
                sections.push_back({ u32(at + 12), std::max(u32(at + 8), u32(at + 16)), u32(at + 16), u32(at + 20) });
            }
            root = offset(resourceAddress);
        }

        /// Raw data (type 10) by number, in the first language there is.
        void collect(std::unordered_map<uint32_t, std::vector<uint8_t>>& result) const {
            for (const auto& [type, typeAt] : entries(root)) {
                if (type != 10 || !(typeAt & 0x80000000)) continue;
                for (const auto& [number, nameAt] : entries(root + (typeAt & 0x7FFFFFFF))) {
                    if (!(nameAt & 0x80000000)) continue;
                    const auto languages = entries(root + (nameAt & 0x7FFFFFFF));
                    if (languages.empty() || (languages[0].second & 0x80000000)) continue;
                    const uint64_t data = uint64_t(root) + languages[0].second;
                    const uint32_t from = offset(u32(data)), size = u32(data + 4);
                    if (uint64_t(from) + size > bytes.size()) throw std::runtime_error("Lossless.dll is incomplete");
                    result[number].assign(bytes.begin() + from, bytes.begin() + from + size);
                }
            }
        }
    private:
        struct Section { uint32_t address, span, size, file; };
        std::vector<uint8_t> bytes;
        std::vector<Section> sections;
        uint32_t root{};

        template<typename T>
        [[nodiscard]] T read(uint64_t at) const {
            if (at + sizeof(T) > bytes.size()) throw std::runtime_error("Lossless.dll is incomplete");
            T value;
            std::memcpy(&value, bytes.data() + at, sizeof(T));
            return value;
        }
        [[nodiscard]] uint16_t u16(uint64_t at) const { return read<uint16_t>(at); }
        [[nodiscard]] uint32_t u32(uint64_t at) const { return read<uint32_t>(at); }

        [[nodiscard]] uint32_t offset(uint32_t address) const {
            for (const auto& section : sections)
                if (address >= section.address && address - section.address < section.size)
                    return address - section.address + section.file;
            throw std::runtime_error("Lossless.dll is incomplete");
        }

        [[nodiscard]] std::vector<std::pair<uint32_t, uint32_t>> entries(uint64_t directory) const {
            const uint32_t named = u16(directory + 12), numbered = u16(directory + 14);
            std::vector<std::pair<uint32_t, uint32_t>> result;
            for (uint32_t i = named; i < named + numbered; i++)
                result.emplace_back(u32(directory + 16 + i * 8ULL), u32(directory + 20 + i * 8ULL));
            return result;
        }
    };
}

Shaders::Shaders(const std::string& path) {
    std::ifstream file(path, std::ios::binary);
    if (!file) throw std::runtime_error("Lossless.dll cannot be opened");
    std::vector<uint8_t> content((std::istreambuf_iterator<char>(file)), std::istreambuf_iterator<char>());

    std::unordered_map<uint32_t, std::vector<uint8_t>> all;
    Dll(std::move(content)).collect(all);
    for (const auto& [name, number] : NUMBERS) {
        auto it = all.find(number);
        if (it == all.end() || it->second.size() < 32 || std::memcmp(it->second.data(), "DXBC", 4) != 0)
            throw std::runtime_error("This version of Lossless.dll does not contain the expected shaders (" + std::to_string(number) + ")");
        this->resources[number] = it->second;
    }
}

std::vector<uint8_t> Shaders::get(const std::string& name) const {
    const auto number = NUMBERS.find(name);
    if (number == NUMBERS.end()) throw std::runtime_error("Unknown shader " + name);
    const auto& bytecode = this->resources.at(number->second);

    dxvk::SpirvCodeBuffer code;
    try {
        dxvk::DxbcReader reader(reinterpret_cast<const char*>(bytecode.data()), bytecode.size());
        dxvk::DxbcModule module(reader);
        const dxvk::DxbcModuleInfo info{};
        code = module.compile(info, "CS");
    } catch (const dxvk::DxvkError& e) { // not a std::exception
        throw std::runtime_error("Shader " + name + " cannot be translated: " + e.message());
    }

    // DXVK numbers bindings by kind and register: constants, samplers, textures, writable textures. The engine expects
    // them counted through from 0 in the same order.
    std::map<uint32_t, uint32_t> bindings; // DXVK's number -> where it stands in the code
    for (auto ins : code) {
        if (ins.opCode() == spv::OpDecorate && ins.arg(2) == spv::DecorationBinding)
            bindings[ins.arg(3)] = ins.offset() + 3;
        if (ins.opCode() == spv::OpFunction) break;
    }
    uint32_t next = 0;
    for (const auto& [_, at] : bindings) code.data()[at] = next++;

    std::vector<uint8_t> result(code.size());
    std::memcpy(result.data(), code.data(), code.size());
    return result;
}

#pragma once

#include <cstdint>
#include <string>

/// What the app gets to know: a small file it has mapped as well, and a line of text when something went wrong.
namespace Report {

    enum class State : uint32_t { Waiting = 0, Working = 1, Failed = 2, Preparing = 3 };

    /// Everything little endian, as both sides run on the same processor. Also in FrameGenState.java.
    struct Shared {
        uint32_t magic;
        uint32_t state;
        uint64_t realFrames;
        uint64_t generatedFrames;
    };

    constexpr uint32_t MAGIC = 0x31474653; // "SFG1"

    /// Folder from SHADOWDECK_FG_DIR. Without it nothing is reported, and everything else works the same.
    void open();

    void countReal();
    void countGenerated();
    void preparing();
    void working();

    /// The first reason is the one that counts; later ones follow from it.
    void failed(const std::string& reason);

}

#pragma once

#include "core/commandbuffer.hpp"
#include "core/image.hpp"
#include "shaders/alpha.hpp"
#include "shaders/beta.hpp"
#include "shaders/delta.hpp"
#include "shaders/gamma.hpp"
#include "shaders/generate.hpp"
#include "shaders/mipmaps.hpp"
#include "common/utils.hpp"

#include <vulkan/vulkan_core.h>

#include <array>
#include <cstdint>
#include <vector>

namespace LSFG_3_1P {

    using namespace LSFG;

    class Context {
    public:
        ///
        /// Create a context.
        ///
        /// @param vk The Vulkan instance to use.
        /// @param in0 Holds frames 0, 2, 4...
        /// @param in1 Holds frames 1, 3, 5...
        /// @param outN Receive the frames in between.
        ///
        /// @throws LSFG::vulkan_error if the context fails to initialize.
        ///
        Context(Vulkan& vk, Core::Image in0, Core::Image in1, std::vector<Core::Image> outN);

        ///
        /// Record everything one new frame needs. The frame has to be in its image, in layout GENERAL, and be visible
        /// to compute shaders. Afterwards the output images are in layout GENERAL.
        ///
        void record(const Core::CommandBuffer& buf);
    private:
        Core::Image inImg_0, inImg_1; // inImg_0 is next when fc % 2 == 0
        uint64_t generationCount;
        uint64_t frameIdx{0};

        Shaders::Mipmaps mipmaps;
        std::array<Shaders::Alpha, 7> alpha;
        Shaders::Beta beta;
        std::array<Shaders::Gamma, 7> gamma;
        std::array<Shaders::Delta, 3> delta;
        Shaders::Generate generate;
    };

}

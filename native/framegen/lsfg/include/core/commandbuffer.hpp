#pragma once

#include <vulkan/vulkan_core.h>

#include <cstdint>

namespace LSFG::Core {

    ///
    /// The game's layer records and submits; the engine only adds its work to what is being recorded.
    ///
    class CommandBuffer {
    public:
        explicit CommandBuffer(VkCommandBuffer handle) noexcept : commandBuffer(handle) {}

        void dispatch(uint32_t x, uint32_t y, uint32_t z) const;

        [[nodiscard]] VkCommandBuffer handle() const { return this->commandBuffer; }
    private:
        VkCommandBuffer commandBuffer;
    };

}

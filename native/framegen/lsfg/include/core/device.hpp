#pragma once

#include <vulkan/vulkan_core.h>

namespace LSFG::Core {

    ///
    /// The device the game itself has created. lsfg-vk 1.0 opened a second instance and device next to it and shared
    /// memory and semaphores between both; on phones and tablets that is what fails, so here there is only one.
    ///
    class Device {
    public:
        Device() noexcept = default;
        Device(VkPhysicalDevice physicalDevice, VkDevice device) noexcept
            : device(device), physicalDevice(physicalDevice) {}

        [[nodiscard]] VkDevice handle() const { return this->device; }
        [[nodiscard]] VkPhysicalDevice getPhysicalDevice() const { return this->physicalDevice; }

        /// Stands in where a shader gets no image, so that the driver needs no support for empty descriptors.
        void setBlankView(VkImageView view) { this->blankView = view; }
        [[nodiscard]] VkImageView getBlankView() const { return this->blankView; }
    private:
        VkDevice device{};
        VkPhysicalDevice physicalDevice{};
        VkImageView blankView{};
    };

}

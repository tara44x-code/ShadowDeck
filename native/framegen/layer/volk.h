#pragma once

// The engine of lsfg-vk calls Vulkan through volk's names. Here they lead to the next layer or the driver, on the
// game's own device, and never back into the loader.

#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>

#define SHADOWDECK_DEVICE_FUNCTIONS(X) \
    X(AcquireNextImageKHR) \
    X(AllocateCommandBuffers) \
    X(AllocateDescriptorSets) \
    X(AllocateMemory) \
    X(BeginCommandBuffer) \
    X(BindBufferMemory) \
    X(BindImageMemory) \
    X(CmdBindDescriptorSets) \
    X(CmdBindPipeline) \
    X(CmdBlitImage) \
    X(CmdClearColorImage) \
    X(CmdDispatch) \
    X(CmdPipelineBarrier) \
    X(CreateBuffer) \
    X(CreateCommandPool) \
    X(CreateComputePipelines) \
    X(CreateDescriptorPool) \
    X(CreateDescriptorSetLayout) \
    X(CreateFence) \
    X(CreateImage) \
    X(CreateImageView) \
    X(CreatePipelineLayout) \
    X(CreateSampler) \
    X(CreateSemaphore) \
    X(CreateShaderModule) \
    X(CreateSwapchainKHR) \
    X(DestroyBuffer) \
    X(DestroyCommandPool) \
    X(DestroyDescriptorPool) \
    X(DestroyDescriptorSetLayout) \
    X(DestroyDevice) \
    X(DestroyFence) \
    X(DestroyImage) \
    X(DestroyImageView) \
    X(DestroyPipeline) \
    X(DestroyPipelineLayout) \
    X(DestroySampler) \
    X(DestroySemaphore) \
    X(DestroyShaderModule) \
    X(DestroySwapchainKHR) \
    X(EndCommandBuffer) \
    X(FreeDescriptorSets) \
    X(FreeMemory) \
    X(GetBufferMemoryRequirements) \
    X(GetDeviceQueue) \
    X(GetImageMemoryRequirements) \
    X(GetSwapchainImagesKHR) \
    X(MapMemory) \
    X(QueuePresentKHR) \
    X(QueueSubmit) \
    X(ResetCommandBuffer) \
    X(ResetFences) \
    X(UnmapMemory) \
    X(UpdateDescriptorSets) \
    X(WaitForFences)

#define SHADOWDECK_DECLARE(name) extern PFN_vk##name vk##name;
SHADOWDECK_DEVICE_FUNCTIONS(SHADOWDECK_DECLARE)
#undef SHADOWDECK_DECLARE

extern PFN_vkGetPhysicalDeviceMemoryProperties vkGetPhysicalDeviceMemoryProperties;

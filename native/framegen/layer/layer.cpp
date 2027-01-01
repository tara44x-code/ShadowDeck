// The layer itself: it stands between a game and the driver, and shows one generated frame before each real one.
// Written for ShadowDeck around the engine of lsfg-vk 1.0.0 (MIT). Two rules shape it: the engine runs on the game's
// own device and queue, and whatever goes wrong here, the game gets exactly the calls it would have made without it.

#include "volk.h"
#include <vulkan/vk_layer.h>

#include "report.hpp"
#include "shaders.hpp"

#include "common/utils.hpp"
#include "core/commandbuffer.hpp"
#include "core/image.hpp"
#include "v3_1p/context.hpp"

#include <algorithm>
#include <array>
#include <cctype>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <mutex>
#include <optional>
#include <stdexcept>
#include <string>
#include <unordered_map>
#include <vector>

#define SHADOWDECK_DEFINE(name) PFN_vk##name vk##name{};
SHADOWDECK_DEVICE_FUNCTIONS(SHADOWDECK_DEFINE)
#undef SHADOWDECK_DEFINE
PFN_vkGetPhysicalDeviceMemoryProperties vkGetPhysicalDeviceMemoryProperties{};

namespace {
    constexpr uint64_t SECOND = 1000000000ULL;
    constexpr size_t SLOTS = 4;
    /// The engine compares three frames; what it makes before it has seen them is noise.
    constexpr uint64_t WARM_UP = 3;

    PFN_vkSetDeviceLoaderData setLoaderData{};

    void check(VkResult result, const char* what) {
        if (result != VK_SUCCESS) throw std::runtime_error(std::string(what) + " failed (" + std::to_string(result) + ")");
    }

    struct Instance {
        VkInstance handle{};
        PFN_vkGetInstanceProcAddr next{};

        template<typename T>
        T get(const char* name) const { return reinterpret_cast<T>(next(handle, name)); }
    };

    // --- what belongs to one swapchain ---------------------------------------------------------------------------

    struct Engine;

    class Chain {
    public:
        Chain(std::shared_ptr<Engine> engine, VkSwapchainKHR handle, VkExtent2D extent, VkFormat format, uint32_t family);
        ~Chain();
        Chain(const Chain&) = delete;
        Chain& operator=(const Chain&) = delete;

        VkResult present(VkQueue queue, const VkPresentInfoKHR& info);

        [[nodiscard]] uint32_t queueFamily() const { return family; }
        bool broken{false};
    private:
        struct Slot {
            VkCommandBuffer commands{};
            VkFence fence{};
            VkSemaphore acquired{};
            bool pending{false};
        };

        std::shared_ptr<Engine> engine;
        VkDevice device;
        VkSwapchainKHR handle;
        VkExtent2D extent;
        uint32_t family;
        std::vector<VkImage> images;
        /// One per image: it can only come back from the screen once its last presentation has been waited for.
        std::vector<VkSemaphore> shown;
        VkCommandPool pool{};
        std::array<Slot, SLOTS> slots;
        std::array<LSFG::Core::Image, 2> frames;
        LSFG::Core::Image between;
        std::optional<LSFG_3_1P::Context> context;
        uint64_t count{0}, generated{0};

        void release();
        void copy(VkCommandBuffer commands, VkImage from, VkImageLayout fromLayout, VkImage to) const;
    };

    // --- what belongs to one device ------------------------------------------------------------------------------

    /// Shaders, pipelines and constants, shared by all swapchains of the game.
    struct Engine {
        LSFG::Vulkan vk;
        LSFG::Core::Image blank;
        bool blankReady{false};

        Engine(VkPhysicalDevice physicalDevice, VkDevice device, float flow, std::shared_ptr<Shaders> shaders)
            : vk{
                .device{physicalDevice, device},
                .descriptorPool{},
                .generationCount = 1,
                .flowScale = 1.0F / flow,
                .isHdr = false,
                .shaders{[shaders](const std::string& name) { return shaders->get(name); }},
                .resources{false, 1.0F / flow}
            } {
            this->blank = LSFG::Core::Image(vk.device, { 1, 1 }, VK_FORMAT_R8G8B8A8_UNORM,
                VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT);
            vk.device.setBlankView(this->blank.getView());
            vk.descriptorPool = LSFG::Core::DescriptorPool(vk.device);
        }
    };

    struct Device {
        VkDevice handle{};
        VkPhysicalDevice physicalDevice{};
        std::shared_ptr<Instance> instance;
        PFN_vkGetDeviceProcAddr next{};
        PFN_vkDestroyDevice destroyDevice{};
        PFN_vkCreateSwapchainKHR createSwapchain{};
        PFN_vkDestroySwapchainKHR destroySwapchain{};
        PFN_vkQueuePresentKHR present{};
        /// False when this device cannot or should not generate frames. Its calls are then only passed on.
        bool usable{false};
        uint32_t family{};
        std::unordered_map<VkQueue, uint32_t> queues;
        std::shared_ptr<Engine> engine;
        std::unordered_map<VkSwapchainKHR, std::shared_ptr<Chain>> chains;
    };

    std::mutex mutex;
    // Never destroyed: a game may still be drawing while the process is being taken down.
    auto& instances = *new std::unordered_map<void*, std::shared_ptr<Instance>>();
    auto& devices = *new std::unordered_map<void*, std::shared_ptr<Device>>();
    /// The engine calls one set of functions, so it serves one device at a time.
    VkDevice owner{};

    void* key(const void* handle) { return *static_cast<void* const*>(handle); }

    std::shared_ptr<Instance> findInstance(const void* handle) {
        const std::scoped_lock lock(mutex);
        auto it = instances.find(key(handle));
        return it != instances.end() ? it->second : nullptr;
    }

    std::shared_ptr<Device> findDevice(const void* handle) {
        const std::scoped_lock lock(mutex);
        auto it = devices.find(key(handle));
        return it != devices.end() ? it->second : nullptr;
    }

    // --- is this hardware supported ------------------------------------------------------------------------------

    /// @returns an empty text when it is, otherwise the reason
    std::string unsupported(const Instance& instance, VkPhysicalDevice physicalDevice) {
        const char* any = std::getenv("SHADOWDECK_FG_ANY"); // for tests on other hardware
        if (any && !std::strcmp(any, "1")) return "";

        auto properties = instance.get<PFN_vkGetPhysicalDeviceProperties2>("vkGetPhysicalDeviceProperties2");
        if (!properties) properties = instance.get<PFN_vkGetPhysicalDeviceProperties2>("vkGetPhysicalDeviceProperties2KHR");
        if (!properties) return "The game uses a version of Vulkan that is too old";
        VkPhysicalDeviceDriverProperties driver{ .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES };
        VkPhysicalDeviceProperties2 all{ .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, .pNext = &driver };
        properties(physicalDevice, &all);

        const std::string name = all.properties.deviceName;
        if (driver.driverID != VK_DRIVER_ID_MESA_TURNIP) return "Only the Turnip driver is supported, this is " + name;
        // "Turnip Adreno (TM) 830". Names without such a number belong to newer series.
        const size_t at = name.find("Adreno");
        for (size_t i = at == std::string::npos ? name.size() : at; i + 2 < name.size(); i++) {
            if (!std::isdigit(static_cast<unsigned char>(name[i]))) continue;
            if (std::atoi(name.c_str() + i) < 700) return "Adreno 700 or newer is needed, this is " + name;
            break;
        }
        return "";
    }

    // --- features the engine's shaders need ----------------------------------------------------------------------

    /// Switches features on in the game's own list for the duration of one call.
    class Features {
    public:
        explicit Features(const VkDeviceCreateInfo& original) : info(original) {}
        ~Features() { for (auto& [place, value] : former) *place = value; }
        Features(const Features&) = delete;
        Features& operator=(const Features&) = delete;

        /// @returns false when the hardware lacks one of them
        bool add(const Instance& instance, VkPhysicalDevice physicalDevice) {
            auto query = instance.get<PFN_vkGetPhysicalDeviceFeatures2>("vkGetPhysicalDeviceFeatures2");
            if (!query) query = instance.get<PFN_vkGetPhysicalDeviceFeatures2>("vkGetPhysicalDeviceFeatures2KHR");
            if (!query) return false;
            VkPhysicalDeviceVulkanMemoryModelFeatures model{ .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_MEMORY_MODEL_FEATURES };
            VkPhysicalDeviceFeatures2 has{ .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, .pNext = &model };
            query(physicalDevice, &has);
            if (!model.vulkanMemoryModel || !has.features.shaderStorageImageWriteWithoutFormat) return false;

            VkPhysicalDeviceFeatures* core = nullptr;
            bool hasModel = false;
            for (auto* entry = static_cast<VkBaseOutStructure*>(const_cast<void*>(info.pNext)); entry; entry = entry->pNext) {
                if (entry->sType == VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2)
                    core = &reinterpret_cast<VkPhysicalDeviceFeatures2*>(entry)->features;
                else if (entry->sType == VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES) {
                    set(reinterpret_cast<VkPhysicalDeviceVulkan12Features*>(entry)->vulkanMemoryModel);
                    hasModel = true;
                }
                else if (entry->sType == VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_MEMORY_MODEL_FEATURES) {
                    set(reinterpret_cast<VkPhysicalDeviceVulkanMemoryModelFeatures*>(entry)->vulkanMemoryModel);
                    hasModel = true;
                }
            }
            if (!core) {
                if (info.pEnabledFeatures) own = *info.pEnabledFeatures;
                info.pEnabledFeatures = &own;
                core = &own;
            }
            set(core->shaderStorageImageWriteWithoutFormat);
            if (has.features.shaderStorageImageReadWithoutFormat) set(core->shaderStorageImageReadWithoutFormat);
            if (has.features.shaderImageGatherExtended) set(core->shaderImageGatherExtended);
            if (!hasModel) {
                addedModel.pNext = const_cast<void*>(info.pNext);
                info.pNext = &addedModel;
            }
            return true;
        }

        VkDeviceCreateInfo info;
    private:
        std::vector<std::pair<VkBool32*, VkBool32>> former;
        VkPhysicalDeviceFeatures own{};
        VkPhysicalDeviceVulkanMemoryModelFeatures addedModel{
            .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_MEMORY_MODEL_FEATURES, .vulkanMemoryModel = VK_TRUE };

        void set(VkBool32& feature) {
            if (feature) return;
            former.emplace_back(&feature, feature);
            feature = VK_TRUE;
        }
    };

    // --- one swapchain -------------------------------------------------------------------------------------------

    void change(VkCommandBuffer commands, VkImage image, VkImageLayout from, VkImageLayout to,
            VkPipelineStageFlags fromStage, VkAccessFlags fromAccess, VkPipelineStageFlags toStage, VkAccessFlags toAccess) {
        const VkImageMemoryBarrier barrier{
            .sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER,
            .srcAccessMask = fromAccess,
            .dstAccessMask = toAccess,
            .oldLayout = from,
            .newLayout = to,
            .srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED,
            .dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED,
            .image = image,
            .subresourceRange = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 }
        };
        vkCmdPipelineBarrier(commands, fromStage, toStage, 0, 0, nullptr, 0, nullptr, 1, &barrier);
    }

    Chain::Chain(std::shared_ptr<Engine> engine, VkSwapchainKHR handle, VkExtent2D extent, VkFormat format, uint32_t family)
            : engine(std::move(engine)), device(this->engine->vk.device.handle()), handle(handle), extent(extent), family(family) {
        try {
            uint32_t size{};
            check(vkGetSwapchainImagesKHR(device, handle, &size, nullptr), "Reading the swapchain");
            images.resize(size);
            check(vkGetSwapchainImagesKHR(device, handle, &size, images.data()), "Reading the swapchain");

            const VkCommandPoolCreateInfo poolInfo{
                .sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO,
                .flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT,
                .queueFamilyIndex = family
            };
            check(vkCreateCommandPool(device, &poolInfo, nullptr, &pool), "Creating a command pool");
            const VkSemaphoreCreateInfo semaphoreInfo{ .sType = VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO };
            const VkFenceCreateInfo fenceInfo{ .sType = VK_STRUCTURE_TYPE_FENCE_CREATE_INFO };
            for (auto& slot : slots) {
                const VkCommandBufferAllocateInfo commandsInfo{
                    .sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,
                    .commandPool = pool,
                    .level = VK_COMMAND_BUFFER_LEVEL_PRIMARY,
                    .commandBufferCount = 1
                };
                check(vkAllocateCommandBuffers(device, &commandsInfo, &slot.commands), "Creating a command buffer");
                check(setLoaderData(device, slot.commands), "Creating a command buffer");
                check(vkCreateFence(device, &fenceInfo, nullptr, &slot.fence), "Creating a fence");
                check(vkCreateSemaphore(device, &semaphoreInfo, nullptr, &slot.acquired), "Creating a semaphore");
            }
            shown.resize(images.size());
            for (auto& semaphore : shown) check(vkCreateSemaphore(device, &semaphoreInfo, nullptr, &semaphore), "Creating a semaphore");

            auto& vk = this->engine->vk;
            constexpr VkImageUsageFlags usage = VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
            for (auto& frame : frames) frame = LSFG::Core::Image(vk.device, extent, format, usage | VK_IMAGE_USAGE_TRANSFER_DST_BIT);
            between = LSFG::Core::Image(vk.device, extent, format, usage | VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
            context.emplace(vk, frames[0], frames[1], std::vector<LSFG::Core::Image>{ between });
        }
        catch (...) {
            release();
            throw;
        }
    }

    Chain::~Chain() {
        release();
    }

    void Chain::release() {
        for (auto& slot : slots) {
            // Without an end, a hung graphics chip would take the game with it.
            if (slot.pending) vkWaitForFences(device, 1, &slot.fence, VK_TRUE, 2 * SECOND);
            if (slot.fence) vkDestroyFence(device, slot.fence, nullptr);
            if (slot.acquired) vkDestroySemaphore(device, slot.acquired, nullptr);
            slot = {};
        }
        context.reset();
        for (auto& semaphore : shown) if (semaphore) vkDestroySemaphore(device, semaphore, nullptr);
        shown.clear();
        if (pool) vkDestroyCommandPool(device, pool, nullptr);
        pool = {};
    }

    void Chain::copy(VkCommandBuffer commands, VkImage from, VkImageLayout fromLayout, VkImage to) const {
        const VkOffset3D end{ static_cast<int32_t>(extent.width), static_cast<int32_t>(extent.height), 1 };
        const VkImageBlit region{
            .srcSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 },
            .srcOffsets = { {}, end },
            .dstSubresource = { VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1 },
            .dstOffsets = { {}, end }
        };
        vkCmdBlitImage(commands, from, fromLayout, to, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region, VK_FILTER_NEAREST);
    }

    VkResult Chain::present(VkQueue queue, const VkPresentInfoKHR& info) {
        const uint32_t real = info.pImageIndices[0];
        if (broken || real >= images.size()) return vkQueuePresentKHR(queue, &info);
        auto& slot = slots[count % SLOTS];

        // Everything up to the submission leaves the game's image and semaphores alone, so that any failure here ends
        // in the very call the game has made.
        bool generates = count >= WARM_UP;
        uint32_t extra{};
        try {
            if (slot.pending) {
                check(vkWaitForFences(device, 1, &slot.fence, VK_TRUE, SECOND), "Waiting for the graphics chip");
                check(vkResetFences(device, 1, &slot.fence), "Resetting a fence");
                slot.pending = false;
            }
            if (generates) {
                const VkResult result = vkAcquireNextImageKHR(device, handle, SECOND / 20, slot.acquired, VK_NULL_HANDLE, &extra);
                if (result == VK_TIMEOUT || result == VK_NOT_READY) generates = false; // this once
                else if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_ERROR_SURFACE_LOST_KHR) return vkQueuePresentKHR(queue, &info);
                else if (result != VK_SUBOPTIMAL_KHR) check(result, "Getting an image of the swapchain");
            }

            const VkCommandBuffer commands = slot.commands;
            check(vkResetCommandBuffer(commands, 0), "Resetting a command buffer");
            const VkCommandBufferBeginInfo begin{
                .sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO,
                .flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT
            };
            check(vkBeginCommandBuffer(commands, &begin), "Recording");

            constexpr VkPipelineStageFlags TRANSFER = VK_PIPELINE_STAGE_TRANSFER_BIT, COMPUTE = VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT;
            constexpr VkImageLayout PRESENT = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, SOURCE = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                TARGET = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, GENERAL = VK_IMAGE_LAYOUT_GENERAL;

            // The frame before this one may still be in work.
            const VkMemoryBarrier all{
                .sType = VK_STRUCTURE_TYPE_MEMORY_BARRIER,
                .srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT | VK_ACCESS_TRANSFER_WRITE_BIT,
                .dstAccessMask = VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT | VK_ACCESS_TRANSFER_READ_BIT | VK_ACCESS_TRANSFER_WRITE_BIT
            };
            vkCmdPipelineBarrier(commands, TRANSFER | COMPUTE, TRANSFER | COMPUTE, 0, 1, &all, 0, nullptr, 0, nullptr);

            if (!engine->blankReady) {
                change(commands, engine->blank.handle(), VK_IMAGE_LAYOUT_UNDEFINED, TARGET, TRANSFER, 0, TRANSFER, VK_ACCESS_TRANSFER_WRITE_BIT);
                const VkClearColorValue nothing{};
                const VkImageSubresourceRange range{ VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1 };
                vkCmdClearColorImage(commands, engine->blank.handle(), TARGET, &nothing, 1, &range);
                change(commands, engine->blank.handle(), TARGET, GENERAL, TRANSFER, VK_ACCESS_TRANSFER_WRITE_BIT, COMPUTE, VK_ACCESS_SHADER_READ_BIT);
            }

            auto& frame = frames[count % 2];
            change(commands, images[real], PRESENT, SOURCE, TRANSFER, 0, TRANSFER, VK_ACCESS_TRANSFER_READ_BIT);
            change(commands, frame.handle(), VK_IMAGE_LAYOUT_UNDEFINED, TARGET, TRANSFER | COMPUTE, 0, TRANSFER, VK_ACCESS_TRANSFER_WRITE_BIT);
            copy(commands, images[real], SOURCE, frame.handle());
            change(commands, images[real], SOURCE, PRESENT, TRANSFER, 0, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0);
            change(commands, frame.handle(), TARGET, GENERAL, TRANSFER, VK_ACCESS_TRANSFER_WRITE_BIT, COMPUTE, VK_ACCESS_SHADER_READ_BIT);
            frame.setLayout(GENERAL);

            context->record(LSFG::Core::CommandBuffer(commands));

            if (generates) {
                change(commands, between.handle(), GENERAL, SOURCE, COMPUTE, VK_ACCESS_SHADER_WRITE_BIT, TRANSFER, VK_ACCESS_TRANSFER_READ_BIT);
                between.setLayout(SOURCE);
                change(commands, images[extra], VK_IMAGE_LAYOUT_UNDEFINED, TARGET, TRANSFER, 0, TRANSFER, VK_ACCESS_TRANSFER_WRITE_BIT);
                copy(commands, between.handle(), SOURCE, images[extra]);
                change(commands, images[extra], TARGET, PRESENT, TRANSFER, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0);
            }
            check(vkEndCommandBuffer(commands), "Recording");

            std::vector<VkSemaphore> waits(info.pWaitSemaphores, info.pWaitSemaphores + info.waitSemaphoreCount);
            if (generates) waits.push_back(slot.acquired);
            const std::vector<VkPipelineStageFlags> stages(waits.size(), TRANSFER);
            const std::array<VkSemaphore, 2> signals{ shown[real], generates ? shown[extra] : VK_NULL_HANDLE };
            const VkSubmitInfo submit{
                .sType = VK_STRUCTURE_TYPE_SUBMIT_INFO,
                .waitSemaphoreCount = static_cast<uint32_t>(waits.size()),
                .pWaitSemaphores = waits.data(),
                .pWaitDstStageMask = stages.data(),
                .commandBufferCount = 1,
                .pCommandBuffers = &commands,
                .signalSemaphoreCount = generates ? 2U : 1U,
                .pSignalSemaphores = signals.data()
            };
            check(vkQueueSubmit(queue, 1, &submit, slot.fence), "Handing work to the graphics chip");
            slot.pending = true;
            engine->blankReady = true;
        }
        catch (const std::exception& e) {
            broken = true;
            Report::failed(e.what());
            return vkQueuePresentKHR(queue, &info);
        }
        count++;

        if (generates) {
            const VkPresentInfoKHR first{
                .sType = VK_STRUCTURE_TYPE_PRESENT_INFO_KHR,
                .waitSemaphoreCount = 1,
                .pWaitSemaphores = &shown[extra],
                .swapchainCount = 1,
                .pSwapchains = &handle,
                .pImageIndices = &extra
            };
            const VkResult result = vkQueuePresentKHR(queue, &first);
            if (result == VK_SUCCESS || result == VK_SUBOPTIMAL_KHR) {
                Report::countGenerated();
                if (++generated == 10) Report::working();
            }
        }

        // What the game has attached (fences, identifiers) belongs to the frame the game has made.
        VkPresentInfoKHR second = info;
        second.waitSemaphoreCount = 1;
        second.pWaitSemaphores = &shown[real];
        return vkQueuePresentKHR(queue, &second);
    }

    // --- the calls of the game -----------------------------------------------------------------------------------

    template<typename Info>
    Info* findLink(const void* chain, VkStructureType type, VkLayerFunction function) {
        for (auto* entry = static_cast<Info*>(const_cast<void*>(chain)); entry; entry = static_cast<Info*>(const_cast<void*>(entry->pNext)))
            if (entry->sType == type && entry->function == function) return entry;
        return nullptr;
    }

    VKAPI_ATTR VkResult VKAPI_CALL createInstance(const VkInstanceCreateInfo* info, const VkAllocationCallbacks* allocator, VkInstance* result) {
        auto* link = findLink<VkLayerInstanceCreateInfo>(info->pNext, VK_STRUCTURE_TYPE_LOADER_INSTANCE_CREATE_INFO, VK_LAYER_LINK_INFO);
        if (!link) return VK_ERROR_INITIALIZATION_FAILED;
        const auto next = link->u.pLayerInfo->pfnNextGetInstanceProcAddr;
        link->u.pLayerInfo = link->u.pLayerInfo->pNext;
        const auto create = reinterpret_cast<PFN_vkCreateInstance>(next(nullptr, "vkCreateInstance"));
        if (!create) return VK_ERROR_INITIALIZATION_FAILED;
        const VkResult status = create(info, allocator, result);
        if (status != VK_SUCCESS) return status;

        auto instance = std::make_shared<Instance>();
        instance->handle = *result;
        instance->next = next;
        const std::scoped_lock lock(mutex);
        instances[key(*result)] = instance;
        return VK_SUCCESS;
    }

    VKAPI_ATTR void VKAPI_CALL destroyInstance(VkInstance handle, const VkAllocationCallbacks* allocator) {
        if (!handle) return;
        auto instance = findInstance(handle);
        if (!instance) return;
        const auto destroy = instance->get<PFN_vkDestroyInstance>("vkDestroyInstance");
        {
            const std::scoped_lock lock(mutex);
            instances.erase(key(handle));
        }
        destroy(handle, allocator);
    }

    VKAPI_ATTR VkResult VKAPI_CALL createDevice(VkPhysicalDevice physicalDevice, const VkDeviceCreateInfo* info, const VkAllocationCallbacks* allocator, VkDevice* result) {
        auto instance = findInstance(physicalDevice);
        auto* link = findLink<VkLayerDeviceCreateInfo>(info->pNext, VK_STRUCTURE_TYPE_LOADER_DEVICE_CREATE_INFO, VK_LAYER_LINK_INFO);
        auto* callback = findLink<VkLayerDeviceCreateInfo>(info->pNext, VK_STRUCTURE_TYPE_LOADER_DEVICE_CREATE_INFO, VK_LOADER_DATA_CALLBACK);
        if (!instance || !link) return VK_ERROR_INITIALIZATION_FAILED;
        const auto nextInstance = link->u.pLayerInfo->pfnNextGetInstanceProcAddr;
        const auto next = link->u.pLayerInfo->pfnNextGetDeviceProcAddr;
        auto* following = link->u.pLayerInfo->pNext;
        link->u.pLayerInfo = following;
        const auto create = reinterpret_cast<PFN_vkCreateDevice>(nextInstance(instance->handle, "vkCreateDevice"));
        if (!create) return VK_ERROR_INITIALIZATION_FAILED;

        std::string reason = callback ? unsupported(*instance, physicalDevice) : "The Vulkan loader is too old";
        VkResult status = VK_ERROR_INITIALIZATION_FAILED;
        if (reason.empty()) {
            Features features(*info);
            if (!features.add(*instance, physicalDevice)) reason = "The graphics driver lacks a feature that is needed";
            else {
                status = create(physicalDevice, &features.info, allocator, result);
                if (status != VK_SUCCESS) reason = "The graphics driver refused the extra features (" + std::to_string(status) + ")";
            }
        }
        if (status != VK_SUCCESS) {
            // Exactly what the game has asked for, as if this layer were not there.
            link->u.pLayerInfo = following;
            status = create(physicalDevice, info, allocator, result);
            if (status != VK_SUCCESS) return status;
        }

        auto device = std::make_shared<Device>();
        device->handle = *result;
        device->physicalDevice = physicalDevice;
        device->instance = instance;
        device->next = next;
        device->destroyDevice = reinterpret_cast<PFN_vkDestroyDevice>(next(*result, "vkDestroyDevice"));
        device->createSwapchain = reinterpret_cast<PFN_vkCreateSwapchainKHR>(next(*result, "vkCreateSwapchainKHR"));
        device->destroySwapchain = reinterpret_cast<PFN_vkDestroySwapchainKHR>(next(*result, "vkDestroySwapchainKHR"));
        device->present = reinterpret_cast<PFN_vkQueuePresentKHR>(next(*result, "vkQueuePresentKHR"));

        if (reason.empty()) {
            setLoaderData = callback->u.pfnSetDeviceLoaderData;
            const auto families = instance->get<PFN_vkGetPhysicalDeviceQueueFamilyProperties>("vkGetPhysicalDeviceQueueFamilyProperties");
            const auto getQueue = reinterpret_cast<PFN_vkGetDeviceQueue>(next(*result, "vkGetDeviceQueue"));
            uint32_t size{};
            families(physicalDevice, &size, nullptr);
            std::vector<VkQueueFamilyProperties> properties(size);
            families(physicalDevice, &size, properties.data());
            constexpr VkQueueFlags NEEDED = VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT;
            for (uint32_t i = 0; i < info->queueCreateInfoCount; i++) {
                const auto& queues = info->pQueueCreateInfos[i];
                if (queues.flags || queues.queueFamilyIndex >= size || (properties[queues.queueFamilyIndex].queueFlags & NEEDED) != NEEDED) continue;
                for (uint32_t j = 0; j < queues.queueCount; j++) {
                    VkQueue queue{};
                    getQueue(*result, queues.queueFamilyIndex, j, &queue);
                    device->queues[queue] = queues.queueFamilyIndex;
                }
                device->family = queues.queueFamilyIndex;
                device->usable = true;
            }
        }
        else if (device->createSwapchain) Report::failed(reason); // a device that shows nothing is of no interest

        const std::scoped_lock lock(mutex);
        devices[key(*result)] = device;
        return VK_SUCCESS;
    }

    VKAPI_ATTR void VKAPI_CALL destroyDevice(VkDevice handle, const VkAllocationCallbacks* allocator) {
        if (!handle) return;
        auto device = findDevice(handle);
        if (!device) return;
        {
            const std::scoped_lock lock(mutex);
            devices.erase(key(handle));
        }
        device->chains.clear();
        device->engine.reset();
        if (owner == handle) owner = {};
        device->destroyDevice(handle, allocator);
    }

    std::shared_ptr<Shaders> userShaders() {
        static std::shared_ptr<Shaders> shaders;
        if (!shaders) {
            const char* path = std::getenv("SHADOWDECK_FG_DLL");
            shaders = std::make_shared<Shaders>(path ? path : "");
        }
        return shaders;
    }

    /// Loads the functions of this device into the names the engine uses.
    void take(const Device& device) {
        if (owner == device.handle) return;
        if (owner) throw std::runtime_error("The game draws with two graphics devices");
#define SHADOWDECK_LOAD(name) \
        vk##name = reinterpret_cast<PFN_vk##name>(device.next(device.handle, "vk" #name)); \
        if (!vk##name) throw std::runtime_error("The graphics driver lacks vk" #name);
        SHADOWDECK_DEVICE_FUNCTIONS(SHADOWDECK_LOAD)
#undef SHADOWDECK_LOAD
        vkGetPhysicalDeviceMemoryProperties = device.instance->get<PFN_vkGetPhysicalDeviceMemoryProperties>("vkGetPhysicalDeviceMemoryProperties");
        owner = device.handle;
    }

    /// Eight bits per colour are kept as they are, everything else gets the room it needs.
    VkFormat workingFormat(VkFormat format) {
        switch (format) {
            case VK_FORMAT_B8G8R8A8_UNORM:
            case VK_FORMAT_R8G8B8A8_UNORM:
                return VK_FORMAT_R8G8B8A8_UNORM;
            case VK_FORMAT_B8G8R8A8_SRGB:
            case VK_FORMAT_R8G8B8A8_SRGB:
            case VK_FORMAT_A2B10G10R10_UNORM_PACK32:
            case VK_FORMAT_A2R10G10B10_UNORM_PACK32:
            case VK_FORMAT_R16G16B16A16_SFLOAT:
                return VK_FORMAT_R16G16B16A16_SFLOAT;
            default:
                return VK_FORMAT_UNDEFINED;
        }
    }

    VKAPI_ATTR VkResult VKAPI_CALL createSwapchain(VkDevice handle, const VkSwapchainCreateInfoKHR* info, const VkAllocationCallbacks* allocator, VkSwapchainKHR* result) {
        auto device = findDevice(handle);
        if (!device) return VK_ERROR_INITIALIZATION_FAILED;
        // Small windows belong to launchers and dialogs.
        const VkFormat format = workingFormat(info->imageFormat);
        if (!device->usable || std::min(info->imageExtent.width, info->imageExtent.height) < 200 || info->imageArrayLayers != 1)
            return device->createSwapchain(handle, info, allocator, result);

        VkSwapchainCreateInfoKHR own = *info;
        try {
            if (format == VK_FORMAT_UNDEFINED) throw std::runtime_error("The game's picture format is not supported (" + std::to_string(info->imageFormat) + ")");
            const auto capabilities = device->instance->get<PFN_vkGetPhysicalDeviceSurfaceCapabilitiesKHR>("vkGetPhysicalDeviceSurfaceCapabilitiesKHR");
            VkSurfaceCapabilitiesKHR surface{};
            check(capabilities(device->physicalDevice, info->surface, &surface), "Asking for the window");
            constexpr VkImageUsageFlags COPIES = VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
            if ((surface.supportedUsageFlags & COPIES) != COPIES) throw std::runtime_error("The game's window cannot be copied");
            own.imageUsage |= COPIES;
            own.minImageCount = std::max(info->minImageCount, surface.minImageCount) + 2;
            if (surface.maxImageCount) own.minImageCount = std::min(own.minImageCount, std::max(surface.maxImageCount, info->minImageCount));
        }
        catch (const std::exception& e) {
            Report::failed(e.what());
            return device->createSwapchain(handle, info, allocator, result);
        }

        VkResult status = device->createSwapchain(handle, &own, allocator, result);
        if (status != VK_SUCCESS) {
            // The old swapchain is used up by a failed attempt as well, which the game can handle either way.
            Report::failed("The window refused the extra images (" + std::to_string(status) + ")");
            return device->createSwapchain(handle, info, allocator, result);
        }

        try {
            // Left standing if the driver brings everything down from here on, so that the app can tell.
            Report::preparing();
            take(*device);
            if (!device->engine) {
                // Movement is looked for at up to about 800 lines; more costs much and shows little.
                const float flow = std::clamp(800.0F / static_cast<float>(info->imageExtent.height), 0.5F, 1.0F);
                device->engine = std::make_shared<Engine>(device->physicalDevice, handle, flow, userShaders());
            }
            auto chain = std::make_shared<Chain>(device->engine, *result, info->imageExtent, format, device->family);
            const std::scoped_lock lock(mutex);
            device->chains[*result] = std::move(chain);
        }
        catch (const std::exception& e) {
            Report::failed(e.what());
        }
        return VK_SUCCESS;
    }

    VKAPI_ATTR void VKAPI_CALL destroySwapchain(VkDevice handle, VkSwapchainKHR swapchain, const VkAllocationCallbacks* allocator) {
        auto device = findDevice(handle);
        if (!device) return;
        std::shared_ptr<Chain> chain;
        {
            const std::scoped_lock lock(mutex);
            auto it = device->chains.find(swapchain);
            if (it != device->chains.end()) {
                chain = std::move(it->second);
                device->chains.erase(it);
            }
        }
        chain.reset();
        device->destroySwapchain(handle, swapchain, allocator);
    }

    VKAPI_ATTR VkResult VKAPI_CALL queuePresent(VkQueue queue, const VkPresentInfoKHR* info) {
        auto device = findDevice(queue);
        if (!device) return VK_ERROR_DEVICE_LOST;
        std::shared_ptr<Chain> chain;
        if (info->swapchainCount == 1) {
            const std::scoped_lock lock(mutex);
            auto it = device->chains.find(info->pSwapchains[0]);
            auto family = device->queues.find(queue);
            if (it != device->chains.end() && family != device->queues.end() && family->second == it->second->queueFamily()) chain = it->second;
        }
        if (!chain) return device->present(queue, info);
        Report::countReal();
        return chain->present(queue, *info);
    }

    PFN_vkVoidFunction find(const char* name) {
        static const std::unordered_map<std::string, PFN_vkVoidFunction> functions{
            { "vkCreateInstance", reinterpret_cast<PFN_vkVoidFunction>(createInstance) },
            { "vkDestroyInstance", reinterpret_cast<PFN_vkVoidFunction>(destroyInstance) },
            { "vkCreateDevice", reinterpret_cast<PFN_vkVoidFunction>(createDevice) },
            { "vkDestroyDevice", reinterpret_cast<PFN_vkVoidFunction>(destroyDevice) },
            { "vkCreateSwapchainKHR", reinterpret_cast<PFN_vkVoidFunction>(createSwapchain) },
            { "vkDestroySwapchainKHR", reinterpret_cast<PFN_vkVoidFunction>(destroySwapchain) },
            { "vkQueuePresentKHR", reinterpret_cast<PFN_vkVoidFunction>(queuePresent) },
        };
        auto it = functions.find(name);
        return it != functions.end() ? it->second : nullptr;
    }

    __attribute__((constructor)) void start() {
        Report::open();
    }
}

extern "C" {
    __attribute__((visibility("default"))) VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL shadowdeck_vkGetDeviceProcAddr(VkDevice device, const char* name) {
        if (!std::strcmp(name, "vkGetDeviceProcAddr")) return reinterpret_cast<PFN_vkVoidFunction>(shadowdeck_vkGetDeviceProcAddr);
        auto known = device ? findDevice(device) : nullptr;
        if (!known) return nullptr;
        // A device without swapchains has none of the calls below; saying otherwise would mislead the game.
        const auto original = known->next(device, name);
        const auto own = original ? find(name) : nullptr;
        return own ? own : original;
    }

    __attribute__((visibility("default"))) VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL shadowdeck_vkGetInstanceProcAddr(VkInstance instance, const char* name) {
        if (!std::strcmp(name, "vkGetInstanceProcAddr")) return reinterpret_cast<PFN_vkVoidFunction>(shadowdeck_vkGetInstanceProcAddr);
        if (!std::strcmp(name, "vkGetDeviceProcAddr")) return reinterpret_cast<PFN_vkVoidFunction>(shadowdeck_vkGetDeviceProcAddr);
        if (const auto own = find(name)) return own;
        auto known = instance ? findInstance(instance) : nullptr;
        return known ? known->next(instance, name) : nullptr;
    }
}

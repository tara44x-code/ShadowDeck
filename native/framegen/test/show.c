/* A game in miniature: shows red and blue in turn, and looks at the screen through a second connection meanwhile.
 *   show FRAMES [recreate] [plain]     plain: asks for Vulkan 1.1 and no extra features, as old DXVK does
 * Prints how often which colour was seen. Purple can only come from a generated frame. */
#define VK_USE_PLATFORM_XCB_KHR
#include <vulkan/vulkan.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#define W 640
#define H 400
#define MUST(call) do { VkResult r_ = (call); if (r_ != VK_SUCCESS && r_ != VK_SUBOPTIMAL_KHR) { printf("%s: %d\n", #call, r_); exit(3); } } while (0)

static xcb_window_t window;
static volatile int running = 1;
static int seen[4];

static void *watch(void *unused) {
    xcb_connection_t *c = xcb_connect(NULL, NULL);
    int last = -1;
    while (running) {
        xcb_get_image_reply_t *image = xcb_get_image_reply(c, xcb_get_image(c, XCB_IMAGE_FORMAT_Z_PIXMAP, window, W / 2, H / 2, 1, 1, ~0u), NULL);
        if (!image) continue;
        unsigned char *p = xcb_get_image_data(image); /* B G R */
        int kind = p[2] > 200 && p[0] < 50 ? 0 : p[0] > 200 && p[2] < 50 ? 1 : p[2] > 90 && p[2] < 165 && p[0] > 90 && p[0] < 165 ? 2 : 3;
        if (kind != last) seen[kind]++;
        last = kind;
        free(image);
    }
    return unused;
}

int main(int argc, char **argv) {
    int frames = argc > 1 ? atoi(argv[1]) : 60, recreate = 0, plain = 0;
    for (int i = 2; i < argc; i++) { recreate |= !strcmp(argv[i], "recreate"); plain |= !strcmp(argv[i], "plain"); }

    xcb_connection_t *c = xcb_connect(NULL, NULL);
    xcb_screen_t *screen = xcb_setup_roots_iterator(xcb_get_setup(c)).data;
    window = xcb_generate_id(c);
    xcb_create_window(c, screen->root_depth, window, screen->root, 0, 0, W, H, 0, XCB_WINDOW_CLASS_INPUT_OUTPUT, screen->root_visual, 0, NULL);
    xcb_map_window(c, window); xcb_flush(c); usleep(300000);

    VkApplicationInfo app = { VK_STRUCTURE_TYPE_APPLICATION_INFO, .apiVersion = plain ? VK_API_VERSION_1_1 : VK_API_VERSION_1_3 };
    const char *instanceExtensions[] = { "VK_KHR_surface", "VK_KHR_xcb_surface" }, *deviceExtensions[] = { "VK_KHR_swapchain" };
    VkInstanceCreateInfo ii = { VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO, .pApplicationInfo = &app, .enabledExtensionCount = 2, .ppEnabledExtensionNames = instanceExtensions };
    VkInstance instance; MUST(vkCreateInstance(&ii, NULL, &instance));
    uint32_t one = 1; VkPhysicalDevice gpu; vkEnumeratePhysicalDevices(instance, &one, &gpu);
    float priority = 1;
    VkDeviceQueueCreateInfo qi = { VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO, .queueCount = 1, .pQueuePriorities = &priority };
    VkPhysicalDeviceVulkan13Features f13 = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES, .synchronization2 = 1 };
    VkPhysicalDeviceVulkan12Features f12 = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES, .pNext = &f13, .timelineSemaphore = 1 };
    VkPhysicalDeviceFeatures2 f2 = { VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, .pNext = &f12 };
    VkDeviceCreateInfo di = { VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO, .pNext = plain ? NULL : &f2, .queueCreateInfoCount = 1, .pQueueCreateInfos = &qi, .enabledExtensionCount = 1, .ppEnabledExtensionNames = deviceExtensions };
    VkDevice device; MUST(vkCreateDevice(gpu, &di, NULL, &device));
    if (f12.vulkanMemoryModel || f2.features.shaderStorageImageWriteWithoutFormat) { puts("The game's own settings were changed"); return 4; }
    VkQueue queue; vkGetDeviceQueue(device, 0, 0, &queue);
    VkXcbSurfaceCreateInfoKHR si = { VK_STRUCTURE_TYPE_XCB_SURFACE_CREATE_INFO_KHR, .connection = c, .window = window };
    VkSurfaceKHR surface; MUST(vkCreateXcbSurfaceKHR(instance, &si, NULL, &surface));
    VkBool32 supported; vkGetPhysicalDeviceSurfaceSupportKHR(gpu, 0, surface, &supported);

    VkCommandPoolCreateInfo pi = { VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO, .flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT };
    VkCommandPool pool; MUST(vkCreateCommandPool(device, &pi, NULL, &pool));
    VkCommandBufferAllocateInfo ai = { VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO, .commandPool = pool, .commandBufferCount = 1 };
    VkCommandBuffer commands; MUST(vkAllocateCommandBuffers(device, &ai, &commands));
    VkFenceCreateInfo fi = { VK_STRUCTURE_TYPE_FENCE_CREATE_INFO }; VkFence fence; MUST(vkCreateFence(device, &fi, NULL, &fence));
    VkSemaphoreCreateInfo semi = { VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO }; VkSemaphore acquired; MUST(vkCreateSemaphore(device, &semi, NULL, &acquired));

    VkSwapchainKHR chain = 0; VkImage images[16]; VkSemaphore drawn[16] = { 0 }; uint32_t count = 0;
    pthread_t thread; pthread_create(&thread, NULL, watch, NULL);

    for (int i = 0; i < frames; i++) {
        if (!chain || (recreate && i % 15 == 0)) {
            VkSwapchainCreateInfoKHR ci = { VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR, .surface = surface, .minImageCount = 3, .imageFormat = VK_FORMAT_B8G8R8A8_UNORM,
                .imageExtent = { W, H }, .imageArrayLayers = 1, .imageUsage = VK_IMAGE_USAGE_TRANSFER_DST_BIT, .preTransform = 1, .compositeAlpha = 1, .presentMode = VK_PRESENT_MODE_FIFO_KHR, .clipped = 1, .oldSwapchain = chain };
            VkSwapchainKHR old = chain; vkDeviceWaitIdle(device);
            MUST(vkCreateSwapchainKHR(device, &ci, NULL, &chain));
            if (old) vkDestroySwapchainKHR(device, old, NULL);
            count = 16; vkGetSwapchainImagesKHR(device, chain, &count, images);
            for (uint32_t j = 0; j < count; j++) { if (drawn[j]) vkDestroySemaphore(device, drawn[j], NULL); MUST(vkCreateSemaphore(device, &semi, NULL, &drawn[j])); }
        }
        uint32_t index; MUST(vkAcquireNextImageKHR(device, chain, 2000000000ull, acquired, 0, &index));
        VkCommandBufferBeginInfo bi = { VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO, .flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT };
        vkBeginCommandBuffer(commands, &bi);
        VkImageMemoryBarrier b = { VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER, .dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT, .newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
            .srcQueueFamilyIndex = ~0u, .dstQueueFamilyIndex = ~0u, .image = images[index], .subresourceRange = { 1, 0, 1, 0, 1 } };
        vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, NULL, 0, NULL, 1, &b);
        VkClearColorValue color = { .float32 = { i % 2 ? 0 : 1, 0, i % 2 ? 1 : 0, 1 } };
        vkCmdClearColorImage(commands, images[index], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &color, 1, &b.subresourceRange);
        b.oldLayout = b.newLayout; b.newLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR; b.srcAccessMask = b.dstAccessMask; b.dstAccessMask = 0;
        vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0, 0, NULL, 0, NULL, 1, &b);
        vkEndCommandBuffer(commands);
        VkPipelineStageFlags stage = VK_PIPELINE_STAGE_TRANSFER_BIT;
        VkSubmitInfo submit = { VK_STRUCTURE_TYPE_SUBMIT_INFO, .waitSemaphoreCount = 1, .pWaitSemaphores = &acquired, .pWaitDstStageMask = &stage, .commandBufferCount = 1, .pCommandBuffers = &commands, .signalSemaphoreCount = 1, .pSignalSemaphores = &drawn[index] };
        MUST(vkQueueSubmit(queue, 1, &submit, fence));
        VkPresentInfoKHR present = { VK_STRUCTURE_TYPE_PRESENT_INFO_KHR, .waitSemaphoreCount = 1, .pWaitSemaphores = &drawn[index], .swapchainCount = 1, .pSwapchains = &chain, .pImageIndices = &index };
        MUST(vkQueuePresentKHR(queue, &present));
        MUST(vkWaitForFences(device, 1, &fence, 1, 5000000000ull)); vkResetFences(device, 1, &fence);
        usleep(30000);
    }
    running = 0; pthread_join(thread, NULL);
    vkDeviceWaitIdle(device); vkDestroySwapchainKHR(device, chain, NULL);
    for (uint32_t j = 0; j < 16; j++) if (drawn[j]) vkDestroySemaphore(device, drawn[j], NULL);
    vkDestroySemaphore(device, acquired, NULL); vkDestroyFence(device, fence, NULL); vkDestroyCommandPool(device, pool, NULL);
    vkDestroyDevice(device, NULL); vkDestroySurfaceKHR(instance, surface, NULL); vkDestroyInstance(instance, NULL);
    printf("frames %d red %d blue %d purple %d other %d\n", frames, seen[0], seen[1], seen[2], seen[3]);
    return 0;
}

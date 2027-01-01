#include <volk.h>

#include "core/commandbuffer.hpp"

using namespace LSFG::Core;

void CommandBuffer::dispatch(uint32_t x, uint32_t y, uint32_t z) const {
    vkCmdDispatch(this->commandBuffer, x, y, z);
}

cmake_minimum_required(VERSION 3.20)
project(shadowdeck-framegen CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

# Vulkan-Headers and SPIRV-Headers, as the system installs them, or from the folders named here.
set(VULKAN_HEADERS "/usr/include" CACHE PATH "")
set(SPIRV_HEADERS "/usr/include" CACHE PATH "")

file(GLOB ENGINE lsfg/src/common/*.cpp lsfg/src/core/*.cpp lsfg/src/pool/*.cpp lsfg/src/v3_1p/*.cpp lsfg/src/v3_1p/shaders/*.cpp)
file(GLOB TRANSLATOR dxbc/dxbc/*.cpp dxbc/spirv/*.cpp)
add_library(shadowdeck_framegen SHARED ${ENGINE} ${TRANSLATOR} layer/layer.cpp layer/report.cpp layer/shaders.cpp)
target_include_directories(shadowdeck_framegen PRIVATE layer lsfg/include)
foreach(DIR ${VULKAN_HEADERS} ${SPIRV_HEADERS})
    if(NOT DIR STREQUAL "/usr/include")
        target_include_directories(shadowdeck_framegen SYSTEM PRIVATE ${DIR})
    endif()
endforeach()
# The container has its own libstdc++, which may be older than the compiler's.
target_link_options(shadowdeck_framegen PRIVATE -static-libstdc++ -static-libgcc -Wl,--no-undefined -Wl,--exclude-libs,ALL -s)

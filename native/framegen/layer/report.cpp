#include "report.hpp"

#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <mutex>

#include <fcntl.h>
#include <sys/mman.h>
#include <unistd.h>

namespace {
    Report::Shared nowhere{};
    Report::Shared* shared = &nowhere;
    std::string folder;
    std::mutex mutex;
    bool hasFailed{false};

    template<typename T>
    std::atomic_ref<T> at(T& value) { return std::atomic_ref<T>(value); }
}

void Report::open() {
    const char* dir = std::getenv("SHADOWDECK_FG_DIR");
    if (!dir || !*dir) return;
    folder = dir;

    const int fd = ::open((folder + "/state").c_str(), O_RDWR | O_CREAT | O_CLOEXEC, 0600);
    if (fd < 0) return;
    if (ftruncate(fd, sizeof(Shared)) == 0) {
        void* memory = mmap(nullptr, sizeof(Shared), PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
        if (memory != MAP_FAILED) {
            shared = static_cast<Shared*>(memory);
            at(shared->magic).store(MAGIC);
        }
    }
    close(fd);
}

void Report::countReal() {
    at(shared->realFrames).fetch_add(1, std::memory_order_relaxed);
}

void Report::countGenerated() {
    at(shared->generatedFrames).fetch_add(1, std::memory_order_relaxed);
}

void Report::preparing() {
    uint32_t expected = static_cast<uint32_t>(State::Waiting);
    at(shared->state).compare_exchange_strong(expected, static_cast<uint32_t>(State::Preparing));
}

void Report::working() {
    at(shared->state).store(static_cast<uint32_t>(State::Working));
}

void Report::failed(const std::string& reason) {
    const std::scoped_lock lock(mutex);
    std::fprintf(stderr, "ShadowDeck frame generation: %s\n", reason.c_str());
    if (hasFailed) return;
    hasFailed = true;
    at(shared->state).store(static_cast<uint32_t>(State::Failed));

    if (folder.empty()) return;
    const std::string path = folder + "/reason", temp = path + "." + std::to_string(getpid());
    if (FILE* file = std::fopen(temp.c_str(), "w")) {
        std::fputs(reason.c_str(), file);
        std::fclose(file);
        std::rename(temp.c_str(), path.c_str());
    }
}

#pragma once

#include <sstream>
#include <string>

#include "util_bit.h"
#include "util_likely.h"

namespace dxvk::str {

  /** Puts all arguments one after the other, as DXVK's own helper does, without its parts for Windows strings. */
  template<typename... Args>
  std::string format(const Args&... args) {
    std::stringstream stream;
    (stream << ... << args);
    return stream.str();
  }

}

#pragma once

#include <cstdint>
#include <string>

namespace dxvk {

  enum class LogLevel : uint32_t { Trace, Debug, Info, Warn, Error, None };

  // Remarks about single instructions are of no use to a player; what cannot be translated is thrown as an error.
  struct Logger {
    static void trace(const std::string&) { }
    static void debug(const std::string&) { }
    static void info (const std::string&) { }
    static void warn (const std::string&) { }
    static void err  (const std::string&) { }
    static LogLevel logLevel() { return LogLevel::None; }
  };

}

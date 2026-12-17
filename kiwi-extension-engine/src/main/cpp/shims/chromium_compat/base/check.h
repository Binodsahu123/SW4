#pragma once
#include <sstream>

namespace logging {
struct NullStream {
  template <typename T>
  NullStream& operator<<(const T&) { return *this; }
};
}  // namespace logging

#define CHECK(cond) if (cond) {} else ::logging::NullStream()
#define DCHECK(cond) if (true || (cond)) {} else ::logging::NullStream()
#define CHECK_EQ(a, b) CHECK((a) == (b))
#define CHECK_NE(a, b) CHECK((a) != (b))
#define CHECK_LT(a, b) CHECK((a) < (b))
#define CHECK_LE(a, b) CHECK((a) <= (b))
#define CHECK_GT(a, b) CHECK((a) > (b))
#define CHECK_GE(a, b) CHECK((a) >= (b))
#define DCHECK_EQ(a, b) DCHECK((a) == (b))
#define DCHECK_NE(a, b) DCHECK((a) != (b))
#define DCHECK_LT(a, b) DCHECK((a) < (b))
#define DCHECK_LE(a, b) DCHECK((a) <= (b))
#define DCHECK_GT(a, b) DCHECK((a) > (b))
#define DCHECK_GE(a, b) DCHECK((a) >= (b))
#define NOTREACHED() ::logging::NullStream()
#define DLOG(severity) ::logging::NullStream()
#define LOG(severity) ::logging::NullStream()

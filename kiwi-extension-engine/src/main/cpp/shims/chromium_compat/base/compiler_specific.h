#pragma once
#define WARN_UNUSED_RESULT
#define ALLOW_UNUSED_TYPE
#define ALLOW_UNUSED_LOCAL(x) (void)(x)
#define LIKELY(x) __builtin_expect(!!(x), 1)
#define UNLIKELY(x) __builtin_expect(!!(x), 0)

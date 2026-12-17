#pragma once
#include <iostream>
#define DCHECK(cond) ((void)0)
#define CHECK(cond) ((void)0)
#define DCHECK_EQ(a, b) ((void)0)
#define DCHECK_NE(a, b) ((void)0)
#define CHECK_EQ(a, b) ((void)0)
#define CHECK_NE(a, b) ((void)0)
#define NOTREACHED() ((void)0)
#define LOG(severity) std::cerr

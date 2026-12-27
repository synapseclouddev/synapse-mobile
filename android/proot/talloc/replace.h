#include <errno.h>
#include <stdarg.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <unistd.h>

#define HAVE_CONSTRUCTOR_ATTRIBUTE 1
#define HAVE_INTPTR_T 1
#define HAVE_SYS_AUXV_H 1
#define HAVE_VA_COPY 1
#define MIN(a, b) ((a) < (b) ? (a) : (b))
#define TALLOC_BUILD_VERSION_MAJOR 2
#define TALLOC_BUILD_VERSION_MINOR 6
#define TALLOC_BUILD_VERSION_RELEASE 0
#define _PUBLIC_ __attribute__((visibility("default")))

static inline void *memset_explicit(void *target, int value, size_t size) {
    memset(target, value, size);
    __asm__ __volatile__("" : : "r"(target) : "memory");

    return target;
}

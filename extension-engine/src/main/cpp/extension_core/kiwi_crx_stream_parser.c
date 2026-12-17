#ifndef _POSIX_C_SOURCE
#define _POSIX_C_SOURCE 200809L
#endif

#include "kiwi_crx_stream_parser.h"

#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#define KIWI_CRX_MAX_ARCHIVE_BYTES (512ULL * 1024ULL * 1024ULL)
#define KIWI_CRX_MAX_HEADER_BYTES  (64ULL * 1024ULL * 1024ULL)

static uint32_t read_le32(const uint8_t* p) {
    return ((uint32_t)p[0]) |
           ((uint32_t)p[1] << 8) |
           ((uint32_t)p[2] << 16) |
           ((uint32_t)p[3] << 24);
}

static int is_valid_zip_magic(const uint8_t b[4]) {
    if (b[0] != 'P' || b[1] != 'K') return 0;
    return (b[2] == 0x03 && b[3] == 0x04) ||
           (b[2] == 0x05 && b[3] == 0x06) ||
           (b[2] == 0x07 && b[3] == 0x08);
}

static int pread_exact(int fd, void* buf, size_t len, uint64_t offset) {
    if (len == 0) return 1;
    if (offset > (uint64_t)LLONG_MAX - len) return 0;
    uint8_t* dst = (uint8_t*)buf;
    size_t done = 0;
    while (done < len) {
        const uint64_t cur = offset + (uint64_t)done;
        if (cur > (uint64_t)((off_t)-1 >> 1)) {
            /* Guard 32-bit off_t truncation on armeabi-v7a/x86 without LFS */
            if (sizeof(off_t) < 8 && cur > 0x7FFFFFFFULL) return 0;
        }
        ssize_t n = pread(fd, dst + done, len - done, (off_t)cur);
        if (n > 0) {
            done += (size_t)n;
        } else if (n < 0 && errno == EINTR) {
            continue;
        } else {
            return 0;
        }
    }
    return 1;
}

int kiwi_crx_inspect_file(const char* file_path, kiwi_crx_inspect_result_t* out_result) {
    if (!file_path || file_path[0] == '\0' || !out_result) return 0;
    memset(out_result, 0, sizeof(*out_result));

    int fd = open(file_path, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
    if (fd < 0) return 0;

    struct stat st;
    if (fstat(fd, &st) != 0 || !S_ISREG(st.st_mode) || st.st_size < 16) {
        close(fd);
        return 0;
    }

    const uint64_t file_size = (uint64_t)st.st_size;
    if (file_size > KIWI_CRX_MAX_ARCHIVE_BYTES) {
        close(fd);
        return 0;
    }
    out_result->archive_size = file_size;

    uint8_t head[16];
    if (!pread_exact(fd, head, sizeof(head), 0ULL)) {
        close(fd);
        return 0;
    }

    /* Plain ZIP magic: PK\x03\x04 or PK\x05\x06 */
    if (is_valid_zip_magic(head)) {
        out_result->format = KIWI_PKG_PLAIN_ZIP;
        out_result->version = 0;
        out_result->zip_offset = 0;
        out_result->header_bytes = 0;
        out_result->valid = 1;
        close(fd);
        return 1;
    }

    /* CRX magic: Cr24 */
    if (head[0] == 'C' && head[1] == 'r' && head[2] == '2' && head[3] == '4') {
        const uint32_t version = read_le32(head + 4);
        out_result->version = version;

        if (version == 3) {
            const uint32_t hdr_size = read_le32(head + 8);
            const uint64_t zip_off = 12ULL + (uint64_t)hdr_size;
            if (hdr_size <= KIWI_CRX_MAX_HEADER_BYTES &&
                zip_off <= (uint64_t)UINT32_MAX &&
                zip_off + 4ULL <= file_size) {
                uint8_t zip_magic[4];
                if (pread_exact(fd, zip_magic, sizeof(zip_magic), zip_off) &&
                    is_valid_zip_magic(zip_magic)) {
                    out_result->format = KIWI_PKG_CRX3;
                    out_result->zip_offset = zip_off;
                    out_result->header_bytes = (uint32_t)zip_off;
                    out_result->valid = 1;
                    close(fd);
                    return 1;
                }
            }
        } else if (version == 2) {
            const uint32_t pubkey_len = read_le32(head + 8);
            const uint32_t sig_len = read_le32(head + 12);
            const uint64_t hdr_total = (uint64_t)pubkey_len + (uint64_t)sig_len;
            const uint64_t zip_off = 16ULL + hdr_total;
            if (hdr_total <= KIWI_CRX_MAX_HEADER_BYTES &&
                zip_off <= (uint64_t)UINT32_MAX &&
                zip_off + 4ULL <= file_size) {
                uint8_t zip_magic[4];
                if (pread_exact(fd, zip_magic, sizeof(zip_magic), zip_off) &&
                    is_valid_zip_magic(zip_magic)) {
                    out_result->format = KIWI_PKG_CRX2;
                    out_result->zip_offset = zip_off;
                    out_result->header_bytes = (uint32_t)zip_off;
                    out_result->valid = 1;
                    close(fd);
                    return 1;
                }
            }
        }
    }

    close(fd);
    return 0;
}

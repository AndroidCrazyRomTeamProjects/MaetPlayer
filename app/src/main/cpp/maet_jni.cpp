#include <jni.h>
#include <android/log.h>
#include <android/bitmap.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <stdint.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <algorithm>
#include <string>
#include <string.h>
#include <vector>

#define LOG_TAG "MAET-BRIDGE"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

// ---------------------------------------------------------------------------
// Reverse Engineered Structures from Samsung lpm & libmaet.so
// ---------------------------------------------------------------------------

// Bitstream buffer (bitb) descriptor (0xA0 bytes in sxqk_bitb_create):
// +0x20: uint8_t* data
// +0x30: uint32_t size
typedef struct {
    uint8_t  pad[0x20];
    uint8_t* data;       // +0x20
    uint8_t  pad2[0x08]; // +0x28
    uint32_t size;       // +0x30: Byte size / capacity
    uint32_t bsize;      // +0x34
    uint32_t flags;      // +0x38
    uint8_t  pad3[0x64];
} BitbDesc;

// Image buffer descriptor (0x150 bytes in sxqk_imgb_create):
// +0x20: int width
// +0x24: int height
// +0x28: int x_offset (0)
// +0x2C: int y_offset (0)
// +0x30: int colorspace (500 = RGBA8888)
// +0x34: int stride (width * 4)
// +0x44: int height2
// +0x58: void* buffer (RGBA pixels)
typedef struct {
    uint8_t  pad[0x20];
    int32_t  width;      // +0x20
    int32_t  height;     // +0x24
    int32_t  x_off;      // +0x28
    int32_t  y_off;      // +0x2C
    int32_t  colorspace; // +0x30 (500 = RGBA8888)
    int32_t  stride;     // +0x34 (width * 4)
    uint8_t  pad3[0x0C]; // +0x38
    int32_t  height2;    // +0x44
    uint8_t  pad4[0x10]; // +0x48
    void*    buffer;     // +0x58 (pixel buffer)
    uint8_t  pad5[0xF0];
} ImgbDesc;

// Encoder create descriptor (maete_create)
typedef struct {
    int32_t  ver;        // +0x00: must be 1
    int32_t  w;          // +0x04: width > 0
    int32_t  h;          // +0x08: height > 0
    int32_t  bps;        // +0x0C: bitrate
    int32_t  keyint;     // +0x10: I-frame period (1 = all-intra)
    int32_t  use_rc;     // +0x14: rate control (0 = constant QP)
    int32_t  qp;         // +0x18: QP 0..51 (0 = lossless RGBA)
    int32_t  fps;        // +0x1C: fps
    int32_t  cs;         // +0x20: colorspace (500 = RGBA8888)
    uint8_t  pad[0x0C];  // +0x24..+0x2F
    void*    tp_cb;      // +0x30: threadpool callback (nullptr = single-threaded)
    void*    tp_arg;     // +0x38: threadpool user arg
} MaeteCdesc;

// Encoder output stats (maete_encode_header / maete_encode)
typedef struct {
    int32_t  size;        // +0x00: encoded byte count
    int32_t  fnum;        // +0x04: frame number
    int32_t  type;        // +0x08: 1 = header, 2 = frame, 101 = 9patch
    int32_t  ftype;       // +0x0C: 1 = I, 2 = P
    int32_t  qp;          // +0x10: QP
    int32_t  slices;      // +0x14: slice count
    int32_t* slice_sizes; // +0x18: must be nullptr initially
    uint8_t  pad[0x20];
} MaeteStat;

// Function pointers to libmaet.so
static void* handle_maet       = nullptr;
static void* handle_sxqk       = nullptr;
static void* handle_sxqk_skia  = nullptr;

static int   (*maet_init)          (void)                                 = nullptr;
static int*  (*maetd_create)       (uint64_t*, int*)                      = nullptr;
static void  (*maetd_delete)       (int*)                                 = nullptr;
static int   (*maetd_decode)       (int*, void*, int*)                    = nullptr;
static int   (*maetd_config)       (int*, int, uint32_t*, int*)           = nullptr;
static int   (*maetd_clone)        (int*, void*)                          = nullptr;

static int*  (*maete_create)       (MaeteCdesc*, int*)                    = nullptr;
static void  (*maete_delete)       (int*)                                 = nullptr;
static int   (*maete_config)       (int*, int, void*, int*)               = nullptr;
static int   (*maete_push)         (int*, void*)                          = nullptr;
static int   (*maete_encode_header)(int*, void*, MaeteStat*)              = nullptr;
static int   (*maete_encode)       (int*, void*, MaeteStat*)              = nullptr;

static void ensure_libs() {
    if (handle_maet) return;

    handle_sxqk_skia = dlopen("libsxqk_skia.so", RTLD_NOW | RTLD_GLOBAL);
    if (!handle_sxqk_skia) {
        LOGE("Failed to load libsxqk_skia.so: %s", dlerror());
    }

    handle_sxqk = dlopen("libsxqk.so", RTLD_NOW | RTLD_GLOBAL);
    if (!handle_sxqk) {
        LOGE("Failed to load libsxqk.so: %s", dlerror());
    }

    handle_maet = dlopen("libmaet.so", RTLD_NOW | RTLD_GLOBAL);
    if (handle_maet) {
        maet_init           = (int(*)(void))dlsym(handle_maet, "maet_init");
        maetd_create        = (int*(*)(uint64_t*, int*))dlsym(handle_maet, "maetd_create");
        maetd_delete        = (void(*)(int*))dlsym(handle_maet, "maetd_delete");
        maetd_decode        = (int(*)(int*, void*, int*))dlsym(handle_maet, "maetd_decode");
        maetd_config        = (int(*)(int*, int, uint32_t*, int*))dlsym(handle_maet, "maetd_config");
        maetd_clone         = (int(*)(int*, void*))dlsym(handle_maet, "maetd_clone");

        maete_create        = (int*(*)(MaeteCdesc*, int*))dlsym(handle_maet, "maete_create");
        maete_delete        = (void(*)(int*))dlsym(handle_maet, "maete_delete");
        maete_config        = (int(*)(int*, int, void*, int*))dlsym(handle_maet, "maete_config");
        maete_push          = (int(*)(int*, void*))dlsym(handle_maet, "maete_push");
        maete_encode_header = (int(*)(int*, void*, MaeteStat*))dlsym(handle_maet, "maete_encode_header");
        maete_encode        = (int(*)(int*, void*, MaeteStat*))dlsym(handle_maet, "maete_encode");
        LOGI("libmaet.so symbols resolved successfully (enc=%p)", (void*)maete_create);
    } else {
        LOGE("Failed to load libmaet.so: %s", dlerror());
    }
}

static bool read_file_bytes(const char* path, std::vector<uint8_t>& out_buf) {
    int fd = open(path, O_RDONLY);
    if (fd < 0) {
        LOGE("Could not open file: %s", path);
        return false;
    }
    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size < 8) {
        close(fd);
        return false;
    }
    size_t file_size = (size_t)st.st_size;
    out_buf.resize(file_size);
    size_t total = 0;
    while (total < file_size) {
        ssize_t n = read(fd, out_buf.data() + total, file_size - total);
        if (n <= 0) break;
        total += (size_t)n;
    }
    close(fd);
    return total == file_size;
}

static bool decode_spi_buffer_internal(
        const uint8_t* file_buf,
        size_t file_size,
        uint8_t*& out_rgba,
        int& out_w,
        int& out_h,
        int& out_chunks,
        int& out_scheme)
{
    ensure_libs();
    if (!maet_init || !maetd_create || !maetd_decode || !maetd_config || !maetd_clone) {
        LOGE("Required libmaet decoder symbols missing");
        return false;
    }

    if (maet_init() != 0) {
        LOGE("maet_init failed");
        return false;
    }

    if (!file_buf || file_size < 8) {
        return false;
    }

    uint64_t param_1[2] = {1, 0};
    int* ctx = maetd_create(param_1, 0);
    if (!ctx) {
        LOGE("maetd_create returned NULL");
        return false;
    }

    size_t offset = 0;
    out_chunks = 0;
    int stat[8] = { 0 };

    while (offset + 4 <= file_size) {
        uint32_t chunk_size = *(const uint32_t*)(file_buf + offset);
        if (chunk_size == 0 || offset + 4 + chunk_size > file_size) {
            LOGI("Remaining trailing bytes: %zu (chunk claims %u)", file_size - offset, chunk_size);
            break;
        }

        const uint8_t* chunk_payload = file_buf + offset + 4;
        BitbDesc bitb;
        memset(&bitb, 0, sizeof(bitb));
        bitb.data = const_cast<uint8_t*>(chunk_payload);
        bitb.size = chunk_size;

        int ret = maetd_decode(ctx, &bitb, stat);
        LOGI("Decoded chunk #%d (size %u): ret=%d", out_chunks, chunk_size, ret);
        out_chunks++;
        offset += 4 + chunk_size;
    }

    int width = 0, height = 0, scheme = 0;
    int size4 = 4;
    maetd_config(ctx, 0xc9, (uint32_t*)&width, &size4);
    size4 = 4;
    maetd_config(ctx, 0xca, (uint32_t*)&height, &size4);
    size4 = 4;
    maetd_config(ctx, 0x19d, (uint32_t*)&scheme, &size4);
    out_scheme = scheme;

    LOGI("Queried dimensions: %dx%d, scheme=%d", width, height, scheme);

    bool ok = false;
    if (width > 0 && height > 0) {
        out_w = width;
        out_h = height;
        size_t rgba_size = (size_t)width * height * 4;
        out_rgba = (uint8_t*)malloc(rgba_size);

        if (out_rgba) {
            memset(out_rgba, 0, rgba_size);
            ImgbDesc imgb;
            memset(&imgb, 0, sizeof(imgb));
            imgb.width      = width;
            imgb.height     = height;
            imgb.height2    = height;
            imgb.colorspace = 500; // RGBA8888
            imgb.stride     = width * 4;
            imgb.buffer     = out_rgba;

            int clone_ret = maetd_clone(ctx, &imgb);
            LOGI("maetd_clone result: %d", clone_ret);
            ok = (clone_ret >= 0);
            if (!ok) {
                free(out_rgba);
                out_rgba = nullptr;
            }
        }
    }

    if (maetd_delete) maetd_delete(ctx);
    return ok;
}

static bool decode_spi_internal(const char* spiPath, uint8_t*& out_rgba, int& out_w, int& out_h, int& out_chunks) {
    std::vector<uint8_t> file_buf;
    if (!read_file_bytes(spiPath, file_buf)) {
        return false;
    }
    int scheme = 0;
    return decode_spi_buffer_internal(file_buf.data(), file_buf.size(), out_rgba, out_w, out_h, out_chunks, scheme);
}

static jobject create_premultiplied_bitmap(JNIEnv* env, const uint8_t* rgba, int width, int height) {
    if (!rgba || width <= 0 || height <= 0) return nullptr;

    jclass bitmapClass = env->FindClass("android/graphics/Bitmap");
    jclass configClass = env->FindClass("android/graphics/Bitmap$Config");
    jfieldID configField = env->GetStaticFieldID(configClass, "ARGB_8888", "Landroid/graphics/Bitmap$Config;");
    jobject config = env->GetStaticObjectField(configClass, configField);

    jmethodID createBitmap = env->GetStaticMethodID(
            bitmapClass, "createBitmap",
            "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
    jobject bitmap = env->CallStaticObjectMethod(bitmapClass, createBitmap, width, height, config);
    if (!bitmap) return nullptr;

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != 0) {
        return nullptr;
    }

    uint8_t* dst = (uint8_t*)pixels;
    size_t count = (size_t)width * (size_t)height;
    for (size_t i = 0; i < count; i++) {
        uint8_t r = rgba[i * 4 + 0];
        uint8_t g = rgba[i * 4 + 1];
        uint8_t b = rgba[i * 4 + 2];
        uint8_t a = rgba[i * 4 + 3];
        if (a == 255) {
            dst[i * 4 + 0] = r;
            dst[i * 4 + 1] = g;
            dst[i * 4 + 2] = b;
            dst[i * 4 + 3] = 255;
        } else if (a == 0) {
            dst[i * 4 + 0] = 0;
            dst[i * 4 + 1] = 0;
            dst[i * 4 + 2] = 0;
            dst[i * 4 + 3] = 0;
        } else {
            dst[i * 4 + 0] = (uint8_t)((r * a + 127) / 255);
            dst[i * 4 + 1] = (uint8_t)((g * a + 127) / 255);
            dst[i * 4 + 2] = (uint8_t)((b * a + 127) / 255);
            dst[i * 4 + 3] = a;
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    return bitmap;
}

static bool encode_rgba_to_spi_bytes(
        const uint8_t* straight_rgba,
        int width,
        int height,
        int qp,
        bool short_sqh,
        bool use_sbac,
        int complexity,
        std::vector<uint8_t>& out_spi,
        int& out_hdr_size,
        int& out_frm_size,
        std::string& out_error)
{
    ensure_libs();
    if (!maet_init || !maete_create || !maete_config || !maete_push ||
        !maete_encode_header || !maete_encode || !maete_delete) {
        out_error = "Required libmaet encoder symbols missing";
        return false;
    }

    if (maet_init() != 0) {
        out_error = "maet_init failed";
        return false;
    }

    if (!straight_rgba || width <= 0 || height <= 0) {
        out_error = "Invalid image dimensions";
        return false;
    }

    int clamped_qp = std::max(0, std::min(51, qp));
    int clamped_complexity = std::max(1, std::min(5, complexity));

    MaeteCdesc cdesc;
    memset(&cdesc, 0, sizeof(cdesc));
    cdesc.ver    = 1;
    cdesc.w      = width;
    cdesc.h      = height;
    cdesc.bps    = 0;
    cdesc.keyint = 1; // All-intra
    cdesc.use_rc = 0; // Constant QP
    cdesc.qp     = clamped_qp;
    cdesc.fps    = 0;
    cdesc.cs     = 500; // RGBA8888

    int err = 0;
    int* ctx = maete_create(&cdesc, &err);
    if (!ctx) {
        out_error = "maete_create failed (err=" + std::to_string(err) + ")";
        return false;
    }

    int size4 = 4;
    int profile_val = 2; // Profile 2 preserves RGBA colorspace and alpha flags
    int short_val = short_sqh ? 1 : 0;
    int sbac_val = use_sbac ? 1 : 0;

    maete_config(ctx, 0x501a, &profile_val, &size4);
    maete_config(ctx, 0x501b, &short_val, &size4);
    maete_config(ctx, 0x5015, &sbac_val, &size4);
    maete_config(ctx, 0x0834, &clamped_complexity, &size4);

    size_t bit_cap = std::max((size_t)width * (size_t)height * 8 + 65536, (size_t)262144);
    std::vector<uint8_t> bit_buf(bit_cap, 0);

    BitbDesc bitb;
    memset(&bitb, 0, sizeof(bitb));
    bitb.data = bit_buf.data();
    bitb.size = (uint32_t)bit_buf.size();

    MaeteStat stat;
    memset(&stat, 0, sizeof(stat));

    int ret = maete_encode_header(ctx, &bitb, &stat);
    if (ret < 0 || stat.size <= 0) {
        maete_delete(ctx);
        out_error = "maete_encode_header failed (ret=" + std::to_string(ret) + ")";
        return false;
    }

    out_hdr_size = stat.size;
    std::vector<uint8_t> hdr_chunk(bit_buf.begin(), bit_buf.begin() + out_hdr_size);

    ImgbDesc imgb;
    memset(&imgb, 0, sizeof(imgb));
    imgb.width      = width;
    imgb.height     = height;
    imgb.height2    = height;
    imgb.colorspace = 500; // RGBA8888
    imgb.stride     = width * 4;
    imgb.buffer     = const_cast<uint8_t*>(straight_rgba);

    ret = maete_push(ctx, &imgb);
    if (ret < 0) {
        maete_delete(ctx);
        out_error = "maete_push failed (ret=" + std::to_string(ret) + ")";
        return false;
    }

    memset(&bitb, 0, sizeof(bitb));
    bitb.data = bit_buf.data();
    bitb.size = (uint32_t)bit_buf.size();
    memset(&stat, 0, sizeof(stat));

    ret = maete_encode(ctx, &bitb, &stat);
    maete_delete(ctx);

    if (ret < 0 || stat.size <= 0) {
        out_error = "maete_encode failed (ret=" + std::to_string(ret) + ")";
        return false;
    }

    out_frm_size = stat.size;

    out_spi.clear();
    out_spi.reserve(4 + hdr_chunk.size() + 4 + (size_t)out_frm_size);

    uint32_t hdr_len = (uint32_t)hdr_chunk.size();
    out_spi.insert(out_spi.end(), (const uint8_t*)&hdr_len, (const uint8_t*)&hdr_len + 4);
    out_spi.insert(out_spi.end(), hdr_chunk.begin(), hdr_chunk.end());

    uint32_t frm_len = (uint32_t)out_frm_size;
    out_spi.insert(out_spi.end(), (const uint8_t*)&frm_len, (const uint8_t*)&frm_len + 4);
    out_spi.insert(out_spi.end(), bit_buf.begin(), bit_buf.begin() + out_frm_size);

    LOGI("Encoded SPI %dx%d: hdr=%dB, frm=%dB, total=%zuB (qp=%d, short=%d, sbac=%d)",
         width, height, out_hdr_size, out_frm_size, out_spi.size(),
         clamped_qp, short_val, sbac_val);
    return true;
}

static bool extract_straight_rgba_from_bitmap(
        JNIEnv* env,
        jobject bitmap,
        std::vector<uint8_t>& out_rgba,
        int& out_w,
        int& out_h,
        std::string& out_error)
{
    if (!bitmap) {
        out_error = "Bitmap is null";
        return false;
    }

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        out_error = "AndroidBitmap_getInfo failed";
        return false;
    }

    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        out_error = "Bitmap must be ARGB_8888";
        return false;
    }

    if (info.width == 0 || info.height == 0) {
        out_error = "Bitmap has zero dimensions";
        return false;
    }

    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || !pixels) {
        out_error = "AndroidBitmap_lockPixels failed";
        return false;
    }

    out_w = (int)info.width;
    out_h = (int)info.height;
    out_rgba.resize((size_t)out_w * (size_t)out_h * 4);

    const uint8_t* src_base = (const uint8_t*)pixels;
    for (int y = 0; y < out_h; y++) {
        const uint8_t* row = src_base + (size_t)y * info.stride;
        uint8_t* dst = out_rgba.data() + (size_t)y * out_w * 4;
        for (int x = 0; x < out_w; x++) {
            uint8_t r = row[x * 4 + 0];
            uint8_t g = row[x * 4 + 1];
            uint8_t b = row[x * 4 + 2];
            uint8_t a = row[x * 4 + 3];
            if (a == 255) {
                dst[x * 4 + 0] = r;
                dst[x * 4 + 1] = g;
                dst[x * 4 + 2] = b;
                dst[x * 4 + 3] = 255;
            } else if (a == 0) {
                dst[x * 4 + 0] = 0;
                dst[x * 4 + 1] = 0;
                dst[x * 4 + 2] = 0;
                dst[x * 4 + 3] = 0;
            } else {
                int half = a / 2;
                dst[x * 4 + 0] = (uint8_t)std::min(255, ((int)r * 255 + half) / a);
                dst[x * 4 + 1] = (uint8_t)std::min(255, ((int)g * 255 + half) / a);
                dst[x * 4 + 2] = (uint8_t)std::min(255, ((int)b * 255 + half) / a);
                dst[x * 4 + 3] = a;
            }
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);
    return true;
}

// ---------------------------------------------------------------------------
// JNI: getSpiDimensions
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jintArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_getSpiDimensions(
        JNIEnv *env, jobject /*thiz*/, jstring spiPath)
{
    const char *spi = env->GetStringUTFChars(spiPath, nullptr);

    ensure_libs();
    if (!maet_init || !maetd_create || !maetd_decode || !maetd_config) {
        env->ReleaseStringUTFChars(spiPath, spi);
        return nullptr;
    }

    maet_init();

    std::vector<uint8_t> file_buf;
    if (!read_file_bytes(spi, file_buf)) {
        env->ReleaseStringUTFChars(spiPath, spi);
        return nullptr;
    }
    env->ReleaseStringUTFChars(spiPath, spi);

    uint64_t param_1[2] = {1, 0};
    int* ctx = maetd_create(param_1, 0);
    if (!ctx) return nullptr;

    size_t offset = 0;
    int stat[8] = { 0 };
    while (offset + 4 <= file_buf.size()) {
        uint32_t chunk_size = *(const uint32_t*)(file_buf.data() + offset);
        if (chunk_size == 0 || offset + 4 + chunk_size > file_buf.size()) break;
        BitbDesc bitb;
        memset(&bitb, 0, sizeof(bitb));
        bitb.data = file_buf.data() + offset + 4;
        bitb.size = chunk_size;
        maetd_decode(ctx, &bitb, stat);
        offset += 4 + chunk_size;
    }

    int width = 0, height = 0;
    int size4 = 4;
    maetd_config(ctx, 0xc9, (uint32_t*)&width, &size4);
    size4 = 4;
    maetd_config(ctx, 0xca, (uint32_t*)&height, &size4);

    if (maetd_delete) maetd_delete(ctx);

    if (width <= 0 || height <= 0) return nullptr;

    jintArray result = env->NewIntArray(2);
    jint dims[2] = {width, height};
    env->SetIntArrayRegion(result, 0, 2, dims);
    return result;
}

// ---------------------------------------------------------------------------
// JNI: getSpiInfo
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jstring JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_getSpiInfo(
        JNIEnv *env, jobject /*thiz*/, jstring spiPath)
{
    const char *spi = env->GetStringUTFChars(spiPath, nullptr);
    std::vector<uint8_t> file_buf;
    if (!read_file_bytes(spi, file_buf)) {
        env->ReleaseStringUTFChars(spiPath, spi);
        return nullptr;
    }
    env->ReleaseStringUTFChars(spiPath, spi);

    ensure_libs();
    if (!maet_init || !maetd_create || !maetd_decode || !maetd_config) {
        return nullptr;
    }

    maet_init();
    uint64_t param_1[2] = {1, 0};
    int* ctx = maetd_create(param_1, 0);
    if (!ctx) return nullptr;

    size_t offset = 0;
    int chunks = 0;
    int stat[8] = { 0 };
    while (offset + 4 <= file_buf.size()) {
        uint32_t chunk_size = *(const uint32_t*)(file_buf.data() + offset);
        if (chunk_size == 0 || offset + 4 + chunk_size > file_buf.size()) break;
        BitbDesc bitb;
        memset(&bitb, 0, sizeof(bitb));
        bitb.data = file_buf.data() + offset + 4;
        bitb.size = chunk_size;
        maetd_decode(ctx, &bitb, stat);
        chunks++;
        offset += 4 + chunk_size;
    }

    int width = 0, height = 0, scheme = 0;
    int size4 = 4;
    maetd_config(ctx, 0xc9, (uint32_t*)&width, &size4);
    size4 = 4;
    maetd_config(ctx, 0xca, (uint32_t*)&height, &size4);
    size4 = 4;
    maetd_config(ctx, 0x19d, (uint32_t*)&scheme, &size4);

    if (maetd_delete) maetd_delete(ctx);

    std::string info = std::to_string(width) + "x" + std::to_string(height) +
                       " • " + std::to_string(chunks) + " chunks • cs=" + std::to_string(scheme);
    return env->NewStringUTF(info.c_str());
}

// ---------------------------------------------------------------------------
// JNI: decodeSpi (Export PNG)
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jstring JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpi(
        JNIEnv *env, jobject /*thiz*/, jstring spiPath, jstring outPath)
{
    const char *spi = env->GetStringUTFChars(spiPath, nullptr);
    const char *out = env->GetStringUTFChars(outPath, nullptr);

    uint8_t* rgba = nullptr;
    int width = 0, height = 0, chunks = 0;
    bool success = decode_spi_internal(spi, rgba, width, height, chunks);
    bool save_success = false;

    if (success && rgba && width > 0 && height > 0) {
        jclass bitmapClass = env->FindClass("android/graphics/Bitmap");
        jclass configClass = env->FindClass("android/graphics/Bitmap$Config");
        jfieldID configField = env->GetStaticFieldID(configClass, "ARGB_8888", "Landroid/graphics/Bitmap$Config;");
        jobject config = env->GetStaticObjectField(configClass, configField);

        jmethodID createBitmap = env->GetStaticMethodID(bitmapClass, "createBitmap",
                                                        "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
        jobject bitmap = env->CallStaticObjectMethod(bitmapClass, createBitmap, width, height, config);

        if (bitmap) {
            void* pixels = nullptr;
            if (AndroidBitmap_lockPixels(env, bitmap, &pixels) == 0) {
                memcpy(pixels, rgba, (size_t)width * height * 4);
                AndroidBitmap_unlockPixels(env, bitmap);

                jclass fosClass = env->FindClass("java/io/FileOutputStream");
                jmethodID fosConstructor = env->GetMethodID(fosClass, "<init>", "(Ljava/lang/String;)V");
                jobject fos = env->NewObject(fosClass, fosConstructor, env->NewStringUTF(out));

                if (fos) {
                    jclass formatClass = env->FindClass("android/graphics/Bitmap$CompressFormat");
                    jfieldID pngField = env->GetStaticFieldID(formatClass, "PNG", "Landroid/graphics/Bitmap$CompressFormat;");
                    jobject pngFormat = env->GetStaticObjectField(formatClass, pngField);

                    jmethodID compress = env->GetMethodID(bitmapClass, "compress",
                                                          "(Landroid/graphics/Bitmap$CompressFormat;ILjava/io/OutputStream;)Z");
                    save_success = env->CallBooleanMethod(bitmap, compress, pngFormat, 100, fos);

                    jmethodID close = env->GetMethodID(fosClass, "close", "()V");
                    env->CallVoidMethod(fos, close);
                }
            }
        }
    }

    if (rgba) free(rgba);
    env->ReleaseStringUTFChars(spiPath, spi);
    env->ReleaseStringUTFChars(outPath, out);

    std::string result = "Chunks: " + std::to_string(chunks) +
                         " | Res: " + std::to_string(width) + "x" + std::to_string(height) +
                         " | PNG: " + (save_success ? "Success" : "Failed");
    return env->NewStringUTF(result.c_str());
}

// ---------------------------------------------------------------------------
// JNI: previewSpi (Render directly to SurfaceView)
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jboolean JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_previewSpi(
        JNIEnv *env, jobject /*thiz*/, jstring spiPath, jobject surface)
{
    if (!surface) return JNI_FALSE;

    const char *spi = env->GetStringUTFChars(spiPath, nullptr);
    uint8_t* rgba = nullptr;
    int width = 0, height = 0, chunks = 0;
    bool success = decode_spi_internal(spi, rgba, width, height, chunks);
    env->ReleaseStringUTFChars(spiPath, spi);

    if (!success || !rgba || width <= 0 || height <= 0) {
        if (rgba) free(rgba);
        return JNI_FALSE;
    }

    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) {
        LOGE("ANativeWindow_fromSurface failed");
        free(rgba);
        return JNI_FALSE;
    }

    ANativeWindow_setBuffersGeometry(window, width, height, WINDOW_FORMAT_RGBA_8888);

    ANativeWindow_Buffer buffer;
    bool rendered = false;
    if (ANativeWindow_lock(window, &buffer, nullptr) == 0) {
        uint8_t* dst = (uint8_t*)buffer.bits;
        size_t row_bytes = (size_t)width * 4;
        size_t dst_stride_bytes = (size_t)buffer.stride * 4;

        for (int y = 0; y < height; y++) {
            memcpy(dst + y * dst_stride_bytes, rgba + y * row_bytes, row_bytes);
        }

        ANativeWindow_unlockAndPost(window);
        rendered = true;
        LOGI("Preview rendered %dx%d on SurfaceView", width, height);
    } else {
        LOGE("ANativeWindow_lock failed");
    }

    ANativeWindow_release(window);
    free(rgba);
    return rendered ? JNI_TRUE : JNI_FALSE;
}

// ---------------------------------------------------------------------------
// JNI: decodeSpiToBitmap
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jobject JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiToBitmap(
        JNIEnv *env, jobject /*thiz*/, jstring spiPath)
{
    if (!spiPath) return nullptr;
    const char *spi = env->GetStringUTFChars(spiPath, nullptr);
    uint8_t* rgba = nullptr;
    int width = 0, height = 0, chunks = 0;
    bool success = decode_spi_internal(spi, rgba, width, height, chunks);
    env->ReleaseStringUTFChars(spiPath, spi);

    if (!success || !rgba) {
        if (rgba) free(rgba);
        return nullptr;
    }

    jobject bmp = create_premultiplied_bitmap(env, rgba, width, height);
    free(rgba);
    return bmp;
}

// ---------------------------------------------------------------------------
// JNI: decodeSpiBytesToBitmap
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jobject JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiBytesToBitmap(
        JNIEnv *env, jobject /*thiz*/, jbyteArray spiBytes)
{
    if (!spiBytes) return nullptr;
    jsize len = env->GetArrayLength(spiBytes);
    if (len < 8) return nullptr;

    std::vector<uint8_t> buf((size_t)len);
    env->GetByteArrayRegion(spiBytes, 0, len, (jbyte*)buf.data());

    uint8_t* rgba = nullptr;
    int width = 0, height = 0, chunks = 0, scheme = 0;
    bool success = decode_spi_buffer_internal(buf.data(), buf.size(), rgba, width, height, chunks, scheme);
    if (!success || !rgba) {
        if (rgba) free(rgba);
        return nullptr;
    }

    jobject bmp = create_premultiplied_bitmap(env, rgba, width, height);
    free(rgba);
    return bmp;
}

static jobjectArray decode_spi_buffer_frames_internal(
        JNIEnv* env,
        const uint8_t* file_buf,
        size_t file_size)
{
    ensure_libs();
    if (!maet_init || !maetd_create || !maetd_decode || !maetd_config || !maetd_clone) {
        LOGE("Required libmaet decoder symbols missing");
        return nullptr;
    }

    if (maet_init() != 0 || !file_buf || file_size < 8) {
        return nullptr;
    }

    uint64_t param_1[2] = {1, 0};
    int* ctx = maetd_create(param_1, 0);
    if (!ctx) return nullptr;

    std::vector<jobject> bitmaps;
    size_t offset = 0;
    int stat[8] = { 0 };

    auto clone_current_frame = [&]() {
        int width = 0, height = 0;
        int size4 = 4;
        maetd_config(ctx, 0xc9, (uint32_t*)&width, &size4);
        size4 = 4;
        maetd_config(ctx, 0xca, (uint32_t*)&height, &size4);
        if (width <= 0 || height <= 0) return;

        size_t rgba_size = (size_t)width * (size_t)height * 4;
        uint8_t* rgba = (uint8_t*)malloc(rgba_size);
        if (!rgba) return;
        memset(rgba, 0, rgba_size);

        ImgbDesc imgb;
        memset(&imgb, 0, sizeof(imgb));
        imgb.width      = width;
        imgb.height     = height;
        imgb.height2    = height;
        imgb.colorspace = 500;
        imgb.stride     = width * 4;
        imgb.buffer     = rgba;

        if (maetd_clone(ctx, &imgb) >= 0) {
            jobject bmp = create_premultiplied_bitmap(env, rgba, width, height);
            if (bmp) bitmaps.push_back(bmp);
        }
        free(rgba);
    };

    while (offset + 4 <= file_size) {
        uint32_t chunk_size = *(const uint32_t*)(file_buf + offset);
        if (chunk_size == 0 || offset + 4 + chunk_size > file_size) break;

        BitbDesc bitb;
        memset(&bitb, 0, sizeof(bitb));
        bitb.data = const_cast<uint8_t*>(file_buf + offset + 4);
        bitb.size = chunk_size;

        memset(stat, 0, sizeof(stat));
        int ret = maetd_decode(ctx, &bitb, stat);
        if (ret >= 0 && (stat[2] == 2 || stat[2] == 18)) {
            clone_current_frame();
        }
        offset += 4 + chunk_size;
    }

    if (bitmaps.empty()) {
        clone_current_frame();
    }

    if (maetd_delete) maetd_delete(ctx);

    if (bitmaps.empty()) return nullptr;

    jclass bitmapClass = env->FindClass("android/graphics/Bitmap");
    jobjectArray arr = env->NewObjectArray((jsize)bitmaps.size(), bitmapClass, nullptr);
    for (size_t i = 0; i < bitmaps.size(); i++) {
        env->SetObjectArrayElement(arr, (jsize)i, bitmaps[i]);
        env->DeleteLocalRef(bitmaps[i]);
    }
    return arr;
}

// ---------------------------------------------------------------------------
// JNI: decodeSpiFrames
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiFrames(
        JNIEnv *env, jobject /*thiz*/, jstring spiPath)
{
    if (!spiPath) return nullptr;
    const char *spi = env->GetStringUTFChars(spiPath, nullptr);
    std::vector<uint8_t> file_buf;
    bool ok = read_file_bytes(spi, file_buf);
    env->ReleaseStringUTFChars(spiPath, spi);
    if (!ok) return nullptr;

    return decode_spi_buffer_frames_internal(env, file_buf.data(), file_buf.size());
}

// ---------------------------------------------------------------------------
// JNI: decodeSpiBytesFrames
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jobjectArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_decodeSpiBytesFrames(
        JNIEnv *env, jobject /*thiz*/, jbyteArray spiBytes)
{
    if (!spiBytes) return nullptr;
    jsize len = env->GetArrayLength(spiBytes);
    if (len < 8) return nullptr;

    std::vector<uint8_t> buf((size_t)len);
    env->GetByteArrayRegion(spiBytes, 0, len, (jbyte*)buf.data());
    return decode_spi_buffer_frames_internal(env, buf.data(), buf.size());
}

// ---------------------------------------------------------------------------
// JNI: encodeBitmapToSpiBytes
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_encodeBitmapToSpiBytes(
        JNIEnv *env,
        jobject /*thiz*/,
        jobject bitmap,
        jint qp,
        jboolean shortSqh,
        jboolean useSbac,
        jint complexity)
{
    std::vector<uint8_t> rgba;
    int width = 0, height = 0;
    std::string err;
    if (!extract_straight_rgba_from_bitmap(env, bitmap, rgba, width, height, err)) {
        LOGE("encodeBitmapToSpiBytes extract failed: %s", err.c_str());
        return nullptr;
    }

    std::vector<uint8_t> spi_bytes;
    int hdr_size = 0, frm_size = 0;
    if (!encode_rgba_to_spi_bytes(
            rgba.data(), width, height,
            (int)qp, shortSqh == JNI_TRUE, useSbac == JNI_TRUE, (int)complexity,
            spi_bytes, hdr_size, frm_size, err)) {
        LOGE("encodeBitmapToSpiBytes encode failed: %s", err.c_str());
        return nullptr;
    }

    jbyteArray out = env->NewByteArray((jsize)spi_bytes.size());
    if (out) {
        env->SetByteArrayRegion(out, 0, (jsize)spi_bytes.size(), (const jbyte*)spi_bytes.data());
    }
    return out;
}

// ---------------------------------------------------------------------------
// JNI: encodeBitmapToSpi (Write .spi file directly)
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jstring JNICALL
Java_org_crazyromteam_maetplayer_MaetDecoder_encodeBitmapToSpi(
        JNIEnv *env,
        jobject /*thiz*/,
        jobject bitmap,
        jstring outPath,
        jint qp,
        jboolean shortSqh,
        jboolean useSbac,
        jint complexity)
{
    if (!outPath) {
        return env->NewStringUTF("Error: output path is null");
    }

    std::vector<uint8_t> rgba;
    int width = 0, height = 0;
    std::string err;
    if (!extract_straight_rgba_from_bitmap(env, bitmap, rgba, width, height, err)) {
        std::string msg = "Error: " + err;
        return env->NewStringUTF(msg.c_str());
    }

    std::vector<uint8_t> spi_bytes;
    int hdr_size = 0, frm_size = 0;
    if (!encode_rgba_to_spi_bytes(
            rgba.data(), width, height,
            (int)qp, shortSqh == JNI_TRUE, useSbac == JNI_TRUE, (int)complexity,
            spi_bytes, hdr_size, frm_size, err)) {
        std::string msg = "Error: " + err;
        return env->NewStringUTF(msg.c_str());
    }

    const char* out = env->GetStringUTFChars(outPath, nullptr);
    int fd = open(out, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) {
        env->ReleaseStringUTFChars(outPath, out);
        return env->NewStringUTF("Error: could not open output file for writing");
    }

    size_t written = 0;
    while (written < spi_bytes.size()) {
        ssize_t n = write(fd, spi_bytes.data() + written, spi_bytes.size() - written);
        if (n <= 0) break;
        written += (size_t)n;
    }
    close(fd);
    env->ReleaseStringUTFChars(outPath, out);

    if (written != spi_bytes.size()) {
        return env->NewStringUTF("Error: incomplete write to output file");
    }

    std::string result = "OK | " + std::to_string(width) + "x" + std::to_string(height) +
                         " | Header: " + std::to_string(hdr_size) + "B" +
                         " | Frame: " + std::to_string(frm_size) + "B" +
                         " | Total: " + std::to_string(spi_bytes.size()) + "B";
    return env->NewStringUTF(result.c_str());
}

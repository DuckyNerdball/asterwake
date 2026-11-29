// The page worker owns the runtime. Its redraw thread publishes into a single latest-frame buffer.
#if defined(__ANDROID__) || defined(COMPANION_UNIT_TEST)
#include "dm.h"
#include "companion.h"
#include "companion_image.h"
#include <sys/stat.h>
#include <unistd.h>
#include "companion_services.h"

_Atomic int companion_waiting;
static AwRt *runtime;
static companion_image *image;
static _Atomic int pulse;
static pthread_mutex_t frame_lock = PTHREAD_MUTEX_INITIALIZER;
static uint32_t *frame;
static unsigned width, height;
static int fresh;

// ponytail: guest heap only until the host's checked copy (dm_guest_copy_checked, the host-changes group) is in; then dm_guest_read/write_checked again
static int guest_read(void *user, uint64_t address, void *out, size_t size) {
    return !dm_guest_heap_read(address, out, size);
}
static int guest_write(void *user, uint64_t address, const void *in, size_t size) {
    return !dm_guest_heap_write(address, in, size);
}
static void heap_range(void *user, uint64_t *base, uint64_t *length) {
    size_t size;
    dm_guest_heap_range(base, &size);
    *length = size;
}
static void publish(void *user, uint32_t w, uint32_t h, const uint32_t *pixels, const int32_t rect[4]) {
    if (!w || !h || (uint64_t)w * h > (16u << 20)) return;
    pthread_mutex_lock(&frame_lock);
    if (w != width || h != height) {
        uint32_t *resized = realloc(frame, (size_t)w * h * 4);
        if (!resized) { pthread_mutex_unlock(&frame_lock); return; }
        frame = resized; width = w; height = h; rect = NULL;
    }
    uint32_t x = 0, y = 0, end_x = w, end_y = h;
    if (rect && rect[0] >= 0 && rect[1] >= 0 && rect[2] > 0 && rect[3] > 0 &&
        (uint64_t)rect[0] + rect[2] <= w && (uint64_t)rect[1] + rect[3] <= h) {
        x = rect[0]; y = rect[1]; end_x = x + rect[2]; end_y = y + rect[3];
    }
    for (; y < end_y; y++) {
        size_t row = (size_t)y * w;
        for (unsigned i = x; i < end_x; i++) {
            uint32_t c = pixels[row + i];
            frame[row + i] = (c & 0xff00ff00) | ((c >> 16) & 255) | ((c & 255) << 16);
        }
    }
    fresh = 1;
    pthread_mutex_unlock(&frame_lock);
}
static void whole(void *u, uint32_t w, uint32_t h, const uint32_t *pixels) { publish(u, w, h, pixels, NULL); }
static void clear(void *u) {
    pthread_mutex_lock(&frame_lock);
    free(frame); frame = NULL; width = height = 0; fresh = 0;
    pthread_mutex_unlock(&frame_lock);
}
static void haptic(void *u, float amp, uint32_t ms, int respect_system, int kind) {
    atomic_store(&pulse, 1 + kind + (respect_system ? 16 : 0));
}
void nxhost_companion_arm(void) { atomic_store(&companion_waiting, 1); }

// 0 while waiting for a game frame, 1 when loaded, -1 when the manifest cannot be used.
int nxhost_companion_open(const char *path, const char *data, uint64_t title, const char *build, int w, int h) {
    if (atomic_load_explicit(&companion_waiting, memory_order_acquire)) return 0;
    module_t *main = NULL;
    for (int i = 0; i < g_nmod; i++) if (g_mod[i].loaded && !strcmp(g_mod[i].name, "main")) { main = &g_mod[i]; break; }
    if (!main) return -1;
    AwRtConfig c = {.package_dir = path, .title_id = title, .data_dir = data, .build_id_hex = main->build_id,
        .main_base = (uintptr_t)main->base, .main_size = main->size, .panel_w = w, .panel_h = h,
        .save_dir = getenv("DM_SAVE"), .romfs_overlay_dirs = getenv("DM_ROMFS_OVERLAY"),
        .services = companion_services(),
        .memory = {.read = guest_read, .write = guest_write, .heap_range = heap_range},
        .ui = {.publish_ui = whole, .publish_ui_partial = publish, .clear_ui = clear},
        .haptics = {.pulse = haptic}, .log_level = 2};
    if (build && *main->build_id && !strncasecmp(build, main->build_id, strlen(main->build_id))) c.build_id_hex = build;
    const char *romfs = getenv("DM_ROMFS");
    struct stat st;
    if (romfs && !stat(romfs, &st) && S_ISDIR(st.st_mode)) c.romfs_dir = romfs;
    else if (romfs && (image = companion_image_open(romfs))) companion_image_provider(image, &c.romfs);
    runtime = aw_companion_create(&c);
    if (!runtime) { companion_image_close(image); image = NULL; }
    return runtime ? 1 : -1;
}
void nxhost_companion_close(void) {
    atomic_store(&companion_waiting, 0);
    aw_companion_destroy(runtime); runtime = NULL;
    companion_image_close(image); image = NULL;
    companion_services_close();
    clear(NULL); atomic_store(&pulse, 0);
}
void nxhost_companion_tick(void) { if (runtime && !dm_guest_suspended()) aw_companion_tick(runtime); }
void nxhost_companion_present(int shown) {
    if (runtime) aw_companion_set_present(runtime, shown);
    if (!shown) atomic_store(&pulse, 0);
}
void nxhost_companion_panel(int w, int h) { if (runtime && w > 0 && h > 0) aw_companion_set_panel(runtime, w, h); }
void nxhost_companion_touch(int id, int x, int y, int down) {
    if (runtime) aw_companion_touch(runtime, id, x < 0 ? 0 : x, y < 0 ? 0 : y, down);
}
int nxhost_companion_haptic(void) { return atomic_exchange(&pulse, 0); }
uint64_t nxhost_companion_frame_size(void) {
    pthread_mutex_lock(&frame_lock);
    uint64_t size = ((uint64_t)width << 32) | height;
    pthread_mutex_unlock(&frame_lock);
    return size;
}
int nxhost_companion_frame(void *rgba, size_t bytes, int w, int h, int refresh) {
    pthread_mutex_lock(&frame_lock);
    int copy = rgba && frame && (fresh || refresh) && width == (unsigned)w && height == (unsigned)h && bytes >= (size_t)width * height * 4;
    if (copy) { memcpy(rgba, frame, (size_t)width * height * 4); fresh = 0; }
    pthread_mutex_unlock(&frame_lock);
    return copy;
}
#endif

// Exercise the host boundary independently of the redraw worker and Android window.
#include <assert.h>
#include "../companion.c"

static module_t main_module;
module_t *g_mod = &main_module;
int g_nmod = 1;
__thread dm_guest_local_memory dm_guest_local;
static int ticks, paused, creates, closes;
static AwRtConfig config;
int dm_guest_suspended(void) { return paused; }
void dm_guest_heap_range(uint64_t *base, size_t *len) { *base = 0; *len = 0; }
int dm_guest_copy_checked(uint64_t addr, void *p, size_t len, int write, const dm_guest_local_memory *t) {
    assert(t == &dm_guest_local);
    return -1;
}
AwRt *aw_companion_create(const AwRtConfig *cfg) { config = *cfg; creates++; return (AwRt *)&config; }
void aw_companion_destroy(AwRt *rt) { if (rt) closes++; }
void aw_companion_tick(AwRt *rt) { assert(rt); ticks++; }
void aw_companion_set_panel(AwRt *rt, unsigned w, unsigned h) { assert(rt && w && h); }
void aw_companion_touch(AwRt *rt, unsigned id, unsigned x, unsigned y, int down) { assert(rt); }
void aw_companion_set_present(AwRt *rt, int shown) { assert(rt); }
AwRtServices companion_services(void) { return (AwRtServices){0}; }
void companion_services_close(void) {}
companion_image *companion_image_open(const char *path) { return NULL; }
void companion_image_provider(companion_image *image, AwRtRomfs *provider) { assert(0); }
void companion_image_close(companion_image *image) { assert(!image); }

int main(void) {
    strcpy(main_module.name, "main");
    main_module.loaded = 1;
    companion_frame_tick(1);
    nxhost_companion_tick();
    assert(creates == 0 && ticks == 0);
    nxhost_companion_arm();
    companion_frame_tick(0);
    assert(nxhost_companion_open("pkg", "data", 1, "", 8, 4) == 0 && !creates);
    companion_frame_tick(2);
    assert(nxhost_companion_open("pkg", "data", 1, "", 8, 4) == 1 && creates == 1);
    uint32_t source[] = {0xff123456, 0xff345678}, out[2];
    config.ui.publish_ui(NULL, 2, 1, source);
    assert(nxhost_companion_frame_size() == (2ull << 32) + 1);
    assert(!nxhost_companion_frame(out, 4, 2, 1, 0));
    assert(nxhost_companion_frame(out, sizeof out, 2, 1, 0));
    assert(out[0] == 0xff563412 && out[1] == 0xff785634);
    assert(!nxhost_companion_frame(out, sizeof out, 2, 1, 0));
    source[0] = source[1] = 0xffabcdef;
    config.ui.publish_ui_partial(NULL, 2, 1, source, (int32_t[]){1,0,1,1});
    assert(nxhost_companion_frame(out, sizeof out, 2, 1, 0));
    assert(out[0] == 0xff563412 && out[1] == 0xffefcdab);
    assert(nxhost_companion_frame(out, sizeof out, 2, 1, 1));
    config.haptics.pulse(NULL, .5f, 10, 1, 7);
    assert(nxhost_companion_haptic() == 24 && nxhost_companion_haptic() == 0);
    paused = 1; nxhost_companion_tick(); assert(ticks == 0);
    paused = 0; nxhost_companion_tick(); assert(ticks == 1);
    nxhost_companion_close();
    assert(closes == 1 && !nxhost_companion_frame_size());
    puts("companion: OK");
}

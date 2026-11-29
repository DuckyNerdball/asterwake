// A vertex-only rasterizer-discard draw skins directly into the guest buffers.
// The capture variant has its own shader identity. Its declarations and stores
// are added when the pipeline requests a module, after vertex/texture retyping.
#include "vka_tf.h"
#include "../nvn/nvn_hmap.h"

static nvn_hmap replay_layouts = {.klen = 8};

int vka_tf_restore_layout(void *data, size_t size) {
    if (size != sizeof(vka_tf_record)) return 0;
    vka_tf_record *record = data;
    const vka_tf_layout *l = &record->layout;
    unsigned streams = 0;
    for (unsigned b = 0; b < 4; b++) {
        if (l->count[b] > 128) return 0;
        unsigned words = 0;
        for (unsigned i = 0; i < l->count[b]; i++) {
            unsigned n = l->components[b][i];
            if (l->location[b][i] >= 32 || n < 1 || n > 4) return 0;
            words += n;
        }
        if (4 * words != l->stride[b]) return 0;
        streams += words != 0;
    }
    if (!streams) return 0;
    const vka_tf_layout *old = nvn_hm_get(&replay_layouts, record->key);
    if (old) return !memcmp(old, l, sizeof *l);
    nvn_hm_put(&replay_layouts, record->key, &record->layout);
    return 1;
}

int vka_tf_stage_layout(const uint8_t key[8], const uint8_t *ctl, size_t size, vka_tf_layout *layout) {
    if (ctl) return vka_tf_layout_read(ctl, size, layout);
    const vka_tf_layout *saved = nvn_hm_get(&replay_layouts, key);
    if (!saved) return 0;
    *layout = *saved;
    int streams = 0;
    for (unsigned b = 0; b < 4; b++) streams += saved->stride[b] != 0;
    return streams;
}

#ifdef __ANDROID__
#include "vka_spvpatch.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef struct tf_module {
    uint32_t vin_u, vin_s;
    uint64_t tex_u, tex_s;
    VkShaderModule module;
    struct tf_module *next;
} tf_module;
typedef struct tf_variant {
    vka_shader shader;
    const vka_shader *base;
    vka_tf_layout layout;
    uint32_t bindings;
    tf_module *modules;
    struct tf_variant *next;
} tf_variant;
static tf_variant *variants;  // created on the replay thread, retained with their pipelines
static pthread_mutex_t module_mu = PTHREAD_MUTEX_INITIALIZER;
// Only the replay thread prepares and binds draws. Pipeline workers read the
// immutable layout, never these draw-specific descriptors.
static VkDescriptorBufferInfo desc[5];
static uint32_t bound;

int vka_tf_enabled(void) {
    return V.vstores && VKA_ENV("DM_VK_TF", V.vstores);
}
uint32_t vka_tf_bindings(const vka_shader *s) {
    return ((const tf_variant *)s)->bindings;
}
static tf_variant *variant(vka_shader *s, const prog_t *p, unsigned *over_limit) {
    for (tf_variant *v = variants; v; v = v->next) if (v->base == s) return v;
    if (!p || vka_shader_is_variant(s) || (s->e->flags & DMSH_VK_F_SUBGROUP)) return NULL;
    // SetShaders saved the hashed control bytes. Match the stage by key since
    // NVNprogram stores a list of stages in the order supplied by the guest.
    vka_tf_layout layout;
    int streams = 0;
    for (unsigned i = 0; i < p->nstage && i < 6; i++) {
        uint8_t key[8]; uint32_t size;
        if (!prog_key(p, i, key) || vka_shlib_key(key) != s->key) continue;
        const uint8_t *ctl = nvn_prog_ctl(p, i, &size);
        streams = vka_tf_stage_layout(key, ctl, size, &layout);
        break;
    }
    if (!streams) return NULL;
    // Set 1 uses update-after-bind limits. Set 2, when present, has one vertex-visible storage buffer.
    unsigned stores = 1 + streams + (vka_bindless_layout() && vka_pfb_layout());
    unsigned resources = stores;
    for (unsigned i = 0; i < s->e->bind_count; i++) {
        const dmsh_vk_bind *b = &s->b[i];
        if (b->set != DMSH_VK_SET_DRAW || b->kind == DMSH_VK_KIND_TEX_POOL || b->kind == DMSH_VK_KIND_SAMP_POOL) continue;
        unsigned count = b->count ? b->count : 1;
        if (b->desc != VK_DESCRIPTOR_TYPE_SAMPLER) resources += count;
        if (b->desc == VK_DESCRIPTOR_TYPE_STORAGE_BUFFER) stores += count;
    }
    if (resources > V.props.limits.maxPerStageResources) {
        *over_limit = resources;
        return NULL;
    }
    if (stores > V.props.limits.maxPerStageDescriptorStorageBuffers || stores > V.props.limits.maxDescriptorSetStorageBuffers) return NULL;
    tf_variant *v = calloc(1, sizeof *v);
    if (!v) return NULL;
    v->base = s;
    v->shader = (vka_shader){.key = s->key ^ VKA_TF_KEY_XOR, .e = s->e, .b = s->b,
                             .lib = s->lib, .c1 = s->c1, .c1_len = s->c1_len, .own_mod = 1};
    v->layout = layout; v->bindings = 1;
    for (unsigned i = 0; i < 4; i++) if (layout.stride[i]) v->bindings |= 2u << i;
    v->next = variants; variants = v;
    VLOG("transform feedback: VS %016llx, byte strides %u/%u/%u/%u",
         (unsigned long long)s->key, layout.stride[0], layout.stride[1], layout.stride[2], layout.stride[3]);
    return v;
}
VkShaderModule vka_tf_module(vka_shader *s, const vka_gkey *k) {
    tf_variant *v = (tf_variant *)s;
    pthread_mutex_lock(&module_mu);
    for (tf_module *m = v->modules; m; m = m->next) {
        if (m->vin_u == k->vin_u && m->vin_s == k->vin_s && m->tex_u == k->tex_u[0] && m->tex_s == k->tex_s[0]) {
            pthread_mutex_unlock(&module_mu);
            return m->module;
        }
    }
    size_t nb = 0, nw = 0;
    char err[192] = "missing base module";
    const dmsh_vk_module *base = vka_shlib_module(s->lib, s->e, DMSH_VK_MOD_BASE);
    uint32_t *w = base ? vka_shlib_spirv(s->lib, base, &nb, err, sizeof err) : NULL;
    nw = nb / 4;
    if (w && (k->vin_u || k->vin_s)) {
        uint32_t *typed = vka_spv_vin_retype(w, nw, k->vin_u, k->vin_s, &nw, err, sizeof err);
        free(w); w = typed;
    }
    if (w && (k->tex_u[0] || k->tex_s[0])) {
        uint32_t *typed = vka_spv_img_retype(w, nw, 0, k->tex_u[0], k->tex_s[0], &nw, err, sizeof err);
        free(w); w = typed;
    }
    uint32_t *capture = w ? vka_tf_spv(w, nw, &v->layout, &nw, err, sizeof err) : NULL;
    free(w);
    VkShaderModule mod = VK_NULL_HANDLE;
    tf_module *m = calloc(1, sizeof *m);
    if (m && capture) {
        VkShaderModuleCreateInfo ci = {VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO, .codeSize = 4 * nw, .pCode = capture};
        VkResult r = vk.vkCreateShaderModule(V.dev, &ci, NULL, &mod);
        if (r) { mod = VK_NULL_HANDLE; snprintf(err, sizeof err, "vkCreateShaderModule %d", r); }
    }
    free(capture);
    if (!mod) VRED("transform feedback: VS %016llx capture module: %s", (unsigned long long)s->e->key, m ? err : "out of memory");
    if (m) {
        *m = (tf_module){k->vin_u, k->vin_s, k->tex_u[0], k->tex_s[0], mod, v->modules};
        v->modules = m;
    }
    pthread_mutex_unlock(&module_mu);
    return mod;
}

void vka_tf_state(vka_tf_queue *q, VkCommandBuffer cb, const p_tf_state *s) {
    if (!cb || !vka_tf_enabled()) { q->initialized = 0; return; }
    // A resume with a control address can start on another queue. A null
    // resume continues this queue's paused state.
    if (!q->initialized && s->what != 0 && !(s->what == 3 && s->ctl)) return;
    if (!q->job.buf && !vka_static(TF_JOB_WORDS * 4, V.sb_align, &q->job)) return;
    vka_disp_settle(cb);
    vka_rp_end();
    VkDeviceSize live = q->job.off + 32;
    if (s->what == 0) {
        const uint32_t initial[8] = {0, 0, 0, 0, 0, 1, 0, 0};
        vk.vkCmdUpdateBuffer(cb, q->job.buf, live, sizeof initial, initial);
    } else if (s->ctl) {
        VkBuffer buf; VkDeviceSize off;
        if (s->ctl > UINT64_MAX - 32 || !vka_addr(s->ctl, 32, &buf, &off, NULL) || (off & 3)) {
            if (s->what == 3) q->initialized = 0;
            VRED_ONCE("transform feedback control buffer outside placed memory or unaligned");
            return;
        }
        if (s->what == 3) {
            VkBufferCopy r = {off, live, 32}; vk.vkCmdCopyBuffer(cb, buf, q->job.buf, 1, &r);
        } else {
            VkBufferCopy r = {live, off, 32}; vk.vkCmdCopyBuffer(cb, q->job.buf, buf, 1, &r);
            vka_tex_gw_opaque(s->ctl, 32);
        }
    }
    vka_barrier(cb);
    q->initialized = 1;
}

vka_shader *vka_tf_prepare(const vka_dstate *d, vka_shader *const sh[], const p_draw *dw, unsigned *over_limit) {
    *over_limit = 0;
    vka_tf_queue *q = vka_tf_current();
    if (!q->initialized || !dw || dw->ind || dw->mdi_cnt || sh[2] || sh[3] || sh[4]) return NULL;
    unsigned prim = dw->prim == NVN_DRAW_PRIMITIVE_POINTS ? 1 : dw->prim == NVN_DRAW_PRIMITIVE_LINES ? 2 :
                    dw->prim == NVN_DRAW_PRIMITIVE_TRIANGLES ? 3 : 0;
    if (!prim || dw->count < (int)prim || dw->instances < 0) return NULL;
    uint32_t per = dw->count - dw->count % prim;
    uint64_t requested = (uint64_t)per * (dw->instances ? dw->instances : 1);
    if (requested > UINT32_MAX) return NULL;
    tf_variant *v = variant(sh[0], d->bst[0], over_limit);
    if (!v) return NULL;
    uint32_t args[TF_JOB_WORDS - TF_FIRST] = {dw->first, per, dw->base_instance, (uint32_t)requested, prim};
    desc[0] = (VkDescriptorBufferInfo){q->job.buf, q->job.off, TF_JOB_WORDS * 4};
    for (unsigned i = 0; i < 4; i++) if (v->layout.stride[i]) {
        const p_tf_bind *s = &q->stream[i];
        VkBuffer buf; VkDeviceSize off;
        if (!s->addr || !s->size || s->size > UINT32_MAX || s->addr > UINT64_MAX - s->size ||
            !vka_addr(s->addr, s->size, &buf, &off, NULL) || (off & 3)) return NULL;
        VkDeviceSize prefix = off % V.sb_align;
        if (prefix + s->size > V.sb_range) return NULL;
        desc[i + 1] = (VkDescriptorBufferInfo){buf, off - prefix, prefix + s->size};
        args[TF_CAPACITY - TF_FIRST + i] = (uint32_t)s->size;
        args[TF_PREFIX - TF_FIRST + i] = (uint32_t)(prefix / 4);
    }
    bound = v->bindings;
    VkCommandBuffer cb = vka_rp_cb();
    vka_rp_end();
    VkBufferCopy r = {q->job.off + 32, q->job.off, 32};
    vk.vkCmdCopyBuffer(cb, q->job.buf, q->job.buf, 1, &r);
    vk.vkCmdUpdateBuffer(cb, q->job.buf, q->job.off + TF_FIRST * 4, sizeof args, args);
    vka_barrier(cb);
    return &v->shader;
}
int vka_tf_descriptors(VkWriteDescriptorSet writes[5], VkDescriptorBufferInfo buffers[5]) {
    int n = 0;
    for (unsigned i = 0; i < 5; i++) if (bound & (1u << i)) {
        buffers[n] = desc[i];
        writes[n] = (VkWriteDescriptorSet){VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET, .dstBinding = TF_JOB_BINDING + i,
            .descriptorCount = 1, .descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, .pBufferInfo = &buffers[n]};
        n++;
    }
    return n;
}
void vka_tf_written(void) {
    static int first = 1;
    if (first) { VLOG("transform feedback: first capture draw recorded"); first = 0; }
    vka_tf_queue *q = vka_tf_current();
    for (unsigned i = 0; i < 4; i++) if (bound & (2u << i)) vka_tex_gw_opaque(q->stream[i].addr, q->stream[i].size);
}
#endif

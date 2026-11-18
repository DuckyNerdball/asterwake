// Prewarm resolves all stages of a key against one mapping. With an empty prepared library the
// layer owns the original task/mesh entry. Pin it until layer_make has copied that entry.
static const vka_shlib *pw_library(vka_lyh **held) {
    *held = NULL;
    if (!lib_ready()) return NULL;
    if (!g_lib_empty) return &g_lib;
    *held = vka_ly_get(&g_ly);
    return *held ? (*held)->obj : NULL;
}
static vka_shader *pw_make_shader(const vka_shlib *L, uint64_t key) {
    return L == &g_lib ? vka_shader_make(L, key) : layer_make(L, key);
}
// Each generated stage has one of three key tags. An ordinary key takes precedence.
// The caller checks the literal key before checking these possible parents in order.
static const dmsh_vk_entry *pw_memu_parent(const vka_shlib *L, uint64_t key, int form) {
    static const uint64_t tag[] = {VKA_MEMU_KEY_CS, VKA_MEMU_KEY_CS ^ VKA_MEMU_KEY_GL, VKA_MEMU_KEY_VS};
    const dmsh_vk_entry *e = vka_shlib_find(L, key ^ tag[form]);
    if (!e || (e->stage != DMSH_VK_STAGE_TS && e->stage != DMSH_VK_STAGE_MS)) return NULL;
    if (form == 1 && !(e->flags & DMSH_VK_F_GL_DEPTH)) return NULL;
    if (form == 2 && e->stage != DMSH_VK_STAGE_MS) return NULL;
    return e;
}
static vka_shader *pw_resolve_shader(const vka_shlib *L, uint64_t key) {
    if (V.memu && !vka_shlib_find(L, key)) {
        for (int i = 0; i < 3; i++) {
            const dmsh_vk_entry *e = pw_memu_parent(L, key, i);
            if (!e) continue;
            vka_shader *s = pw_make_shader(L, e->key);
            if (!s) continue;
            vka_shader *derived = i < 2 ? vka_memu_cs_of(s, i == 1) : vka_memu_vs_of(s);
            if (derived) return derived;
            break;
        }
    }
    return pw_make_shader(L, key);
}
vka_shader *vka_shader_by_key(uint64_t key) {
    vka_lyh *held;
    const vka_shlib *L = pw_library(&held);
    vka_shader *s = L ? pw_resolve_shader(L, key) : NULL;
    vka_ly_put(&g_ly, held);
    if (!s && L == &g_lib) {
        held = vka_ly_get(&g_ly);
        if (held) s = pw_resolve_shader(held->obj, key);
        vka_ly_put(&g_ly, held);
    }
    return s;
}
int vka_shader_memu_key(uint64_t key) {
    vka_lyh *held;
    const vka_shlib *L = pw_library(&held);
    int derived = 0;
    if (L && !vka_shlib_find(L, key))
        for (int i = 0; i < 3 && !derived; i++) derived = pw_memu_parent(L, key, i) != NULL;
    vka_ly_put(&g_ly, held);
    return derived;
}

int vka_shader_lib_has(uint64_t key) { return lib_ready() && vka_shlib_find(&g_lib, key) != NULL; }

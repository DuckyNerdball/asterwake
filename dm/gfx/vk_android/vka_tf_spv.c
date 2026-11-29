// Append a capture function to the prepared vertex module. Calling it on each
// return preserves shader control flow and captures the final output bit patterns.
#include "vka_tf.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

int vka_tf_layout_read(const uint8_t *ctl, size_t size, vka_tf_layout *l) {
    memset(l, 0, sizeof *l);
    if (!ctl || size < 0x6ec) return 0;
    uint32_t header[2];
    memcpy(header, ctl, sizeof header);
    if (header[0] != 0x98761234 || header[1] != 1) return 0;
    memcpy(l->stride, ctl + 0x6dc, sizeof l->stride);
    int active = 0;
    for (int b = 0; b < 4; b++) {
        if (!l->stride[b]) continue;
        unsigned count = ctl[0x6e8 + b], words = 0;
        if (!count || count > 128) return 0;
        l->count[b] = count;
        for (unsigned i = 0; i < count; i++) {
            unsigned loc = ctl[0xdc + b * 128 + i], n = ctl[0x4dc + b * 128 + i];
            if (loc < 0x20 || loc >= 0x40 || n < 1 || n > 4) return 0;
            l->location[b][i] = loc - 0x20;
            l->components[b][i] = n;
            words += n;
        }
        if (4 * words != l->stride[b]) return 0;
        active++;
    }
    return active;
}

enum {
    MemoryModel=14, EntryPoint=15, TypeVoid=19, TypeBool=20, TypeInt=21, TypeFloat=22, TypeVector=23,
    TypeRuntimeArray=29, TypeStruct=30, TypePointer=32, TypeFunction=33, Constant=43,
    Function=54, FunctionEnd=56, FunctionCall=57, Variable=59, Load=61,
    AccessChain=65, Decorate=71, MemberDecorate=72, Extract=81, Bitcast=124,
    IAdd=128, ISub=130, IMul=132, UDiv=134, UMod=137, LogicalAnd=167, Select=169,
    IEqual=170, ULess=176, AtomicStore=228, SelectionMerge=247, Label=248, Branch=249, BranchConditional=250, Return=253
};
enum { Input=1, Uniform=2, Output=3, StorageBuffer=12, BuiltIn=11, Location=30 };
typedef struct { uint32_t *data; size_t n, cap; int failed; } words;
static void append(words *v, const uint32_t *p, size_t n) {
    if (v->failed || !n) return;
    if (v->n + n > v->cap) {
        size_t cap = (v->n + n) * 2;
        uint32_t *next = realloc(v->data, cap * sizeof *next);
        if (!next) { v->failed = 1; return; }
        v->data = next; v->cap = cap;
    }
    memcpy(v->data + v->n, p, n * sizeof *p); v->n += n;
}
#define EMIT(v, op, ...) do { uint32_t a_[] = {0, ##__VA_ARGS__}; \
    a_[0] = ((sizeof a_ / sizeof *a_) << 16) | (op); append(v, a_, sizeof a_ / sizeof *a_); } while (0)

typedef struct {
    words globals, code;
    uint32_t next, u32, boolean, word_ptr, job, constants[513];
} builder;
static uint32_t constant(builder *b, uint32_t n) {
    if (n >= sizeof b->constants / sizeof b->constants[0]) {
        uint32_t id = b->next++;
        EMIT(&b->globals, Constant, b->u32, id, n);
        return id;
    }
    uint32_t *id = &b->constants[n];
    if (!*id) { *id = b->next++; EMIT(&b->globals, Constant, b->u32, *id, n); }
    return *id;
}
static uint32_t binary(builder *b, int op, uint32_t a, uint32_t c) {
    uint32_t id = b->next++;
    EMIT(&b->code, op, op == ULess || op == IEqual || op == LogicalAnd ? b->boolean : b->u32, id, a, c);
    return id;
}
static uint32_t minimum(builder *b, uint32_t a, uint32_t c) {
    uint32_t cmp = binary(b, ULess, a, c), id = b->next++;
    EMIT(&b->code, Select, b->u32, id, cmp, a, c);
    return id;
}
static uint32_t address(builder *b, uint32_t buffer, uint32_t index) {
    uint32_t id = b->next++;
    EMIT(&b->code, AccessChain, b->word_ptr, id, buffer, constant(b, 0), index);
    return id;
}
static uint32_t read_word(builder *b, unsigned index) {
    uint32_t ptr = address(b, b->job, constant(b, index)), id = b->next++;
    EMIT(&b->code, Load, b->u32, id, ptr);
    return id;
}
static uint32_t begin_if(builder *b, uint32_t cond) {
    uint32_t body = b->next++, end = b->next++;
    EMIT(&b->code, SelectionMerge, end, 0);
    EMIT(&b->code, BranchConditional, cond, body, end);
    EMIT(&b->code, Label, body);
    return end;
}
static void end_if(builder *b, uint32_t end) {
    EMIT(&b->code, Branch, end); EMIT(&b->code, Label, end);
}
typedef struct { size_t def; uint32_t location, builtin; int component, in_entry; } symbol;
typedef struct { uint32_t var, type, scalar, width; } interface;
#define FAIL(...) do { snprintf(err, err_size, __VA_ARGS__); goto done; } while (0)
uint32_t *vka_tf_spv(const uint32_t *w, size_t nw, const vka_tf_layout *l,
                     size_t *out_words, char *err, size_t err_size) {
    builder b = {0}; words annotations = {0}, out = {0};
    symbol *sym = NULL; uint32_t *result = NULL;
    size_t ep = 0, types = 0, funcs = 0;
    uint32_t entry = 0, tvoid = 0, fn_void = 0, input_ptr = 0, tint = 0;
    unsigned scope = 1;  // Device with GLSL450; QueueFamily with the Vulkan memory model
    interface src[32] = {0}, builtin[2] = {0};
    if (nw < 5 || w[0] != 0x07230203 || !w[3] || w[3] > (1u << 22)) FAIL("invalid SPIR-V header");
    uint32_t bound = b.next = w[3];
    if (!(sym = calloc(bound, sizeof *sym))) FAIL("out of memory");
    for (size_t i = 5; i < nw;) {
        const uint32_t *x = w + i; unsigned op = x[0] & 0xffff, n = x[0] >> 16;
        if (!n || n > nw - i) FAIL("truncated SPIR-V instruction");
        if (op == MemoryModel && n == 3 && x[2] == 3) scope = 5;
        else if (op == EntryPoint) {
            if (ep || n < 4 || x[1] != 0) FAIL("expected one vertex entry point");
            ep = i; entry = x[2];
            const char *name = (const char *)(x + 3), *end = memchr(name, 0, (n - 3) * sizeof *x);
            if (!end) FAIL("unterminated entry point name");
            for (unsigned j = 4 + (unsigned)(end - name) / 4; j < n; j++) {
                if (x[j] >= bound) FAIL("invalid entry point interface ID");
                sym[x[j]].in_entry = 1;
            }
        } else if (op == Decorate && n >= 4 && x[1] < bound) {
            if (x[2] == Location && x[3] < 32) sym[x[1]].location = 1 + x[3];
            if (x[2] == BuiltIn) sym[x[1]].builtin = x[3];
            if (x[2] == 31 && x[3]) sym[x[1]].component = 1;
        } else if (op == MemberDecorate && n >= 5 && (x[3] == Location || (x[3] == BuiltIn && (x[4] == 42 || x[4] == 43)))) {
            FAIL("interface block with vertex indices or member locations");
        } else if (op >= TypeVoid && op <= 39 && n >= 2 && x[1] < bound) {
            if (!types) types = i;
            sym[x[1]].def = i;
            if (op == TypeVoid) tvoid = x[1];
            if (op == TypeBool) b.boolean = x[1];
            if (op == TypeInt && n == 4 && x[2] == 32) { if (x[3]) tint = x[1]; else b.u32 = x[1]; }
            if (op == TypeFunction && n == 3 && x[2] == tvoid) fn_void = x[1];
            if (op == TypePointer && n == 4 && x[2] == Input && x[3] == tint) input_ptr = x[1];
        } else if (op == Variable && !funcs && n >= 4 && x[1] < bound && x[2] < bound) {
            symbol *s = &sym[x[2]]; interface *v = NULL;
            if (x[3] == Output && s->location) v = &src[s->location - 1];
            if (x[3] == Input && (s->builtin == 42 || s->builtin == 43)) v = &builtin[s->builtin - 42];
            if (v) {
                if (v->var || s->component) FAIL("component-packed shader interface");
                const uint32_t *ptr = w + sym[x[1]].def;
                if ((*ptr & 0xffff) != TypePointer || *ptr >> 16 != 4 || ptr[3] >= bound) FAIL("invalid interface pointer");
                v->var = x[2]; v->type = ptr[3]; v->scalar = v->type; v->width = 1;
                const uint32_t *t = w + sym[v->type].def;
                if ((*t & 0xffff) == TypeVector && *t >> 16 == 4) { v->scalar = t[2]; v->width = t[3]; }
                if (v->scalar >= bound) FAIL("invalid interface scalar");
                t = w + sym[v->scalar].def;
                if (((*t & 0xffff) != TypeFloat && (*t & 0xffff) != TypeInt) || *t >> 16 < 3 || t[2] != 32 || v->width > 4)
                    FAIL("only 32-bit scalar and vector outputs can be captured");
            }
        } else if (op == Function && !funcs) funcs = i;
        i += n;
    }
    if (!ep || !types || !funcs || !fn_void) FAIL("missing vertex function");
    if (!b.u32) { b.u32 = b.next++; EMIT(&b.globals, TypeInt, b.u32, 32, 0); }
    if (!b.boolean) { b.boolean = b.next++; EMIT(&b.globals, TypeBool, b.boolean); }
    uint32_t iface[2 + 32 + 5], ni = 0;  // indices, captured outputs, storage buffers
    for (int i = 0; i < 2; i++) {
        if (!builtin[i].var) {
            if (!tint) { tint = b.next++; EMIT(&b.globals, TypeInt, tint, 32, 1); }
            if (!input_ptr) { input_ptr = b.next++; EMIT(&b.globals, TypePointer, input_ptr, Input, tint); }
            builtin[i] = (interface){b.next++, tint, tint, 1};
            EMIT(&b.globals, Variable, input_ptr, builtin[i].var, Input);
            EMIT(&annotations, Decorate, builtin[i].var, BuiltIn, 42u + i);
        }
        if (builtin[i].var >= bound || !sym[builtin[i].var].in_entry) iface[ni++] = builtin[i].var;
    }
    unsigned storage = w[1] >= 0x10300 ? StorageBuffer : Uniform;
    uint32_t array = b.next++, block = b.next++, block_ptr = b.next++;
    EMIT(&b.globals, TypeRuntimeArray, array, b.u32);
    EMIT(&b.globals, TypeStruct, block, array);
    EMIT(&annotations, Decorate, array, 6, 4);       // ArrayStride
    EMIT(&annotations, Decorate, block, storage == Uniform ? 3 : 2); // BufferBlock / Block
    EMIT(&annotations, MemberDecorate, block, 0, 35, 0); // Offset
    EMIT(&b.globals, TypePointer, block_ptr, storage, block);
    b.word_ptr = b.next++;
    EMIT(&b.globals, TypePointer, b.word_ptr, storage, b.u32);
    uint32_t buffer[5] = {0};
    for (unsigned i = 0; i < 5; i++) if (!i || l->stride[i - 1]) {
        buffer[i] = b.next++;
        EMIT(&b.globals, Variable, block_ptr, buffer[i], storage);
        EMIT(&annotations, Decorate, buffer[i], 34, 0); // DescriptorSet
        EMIT(&annotations, Decorate, buffer[i], 33, TF_JOB_BINDING + i);
        if (w[1] >= 0x10400) iface[ni++] = buffer[i];
    }
    b.job = buffer[0];
    uint32_t capture = b.next++;
    EMIT(&b.code, Function, tvoid, capture, 0, fn_void);
    EMIT(&b.code, Label, b.next++);
    uint32_t index[2];
    for (int i = 0; i < 2; i++) {
        uint32_t id = b.next++;
        EMIT(&b.code, Load, builtin[i].type, id, builtin[i].var);
        if (builtin[i].type != b.u32) { uint32_t u = b.next++; EMIT(&b.code, Bitcast, b.u32, u, id); id = u; }
        index[i] = binary(&b, ISub, id, read_word(&b, i ? TF_BASE_INSTANCE : TF_FIRST));
    }
    uint32_t per = read_word(&b, TF_PER_INSTANCE), primitive = read_word(&b, TF_PRIMITIVE);
    uint32_t linear = binary(&b, IAdd, binary(&b, IMul, index[1], per), index[0]);
    uint32_t limit = read_word(&b, TF_REQUESTED), offset[4] = {0};
    for (unsigned i = 0; i < 4; i++) if (l->stride[i]) {
        offset[i] = read_word(&b, i);
        uint32_t cap = read_word(&b, TF_CAPACITY + i);
        uint32_t bytes = binary(&b, ISub, cap, minimum(&b, cap, offset[i]));
        limit = minimum(&b, limit, binary(&b, UDiv, bytes, constant(&b, l->stride[i])));
    }
    limit = binary(&b, ISub, limit, binary(&b, UMod, limit, primitive));
    uint32_t valid = binary(&b, LogicalAnd, binary(&b, ULess, index[0], per), binary(&b, ULess, linear, limit));
    uint32_t end = begin_if(&b, valid);
    // Vulkan may invoke the same vertex more than once. All copies write the
    // same bits; relaxed atomics also cover duplicates of the first vertex.
    uint32_t store_scope = constant(&b, scope), relaxed = constant(&b, 0);
    for (unsigned i = 0; i < 4; i++) if (l->stride[i]) {
        uint32_t base = binary(&b, IAdd, read_word(&b, TF_PREFIX + i), binary(&b, UDiv, offset[i], constant(&b, 4)));
        base = binary(&b, IAdd, base, binary(&b, IMul, linear, constant(&b, l->stride[i] / 4)));
        unsigned word = 0;
        for (unsigned j = 0; j < l->count[i]; j++) {
            const interface *s = &src[l->location[i][j]];
            uint32_t val = b.next++;
            if (s->var) {
                if (!sym[s->var].in_entry) { iface[ni++] = s->var; sym[s->var].in_entry = 1; }
                EMIT(&b.code, Load, s->type, val, s->var);
            }
            for (unsigned c = 0; c < l->components[i][j]; c++, word++) {
                uint32_t u = val;
                if (c >= s->width) {
                    u = constant(&b, c == 3 ? 0x3f800000 : 0);
                } else {
                    if (s->width > 1) { u = b.next++; EMIT(&b.code, Extract, s->scalar, u, val, c); }
                    if (s->scalar != b.u32) { uint32_t bits = b.next++; EMIT(&b.code, Bitcast, b.u32, bits, u); u = bits; }
                }
                uint32_t dst = address(&b, buffer[i + 1], binary(&b, IAdd, base, constant(&b, word)));
                EMIT(&b.code, AtomicStore, dst, store_scope, relaxed, u);
            }
        }
    }
    end_if(&b, end);
    // Every invocation read the immutable snapshot. Only vertex zero advances the
    // live state. A GPU render condition that suppresses the draw advances nothing.
    uint32_t first_vertex = binary(&b, IEqual, index[0], constant(&b, 0));
    uint32_t first_instance = binary(&b, IEqual, index[1], constant(&b, 0));
    end = begin_if(&b, binary(&b, LogicalAnd, first_vertex, first_instance));
    for (unsigned i = 0; i < 4; i++) if (l->stride[i]) {
        uint32_t bytes = binary(&b, IMul, limit, constant(&b, l->stride[i]));
        uint32_t v = binary(&b, IAdd, offset[i], bytes);
        EMIT(&b.code, AtomicStore, address(&b, b.job, constant(&b, 8 + i)), store_scope, relaxed, v);
    }
    uint32_t verts = binary(&b, IAdd, read_word(&b, 4), limit);
    const uint32_t args[] = {verts, constant(&b, 1), constant(&b, 0), constant(&b, 0)};
    for (unsigned i = 0; i < 4; i++) {
        uint32_t ptr = address(&b, b.job, constant(&b, 12 + i));
        EMIT(&b.code, AtomicStore, ptr, store_scope, relaxed, args[i]);
    }
    end_if(&b, end);
    EMIT(&b.code, Return); EMIT(&b.code, FunctionEnd);

    append(&out, w, 5);
    int in_main = 0;
    for (size_t i = 5; i < nw;) {
        unsigned n = w[i] >> 16, op = w[i] & 0xffff;
        if (i == types) append(&out, annotations.data, annotations.n);
        if (i == funcs) append(&out, b.globals.data, b.globals.n);
        if (op == Function) in_main = n == 5 && w[i + 2] == entry;
        if (op == FunctionEnd) in_main = 0;
        if (in_main && op == Return) EMIT(&out, FunctionCall, tvoid, b.next++, capture);
        if (i == ep) {
            if (n + ni > 65535) FAIL("vertex entry point interface is full");
            uint32_t head = ((n + ni) << 16) | EntryPoint;
            append(&out, &head, 1); append(&out, w + i + 1, n - 1); append(&out, iface, ni);
        } else append(&out, w + i, n);
        i += n;
    }
    append(&out, b.code.data, b.code.n);
    if (out.failed || b.globals.failed || annotations.failed || b.code.failed) FAIL("out of memory");
    out.data[3] = b.next;
    result = out.data; out.data = NULL; *out_words = out.n;
done:
    free(sym); free(out.data); free(annotations.data); free(b.code.data); free(b.globals.data);
    return result;
}

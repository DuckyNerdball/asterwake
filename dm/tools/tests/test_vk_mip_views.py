"""Inspect the real replay's sampled view ranges for NVN textures sharing mip storage."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


DM = Path(__file__).resolve().parents[2]
VK = DM / "gfx/vk_android"
NVN = DM / "gfx/nvn"


@unittest.skipUnless(shutil.which("cc"), "C compiler required")
class MipViews(unittest.TestCase):
    def test_child_ranges_and_attached_mips(self):
        tex = (VK / "vka_tex.c").read_text()
        header = (VK / "vka.h").read_text()
        replay = [
            header.split("} vka_img;", 1)[1].split("// The layers", 1)[0],
            tex[tex.index("static VkImageViewType view_type("):tex.index("uint64_t nvn_pool_live(")],
            tex[tex.index("static VkComponentSwizzle swz1("):tex.index("// DM_VK_IMG_UPGRADE")],
            tex[tex.index("static int in_fb("):tex.index("// Texture ID id stands for an image")],
            tex[tex.index("typedef struct { int id; uint8_t dim; uint32_t ver, gen;"):tex.index("int vka_tex_id_in_pass_rec(")],
            tex[tex.index("static unsigned redirty_ids("):tex.index("static int img_rebase(")],
        ]
        harness = r'''
#include <assert.h>
#include <stdatomic.h>
#include <vulkan/vulkan_core.h>
#include "nvn_obj.h"
#include "vka_soft.h"
#define VLOG(...) ((void)0)
#define VLOGQ(g, ...) ((void)0)
#define LOGQ(g, ...) ((void)0)
#define LOG_ON(g) 0
typedef struct { VkFormat vk, view; } vka_fmt;
typedef struct vka_img {
    struct vka_img *par;
    VkImage img; VkImageAspectFlags aspect; vka_fmt f; nvn_texdesc d;
    uint32_t base, levels, lvk, vtrack, vmin, layers, w, h, samples;
    uint64_t serial;
} vka_img;
typedef struct { tex_t t; view_t v; uint8_t has_v, img; } treg_ent;
typedef struct { vka_img *im; } smap_ent;
static smap_ent mapped[4];
static smap_ent *map_get(uint64_t serial) { return &mapped[serial]; }
static treg_ent g_treg[4]; static int g_ntreg=4, *g_tdirty, g_ntd, g_tdcap; static uint8_t *g_tdflag;
static _Atomic uint32_t versions[4], *g_tver=versions, g_tgen;
static void dirty(int **ids, int *n, int *cap, uint8_t **flag, int max, int id) { ++*n; }
static int vka_fmt_of(int f, vka_fmt *out) { return 0; }
static uint32_t view_start, view_count;
static VkImageView image_view(vka_img *i, VkFormat f, VkImageViewType type, VkImageAspectFlags asp,
                              uint32_t lv, uint32_t nl, uint32_t a, uint32_t na, const VkComponentMapping *m,
                              VkFormat *actual) {
    view_start=lv; view_count=nl; return (VkImageView)(uintptr_t)1;
}
REPLAY
static void expect_view(vka_img *im, int base, int count, unsigned start, unsigned levels) {
    treg_ent e = {0};
    e.t.d=im->d;
    if (base >= 0) { e.has_v=1; e.v.set_levels=1; e.v.base_level=base; e.v.nlevels=count; }
    VkImageView v=view_of(&e, im, VK_IMAGE_VIEW_TYPE_2D, 0, VK_FORMAT_UNDEFINED, NULL);
    assert((v != VK_NULL_HANDLE) == (levels > 0));
    if (levels) { assert(view_start == start); assert(view_count == levels); }
}
int main(void) {
    vka_img p={.img=(VkImage)(uintptr_t)1,.aspect=VK_IMAGE_ASPECT_DEPTH_BIT,.levels=4,.layers=1};
    p.d=(nvn_texdesc){.target=NVN_TEXTURE_TARGET_2D,.format=0x33,.flags=0xc,.samples=1,
                      .width=7168,.height=7168,.depth=1,.levels=4};
    vka_img c=p;
    c.par=&p; c.d.width/=2; c.d.height/=2; c.d.levels=1;
    unsigned k=0; assert(nvn_tex_level_of(&p.d,&c.d,nvn_tex_parent_off(&c.d,1),&k) && k==1);
    c.lvk=k;
    expect_view(&p,-1,0,0,4);
    expect_view(&c,-1,0,1,1);
    expect_view(&c,0,3,1,1);
    expect_view(&c,1,1,0,0);
    uint32_t level=0; assert(vka_img_lv(&c,&level) && level==1);
    level=1; assert(!vka_img_lv(&c,&level));
    c.d.levels=2;
    assert(nvn_tex_level_of(&p.d,&c.d,nvn_tex_parent_off(&c.d,1),&k));
    expect_view(&c,-1,0,1,2); expect_view(&c,1,0,2,1);
    vka_img *attachment=&c;
    level=0; assert(vka_img_lv(&c,&level));
    vka_tex_feedback(&attachment,&level,1);
    assert(in_fb(&p)); expect_view(&p,-1,0,0,1);
    vka_tex_feedback(NULL,NULL,0);
    assert(!in_fb(&p)); expect_view(&p,-1,0,0,4);
    p.base=2; p.levels=2; expect_view(&p,-1,0,0,2); expect_view(&p,0,1,0,1);
    p.vtrack=1; p.vmin=3; expect_view(&p,-1,0,1,1);
    g_treg[1].t.serial=1; g_treg[2].t.serial=1; g_treg[3].t.serial=3;
    mapped[1].im=&p; mapped[3].im=&c;
    vmemo old={.id=1,.dim=1,.im=&p}, alias={.id=2,.dim=1,.im=&p}, unrelated={.id=3,.dim=1,.im=&c};
    assert(vm_hit(&old,1,1) && vm_hit(&alias,2,1));
    p.vmin=2;
    assert(redirty_ids(&p)==2 && g_ntd==2);
    assert(!vm_hit(&old,1,1) && !vm_hit(&alias,2,1) && vm_hit(&unrelated,3,1));
    expect_view(&p,-1,0,0,2);
}
'''
        with tempfile.TemporaryDirectory() as tmp:
            c = Path(tmp) / "views.c"
            exe = Path(tmp) / "views"
            c.write_text(harness.replace("REPLAY", "\n".join(replay)))
            subprocess.run(["cc", "-std=gnu11", "-I", str(DM / "third_party/vulkan-headers/include"),
                            "-I", str(VK), "-I", str(NVN), "-I", str(NVN / "include"),
                            str(c), str(NVN / "nvn_tex.c"), "-o", str(exe)], check=True)
            subprocess.run([str(exe)], check=True)

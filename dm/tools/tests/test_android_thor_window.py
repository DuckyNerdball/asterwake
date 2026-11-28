"""Run the Thor's Activity sampling code with a test clock, and the swapchain publication with a test driver."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

REPO = Path(__file__).resolve().parents[3]
ACTIVITY = REPO / 'android/app/src/main/java/dev/nxnative/android/GameActivity.java'
PRESENT = REPO / 'dm/gfx/vk_android/vka_present.c'


class ThorWindow(unittest.TestCase):
    @unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
    def test_window_redraw(self):
        src = ACTIVITY.read_text()
        start = src.index('    private SurfaceView thorGameSurface;')
        stop = src.index('\n    }', src.index('    private void refreshThorWindow()', start)) + 6
        self.assertIn('if (ThorLowerScreen.supported()) thorGameSurface = surface;', src)
        self.assertIn('private void fpsTick() {\n        refreshThorWindow();', src)
        self.assertIn('ui.removeCallbacksAndMessages(null);', src[src.index('void onDestroy()'):])
        code = '''
public class WindowTest {
    static class Clock { static long now; static long uptimeMillis() { return now; } }
    static class Native { static long frame; static int reads; static long gamePresent() { reads++; return frame; } }
    static class SurfaceView {
        boolean visible = true, valid = true; int draws;
        boolean isShown() { return visible; }
        SurfaceView getHolder() { return this; }
        SurfaceView getSurface() { return this; }
        boolean isValid() { return valid; }
        void invalidate() { draws++; }
    }
    boolean resumedNow = true, stopped, paused;
    IMPLEMENTATION
    void sample(long time, long frame) { Clock.now = time; Native.frame = frame; refreshThorWindow(); }
    void run() {
        sample(0, 0); assert Native.reads == 0;
        SurfaceView v = thorGameSurface = new SurfaceView();
        sample(0, 0); sample(500, 1); assert v.draws == 0;
        sample(1000, 1); sample(1500, 15); assert v.draws == 1;
        sample(2000, 15); sample(5000, 15); assert v.draws == 2;
        paused = true; sample(6000, 18);
        paused = false; sample(7000, 18); sample(8000, 18); assert v.draws == 2;
        sample(9000, 19); assert v.draws == 3;
        resumedNow = false; sample(10000, 22);
        resumedNow = true; sample(11000, 22); assert v.draws == 3;
        stopped = true; sample(12000, 25);
        stopped = false; sample(13000, 25); assert v.draws == 3;
        v.visible = false; sample(14000, 26);
        v.visible = true; sample(15000, 26); assert v.draws == 3;
        v.valid = false; sample(16000, 27);
        v.valid = true; sample(17000, 27); assert v.draws == 3;
        sample(18000, 28); assert v.draws == 4;
    }
    public static void main(String[] a) { new WindowTest().run(); }
}
'''
        with tempfile.TemporaryDirectory() as d:
            java = Path(d) / 'WindowTest.java'
            java.write_text(code.replace('IMPLEMENTATION', src[start:stop].replace('android.os.SystemClock', 'Clock')))
            subprocess.run(['javac', '-d', d, java], check=True)
            subprocess.run(['java', '-ea', '-cp', d, 'WindowTest'], check=True)

    @unittest.skipUnless(shutil.which('cc'), 'C compiler required')
    def test_present_tickets(self):
        src = PRESENT.read_text()
        state = src[src.index('static _Atomic uint64_t g_last_game_present;'):src.index('static int present_one(')]
        accepted = src[src.index('    if (it->ticket && (pr == VK_SUCCESS'):].split('    vka_qhold_add', 1)[0]
        self.assertIn('gi.ticket = 0;', src[src.index('static int present_one('):])
        code = '''
#include <assert.h>
#include <stdint.h>
#include <stdatomic.h>
#include <stdlib.h>
#define VKA_ENV(name, dflt) (dflt)
typedef int VkResult;
enum { VK_SUCCESS = 0, VK_SUBOPTIMAL_KHR = 1000001003 };
static struct { int q; uint64_t tl_queued; } V;
static int answer, calls;
static int submit(int q, const int *pi) { (void)q; (void)pi; calls++; return answer; }
static struct { int (*vkQueuePresentKHR)(int, const int *); } vk = {submit};
STATE
static void present(uint64_t ticket, int r, int result) {
    struct { uint64_t ticket; } item = {ticket}, *it = &item;
    int pi = 0; answer = result;
    VkResult pr = r ? r : vk.vkQueuePresentKHR(V.q, &pi);
ACCEPTED
}
int main(void) {
    present(1, 0, 0); assert(nxhost_game_present() == 1);
    present(0, 0, 0); assert(nxhost_game_present() == 1);
    present(2, -1, 0); present(3, 0, -1); assert(nxhost_game_present() == 1);
    present(4, 0, VK_SUBOPTIMAL_KHR); assert(nxhost_game_present() == 4 && calls == 4);
    assert(present_order(0) && !present_order(1));   /* a frame already queued needs no wait */
}
'''
        with tempfile.TemporaryDirectory() as d:
            c, exe = Path(d) / 'ticket.c', Path(d) / 'ticket'
            c.write_text(code.replace('STATE', state).replace('ACCEPTED', accepted))
            subprocess.run(['cc', '-std=c11', '-Wall', '-Werror', c, '-o', exe], check=True)
            subprocess.run([exe], check=True)

package dev.nxnative.android;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/** Keeps the Thor's secondary home out of the foreground while this game is visible. */
public final class ThorLowerScreen extends Activity {
    private static GameActivity game;
    private static ThorLowerScreen lower;
    private static final String MODEL = "AYN Thor", LOWER = "Screen-2";   // the device and its lower built-in screen's name in DisplayManager
    private static final String TOP = "thor_top";   // the extra of a start that moved to the top screen once already
    private static int triedTask = -1;   // the task this process last asked to move to the top screen

    static boolean supported() {
        return MODEL.equals(Build.MODEL);
    }

    /** The Thor's own lower built-in screen: not the top one, and not an external, cast or virtual display (or any display on another device) */
    static boolean lowerScreen(String model, int displayId, String name) {
        return MODEL.equals(model) && displayId != Display.DEFAULT_DISPLAY && LOWER.equals(name);
    }

    private static boolean onLowerScreen(Activity a) {
        Display d = a.getDisplay();
        return d != null && lowerScreen(Build.MODEL, d.getDisplayId(), d.getName());
    }

    /**
     * onCreate (a new start) on the Thor's lower screen: this activity finishes with its task and its intent (action, data, extras) starts again on the top screen,
     * where the task is new, since a finishing task is not reused; true then, and onCreate stops at once. A start that already moved once (TOP) is left where it is
     */
    static boolean moveToTop(Activity a) {
        Intent from = a.getIntent();
        if (!onLowerScreen(a) || from.getBooleanExtra(TOP, false)) return false;
        Intent again = new Intent(from).putExtra(TOP, true).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | (from.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)));
        if (!a.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(a, Display.DEFAULT_DISPLAY, again)) return false;
        a.finishAndRemoveTask();
        a.startActivity(again, ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
        return true;
    }

    /**
     * onConfigurationChanged of a running activity (singleTask) whose task Android moved to the lower screen, e.g. a start from the lower screen's home (onNewIntent
     * and onResume still see the top screen; the new display arrives with this configuration change, and configChanges keeps the activity): the task is sent back
     * to the top screen as it is (a start of itself, no extras: onNewIntent has nothing to do). Once per task until it reaches the top, so a refusal does not loop
     */
    static void keepOnTop(Activity a) {
        if (!onLowerScreen(a)) { triedTask = -1; return; }
        if (triedTask == a.getTaskId()) return;
        Intent back = new Intent(a, a.getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!a.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(a, Display.DEFAULT_DISPLAY, back)) return;
        triedTask = a.getTaskId();
        // From the application context: a start whose source is this very task is taken as "already on top" and does not move it (Android 13, checked on the Thor)
        a.getApplicationContext().startActivity(back, ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle());
    }

    static void showFor(GameActivity owner) {
        if (owner.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY || game == owner) return;
        DisplayManager manager = owner.getSystemService(DisplayManager.class);
        for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (!LOWER.equals(display.getName())) continue;
            Intent intent = new Intent(owner, ThorLowerScreen.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            if (!owner.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(owner, display.getDisplayId(), intent)) return;
            ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId());
            game = owner;
            owner.startActivity(intent, options.toBundle());
            return;
        }
    }

    static void release(GameActivity owner) {
        if (game != owner) return;
        game = null;
        if (lower != null) lower.finishAndRemoveTask();
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (game == null || game.isFinishing()) {
            finishAndRemoveTask();
            return;
        }
        lower = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        View black = new View(this);
        black.setBackgroundColor(android.graphics.Color.BLACK);
        setContentView(black);
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        if (game == null) return;
        for (ActivityManager.AppTask task : getSystemService(ActivityManager.class).getAppTasks()) {
            if (task.getTaskInfo().taskId == game.getTaskId()) {
                task.moveToFront();
                break;
            }
        }
    }

    @Override protected void onDestroy() {
        if (lower == this) lower = null;
        super.onDestroy();
    }
}

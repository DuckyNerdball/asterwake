package dev.nxnative.android;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/** Keeps the Thor's secondary home out of the foreground while this game is visible. */
public final class ThorLowerScreen extends Activity {
    private static GameActivity game;
    private static ThorLowerScreen lower;

    static boolean supported(String titleId) {
        return "0400486024DEC000".equals(titleId) && "AYN Thor".equals(android.os.Build.MODEL);
    }

    static void showFor(GameActivity owner) {
        if (owner.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY || game == owner) return;
        DisplayManager manager = owner.getSystemService(DisplayManager.class);
        for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (!"Screen-2".equals(display.getName())) continue;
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

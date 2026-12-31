package com.winlator.deck;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Shortcut;
import com.winlator.core.ProcessHelper;
import com.winlator.services.ForegroundService;

import java.io.File;
import java.net.URISyntaxException;

/**
 * One game waiting in memory while the library is open. Its programs are stopped, so it takes no power, but the
 * moment is gone when the app or the tablet is closed; the saves are kept separately.
 */
public abstract class FrozenGame {
    private static final long PENDING_LIFE = 30000;
    private static XServerDisplayActivity game;
    private static String key, name;

    private static SharedPreferences memory(Context context) {
        return context.getSharedPreferences("session", Context.MODE_PRIVATE);
    }

    /** Android knows the app's own folder under two names, so the path alone does not tell. */
    private static String key(Shortcut shortcut) {
        return shortcut.container.id+"/"+shortcut.file.getName();
    }

    public static File picture(Context context) {
        return new File(context.getFilesDir(), "frozen.jpg");
    }

    /** The library comes to the front; the game's own screen then stops everything it runs. */
    public static void freeze(XServerDisplayActivity activity, Shortcut shortcut) {
        game = activity;
        key = key(shortcut);
        name = shortcut.name;
        memory(activity).edit().putString("frozen", key).commit();
        ForegroundService.keepFrozen(activity);
        Intent intent = new Intent(activity, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        activity.startActivity(intent);
    }

    public static boolean any() {
        return game != null;
    }

    public static boolean is(Shortcut shortcut) {
        return game != null && key(shortcut).equals(key);
    }

    /** The game was frozen, but its moment did not survive. */
    public static boolean isLost(Context context, Shortcut shortcut) {
        return game == null && key(shortcut).equals(memory(context).getString("frozen", ""));
    }

    public static void forget(Context context) {
        game = null;
        memory(context).edit().remove("frozen").commit();
        picture(context).delete();
    }

    /** Its screen was destroyed by Android. The note about it stays. */
    public static void onDestroyed(XServerDisplayActivity activity) {
        if (game == activity) game = null;
    }

    public static void resume(Activity from) {
        from.startActivity(new Intent(from, XServerDisplayActivity.class));
    }

    /** Ends the programs at once. The app has to start anew afterwards, see finish. */
    static void stop() {
        if (game == null) return;
        game.holdExit();
        killPrograms();
    }

    public static void killPrograms() {
        for (ProcessHelper.PStat process : ProcessHelper.getChildProcesses()) if (process.guestProcess) ProcessHelper.killProcess(process.pid);
    }

    private static void remember(Context context, Intent next) {
        memory(context).edit().putString("next", next.toUri(Intent.URI_INTENT_SCHEME)).putLong("nextTime", System.currentTimeMillis()).commit();
    }

    /** Ends the open desktop; the app starts anew and goes on with what is next. */
    static void startInstead(XServerDisplayActivity desktop, Intent next) {
        remember(desktop, next);
        desktop.exitSession();
    }

    /** Starts the app anew without the frozen game, and then what is next, if anything. */
    static void finish(Context context, Intent next) {
        XServerDisplayActivity activity = game;
        if (next != null) remember(context, next);
        forget(context);
        activity.leave();
    }

    /** What finish left behind, once. */
    public static Intent takeNext(Context context) {
        SharedPreferences memory = memory(context);
        String uri = memory.getString("next", null);
        long age = System.currentTimeMillis() - memory.getLong("nextTime", 0);
        if (uri == null) return null;
        memory.edit().remove("next").remove("nextTime").commit();
        if (age < 0 || age > PENDING_LIFE) return null;
        try {
            Intent intent = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
            return intent.setClass(context, XServerDisplayActivity.class);
        }
        catch (URISyntaxException e) {
            return null;
        }
    }

    /** Starts anything in the environment. Only one can run, so a frozen game has to be closed first. */
    public static void launch(Activity activity, Intent intent) {
        if (game == null) activity.startActivity(intent);
        else ask(activity, intent);
    }

    /** True, and the player is asked, when a frozen game stands in the way. */
    public static boolean blocks(Activity activity) {
        if (game == null) return false;
        ask(activity, null);
        return true;
    }

    private static void ask(Activity activity, Intent next) {
        DeckDialog dialog = new DeckDialog(activity, activity.getString(R.string.deck_frozen_title, name));
        dialog.body.addView(DeckUi.text(activity, activity.getString(R.string.deck_frozen_blocks), 15, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 6));
        dialog.panel.addView(dialog.buttonRow(
            DeckUi.button(activity, activity.getString(R.string.deck_continue), true, () -> {
                dialog.dismiss();
                resume(activity);
            }),
            DeckUi.button(activity, activity.getString(R.string.deck_close_game), false, () -> {
                dialog.dismiss();
                stop();
                finish(activity, next);
            })), DeckUi.fill(activity, 16));
        dialog.show();
    }
}

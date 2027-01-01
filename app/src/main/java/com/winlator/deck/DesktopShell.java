package com.winlator.deck;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.WineThemeManager;
import com.winlator.core.WineUtils;
import com.winlator.renderer.GLRenderer;
import com.winlator.winhandler.TaskManagerDialog;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.Property;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ShadowDeck's own desktop, drawn by the app over the empty one of Windows. Nothing of it is on the screen, and
 * nothing of it runs, while a 3D program fills the picture.
 */
public class DesktopShell implements WindowManager.OnWindowModificationListener {
    public static final String ENABLED = "modern_desktop";
    private static final String SIDE = "desktop_side";
    private static final int REVEAL_TIME = 8000, PANEL = 0xf00e0b26, LINE = 0xff4b3d98, TILE = 0xff1a1546;

    enum Cover {
        /** Only the wallpaper: everything is shown. */
        NONE,
        /** Windows are open: the bar and the side panel. */
        WINDOWS,
        /** One window fills the picture: a small button. */
        FILLED,
        /** A 3D program, or one without a frame, fills the picture: nothing at all. */
        GAME
    }

    static class Program {
        int id, transientFor;
        String title, className;
        long handle;
        Bitmap icon;
        boolean iconic, surface, bare;
        int width, height;
    }

    private final XServerDisplayActivity activity;
    private final Container container;
    private final XServer xServer;
    private final WinHandler winHandler;
    private final SharedPreferences preferences;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final boolean arabic;
    private final DeskBridge bridge;
    private final OneTapInstall install;
    private final FrameLayout root, shell;
    private final LinearLayout bar, programs, status, games;
    private final ScrollView gamesScroll, side;
    private final TextView clock, battery, handle;
    private View start;
    private Cover cover = Cover.NONE;
    private boolean revealed, watching, sideOpen;
    private final AtomicBoolean pending = new AtomicBoolean();
    /** What the tablet's clipboard held when it was last handed over, or when Windows got something newer. */
    private String knownClip;
    private String shownPrograms = "";
    private ArrayList<Program> open = new ArrayList<>();
    private final Runnable refresh = this::refresh, conceal = () -> reveal(false);
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showStatus();
        }
    };

    /** Whether this session gets the new desktop. */
    public static boolean isWanted(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(ENABLED, true);
    }

    /** Before Windows starts: its helper, and once per environment the lighter violet colours. */
    public static boolean prepare(Context context, Container container) {
        if (!DeskBridge.prepare(context, container)) return false;
        if (container.getExtra("deckLook").isEmpty()) {
            container.putExtra("deckLook", "1");
            if (container.getDesktopTheme().startsWith(WineThemeManager.Theme.LIGHT+",")) {
                container.setDesktopTheme(WineThemeManager.Theme.VIOLET+container.getDesktopTheme().substring(WineThemeManager.Theme.LIGHT.name().length()));
            }
            container.saveData();
        }
        return true;
    }

    public DesktopShell(XServerDisplayActivity activity, FrameLayout root, Container container, XServer xServer, WinHandler winHandler) {
        this.activity = activity;
        this.root = root;
        this.container = container;
        this.xServer = xServer;
        this.winHandler = winHandler;
        preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        arabic = DeckUi.isArabic(activity);
        sideOpen = preferences.getBoolean(SIDE, true);
        bridge = new DeskBridge(container, winHandler);
        install = new OneTapInstall(activity, container, bridge, new OneTapInstall.Host() {
            @Override
            public void onChanged() {
                arrange();
            }

            @Override
            public void onGameAdded() {
                loadGames();
            }
        });

        // Leaves every touch that hits none of its parts to Windows underneath.
        shell = new FrameLayout(activity) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                boolean used = super.dispatchTouchEvent(event);
                if (used && revealed) keepRevealed();
                return used;
            }
        };

        games = DeckUi.column(activity);
        gamesScroll = new ScrollView(activity);
        gamesScroll.setVerticalScrollBarEnabled(false);
        gamesScroll.addView(games);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(236), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | begin());
        params.setMargins(dp(20), dp(20), dp(20), dp(90));
        shell.addView(gamesScroll, params);

        status = new LinearLayout(activity);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(dp(18), dp(10), dp(18), dp(10));
        clock = DeckUi.text(activity, "", 27, DeckUi.TEXT, true);
        clock.setTextDirection(View.TEXT_DIRECTION_LTR);
        battery = DeckUi.text(activity, "", 13, 0xffd5cff2, true);
        LinearLayout.LayoutParams gap = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        gap.leftMargin = gap.rightMargin = dp(16);
        status.addView(clock);
        status.addView(battery, gap);
        params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | end());
        params.setMargins(dp(20), dp(20), dp(20), 0);
        shell.addView(status, params);

        side = new ScrollView(activity);
        side.setVerticalScrollBarEnabled(false);
        side.addView(createSide());
        params = new FrameLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | end());
        params.setMargins(dp(20), dp(100), dp(20), dp(90));
        shell.addView(side, params);

        params = new FrameLayout.LayoutParams(Math.min(dp(620), activity.getResources().getDisplayMetrics().widthPixels * 7 / 10), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = dp(14);
        shell.addView(install.card(), params);

        programs = new LinearLayout(activity);
        programs.setGravity(Gravity.CENTER_VERTICAL);
        bar = createBar();
        params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(62), Gravity.BOTTOM);
        params.setMargins(dp(20), 0, dp(20), dp(12));
        shell.addView(bar, params);

        handle = DeckUi.text(activity, "", 1, 0, false);
        handle.setContentDescription(activity.getString(R.string.deck_desk_show));
        handle.setGravity(Gravity.CENTER);
        handle.setCompoundDrawables(new LineIcon(activity, LineIcon.START, 0xffffffff, 20), null, null, null);
        handle.setPadding(dp(12), 0, 0, 0);
        handle.setAlpha(0.7f);
        handle.setBackground(DeckUi.box(activity, 0xcc7430ea, 0x99ffffff, 22, 1));
        handle.setOnClickListener((v) -> reveal(true));
        params = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | begin());
        params.setMargins(dp(8), 0, dp(8), dp(8));
        shell.addView(handle, params);

        root.addView(shell, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        paint();
        arrange();
        loadGames();
        xServer.windowManager.addOnWindowModificationListener(this);
    }

    private int dp(float value) {
        return DeckUi.dp(activity, value);
    }

    /** The side where reading starts. */
    private int begin() {
        return arabic ? Gravity.RIGHT : Gravity.LEFT;
    }

    private int end() {
        return arabic ? Gravity.LEFT : Gravity.RIGHT;
    }

    public void stop() {
        // The list of listeners belongs to the programs' threads; this one just stops answering.
        pending.set(true);
        handler.removeCallbacksAndMessages(null);
        watch(false);
        install.stop();
        executor.shutdown();
    }

    public void setVisible(boolean visible) {
        shell.setVisibility(visible ? View.VISIBLE : View.GONE);
        watch(visible && status.getVisibility() == View.VISIBLE);
    }

    /** True when the back key was used up here. */
    public boolean onBack() {
        if (start == null) return false;
        closeStart();
        return true;
    }

    // --- what is shown -----------------------------------------------------------------------

    /** The bar over a program that fills the picture, for a while. Also reached through the session's menu. */
    public void reveal(boolean on) {
        revealed = on;
        handler.removeCallbacks(conceal);
        if (on) keepRevealed();
        else closeStart();
        arrange();
    }

    private void keepRevealed() {
        handler.removeCallbacks(conceal);
        if (start == null) handler.postDelayed(conceal, REVEAL_TIME);
    }

    private void arrange() {
        boolean covered = cover == Cover.FILLED || cover == Cover.GAME;
        boolean tools = !covered || revealed;
        show(gamesScroll, cover == Cover.NONE && !install.isBusy());
        show(status, cover == Cover.NONE);
        show(bar, tools);
        show(side, tools && sideOpen && start == null);
        show(handle, cover == Cover.FILLED && !revealed);
        show(install.card(), install.isBusy() && cover != Cover.GAME && start == null);
        watch(status.getVisibility() == View.VISIBLE && shell.getVisibility() == View.VISIBLE);
    }

    private static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void watch(boolean on) {
        if (on == watching) return;
        watching = on;
        if (!on) {
            activity.unregisterReceiver(receiver);
            return;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        activity.registerReceiver(receiver, filter);
        showStatus();
    }

    private void showStatus() {
        clock.setText(DateFormat.getTimeFormat(activity).format(new Date()));
        Intent intent = activity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        int temperature = Math.round(intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f);
        battery.setText(activity.getString(R.string.deck_desk_status, temperature, level));
    }

    private boolean isBlack() {
        WineThemeManager.ThemeInfo info = new WineThemeManager.ThemeInfo(container.getDesktopTheme());
        return info.backgroundType == WineThemeManager.BackgroundType.COLOR;
    }

    private void paint() {
        int panel = isBlack() ? 0xf4000000 : PANEL, line = isBlack() ? 0xff3a3a46 : LINE;
        bar.setBackground(DeckUi.box(activity, panel, line, 20, 1));
        status.setBackground(DeckUi.box(activity, panel, line, 18, 1));
        side.setBackground(DeckUi.box(activity, panel, line, 22, 1));
    }

    // --- open programs -----------------------------------------------------------------------

    @Override
    public void onMapWindow(Window window) {
        hideLeftover(window);
        later();
    }

    @Override
    public void onUnmapWindow(Window window) {
        later();
    }

    @Override
    public void onChangeWindowZOrder(Window window) {
        later();
    }

    @Override
    public void onUpdateWindowGeometry(Window window, boolean resized) {
        hideLeftover(window);
        if (resized) later();
    }

    @Override
    public void onModifyWindowProperty(Window window, Property property) {
        hideLeftover(window);
        later();
    }

    private void hideLeftover(Window window) {
        Window parent = window.getParent();
        boolean hide = parent != null && parent != xServer.windowManager.rootWindow && parent.isDesktopWindow()
            && isLeftover(window.getClassName(), window.getWMHintsValue(Window.WMHints.INITIAL_STATE) == 3, window.getWidth(), window.getHeight(), window.getY(), xServer.screenInfo.height);
        if (hide != window.isHidden()) {
            window.setHidden(hide);
            if (xServer.getRenderer() != null) xServer.getRenderer().onMapWindow(window);
        }
    }

    /** The old bar of Windows itself, and the small title bars it leaves at the lower edge for minimised programs. */
    static boolean isLeftover(String className, boolean minimised, int width, int height, int y, int screenHeight) {
        if (className.equals("explorer.exe")) return height <= 110;
        if (width > 300 || height > 50) return false;
        return minimised || width <= 200 && height <= 36 && y > 0 && y + height >= screenHeight - 2;
    }

    /** Called by the threads of Windows' programs, often many times in a row. */
    private void later() {
        if (!pending.compareAndSet(false, true)) return;
        handler.postDelayed(refresh, 200);
    }

    private void collect(Window window, ArrayList<Program> result) {
        // A minimised program is kept off the screen, yet has its place in the bar.
        boolean minimised = window.isHidden() && window.attributes.isMapped() && !window.isDesktopWindow();
        if (!window.isRenderable() && !minimised) return;
        boolean desktop = window == xServer.windowManager.rootWindow || window.isDesktopWindow();
        if (!desktop && (!window.getName().isEmpty() || window.isSurface())) {
            Program program = new Program();
            program.id = window.id;
            program.title = window.getName().isEmpty() ? window.getClassName() : window.getName();
            program.className = window.getClassName();
            program.handle = window.getHandle();
            program.transientFor = window.getTransientFor();
            program.icon = xServer.pixmapManager.getWindowIcon(window);
            program.iconic = minimised || window.isIconic();
            program.surface = hasSurface(window);
            program.bare = window.hasNoDecorations();
            program.width = window.getWidth();
            program.height = window.getHeight();
            result.add(program);
            return;
        }
        for (Window child : window.getChildren()) collect(child, result);
    }

    private static boolean hasSurface(Window window) {
        if (window.isSurface()) return true;
        for (Window child : window.getChildren()) if (child.isRenderable() && hasSurface(child)) return true;
        return false;
    }

    /** In the order in which they lie: the last one is in front. */
    static Cover coverOf(ArrayList<Program> programs, int width, int height) {
        Cover result = Cover.NONE;
        for (int i = programs.size() - 1; i >= 0; i--) {
            Program program = programs.get(i);
            if (program.iconic) continue;
            boolean fills = program.width >= width * 0.95f && program.height >= height * 0.93f;
            if (program.surface && (fills || (float)program.width * program.height >= width * height * 0.5f)) return Cover.GAME;
            if (fills && result == Cover.NONE) return program.bare ? Cover.GAME : Cover.FILLED;
            result = Cover.WINDOWS;
        }
        return result;
    }

    private void refresh() {
        pending.set(false);
        ArrayList<Program> found = new ArrayList<>();
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
            collect(xServer.windowManager.rootWindow, found);
        }
        open = found;
        Cover now = coverOf(found, xServer.screenInfo.width, xServer.screenInfo.height);
        if (now != cover) {
            cover = now;
            if (cover == Cover.GAME) {
                revealed = false;
                closeStart();
            }
        }
        // A game is left alone: the list is brought up to date when the bar comes back.
        if (cover != Cover.GAME || revealed) showPrograms();
        arrange();
    }

    private void showPrograms() {
        int front = -1;
        for (Program program : open) if (!program.iconic) front = program.id;
        StringBuilder key = new StringBuilder().append(front);
        for (Program program : open) key.append('|').append(program.id).append(program.title).append(program.iconic).append(program.icon != null);
        if (key.toString().equals(shownPrograms)) return;
        shownPrograms = key.toString();

        programs.removeAllViews();
        ArrayList<Program> sorted = new ArrayList<>(open);
        // Their place in the bar stays the same whichever is in front.
        sorted.sort((a, b) -> Integer.compare(a.id, b.id));
        for (Program program : sorted) {
            if (program.transientFor != 0 && contains(program.transientFor)) continue;
            boolean active = program.id == front;
            TextView button = DeckUi.text(activity, program.title, 14, active ? 0xffffffff : 0xffd5cff2, true);
            button.setGravity(Gravity.CENTER_VERTICAL);
            button.setMaxLines(1);
            button.setMaxWidth(dp(190));
            button.setEllipsize(TextUtils.TruncateAt.END);
            button.setPadding(dp(12), 0, dp(12), 0);
            button.setAlpha(program.iconic ? 0.65f : 1);
            if (program.icon != null) {
                BitmapDrawable icon = new BitmapDrawable(activity.getResources(), program.icon);
                icon.setBounds(0, 0, dp(22), dp(22));
                button.setCompoundDrawables(arabic ? null : icon, null, arabic ? icon : null, null);
                button.setCompoundDrawablePadding(dp(8));
            }
            button.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, active ? 0xff33227e : TILE, active ? DeckUi.NEON : DeckUi.EDGE, 15, 1), DeckUi.box(activity, TILE, DeckUi.NEON, 15, 2), 15));
            button.setFocusable(false);
            button.setOnClickListener((v) -> {
                if (active) winHandler.showWindow(program.handle, 6);
                else TrainerStore.bringToFront(activity, container, program.className, program.handle, winHandler);
            });
            button.setOnLongClickListener((v) -> {
                ContentDialog.confirm(activity, activity.getString(R.string.deck_desk_close_ask, program.title), () -> bridge.call("/close 0x"+Long.toHexString(program.handle)));
                return true;
            });
            LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46), 0);
            params.leftMargin = params.rightMargin = dp(4);
            programs.addView(button, arabic ? 0 : programs.getChildCount(), params);
        }
    }

    private boolean contains(int id) {
        for (Program program : open) if (program.id == id) return true;
        return false;
    }

    private void whenAlone(Runnable action) {
        if (open.isEmpty() && !install.isBusy()) action.run();
        else ContentDialog.confirm(activity, activity.getString(R.string.deck_desk_programs_close), action);
    }

    // --- bar and side panel ------------------------------------------------------------------

    private TextView pill(String text, String icon, int color, Runnable action) {
        TextView view = DeckUi.text(activity, text, 15, DeckUi.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(1);
        view.setPadding(dp(16), 0, dp(16), 0);
        if (icon != null) {
            LineIcon drawing = new LineIcon(activity, icon, 0xffffffff, 20);
            view.setCompoundDrawables(arabic ? null : drawing, null, arabic ? drawing : null, null);
            view.setCompoundDrawablePadding(dp(8));
        }
        view.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, color, icon != null ? 0 : DeckUi.EDGE, 15, icon != null ? 0 : 1), DeckUi.box(activity, color, 0xffffffff, 15, 2), 15));
        // Never takes the keyboard away from Windows.
        view.setFocusable(false);
        view.setOnClickListener((v) -> action.run());
        return view;
    }

    private LinearLayout createBar() {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), 0, dp(8), 0);
        row.setClickable(true);
        TextView startButton = pill(activity.getString(R.string.deck_desk_start), LineIcon.START, 0xff7430ea, () -> {
            if (start != null) closeStart();
            else openStart();
        });
        TextView sideButton = pill(activity.getString(R.string.deck_desk_side), null, TILE, () -> {
            closeStart();
            sideOpen = !sideOpen;
            preferences.edit().putBoolean(SIDE, sideOpen).apply();
            arrange();
        });
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        programs.setGravity(Gravity.CENTER_VERTICAL | begin());
        scroll.addView(programs, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams middle = DeckUi.lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        middle.leftMargin = middle.rightMargin = dp(6);
        LinearLayout.LayoutParams size = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46), 0);
        row.addView(arabic ? sideButton : startButton, size);
        row.addView(scroll, middle);
        row.addView(arabic ? startButton : sideButton, size);
        return row;
    }

    private View createSide() {
        LinearLayout column = DeckUi.column(activity);
        column.setPadding(dp(7), dp(7), dp(7), dp(7));
        tool(column, R.string.deck_desk_keyboard, LineIcon.KEYBOARD, TILE, () -> AppUtils.showKeyboard(activity));
        tool(column, R.string.deck_desk_right_click, LineIcon.RIGHT_CLICK, TILE, () -> {
            xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
            handler.postDelayed(() -> xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT), 60);
        });
        tool(column, R.string.deck_desk_copy, LineIcon.COPY, TILE, this::copy);
        tool(column, R.string.deck_desk_paste, LineIcon.PASTE, TILE, this::paste);
        tool(column, R.string.deck_desk_zoom, LineIcon.ZOOM, TILE, () -> {
            GLRenderer renderer = xServer.getRenderer();
            float zoom = renderer.getMagnifierZoom();
            renderer.setMagnifierZoom(zoom < 1.4f ? 1.5f : zoom < 1.9f ? 2 : 1);
        });
        tool(column, R.string.deck_desk_stuck, LineIcon.STUCK, 0xff5c1a34, this::showStuck);
        return column;
    }

    private void tool(LinearLayout column, int textResId, String icon, int color, Runnable action) {
        View view = square(textResId, icon, 24, 12, color, 0, 0xffffffff, action);
        LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(66), 0);
        if (column.getChildCount() > 0) params.topMargin = dp(4);
        column.addView(view, params);
    }

    /** Drawing above, name below. */
    private View square(int textResId, String icon, int size, int textSize, int color, int edge, int iconColor, Runnable action) {
        LinearLayout view = DeckUi.column(activity);
        view.setGravity(Gravity.CENTER);
        ImageView image = new ImageView(activity);
        image.setImageDrawable(new LineIcon(activity, icon, iconColor, size));
        view.addView(image, new LinearLayout.LayoutParams(dp(size), dp(size)));
        TextView name = DeckUi.text(activity, activity.getString(textResId), textSize, DeckUi.TEXT, true);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);
        LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        params.topMargin = dp(5);
        view.addView(name, params);
        view.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, color, edge, 15, edge != 0 ? 1 : 0), DeckUi.box(activity, color, 0xffffffff, 15, 2), 15));
        view.setOnClickListener((v) -> action.run());
        return view;
    }

    private void copy() {
        bridge.take("clip.out");
        bridge.call("/copy");
        waitForCopy(12);
    }

    private void waitForCopy(int tries) {
        handler.postDelayed(() -> {
            String text = bridge.take("clip.out");
            if (text == null && tries > 0) waitForCopy(tries - 1);
            else if (text == null || text.isEmpty()) AppUtils.showToast(activity, R.string.deck_desk_copy_nothing);
            else if (text.equals("\u0001")) {
                // Files or a picture: they stay inside Windows, and the next paste there means them.
                knownClip = tabletClip();
                AppUtils.showToast(activity, R.string.deck_desk_copied_files);
            }
            else {
                knownClip = text;
                ((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ShadowDeck", text));
                AppUtils.showToast(activity, R.string.deck_desk_copied);
            }
        }, 300);
    }

    private String tabletClip() {
        ClipData clip = ((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
        CharSequence text = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).getText() : null;
        return text != null ? text.toString() : "";
    }

    /** Text copied anywhere on the tablet, unless Windows holds something newer. */
    private void paste() {
        String now = tabletClip();
        boolean isNew = !now.equals(knownClip);
        knownClip = now;
        bridge.write("clip.in", isNew ? now.replace("\r\n", "\n").replace("\n", "\r\n") : "");
        bridge.call("/paste");
    }

    private void showStuck() {
        HashMap<String, String> titles = new HashMap<>();
        for (Program program : open) titles.put(program.className.toLowerCase(Locale.ENGLISH), program.title);
        new StuckDialog(activity, winHandler, titles, this::restart).show();
    }

    // --- start menu --------------------------------------------------------------------------

    private void closeStart() {
        if (start == null) return;
        shell.removeView(start);
        start = null;
        if (revealed) keepRevealed();
        arrange();
    }

    private Runnable andClose(Runnable action) {
        return () -> {
            closeStart();
            action.run();
        };
    }

    private void openStart() {
        LinearLayout panel = DeckUi.column(activity);
        int padding = dp(18);
        panel.setPadding(padding, padding, padding, padding);

        LinearLayout big = new LinearLayout(activity);
        big.setGravity(Gravity.CENTER_VERTICAL);
        big.setPadding(dp(18), dp(10), dp(18), dp(10));
        GradientDrawable violet = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xff4a48f0, 0xff7c2cee});
        violet.setCornerRadius(dp(18));
        big.setBackground(DeckUi.pressable(activity, violet, DeckUi.box(activity, 0xff7430ea, 0xffffffff, 18, 2), 18));
        big.setOnClickListener((v) -> andClose(install::choose).run());
        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(new LineIcon(activity, LineIcon.INSTALL, 0xffffffff, 32));
        LinearLayout texts = DeckUi.column(activity);
        texts.addView(DeckUi.text(activity, activity.getString(R.string.deck_desk_install), 18, 0xffffffff, true));
        texts.addView(DeckUi.text(activity, activity.getString(R.string.deck_desk_install_hint), 13, 0xffeee6ff, false));
        LinearLayout.LayoutParams wide = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        wide.leftMargin = wide.rightMargin = dp(14);
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(dp(32), dp(32));
        if (!arabic) big.addView(icon, small);
        big.addView(texts, wide);
        if (arabic) big.addView(icon, small);
        panel.addView(big);

        panel.addView(DeckUi.text(activity, activity.getString(R.string.deck_desk_tools), 15, 0xffc9a6ff, true), DeckUi.fill(activity, 14));
        Object[][] tools = {
            {R.string.deck_desk_files, LineIcon.FILES, "C:\\windows\\wfm.exe"},
            {R.string.deck_desk_tasks, LineIcon.TASKS, null},
            {R.string.deck_desk_archives, LineIcon.ARCHIVE, "Z:\\opt\\apps\\7-Zip\\7zFM.exe"},
            {R.string.deck_desk_notepad, LineIcon.NOTE, "C:\\windows\\notepad.exe"},
            {R.string.deck_desk_command, LineIcon.COMMAND, "C:\\windows\\system32\\cmd.exe"},
            {R.string.deck_desk_registry, LineIcon.REGISTRY, "C:\\windows\\regedit.exe"},
            {R.string.deck_desk_wine, LineIcon.SLIDERS, "C:\\windows\\system32\\winecfg.exe"},
            {R.string.deck_desk_gpu, LineIcon.CARD, "Z:\\opt\\apps\\GPUInfo.exe"}
        };
        LinearLayout row = null;
        for (int i = 0; i < tools.length; i++) {
            if (i % 4 == 0) panel.addView(row = new LinearLayout(activity), DeckUi.fill(activity, i == 0 ? 8 : 10));
            String program = (String)tools[i][2];
            View view = square((Integer)tools[i][0], (String)tools[i][1], 28, 14, TILE, DeckUi.EDGE, 0xffc9a6ff, andClose(() -> {
                if (program != null) winHandler.exec(program, null);
                else new TaskManagerDialog(activity).show();
            }));
            LinearLayout.LayoutParams params = DeckUi.lp(0, dp(82), 1);
            if (arabic ? i % 4 < 3 : i % 4 > 0) params.leftMargin = dp(10);
            row.addView(view, arabic ? 0 : i % 4, params);
        }

        panel.addView(DeckUi.text(activity, activity.getString(R.string.deck_desk_theme), 15, 0xffc9a6ff, true), DeckUi.fill(activity, 14));
        panel.addView(themes(), DeckUi.fill(activity, 8));

        LinearLayout last = new LinearLayout(activity);
        TextView classic = pill(activity.getString(R.string.deck_desk_classic), null, TILE, () -> ContentDialog.confirm(activity, activity.getString(R.string.deck_desk_classic_ask), () -> {
            // Written at once: the app ends right after this.
            preferences.edit().putBoolean(ENABLED, false).commit();
            restart();
        }));
        TextView leave = pill(activity.getString(R.string.exit), null, 0xff35152c, () -> whenAlone(activity::exitSession));
        leave.setTextColor(0xffffc9d6);
        LinearLayout.LayoutParams size = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46), 0);
        View space = new View(activity);
        last.addView(arabic ? leave : classic, size);
        last.addView(space, DeckUi.lp(0, 1, 1));
        last.addView(arabic ? classic : leave, size);
        panel.addView(last, DeckUi.fill(activity, 14));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(panel);
        scroll.setClickable(true);
        scroll.setBackground(DeckUi.box(activity, isBlack() ? 0xfa000000 : 0xf80e0b26, isBlack() ? 0xff4a4a58 : 0xff7a53d6, 26, 1));

        // A touch beside it closes it.
        FrameLayout layer = new FrameLayout(activity);
        layer.setOnClickListener((v) -> closeStart());
        int room = root.getWidth() - dp(40);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Math.min(dp(740), room), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | begin());
        params.setMargins(dp(20), dp(12), dp(20), 0);
        layer.addView(scroll, params);
        FrameLayout.LayoutParams around = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        around.bottomMargin = dp(82);
        start = layer;
        shell.addView(layer, around);
        handler.removeCallbacks(conceal);
        arrange();
    }

    private View themes() {
        final ArrayList<String> values = new ArrayList<>(), names = new ArrayList<>();
        names.add(activity.getString(R.string.deck_desk_winter));
        values.add(WineThemeManager.Theme.VIOLET+","+WineThemeManager.BackgroundType.IMAGE+",#2b2468,wallpaper-8");
        names.add(activity.getString(R.string.deck_desk_neon));
        values.add(WineThemeManager.Theme.VIOLET+","+WineThemeManager.BackgroundType.IMAGE+",#070418,wallpaper-9");
        names.add(activity.getString(R.string.deck_desk_black));
        values.add(WineThemeManager.Theme.DARK+","+WineThemeManager.BackgroundType.COLOR+",#000000");
        if (WineThemeManager.getUserWallpaperFile(activity).isFile()) {
            names.add(activity.getString(R.string.deck_desk_own));
            values.add(WineThemeManager.withWallpaper(activity, WineThemeManager.Theme.VIOLET+","+WineThemeManager.BackgroundType.IMAGE+",#2b2468", "user-wallpaper"));
        }
        return DeckUi.chips(activity, names.toArray(new String[0]), values.indexOf(container.getDesktopTheme()), (index) -> setTheme(values.get(index)));
    }

    /** The wallpaper and the bar change at once, colours with the next program that starts. */
    private void setTheme(String theme) {
        container.setDesktopTheme(theme);
        container.saveData();
        paint();
        executor.execute(() -> {
            String look = WineThemeManager.prepareLook(activity, new WineThemeManager.ThemeInfo(theme), xServer.screenInfo);
            if (bridge.write("look.txt", look)) bridge.call("/look");
        });
    }

    // --- games -------------------------------------------------------------------------------

    private void loadGames() {
        executor.execute(() -> {
            ArrayList<Shortcut> found = GameStore.loadGames(new ContainerManager(activity));
            SharedPreferences library = activity.getSharedPreferences("library", Context.MODE_PRIVATE);
            HashMap<Shortcut, Long> times = new HashMap<>();
            for (Shortcut game : found) times.put(game, library.getLong("played "+game.file.getPath(), game.file.lastModified()));
            found.sort((a, b) -> Long.compare(times.get(b), times.get(a)));
            ArrayList<Bitmap> covers = new ArrayList<>();
            for (Shortcut game : found) {
                Bitmap cover = GameStore.decode(GameStore.coverFile(activity, game), 240);
                covers.add(cover != null ? cover : GameStore.decode(GameStore.iconFile(activity, game), 96));
            }
            handler.post(() -> showGames(found, covers));
        });
    }

    private void showGames(ArrayList<Shortcut> found, ArrayList<Bitmap> covers) {
        games.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < found.size(); i++) {
            if (i % 2 == 0) {
                games.addView(row = new LinearLayout(activity), DeckUi.fill(activity, i == 0 ? 0 : 10));
                row.setGravity(begin());
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(112), dp(150));
            if (i % 2 == 1) {
                if (arabic) params.rightMargin = dp(10);
                else params.leftMargin = dp(10);
            }
            row.addView(tile(found.get(i), covers.get(i)), arabic ? 0 : i % 2, params);
        }
    }

    private View tile(Shortcut game, Bitmap picture) {
        FrameLayout tile = new FrameLayout(activity);
        tile.setBackgroundColor(TILE);
        tile.setClipToOutline(true);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(15));
            }
        });
        if (picture != null) {
            boolean isCover = picture.getHeight() > picture.getWidth();
            ImageView image = new ImageView(activity);
            image.setImageBitmap(picture);
            image.setScaleType(isCover ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
            tile.addView(image, new FrameLayout.LayoutParams(isCover ? ViewGroup.LayoutParams.MATCH_PARENT : dp(52), isCover ? ViewGroup.LayoutParams.MATCH_PARENT : dp(52), Gravity.CENTER));
        }
        TextView name = DeckUi.text(activity, game.name, 13, 0xffffffff, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(dp(8), dp(18), dp(8), dp(7));
        name.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00050414, 0xcc050414, 0xf0050414}));
        tile.addView(name, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        tile.setForeground(DeckUi.pressable(activity, DeckUi.box(activity, 0, 0xff7a53d6, 15, 1), DeckUi.box(activity, 0, 0xffffffff, 15, 2), 15));
        tile.setContentDescription(game.name);
        tile.setOnClickListener((v) -> whenAlone(() -> play(game)));
        return tile;
    }

    /** A game gets the machine for itself: this session ends, and the app starts the game as the library would. */
    private void play(Shortcut game) {
        if (!game.isLinkPath() && !new File(WineUtils.dosToUnixPath(game.path, game.container)).isFile()) {
            AppUtils.showToast(activity, R.string.deck_exe_missing);
            return;
        }
        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", game.container.id);
        intent.putExtra("shortcut_path", game.file.getPath());
        intent.putExtra("from_desktop", true);
        activity.getSharedPreferences("library", Context.MODE_PRIVATE).edit().putLong("played "+game.file.getPath(), System.currentTimeMillis()).commit();
        FrozenGame.startInstead(activity, intent);
    }

    private void restart() {
        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", container.id);
        FrozenGame.startInstead(activity, intent);
    }
}

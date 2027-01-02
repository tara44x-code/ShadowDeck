package com.winlator.deck;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.FileUtils;

import java.io.File;
import java.util.Locale;

/** In-game overlay: every change applies at once and is remembered for this game. */
public class QuickPanel {
    /** What the running game lets the panel do. */
    public interface Host {
        void showSlots();

        void setFrameLimit(int fps);
        void setSharpness(int level);
        void setHud(int mode);
        /** Null without a screen for it. */
        HdrScreen hdrScreen();
        int hdrProblem();
        void openWindows();
        void startTrainer();
        void showProgram(String name);
        void setButtonSkin(int skin);
        void chooseTrainer(Runnable onChosen);
        void onPanelClosed();
        void macrosChanged();
        void recordMacro(Macro.Recorder recorder);
        /** The new places are kept when it is turned off. */
        void arrangeMacros(boolean on);
    }

    private static final int[] FPS = {30, 40, 45, 60, 90, 120, 0};
    private final Context context;
    private final FrameLayout root;
    private final Shortcut shortcut;
    private final Host host;
    private final PerfMeter meter;
    private final GyroController gyro;
    private final TrainerPad trainerPad;
    private final int launchLimit;
    private final TextView handle;
    private final TextView gyroButton;
    private View panel;
    private TextView measureView;
    private String measureText;
    private FrameGenWatch frameGen;
    private TextView hdrView;
    /** After a touch the buttons stay this long, whatever the gamepad does: there has to be time to press them. */
    private static final long SHOWN_AFTER_TOUCH = 4000;
    private boolean allowed = true, padInUse;
    private long touched;
    private boolean trainerStarted;
    private static final int LONGEST_RECORDING = 30;
    private Macro.Recorder recorder;
    private boolean arranging;
    private int recordedSeconds;
    private final Runnable recordTick = this::recordTick;

    public QuickPanel(FrameLayout root, Shortcut shortcut, com.winlator.xserver.XServer xServer, PerfMeter meter, GyroController gyro, Host host) {
        this.context = root.getContext();
        this.root = root;
        this.shortcut = shortcut;
        this.meter = meter;
        this.gyro = gyro;
        this.host = host;
        launchLimit = GameStore.getFpsLimit(shortcut);

        handle = roundButton("⚡", context.getString(R.string.deck_quick_menu), this::toggle);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(DeckUi.dp(context, 44), DeckUi.dp(context, 44), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = DeckUi.dp(context, 6);
        root.addView(handle, params);

        gyroButton = roundButton("◎", context.getString(R.string.deck_gyro), null);
        gyroButton.setOnClickListener((v) -> showGyroState(gyro.toggle()));
        FrameLayout.LayoutParams gyroParams = new FrameLayout.LayoutParams(DeckUi.dp(context, 44), DeckUi.dp(context, 44), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        gyroParams.topMargin = DeckUi.dp(context, 6);
        gyroParams.leftMargin = DeckUi.dp(context, 112);
        root.addView(gyroButton, gyroParams);
        updateGyroButton(new GyroSettings(shortcut));

        trainerPad = new TrainerPad(context, xServer, () -> setTrainerPad(false), () -> TrainerStore.describeLastKey(context, shortcut.container),
            () -> TrainerStore.countAnswers(TrainerStore.syncLog(shortcut.container)));
        trainerPad.setVisibility(View.GONE);
        root.addView(trainerPad);
    }

    private TextView roundButton(String symbol, String description, Runnable action) {
        TextView view = DeckUi.text(context, symbol, 17, DeckUi.NEON, true);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setAlpha(0.55f);
        view.setBackground(DeckUi.pressable(context, DeckUi.box(context, 0xb3000000, 0x99a566ff, 22, 1.5f), DeckUi.box(context, 0xe6000000, DeckUi.NEON, 22, 2), 22));
        // Never takes keyboard or gamepad focus away from the game.
        view.setFocusable(false);
        if (action != null) view.setOnClickListener((v) -> action.run());
        return view;
    }

    private void updateGyroButton(GyroSettings settings) {
        gyroButton.setVisibility(settings.mode == GyroSettings.TOGGLE && !padInUse ? View.VISIBLE : View.GONE);
    }

    /** Somebody plays with a gamepad: the round buttons only cover the picture. */
    public void onGamepadUsed() {
        if (padInUse || !allowed || isOpen() || recorder != null || arranging || meter.isMeasuring()) return;
        if (android.os.SystemClock.uptimeMillis() - touched < SHOWN_AFTER_TOUCH) return;
        padInUse = true;
        showButtons();
    }

    /** A finger on the screen brings them back. */
    public void onScreenTouched() {
        touched = android.os.SystemClock.uptimeMillis();
        if (!padInUse) return;
        padInUse = false;
        showButtons();
    }

    private void showButtons() {
        handle.setVisibility(allowed && !padInUse ? View.VISIBLE : View.GONE);
        if (allowed) updateGyroButton(new GyroSettings(shortcut));
    }

    private void showGyroState(boolean on) {
        gyroButton.setAlpha(on ? 1f : 0.55f);
        gyroButton.setTextColor(on ? DeckUi.ON_NEON : DeckUi.NEON);
        gyroButton.setBackground(DeckUi.box(context, on ? DeckUi.NEON : 0xb3000000, 0x99a566ff, 22, 1.5f));
    }

    public void setVisible(boolean visible) {
        if (!visible) {
            cancelMacroWork();
            close();
        }
        allowed = visible;
        showButtons();
        if (!visible) {
            gyroButton.setVisibility(View.GONE);
            trainerPad.setVisibility(View.GONE);
        }
    }

    public boolean isOpen() {
        return panel != null;
    }

    public void toggle() {
        if (recorder != null) {
            finishRecording();
            return;
        }
        if (arranging) {
            finishArranging();
            return;
        }
        if (isOpen()) close();
        else open();
    }

    public void close() {
        if (panel == null) return;
        root.removeView(panel);
        panel = null;
        measureView = null;
        hdrView = null;
        host.onPanelClosed();
    }

    /** The round button shows what it will end now. */
    private void showWork(String text, int color) {
        handle.setText(text != null ? text : "⚡");
        handle.setTextColor(text != null ? 0xffffffff : DeckUi.NEON);
        handle.setTextSize(text != null ? 14 : 17);
        handle.setAlpha(text != null ? 1 : 0.55f);
        handle.setBackground(text != null ? DeckUi.box(context, color, 0xffffffff, 22, 1.5f) : DeckUi.pressable(context, DeckUi.box(context, 0xb3000000, 0x99a566ff, 22, 1.5f), DeckUi.box(context, 0xe6000000, DeckUi.NEON, 22, 2), 22));
    }

    private void startRecording() {
        close();
        recorder = new Macro.Recorder();
        recordedSeconds = 0;
        host.recordMacro(recorder);
        AppUtils.showToast(context, R.string.deck_macro_recording);
        recordTick();
    }

    private void recordTick() {
        if (recorder == null) return;
        if (recordedSeconds >= LONGEST_RECORDING) {
            finishRecording();
            return;
        }
        showWork("■ "+recordedSeconds++, 0xffd02840);
        handle.postDelayed(recordTick, 1000);
    }

    private void finishRecording() {
        java.util.ArrayList<Macro.Step> steps = recorder.finish(android.os.SystemClock.uptimeMillis());
        cancelMacroWork();
        if (steps.isEmpty()) AppUtils.showToast(context, R.string.deck_macro_nothing);
        else MacroSection.edit(context, shortcut, -1, steps, host::macrosChanged);
    }

    private void startArranging() {
        close();
        arranging = true;
        host.arrangeMacros(true);
        showWork("✓", 0xff1f9d4d);
        AppUtils.showToast(context, R.string.deck_macro_arranging);
    }

    private void finishArranging() {
        cancelMacroWork();
        AppUtils.showToast(context, R.string.deck_macro_arranged);
    }

    private void cancelMacroWork() {
        handle.removeCallbacks(recordTick);
        if (recorder != null) host.recordMacro(null);
        if (arranging) host.arrangeMacros(false);
        if (recorder != null || arranging) showWork(null, 0);
        recorder = null;
        arranging = false;
    }

    private void put(String key, String value) {
        shortcut.putExtra(key, value);
        shortcut.saveData();
    }

    public void open() {
        if (isOpen()) return;
        LinearLayout column = DeckUi.column(context);
        int padding = DeckUi.dp(context, 16);
        column.setPadding(padding, DeckUi.dp(context, 10), padding, padding);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = DeckUi.text(context, shortcut.name, 18, DeckUi.TEXT, true);
        title.setMaxLines(1);
        TextView closeButton = roundButton("✕", context.getString(R.string.deck_close), this::close);
        closeButton.setAlpha(1);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(DeckUi.dp(context, 44), DeckUi.dp(context, 44));
        if (DeckUi.isArabic(context)) header.addView(closeButton, closeParams);
        header.addView(title, DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (!DeckUi.isArabic(context)) header.addView(closeButton, closeParams);
        column.addView(header);

        if (GameStore.hasPlaces(context)) column.addView(DeckUi.button(context, "💾  "+context.getString(R.string.deck_slots_save), true, () -> {
            close();
            host.showSlots();
        }), DeckUi.fill(context, 12));
        addFrames(column);
        addTrainer(column);
        section(column, R.string.deck_macros, R.string.deck_macros_hint, MacroSection.build(context, shortcut, new MacroSection.Live() {
            @Override
            public void record() {
                startRecording();
            }

            @Override
            public void arrange() {
                startArranging();
            }
        }, host::macrosChanged));

        section(column, R.string.deck_skin, 0, DeckUi.chips(context, ButtonSkins.names(context), ButtonSkins.getChoice(context), (index) -> {
            ButtonSkins.setChoice(context, index);
            host.setButtonSkin(index);
        }));
        section(column, R.string.deck_skin_motion, 0, ButtonSkins.motionChips(context, () -> host.setButtonSkin(ButtonSkins.getChoice(context))));

        GyroSettings gyroSettings = new GyroSettings(shortcut);
        section(column, R.string.deck_gyro, 0, GyroSection.build(context, gyroSettings, () -> {
            gyro.apply(gyroSettings);
            updateGyroButton(gyroSettings);
        }));
        if (GyroController.isAvailable(context)) column.addView(DeckUi.button(context, context.getString(R.string.deck_gyro_calibrate), false, () -> {
            AppUtils.showToast(context, R.string.deck_gyro_calibrating);
            gyro.apply(gyroSettings);
            gyro.calibrate((success) -> AppUtils.showToast(context, success ? R.string.deck_gyro_calibrated : R.string.deck_gyro_moved));
        }), DeckUi.fill(context, 10));

        ScrollView scroll = new ScrollView(context);
        scroll.addView(column);
        scroll.setBackground(DeckUi.box(context, 0xf20e0b26, 0xff5a35c8, 18, 1.5f));
        scroll.setClickable(true);
        boolean arabic = DeckUi.isArabic(context);
        int width = Math.min(DeckUi.dp(context, 400), root.getWidth() * 3 / 5);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Math.max(width, DeckUi.dp(context, 300)), ViewGroup.LayoutParams.MATCH_PARENT, arabic ? Gravity.RIGHT : Gravity.LEFT);
        int margin = DeckUi.dp(context, 8);
        params.setMargins(margin, margin, margin, margin);
        root.addView(scroll, params);
        panel = scroll;
    }

    private void addFrames(LinearLayout column) {
        int current = GameStore.getFpsLimit(shortcut), selected = -1;
        String[] labels = new String[FPS.length];
        for (int i = 0; i < FPS.length; i++) {
            labels[i] = FPS[i] == 0 ? context.getString(R.string.deck_unlimited) : String.valueOf(FPS[i]);
            if (FPS[i] == current) selected = i;
        }
        ViewGroup chips = (ViewGroup)DeckUi.chips(context, labels, selected, (index) -> applyLimit(FPS[index]));
        section(column, R.string.deck_fps_limit, 0, chips);
        if (frameGen != null) column.addView(DeckUi.text(context, frameGen.describe(), 14, DeckUi.TEXT, false), DeckUi.fill(context, 8));

        measureView = DeckUi.text(context, measureText != null ? measureText : context.getString(R.string.deck_measure_hint), 14, DeckUi.TEXT_DIM, false);
        column.addView(measureView, DeckUi.fill(context, 10));
        column.addView(DeckUi.button(context, context.getString(R.string.deck_measure), false, () -> {
            if (meter.isMeasuring()) return;
            close();
            AppUtils.showToast(context, R.string.deck_measure_started);
            meter.measure((left) -> handle.setText(String.valueOf(left)), this::showResult);
        }), DeckUi.fill(context, 6));

        int sharp = parse(shortcut.getExtra("sharpen", "0"));
        section(column, R.string.deck_sharpen, 0, DeckUi.chips(context, GyroSection.strings(context, R.string.deck_off, R.string.deck_sharpen_light, R.string.deck_sharpen_strong), sharp, (index) -> {
            put("sharpen", index == 0 ? null : String.valueOf(index));
            host.setSharpness(index);
        }));

        addHdr(column);

        int hud = parse(shortcut.getExtra("hudMode", String.valueOf(shortcut.container.getHUDMode())));
        section(column, R.string.deck_hud, 0, DeckUi.chips(context, GyroSection.strings(context, R.string.deck_off, R.string.deck_hud_fps, R.string.deck_hud_full), hud, (index) -> {
            put("hudMode", String.valueOf(index));
            host.setHud(index);
        }));
    }

    private void addHdr(LinearLayout column) {
        HdrScreen screen = host.hdrScreen();
        if (screen == null) {
            section(column, R.string.deck_hdr, 0, DeckUi.text(context, context.getString(host.hdrProblem()), 13, DeckUi.TEXT_DIM, false));
            return;
        }
        section(column, R.string.deck_hdr, 0, DeckUi.chips(context, GyroSection.strings(context, R.string.deck_off, R.string.deck_on), screen.isWanted() ? 1 : 0, (index) -> {
            put(HdrScreen.EXTRA, index == 0 ? null : "1");
            screen.setOn(index == 1);
            showHdr();
        }));
        hdrView = DeckUi.text(context, screen.describe(context), 13, DeckUi.TEXT_DIM, false);
        column.addView(hdrView, DeckUi.fill(context, 6));
    }

    /** The screen takes a moment to get brighter. */
    public void showHdr() {
        if (hdrView != null) hdrView.setText(host.hdrScreen().describe(context));
    }

    public void setFrameGen(FrameGenWatch frameGen) {
        this.frameGen = frameGen;
    }

    private void applyLimit(int fps) {
        GameStore.setFpsLimit(shortcut, fps);
        shortcut.saveData();
        host.setFrameLimit(fps);
        // The limit DXVK read at start stays in force underneath, so going above it needs a restart.
        if (launchLimit > 0 && (fps == 0 || fps > launchLimit)) AppUtils.showToast(context, R.string.deck_fps_after_restart);
    }

    private void showResult(PerfMeter.Result result) {
        handle.setText("⚡");
        File file = meter.saveTo(new File(GameStore.userDir("Logs"), shortcut.name+".fps.csv"));
        StringBuilder text = new StringBuilder(context.getString(R.string.deck_measure_result, format(result.average), format(result.stable), format(result.minimum)));
        if (result.shown > 0) text.append('\n').append(context.getString(R.string.deck_framegen_measured, format(result.shown)));
        if (result.suggestedLimit > 0) text.append('\n').append(context.getString(R.string.deck_measure_suggest, result.suggestedLimit));
        else text.append('\n').append(context.getString(R.string.deck_measure_too_low));
        if (result.gpuLoad >= 90) text.append('\n').append(context.getString(R.string.deck_measure_gpu, result.gpuLoad));
        else if (result.gpuLoad >= 0) text.append('\n').append(context.getString(R.string.deck_measure_cpu, result.gpuLoad));
        text.append('\n').append(context.getString(R.string.deck_measure_temperature, format(result.temperature)));
        if (file != null) text.append('\n').append(context.getString(R.string.deck_measure_saved, file.getName()));
        measureText = text.toString();

        open();
        measureView.setText(measureText);
        measureView.setTextColor(DeckUi.TEXT);
        if (result.suggestedLimit > 0 && result.suggestedLimit != GameStore.getFpsLimit(shortcut)) {
            ViewGroup column = (ViewGroup)measureView.getParent();
            TextView apply = DeckUi.button(context, context.getString(R.string.deck_measure_apply, result.suggestedLimit), true, null);
            apply.setOnClickListener((v) -> {
                applyLimit(result.suggestedLimit);
                close();
                open();
            });
            column.addView(apply, column.indexOfChild(measureView) + 1, DeckUi.fill(context, 8));
        }
    }

    private static String format(float value) {
        return String.format(Locale.ENGLISH, "%.0f", value);
    }

    private static int parse(String value) {
        try {
            return Math.max(0, Math.min(2, Integer.parseInt(value)));
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private void addTrainer(LinearLayout column) {
        LinearLayout content = DeckUi.column(context);
        String path = shortcut.getExtra("trainerPath");
        if (!path.isEmpty()) {
            TextView name = DeckUi.text(context, FileUtils.getName(path), 14, DeckUi.TEXT, false);
            content.addView(name, DeckUi.fill(context, 0));
            int patches = TrainerStore.countPatches(TrainerStore.syncLog(shortcut.container));
            if (trainerStarted && patches >= 0) content.addView(DeckUi.text(context, context.getString(R.string.deck_trainer_patches, patches), 13, patches > 0 ? DeckUi.NEON : DeckUi.TEXT_DIM, false), DeckUi.fill(context, 4));
            String trouble = trainerStarted ? TrainerStore.describeTrouble(context, shortcut.container) : null;
            if (trouble != null) content.addView(DeckUi.text(context, trouble, 13, DeckUi.DANGER, false), DeckUi.fill(context, 4));
            String last = trainerStarted ? TrainerStore.describeLastKey(context, shortcut.container) : null;
            if (last != null) content.addView(DeckUi.text(context, last, 13, DeckUi.TEXT, false), DeckUi.fill(context, 4));
            content.addView(DeckUi.button(context, context.getString(R.string.deck_trainer_start), true, () -> {
                close();
                trainerStarted = true;
                host.startTrainer();
            }), DeckUi.fill(context, 8));
            if (trainerStarted) {
                LinearLayout sides = buttonPair(DeckUi.button(context, context.getString(R.string.deck_trainer_to_game), false, () -> {
                    close();
                    host.showProgram(FileUtils.getName(shortcut.path));
                }), DeckUi.button(context, context.getString(R.string.deck_trainer_to_trainer), false, () -> {
                    close();
                    host.showProgram(FileUtils.getName(path));
                }));
                content.addView(sides, DeckUi.fill(context, 8));
            }
        }
        content.addView(DeckUi.button(context, context.getString(path.isEmpty() ? R.string.deck_trainer_choose : R.string.deck_trainer_change), false, () -> host.chooseTrainer(() -> {
            close();
            open();
        })), DeckUi.fill(context, 8));

        TextView keys = DeckUi.button(context, context.getString(R.string.deck_trainer_keys), false, () -> {
            setTrainerPad(trainerPad.getVisibility() != View.VISIBLE);
            close();
        });
        TextView windows = DeckUi.button(context, context.getString(R.string.active_windows), false, () -> {
            close();
            host.openWindows();
        });
        content.addView(buttonPair(keys, windows), DeckUi.fill(context, 8));
        section(column, R.string.deck_trainer, R.string.deck_trainer_hint, content);
    }

    private LinearLayout buttonPair(TextView first, TextView second) {
        LinearLayout row = new LinearLayout(context);
        for (TextView button : new TextView[]{first, second}) {
            button.setPadding(DeckUi.dp(context, 6), 0, DeckUi.dp(context, 6), 0);
            LinearLayout.LayoutParams params = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (button == second) params.leftMargin = DeckUi.dp(context, 8);
            row.addView(button, params);
        }
        return row;
    }

    /** The trainer was started together with the game. */
    public void onTrainerStarted() {
        trainerStarted = true;
    }

    public void setTrainerPad(boolean visible) {
        trainerPad.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) trainerPad.setTranslationY(Math.max(trainerPad.getTranslationY(), DeckUi.dp(context, 56)));
    }

    private void section(LinearLayout column, int titleResId, int hintResId, View content) {
        column.addView(DeckUi.text(context, context.getString(titleResId), 15, DeckUi.NEON, true), DeckUi.fill(context, 18));
        if (hintResId != 0) column.addView(DeckUi.text(context, context.getString(hintResId), 13, DeckUi.TEXT_DIM, false), DeckUi.fill(context, 2));
        column.addView(content, DeckUi.fill(context, 8));
    }
}

package com.winlator.deck;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.ViewGroup;

import com.winlator.ControlsEditorActivity;
import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.box64.Box64Preset;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.contentdialog.ShortcutSettingsDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.FileUtils;
import com.winlator.core.ImageUtils;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.InputControlsManager;

import java.util.ArrayList;

/** Everything about one game on one page. Choices are saved the moment they are tapped. */
public class GameSettingsDialog extends DeckDialog {
    private static final int[] HEIGHTS = {540, 720, 900, 1080};
    private static final int[] FPS = {30, 40, 45, 60, 90, 120, 0};
    private final MainActivity activity;
    private final Shortcut shortcut;
    private final Runnable onPlay;
    private final Runnable onChange;
    private ViewGroup modeChips, sizeChips, fpsChips, sharpenChips;

    public GameSettingsDialog(MainActivity activity, Shortcut shortcut, Runnable onPlay, Runnable onChange) {
        super(activity, shortcut.name);
        this.activity = activity;
        this.shortcut = shortcut;
        this.onPlay = onPlay;
        this.onChange = onChange;

        performance();
        picture();
        directX();
        controls();
        macros();
        gyro();
        trainer();
        cover();
        saves();
        troubleshooting();
        manage();

        panel.addView(DeckUi.button(context, context.getString(R.string.deck_play), true, () -> {
            dismiss();
            onPlay.run();
        }), DeckUi.fill(context, 12));
    }

    private void performance() {
        String[] modes = {context.getString(R.string.deck_mode_battery), context.getString(R.string.deck_mode_smooth), context.getString(R.string.deck_mode_balanced), context.getString(R.string.deck_mode_max)};
        modeChips = (ViewGroup)DeckUi.chips(context, modes, GameStore.currentMode(context, shortcut), (index) -> {
            GameStore.applyMode(context, shortcut, GameStore.Mode.values()[index]);
            shortcut.saveData();
            syncChips();
        });
        section(R.string.deck_mode, R.string.deck_mode_hint, modeChips);

        String[] sizes = new String[HEIGHTS.length];
        for (int i = 0; i < sizes.length; i++) sizes[i] = GameStore.screenSize(context, HEIGHTS[i]).replace("x", "×");
        sizeChips = (ViewGroup)DeckUi.chips(context, sizes, sizeIndex(), (index) -> {
            put("screenSize", GameStore.screenSize(context, HEIGHTS[index]));
            syncChips();
        });
        section(R.string.deck_resolution, 0, sizeChips);

        String[] limits = new String[FPS.length];
        for (int i = 0; i < limits.length; i++) limits[i] = FPS[i] == 0 ? context.getString(R.string.deck_unlimited) : String.valueOf(FPS[i]);
        fpsChips = (ViewGroup)DeckUi.chips(context, limits, fpsIndex(), (index) -> {
            GameStore.setFpsLimit(shortcut, FPS[index]);
            shortcut.saveData();
            syncChips();
        });
        section(R.string.deck_fps_limit, R.string.deck_fps_limit_hint, fpsChips);
        if (FrameGen.isOffered()) frameGeneration();
    }

    private void frameGeneration() {
        int obstacle = FrameGen.obstacle(context, shortcut);
        String[] names = {context.getString(R.string.deck_off), "2x"};
        android.widget.LinearLayout content = DeckUi.column(context);
        ViewGroup chips = (ViewGroup)DeckUi.chips(context, names, FrameGen.isOn(shortcut) && obstacle == 0 ? 1 : 0, (index) -> {
            shortcut.putExtra(FrameGen.NOTE, null);
            shortcut.putExtra(FrameGen.TRIAL, null);
            put(FrameGen.KEY, index == 1 ? "2" : null);
        });
        content.addView(chips, DeckUi.fill(context, 0));
        if (obstacle != 0) {
            for (int i = 0; i < chips.getChildCount(); i++) chips.getChildAt(i).setEnabled(false);
            chips.setAlpha(0.45f);
            content.addView(DeckUi.text(context, context.getString(obstacle), 13, DeckUi.DANGER, false), DeckUi.fill(context, 6));
        }
        else if (!shortcut.getExtra(FrameGen.NOTE).isEmpty()) {
            content.addView(DeckUi.text(context, FrameGen.isOn(shortcut) ? context.getString(R.string.deck_framegen_last_time, shortcut.getExtra(FrameGen.NOTE)) : shortcut.getExtra(FrameGen.NOTE), 13, DeckUi.DANGER, false), DeckUi.fill(context, 6));
        }
        section(R.string.deck_framegen, R.string.deck_framegen_hint, content);
    }

    private int sizeIndex() {
        String size = shortcut.getExtra("screenSize", shortcut.container.getScreenSize());
        for (int i = 0; i < HEIGHTS.length; i++) if (size.equals(GameStore.screenSize(context, HEIGHTS[i]))) return i;
        return -1;
    }

    private int fpsIndex() {
        int fps = GameStore.getFpsLimit(shortcut);
        for (int i = 0; i < FPS.length; i++) if (FPS[i] == fps) return i;
        return -1;
    }

    private void syncChips() {
        DeckUi.selectChip(modeChips, GameStore.currentMode(context, shortcut));
        DeckUi.selectChip(sizeChips, sizeIndex());
        DeckUi.selectChip(fpsChips, fpsIndex());
        String level = shortcut.getExtra("sharpen", "0");
        if (sharpenChips != null) DeckUi.selectChip(sharpenChips, level.equals("2") ? 2 : level.equals("1") ? 1 : 0);
    }

    private void put(String key, String value) {
        shortcut.putExtra(key, value);
        shortcut.saveData();
    }

    private void picture() {
        String[] shapes = {context.getString(R.string.deck_keep_shape), context.getString(R.string.deck_stretch), context.getString(R.string.deck_stretch_wide)};
        section(R.string.deck_fullscreen, R.string.deck_fullscreen_hint, DeckUi.chips(context, shapes, GameFixes.shape(shortcut), (index) -> put("stretch", String.valueOf(index))));

        String[] sharpen = {context.getString(R.string.deck_off), context.getString(R.string.deck_sharpen_light), context.getString(R.string.deck_sharpen_strong)};
        String level = shortcut.getExtra("sharpen", "0");
        sharpenChips = (ViewGroup)DeckUi.chips(context, sharpen, level.equals("2") ? 2 : level.equals("1") ? 1 : 0, (index) -> put("sharpen", index == 0 ? null : String.valueOf(index)));
        section(R.string.deck_sharpen, R.string.deck_sharpen_hint, sharpenChips);

        String[] hud = {context.getString(R.string.deck_off), context.getString(R.string.deck_hud_fps), context.getString(R.string.deck_hud_full)};
        int selected;
        try {
            selected = Integer.parseInt(shortcut.getExtra("hudMode", String.valueOf(shortcut.container.getHUDMode())));
        }
        catch (NumberFormatException e) {
            selected = 0;
        }
        section(R.string.deck_hud, 0, DeckUi.chips(context, hud, selected, (index) -> put("hudMode", String.valueOf(index))));
    }

    private void directX() {
        boolean tombRaider = GameFixes.isTombRaider(shortcut.path);
        String[] names = {context.getString(R.string.deck_dx_auto), "DirectX 9", "DirectX 11", "DirectX 12"};
        android.widget.LinearLayout content = DeckUi.column(context);
        android.widget.TextView support = DeckUi.text(context, context.getString(R.string.deck_dx_reading), 13, DeckUi.TEXT_DIM, false);
        java.util.TreeSet<Integer> known = new java.util.TreeSet<>();
        ViewGroup[] chips = new ViewGroup[1];
        chips[0] = (ViewGroup)DeckUi.chips(context, names, directXIndex(), (index) -> {
            int version = index == 0 ? 0 : DirectX.VERSIONS[index - 1];
            if (version != 0 && !known.isEmpty() && !known.contains(version)) {
                AppUtils.showToast(context, context.getString(R.string.deck_dx_missing, version));
                DeckUi.selectChip(chips[0], directXIndex());
                return;
            }
            DirectX.setChoice(shortcut, version);
        });
        content.addView(chips[0], DeckUi.fill(context, 0));
        content.addView(support, DeckUi.fill(context, 6));
        section(R.string.deck_dx, tombRaider ? R.string.deck_dx_hint_tomb_raider : R.string.deck_dx_hint, content);

        new Thread(() -> {
            java.util.TreeSet<Integer> found = DirectX.supported(shortcut);
            activity.runOnUiThread(() -> {
                known.addAll(found);
                StringBuilder list = new StringBuilder();
                for (int version : found) list.append(list.length() > 0 ? ", " : "").append(version);
                support.setText(found.isEmpty() ? context.getString(R.string.deck_dx_unknown) : context.getString(R.string.deck_dx_supported, list));
            });
        }).start();
    }

    private int directXIndex() {
        int choice = DirectX.getChoice(shortcut);
        for (int i = 0; i < DirectX.VERSIONS.length; i++) if (DirectX.VERSIONS[i] == choice) return i + 1;
        return 0;
    }

    private void controls() {
        InputControlsManager manager = new InputControlsManager(context);
        ArrayList<ControlsProfile> profiles = manager.getProfiles(true);
        String current = shortcut.getExtra("controlsProfile", "0");
        String[] names = new String[profiles.size() + 1];
        names[0] = context.getString(R.string.deck_off);
        int selected = 0;
        for (int i = 0; i < profiles.size(); i++) {
            names[i + 1] = profiles.get(i).getName();
            if (current.equals(String.valueOf(profiles.get(i).id))) selected = i + 1;
        }
        section(R.string.deck_controls, R.string.deck_controls_hint, DeckUi.chips(context, names, selected, (index) -> put("controlsProfile", index == 0 ? null : String.valueOf(profiles.get(index - 1).id))));

        body.addView(DeckUi.button(context, context.getString(R.string.deck_edit_controls), false, this::editControls), DeckUi.fill(context, 8));

        String[] pad = {context.getString(R.string.deck_pad_hide), context.getString(R.string.deck_pad_keep)};
        section(R.string.deck_pad, 0, DeckUi.chips(context, pad, shortcut.getExtra("keepTouchControls").equals("1") ? 1 : 0, (index) -> put("keepTouchControls", index == 1 ? "1" : null)));
    }

    private void macros() {
        section(R.string.deck_macros, R.string.deck_macros_hint, MacroSection.build(context, shortcut, null, () -> {}));
    }

    private void gyro() {
        section(R.string.deck_gyro, R.string.deck_gyro_hint, GyroSection.build(context, new GyroSettings(shortcut), () -> {}));
    }

    private void trainer() {
        String path = shortcut.getExtra("trainerPath");
        android.widget.LinearLayout content = DeckUi.column(context);
        if (!path.isEmpty()) {
            content.addView(DeckUi.text(context, FileUtils.getName(path), 15, DeckUi.TEXT, false), DeckUi.fill(context, 0));
            String[] start = {context.getString(R.string.deck_trainer_manual), context.getString(R.string.deck_trainer_auto)};
            content.addView(DeckUi.chips(context, start, shortcut.getExtra("trainerAuto").equals("1") ? 1 : 0, (index) -> put("trainerAuto", index == 1 ? "1" : null)), DeckUi.fill(context, 8));
        }
        android.view.View choose = DeckUi.button(context, context.getString(path.isEmpty() ? R.string.deck_trainer_choose : R.string.deck_trainer_change), false, () -> {
            dismiss();
            TrainerStore.choose(activity, shortcut, () -> {
                onChange.run();
                new GameSettingsDialog(activity, shortcut, onPlay, onChange).show();
            });
        });
        if (path.isEmpty()) content.addView(choose, DeckUi.fill(context, 0));
        else content.addView(buttonRow(choose, DeckUi.button(context, context.getString(R.string.deck_trainer_remove), false, () -> {
            shortcut.putExtra("trainerAuto", null);
            put("trainerPath", null);
            dismiss();
            new GameSettingsDialog(activity, shortcut, onPlay, onChange).show();
        })), DeckUi.fill(context, 8));
        section(R.string.deck_trainer, R.string.deck_trainer_hint, content);
    }

    /** The first edit makes a private copy, so moving a button here never changes another game. */
    private void editControls() {
        InputControlsManager manager = new InputControlsManager(context);
        int id;
        try {
            id = Integer.parseInt(shortcut.getExtra("controlsProfile", "0"));
        }
        catch (NumberFormatException e) {
            id = 0;
        }
        ControlsProfile profile = id > 0 ? manager.getProfile(id) : null;
        if (profile == null) {
            AppUtils.showToast(context, R.string.deck_pick_layout_first);
            return;
        }

        if (!String.valueOf(id).equals(shortcut.getExtra("ownProfile"))) {
            profile = manager.duplicateProfile(profile);
            profile.setName(shortcut.name);
            profile.save();
            shortcut.putExtra("controlsProfile", String.valueOf(profile.id));
            put("ownProfile", String.valueOf(profile.id));
        }

        Intent intent = new Intent(context, ControlsEditorActivity.class);
        intent.putExtra("profile_id", profile.id);
        dismiss();
        context.startActivity(intent);
    }

    private void cover() {
        section(R.string.deck_cover, R.string.deck_cover_hint, buttonRow(
            DeckUi.button(context, context.getString(R.string.deck_cover_online), false, () -> {
                dismiss();
                new CoverDialog(context, shortcut, onChange).show();
            }),
            DeckUi.button(context, context.getString(R.string.deck_cover_device), false, this::pickCover),
            DeckUi.button(context, context.getString(R.string.deck_cover_remove), false, () -> {
                GameStore.coverFile(context, shortcut).delete();
                onChange.run();
                AppUtils.showToast(context, R.string.deck_cover_removed);
            })
        ));
    }

    private void pickCover() {
        activity.setOpenFileCallback((uri) -> {
            Bitmap bitmap = ImageUtils.getBitmapFromUri(context, uri, 1200);
            if (bitmap != null && GameStore.saveBitmap(bitmap, GameStore.coverFile(context, shortcut), Bitmap.CompressFormat.JPEG)) onChange.run();
            else AppUtils.showToast(context, R.string.deck_cover_unreadable);
        });
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        dismiss();
        activity.startActivityForResult(intent, MainActivity.OPEN_FILE_REQUEST_CODE);
    }

    private void saves() {
        String[] ask = {context.getString(R.string.deck_ask_on), context.getString(R.string.deck_ask_off)};
        if (GameStore.hasPlaces(context)) section(R.string.deck_ask, R.string.deck_ask_hint, DeckUi.chips(context, ask, shortcut.getExtra("askStart").equals("0") ? 1 : 0, (index) -> put("askStart", index == 1 ? "0" : null)));
        String[] freeze = {context.getString(R.string.deck_freeze_on), context.getString(R.string.deck_off)};
        if (GameStore.hasFreezing(context)) section(R.string.deck_freeze, R.string.deck_freeze_setting_hint, DeckUi.chips(context, freeze, shortcut.getExtra("freeze").equals("0") ? 1 : 0, (index) -> put("freeze", index == 1 ? "0" : null)));
    }

    private void troubleshooting() {
        String[] presets = {context.getString(R.string.deck_box64_auto), context.getString(R.string.deck_box64_fast), context.getString(R.string.deck_box64_middle), context.getString(R.string.deck_box64_stable)};
        String[] ids = {"", Box64Preset.PERFORMANCE, Box64Preset.INTERMEDIATE, Box64Preset.STABILITY};
        String current = shortcut.getExtra("box64Preset");
        int selected = -1;
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(current)) selected = i;
        section(R.string.deck_compat, R.string.deck_compat_hint, DeckUi.chips(context, presets, selected, (index) -> {
            // Choosing anew also forgets what an earlier error changed.
            shortcut.putExtra("box64Auto", null);
            put("box64Preset", index == 0 ? null : ids[index]);
        }));

        String[] log = {context.getString(R.string.deck_off), context.getString(R.string.deck_log_on)};
        section(R.string.deck_log, R.string.deck_log_hint, DeckUi.chips(context, log, shortcut.getExtra("recordLog").equals("1") ? 1 : 0, (index) -> put("recordLog", index == 1 ? "1" : null)));
    }

    private void manage() {
        section(R.string.deck_manage, 0, buttonRow(
            DeckUi.button(context, context.getString(R.string.deck_advanced), false, () -> {
                dismiss();
                new ShortcutSettingsDialog(context, shortcut, onChange).show();
            }),
            DeckUi.button(context, context.getString(R.string.rename), false, () -> {
                dismiss();
                ContentDialog.prompt(context, R.string.rename, shortcut.name, (name) -> {
                    if (!GameStore.renameGame(shortcut, name)) AppUtils.showToast(context, R.string.there_already_file_with_that_name);
                    onChange.run();
                });
            })
        ));
        android.widget.TextView remove = DeckUi.button(context, context.getString(R.string.deck_remove_game), false, () -> {
            dismiss();
            ContentDialog.confirm(context, R.string.deck_remove_game_confirm, () -> {
                GameStore.removeGame(context, shortcut);
                onChange.run();
            });
        });
        remove.setTextColor(DeckUi.DANGER);
        body.addView(buttonRow(DeckUi.button(context, context.getString(R.string.deck_reset), false, () -> {
            dismiss();
            ContentDialog.confirm(context, R.string.deck_reset_confirm, () -> {
                GameStore.resetSettings(context, shortcut);
                onChange.run();
            });
        }), remove), DeckUi.fill(context, 8));
    }
}

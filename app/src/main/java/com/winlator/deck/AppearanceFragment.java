package com.winlator.deck;

import android.graphics.RectF;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.TextView;
import com.winlator.core.Callback;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Executors;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.core.AppUtils;
import com.winlator.core.ImageUtils;
import com.winlator.core.WineThemeManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;

/** How things look: the frame of the chosen game, the mouse pointer and the Windows desktop. */
public class AppearanceFragment extends Fragment {
    private MainActivity activity;
    private LinearLayout column;
    private FlowLayout wallpapers;
    private LinearLayout pointerArea;
    private LinearLayout effectArea;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        activity = (MainActivity)requireActivity();
        ScrollView scroll = new ScrollView(activity);
        column = DeckUi.column(activity);
        int padding = DeckUi.dp(activity, 16);
        column.setPadding(padding, padding, padding, padding * 2);
        scroll.addView(column);
        addEffect();
        addBackground();
        addPointer();
        addWallpaper();
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        ActionBar actionBar = activity.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(R.string.deck_appearance);
    }

    @Override
    public void onStop() {
        super.onStop();
        CoverEffect.release();
    }

    private void addTitle(int titleResId, int hintResId, int top) {
        column.addView(DeckUi.text(activity, activity.getString(titleResId), 17, DeckUi.NEON, true), DeckUi.fill(activity, top));
        column.addView(DeckUi.text(activity, activity.getString(hintResId), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 2));
    }

    private void addEffect() {
        addTitle(R.string.deck_effect, R.string.deck_effect_hint, 0);
        FrameLayout stage = new FrameLayout(activity), card = new FrameLayout(activity);
        stage.setClipChildren(false);
        card.setClipChildren(false);
        ImageView picture = new ImageView(activity);
        picture.setImageResource(R.drawable.deck_logo);
        picture.setBackground(DeckUi.box(activity, DeckUi.SURFACE, 0xff5a35c8, 15, 1.5f));
        int inset = DeckUi.dp(activity, 14);
        picture.setPadding(inset, inset, inset, inset);
        card.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        CoverEffect effect = new CoverEffect(activity, 15);
        effect.show(CoverEffect.getChoice(activity));
        card.addView(effect, CoverEffect.around(activity));
        column.addView(DeckUi.chips(activity, CoverEffect.names(activity), CoverEffect.indexOf(CoverEffect.getChoice(activity)), (index) -> {
            CoverEffect.setChoice(activity, CoverEffect.ORDER[index]);
            effect.show(CoverEffect.ORDER[index]);
        }), DeckUi.fill(activity, 10));
        stage.addView(card, new FrameLayout.LayoutParams(DeckUi.dp(activity, 150), DeckUi.dp(activity, 225), Gravity.CENTER));
        LinearLayout.LayoutParams params = DeckUi.fill(activity, 4);
        params.height = DeckUi.dp(activity, 270);
        column.addView(stage, params);
    }

    private void addBackground() {
        addTitle(R.string.deck_background, R.string.deck_background_hint, 16);
        String[] names = GyroSection.strings(activity, R.string.deck_background_moving, R.string.deck_background_still);
        column.addView(DeckUi.chips(activity, names, WavesView.isStill(activity) ? 1 : 0, (index) -> activity.getWaves().setStill(index == 1)), DeckUi.fill(activity, 10));
    }

    private void addPointer() {
        addTitle(R.string.deck_pointer, R.string.deck_pointer_hint, 16);
        pointerArea = DeckUi.column(activity);
        column.addView(pointerArea, DeckUi.fill(activity, 0));
        showPointers();
        addTitle(R.string.deck_mouse, R.string.deck_mouse_hint, 24);
        effectArea = DeckUi.column(activity);
        column.addView(effectArea, DeckUi.fill(activity, 0));
        showEffects();
    }

    private void showEffects() {
        effectArea.removeAllViews();
        if (!OwnEffects.exist(activity)) {
            effectArea.addView(DeckUi.text(activity, activity.getString(R.string.deck_mouse_none), 14, DeckUi.TEXT, false), DeckUi.fill(activity, 10));
            return;
        }
        EffectsPad pad = new EffectsPad(activity);
        LinearLayout.LayoutParams params = DeckUi.fill(activity, 10);
        params.height = DeckUi.dp(activity, 170);
        effectArea.addView(pad, params);
        SharedPreferences preferences = OwnEffects.preferences(activity);
        String[] onOff = GyroSection.strings(activity, R.string.deck_off, R.string.deck_on);
        addChoice(R.string.deck_mouse_trail, onOff, preferences.getBoolean(OwnEffects.TRAIL, true) ? 1 : 0, (index) -> {
            preferences.edit().putBoolean(OwnEffects.TRAIL, index == 1).apply();
            pad.reload();
        });
        addChoice(R.string.deck_mouse_clicks, onOff, preferences.getBoolean(OwnEffects.CLICKS, true) ? 1 : 0, (index) -> {
            preferences.edit().putBoolean(OwnEffects.CLICKS, index == 1).apply();
            pad.reload();
        });
        addChoice(R.string.deck_mouse_which, GyroSection.strings(activity, R.string.deck_mouse_arrow, R.string.deck_mouse_every), preferences.getBoolean(OwnEffects.EVERY, false) ? 1 : 0, (index) -> preferences.edit().putBoolean(OwnEffects.EVERY, index == 1).apply());
        addChoice(R.string.deck_mouse_amount, GyroSection.strings(activity, R.string.deck_mouse_few, R.string.deck_size_normal, R.string.deck_mouse_many), preferences.getInt(OwnEffects.AMOUNT, 1), (index) -> {
            preferences.edit().putInt(OwnEffects.AMOUNT, index).apply();
            pad.reload();
        });
        addChoice(R.string.deck_mouse_size, GyroSection.strings(activity, R.string.deck_size_small, R.string.deck_size_normal, R.string.deck_size_big), preferences.getInt(OwnEffects.BIG, 1), (index) -> {
            preferences.edit().putInt(OwnEffects.BIG, index).apply();
            pad.reload();
        });
    }

    private void addChoice(int titleResId, String[] names, int selected, Callback<Integer> onSelect) {
        effectArea.addView(DeckUi.text(activity, activity.getString(titleResId), 14, DeckUi.TEXT, false), DeckUi.fill(activity, 14));
        effectArea.addView(DeckUi.chips(activity, names, selected, onSelect), DeckUi.fill(activity, 6));
    }

    private void showPointers() {
        pointerArea.removeAllViews();
        int style = PointerShapes.getStyle(activity);
        PointerPreview preview = new PointerPreview(activity);
        preview.setOnShapeTap((shape) -> pickOnePointer(shape));
        TextView hint = DeckUi.text(activity, activity.getString(R.string.deck_pointer_tap), 13, DeckUi.TEXT_DIM, false);
        hint.setVisibility(style == PointerShapes.OWN ? View.VISIBLE : View.GONE);
        pointerArea.addView(DeckUi.chips(activity, GyroSection.strings(activity, R.string.deck_pointer_white, R.string.deck_pointer_black, R.string.deck_pointer_neon, R.string.deck_pointer_old, R.string.deck_pointer_own), style, (index) -> {
            if (index == PointerShapes.OWN && !OwnPointers.exist(activity)) {
                activity.runOnUiThread(this::showPointers);
                pickPointers();
                return;
            }
            PointerShapes.setStyle(activity, index);
            preview.show(index);
            hint.setVisibility(index == PointerShapes.OWN ? View.VISIBLE : View.GONE);
        }), DeckUi.fill(activity, 10));
        LinearLayout.LayoutParams params = DeckUi.fill(activity, 10);
        params.height = DeckUi.dp(activity, 64);
        pointerArea.addView(preview, params);
        pointerArea.addView(hint, DeckUi.fill(activity, 4));
        pointerArea.addView(DeckUi.button(activity, activity.getString(R.string.deck_pointer_pick), false, this::pickPointers), DeckUi.fill(activity, 10));
    }

    private void pickPointers() {
        pick((uris) -> {
            boolean before = OwnEffects.exist(activity);
            long stamp = OwnEffects.changed(activity);
            int count = OwnPointers.add(activity, uris);
            if (OwnEffects.exist(activity) && (!before || OwnEffects.changed(activity) != stamp)) return activity.getString(R.string.deck_mouse_added, count);
            return count == 0 ? activity.getString(R.string.deck_pointer_unknown) : activity.getString(R.string.deck_pointer_added, count);
        });
    }

    private void pickOnePointer(int shape) {
        if (PointerShapes.getStyle(activity) != PointerShapes.OWN) return;
        pick((uris) -> OwnPointers.set(activity, shape, uris.get(0)) ? activity.getString(R.string.deck_pointer_added, 1) : activity.getString(R.string.deck_pointer_unknown));
    }

    private interface Import {
        String run(ArrayList<Uri> uris) throws IOException;
    }

    private void pick(Import job) {
        try {
            activity.pickFiles("*/*", (uris) -> {
                if (uris.isEmpty() || !isAdded()) return;
                activity.preloaderDialog.show(R.string.deck_saves_working);
                Executors.newSingleThreadExecutor().execute(() -> {
                    String message;
                    try {
                        message = job.run(uris);
                    }
                    catch (OwnPointers.UnknownArchive e) {
                        message = activity.getString(R.string.deck_pointer_zip_only);
                    }
                    catch (IOException | RuntimeException e) {
                        message = activity.getString(R.string.deck_pointer_unknown);
                    }
                    final String text = message;
                    activity.runOnUiThread(() -> {
                        activity.preloaderDialog.close();
                        if (!isAdded()) return;
                        if (OwnPointers.exist(activity)) PointerShapes.setStyle(activity, PointerShapes.OWN);
                        showPointers();
                        showEffects();
                        AppUtils.showToast(activity, text);
                    });
                });
            });
        }
        catch (android.content.ActivityNotFoundException e) {
            AppUtils.showToast(activity, R.string.deck_pointer_unknown);
        }
    }

    private void addWallpaper() {
        addTitle(R.string.deck_wallpaper, R.string.deck_wallpaper_hint, 24);
        wallpapers = new FlowLayout(activity, DeckUi.dp(activity, 10));
        column.addView(wallpapers, DeckUi.fill(activity, 10));
        column.addView(DeckUi.button(activity, activity.getString(R.string.deck_wallpaper_own), false, this::pickPicture), DeckUi.fill(activity, 12));
        showWallpapers();
    }

    private void showWallpapers() {
        ArrayList<Container> containers = new ContainerManager(activity).getContainers();
        WineThemeManager.ThemeInfo current = new WineThemeManager.ThemeInfo(containers.isEmpty() ? WineThemeManager.DEFAULT_DESKTOP_THEME : containers.get(0).getDesktopTheme());
        ArrayList<String> sources = new ArrayList<>(Arrays.asList(WineThemeManager.WALLPAPERS));
        File own = WineThemeManager.getUserWallpaperFile(activity);
        if (own.isFile()) sources.add(0, "user-wallpaper");

        wallpapers.removeAllViews();
        for (String source : sources) {
            boolean active = current.backgroundType == WineThemeManager.BackgroundType.IMAGE && source.equals(current.wallpaperId);
            // The flow layout lets every child choose its size, and a picture would choose its own.
            ImageView image = new ImageView(activity) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    setMeasuredDimension(DeckUi.dp(activity, 152), DeckUi.dp(activity, 95));
                }
            };
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(source.equals("user-wallpaper") ? GameStore.decode(own, 320) : WineThemeManager.loadWallpaper(activity, source, 320));
            image.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), DeckUi.dp(activity, 12));
                }
            });
            image.setClipToOutline(true);
            image.setForeground(active ? DeckUi.box(activity, 0, DeckUi.NEON, 12, 3) : DeckUi.box(activity, 0, DeckUi.EDGE, 12, 1));
            image.setContentDescription(activity.getString(R.string.deck_wallpaper)+" "+(sources.indexOf(source) + 1));
            image.setSelected(active);
            image.setFocusable(true);
            image.setOnClickListener((v) -> choose(source));
            wallpapers.addView(image);
        }
    }

    /** Applies to every environment; it is written the next time one starts. */
    private void choose(String source) {
        ArrayList<Container> containers = new ContainerManager(activity).getContainers();
        if (containers.isEmpty()) {
            AppUtils.showToast(activity, R.string.deck_wallpaper_no_windows);
            return;
        }
        for (Container container : containers) {
            container.setDesktopTheme(WineThemeManager.withWallpaper(activity, container.getDesktopTheme(), source));
            container.saveData();
        }
        showWallpapers();
        AppUtils.showToast(activity, R.string.deck_wallpaper_set);
    }

    private void pickPicture() {
        // The system's own picker: the gallery apps answer ACTION_PICK in many ways, or not at all.
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        activity.setOpenFileCallback((data) -> {
            if (data == null || !isAdded()) return;
            Bitmap bitmap = ImageUtils.getBitmapFromUri(activity, data, 1920);
            File file = WineThemeManager.getUserWallpaperFile(activity);
            File folder = file.getParentFile();
            if (bitmap == null || !folder.isDirectory() && !folder.mkdirs() || !ImageUtils.save(bitmap, file, Bitmap.CompressFormat.PNG, 100)) {
                AppUtils.showToast(activity, R.string.deck_wallpaper_failed);
                return;
            }
            choose("user-wallpaper");
        });
        try {
            activity.startActivityForResult(intent, MainActivity.OPEN_FILE_REQUEST_CODE);
        }
        catch (android.content.ActivityNotFoundException e) {
            AppUtils.showToast(activity, R.string.deck_wallpaper_failed);
        }
    }

    /** A few of the pointers in the chosen colours, or the user's own. */
    private static class PointerPreview extends View {
        private static final int[] SHOWN = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
        private final Bitmap sheet, old;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), plain = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final HashMap<Integer, ArrayList<Bitmap>> own = new HashMap<>();
        private final HashMap<Integer, Integer> delays = new HashMap<>();
        private Callback<Integer> onShapeTap;
        private int style;

        PointerPreview(Context context) {
            super(context);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            sheet = BitmapFactory.decodeResource(context.getResources(), R.drawable.deck_cursors, options);
            old = BitmapFactory.decodeResource(context.getResources(), R.drawable.cursor, options);
            setBackground(DeckUi.box(context, 0xff33566f, DeckUi.EDGE, 12, 1));
            setContentDescription(context.getString(R.string.deck_pointer));
            for (int shape : SHOWN) {
                List<PointerFiles.Picture> pictures = OwnPointers.load(context, shape);
                if (pictures == null) continue;
                ArrayList<Bitmap> frames = new ArrayList<>();
                for (PointerFiles.Picture picture : pictures) frames.add(Bitmap.createBitmap(picture.argb, picture.width, picture.height, Bitmap.Config.ARGB_8888));
                own.put(shape, frames);
                delays.put(shape, Math.max(PointerShapes.MINIMUM_DELAY, pictures.get(0).delay));
            }
            show(PointerShapes.getStyle(context));
        }

        void setOnShapeTap(Callback<Integer> onShapeTap) {
            this.onShapeTap = onShapeTap;
        }

        void show(int style) {
            this.style = style;
            int color = PointerShapes.color(style, PreferenceManager.getDefaultSharedPreferences(getContext()).getInt("cursor_color", 0xffffff));
            // Same mixing as the shader: white becomes the colour, black its opposite.
            int edge = androidx.core.graphics.ColorUtils.calculateLuminance(color | 0xff000000) < 0.5f ? 255 : 0;
            float r = (color >> 16 & 255) - edge, g = (color >> 8 & 255) - edge, b = (color & 255) - edge;
            paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{r / 255, 0, 0, 0, edge, g / 255, 0, 0, 0, edge, b / 255, 0, 0, 0, edge, 0, 0, 0, 1, 0}));
            invalidate();
        }

        private float step() {
            return Math.min(getHeight() * 1.1f, (float)getWidth() / SHOWN.length);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (style != PointerShapes.OWN || onShapeTap == null) return false;
            int index = (int)(event.getX() / step());
            if (event.getAction() == MotionEvent.ACTION_UP && index >= 0 && index < SHOWN.length) onShapeTap.call(SHOWN[index]);
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float step = step(), size = Math.min(getHeight() * 0.72f, step * 0.86f), top = (getHeight() - size) / 2;
            if (style == PointerShapes.OLD) {
                float half = size * 16f / PointerShapes.SIZE, left = (step - half) / 2;
                canvas.drawBitmap(old, null, new RectF(left, (getHeight() - half) / 2, left + half, (getHeight() + half) / 2), paint);
                return;
            }
            boolean moves = false;
            int side = sheet.getHeight();
            for (int i = 0; i < SHOWN.length; i++) {
                float left = i * step + (step - size) / 2;
                ArrayList<Bitmap> frames = style == PointerShapes.OWN ? own.get(SHOWN[i]) : null;
                if (frames == null) {
                    canvas.drawBitmap(sheet, new Rect(SHOWN[i] * side, 0, (SHOWN[i] + 1) * side, side), new RectF(left, top, left + size, top + size), paint);
                    continue;
                }
                moves |= frames.size() > 1;
                Bitmap frame = frames.get((int)(SystemClock.uptimeMillis() / delays.get(SHOWN[i]) % frames.size()));
                float scale = size / Math.max(frame.getWidth(), frame.getHeight()), halfWidth = frame.getWidth() * scale / 2, halfHeight = frame.getHeight() * scale / 2;
                canvas.drawBitmap(frame, null, new RectF(left + size / 2 - halfWidth, top + size / 2 - halfHeight, left + size / 2 + halfWidth, top + size / 2 + halfHeight), plain);
            }
            if (moves) postInvalidateDelayed(PointerShapes.MINIMUM_DELAY);
        }
    }
}

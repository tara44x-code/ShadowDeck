package com.winlator.deck;

import android.content.Context;
import android.content.Intent;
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

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        activity = (MainActivity)requireActivity();
        ScrollView scroll = new ScrollView(activity);
        scroll.setBackgroundColor(DeckUi.BACKGROUND);
        column = DeckUi.column(activity);
        int padding = DeckUi.dp(activity, 16);
        column.setPadding(padding, padding, padding, padding * 2);
        scroll.addView(column);
        addEffect();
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
        picture.setBackground(DeckUi.box(activity, DeckUi.SURFACE, 0xff1f7a30, 15, 1.5f));
        int inset = DeckUi.dp(activity, 14);
        picture.setPadding(inset, inset, inset, inset);
        card.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        CoverEffect effect = new CoverEffect(activity, 15);
        effect.show(CoverEffect.getChoice(activity));
        card.addView(effect, CoverEffect.around(activity));
        column.addView(DeckUi.chips(activity, CoverEffect.names(activity), CoverEffect.getChoice(activity), (index) -> {
            CoverEffect.setChoice(activity, index);
            effect.show(index);
        }), DeckUi.fill(activity, 10));
        stage.addView(card, new FrameLayout.LayoutParams(DeckUi.dp(activity, 150), DeckUi.dp(activity, 225), Gravity.CENTER));
        LinearLayout.LayoutParams params = DeckUi.fill(activity, 4);
        params.height = DeckUi.dp(activity, 270);
        column.addView(stage, params);
    }

    private void addPointer() {
        addTitle(R.string.deck_pointer, R.string.deck_pointer_hint, 16);
        PointerPreview preview = new PointerPreview(activity);
        column.addView(DeckUi.chips(activity, GyroSection.strings(activity, R.string.deck_pointer_white, R.string.deck_pointer_black, R.string.deck_pointer_neon, R.string.deck_pointer_old), PointerShapes.getStyle(activity), (index) -> {
            PointerShapes.setStyle(activity, index);
            preview.show(index);
        }), DeckUi.fill(activity, 10));
        LinearLayout.LayoutParams params = DeckUi.fill(activity, 10);
        params.height = DeckUi.dp(activity, 64);
        column.addView(preview, params);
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
        Intent intent = new Intent(Intent.ACTION_PICK);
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

    /** A few of the pointers in the chosen colours. */
    private static class PointerPreview extends View {
        private static final int[] SHOWN = {0, 1, 2, 4, 5, 7, 9, 11};
        private final Bitmap sheet, old;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private int style;

        PointerPreview(Context context) {
            super(context);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            sheet = BitmapFactory.decodeResource(context.getResources(), R.drawable.deck_cursors, options);
            old = BitmapFactory.decodeResource(context.getResources(), R.drawable.cursor, options);
            setBackground(DeckUi.box(context, 0xff33566f, DeckUi.EDGE, 12, 1));
            show(PointerShapes.getStyle(context));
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

        @Override
        protected void onDraw(Canvas canvas) {
            int size = Math.round(getHeight() * 0.72f), top = (getHeight() - size) / 2, side = sheet.getHeight();
            int gap = Math.min(size / 2, Math.max(0, (getWidth() - size * SHOWN.length) / (SHOWN.length + 1)));
            if (style == PointerShapes.OLD) {
                int half = Math.round(size * 16f / PointerShapes.SIZE);
                canvas.drawBitmap(old, null, new Rect(gap + size / 8, top, gap + size / 8 + half, top + half), paint);
                return;
            }
            for (int i = 0; i < SHOWN.length; i++) {
                int left = gap + i * (size + gap);
                canvas.drawBitmap(sheet, new Rect(SHOWN[i] * side, 0, (SHOWN[i] + 1) * side, side), new Rect(left, top, left + size, top + size), paint);
            }
        }
    }
}

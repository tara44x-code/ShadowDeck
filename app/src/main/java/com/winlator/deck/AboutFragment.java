package com.winlator.deck;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Bundle;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.core.AppUtils;

/** Who made this and what was added to it. The picture opens the project's page. */
public class AboutFragment extends Fragment {
    private static final String PAGE = "https://github.com/tara44x-code/ShadowDeck";
    /** Title, explanation, colour. */
    private static final int[][] ADDED = {
        {R.string.deck_new_trainer, R.string.deck_new_trainer_text, 0xffff5d6c},
        {R.string.deck_new_gyro, R.string.deck_new_gyro_text, 0xff4fc8ff},
        {R.string.deck_new_fps, R.string.deck_new_fps_text, 0xffa566ff},
        {R.string.deck_new_directx, R.string.deck_new_directx_text, 0xffb48cff},
        {R.string.deck_new_buttons, R.string.deck_new_buttons_text, 0xffff9a3c},
        {R.string.deck_macros, R.string.deck_new_macros_text, 0xffff7ab8},
        {R.string.deck_mouse, R.string.deck_new_mouse_text, 0xffb58cff},
        {R.string.deck_new_effect, R.string.deck_new_effect_text, 0xff5cf2c8},
        {R.string.deck_new_looks, R.string.deck_new_looks_text, 0xffffd84a},
        {R.string.deck_new_saves, R.string.deck_new_saves_text, 0xffff86cf},
        {R.string.deck_new_covers, R.string.deck_new_covers_text, 0xff8fb4ff},
        {R.string.deck_new_runtimes, R.string.deck_new_runtimes_text, 0xffc3f04a},
        {R.string.deck_new_update, R.string.deck_new_update_text, 0xff58e0f0}
    };
    private MainActivity activity;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        activity = (MainActivity)requireActivity();
        int screen = activity.getResources().getConfiguration().screenWidthDp;
        // On the tablet the picture stands beside the list, on a narrow screen above it.
        boolean wide = screen >= 720;
        ScrollView scroll = new ScrollView(activity);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        int padding = DeckUi.dp(activity, 20);
        page.setPadding(padding, padding + DeckUi.dp(activity, 4), padding, padding * 2);
        scroll.addView(page);

        // The name below the picture should be in sight without scrolling.
        int tall = Math.max(320, activity.getResources().getConfiguration().screenHeightDp - 220);
        View person = createPerson(Math.min(Math.min(300, tall * 941 / 1672), wide ? screen * 32 / 100 : screen - 80));
        LinearLayout list = createList();
        if (wide) {
            LinearLayout.LayoutParams listParams = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            boolean arabic = DeckUi.isArabic(activity);
            int gap = DeckUi.dp(activity, 28);
            if (arabic) listParams.rightMargin = gap;
            else listParams.leftMargin = gap;
            LinearLayout.LayoutParams personParams = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
            page.addView(arabic ? list : person, arabic ? listParams : personParams);
            page.addView(arabic ? person : list, arabic ? personParams : listParams);
        }
        else {
            LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
            params.gravity = Gravity.CENTER_HORIZONTAL;
            page.addView(person, params);
            page.addView(list, DeckUi.fill(activity, 28));
        }
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        ActionBar actionBar = activity.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(R.string.about);
    }

    @Override
    public void onStop() {
        super.onStop();
        CoverEffect.release();
    }

    private View createPerson(int widthDp) {
        LinearLayout person = DeckUi.column(activity);
        person.setClipChildren(false);
        person.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout card = new FrameLayout(activity);
        card.setClipChildren(false);
        ImageView picture = new ImageView(activity);
        picture.setImageResource(R.drawable.deck_mohanad);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setContentDescription(activity.getString(R.string.deck_about_open));
        picture.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), DeckUi.dp(activity, 18));
            }
        });
        picture.setClipToOutline(true);
        picture.setFocusable(true);
        picture.setOnClickListener((v) -> openPage());
        card.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        CoverEffect effect = new CoverEffect(activity, 18);
        effect.show(FramePainter.SHADOW);
        card.addView(effect, CoverEffect.around(activity));
        int width = DeckUi.dp(activity, widthDp);
        person.addView(card, new LinearLayout.LayoutParams(width, width * 1672 / 941));

        TextView name = DeckUi.text(activity, activity.getString(R.string.deck_about_name), 28, DeckUi.NEON, true);
        name.setGravity(Gravity.CENTER);
        name.setShadowLayer(DeckUi.dp(activity, 10), 0, 0, 0xaaa566ff);
        person.addView(name, new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams)name.getLayoutParams()).topMargin = DeckUi.dp(activity, 20);
        TextView hint = DeckUi.text(activity, "ShadowDeck "+Updater.installedVersion(activity)+"\n"+activity.getString(R.string.deck_about_hint), 14, DeckUi.TEXT_DIM, false);
        hint.setGravity(Gravity.CENTER);
        person.addView(hint, new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        return person;
    }

    private LinearLayout createList() {
        LinearLayout list = DeckUi.column(activity);
        list.addView(DeckUi.text(activity, activity.getString(R.string.deck_about_added), 21, DeckUi.TEXT, true), DeckUi.fill(activity, 0));
        boolean arabic = DeckUi.isArabic(activity);
        for (int i = 0; i < ADDED.length; i++) {
            int color = ADDED[i][2];
            LinearLayout card = new LinearLayout(activity);
            card.setGravity(Gravity.CENTER_VERTICAL);
            int padding = DeckUi.dp(activity, 12);
            card.setPadding(padding, padding, padding, padding);
            card.setBackground(DeckUi.box(activity, mix(color, DeckUi.SURFACE, 0.09f), mix(color, DeckUi.SURFACE, 0.55f), 14, 1.2f));
            TextView number = DeckUi.text(activity, String.valueOf(i + 1), 17, color, true);
            number.setGravity(Gravity.CENTER);
            number.setBackground(DeckUi.box(activity, mix(color, DeckUi.SURFACE, 0.20f), color, 20, 1.5f));
            int size = DeckUi.dp(activity, 40);
            LinearLayout.LayoutParams numberParams = new LinearLayout.LayoutParams(size, size);
            LinearLayout texts = DeckUi.column(activity);
            texts.addView(DeckUi.text(activity, activity.getString(ADDED[i][0]), 16, color, true), DeckUi.fill(activity, 0));
            texts.addView(DeckUi.text(activity, activity.getString(ADDED[i][1]), 14, DeckUi.TEXT, false), DeckUi.fill(activity, 2));
            LinearLayout.LayoutParams textParams = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (arabic) textParams.rightMargin = padding;
            else textParams.leftMargin = padding;
            card.addView(arabic ? texts : number, arabic ? textParams : numberParams);
            card.addView(arabic ? number : texts, arabic ? numberParams : textParams);
            list.addView(card, DeckUi.fill(activity, 10));
        }
        TextView licences = DeckUi.text(activity, activity.getString(R.string.deck_licences), 13, DeckUi.TEXT_DIM, false);
        licences.setPadding(0, DeckUi.dp(activity, 12), 0, DeckUi.dp(activity, 12));
        licences.setFocusable(true);
        licences.setOnClickListener((v) -> showLicences());
        list.addView(licences, DeckUi.fill(activity, 12));
        return list;
    }

    private static int mix(int color, int ground, float amount) {
        return androidx.core.graphics.ColorUtils.blendARGB(ground, color, amount);
    }

    private void openPage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)));
        }
        catch (ActivityNotFoundException e) {
            AppUtils.showToast(activity, PAGE);
        }
    }

    /** The free software inside asks for these notices to stay reachable. */
    private void showLicences() {
        new DeckDialog(activity, activity.getString(R.string.deck_licences)) {
            {
                String html = String.join("<br><br>",
                    "<b>Winlator 11.3</b> by BrunoSX, LGPL-2.1, modified: <a href=\"https://github.com/brunodev85/winlator\">github.com/brunodev85/winlator</a>",
                    "ShadowDeck source code, LGPL-2.1: <a href=\""+PAGE+"\">github.com/tara44x-code/ShadowDeck</a>",
                    "GLIBC patches: <a href=\"https://github.com/termux-pacman/glibc-packages\">Termux Pacman</a>",
                    "Wine: <a href=\"https://www.winehq.org\">winehq.org</a>",
                    "Box64 by <a href=\"https://github.com/ptitSeb\">ptitSeb</a>",
                    "Mesa (Turnip, Zink, VirGL): <a href=\"https://www.mesa3d.org\">mesa3d.org</a>",
                    "DXVK: <a href=\"https://github.com/doitsujin/dxvk\">github.com/doitsujin/dxvk</a>",
                    "Frame generation: <a href=\"https://github.com/ducvd89/bloodframe\">Bloodframe 2.1.0</a>, MIT, Copyright (c) 2025 lsfg-vk, (c) 2026 Cid (ducvd89), with dxbc (zlib), pe-parse (MIT) and volk (MIT). Lossless.dll is not included",
                    "VKD3D: <a href=\"https://gitlab.winehq.org/wine/vkd3d\">gitlab.winehq.org/wine/vkd3d</a>",
                    "CNC DDraw: <a href=\"https://github.com/FunkyFr3sh/cnc-ddraw\">github.com/FunkyFr3sh/cnc-ddraw</a>");
                TextView text = DeckUi.text(context, Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY), 14, DeckUi.TEXT, false);
                text.setTextDirection(View.TEXT_DIRECTION_LTR);
                text.setGravity(Gravity.LEFT);
                text.setLinkTextColor(DeckUi.NEON);
                text.setMovementMethod(LinkMovementMethod.getInstance());
                body.addView(text, DeckUi.fill(context, 8));
                // These licences ask for their full text to come along.
                byte[] full = com.winlator.core.FileUtils.read(context, "licenses/frame-generation.txt");
                if (full != null) {
                    TextView licence = DeckUi.text(context, new String(full, java.nio.charset.StandardCharsets.UTF_8), 11, DeckUi.TEXT_DIM, false);
                    licence.setTextDirection(View.TEXT_DIRECTION_LTR);
                    licence.setGravity(Gravity.LEFT);
                    body.addView(licence, DeckUi.fill(context, 20));
                }
            }
        }.show();
    }
}

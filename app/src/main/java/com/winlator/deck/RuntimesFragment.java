package com.winlator.deck;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.ContainerManager;
import com.winlator.core.AppUtils;

import java.io.File;
import java.util.Locale;

/**
 * Libraries games ask for. DirectX and the older Visual C++ files ship inside the app; the rest are
 * installed from the user's own copy or the vendor's page, because their licences forbid bundling.
 */
public class RuntimesFragment extends Fragment {
    private static class Runtime {
        final String name;
        final int hintResId;
        final String pattern;
        final String url;

        Runtime(String name, int hintResId, String pattern, String url) {
            this.name = name;
            this.hintResId = hintResId;
            this.pattern = pattern;
            this.url = url;
        }
    }

    private static final String[] BUILT_IN = {
        "DirectX 9 (d3dx9_24 – 43)", "DirectX 10 / 11 (d3dx10, d3dx11, d3dcompiler)", "DirectX 12 (VKD3D)", "DXVK (DirectX 8 – 11 → Vulkan)",
        "XAudio 2 / XACT / X3DAudio", "DirectSound / DirectMusic", "Visual C++ 2005 / 2008 / 2010", "Windows Media Decoder", "OpenGL (Gladio / Zink / VirGL)"
    };

    private static final Runtime[] INSTALLABLE = {
        new Runtime("Visual C++ 2015 – 2022 (x64)", R.string.deck_rt_vc64, "vc_?redist.*x64.*\\.exe", "https://aka.ms/vs/17/release/vc_redist.x64.exe"),
        new Runtime("Visual C++ 2015 – 2022 (x86)", R.string.deck_rt_vc86, "vc_?redist.*x86.*\\.exe", "https://aka.ms/vs/17/release/vc_redist.x86.exe"),
        new Runtime("NVIDIA PhysX", R.string.deck_rt_physx, "physx.*\\.(exe|msi)", "https://www.nvidia.com/en-us/drivers/physx/physx-9-23-1019-driver/"),
        new Runtime("OpenAL", R.string.deck_rt_openal, "oalinst.*\\.exe", "https://www.openal.org/downloads/"),
        new Runtime(".NET (Wine Mono 10.1.0)", R.string.deck_rt_net, "wine-mono-10\\.1\\.0.*\\.msi", "https://dl.winehq.org/wine/wine-mono/10.1.0/"),
        new Runtime("All in One Runtimes", R.string.deck_rt_aio, "(aio|all.?in.?one).*runtimes?.*\\.exe", null)
    };

    private MainActivity activity;
    private LinearLayout column;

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
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        ActionBar actionBar = activity.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(R.string.deck_runtimes);
        rebuild();
    }

    private void rebuild() {
        column.removeAllViews();
        column.addView(DeckUi.text(activity, activity.getString(R.string.deck_rt_builtin), 17, DeckUi.NEON, true), DeckUi.fill(activity, 0));
        column.addView(DeckUi.text(activity, activity.getString(R.string.deck_rt_builtin_hint), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 2));
        FlowLayout flow = new FlowLayout(activity, DeckUi.dp(activity, 8));
        for (String name : BUILT_IN) {
            TextView tag = DeckUi.text(activity, "✓ "+name, 13, DeckUi.TEXT, false);
            tag.setPadding(DeckUi.dp(activity, 12), DeckUi.dp(activity, 8), DeckUi.dp(activity, 12), DeckUi.dp(activity, 8));
            tag.setBackground(DeckUi.box(activity, DeckUi.SURFACE, 0xff1f7a30, 10, 1));
            flow.addView(tag);
        }
        column.addView(flow, DeckUi.fill(activity, 10));

        column.addView(DeckUi.text(activity, activity.getString(R.string.deck_rt_extra), 17, DeckUi.NEON, true), DeckUi.fill(activity, 26));
        column.addView(DeckUi.text(activity, activity.getString(R.string.deck_rt_extra_hint), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 2));
        for (Runtime runtime : INSTALLABLE) addCard(runtime);

        View other = DeckUi.button(activity, activity.getString(R.string.deck_rt_other), false, () ->
            new ExePickerDialog(activity, R.string.deck_rt_other, new String[]{"exe", "msi", "bat"}, new File(AppUtils.DIRECTORY_DOWNLOADS), this::install).show());
        column.addView(other, DeckUi.fill(activity, 16));
    }

    private void addCard(Runtime runtime) {
        File file = find(runtime);
        LinearLayout card = new LinearLayout(activity);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int padding = DeckUi.dp(activity, 14);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(DeckUi.box(activity, DeckUi.SURFACE, DeckUi.EDGE, 14, 1));

        LinearLayout texts = DeckUi.column(activity);
        texts.addView(DeckUi.text(activity, runtime.name, 16, DeckUi.TEXT, true), DeckUi.fill(activity, 0));
        texts.addView(DeckUi.text(activity, activity.getString(runtime.hintResId), 13, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 2));
        if (file != null) texts.addView(DeckUi.text(activity, activity.getString(R.string.deck_rt_found, file.getName()), 13, DeckUi.NEON, false), DeckUi.fill(activity, 2));

        View action;
        if (file != null) action = DeckUi.button(activity, activity.getString(R.string.deck_rt_install), true, () -> install(file));
        else if (runtime.url != null) action = DeckUi.button(activity, activity.getString(R.string.deck_rt_get), false, () -> openPage(runtime.url));
        else action = null;

        LinearLayout.LayoutParams textParams = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        textParams.leftMargin = textParams.rightMargin = DeckUi.dp(activity, 6);
        if (action != null && DeckUi.isArabic(activity)) card.addView(action);
        card.addView(texts, textParams);
        if (action != null && !DeckUi.isArabic(activity)) card.addView(action);
        column.addView(card, DeckUi.fill(activity, 10));
    }

    private File find(Runtime runtime) {
        File downloads = new File(AppUtils.DIRECTORY_DOWNLOADS);
        for (File dir : new File[]{GameStore.userDir("Runtimes"), downloads}) {
            File[] files = dir.listFiles((file) -> file.isFile() && file.getName().toLowerCase(Locale.ENGLISH).replace(' ', '_').matches(runtime.pattern));
            if (files != null && files.length > 0) return files[0];
        }
        return null;
    }

    private void openPage(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        }
        catch (ActivityNotFoundException e) {
            AppUtils.showToast(activity, R.string.deck_no_browser);
        }
    }

    private void install(File file) {
        if (!activity.isSystemReady()) {
            AppUtils.showToast(activity, R.string.deck_system_not_ready);
            return;
        }
        activity.preloaderDialog.show(R.string.deck_preparing);
        GameStore.withContainer(activity, new ContainerManager(activity), (container) -> {
            activity.preloaderDialog.close();
            // Registers a drive letter for the folder when it is on an SD card.
            if (container == null || GameStore.toDOSPath(container, file) == null) {
                AppUtils.showToast(activity, R.string.deck_add_failed);
                return;
            }
            Intent intent = new Intent(activity, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            intent.putExtra("exec_path", file.getAbsolutePath());
            intent.putExtra("return_to_runtimes", true);
            activity.startActivity(intent);
        });
    }
}

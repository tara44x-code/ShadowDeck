package com.winlator.deck;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.winlator.MainActivity;
import com.winlator.R;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.ContainerManager;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.WineUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LibraryFragment extends Fragment {
    private static final int COVER_WIDTH = 480;
    private static final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> covers = new LruCache<String, Bitmap>(48 * 1024 * 1024) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull Bitmap value) {
            return value.getByteCount();
        }
    };
    private final ArrayList<Shortcut> games = new ArrayList<>();
    private final ArrayList<Shortcut> visible = new ArrayList<>();
    private MainActivity activity;
    private ContainerManager manager;
    private RecyclerView grid;
    private View emptyView;
    private TextView countView;
    private EditText searchView;
    /** Path of the game with the living frame. A second tap starts it. */
    private String selected;
    private int effect;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        activity = (MainActivity)requireActivity();
        LinearLayout root = DeckUi.column(activity);
        root.setBackgroundColor(DeckUi.BACKGROUND);
        root.addView(createHeader());

        FrameLayout content = new FrameLayout(activity);
        grid = new RecyclerView(activity);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        int padding = DeckUi.dp(activity, 10);
        grid.setPadding(padding, 0, padding, DeckUi.dp(activity, 24));
        grid.setLayoutManager(new GridLayoutManager(activity, spanCount()));
        grid.setAdapter(new GameAdapter());
        content.addView(grid);
        emptyView = createEmptyView();
        content.addView(emptyView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(content, DeckUi.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        ActionBar actionBar = activity.getSupportActionBar();
        if (actionBar != null) actionBar.setTitle(R.string.app_name);
        effect = CoverEffect.getChoice(activity);
        refresh();
    }

    @Override
    public void onStop() {
        super.onStop();
        // A game about to start needs the memory more.
        CoverEffect.release();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (grid != null) ((GridLayoutManager)grid.getLayoutManager()).setSpanCount(spanCount());
    }

    private int spanCount() {
        return Math.max(2, activity.getResources().getConfiguration().screenWidthDp / 176);
    }

    private View createHeader() {
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int side = DeckUi.dp(activity, 16);
        header.setPadding(side, DeckUi.dp(activity, 12), side, DeckUi.dp(activity, 12));

        countView = DeckUi.text(activity, "", 15, DeckUi.TEXT_DIM, false);
        countView.setMaxLines(1);

        searchView = new EditText(activity);
        searchView.setHint(R.string.deck_search_games);
        searchView.setHintTextColor(DeckUi.TEXT_DIM);
        searchView.setTextColor(DeckUi.TEXT);
        searchView.setTextSize(15);
        searchView.setSingleLine(true);
        searchView.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchView.setGravity(DeckUi.startGravity(activity) | Gravity.CENTER_VERTICAL);
        searchView.setBackground(DeckUi.box(activity, DeckUi.SURFACE_HIGH, DeckUi.EDGE, 12, 1));
        searchView.setPadding(DeckUi.dp(activity, 14), 0, DeckUi.dp(activity, 14), 0);
        searchView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable text) {
                filter();
            }
        });

        View addButton = DeckUi.button(activity, activity.getString(R.string.deck_add_game), true, this::addGame);
        LinearLayout.LayoutParams searchParams = DeckUi.lp(0, DeckUi.dp(activity, 46), 1);
        searchParams.leftMargin = searchParams.rightMargin = DeckUi.dp(activity, 10);

        if (DeckUi.isArabic(activity)) {
            header.addView(addButton);
            header.addView(searchView, searchParams);
            header.addView(countView);
        }
        else {
            header.addView(countView);
            header.addView(searchView, searchParams);
            header.addView(addButton);
        }
        // Keep the keyboard closed until the user taps the search box.
        header.setFocusableInTouchMode(true);
        return header;
    }

    private View createEmptyView() {
        LinearLayout empty = DeckUi.column(activity);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        int padding = DeckUi.dp(activity, 24);
        empty.setPadding(padding, padding, padding, padding);
        ImageView logo = new ImageView(activity);
        logo.setImageResource(R.drawable.deck_logo);
        empty.addView(logo, new LinearLayout.LayoutParams(DeckUi.dp(activity, 260), DeckUi.dp(activity, 176)));
        TextView title = DeckUi.text(activity, activity.getString(R.string.deck_empty_title), 21, DeckUi.TEXT, true);
        title.setGravity(Gravity.CENTER);
        empty.addView(title, DeckUi.fill(activity, 16));
        TextView hint = DeckUi.text(activity, activity.getString(R.string.deck_empty_hint), 15, DeckUi.TEXT_DIM, false);
        hint.setGravity(Gravity.CENTER);
        empty.addView(hint, DeckUi.fill(activity, 6));
        LinearLayout.LayoutParams params = DeckUi.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        params.topMargin = DeckUi.dp(activity, 18);
        empty.addView(DeckUi.button(activity, activity.getString(R.string.deck_add_game), true, this::addGame), params);
        return empty;
    }

    private void refresh() {
        if (!isAdded()) return;
        manager = new ContainerManager(activity);
        games.clear();
        games.addAll(GameStore.loadGames(manager));
        filter();
    }

    private void filter() {
        String query = searchView.getText().toString().trim().toLowerCase(Locale.ROOT);
        visible.clear();
        for (Shortcut game : games) if (query.isEmpty() || game.name.toLowerCase(Locale.ROOT).contains(query)) visible.add(game);
        countView.setText(activity.getString(R.string.deck_game_count, games.size()));
        emptyView.setVisibility(games.isEmpty() ? View.VISIBLE : View.GONE);
        grid.getAdapter().notifyDataSetChanged();
    }

    private void addGame() {
        if (!activity.isSystemReady()) {
            AppUtils.showToast(activity, R.string.deck_system_not_ready);
            return;
        }
        File last = new File(activity.getPreferences(Context.MODE_PRIVATE).getString("last_folder", AppUtils.DIRECTORY_DOWNLOADS));
        new ExePickerDialog(activity, R.string.deck_pick_exe, new String[]{"exe", "bat"}, last, (exeFile) -> {
            File folder = exeFile.getParentFile();
            File parent = folder != null && folder.getParentFile() != null ? folder.getParentFile() : folder;
            if (parent != null) activity.getPreferences(Context.MODE_PRIVATE).edit().putString("last_folder", parent.getPath()).apply();
            ContentDialog.prompt(activity, R.string.deck_game_name, GameStore.guessName(exeFile), (name) -> createGame(exeFile, name));
        }).show();
    }

    private void createGame(File exeFile, String name) {
        activity.preloaderDialog.show(R.string.deck_preparing);
        ContainerManager target = new ContainerManager(activity);
        GameStore.withContainer(activity, target, (container) -> executor.execute(() -> {
            File file = container != null ? GameStore.addGame(activity, container, exeFile, name) : null;
            handler.post(() -> {
                activity.preloaderDialog.close();
                if (file == null) {
                    AppUtils.showToast(activity, R.string.deck_add_failed);
                    return;
                }
                refresh();
                findCover(new Shortcut(container, file));
            });
        }));
    }

    /** Only an exact title match is applied by itself; anything else is left for the user to choose. */
    private void findCover(Shortcut game) {
        CoverFinder.search(game.name, (results) -> {
            if (results == null) return;
            for (CoverFinder.Result result : results) {
                if (!normalize(result.name).equals(normalize(game.name))) continue;
                CoverFinder.loadCover(result, (bitmap) -> {
                    if (bitmap == null || !game.file.isFile()) return;
                    if (GameStore.saveBitmap(bitmap, GameStore.coverFile(activity, game), Bitmap.CompressFormat.JPEG)) refresh();
                });
                return;
            }
            if (isAdded()) AppUtils.showToast(activity, R.string.deck_cover_choose_later);
        });
    }

    static String normalize(String title) {
        return title.toLowerCase(Locale.ROOT).replaceAll("[™®©]", "").replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    private void play(Shortcut game) {
        if (!game.isLinkPath() && !new File(WineUtils.dosToUnixPath(game.path, game.container)).isFile()) {
            AppUtils.showToast(activity, R.string.deck_exe_missing);
            return;
        }
        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", game.container.id);
        intent.putExtra("shortcut_path", game.file.getPath());
        activity.startActivity(intent);
    }

    private boolean isSelected(Shortcut game) {
        return effect != FramePainter.NONE && game.file.getPath().equals(selected);
    }

    private void tap(Shortcut game) {
        if (effect == FramePainter.NONE || isSelected(game)) {
            play(game);
            return;
        }
        selected = game.file.getPath();
        for (int i = 0; i < grid.getChildCount(); i++) {
            GameHolder holder = (GameHolder)grid.getChildViewHolder(grid.getChildAt(i));
            int position = holder.getBindingAdapterPosition();
            if (position >= 0 && position < visible.size()) holder.showSelection(visible.get(position));
        }
    }

    private void showSettings(Shortcut game) {
        // Reload from disk: the editor or another dialog may have changed the file.
        Shortcut fresh = new Shortcut(game.container, game.file);
        GameSettingsDialog dialog = new GameSettingsDialog(activity, fresh, () -> play(fresh), this::refresh);
        dialog.setOnDismissListener((d) -> refresh());
        dialog.show();
    }

    /** Box art is always 2:3, whatever the column width. */
    private static class CoverView extends FrameLayout {
        CoverView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(width * 3 / 2, MeasureSpec.EXACTLY));
        }
    }

    private class GameHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView title;
        final TextView detail;
        final TextView menu;
        final CoverEffect frame;

        GameHolder(CoverView card, ImageView image, TextView title, TextView detail, TextView menu, CoverEffect frame) {
            super(card);
            this.image = image;
            this.title = title;
            this.detail = detail;
            this.menu = menu;
            this.frame = frame;
        }

        void showSelection(Shortcut game) {
            boolean on = isSelected(game);
            int fps = GameStore.getFpsLimit(game);
            String size = game.getExtra("screenSize", game.container.getScreenSize()).replace("x", "×");
            detail.setText(on ? activity.getString(R.string.deck_tap_again) : fps > 0 ? size+" · "+fps+" FPS" : size);
            frame.show(on ? effect : FramePainter.NONE);
            // Above its neighbours, so that they do not cut the flames.
            itemView.setTranslationZ(on ? DeckUi.dp(activity, 4) : 0);
            itemView.setSelected(on);
        }
    }

    private class GameAdapter extends RecyclerView.Adapter<GameHolder> {
        @NonNull
        @Override
        public GameHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            CoverView card = new CoverView(activity);
            RecyclerView.LayoutParams cardParams = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            int margin = DeckUi.dp(activity, 7);
            cardParams.setMargins(margin, margin, margin, margin);
            card.setLayoutParams(cardParams);
            card.setFocusable(true);

            FrameLayout inner = new FrameLayout(activity);
            inner.setBackground(DeckUi.box(activity, DeckUi.SURFACE, 0, 13, 0));
            float radius = DeckUi.dp(activity, 13);
            inner.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            inner.setClipToOutline(true);
            FrameLayout.LayoutParams innerParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            int inset = DeckUi.dp(activity, 3);
            innerParams.setMargins(inset, inset, inset, inset);
            card.addView(inner, innerParams);

            ImageView image = new ImageView(activity);
            inner.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout caption = DeckUi.column(activity);
            caption.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xf5000000, 0xcc000000, 0x00000000}));
            int padding = DeckUi.dp(activity, 12);
            caption.setPadding(padding, DeckUi.dp(activity, 34), padding, DeckUi.dp(activity, 11));
            TextView title = DeckUi.text(activity, "", 16, DeckUi.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            TextView detail = DeckUi.text(activity, "", 13, DeckUi.NEON, false);
            detail.setMaxLines(1);
            caption.addView(title, DeckUi.fill(activity, 0));
            caption.addView(detail, DeckUi.fill(activity, 2));
            inner.addView(caption, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

            TextView menu = DeckUi.text(activity, "⋮", 22, DeckUi.TEXT, true);
            menu.setGravity(Gravity.CENTER);
            menu.setContentDescription(activity.getString(R.string.settings));
            menu.setBackground(DeckUi.pressable(activity, DeckUi.box(activity, 0xb3000000, 0x664cff5e, 22, 1), DeckUi.box(activity, 0xe6000000, DeckUi.NEON, 22, 2), 22));
            int size = DeckUi.dp(activity, 44);
            FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(size, size, Gravity.TOP | (DeckUi.isArabic(activity) ? Gravity.LEFT : Gravity.RIGHT));
            int gap = DeckUi.dp(activity, 7);
            menuParams.setMargins(gap, gap, gap, gap);
            inner.addView(menu, menuParams);

            card.setForeground(DeckUi.box(activity, 0, 0xff1f7a30, 15, 1.5f));
            card.setOnFocusChangeListener((view, focused) -> highlight(view, focused));
            card.setOnTouchListener((view, event) -> {
                int action = event.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) highlight(view, true);
                else if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) highlight(view, view.isFocused());
                return false;
            });
            CoverEffect frame = new CoverEffect(activity, 15);
            frame.setVisibility(View.GONE);
            card.setClipChildren(false);
            card.addView(frame, CoverEffect.around(activity));
            return new GameHolder(card, image, title, detail, menu, frame);
        }

        private void highlight(View card, boolean on) {
            card.setForeground(on ? DeckUi.neonFrame(activity, 15) : DeckUi.box(activity, 0, 0xff1f7a30, 15, 1.5f));
            card.animate().scaleX(on ? 1.02f : 1).scaleY(on ? 1.02f : 1).setDuration(120).start();
        }

        @Override
        public void onBindViewHolder(@NonNull GameHolder holder, int position) {
            Shortcut game = visible.get(position);
            holder.title.setText(game.name);
            holder.showSelection(game);
            holder.itemView.setContentDescription(activity.getString(R.string.deck_play)+" "+game.name);
            holder.itemView.setOnClickListener((v) -> tap(game));
            holder.itemView.setOnLongClickListener((v) -> {
                showSettings(game);
                return true;
            });
            holder.menu.setOnClickListener((v) -> showSettings(game));
            loadImage(holder, game);
        }

        private void loadImage(GameHolder holder, Shortcut game) {
            File cover = GameStore.coverFile(activity, game);
            File file = cover.isFile() ? cover : GameStore.iconFile(activity, game);
            boolean isCover = file == cover;
            String key = file.getPath()+file.lastModified();
            holder.image.setTag(key);

            Bitmap cached = covers.get(key);
            showImage(holder, cached, isCover);
            if (cached != null || !file.isFile()) return;

            executor.execute(() -> {
                Bitmap bitmap = GameStore.decode(file, COVER_WIDTH);
                if (bitmap == null) return;
                handler.post(() -> {
                    covers.put(key, bitmap);
                    if (key.equals(holder.image.getTag())) showImage(holder, bitmap, isCover);
                });
            });
        }

        private void showImage(GameHolder holder, Bitmap bitmap, boolean isCover) {
            int padding = bitmap != null && isCover ? 0 : DeckUi.dp(activity, 34);
            holder.image.setPadding(padding, bitmap != null && isCover ? 0 : DeckUi.dp(activity, 20), padding, bitmap != null && isCover ? 0 : DeckUi.dp(activity, 70));
            holder.image.setScaleType(bitmap != null && isCover ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
            if (bitmap != null) holder.image.setImageBitmap(bitmap);
            else holder.image.setImageResource(R.drawable.deck_logo);
        }

        @Override
        public int getItemCount() {
            return visible.size();
        }
    }
}

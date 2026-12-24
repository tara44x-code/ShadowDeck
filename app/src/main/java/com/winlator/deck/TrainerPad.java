package com.winlator.deck;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;

import java.util.LinkedHashSet;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Small movable keyboard with only the keys trainers use as hotkeys. */
public class TrainerPad extends LinearLayout {
    private static final XKeycode[] FUNCTION = {XKeycode.KEY_F1, XKeycode.KEY_F2, XKeycode.KEY_F3, XKeycode.KEY_F4, XKeycode.KEY_F5, XKeycode.KEY_F6,
        XKeycode.KEY_F7, XKeycode.KEY_F8, XKeycode.KEY_F9, XKeycode.KEY_F10, XKeycode.KEY_F11, XKeycode.KEY_F12};
    private static final XKeycode[] NUMPAD = {XKeycode.KEY_KP_1, XKeycode.KEY_KP_2, XKeycode.KEY_KP_3, XKeycode.KEY_KP_4, XKeycode.KEY_KP_5,
        XKeycode.KEY_KP_6, XKeycode.KEY_KP_7, XKeycode.KEY_KP_8, XKeycode.KEY_KP_9, XKeycode.KEY_KP_0, XKeycode.KEY_KP_ADD, XKeycode.KEY_KP_SUBTRACT,
        XKeycode.KEY_KP_MULTIPLY, XKeycode.KEY_KP_DIVIDE};
    private static final XKeycode[] OTHER = {XKeycode.KEY_HOME, XKeycode.KEY_END, XKeycode.KEY_INSERT, XKeycode.KEY_DEL, XKeycode.KEY_PRIOR, XKeycode.KEY_NEXT};
    /** Trainers poll the keyboard, so a key has to stay down longer than one polling interval. */
    private static final int HOLD_MS = 160;
    private final XServer xServer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinkedHashSet<XKeycode> modifiers = new LinkedHashSet<>();
    private final TextView[] modifierViews = new TextView[3];
    private final TextView grip;
    private final Supplier<String> status;
    /** How many keys have been answered so far: the same key can get the same answer twice. */
    private final IntSupplier answers;
    private int checks, answered;

    public TrainerPad(Context context, XServer xServer, Runnable onClose, Supplier<String> status, IntSupplier answers) {
        super(context);
        this.xServer = xServer;
        this.status = status;
        this.answers = answers;
        setOrientation(VERTICAL);
        setClickable(true);
        setBackground(DeckUi.box(context, 0xd9101713, 0xff1f7a30, 14, 1.5f));
        int padding = DeckUi.dp(context, 8);
        setPadding(padding, padding, padding, padding);
        // Key order follows a real keyboard in every language.
        setLayoutParams(new FrameLayout.LayoutParams(DeckUi.dp(context, 556), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        grip = DeckUi.text(context, "⠿  "+context.getString(R.string.deck_trainer_keys), 14, DeckUi.NEON, true);
        grip.setGravity(Gravity.CENTER);
        grip.setMinHeight(DeckUi.dp(context, 36));
        makeDraggable(grip);
        header.addView(grip, DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = key("✕", onClose);
        close.setContentDescription(context.getString(R.string.deck_close));
        header.addView(close, new LinearLayout.LayoutParams(DeckUi.dp(context, 44), DeckUi.dp(context, 36)));
        addView(header);

        addRow(FUNCTION, "F1 F2 F3 F4 F5 F6 F7 F8 F9 F10 F11 F12".split(" "));
        addRow(NUMPAD, "N1 N2 N3 N4 N5 N6 N7 N8 N9 N0 N+ N− N× N÷".split(" "));

        LinearLayout last = new LinearLayout(context);
        XKeycode[] modifierKeys = {XKeycode.KEY_CTRL_L, XKeycode.KEY_ALT_L, XKeycode.KEY_SHIFT_L};
        String[] modifierNames = {"Ctrl", "Alt", "Shift"};
        for (int i = 0; i < 3; i++) {
            final XKeycode code = modifierKeys[i];
            modifierViews[i] = key(modifierNames[i], () -> {
                if (!modifiers.remove(code)) modifiers.add(code);
                showModifiers(modifierKeys);
            });
            last.addView(modifierViews[i], keyParams());
        }
        String[] names = {"Home", "End", "Ins", "Del", "PgUp", "PgDn"};
        for (int i = 0; i < OTHER.length; i++) {
            final XKeycode code = OTHER[i];
            last.addView(key(names[i], () -> press(code)), keyParams());
        }
        addView(last, DeckUi.fill(context, 4));
    }

    private LinearLayout.LayoutParams keyParams() {
        LinearLayout.LayoutParams params = DeckUi.lp(0, DeckUi.dp(getContext(), 42), 1);
        int gap = DeckUi.dp(getContext(), 2);
        params.leftMargin = params.rightMargin = gap;
        return params;
    }

    private void addRow(XKeycode[] codes, String[] names) {
        LinearLayout row = new LinearLayout(getContext());
        for (int i = 0; i < codes.length; i++) {
            final XKeycode code = codes[i];
            row.addView(key(names[i], () -> press(code)), keyParams());
        }
        addView(row, DeckUi.fill(getContext(), 4));
    }

    private TextView key(String name, Runnable action) {
        TextView view = DeckUi.text(getContext(), name, 13, DeckUi.TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(1);
        view.setBackground(keyBackground(false));
        view.setOnClickListener((v) -> action.run());
        return view;
    }

    private android.graphics.drawable.Drawable keyBackground(boolean active) {
        Context context = getContext();
        return DeckUi.pressable(context, DeckUi.box(context, active ? 0xff13301a : DeckUi.SURFACE_HIGH, active ? DeckUi.NEON : DeckUi.EDGE, 8, 1), DeckUi.box(context, DeckUi.SURFACE_HIGH, DeckUi.NEON, 8, 1.5f), 8);
    }

    private void showModifiers(XKeycode[] codes) {
        for (int i = 0; i < 3; i++) {
            boolean active = modifiers.contains(codes[i]);
            modifierViews[i].setBackground(keyBackground(active));
            modifierViews[i].setTextColor(active ? DeckUi.NEON : DeckUi.TEXT);
        }
    }

    /** The trainer needs seconds to answer, so say when the game has really received the change. */
    private void followAnswer() {
        checks = 0;
        handler.removeCallbacks(showAnswer);
        grip.setText(getContext().getString(R.string.deck_trainer_waiting));
        handler.postDelayed(showAnswer, 1000);
    }

    private final Runnable showAnswer = new Runnable() {
        @Override
        public void run() {
            String answer = status.get();
            boolean fresh = answers.getAsInt() > answered;
            if (fresh || ++checks >= 25) grip.setText(answer != null ? answer : getContext().getString(R.string.deck_trainer_keys));
            else handler.postDelayed(this, 1000);
        }
    };

    private void press(XKeycode code) {
        answered = answers.getAsInt();
        followAnswer();
        final XKeycode[] held = modifiers.toArray(new XKeycode[0]);
        for (XKeycode modifier : held) xServer.injectKeyPress(modifier);
        xServer.injectKeyPress(code);
        handler.postDelayed(() -> {
            xServer.injectKeyRelease(code);
            for (XKeycode modifier : held) xServer.injectKeyRelease(modifier);
        }, HOLD_MS);
    }

    private void makeDraggable(View grip) {
        final float[] start = new float[4];
        grip.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                start[0] = event.getRawX();
                start[1] = event.getRawY();
                start[2] = getTranslationX();
                start[3] = getTranslationY();
            }
            else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                View parent = (View)getParent();
                float limitX = Math.max(0, (parent.getWidth() - getWidth()) / 2f);
                setTranslationX(Math.max(-limitX, Math.min(limitX, start[2] + event.getRawX() - start[0])));
                setTranslationY(Math.max(0, Math.min(Math.max(0, parent.getHeight() - getHeight()), start[3] + event.getRawY() - start[1])));
            }
            return true;
        });
    }
}

package com.winlator.deck;

import com.winlator.inputcontrols.Binding;

import java.util.LinkedHashSet;
import java.util.List;

/** Plays a macro. Everything it presses is let go again, however it ends. */
public class MacroRunner {
    /** Main thread in the app, a pretended clock in the tests. */
    public interface Clock {
        void later(Runnable job, long delay);
        void cancel(Runnable job);
    }

    public interface Target {
        void press(Binding binding, boolean down, float value);
    }

    private final Macro macro;
    private final Clock clock;
    private final Target target;
    private final Runnable next = this::next;
    private final LinkedHashSet<Binding> down = new LinkedHashSet<>();
    private List<Macro.Step> steps;
    private boolean held, running;
    private int position;

    public MacroRunner(Macro macro, Clock clock, Target target) {
        this.macro = macro;
        this.clock = clock;
        this.target = target;
    }

    public Macro getMacro() {
        return macro;
    }

    public boolean isRunning() {
        return running;
    }

    private void send(Binding binding, float value) {
        if (value != 0) down.add(binding);
        else down.remove(binding);
        target.press(binding, value != 0, value);
    }

    private void letGo() {
        for (Binding binding : down.toArray(new Binding[0])) send(binding, 0);
    }

    public void press() {
        held = true;
        if (macro.mode == Macro.HOLD) {
            if (running) stop();
            else {
                running = true;
                for (Binding key : macro.keys) send(key, Macro.pressed(key));
            }
            return;
        }
        if (running) return;
        running = true;
        if (macro.mode == Macro.WHILE) {
            for (Binding key : macro.keys) send(key, Macro.pressed(key));
            return;
        }
        position = 0;
        steps = macro.steps();
        next();
    }

    public void release() {
        held = false;
        // A combo that repeats while held ends with the finger too, not at its own end.
        if (running && (macro.mode == Macro.WHILE || macro.mode == Macro.COMBO && macro.loop)) stop();
    }

    private void next() {
        if (!running) return;
        if (macro.mode == Macro.RAPID) {
            // The finger may leave at any time: a press that has begun lasts long enough to be seen by the game.
            int half = 500 / Math.max(1, macro.rate);
            if (down.isEmpty()) {
                if (!held && position > 0) {
                    running = false;
                    return;
                }
                position++;
                for (Binding key : macro.keys) send(key, Macro.pressed(key));
            }
            else letGo();
            clock.later(next, half);
            return;
        }

        int time = position < steps.size() ? steps.get(position).time : 0;
        while (position < steps.size() && steps.get(position).time <= time) {
            Macro.Step step = steps.get(position++);
            send(step.binding, step.value);
        }
        if (position < steps.size()) clock.later(next, steps.get(position).time - time);
        else {
            letGo();
            if (macro.loop && held && !steps.isEmpty()) {
                position = 0;
                clock.later(next, Math.max(50, macro.gap));
            }
            else running = false;
        }
    }

    public void stop() {
        clock.cancel(next);
        running = held = false;
        letGo();
    }
}

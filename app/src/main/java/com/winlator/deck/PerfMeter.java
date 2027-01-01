package com.winlator.deck;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import com.winlator.core.CPUStatus;
import com.winlator.core.Callback;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** Counts frames and, on request, measures one minute and suggests a frame limit that holds. */
public class PerfMeter {
    public static final int MEASURE_SECONDS = 60;
    static final int[] LIMITS = {120, 90, 60, 45, 40, 30};
    private final AtomicInteger frames = new AtomicInteger();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Context context;
    private ArrayList<Float> samples;
    private ArrayList<Integer> gpuSamples;
    private StringBuilder csv;
    private FrameGenerator frameGen;
    private long realBefore;
    private float shownSum;
    private boolean generated;
    private long lastTick;
    private Callback<Integer> onProgress;
    private Callback<Result> onDone;

    public static class Result {
        public float average;
        /** Reached or exceeded in nine seconds out of ten. */
        public float stable;
        public float minimum;
        /** Average on the screen, generated frames included. 0 when none were generated. */
        public float shown;
        /** 0 when even 30 does not hold. */
        public int suggestedLimit;
        /** -1 when Android hides the counter. */
        public int gpuLoad = -1;
        public float temperature;
    }

    public PerfMeter(Context context) {
        this.context = context;
    }

    /** The numbers above are about the frames the game makes; with generation the screen shows more than those. */
    public void setFrameGen(FrameGenerator frameGen) {
        this.frameGen = frameGen;
    }

    public void onFrame() {
        frames.incrementAndGet();
    }

    public boolean isMeasuring() {
        return samples != null;
    }

    public void measure(Callback<Integer> onProgress, Callback<Result> onDone) {
        if (isMeasuring()) return;
        this.onProgress = onProgress;
        this.onDone = onDone;
        samples = new ArrayList<>();
        gpuSamples = new ArrayList<>();
        csv = new StringBuilder("second,fps,shown_fps,gpu_percent,battery_c,thermal_status,cpu_mhz\n");
        frames.set(0);
        realBefore = frameGen != null ? frameGen.realFrames() : 0;
        shownSum = 0;
        generated = false;
        lastTick = System.nanoTime();
        handler.postDelayed(this::tick, 1000);
    }

    public void stop() {
        handler.removeCallbacksAndMessages(null);
        samples = null;
    }

    private void tick() {
        if (samples == null) return;
        long now = System.nanoTime();
        float shown = frames.getAndSet(0) * 1e9f / (now - lastTick), fps = shown;
        if (frameGen != null) {
            long real = frameGen.realFrames();
            if (frameGen.isActive(now)) {
                fps = (real - realBefore) * 1e9f / (now - lastTick);
                generated = true;
            }
            realBefore = real;
        }
        shownSum += shown;
        lastTick = now;
        samples.add(fps);
        int gpu = readGpuLoad();
        if (gpu >= 0) gpuSamples.add(gpu);
        csv.append(String.format(Locale.ENGLISH, "%d,%.1f,%.1f,%s,%.1f,%s,%s\n", samples.size(), fps, shown, gpu >= 0 ? String.valueOf(gpu) : "",
            batteryTemperature(context), thermalStatus(), Arrays.toString(CPUStatus.getCurrentClockSpeeds()).replaceAll("[\\[\\]]", "").replace(", ", " ")));

        if (samples.size() < MEASURE_SECONDS) {
            onProgress.call(MEASURE_SECONDS - samples.size());
            handler.postDelayed(this::tick, 1000);
            return;
        }

        Result result = analyze(samples);
        if (generated) result.shown = shownSum / samples.size();
        int sum = 0;
        for (int value : gpuSamples) sum += value;
        if (!gpuSamples.isEmpty()) result.gpuLoad = sum / gpuSamples.size();
        result.temperature = batteryTemperature(context);
        samples = null;
        onDone.call(result);
    }

    static Result analyze(List<Float> samples) {
        float[] sorted = new float[samples.size()];
        float sum = 0;
        for (int i = 0; i < sorted.length; i++) sum += sorted[i] = samples.get(i);
        Arrays.sort(sorted);

        Result result = new Result();
        result.average = sum / sorted.length;
        result.minimum = sorted[0];
        result.stable = sorted[sorted.length / 10];
        // Counting whole frames per second wobbles by about one, so 59 still counts as 60.
        for (int limit : LIMITS) {
            if (result.stable >= limit - Math.max(1, limit * 0.03f)) {
                result.suggestedLimit = limit;
                break;
            }
        }
        return result;
    }

    public File saveTo(File file) {
        if (csv == null) return null;
        file.getParentFile().mkdirs();
        try (FileWriter writer = new FileWriter(file)) {
            writer.write(csv.toString());
            return file;
        }
        catch (IOException e) {
            return null;
        }
    }

    private String thermalStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "";
        return String.valueOf(((PowerManager)context.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus());
    }

    public static float batteryTemperature(Context context) {
        Intent intent = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return intent != null ? intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f : 0;
    }

    /** Adreno only, and only on systems that leave the counter readable. */
    public static int readGpuLoad() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"))) {
            String line = reader.readLine();
            return line != null ? Integer.parseInt(line.replaceAll("[^0-9]", "")) : -1;
        }
        catch (IOException | NumberFormatException e) {
            return -1;
        }
    }
}

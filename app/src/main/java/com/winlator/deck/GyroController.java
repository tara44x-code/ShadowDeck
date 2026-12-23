package com.winlator.deck;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Surface;
import android.view.WindowManager;

import com.winlator.core.Callback;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.GamepadState;
import com.winlator.winhandler.MouseEventFlags;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XServer;

/** Turns the speed of a wrist movement into right-stick deflection or mouse movement. */
public class GyroController implements SensorEventListener {
    private static final int[] AIM_BUTTONS = {ExternalController.IDX_BUTTON_L2, ExternalController.IDX_BUTTON_R2, ExternalController.IDX_BUTTON_L1, ExternalController.IDX_BUTTON_R1};
    private static final int CALIBRATION_SAMPLES = 200;
    /** Most games ignore the first part of the stick, so small movements start just past it. */
    private static final float STICK_START = 0.2f;
    private final SensorManager sensorManager;
    private final Sensor sensor;
    private final WindowManager windowManager;
    private final XServer xServer;
    private final WinHandler winHandler;
    private final float[] smooth = new float[2];
    private final float[] rest = new float[2];
    private final float[] sums = new float[3];
    private volatile GyroSettings settings;
    private volatile boolean toggled = false;
    private boolean running = false;
    private boolean wasActive = false;
    private long lastTimestamp;
    private int calibrationLeft = 0;
    private Callback<Boolean> onCalibrated;

    public GyroController(Context context, XServer xServer, WinHandler winHandler, GyroSettings settings) {
        sensorManager = (SensorManager)context.getSystemService(Context.SENSOR_SERVICE);
        sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        windowManager = (WindowManager)context.getSystemService(Context.WINDOW_SERVICE);
        this.xServer = xServer;
        this.winHandler = winHandler;
        this.settings = settings;
    }

    public static boolean isAvailable(Context context) {
        return ((SensorManager)context.getSystemService(Context.SENSOR_SERVICE)).getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null;
    }

    public void apply(GyroSettings settings) {
        this.settings = settings;
        if (settings.mode == GyroSettings.OFF && calibrationLeft == 0) stop();
        else start();
    }

    public void start() {
        if (running || sensor == null || (settings.mode == GyroSettings.OFF && calibrationLeft == 0)) return;
        running = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        lastTimestamp = 0;
    }

    public void stop() {
        if (running) sensorManager.unregisterListener(this);
        running = false;
        release();
    }

    public boolean toggle() {
        return toggled = !toggled;
    }

    /** The tablet must lie still: the average of that time is the sensor's own drift. */
    public void calibrate(Callback<Boolean> onCalibrated) {
        if (sensor == null) {
            onCalibrated.call(false);
            return;
        }
        this.onCalibrated = onCalibrated;
        sums[0] = sums[1] = sums[2] = 0;
        calibrationLeft = CALIBRATION_SAMPLES;
        start();
    }

    private void release() {
        if (wasActive) winHandler.gamepadHandler.setGyro(0, 0);
        wasActive = false;
        smooth[0] = smooth[1] = 0;
        rest[0] = rest[1] = 0;
    }

    private boolean isActive(GyroSettings settings) {
        switch (settings.mode) {
            case GyroSettings.ALWAYS: return true;
            case GyroSettings.TOGGLE: return toggled;
            case GyroSettings.AIM:
                GamepadState state = winHandler.gamepadHandler.getPrimaryState();
                int button = AIM_BUTTONS[settings.aimButton];
                boolean pressed = state != null && (state.isPressed(button) ||
                    (button == ExternalController.IDX_BUTTON_L2 && state.triggerL > 0.25f) || (button == ExternalController.IDX_BUTTON_R2 && state.triggerR > 0.25f));
                return pressed || (settings.target == GyroSettings.MOUSE && xServer.pointer.isButtonPressed(Pointer.Button.BUTTON_RIGHT));
            default: return false;
        }
    }

    /** Sensor axes follow the device body; the result follows the picture on screen. */
    static float[] toScreen(float x, float y, int rotation) {
        switch (rotation) {
            case Surface.ROTATION_90: return new float[]{-y, x};
            case Surface.ROTATION_180: return new float[]{-x, -y};
            case Surface.ROTATION_270: return new float[]{y, -x};
            default: return new float[]{x, y};
        }
    }

    static float toStick(float speed, int sensitivity) {
        if (speed == 0) return 0;
        float value = Math.min(1, Math.abs(speed) * sensitivity * 0.13f);
        return Math.signum(speed) * (STICK_START + (1 - STICK_START) * value);
    }

    static float applyDeadZone(float speed, int level) {
        float threshold = level * 0.02f;
        return Math.abs(speed) <= threshold ? 0 : speed - Math.signum(speed) * threshold;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        GyroSettings settings = this.settings;

        if (calibrationLeft > 0) {
            for (int i = 0; i < 3; i++) sums[i] += event.values[i];
            if (Math.abs(event.values[0]) + Math.abs(event.values[1]) + Math.abs(event.values[2]) > 0.6f) finishCalibration(false);
            else if (--calibrationLeft == 0) {
                for (int i = 0; i < 3; i++) settings.bias[i] = sums[i] / CALIBRATION_SAMPLES;
                settings.save();
                finishCalibration(true);
            }
            return;
        }

        float seconds = lastTimestamp != 0 ? Math.min(0.05f, (event.timestamp - lastTimestamp) * 1e-9f) : 0;
        lastTimestamp = event.timestamp;
        if (!isActive(settings)) {
            if (wasActive) release();
            return;
        }
        wasActive = true;

        float[] turn = toScreen(event.values[0] - settings.bias[0], event.values[1] - settings.bias[1], windowManager.getDefaultDisplay().getRotation());
        // Turning right is a negative rotation around the vertical axis; tilting the top edge back towards the user looks up.
        float horizontal = applyDeadZone(-turn[1], settings.deadZone) * (settings.invertX ? -1 : 1);
        float vertical = applyDeadZone(-turn[0], settings.deadZone) * (settings.invertY ? -1 : 1);

        float keep = settings.smoothing * 0.22f;
        smooth[0] = smooth[0] * keep + horizontal * (1 - keep);
        smooth[1] = smooth[1] * keep + vertical * (1 - keep);
        for (int i = 0; i < 2; i++) if (Math.abs(smooth[i]) < 0.004f) smooth[i] = 0;

        if (settings.target == GyroSettings.STICK) {
            winHandler.gamepadHandler.setGyro(toStick(smooth[0], settings.sensitivityX), toStick(smooth[1], settings.sensitivityY));
        }
        else moveMouse(smooth[0] * settings.sensitivityX * 140 * seconds, smooth[1] * settings.sensitivityY * 140 * seconds);
    }

    private void moveMouse(float x, float y) {
        rest[0] += x;
        rest[1] += y;
        int dx = (int)rest[0], dy = (int)rest[1];
        if (dx == 0 && dy == 0) return;
        rest[0] -= dx;
        rest[1] -= dy;
        if (xServer.isRelativeMouseMovement()) winHandler.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
        else xServer.injectPointerMoveDelta(dx, dy);
    }

    private void finishCalibration(boolean success) {
        calibrationLeft = 0;
        Callback<Boolean> callback = onCalibrated;
        onCalibrated = null;
        if (settings.mode == GyroSettings.OFF) stop();
        if (callback != null) callback.call(success);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}

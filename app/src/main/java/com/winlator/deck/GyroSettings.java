package com.winlator.deck;

import com.winlator.container.Shortcut;

/** Per-game gyro options, stored with the other settings of the game. */
public class GyroSettings {
    public static final int OFF = 0, AIM = 1, ALWAYS = 2, TOGGLE = 3;
    public static final int STICK = 0, MOUSE = 1;
    private final Shortcut shortcut;
    public int mode, target, aimButton, sensitivityX, sensitivityY, smoothing, deadZone;
    public boolean invertX, invertY;
    public final float[] bias = new float[3];

    public GyroSettings(Shortcut shortcut) {
        this.shortcut = shortcut;
        mode = read("gyroMode", OFF, 0, 3);
        target = read("gyroTarget", STICK, 0, 1);
        aimButton = read("gyroAimButton", 0, 0, 3);
        sensitivityX = read("gyroSensX", 5, 1, 10);
        sensitivityY = read("gyroSensY", 5, 1, 10);
        smoothing = read("gyroSmooth", 1, 0, 3);
        deadZone = read("gyroDeadZone", 1, 0, 3);
        invertX = read("gyroInvertX", 0, 0, 1) == 1;
        invertY = read("gyroInvertY", 0, 0, 1) == 1;

        String[] parts = shortcut.getExtra("gyroBias").split(" ");
        if (parts.length == 3) {
            try {
                for (int i = 0; i < 3; i++) bias[i] = Float.parseFloat(parts[i]);
            }
            catch (NumberFormatException e) {}
        }
    }

    private int read(String key, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(shortcut.getExtra(key, String.valueOf(fallback)))));
        }
        catch (NumberFormatException e) {
            return fallback;
        }
    }

    public void save() {
        shortcut.putExtra("gyroMode", String.valueOf(mode));
        shortcut.putExtra("gyroTarget", String.valueOf(target));
        shortcut.putExtra("gyroAimButton", String.valueOf(aimButton));
        shortcut.putExtra("gyroSensX", String.valueOf(sensitivityX));
        shortcut.putExtra("gyroSensY", String.valueOf(sensitivityY));
        shortcut.putExtra("gyroSmooth", String.valueOf(smoothing));
        shortcut.putExtra("gyroDeadZone", String.valueOf(deadZone));
        shortcut.putExtra("gyroInvertX", invertX ? "1" : "0");
        shortcut.putExtra("gyroInvertY", invertY ? "1" : "0");
        shortcut.putExtra("gyroBias", bias[0]+" "+bias[1]+" "+bias[2]);
        shortcut.saveData();
    }
}

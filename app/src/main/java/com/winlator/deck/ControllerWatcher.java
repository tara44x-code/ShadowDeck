package com.winlator.deck;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;

import com.winlator.core.Callback;
import com.winlator.inputcontrols.ExternalController;

/** Reports when the first physical gamepad appears and when the last one is gone. */
public class ControllerWatcher implements InputManager.InputDeviceListener {
    private final InputManager inputManager;
    private final Callback<Boolean> callback;
    private boolean connected = false;

    public ControllerWatcher(Context context, Callback<Boolean> callback) {
        this.callback = callback;
        inputManager = (InputManager)context.getSystemService(Context.INPUT_SERVICE);
        inputManager.registerInputDeviceListener(this, new Handler(Looper.getMainLooper()));
        update();
    }

    public void stop() {
        inputManager.unregisterInputDeviceListener(this);
    }

    private void update() {
        boolean found = false;
        for (int id : InputDevice.getDeviceIds()) if (ExternalController.isGameController(InputDevice.getDevice(id))) found = true;
        if (found != connected) {
            connected = found;
            callback.call(found);
        }
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        update();
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        update();
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        update();
    }
}

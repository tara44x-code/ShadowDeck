package com.winlator.deck;

import android.app.Application;

import java.util.Locale;

public class DeckApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Wine, DXVK and registry files must never receive localized digits.
        Locale.setDefault(Locale.Category.FORMAT, Locale.ENGLISH);
    }
}

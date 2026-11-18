package fr.mehdi.chessalizer.android;

import android.app.Application;

/** Point d'entrée du processus : le rapport de plantage est branché avant toute activité. */
public class ChessalizerApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        CrashReport.install(this);
    }
}

package fr.mehdi.chessalizer.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Plantage sans câble USB : l'erreur est écrite dans un fichier, puis montrée (et copiable)
 * au lancement suivant, pour pouvoir la transmettre sans logcat.
 */
final class CrashReport {

    private static final String FILE = "crash.txt";

    private CrashReport() {
    }

    /** À appeler au démarrage du processus : enregistre toute exception non rattrapée avant le plantage. */
    static void install(Context context) {
        Context app = context.getApplicationContext();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            save(app, thread, error);
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /** Écrit le rapport ; utilisé aussi pour les erreurs rattrapées mais bloquantes (démarrage). */
    static void save(Context context, Thread thread, Throwable error) {
        try (FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), FILE))) {
            out.write(describe(thread, error).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
            // on ne doit pas masquer l'erreur d'origine
        }
    }

    /** « A: msg ← B: msg » : toute la chaîne des causes (ExceptionInInitializerError seul ne dit rien). */
    static String causes(Throwable error) {
        StringBuilder text = new StringBuilder();
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (text.length() > 0) text.append(" ← ");
            text.append(t.getClass().getName());
            if (t.getMessage() != null) text.append(": ").append(t.getMessage());
        }
        return text.toString();
    }

    static String describe(Thread thread, Throwable error) {
        StringWriter trace = new StringWriter();
        error.printStackTrace(new PrintWriter(trace));
        return "Chessalizer " + BuildConfig.VERSION_NAME + " — " + Build.MANUFACTURER + " " + Build.MODEL
                + " — Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Fil : " + thread.getName() + "\n\n" + trace;
    }

    /** Montre le rapport du plantage précédent, s'il y en a un, puis le supprime. */
    static void showIfAny(Activity activity) {
        File file = new File(activity.getFilesDir(), FILE);
        if (!file.isFile()) return;
        String text;
        try {
            text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            text = "Rapport illisible : " + e;
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        String report = text;
        new AlertDialog.Builder(activity)
                .setTitle("L'appli a planté au dernier lancement")
                .setMessage(report)
                .setPositiveButton("Copier l'erreur", (d, w) -> {
                    ClipboardManager clip = activity.getSystemService(ClipboardManager.class);
                    clip.setPrimaryClip(ClipData.newPlainText("Chessalizer crash", report));
                    Toast.makeText(activity, "Erreur copiée", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Fermer", null)
                .show();
    }
}

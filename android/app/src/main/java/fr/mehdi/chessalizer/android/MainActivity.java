package fr.mehdi.chessalizer.android;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import fr.mehdi.chessalizer.infrastructure.stockfish.StockfishEngine;
import fr.mehdi.chessalizer.infrastructure.stockfish.StockfishProperties;

import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Une seule page : express.html (la même que sur le serveur), affichée dans une WebView.
 * Les appels de la page passent par le pont {@code window.ChessalizerAndroid} au lieu de l'API HTTP.
 */
public class MainActivity extends Activity {

    /** Origine https virtuelle des fichiers embarqués (assets/web), pour que localStorage fonctionne. */
    private static final String PAGE = "https://appassets.androidplatform.net/assets/web/express.html";

    private WebView web;
    private StockfishEngine stockfish;
    /** Construit dans le fil de travail (la base d'ouvertures prend plusieurs secondes au premier lancement). */
    private volatile ExpressService service;
    private volatile Throwable startupError;
    /** Un seul fil : Stockfish ne fait qu'une recherche à la fois, les appels passent l'un après l'autre. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Android extrait les bibliothèques natives (lib*.so) dans un dossier exécutable : Stockfish y est rangé
        String path = new File(getApplicationInfo().nativeLibraryDir, "libstockfish.so").getAbsolutePath();
        stockfish = new StockfishEngine(new StockfishProperties(path,
                ExpressService.DEPTH, ExpressService.THREADS, ExpressService.HASH_MB));
        StockfishEngine engine = stockfish;
        // hors du fil principal : sinon écran blanc puis « l'appli ne répond pas » au démarrage
        worker.execute(() -> {
            try {
                service = new ExpressService(engine, new ChessComHttpSource());
            } catch (Throwable t) {
                startupError = t;
                CrashReport.save(this, Thread.currentThread(), t);   // trace complète au prochain lancement
            }
        });

        WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // pseudo mémorisé (localStorage)
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assets.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // moteur de rendu tué (mémoire) : on repart d'une activité neuve au lieu de planter l'appli
                recreate();
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri url = request.getUrl();
                if ("appassets.androidplatform.net".equals(url.getHost())) return false;
                // liens externes (« Voir sur Chess.com ») : navigateur ou appli Chess.com
                startActivity(new Intent(Intent.ACTION_VIEW, url));
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "ChessalizerAndroid");
        setContentView(web);
        web.loadUrl(PAGE);
        CrashReport.showIfAny(this);   // plantage au lancement précédent : on affiche l'erreur
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        // arrête le processus Stockfish dans un autre fil : close() attend la fin d'une recherche en cours
        StockfishEngine engine = stockfish;
        new Thread(engine::close, "stockfish-close").start();
        web.destroy();
        super.onDestroy();
    }

    /** Pont appelé par express.js (androidApi) : répond plus tard via window.__chessalizerReply. */
    final class Bridge {
        @JavascriptInterface
        public void call(int id, String method, String arg) {
            worker.execute(() -> {
                try {
                    ExpressService service = ready();
                    String json;
                    if ("recent".equals(method)) {
                        json = service.recent(arg);
                    } else if ("analyse".equals(method)) {
                        json = service.analyse(arg, (done, total) -> js("window.__chessalizerProgress && "
                                + "window.__chessalizerProgress(" + id + "," + done + "," + total + ")"));
                    } else {
                        throw new IllegalArgumentException("Méthode inconnue : " + method);
                    }
                    reply(id, true, json);
                } catch (Exception e) {
                    reply(id, false, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                }
            });
        }
    }

    private ExpressService ready() {
        ExpressService s = service;
        if (s != null) return s;
        Throwable t = startupError;
        throw new IllegalStateException("Démarrage impossible : " + (t == null ? "inconnu" : CrashReport.causes(t))
                + " (détail complet au prochain lancement)");
    }

    private void reply(int id, boolean ok, String payload) {
        js("window.__chessalizerReply(" + id + "," + ok + "," + JSONObject.quote(payload) + ")");
    }

    private void js(String script) {
        main.post(() -> {
            if (!isDestroyed()) web.evaluateJavascript(script, null);
        });
    }
}

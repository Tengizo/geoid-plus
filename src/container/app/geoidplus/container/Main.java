package app.geoidplus.container;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.ServiceLoader;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;
import org.slf4j.LoggerFactory;

/** Starts PSDA's unmodified modules and, in place of their main window, the GeoID Plus interface. */
public final class Main extends Application {

    private static final String[] MODULES = {
        "plugin-interface", "driver-interface", "geoeseal-driver", "network", "geoeid-driver", "cmssigner",
        "certificate-tool", "visual-signer", "web-signer", "card-tool", "signer", "validation", "extend-signature"};

    /** Shared with the interface module; only java.* types, because the two live in different class loaders. */
    private static final Map<String, Object> BRIDGE = new ConcurrentHashMap<>();

    private static Path res;
    private static Path data;
    private static boolean web;
    private static FileLock mainLock;

    private Framework framework;
    private Label status;

    public static void main(String[] args) throws Exception {
        res = Path.of(System.getProperty("geoid.res"));
        data = Path.of(System.getProperty("geoid.data"));
        web = args.length > 0 && args[0].startsWith("geoeid-unitool:");
        Files.createDirectories(data.resolve("inbox"));
        Locale.setDefault(new Locale("ka"));
        System.getProperties().put("geoid.bridge", BRIDGE);
        BRIDGE.put("web", web);
        if (!web) {
            mainLock = open("main.lock").tryLock();
            if (mainLock == null) {
                return; // another copy won a simultaneous start; the launcher already points at it
            }
            sun.misc.Signal.handle(new sun.misc.Signal("INFO"), s -> {
                Object wake = BRIDGE.get("onWake");
                if (wake instanceof Runnable) {
                    ((Runnable) wake).run();
                }
            });
        }
        launch(args);
    }

    private static FileChannel open(String name) throws IOException {
        return FileChannel.open(data.resolve(name), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    @Override
    public void start(Stage stage) {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setMaxSize(34, 34);
        spinner.setStyle("-fx-progress-color: #0b6b63;");
        status = new Label("იხსნება…");
        status.setStyle("-fx-text-fill: #5d6b69; -fx-font-size: 14px;");
        VBox box = new VBox(16, spinner, status);
        box.setAlignment(Pos.CENTER);
        box.setStyle("-fx-background-color: #f3f6f5;");
        stage.setTitle("GeoID Plus");
        stage.setScene(new Scene(box, 520, web ? 560 : 640));
        stage.show();
        stage.toFront();
        Thread t = new Thread(() -> boot(stage), "boot");
        t.setDaemon(true);
        t.start();
    }

    private void boot(Stage stage) {
        try {
            if (web) {
                waitForCard();
            }
            Properties props = new Properties();
            props.setProperty("language", "ka");
            props.setProperty("developmentMode", "0"); // keeps PSDA's TLS and certificate checks on
            props.setProperty("display_prompt_dialogs", "false");

            FrameworkFactory factory = ServiceLoader.load(FrameworkFactory.class).iterator().next();
            framework = factory.newFramework(config());
            framework.start();
            // OSGi gives its class loader only to the thread that starts it. PSDA's modules look up their XML
            // parser through it, so the interface thread, and every thread it creates, needs it too.
            ClassLoader modules = Thread.currentThread().getContextClassLoader();
            Platform.runLater(() -> Thread.currentThread().setContextClassLoader(modules));
            BundleContext ctx = framework.getBundleContext();
            ctx.registerService(Stage.class, stage, null);
            ctx.registerService(String[].class, getParameters().getRaw().toArray(new String[0]), null);
            ctx.registerService(Framework.class, framework, null);
            ctx.registerService(Properties.class, props, null);
            List<Bundle> bundles = new ArrayList<>();
            for (String m : MODULES) {
                bundles.add(ctx.installBundle(res.resolve("plugins/" + m + ".jar").toUri().toString()));
            }
            for (Bundle b : bundles) {
                b.start();
            }
            ctx.installBundle(res.resolve("ui.jar").toUri().toString()).start();
        } catch (Throwable e) {
            LoggerFactory.getLogger(Main.class).error("Start failed", e);
            Platform.runLater(() -> status.setText("აპი ვერ გაიხსნა: " + e.getMessage()));
        }
    }

    /** One process at a time talks to the card; a website request waits for a signature already under way. */
    private void waitForCard() throws Exception {
        FileChannel ch = open("card.lock");
        FileLock lock;
        boolean told = false;
        while ((lock = ch.tryLock()) == null) {
            if (!told) {
                told = true;
                Platform.runLater(() -> status.setText("ველოდები მიმდინარე ოპერაციის დასრულებას…"));
            }
            Thread.sleep(200);
        }
        BRIDGE.put("webCardLock", lock);
    }

    private static Map<String, String> config() throws IOException {
        Map<String, String> c = new HashMap<>();
        Path storage = web ? Files.createTempDirectory("geoid-web") : data.resolve("osgi");
        c.put("org.osgi.framework.storage", storage.toString());
        c.put("org.osgi.framework.storage.clean", "onFirstInit");
        try (InputStream in = Main.class.getResourceAsStream("/additional_packages");
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            c.put("org.osgi.framework.system.packages.extra", r.lines().collect(Collectors.joining(", ")));
        }
        c.put("org.osgi.framework.processor", System.getProperty("os.arch"));
        c.put("org.osgi.framework.os.name", System.getProperty("os.name"));
        return c;
    }

    @Override
    public void stop() {
        Thread t = new Thread(() -> {
            try {
                if (framework != null) {
                    framework.stop();
                    framework.waitForStop(2000);
                }
            } catch (Exception ignored) {
                // closing anyway
            }
            Runtime.getRuntime().halt(0);
        }, "shutdown");
        t.start();
    }
}

package app.geoidplus.ui;

import ge.id.card.card_tool.CardTool;
import ge.id.card.driver.api.Card;
import ge.id.card.driver.api.Card.CertificateType;
import ge.id.card.driver.api.Card.PinType;
import ge.id.card.driver.api.Cards;
import ge.id.card.driver.api.CertificateStatusResult;
import ge.id.card.driver.api.PinStatusResult;
import ge.id.card.driver.api.helper.CardEventListener;
import ge.id.card.plugin.ApplicationManager;
import ge.id.card.plugin.PluginInterface;
import ge.id.card.plugin.helper.StatusLevel;
import ge.id.card.signer.SignerWindow;
import ge.id.card.visual_signer.VisualSignerDialog;
import ge.id.signature.cmssigner.CertificateTool;
import ge.id.signature.cmssigner.SignatureProfile;
import ge.id.signature.cmssigner.Signer;
import ge.id.signature.cmssigner.VisualSignatureParameters;
import ge.id.signature.cmssigner.helper.CertificateUtils;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.cert.X509Certificate;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The main window: who is on the card, and signing a PDF. */
final class MainWindow {

    private static final Logger LOG = LoggerFactory.getLogger(MainWindow.class);
    private static final String SHA256_RSA = "1.2.840.113549.1.1.11";

    private final Stage stage;
    private final Signer signer;
    private final CertificateTool certs;
    private final Cards cards;
    private final Reader reader;
    private final StackPane center = new StackPane();
    private final VBox cardBox = Ui.column(6, "card");
    private final VBox handlerBox = Ui.column(8, "notice");
    /** Everything that talks to the card goes through this one thread. */
    private final ExecutorService cardThread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "card");
        t.setDaemon(true);
        return t;
    });
    private CardGate gate;

    private Card card;
    private boolean reading;
    private boolean webActive;
    private boolean signing;
    private boolean detailsShown;
    private File pdf;
    private File target;
    private Button signButton;
    private Node current;

    MainWindow(Stage stage, Signer signer, CertificateTool certs, Cards cards) {
        this.stage = stage;
        this.signer = signer;
        this.certs = certs;
        this.cards = cards;
        this.reader = new Reader(cards);
    }

    @SuppressWarnings("unchecked")
    void show(String[] args) {
        try {
            gate = new CardGate();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        HBox tools = Ui.row(14,
            Ui.button("PIN-ის მართვა", "link", this::openCardTool),
            Ui.button("ხელმოწერის შემოწმება", "link", () -> openPlugin("validation")),
            Ui.button("დამატებითი პარამეტრები", "link", this::openClassicSigner));
        VBox page = Ui.column(16, "page", cardBox, handlerBox, center, tools,
            Ui.text("არაოფიციალური აპი. ხელმოწერას PSDA-ს უცვლელი მოდულები ასრულებს.", "muted"));
        VBox.setVgrow(center, Priority.ALWAYS);
        Scene scene = new Scene(page, 600, 780);
        Dialogs.style(scene);
        acceptDrops(scene);
        stage.setScene(scene);
        stage.setMinWidth(520);
        stage.setMinHeight(680);
        stage.setOnCloseRequest(this::closing);

        home();
        renderCard();
        checkHandler();

        cards.addListener(new CardEventListener() {
            @Override
            public void cardInserted(Card c) {
                Platform.runLater(() -> attach(c));
            }

            @Override
            public void cardRemoved(Card c) {
                Platform.runLater(() -> detach(c));
            }
        });
        List<Card> present = List.copyOf(cards.getCardsList());
        if (!present.isEmpty()) {
            attach(present.get(0));
        }

        Timeline tick = new Timeline(new KeyFrame(Duration.seconds(1), e -> watchWebRequest()));
        tick.setCycleCount(Timeline.INDEFINITE);
        tick.play();

        ((Map<String, Object>) System.getProperties().get("geoid.bridge"))
            .put("onWake", (Runnable) () -> Platform.runLater(this::wake));
        if (args.length > 0) {
            choose(new File(args[0]));
        }
        LOG.info("Window ready, reader connected: {}", reader.connected());
        wake();
    }

    /** Called when the app is opened again while it is already running. */
    private void wake() {
        stage.setIconified(false);
        stage.show();
        stage.toFront();
        stage.requestFocus();
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("geoid.data"), "inbox"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".path")).collect(Collectors.toList())) {
                String path = Files.readString(f, StandardCharsets.UTF_8);
                Files.delete(f);
                choose(new File(path));
            }
        } catch (IOException e) {
            LOG.warn("Inbox could not be read", e);
        }
    }

    // ---- card ----------------------------------------------------------------------------------

    private void attach(Card c) {
        if (c.equals(card)) {
            return;
        }
        card = c;
        reading = true;
        renderCard();
        onCard(() -> {
            for (CertificateType t : CertificateType.values()) {
                c.loadCertificate(t);
            }
            c.loadDocumentNumber();
            c.getPINStatus(PinType.CARD_PIN);
            c.getPINStatus(PinType.SIGNATURE_PIN);
            LOG.info("Card read"); // no name or number: this file is plain text on disk
            Platform.runLater(() -> {
                reading = false;
                renderCard();
            });
            checkCertificates(c);
        }, e -> {
            reading = false;
            if (c.equals(card)) {
                card = null;
                renderCard();
                cardMessage("ბარათი ვერ წავიკითხე", "ამოიღე, თავიდან ჩადე და დაელოდე. თუ არ უშველა, გაწმინდე ჩიპი.", "danger");
            }
        });
    }

    private void refreshPins(Card c) {
        renderCard();
        onCard(() -> {
            c.getPINStatus(PinType.CARD_PIN);
            c.getPINStatus(PinType.SIGNATURE_PIN);
            Platform.runLater(this::renderCard);
        }, e -> detach(c));
    }

    private void detach(Card c) {
        if (c.equals(card)) {
            card = null;
            reading = false;
            renderCard();
            if (detailsShown) {
                back(); // never leave someone's data on screen after their card is gone
            }
        }
    }

    private void checkCertificates(Card c) {
        // Network only, so it must not hold up signing.
        Thread t = new Thread(() -> {
            certs.getCertificateStatus(c, CertificateType.CERT_ELECTRONIC_SIGNATURE, CertificateType.CERT_ELECTRONIC_SIGNATURE_CA);
            certs.getCertificateStatus(c, CertificateType.CERT_AUTHENTICATION, CertificateType.CERT_AUTHENTICATION_CA);
            Platform.runLater(this::renderCard);
        }, "certificates");
        t.setDaemon(true);
        t.start();
    }

    /** While a website request is open it owns the card, so this window stops polling the reader. */
    private void watchWebRequest() {
        boolean busy;
        try {
            busy = !gate.tryEnter();
            if (!busy) {
                gate.leave();
            }
        } catch (IOException e) {
            LOG.warn("Card lock", e);
            return;
        }
        if (busy != webActive) {
            webActive = busy;
            onBackground(busy ? reader::pause : reader::resume);
            Card c = card;
            if (!busy && c != null) {
                refreshPins(c);
            }
            renderCard();
        } else if (card == null) {
            renderCard();
        }
    }

    private void renderCard() {
        if (webActive) {
            cardMessage("ვებსაიტის მოთხოვნა ღიაა", "ბარათს ახლა ის ფანჯარა იყენებს. დასრულების შემდეგ აქ გააგრძელებ.", "muted");
        } else if (card == null) {
            if (reader.connected()) {
                cardMessage("ჩადე ბარათი", "ჩიპი წინ, ჩიპიანი მხარით ზემოთ.", "muted");
            } else {
                cardMessage("წამკითხველი არ ჩანს", "შეაერთე ბარათის წამკითხველი USB-ით.", "warn");
            }
        } else if (reading) {
            cardMessage("ვკითხულობ ბარათს…", "ბარათი არ ამოიღო.", "muted");
        } else {
            X509Certificate cert = card.getCertificate(CertificateType.CERT_ELECTRONIC_SIGNATURE);
            Button details = Ui.button("ბარათის დეტალები", "secondary", this::openDetails);
            details.setDisable(signing);
            cardBox.getChildren().setAll(
                Ui.row(10, Ui.text(cert == null ? "ბარათი მზადაა" : displayName(cert), "name"), Ui.gap(), details),
                Ui.text(numbers(cert), "muted"),
                pinLine("PIN1 (შესვლა)", PinType.CARD_PIN),
                pinLine("PIN3 (ხელმოწერა)", PinType.SIGNATURE_PIN),
                certLine("შესვლის სერტიფიკატი", CertificateType.CERT_AUTHENTICATION),
                certLine("ხელმოწერის სერტიფიკატი", CertificateType.CERT_ELECTRONIC_SIGNATURE));
        }
        if (signButton != null) {
            signButton.setDisable(!canSign());
        }
    }

    private void cardMessage(String title, String hint, String cls) {
        cardBox.getChildren().setAll(Ui.text(title, "name"), Ui.text(hint, cls));
    }

    private static String displayName(X509Certificate cert) {
        String ka = CertificateUtils.getFullNameFromSubjectAlternativeNames(cert);
        return ka == null || ka.isBlank() ? CertificateUtils.getFullName(cert) : ka;
    }

    private String numbers(X509Certificate cert) {
        String person = cert == null ? null : CertificateUtils.getUniqueIdentifier(cert);
        String document = card.getCardInfo() == null ? null : card.getCardInfo().getDocumentNumber();
        return Stream.of(person == null ? "" : "პირადი № " + person, document == null ? "" : "ბარათის № " + document)
            .filter(s -> !s.isEmpty()).collect(Collectors.joining("  ·  "));
    }

    // ---- details -------------------------------------------------------------------------------

    /** The photo and the rest are protected on the card itself, so the first look needs PIN1. */
    private void openDetails() {
        Card c = card;
        if (c == null || reading || webActive || signing) {
            return;
        }
        if (c.isPersonalAndCardInfoLoaded()) {
            detailsScreen(c);
            return;
        }
        signing = true;
        renderCard();
        Dialogs.expectPin(c, PinType.CARD_PIN);
        busyScreen("ვკითხულობ მონაცემებს…");
        onCard(() -> {
            c.loadPersonalAndCardInfo();
            LOG.info("Details read");
            Platform.runLater(() -> {
                signing = false;
                Dialogs.expectPin(null, null);
                renderCard();
                if (c.equals(card)) {
                    detailsScreen(c);
                } else {
                    back();
                }
            });
        }, e -> {
            signing = false;
            Dialogs.expectPin(null, null);
            back();
            fail(Problem.from(e));
            refreshPins(c);
        });
    }

    private void detailsScreen(Card c) {
        VBox box = Ui.column(14, "card", Details.of(c), Ui.gap(), Ui.row(10, Ui.button("უკან", "secondary", this::back)));
        screen(box);
        detailsShown = true;
    }

    private void back() {
        if (pdf == null) {
            home();
        } else {
            signScreen(null);
        }
    }

    private void busyScreen(String title) {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setMaxSize(40, 40);
        VBox busy = Ui.column(14, "card", spinner, Ui.text(title, "name"), Ui.text("ბარათი არ ამოიღო.", "muted"));
        busy.setAlignment(javafx.geometry.Pos.CENTER);
        screen(busy);
    }

    private Node pinLine(String label, PinType type) {
        PinStatusResult s = card.getPinStatusResultProperty(type).get();
        if (s == null) {
            return Ui.text(label + ": უცნობია", "muted");
        }
        if (s.getStatusLevel() == StatusLevel.CRITICAL) {
            return Ui.text(label + ": " + s.getLocalizedMessage(), "danger");
        }
        if (s.getRetryCounter() == 0) {
            return Ui.text(label + ": დაბლოკილია", "danger");
        }
        if (s.getRetryCounter() == 1) {
            return Ui.text(label + ": დარჩა ბოლო ცდა, ფრთხილად", "danger");
        }
        return Ui.text("✓ " + label + ": დარჩენილია " + s.getRetryCounter() + " ცდა", "good");
    }

    private Node certLine(String label, CertificateType type) {
        CertificateStatusResult s = card.getCertificateStatusResultProperty(type).get();
        if (s == null) {
            return Ui.text(label + ": მოწმდება…", "muted");
        }
        boolean ok = s.getStatusLevel() == StatusLevel.INFO;
        return Ui.text((ok ? "✓ " : "") + label + ": " + s.getLocalizedMessage(),
            ok ? "good" : s.getStatusLevel() == StatusLevel.WARN ? "warn" : "danger");
    }

    // ---- PDF -----------------------------------------------------------------------------------

    private void home() {
        pdf = null;
        signButton = null;
        VBox drop = Ui.column(10, "drop",
            Ui.text("ჩააგდე PDF აქ", "title"),
            Ui.text("ან დააჭირე და აირჩიე ფაილი", "muted"));
        drop.setOnMouseClicked(e -> pick());
        drop.setFocusTraversable(true);
        drop.setOnKeyPressed(e -> {
            switch (e.getCode()) {
                case ENTER:
                case SPACE:
                    pick();
                    break;
                default:
            }
        });
        screen(drop);
    }

    private void pick() {
        FileChooser fc = new FileChooser();
        fc.setTitle("აირჩიე PDF");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf", "*.PDF"));
        File f = fc.showOpenDialog(stage);
        if (f != null) {
            choose(f);
        }
    }

    private void acceptDrops(Scene scene) {
        scene.setOnDragOver(e -> {
            List<File> files = e.getDragboard().getFiles();
            if (!signing && files != null && files.size() == 1 && isPdf(files.get(0))) {
                e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        scene.setOnDragDropped(e -> {
            e.setDropCompleted(true);
            choose(e.getDragboard().getFiles().get(0));
        });
    }

    private static boolean isPdf(File f) {
        return f.getName().toLowerCase().endsWith(".pdf");
    }

    private void choose(File f) {
        if (signing) {
            return; // never swap the file under a signature in progress
        }
        if (!f.isFile() || !isPdf(f)) {
            home();
            fail(Problem.from("", "", "ეს ფაილი PDF არ არის."));
            return;
        }
        pdf = f;
        target = freeName(f.getParentFile(), f.getName());
        signScreen(null);
    }

    /** Never overwrites: document-signed.pdf, then document-signed 2.pdf and so on. */
    static File freeName(File dir, String name) {
        String base = name.substring(0, name.lastIndexOf('.'));
        File f = new File(dir, base + "-signed.pdf");
        for (int i = 2; f.exists(); i++) {
            f = new File(dir, base + "-signed " + i + ".pdf");
        }
        return f;
    }

    private void signScreen(Problem problem) {
        CheckBox stamp = new CheckBox("ხელმოწერა გვერდზეც გამოჩნდეს");
        signButton = Ui.button("ხელმოწერა", "primary", () -> startSigning(stamp.isSelected()));
        signButton.setDefaultButton(true);
        signButton.setDisable(!canSign());
        VBox box = Ui.column(12, "card",
            Ui.text(pdf.getName(), "name"),
            Ui.row(10, Ui.text("შეინახება: " + target.getName(), "muted"), Ui.button("შეცვლა", "link", this::pickTarget)),
            stamp,
            Ui.gap());
        if (problem != null) {
            box.getChildren().add(problemBox(problem));
        }
        box.getChildren().add(Ui.row(10, Ui.button("უკან", "secondary", this::home), 
            Ui.button("PDF-ის ნახვა", "secondary", () -> Ui.open(pdf.getPath())), Ui.gap(), signButton));
        screen(box);
    }

    private void pickTarget() {
        FileChooser fc = new FileChooser();
        fc.setTitle("სად შევინახო");
        fc.setInitialDirectory(target.getParentFile());
        fc.setInitialFileName(target.getName());
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File f = fc.showSaveDialog(stage);
        if (f == null) {
            return;
        }
        if (f.equals(pdf)) {
            signScreen(Problem.from("", "", "ორიგინალს ზემოდან ვერ გადავაწერ. სხვა სახელი აირჩიე."));
            return;
        }
        target = f;
        signScreen(null);
    }

    private boolean canSign() {
        if (card == null || reading || webActive || signing || pdf == null) {
            return false;
        }
        PinStatusResult pin = card.getPinStatusResultProperty(PinType.SIGNATURE_PIN).get();
        CertificateStatusResult cert = card.getCertificateStatusResultProperty(CertificateType.CERT_ELECTRONIC_SIGNATURE).get();
        return (pin == null || pin.getStatusLevel() != StatusLevel.CRITICAL)
            && (cert == null || cert.getStatusLevel() != StatusLevel.CRITICAL);
    }

    private void startSigning(boolean stamp) {
        Card c = card;
        File source = pdf;
        File out = target;
        VisualSignatureParameters visual = null;
        if (stamp) {
            try {
                visual = placeStamp(c, source);
            } catch (Exception e) {
                LOG.error("Stamp placement failed", e);
                signScreen(Problem.from(e));
                return;
            }
            if (visual == null) {
                return;
            }
        }
        VisualSignatureParameters v = visual;
        signing = true;
        Dialogs.expectPin(c, PinType.SIGNATURE_PIN);
        renderCard();
        busyScreen("ვაწერ ხელს…");
        onCard(() -> {
            sign(c, source, out, v);
            Platform.runLater(() -> {
                signing = false;
                Dialogs.expectPin(null, null);
                renderCard();
                done(out);
            });
        }, e -> {
            signing = false;
            Dialogs.expectPin(null, null);
            signScreen(Problem.from(e));
            refreshPins(c); // a wrong PIN has just used up a try
        });
    }

    private void sign(Card c, File source, File out, VisualSignatureParameters visual) throws Exception {
        File in = File.createTempFile("geoid-in", ".pdf");
        // Next to the target, so the finished file appears in one step and never half-written.
        File tmp = File.createTempFile(".geoid", ".pdf", out.getParentFile());
        try {
            Files.copy(source.toPath(), in.toPath(), StandardCopyOption.REPLACE_EXISTING);
            signer.signPDFDocument(in, tmp, SignatureProfile.PADES_LT, Calendar.getInstance(), SHA256_RSA, c, visual);
            Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.setPosixFilePermissions(out.toPath(), Files.getPosixFilePermissions(source.toPath()));
        } finally {
            Files.deleteIfExists(in.toPath());
            Files.deleteIfExists(tmp.toPath());
        }
    }

    private VisualSignatureParameters placeStamp(Card c, File source) throws IOException {
        VisualSignatureParameters p = new VisualSignatureParameters();
        VisualSignerDialog dialog = new VisualSignerDialog(null, source, c);
        dialog.getVisualSignWindowController().setVisualSignatureParameters(p);
        Stage s = new Stage();
        s.initOwner(stage);
        s.initModality(Modality.APPLICATION_MODAL);
        s.setTitle("სად გამოჩნდეს ხელმოწერა");
        double h = javafx.stage.Screen.getPrimary().getVisualBounds().getHeight() - 80;
        s.setScene(new Scene(dialog.getParent(), Math.min(900, h), h));
        s.showAndWait();
        return p.getImageBytes() == null ? null : p;
    }

    private void done(File out) {
        VBox box = Ui.column(12, "card",
            Ui.text("✓ ხელმოწერილია", "title"),
            Ui.text(out.getName(), "body"),
            Ui.gap(),
            Ui.row(10, Ui.button("სხვა PDF", "secondary", this::home), Ui.gap(),
                Ui.button("Finder-ში ჩვენება", "secondary", () -> Ui.open("-R", out.getPath())),
                Ui.button("გახსნა", "primary", () -> Ui.open(out.getPath()))));
        signButton = null;
        pdf = null;
        screen(box);
    }

    private void screen(Node node) {
        detailsShown = false;
        current = node;
        center.getChildren().setAll(node);
    }

    private static Node problemBox(Problem p) {
        return Ui.column(4, p.cancelled ? "notice" : "failure", Ui.text(p.title, "body"), Ui.text(p.advice, "muted"));
    }

    private void fail(Problem p) {
        VBox box = Ui.column(12, null, problemBox(p), current);
        VBox.setVgrow(box.getChildren().get(1), Priority.ALWAYS);
        center.getChildren().setAll(box);
    }

    // ---- PSDA's own windows --------------------------------------------------------------------

    private interface Content {
        Parent build(Stage s) throws Exception;
    }

    private void openCardTool() {
        Card c = card;
        Dialogs.expectPin(null, null); // it asks for several different codes
        withCard(c, s -> new CardTool(c, s, certs).getParent());
    }

    private void openClassicSigner() {
        Card c = card;
        Dialogs.expectPin(c, PinType.SIGNATURE_PIN);
        withCard(c, s -> new SignerWindow(c, s, certs).getParent());
    }

    private void withCard(Card c, Content content) {
        if (card == null || reading || webActive || signing) {
            fail(Problem.from("", "", "ჯერ ჩადე ბარათი და დაელოდე, სანამ წაიკითხება."));
            return;
        }
        try {
            if (!gate.tryEnter()) {
                return;
            }
        } catch (IOException e) {
            LOG.error("Card lock", e);
            return;
        }
        Stage s = window(content);
        if (s == null) {
            gate.leave();
            return;
        }
        s.setOnHidden(e -> {
            gate.leave();
            Dialogs.expectPin(null, null);
            refreshPins(c);
        });
        s.show();
    }

    private void openPlugin(String id) {
        PluginInterface p = ApplicationManager.getInstance().getPlugins().get(id);
        Stage s = window(st -> p.getPlugin(st));
        if (s != null) {
            s.setTitle(p.getName());
            s.show();
        }
    }

    private Stage window(Content content) {
        Stage s = new Stage();
        s.initOwner(stage);
        s.initModality(Modality.WINDOW_MODAL);
        try {
            s.setScene(new Scene(content.build(s)));
            return s;
        } catch (Exception e) {
            LOG.error("Window failed", e);
            fail(Problem.from(e));
            return null;
        }
    }

    // ---- website links -------------------------------------------------------------------------

    private void checkHandler() {
        Ui.show(handlerBox, false);
        onBackground(() -> {
            String host = System.getProperty("geoid.host");
            Process p = new ProcessBuilder(host, "--handler").start();
            String current = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            String bundle = Path.of(host).getParent().getParent().getParent().toString();
            boolean ours = current.equals(bundle);
            Platform.runLater(() -> {
                handlerBox.getChildren().setAll(Ui.row(10,
                    Ui.text("my.gov.ge ახლა ოფიციალურ აპს ხსნის.", "body"), Ui.gap(),
                    Ui.button("გახსენი ამ აპით", "secondary", this::becomeHandler)));
                Ui.show(handlerBox, !ours);
            });
        });
    }

    private void becomeHandler() {
        onBackground(() -> {
            new ProcessBuilder(System.getProperty("geoid.host"), "--become-handler").start().waitFor();
            Platform.runLater(this::checkHandler);
        });
    }

    // ---- plumbing ------------------------------------------------------------------------------

    private interface Job {
        void run() throws Exception;
    }

    private interface Failed {
        void handle(Throwable e);
    }

    private void onCard(Job job, Failed failed) {
        cardThread.execute(() -> {
            boolean entered = false;
            try {
                gate.enter();
                entered = true;
                job.run();
            } catch (Throwable e) {
                LOG.error("Card operation failed", e);
                Platform.runLater(() -> failed.handle(e));
            } finally {
                if (entered) {
                    gate.leave();
                }
            }
        });
    }

    private static void onBackground(Job job) {
        Thread t = new Thread(() -> {
            try {
                job.run();
            } catch (Exception e) {
                LOG.warn("Background task failed", e);
            }
        }, "background");
        t.setDaemon(true);
        t.start();
    }

    private void closing(WindowEvent e) {
        if (signing) {
            e.consume(); // closing mid-signature could leave the card half-way through
            stage.toFront();
        }
    }
}

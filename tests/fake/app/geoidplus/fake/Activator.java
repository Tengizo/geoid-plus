package app.geoidplus.fake;

import ge.id.card.driver.api.*;
import ge.id.card.driver.api.Card.*;
import ge.id.card.driver.api.helper.*;
import ge.id.card.plugin.helper.StatusLevel;
import ge.id.signature.cmssigner.*;
import ge.id.signature.cmssigner.Signer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.stage.*;
import org.osgi.framework.*;

/** Stands in for PSDA's card driver: a software key instead of a card, and scripted clicks instead of a person. */
public final class Activator implements BundleActivator {
    static final String DIR = System.getProperty("geoid.test.dir");
    static final String SCENARIO = System.getProperty("geoid.test");
    static final List<CardEventListener> LISTENERS = new CopyOnWriteArrayList<>();
    static final List<Card> CARDS = new CopyOnWriteArrayList<>();
    static int tries1 = 3;
    static volatile boolean loaded;
    static byte[] jpg(int w, int h) throws IOException { BufferedImage b = new BufferedImage(w, h, 1); java.awt.Graphics2D g = b.createGraphics(); g.setColor(new java.awt.Color(0xdde5e3)); g.fillRect(0, 0, w, h); g.setColor(new java.awt.Color(0x9db8b4)); g.fillOval(w / 4, h / 5, w / 2, h / 2); ByteArrayOutputStream o = new ByteArrayOutputStream(); javax.imageio.ImageIO.write(b, "jpg", o); return o.toByteArray(); }
    static int tries2 = SCENARIO.contains("lasttry") ? 1 : 3;

    public void start(BundleContext ctx) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(DIR + "/leaf.p12")) { ks.load(in, "test".toCharArray()); }
        PrivateKey key = (PrivateKey) ks.getKey("1", "test".toCharArray());
        X509Certificate leaf = (X509Certificate) ks.getCertificateChain("1")[0];
        X509Certificate ca = (X509Certificate) ks.getCertificateChain("1")[1];
        Map<Object, ObjectProperty<Object>> props = new ConcurrentHashMap<>();
        Card card = (Card) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Card.class}, (p, m, a) -> {
            switch (m.getName()) {
                case "equals": return p == a[0];
                case "hashCode": return System.identityHashCode(p);
                case "toString": return "FakeCard";
                case "getVersion": return 2;
                case "getReaderName": return "Fake reader";
                case "loadCertificate": Thread.sleep(150); return true;
                case "loadDocumentNumber": return true;
                case "getCertificate": return a[0].toString().endsWith("_CA") ? ca : leaf;
                case "getCardHolderName": return "TEST USER";
                case "isPersonalAndCardInfoLoaded": return loaded;
                case "getCardInfo": { CardInfo i = new CardInfo(); i.setDocumentNumber("00TEST000"); i.setIssuingAuthority("იუსტიციის სამინისტრო"); i.setDateOfIssuing(java.time.LocalDate.of(2020, 5, 4)); i.setValidUntil(java.time.LocalDate.of(2030, 5, 4)); return i; }
                case "getPersonalInfo": { PersonalInfo i = new PersonalInfo(); i.setFullName("სატესტო მომხმარებელი"); i.setFirstName("TEST"); i.setLastName("USER"); i.setPrivateNumber("00000000000"); i.setBirthDate(java.time.LocalDate.of(1990, 1, 2)); i.setBirthPlace("თბილისი, საქართველო"); i.setGender("FEMALE"); i.setCitizenship("GEO"); i.setImageBytes(jpg(240, 320)); i.setSignatureImageBytes(jpg(300, 100)); return i; }
                case "loadPersonalAndCardInfo": {
                    String pin;
                    try { pin = new FXCHVCallback("TEST USER", FXCHVCallback.CallBackType.VERIFY).getCHV(2); }
                    catch (RuntimeException e) { throw new CardDriverException("ოპერაცია უარყოფილია მომხმარებლის მიერ."); }
                    if (!"000000".equals(pin)) { tries1--; throw new CardDriverException("საიდენტიფიკაციო პინ კოდი (PIN1) არასწორია. დარჩენილია " + tries1 + " მცდელობა."); }
                    Thread.sleep(500); return loaded = true;
                }
                case "getPinStatusResultProperty":
                case "getCertificateStatusResultProperty": return props.computeIfAbsent(a[0], k -> new SimpleObjectProperty<>());
                case "getPINStatus": {
                    boolean one = a[0] == PinType.CARD_PIN;
                    PinStatusResult r = new PinStatusResult(one ? PinStatusType.CARD_PIN_PERSONALIZED : PinStatusType.SIGNATURE_PIN_IS_SET, one ? tries1 : tries2);
                    r.setStatusLevel(StatusLevel.INFO); r.setLocalizedMessage("აქტიურია, დარჩენილია " + r.getRetryCounter() + " მცდელობა");
                    props.computeIfAbsent(a[0], k -> new SimpleObjectProperty<>()).set(r);
                    return r;
                }
                case "signBytes": {
                    String pin;
                    try { pin = new FXCHVCallback("TEST USER", FXCHVCallback.CallBackType.VERIFY).getCHV(PinType.getByKeyType((KeyType) a[1]).getType()); }
                    catch (RuntimeException e) { throw new CardDriverException("ოპერაცია უარყოფილია მომხმარებლის მიერ."); }
                    if (!"000000".equals(pin)) { tries2--; throw new CardDriverException("ელექტრონული ხელმოწერის პინ კოდი (PIN3) არასწორია. დარჩენილია " + tries2 + " მცდელობა."); }
                    Signature s = Signature.getInstance("SHA256withRSA"); s.initSign(key); s.update((byte[]) a[0]); return s.sign();
                }
                default: throw new UnsupportedOperationException(m.getName());
            }
        });
        Cards cards = new FakeCards();
        if (!SCENARIO.contains("nocard")) CARDS.add(card);
        ctx.registerService(Cards.class, cards, null);
        Hashtable<String, Object> first = new Hashtable<>(); first.put(Constants.SERVICE_RANKING, 100);
        Object lazy = Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Signer.class}, (p, m, a) -> {
            if (a != null) for (int i = 0; i < a.length; i++) if (a[i] instanceof SignatureProfile) a[i] = SignatureProfile.PADES_BES;
            try { return m.invoke(SignerFactory.getSigner(), a); } catch (InvocationTargetException e) { throw e.getCause(); }
        });
        ctx.registerService(Signer.class, (Signer) lazy, first);
        Thread t = new Thread(() -> { try { script(card); } catch (Throwable e) { log("FAIL " + e); e.printStackTrace(); } finally { log("END"); Runtime.getRuntime().halt(0); } });
        t.setDaemon(true); t.start();
    }
    public void stop(BundleContext c) { }

    public static final class FakeCards implements Cards {
        public List getCardsList() { return CARDS; }
        public void addListener(CardEventListener l) { LISTENERS.add(l); }
        public void removeListener(CardEventListener l) { LISTENERS.remove(l); }
        public Object getManager() { return new Manager(); }
    }
    public static final class Manager {
        public List<String> getTerminals() { return SCENARIO.contains("noreader") ? List.of() : List.of("Fake reader"); }
        public void startPolling() { log("polling resumed"); }
        public void stopPolling() { log("polling paused"); }
    }

    static void script(Card card) throws Exception {
        if (SCENARIO.startsWith("nocard")) {
            Thread.sleep(3500); shot("nocard");
            if (SCENARIO.contains("noreader")) return;
            CARDS.add(card); LISTENERS.forEach(l -> l.cardInserted(card)); Thread.sleep(1500); shot("inserted");
            CARDS.clear(); LISTENERS.forEach(l -> l.cardRemoved(card)); Thread.sleep(500); shot("removed"); return;
        }
        if (SCENARIO.startsWith("idle")) { Thread.sleep(Long.getLong("geoid.test.ms", 15000)); shot("idle"); return; }
        if (SCENARIO.startsWith("web")) {
            waitText("გაუქმება"); Thread.sleep(1500); shot("web-ready"); if (SCENARIO.contains("nocard")) return;
            click("web-go"); pin("000000", "web-pin"); Thread.sleep(2500); shot("web-done"); return;
        }
        if (SCENARIO.startsWith("details")) {
            waitText("ბარათის დეტალები"); Thread.sleep(2500); shot("before"); click("ბარათის დეტალები");
            pin(SCENARIO.contains("wrong") ? "111111" : SCENARIO.contains("cancel") ? null : "000000", "pin"); Thread.sleep(2500); shot("after");
            if (SCENARIO.contains("wrong") || SCENARIO.contains("cancel")) return;
            click("უკან"); Thread.sleep(300); click("ბარათის დეტალები"); Thread.sleep(500); shot("again");
            CARDS.clear(); LISTENERS.forEach(l -> l.cardRemoved(card)); Thread.sleep(500); shot("removed"); return;
        }
        if (SCENARIO.startsWith("windows")) {
            waitText("PIN-ის მართვა"); Thread.sleep(2500);
            for (String s : new String[]{"PIN-ის მართვა", "ხელმოწერის შემოწმება", "დამატებითი პარამეტრები"}) {
                click(s); Thread.sleep(1500); shot("w" + s.length());
                FutureTask<Integer> f = new FutureTask<>(() -> { int n = 0; for (Window w : new ArrayList<>(Window.getWindows())) if (w instanceof Stage && ((Stage) w).getOwner() != null) { ((Stage) w).close(); n++; } return n; });
                Platform.runLater(f); log(s + " closed " + f.get()); Thread.sleep(400);
            }
            return;
        }
        waitText("უკან"); Thread.sleep(2500); shot("pdf-chosen");
        if (SCENARIO.contains("stamp")) {
            Platform.runLater(() -> { for (Window w : Window.getWindows()) for (Node n : w.getScene().getRoot().lookupAll(".check-box")) ((CheckBox) n).setSelected(true); });
            Thread.sleep(300); click("ხელმოწერა"); Thread.sleep(3000); shot("stamp-window"); return;
        }
        click("ხელმოწერა");
        pin(SCENARIO.contains("cancel") ? null : SCENARIO.contains("wrong") ? "111111" : "000000", "pin");
        Thread.sleep(5000); shot("result");
    }
    static void pin(String value, String name) throws Exception {
        for (int i = 0; i < 60; i++) {
            Thread.sleep(200);
            FutureTask<PasswordField> f = new FutureTask<>(() -> { for (Window w : Window.getWindows()) { Node n = w.getScene().getRoot().lookup(".password-field"); if (n != null) return (PasswordField) n; } return null; });
            Platform.runLater(f); PasswordField pf = f.get(); if (pf == null) continue;
            Thread.sleep(400); shot(name);
            Platform.runLater(() -> { DialogPane d = (DialogPane) pf.getScene().getRoot(); if (value != null) pf.setText(value); ((Button) d.lookupButton(value == null ? ButtonType.NO : ButtonType.YES)).fire(); });
            return;
        }
        log("FAIL no PIN prompt");
    }
    static List<Button> buttons() throws Exception {
        FutureTask<List<Button>> f = new FutureTask<>(() -> { List<Button> l = new ArrayList<>(); for (Window w : Window.getWindows()) for (Node n : w.getScene().getRoot().lookupAll(".button")) if (n instanceof Button) l.add((Button) n); return l; });
        Platform.runLater(f); return f.get();
    }
    static void waitText(String s) throws Exception { for (int i = 0; i < 100; i++) { for (Button b : buttons()) if (s.equals(b.getText())) return; Thread.sleep(200); } shot("timeout"); throw new Exception("no button " + s); }
    static void click(String s) throws Exception {
        for (Button b : buttons()) if (s.equals(b.getText()) || s.equals("web-go") && b.isDefaultButton()) { log("click " + b.getText() + " disabled=" + b.isDisabled()); Platform.runLater(b::fire); return; }
        throw new Exception("no button " + s);
    }
    static void shot(String name) throws Exception {
        FutureTask<Void> f = new FutureTask<>(() -> { int i = 0; for (Window w : new ArrayList<>(Window.getWindows())) { if (!w.isShowing()) continue;
            WritableImage im = w.getScene().snapshot(null); int W = (int) im.getWidth(), H = (int) im.getHeight(); BufferedImage b = new BufferedImage(W, H, 2); PixelReader r = im.getPixelReader();
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) b.setRGB(x, y, r.getArgb(x, y));
            javax.imageio.ImageIO.write(b, "png", new File(DIR, SCENARIO + "-" + name + "-" + i++ + ".png")); } return null; });
        Platform.runLater(f); f.get(); log("shot " + name);
    }
    static synchronized void log(String s) { try { Files.writeString(Path.of(DIR, SCENARIO + ".log"), s + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (IOException e) { } }
}

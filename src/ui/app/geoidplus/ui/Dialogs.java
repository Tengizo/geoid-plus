package app.geoidplus.ui;

import ge.id.card.driver.api.Card;
import ge.id.card.driver.api.PinStatusResult;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/** Restyles the windows PSDA's modules open, and adds the remaining tries to their PIN prompt. */
final class Dialogs {

    static final String CSS = Dialogs.class.getResource("/app.css").toExternalForm();

    private static Card card;
    private static Card.PinType pinType;

    private Dialogs() {
    }

    static void install() {
        Window.getWindows().addListener((ListChangeListener<Window>) c -> {
            while (c.next()) {
                c.getAddedSubList().forEach(w -> Platform.runLater(() -> restyle(w)));
            }
        });
    }

    /** Which PIN the next prompt is going to ask for. */
    static void expectPin(Card c, Card.PinType type) {
        card = c;
        pinType = type;
    }

    static void style(Scene scene) {
        if (!scene.getStylesheets().contains(CSS)) {
            scene.getStylesheets().add(CSS);
        }
    }

    private static void restyle(Window w) {
        Scene scene = w.getScene();
        if (scene == null || scene.getRoot() == null) {
            return;
        }
        style(scene);
        if (!(scene.getRoot() instanceof DialogPane)) {
            return;
        }
        DialogPane pane = (DialogPane) scene.getRoot();
        if (!pane.getStylesheets().contains(CSS)) {
            pane.getStylesheets().add(CSS);
        }
        for (ButtonType t : pane.getButtonTypes()) {
            Button b = (Button) pane.lookupButton(t);
            ButtonBar.setButtonUniformSize(b, false);
            b.setMinWidth(130); // PSDA sizes these before the style applies, which cuts the Georgian text
            if (t.equals(ButtonType.CLOSE)) {
                b.setText("დახურვა");
            }
        }
        pane.lookupAll(".content").stream().filter(n -> n instanceof Label)
            .forEach(n -> ((Label) n).setMinHeight(Region.USE_PREF_SIZE));
        if ("Error".equals(pane.getHeaderText()) || "Message".equals(pane.getHeaderText())) {
            pane.setHeaderText(null);
        }
        Node content = pane.getContent();
        if (content instanceof Pane && findPassword((Parent) content) && content.lookup(".tries") == null) {
            for (Node n : ((Pane) content).getChildren()) {
                if (n instanceof Label) {
                    ((Label) n).setMinHeight(Region.USE_PREF_SIZE);
                }
            }
            Label tries = asksForExpectedPin((Pane) content) ? tries() : null;
            if (tries != null) {
                ((Pane) content).getChildren().add(tries);
            }
        } else if (pane.getExpandableContent() != null && pane.getContentText() != null) {
            Problem p = Problem.from("", pane.getContentText(), pane.getContentText());
            pane.setContentText(p.title.equals("ვერ მოხერხდა") ? pane.getContentText() : p.title + "\n" + p.advice);
        }
        w.sizeToScene();
    }

    private static boolean findPassword(Parent p) {
        return p.getChildrenUnmodifiable().stream().anyMatch(n -> n instanceof PasswordField);
    }

    /** PSDA numbers them PIN1 = identification, PIN2 = transport, PIN3 = signature. */
    private static boolean asksForExpectedPin(Pane prompt) {
        String number = pinType == Card.PinType.CARD_PIN ? "(PIN1)" : pinType == Card.PinType.SIGNATURE_PIN ? "(PIN3)" : null;
        return number != null && prompt.getChildren().stream()
            .anyMatch(n -> n instanceof Label && ((Label) n).getText().contains(number));
    }

    private static Label tries() {
        if (card == null || pinType == null) {
            return null;
        }
        PinStatusResult s = card.getPinStatusResultProperty(pinType).get();
        if (s == null || s.getRetryCounter() < 0) {
            return null;
        }
        int n = s.getRetryCounter();
        Label l = new Label(n == 1 ? "დარჩა ბოლო ცდა. შეცდომის შემთხვევაში PIN დაიბლოკება." : "დარჩენილია " + n + " ცდა");
        l.setWrapText(true);
        l.getStyleClass().addAll("tries", n == 1 ? "danger" : "muted");
        return l;
    }
}

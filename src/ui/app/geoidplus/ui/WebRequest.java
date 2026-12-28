package app.geoidplus.ui;

import ge.id.card.driver.api.Card;
import ge.id.card.driver.api.Cards;
import ge.id.card.sign.web_signer.WebSignerWindow;
import ge.id.card.sign.web_signer.WebSignerWindowController;
import ge.id.signature.cmssigner.CertificateTool;
import ge.id.signature.cmssigner.Signer;
import java.net.URI;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * A sign-in or signing request from a website such as my.gov.ge.
 *
 * PSDA's WebSignerWindow does all the work (download, host check, signature, reply). Its form is never shown:
 * this window displays the same values and presses the same buttons.
 */
final class WebRequest extends WebSignerWindow {

    private final Stage stage;

    WebRequest(Stage stage, Signer signer, CertificateTool certs, Cards cards) {
        super(signer, certs, cards);
        this.stage = stage;
    }

    void open(String url) {
        getPlugin(stage, url);
        if (jsonMessage == null || keyType == null) {
            return; // PSDA's module is already showing the reason and will close the app
        }
        WebSignerWindowController c = controller;
        boolean login = keyType == Card.KeyType.AUTH;

        Label insert = Ui.text("ჩადე ბარათი წამკითხველში", "warn");
        bindShown(insert, c.getLblInsertCard());
        @SuppressWarnings("unchecked")
        ComboBox<Card> who = c.getCbxCertificate();
        who.setMaxWidth(Double.MAX_VALUE);
        who.setMinHeight(38);
        who.managedProperty().bind(who.visibleProperty());
        who.visibleProperty().bind(Bindings.isNotEmpty(who.getItems()));
        who.valueProperty().addListener((a, b, card) ->
            Dialogs.expectPin(card, Card.PinType.getByKeyType(keyType)));
        Dialogs.expectPin(who.getValue(), Card.PinType.getByKeyType(keyType));

        VBox request = Ui.column(6, "card", Ui.text("მოთხოვნა ამ საიტიდან", "muted"),
            Ui.text(URI.create(url).getHost(), "site"));
        if (jsonMessage.getDescription() != null) {
            request.getChildren().add(Ui.text(jsonMessage.getDescription(), "body"));
        }
        if (!login && jsonMessage.getDataUrl() != null) {
            Button view = Ui.button("დოკუმენტის ნახვა", "secondary", c.getBtnPreview()::fire);
            view.disableProperty().bind(c.getBtnPreview().disableProperty());
            request.getChildren().add(view);
        } else if (!login) {
            request.getChildren().add(Ui.text("საიტმა დოკუმენტი არ მოგვაწოდა. ხელი მოაწერე მხოლოდ მაშინ, თუ იცი, რას აწერ.", "warn"));
        }

        VBox person = Ui.column(8, "card", Ui.text(login ? "ვინ შედის" : "ვინ აწერს ხელს", "muted"), insert, who,
            status(login ? "PIN1: " : "PIN3: ", c.getLblPinStatusValue()), fix(c.getBtnActivateOrUnblock()),
            status("სერტიფიკატი: ", c.getLblCertificateStatusValue()), fix(c.getBtnUpdateCertificate()));
        if (!login && "document".equalsIgnoreCase(jsonMessage.getDataType())) {
            // PSDA's module sets its own long text a moment later, on this same thread
            Platform.runLater(() -> c.getChkbxVisualSignature().setText("ხელმოწერა გვერდზეც გამოჩნდეს"));
            person.getChildren().add(c.getChkbxVisualSignature());
        }

        ProgressIndicator busy = new ProgressIndicator();
        busy.setMaxSize(24, 24);
        busy.visibleProperty().bind(c.getSigningProgInd().visibleProperty());
        Button go = Ui.button(login ? "შესვლა" : "ხელმოწერა", "primary", () -> {
            Dialogs.expectPin(who.getValue(), Card.PinType.getByKeyType(keyType));
            c.getBtnSign().fire();
        });
        go.setDefaultButton(true);
        go.disableProperty().bind(c.getBtnSign().disableProperty().or(Bindings.isNull(who.valueProperty())));

        VBox page = Ui.column(16, "page",
            Ui.text(login ? "შესვლა ID ბარათით" : "დოკუმენტის ხელმოწერა", "title"), request, person, Ui.gap(),
            Ui.row(10, Ui.button("გაუქმება", "secondary", c.getBtnCancel()::fire), Ui.gap(), busy, go));
        page.setPrefWidth(520);
        page.setMinHeight(480);
        Scene scene = new Scene(page);
        Dialogs.style(scene);
        c.getSigningProgInd().setVisible(false);
        stage.setScene(scene);
        stage.setTitle(login ? "შესვლა ID ბარათით" : "დოკუმენტის ხელმოწერა");
        stage.sizeToScene();
        stage.show();
        stage.toFront();
        stage.requestFocus();
    }

    @Override
    protected void sign() {
        super.sign();
        Card card = controller.getCbxCertificate().getValue() instanceof Card
            ? (Card) controller.getCbxCertificate().getValue() : null;
        if (card == null || signingTask == null) {
            return;
        }
        signingTask.setOnFailed(e -> {
            Thread t = new Thread(() -> {
                try {
                    card.getPINStatus(Card.PinType.getByKeyType(keyType)); // a wrong PIN has just used up a try
                } catch (Exception ex) {
                    org.slf4j.LoggerFactory.getLogger(WebRequest.class).warn("PIN status", ex);
                }
            }, "pin-status");
            t.setDaemon(true);
            t.start();
        });
    }

    private static Label status(String prefix, Label source) {
        Label l = Ui.text("", "body");
        l.textProperty().bind(Bindings.concat(prefix, source.textProperty()));
        l.textFillProperty().bind(source.textFillProperty());
        l.getStyleClass().clear();
        l.visibleProperty().bind(source.textProperty().isNotEmpty());
        l.managedProperty().bind(l.visibleProperty());
        return l;
    }

    private static Button fix(Button source) {
        Button b = Ui.button("", "secondary", () -> {
            Dialogs.expectPin(null, null); // this asks for a PUK or a new PIN, so the PIN's tries would mislead
            source.fire();
        });
        b.textProperty().bind(source.textProperty());
        bindShown(b, source);
        return b;
    }

    private static void bindShown(javafx.scene.Node mine, javafx.scene.Node theirs) {
        mine.visibleProperty().bind(theirs.visibleProperty());
        mine.managedProperty().bind(mine.visibleProperty());
    }
}

package app.geoidplus.ui;

import ge.id.card.driver.api.Cards;
import ge.id.card.plugin.ApplicationManager;
import ge.id.signature.cmssigner.CertificateTool;
import ge.id.signature.cmssigner.Signer;
import java.util.Map;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

public final class Activator implements BundleActivator {

    @Override
    public void start(BundleContext ctx) {
        Signer signer = ctx.getService(ctx.getServiceReference(Signer.class));
        CertificateTool certs = ctx.getService(ctx.getServiceReference(CertificateTool.class));
        Cards cards = ctx.getService(ctx.getServiceReference(Cards.class));
        Stage stage = ApplicationManager.getInstance().getPrimaryStage();
        String[] args = ApplicationManager.getInstance().getCmdArgs();
        Map<?, ?> bridge = (Map<?, ?>) System.getProperties().get("geoid.bridge");
        boolean web = Boolean.TRUE.equals(bridge.get("web"));
        Platform.runLater(() -> {
            Dialogs.install();
            if (web) {
                new WebRequest(stage, signer, certs, cards).open(args[0].replaceFirst("^geoeid-unitool", "https"));
            } else {
                new MainWindow(stage, signer, certs, cards).show(args);
            }
        });
    }

    @Override
    public void stop(BundleContext ctx) {
        // the process ends with the framework
    }
}

package app.geoidplus.ui;

import java.io.IOException;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Small building blocks shared by the windows. */
final class Ui {

    private Ui() {
    }

    static Label text(String s, String... classes) {
        Label l = new Label(s);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        l.getStyleClass().addAll(classes);
        return l;
    }

    static Button button(String s, String cls, Runnable action) {
        Button b = new Button(s);
        b.getStyleClass().add(cls);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setOnAction(e -> action.run());
        return b;
    }

    static Region gap() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    static HBox row(double spacing, Node... nodes) {
        HBox h = new HBox(spacing, nodes);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    static VBox column(double spacing, String cls, Node... nodes) {
        VBox v = new VBox(spacing, nodes);
        if (cls != null) {
            v.getStyleClass().add(cls);
        }
        return v;
    }

    static void show(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    static void open(String... args) {
        String[] cmd = new String[args.length + 1];
        cmd[0] = "/usr/bin/open";
        System.arraycopy(args, 0, cmd, 1, args.length);
        try {
            new ProcessBuilder(cmd).start();
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger(Ui.class).warn("open failed", e);
        }
    }
}

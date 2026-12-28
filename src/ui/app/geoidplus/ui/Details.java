package app.geoidplus.ui;

import ge.id.card.driver.api.Card;
import ge.id.card.driver.api.CardInfo;
import ge.id.card.driver.api.PersonalInfo;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** What the card says about its holder. Held in memory only and gone when the card is removed. */
final class Details {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private Details() {
    }

    static Node of(Card card) {
        PersonalInfo p = card.getPersonalInfo();
        CardInfo c = card.getCardInfo();
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(5);
        ColumnConstraints label = new ColumnConstraints();
        label.setMinWidth(125);
        ColumnConstraints value = new ColumnConstraints();
        value.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(label, value);

        row(grid, "სრული სახელი", p.getFullName());
        row(grid, "სახელი", p.getFirstName());
        row(grid, "გვარი", p.getLastName());
        row(grid, "პირადი ნომერი", p.getPrivateNumber());
        row(grid, "დაბადების თარიღი", date(p.getBirthDate()));
        row(grid, "დაბადების ადგილი", p.getBirthPlace());
        row(grid, "სქესი", gender(p.getGender()));
        row(grid, "მოქალაქეობა", "GEO".equals(p.getCitizenship()) ? "საქართველო" : p.getCitizenship());
        row(grid, "ბარათის ნომერი", c.getDocumentNumber());
        row(grid, "გაცემულია", date(c.getDateOfIssuing()));
        row(grid, "მოქმედებს", expiry(c.getValidUntil()));
        row(grid, "გამცემი", c.getIssuingAuthority());

        VBox pictures = Ui.column(10, null);
        picture(pictures, p.getImageBytes(), 130, 175);
        picture(pictures, p.getSignatureImageBytes(), 130, 60);
        HBox box = new HBox(18, pictures, grid);
        HBox.setHgrow(grid, Priority.ALWAYS);
        return box;
    }

    private static void row(GridPane grid, String name, String value) {
        if (value != null && !value.isBlank()) {
            grid.addRow(grid.getRowCount(), Ui.text(name, "muted"), Ui.text(value.trim(), "body"));
        }
    }

    private static void picture(VBox box, byte[] bytes, double width, double height) {
        if (bytes == null || bytes.length == 0) {
            return;
        }
        Image image = new Image(new ByteArrayInputStream(bytes));
        if (image.isError()) {
            return;
        }
        ImageView view = new ImageView(image);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        view.setFitWidth(width);
        view.setFitHeight(height);
        box.getChildren().add(view);
    }

    private static String date(LocalDate d) {
        return d == null ? null : d.format(DATE);
    }

    private static String expiry(LocalDate d) {
        return d == null ? null : date(d) + (d.isBefore(LocalDate.now()) ? " (ვადაგასულია)" : "-მდე");
    }

    private static String gender(String g) {
        return "FEMALE".equals(g) ? "ქალი" : "MALE".equals(g) ? "კაცი" : null;
    }
}

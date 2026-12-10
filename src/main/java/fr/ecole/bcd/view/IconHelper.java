package fr.ecole.bcd.view;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Labeled;
import javafx.scene.control.MenuItem;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

import java.util.Map;

/**
 * Fabrique d'icônes vectorielles SVG multi-plateformes (macOS & Windows) et d'emblème BCD Albert Camus.
 *
 * <p>Remplace les emojis système (rendus différemment par macOS et Windows) par des tracés
 * vectoriels JavaFX {@link SVGPath} nets sur n'importe quelle résolution et quel que soit le thème.</p>
 */
public final class IconHelper {

    public enum Icon {
        MONITOR("M2 3h20v14H2z M8 21h8 M12 17v4"),
        BOOKS("M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H19a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H6.5a1 1 0 0 1 0-5H20 M8 7h8 M8 11h6"),
        BOOK_OPEN("M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"),
        BACKPACK("M4 10a4 4 0 0 1 4-4h8a4 4 0 0 1 4 4v10a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z M9 6V4a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2 M8 14h8 M8 18h8"),
        SETTINGS("M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.77 1.02 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"),
        USERS("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2 M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z M22 21v-2a4 4 0 0 0-3-3.87 M16 3.13a4 4 0 0 1 0 7.75"),
        TAG("M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z M7 7h.01"),
        CLIPBOARD_CHECK("M9 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2 M9 3h6v4H9z M9 14l2 2 4-4"),
        SAVE("M19 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11l5 5v11a2 2 0 0 1-2 2z M17 21v-8H7v8 M7 3v5h8"),
        SMARTPHONE("M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z M12 18h.01"),
        SUN("M12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10z M12 1v2 M12 21v2 M4.22 4.22l1.42 1.42 M18.36 18.36l1.42 1.42 M1 12h2 M21 12h2 M4.22 19.78l1.42-1.42 M18.36 5.64l1.42-1.42"),
        MOON("M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"),
        SHIELD("M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"),
        LOCK("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z M7 11V7a5 5 0 0 1 10 0v4"),
        ID_CARD("M3 5h18a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z M7 11a2 2 0 1 0 4 0 2 2 0 1 0-4 0 M6 16c.5-1.5 2-2 3-2s2.5.5 3 2 M15 10h4 M15 14h4"),
        SEARCH("M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z M21 21l-4.35-4.35"),
        PLUS_CIRCLE("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M12 8v8 M8 12h8"),
        UPLOAD("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M17 8l-5-5-5 5 M12 3v12"),
        DOWNLOAD("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5 M12 15V3"),
        GRID("M3 3h7v7H3z M14 3h7v7h-7z M14 14h7v7h-7z M3 14h7v7H3z"),
        LIST("M8 6h13 M8 12h13 M8 18h13 M3 6h.01 M3 12h.01 M3 18h.01"),
        ALERT_TRIANGLE("M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z M12 9v4 M12 17h.01"),
        REFRESH("M23 4v6h-6 M1 20v-6h6 M3.51 9a9 9 0 0 1 14.85-3.36L23 10 M1 14l4.64 4.36A9 9 0 0 0 20.49 15"),
        EDIT("M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7 M18.5 2.5a2.12 2.12 0 0 1 3 3L12 15l-4 1 1-4z"),
        TRASH("M3 6h18 M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6 M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2 M10 11v6 M14 11v6"),
        MAP_PIN("M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z M12 13a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"),
        MAP("M1 6v16l7-4 8 4 7-4V2l-7 4-8-4-7 4z M8 2v16 M16 6v16"),
        PALETTE("M12 2a10 10 0 0 0 0 20 2 2 0 0 0 2-2v-1a2 2 0 0 1 2-2h2a4 4 0 0 0 4-4c0-5-4.5-11-10-11z M7.5 10.5h.01 M10.5 7.5h.01 M15.5 7.5h.01"),
        SPARKLES("M12 3l1.9 5.8L20 10.5l-6.1 1.7L12 18l-1.9-5.8L4 10.5l6.1-1.7z M5 3v4 M3 5h4 M19 17v4 M17 19h4"),
        MICROSCOPE("M6 18h8 M3 22h18 M14 22a7 7 0 1 0 0-14h-1 M9 14h2 M9 12a2 2 0 0 1-2-2V6h6v4a2 2 0 0 1-2 2z M12 6V3a1 1 0 0 0-1-1H9a1 1 0 0 0-1 1v3"),
        NEWSPAPER("M4 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2z M18 8h2a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-2 M8 9h6 M8 13h6 M8 17h4"),
        ZAP("M13 2L3 14h9l-1 8 10-12h-9z"),
        FEATHER("M20.24 12.24a6 6 0 0 0-8.49-8.49L5 10.5V19h8.5z M16 8L2 22 M17.5 15H9"),
        CHECK_SQUARE("M9 11l3 3L22 4 M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"),
        PACKAGE("M16.5 9.4l-9-5.19 M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z M3.27 6.96L12 12.01l8.73-5.05 M12 22.08V12"),
        EYE("M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"),
        GRADUATION_CAP("M22 10v6 M2 10l10-5 10 5-10 5z M6 12v5c3 3 9 3 12 0v-5"),
        ARROW_LEFT("M19 12H5 M12 19l-7-7 7-7"),
        WRENCH("M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z"),
        IMAGE("M3 5h18a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z M8.5 10.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3z M21 15l-5-5L5 19"),
        COMPASS("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M16.24 7.76l-2.12 6.36-6.36 2.12 2.12-6.36z"),
        STAR("M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01z"),
        PRINTER("M6 9V2h12v7 M6 18H4a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-2 M6 14h12v8H6z"),
        FOLDER("M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"),
        FILE_TEXT("M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6 M16 13H8 M16 17H8 M10 9H8"),
        BAR_CHART("M12 20V10 M18 20V4 M6 20v-4"),
        CLOCK("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M12 6v6l4 2"),
        CALENDAR("M3 4h18v18H3z M16 2v4 M8 2v4 M3 10h18"),
        USER("M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2 M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"),
        SCHOOL("M3 21h18 M5 21V9l7-4 7 4v12 M9 21v-5h6v5 M12 5V2"),
        CHECK_CIRCLE("M22 11.08V12a10 10 0 1 1-5.93-9.14 M22 4L12 14.01l-3-3"),
        X_CIRCLE("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M15 9l-6 6 M9 9l6 6"),
        INBOX("M22 12h-6l-2 3h-4l-2-3H2 M5.45 5.11L2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z"),
        LINK("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71 M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"),
        WAND("M15 4V2 M15 16v-2 M8 9h2 M20 9h2 M17.8 11.8L19 13 M17.8 6.2L19 5 M3 21l9-9 M12.2 6.2L11 5"),
        ROTATE_CCW("M1 4v6h6 M3.51 15a9 9 0 1 0 2.13-9.36L1 10"),
        MORE_HORIZONTAL("M12 13a1 1 0 1 0 0-2 1 1 0 0 0 0 2z M19 13a1 1 0 1 0 0-2 1 1 0 0 0 0 2z M5 13a1 1 0 1 0 0-2 1 1 0 0 0 0 2z"),
        INFO("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M12 16v-4 M12 8h.01"),
        HISTORY("M3 3v5h5 M3.05 13A9 9 0 1 0 6 5.3L3 8 M12 7v5l4 2"),
        SLIDERS("M4 21v-7 M4 10V3 M12 21v-9 M12 8V3 M20 21v-5 M20 12V3 M1 14h6 M9 8h6 M17 16h6"),
        RULER("M21.3 8.7l-5.6-5.6a1 1 0 0 0-1.4 0L2.7 14.7a1 1 0 0 0 0 1.4l5.6 5.6a1 1 0 0 0 1.4 0L21.3 10.1a1 1 0 0 0 0-1.4z M7.5 10.5l2 2 M10.5 7.5l2 2 M13.5 4.5l2 2"),
        LAYERS("M12 2L2 7l10 5 10-5-10-5z M2 17l10 5 10-5 M2 12l10 5 10-5"),
        MAXIMIZE("M15 3h6v6 M9 21H3v-6 M21 3l-7 7 M3 21l7-7"),
        ARCHIVE("M21 8v13H3V8 M1 3h22v5H1z M10 12h4"),
        CAMERA("M23 19a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4l2-3h6l2 3h4a2 2 0 0 1 2 2z M12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"),
        GLOBE("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M2 12h20 M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"),
        LIGHTBULB("M9 18h6 M10 22h4 M15.09 14c.18-.98.65-1.74 1.41-2.5A4.65 4.65 0 0 0 18 8 6 6 0 0 0 6 8c0 1 .23 2.23 1.5 3.5A4.61 4.61 0 0 1 8.91 14"),
        FILTER("M22 3H2l8 9.46V19l4 2v-8.54L22 3z"),
        ROCKET("M4.5 16.5c-1.5 1.26-2 5-2 5s3.74-.5 5-2c.71-.84.7-2.13-.09-2.91a2.18 2.18 0 0 0-2.91-.09z M12 15l-3-3a22 22 0 0 1 2-3.95A12.88 12.88 0 0 1 22 2c0 2.72-.78 7.5-6 11a22.35 22.35 0 0 1-4 2z"),
        AWARD("M12 15a7 7 0 1 0 0-14 7 7 0 0 0 0 14z M8.21 13.89L7 23l5-3 5 3-1.21-9.12"),
        HEART("M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z"),
        CHEVRON_RIGHT("M9 18l6-6-6-6"),
        SCISSORS("M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6z M6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6z M20 4L8.12 15.88 M14.47 14.48L20 20 M8.12 8.12L12 12"),
        ARROW_RIGHT("M5 12h14 M12 5l7 7-7 7"),
        HELP_CIRCLE("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3 M12 17h.01"),
        TARGET("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M12 18a6 6 0 1 0 0-12 6 6 0 0 0 0 12z M12 14a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"),
        SQUARE("M3 3h18v18H3z"),
        MINUS_CIRCLE("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M8 12h8"),
        DOT("M12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10z");

        private final String svgPath;

        Icon(String svgPath) {
            this.svgPath = svgPath;
        }

        public String getSvgPath() {
            return svgPath;
        }
    }

    private IconHelper() {
    }

    /**
     * Crée une icône vectorielle dimensionnée dans un {@link StackPane} de taille fixe.
     */
    public static StackPane icon(Icon name, double size, Paint color) {
        SVGPath svg = createSvgPath(name, color);
        return wrapSvg(svg, size);
    }

    /**
     * Surcharge prenant une couleur hexadécimale (ex: {@code "#1E5139"}).
     */
    public static StackPane icon(Icon name, double size, String colorHex) {
        Paint paint = (colorHex != null && !colorHex.isBlank()) ? Color.web(colorHex) : Color.web("#1F1B16");
        return icon(name, size, paint);
    }

    /**
     * Associe une icône vectorielle à un contrôle {@link Labeled} (Button, Label, ToggleButton...)
     * dont la couleur de trait suit automatiquement {@code textFillProperty()} (hover, actif, mode nuit).
     */
    public static void applyIcon(Labeled target, Icon name, double size) {
        if (target == null || name == null) return;
        SVGPath svg = createSvgPath(name, target.getTextFill() != null ? target.getTextFill() : Color.web("#1F1B16"));
        svg.strokeProperty().bind(target.textFillProperty());
        target.setGraphic(wrapSvg(svg, size));
        target.setGraphicTextGap(7);
    }

    /**
     * Associe une icône vectorielle de couleur fixe à un contrôle {@link Labeled}.
     */
    public static void applyIcon(Labeled target, Icon name, double size, String fixedColorHex) {
        if (target == null || name == null) return;
        target.setGraphic(icon(name, size, fixedColorHex));
        target.setGraphicTextGap(7);
    }

    /**
     * Associe une icône vectorielle à un {@link MenuItem}.
     */
    public static void applyIcon(MenuItem item, Icon name, double size, String colorHex) {
        if (item == null || name == null) return;
        item.setGraphic(icon(name, size, colorHex));
    }

    private static SVGPath createSvgPath(Icon name, Paint stroke) {
        SVGPath svg = new SVGPath();
        svg.setContent(name.getSvgPath());
        svg.setFill(Color.TRANSPARENT);
        svg.setStroke(stroke != null ? stroke : Color.web("#1F1B16"));
        svg.setStrokeWidth(2.0);
        svg.setStrokeLineCap(StrokeLineCap.ROUND);
        svg.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return svg;
    }

    private static StackPane wrapSvg(SVGPath svg, double size) {
        Rectangle viewBox = new Rectangle(24, 24);
        viewBox.setFill(Color.TRANSPARENT);
        viewBox.setStroke(null);

        double scale = size / 24.0;
        Group g = new Group(viewBox, svg);
        g.setScaleX(scale);
        g.setScaleY(scale);

        // Envelopper le Group scalé dans un StackPane aux dimensions exactes de l'icône
        StackPane box = new StackPane(new Group(g));
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        return box;
    }

    /**
     * Crée l'emblème vectoriel officiel BCD Albert Camus (carré arrondi vert forêt + livre ouvert blanc
     * + marque-page doré), rendu à l'identique sur macOS et Windows.
     */
    public static StackPane createBrandLogo(double size) {
        Rectangle bg = new Rectangle(size, size);
        double arc = size * 0.28;
        bg.setArcWidth(arc);
        bg.setArcHeight(arc);
        bg.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#1E5139")),
                new Stop(1, Color.web("#2C6E4E"))));

        // Livre ouvert blanc centré
        Node book = icon(Icon.BOOK_OPEN, size * 0.58, Color.WHITE);

        // Petit marque-page doré en haut à droite
        double bmW = Math.max(3, size * 0.14);
        double bmH = Math.max(5, size * 0.22);
        SVGPath bookmark = new SVGPath();
        bookmark.setContent("M0 0 H10 V16 L5 12 L0 16 Z");
        bookmark.setFill(Color.web("#D49B28"));
        bookmark.setStroke(null);
        bookmark.setScaleX(bmW / 10.0);
        bookmark.setScaleY(bmH / 16.0);
        Group bmGroup = new Group(bookmark);
        bmGroup.setTranslateX(size * 0.25);
        bmGroup.setTranslateY(-size * 0.26);

        StackPane logo = new StackPane(bg, book, bmGroup);
        logo.setMinSize(size, size);
        logo.setPrefSize(size, size);
        logo.setMaxSize(size, size);
        return logo;
    }

    /**
     * Génère l'icône de fenêtre (barre de titre & barre des tâches Windows) 64×64 en pur JavaFX.
     * Retourne {@code null} sans lever d'exception en mode headless.
     */
    public static Image createAppWindowIcon() {
        try {
            double size = 64;
            Canvas canvas = new Canvas(size, size);
            GraphicsContext gc = canvas.getGraphicsContext2D();

            // Fond vert forêt dégradé arrondi
            gc.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.web("#1E5139")),
                    new Stop(1, Color.web("#2C6E4E"))));
            gc.fillRoundRect(4, 4, 56, 56, 16, 16);

            // Marque-page doré
            gc.setFill(Color.web("#D49B28"));
            gc.fillPolygon(
                    new double[]{44, 52, 52, 48, 44},
                    new double[]{6, 6, 22, 18, 22},
                    5
            );

            // Livre ouvert blanc dessiné sur la grille 64x64
            gc.setStroke(Color.WHITE);
            gc.setLineWidth(3.6);
            gc.setLineCap(StrokeLineCap.ROUND);
            gc.setLineJoin(StrokeLineJoin.ROUND);

            // Page gauche
            gc.beginPath();
            gc.moveTo(15, 19);
            gc.lineTo(25, 19);
            gc.quadraticCurveTo(32, 19, 32, 26);
            gc.lineTo(32, 47);
            gc.quadraticCurveTo(28, 42, 15, 42);
            gc.closePath();
            gc.stroke();

            // Page droite
            gc.beginPath();
            gc.moveTo(49, 19);
            gc.lineTo(39, 19);
            gc.quadraticCurveTo(32, 19, 32, 26);
            gc.lineTo(32, 47);
            gc.quadraticCurveTo(36, 42, 49, 42);
            gc.closePath();
            gc.stroke();

            SnapshotParameters params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            return canvas.snapshot(params, null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Retourne une icône vectorielle blanche correspondant au genre littéraire (couvertures stylisées).
     */
    public static StackPane createGenreIcon(String genre, boolean nonRenseigne, double size) {
        if (nonRenseigne) {
            return icon(Icon.ALERT_TRIANGLE, size, Color.WHITE);
        }
        if (genre == null || genre.isBlank()) {
            return icon(Icon.BOOKS, size, Color.WHITE);
        }
        String g = genre.toLowerCase().trim();
        if (g.contains("bd") || g.contains("bande dessinée") || g.contains("comics")) {
            return icon(Icon.PALETTE, size, Color.WHITE);
        } else if (g.contains("roman")) {
            return icon(Icon.BOOK_OPEN, size, Color.WHITE);
        } else if (g.contains("album")) {
            return icon(Icon.STAR, size, Color.WHITE);
        } else if (g.contains("conte") || g.contains("mythe") || g.contains("magie")) {
            return icon(Icon.SPARKLES, size, Color.WHITE);
        } else if (g.contains("documentaire") || g.contains("science") || g.contains("histoire")) {
            return icon(Icon.MICROSCOPE, size, Color.WHITE);
        } else if (g.contains("revue") || g.contains("magazine") || g.contains("presse")) {
            return icon(Icon.NEWSPAPER, size, Color.WHITE);
        } else if (g.contains("manga")) {
            return icon(Icon.ZAP, size, Color.WHITE);
        } else if (g.contains("poésie") || g.contains("théâtre")) {
            return icon(Icon.FEATHER, size, Color.WHITE);
        }
        return icon(Icon.BOOKS, size, Color.WHITE);
    }

    /**
     * Crée un point coloré net (remplace 🟢 / 🟠 / 🔴 / 🟩 / 🟥 sur Windows et macOS).
     */
    public static Node statusDot(String colorHex, double size) {
        double r = Math.max(3.0, size * 0.36);
        Circle c = new Circle(r, Color.web(colorHex));
        StackPane box = new StackPane(c);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        return box;
    }

    private static final Map<String, String> EMOJI_DOT_COLORS = Map.ofEntries(
            Map.entry("🟢", "#16A34A"),
            Map.entry("🟠", "#EA580C"),
            Map.entry("🔴", "#DC2626"),
            Map.entry("🟩", "#16A34A"),
            Map.entry("🟥", "#DC2626"),
            Map.entry("🟦", "#2563EB"),
            Map.entry("🟨", "#D97706"),
            Map.entry("🟣", "#7C3AED"),
            Map.entry("●", "#1E5139")
    );

    private static final Map<String, String> EMOJI_SEMANTIC_COLORS = Map.ofEntries(
            Map.entry("⚠️", "#D97706"),
            Map.entry("⚠", "#D97706"),
            Map.entry("✅", "#16A34A"),
            Map.entry("❌", "#DC2626"),
            Map.entry("⛔", "#DC2626"),
            Map.entry("🗑️", "#DC2626"),
            Map.entry("🗑", "#DC2626"),
            Map.entry("💡", "#D97706"),
            Map.entry("☀️", "#F59E0B"),
            Map.entry("☀", "#F59E0B"),
            Map.entry("🌙", "#64748B"),
            Map.entry("🏆", "#D97706"),
            Map.entry("🥇", "#D97706"),
            Map.entry("🥈", "#64748B"),
            Map.entry("🥉", "#B45309"),
            Map.entry("✨", "#D97706"),
            Map.entry("🌟", "#D97706"),
            Map.entry("⭐", "#D97706"),
            Map.entry("🔥", "#EA580C")
    );

    private static final Map<String, Icon> EMOJI_ICON_MAP = Map.ofEntries(
            Map.entry("📚", Icon.BOOKS),
            Map.entry("📖", Icon.BOOK_OPEN),
            Map.entry("📕", Icon.BOOKS),
            Map.entry("📘", Icon.BOOK_OPEN),
            Map.entry("📗", Icon.BOOKS),
            Map.entry("🧰", Icon.ARCHIVE),
            Map.entry("🎒", Icon.BACKPACK),
            Map.entry("📦", Icon.PACKAGE),
            Map.entry("⚠️", Icon.ALERT_TRIANGLE),
            Map.entry("⚠", Icon.ALERT_TRIANGLE),
            Map.entry("🔍", Icon.SEARCH),
            Map.entry("🔎", Icon.SEARCH),
            Map.entry("➕", Icon.PLUS_CIRCLE),
            Map.entry("➖", Icon.MINUS_CIRCLE),
            Map.entry("✏️", Icon.EDIT),
            Map.entry("✏", Icon.EDIT),
            Map.entry("📝", Icon.EDIT),
            Map.entry("🗑️", Icon.TRASH),
            Map.entry("🗑", Icon.TRASH),
            Map.entry("🖨️", Icon.PRINTER),
            Map.entry("🖨", Icon.PRINTER),
            Map.entry("🏷️", Icon.TAG),
            Map.entry("🏷", Icon.TAG),
            Map.entry("🔖", Icon.TAG),
            Map.entry("🗺️", Icon.MAP),
            Map.entry("🗺", Icon.MAP),
            Map.entry("📍", Icon.MAP_PIN),
            Map.entry("🪄", Icon.WAND),
            Map.entry("🔄", Icon.REFRESH),
            Map.entry("📤", Icon.UPLOAD),
            Map.entry("📥", Icon.DOWNLOAD),
            Map.entry("📋", Icon.CLIPBOARD_CHECK),
            Map.entry("📅", Icon.CALENDAR),
            Map.entry("⏰", Icon.CLOCK),
            Map.entry("🕒", Icon.CLOCK),
            Map.entry("⏳", Icon.CLOCK),
            Map.entry("👤", Icon.USER),
            Map.entry("👦", Icon.USER),
            Map.entry("👧", Icon.USER),
            Map.entry("👩", Icon.USERS),
            Map.entry("👩‍🏫", Icon.GRADUATION_CAP),
            Map.entry("👥", Icon.USERS),
            Map.entry("🏫", Icon.SCHOOL),
            Map.entry("🏛️", Icon.SCHOOL),
            Map.entry("🏛", Icon.SCHOOL),
            Map.entry("🪪", Icon.ID_CARD),
            Map.entry("✅", Icon.CHECK_CIRCLE),
            Map.entry("☑️", Icon.CHECK_SQUARE),
            Map.entry("☑", Icon.CHECK_SQUARE),
            Map.entry("⬜", Icon.SQUARE),
            Map.entry("❌", Icon.X_CIRCLE),
            Map.entry("⛔", Icon.X_CIRCLE),
            Map.entry("💡", Icon.LIGHTBULB),
            Map.entry("✨", Icon.SPARKLES),
            Map.entry("🌟", Icon.STAR),
            Map.entry("⭐", Icon.STAR),
            Map.entry("📎", Icon.LINK),
            Map.entry("📜", Icon.HISTORY),
            Map.entry("ℹ️", Icon.INFO),
            Map.entry("ℹ", Icon.INFO),
            Map.entry("📊", Icon.BAR_CHART),
            Map.entry("🧺", Icon.INBOX),
            Map.entry("🏆", Icon.AWARD),
            Map.entry("🥇", Icon.AWARD),
            Map.entry("🥈", Icon.AWARD),
            Map.entry("🥉", Icon.AWARD),
            Map.entry("🎯", Icon.TARGET),
            Map.entry("🧊", Icon.LAYERS),
            Map.entry("📏", Icon.RULER),
            Map.entry("📐", Icon.RULER),
            Map.entry("⚙️", Icon.SETTINGS),
            Map.entry("⚙", Icon.SETTINGS),
            Map.entry("💾", Icon.SAVE),
            Map.entry("📱", Icon.SMARTPHONE),
            Map.entry("↩️", Icon.ROTATE_CCW),
            Map.entry("↩", Icon.ROTATE_CCW),
            Map.entry("🔀", Icon.SLIDERS),
            Map.entry("🧹", Icon.ROTATE_CCW),
            Map.entry("📄", Icon.FILE_TEXT),
            Map.entry("🌐", Icon.GLOBE),
            Map.entry("📁", Icon.FOLDER),
            Map.entry("📂", Icon.FOLDER),
            Map.entry("🚀", Icon.ROCKET),
            Map.entry("🎉", Icon.SPARKLES),
            Map.entry("🎈", Icon.SPARKLES),
            Map.entry("📭", Icon.INBOX),
            Map.entry("🎓", Icon.GRADUATION_CAP),
            Map.entry("☀️", Icon.SUN),
            Map.entry("☀", Icon.SUN),
            Map.entry("🌙", Icon.MOON),
            Map.entry("🛡️", Icon.SHIELD),
            Map.entry("🛡", Icon.SHIELD),
            Map.entry("🔐", Icon.LOCK),
            Map.entry("👁️", Icon.EYE),
            Map.entry("👁", Icon.EYE),
            Map.entry("⚡", Icon.ZAP),
            Map.entry("🎨", Icon.PALETTE),
            Map.entry("🧸", Icon.HEART),
            Map.entry("🏰", Icon.SPARKLES),
            Map.entry("🔬", Icon.MICROSCOPE),
            Map.entry("📰", Icon.NEWSPAPER),
            Map.entry("🎭", Icon.FEATHER),
            Map.entry("📷", Icon.CAMERA),
            Map.entry("🔧", Icon.WRENCH),
            Map.entry("❓", Icon.HELP_CIRCLE),
            Map.entry("🩹", Icon.WRENCH),
            Map.entry("🖼️", Icon.IMAGE),
            Map.entry("🖼", Icon.IMAGE),
            Map.entry("🖥️", Icon.MONITOR),
            Map.entry("🖥", Icon.MONITOR),
            Map.entry("💻", Icon.MONITOR),
            Map.entry("💬", Icon.BOOK_OPEN),
            Map.entry("🌿", Icon.SPARKLES),
            Map.entry("🌱", Icon.SPARKLES),
            Map.entry("🦊", Icon.STAR),
            Map.entry("🦉", Icon.STAR),
            Map.entry("🧩", Icon.LAYERS),
            Map.entry("🎲", Icon.GRID),
            Map.entry("🛋️", Icon.BOOK_OPEN),
            Map.entry("🛋", Icon.BOOK_OPEN),
            Map.entry("✂️", Icon.SCISSORS),
            Map.entry("✂", Icon.SCISSORS),
            Map.entry("👉", Icon.CHEVRON_RIGHT),
            Map.entry("🖱️", Icon.COMPASS),
            Map.entry("🖱", Icon.COMPASS),
            Map.entry("⛶", Icon.MAXIMIZE),
            Map.entry("👋", Icon.USER)
    );

    /**
     * Retourne l'icône SVG {@link Icon} associée à un émoji, ou {@code Icon.BOOK_OPEN} par repli.
     */
    public static Icon iconForEmoji(String emoji) {
        if (emoji == null || emoji.isBlank()) return Icon.BOOK_OPEN;
        String key = emoji.trim();
        Icon direct = EMOJI_ICON_MAP.get(key);
        if (direct != null) return direct;
        String stripped = key.replace("\uFE0F", "");
        direct = EMOJI_ICON_MAP.get(stripped);
        if (direct != null) return direct;
        return Icon.SPARKLES;
    }

    /**
     * Construit un composant vectoriel JavaFX ({@link Circle} pour les pastilles couleur ou
     * {@link StackPane} SVG pour tout autre émoji). Si {@code boundStroke} est fourni et que
     * l'émoji n'a pas de couleur sémantique fixe, le trait est lié à {@code boundStroke}.
     */
    public static Node nodeForEmoji(String emoji, double size, Paint fallbackStroke) {
        if (emoji != null) {
            String key = emoji.trim();
            String dotColor = EMOJI_DOT_COLORS.get(key);
            if (dotColor != null) {
                return statusDot(dotColor, size);
            }
            String semColor = EMOJI_SEMANTIC_COLORS.get(key);
            if (semColor == null) {
                semColor = EMOJI_SEMANTIC_COLORS.get(key.replace("\uFE0F", ""));
            }
            if (semColor != null) {
                return icon(iconForEmoji(key), size, semColor);
            }
        }
        return icon(iconForEmoji(emoji), size, fallbackStroke != null ? fallbackStroke : Color.web("#1F1B16"));
    }

    /**
     * Identique à {@link #nodeForEmoji(String, double, Paint)} mais lie la couleur de trait
     * à {@code target.textFillProperty()} lorsque l'émoji n'impose pas une couleur sémantique.
     */
    public static Node nodeForEmoji(String emoji, double size, Labeled target) {
        if (emoji != null) {
            String key = emoji.trim();
            String dotColor = EMOJI_DOT_COLORS.get(key);
            if (dotColor != null) {
                return statusDot(dotColor, size);
            }
            String semColor = EMOJI_SEMANTIC_COLORS.get(key);
            if (semColor == null) {
                semColor = EMOJI_SEMANTIC_COLORS.get(key.replace("\uFE0F", ""));
            }
            if (semColor != null) {
                return icon(iconForEmoji(key), size, semColor);
            }
        }
        if (target == null) {
            return icon(iconForEmoji(emoji), size, Color.web("#1F1B16"));
        }
        SVGPath svg = createSvgPath(iconForEmoji(emoji), target.getTextFill() != null ? target.getTextFill() : Color.web("#1F1B16"));
        svg.strokeProperty().bind(target.textFillProperty());
        return wrapSvg(svg, size);
    }
}

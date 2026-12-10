package fr.ecole.bcd.view;

import com.google.zxing.common.BitMatrix;
import fr.ecole.bcd.service.PhoneScannerServerService;
import fr.ecole.bcd.service.PhoneScannerServerService.ScanLogEntry;
import fr.ecole.bcd.service.ThemeService;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.util.List;

/**
 * Fenêtre d'appairage QR Code et journal en direct pour la Douchette Téléphone Wi-Fi.
 * <p>
 * Non-modale : on peut la fermer tout en laissant le serveur HTTPS actif pendant
 * que l'utilisateur scanne des livres dans le Studio d'ajout ou au Comptoir.
 * </p>
 */
public final class PhoneScannerDialog {

    private static Stage openStage;

    private PhoneScannerDialog() {
    }

    public static void show() {
        if (openStage != null && openStage.isShowing()) {
            openStage.toFront();
            openStage.requestFocus();
            return;
        }

        PhoneScannerServerService service = PhoneScannerServerService.getInstance();
        if (!service.isRunning()) {
            try {
                service.start();
            } catch (Exception ex) {
                DialogHelper.showError("Erreur Douchette Téléphone", ex.getMessage());
                return;
            }
        }

        Stage stage = new Stage();
        openStage = stage;
        stage.getProperties().put("bcd.phoneScannerWindow", Boolean.TRUE);
        stage.initModality(Modality.NONE);
        stage.setTitle("Douchette Téléphone Wi-Fi — BCD Albert Camus");
        try {
            javafx.scene.image.Image appIcon = IconHelper.createAppWindowIcon();
            if (appIcon != null) stage.getIcons().setAll(appIcon);
        } catch (Exception ignored) {}
        stage.setResizable(false);

        Label titleLbl = new Label("📱 Douchette sans fil sur Téléphone");
        titleLbl.setStyle("-fx-font-size: 16px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

        Label statusPill = new Label();
        Canvas qrCanvas = new Canvas(216, 216);
        Label lblUrl = new Label();
        lblUrl.setStyle("-fx-font-family: ui-monospace, Menlo, monospace; -fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #1E5139;");
        lblUrl.setWrapText(true);

        VBox logBox = new VBox(5);
        ScrollPane logScroll = new ScrollPane(logBox);
        logScroll.setFitToWidth(true);
        logScroll.setPrefHeight(165);
        logScroll.getStyleClass().add("tab-scroll-pane");

        Button btnToggle = new Button();

        Runnable refreshUi = () -> {
            boolean running = service.isRunning();
            if (running) {
                statusPill.setText("● Active (" + service.getHostIp() + ":" + service.getPort() + ")");
                statusPill.setStyle("-fx-background-color: #E7F0EC; -fx-text-fill: #1E5139; -fx-font-size: 11px; -fx-font-weight: 800; -fx-padding: 3 10; -fx-background-radius: 999;");
                lblUrl.setText(service.getPairingUrl());
                drawQr(qrCanvas, service.getPairingUrl());
                btnToggle.setText("⏹️ Arrêter la douchette");
                btnToggle.getStyleClass().setAll("btn-danger-outline");
            } else {
                statusPill.setText("○ Arrêtée");
                statusPill.setStyle("-fx-background-color: #FCEEE8; -fx-text-fill: #C85A32; -fx-font-size: 11px; -fx-font-weight: 800; -fx-padding: 3 10; -fx-background-radius: 999;");
                lblUrl.setText("Serveur en pause.");
                GraphicsContext g = qrCanvas.getGraphicsContext2D();
                g.setFill(Color.web("#F2EEE6"));
                g.fillRect(0, 0, qrCanvas.getWidth(), qrCanvas.getHeight());
                btnToggle.setText("▶️ Redémarrer la douchette");
                btnToggle.getStyleClass().setAll("btn-blue");
            }

            logBox.getChildren().clear();
            List<ScanLogEntry> logs = service.getRecentScans();
            if (logs.isEmpty()) {
                Label empty = new Label("Aucun bip reçu pour l'instant.\nFlashez le QR Code avec l'appareil photo de votre téléphone.");
                empty.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53; -fx-font-style: italic;");
                empty.setWrapText(true);
                logBox.getChildren().add(empty);
            } else {
                for (ScanLogEntry entry : logs) {
                    Label row = new Label(entry.time() + " • " + entry.label() + " (" + entry.code() + ") ➔ " + entry.targetScreen());
                    row.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #1F1B16; -fx-background-color: #FFFFFF; -fx-border-color: #E2DBD0; -fx-border-radius: 7; -fx-background-radius: 7; -fx-padding: 5 8;");
                    row.setWrapText(true);
                    row.setMaxWidth(Double.MAX_VALUE);
                    logBox.getChildren().add(row);
                }
            }
        };

        btnToggle.setOnAction(e -> {
            try {
                if (service.isRunning()) {
                    service.stop();
                } else {
                    service.start();
                }
                refreshUi.run();
            } catch (Exception ex) {
                DialogHelper.showError("Douchette Téléphone", ex.getMessage());
            }
        });

        Button btnCloseKeep = new Button("Fermer (garder active)");
        btnCloseKeep.getStyleClass().add("btn-blue");
        btnCloseKeep.setOnAction(e -> stage.close());

        Region headSp = new Region();
        HBox.setHgrow(headSp, Priority.ALWAYS);
        HBox head = new HBox(10, titleLbl, headSp, statusPill);
        head.setAlignment(Pos.CENTER_LEFT);

        VBox qrWrap = new VBox(8, qrCanvas, lblUrl);
        qrWrap.setAlignment(Pos.CENTER);
        qrWrap.setStyle("-fx-background-color: #FFFFFF; -fx-border-color: #D7CEC0; -fx-border-radius: 12; -fx-background-radius: 12; -fx-padding: 12;");

        Label steps = new Label(
                "1. Connectez votre téléphone au même Wi-Fi que cet ordinateur.\n"
                + "2. Ouvrez l'appareil photo et flashez le QR Code.\n"
                + "3. Sur Safari (1ère fois) : « Afficher les détails » ➔ « Accéder à ce site web ».\n"
                + "4. Tous vos scans partiront en direct dans l'écran ouvert (Ajout, Comptoir, Étiquettes) !"
        );
        steps.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #4A433B; -fx-background-color: #FBF3E0; -fx-border-color: #E8CD94; -fx-border-radius: 10; -fx-background-radius: 10; -fx-padding: 10;");
        steps.setWrapText(true);

        Label logTitle = new Label("🕒 Derniers scans reçus du téléphone :");
        logTitle.setStyle("-fx-font-size: 12px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

        Region btnSp = new Region();
        HBox.setHgrow(btnSp, Priority.ALWAYS);
        HBox footer = new HBox(10, btnToggle, btnSp, btnCloseKeep);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(12, head, qrWrap, steps, logTitle, logScroll, footer);
        root.setPadding(new Insets(16));
        root.setStyle("-fx-background-color: #F7F4ED;");
        root.setPrefWidth(480);

        Scene scene = new Scene(root);
        try {
            String css = PhoneScannerDialog.class.getResource(
                    ThemeService.isDarkMode() ? "/css/dark.css" : "/css/comptoir.css"
            ).toExternalForm();
            scene.getStylesheets().add(css);
        } catch (Exception ignored) {}
        UiPolishHelper.installOnScene(scene);

        service.addStatusListener(refreshUi);
        stage.setOnHidden(e -> {
            service.removeStatusListener(refreshUi);
            if (openStage == stage) openStage = null;
        });

        refreshUi.run();
        stage.setScene(scene);
        stage.show();
        Platform.runLater(stage::toFront);
    }

    private static void drawQr(Canvas canvas, String text) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        int size = (int) canvas.getWidth();
        g.setFill(Color.WHITE);
        g.fillRect(0, 0, size, size);
        try {
            BitMatrix matrix = PhoneScannerServerService.generateQrMatrix(text, size);
            int w = matrix.getWidth();
            int h = matrix.getHeight();
            double cellW = (double) size / w;
            double cellH = (double) size / h;
            g.setFill(Color.web("#111827"));
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (matrix.get(x, y)) {
                        g.fillRect(x * cellW, y * cellH, Math.ceil(cellW), Math.ceil(cellH));
                    }
                }
            }
        } catch (Exception ex) {
            g.setFill(Color.web("#C85A32"));
            g.fillText("QR indisponible", 20, size / 2.0);
        }
    }
}

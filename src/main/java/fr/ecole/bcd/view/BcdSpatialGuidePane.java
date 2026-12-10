package fr.ecole.bcd.view;

import fr.ecole.bcd.MainApp;
import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.model.ZoneBcd;
import fr.ecole.bcd.model.ZoneBcd.CategorieMobilier;
import fr.ecole.bcd.service.PlanBcdService;
import fr.ecole.bcd.service.PlanBcdService.EmplacementLivre;
import fr.ecole.bcd.service.SoundService;

import javafx.animation.AnimationTimer;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Jumeau spatial 3D/2D natif JavaFX avec guidage chorégraphié en 3 étapes :
 * ① Cette bibliothèque ➔ ② Ce côté ➔ ③ Cette étagère, à cet endroit exact.
 */
public class BcdSpatialGuidePane extends VBox {

    private enum ViewerMode {
        PLAN_2D,
        ROOM_3D,
        DESK_3D,
        SHELF_3D
    }

    private record Pt3(double sx, double sy, double depth) {}

    private static final Color[] BOOK_PALETTE = {
            Color.web("#EF4444"), Color.web("#3B82F6"), Color.web("#10B981"),
            Color.web("#F59E0B"), Color.web("#8B5CF6"), Color.web("#EC4899"), Color.web("#06B6D4")
    };

    private final PlanBcdService planService = new PlanBcdService();
    private final ResizableCanvas canvas = new ResizableCanvas();

    private EmplacementLivre currentEmp;
    private String currentBookTitle = null;
    private int guidedStep = 1; // 1 = Meuble, 2 = Côté, 3 = Étagère & endroit
    private ViewerMode viewerMode = ViewerMode.ROOM_3D;

    // Caméra 3D fluide
    private double yaw = -Math.PI * 0.25;
    private double pitch = 0.62;
    private double zoom = 0.98;
    private double focusCenterX = PlanBcdService.ROOM_WIDTH / 2.0;
    private double focusCenterZ = PlanBcdService.ROOM_DEPTH / 2.0;

    private double targetYaw = yaw;
    private double targetPitch = pitch;
    private double targetZoom = zoom;
    private double targetFocusX = focusCenterX;
    private double targetFocusZ = focusCenterZ;

    private boolean dragging = false;
    private double dragStartX, dragStartY;

    // UI Controls
    private final Button btnTab2D = new Button("📐 Plan 2D");
    private final Button btnTabRoom = new Button("🌐 Salle 3D");
    private final Button btnTabDesk = new Button("💻 Vue Bureau");
    private final Button btnTabShelf = new Button("🔍 Zoom Rayon");

    private final Label tipTitleLbl = new Label();
    private final Label tipDeskBadge = new Label();
    private final Label tipSubLbl = new Label();

    private final Button stepBtn1 = new Button("① Bibliothèque");
    private final Button stepBtn2 = new Button("② Ce côté");
    private final Button stepBtn3 = new Button("③ Étagère & endroit");
    private final Button btnReplay = new Button("↻ Rejouer");
    private final Button btnExpandPlan = new Button("⛶ Grand Plan");
    private final Label stepperCaption = new Label();
    private final Label hintBar = new Label("🖱️ Glisser : tourner • Double-clic ou ⛶ : Grand Plan 3D");
    private final Label calloutBadge = new Label();

    private Timeline autoSequenceTimeline;
    private AnimationTimer renderTimer;
    private double animPhase = 0.0;
    private long lastTickNanos = 0L;

    public BcdSpatialGuidePane() {
        getStyleClass().add("shelving-assistant-card");
        setSpacing(8);
        setPadding(new Insets(12));
        VBox.setVgrow(this, Priority.ALWAYS);

        currentEmp = planService.defaultEmplacementForZone(planService.findByNumero(1).orElse(null));

        buildUi();
        setupCanvasInteractions();
        startRenderLoop();
        applyStepQuiet(1);
    }

    private void buildUi() {
        Label title = new Label("🗺️ Où ranger ce livre ?");
        title.setStyle("-fx-font-size: 13px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

        for (Button b : List.of(btnTab2D, btnTabRoom, btnTabDesk, btnTabShelf)) {
            b.getStyleClass().add("mode-tab-btn");
        }
        btnTab2D.setOnAction(e -> setViewerMode(ViewerMode.PLAN_2D));
        btnTabRoom.setOnAction(e -> setViewerMode(ViewerMode.ROOM_3D));
        btnTabDesk.setOnAction(e -> setViewerMode(ViewerMode.DESK_3D));
        btnTabShelf.setOnAction(e -> setViewerMode(ViewerMode.SHELF_3D));

        btnExpandPlan.getStyleClass().add("mode-tab-btn");
        btnExpandPlan.setStyle("-fx-text-fill: #1E5139; -fx-font-weight: 800;");
        btnExpandPlan.setOnAction(e -> MainApp.openFullPlan3D());

        HBox tabsBox = new HBox(3, btnTab2D, btnTabRoom, btnTabDesk, btnTabShelf, btnExpandPlan);
        tabsBox.getStyleClass().add("mode-tabs-wrap");
        tabsBox.setAlignment(Pos.CENTER_RIGHT);

        Region headSp = new Region();
        HBox.setHgrow(headSp, Priority.ALWAYS);
        HBox headerRow = new HBox(8, title, headSp, tabsBox);
        headerRow.setAlignment(Pos.CENTER_LEFT);

        // Conseil textuel dynamique avec repérage par rapport au bureau
        Label pinIcon = new Label("📍");
        pinIcon.setStyle("-fx-font-size: 16px;");

        tipTitleLbl.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #8C610E;");
        tipDeskBadge.getStyleClass().add("desk-badge-around");
        Region tipSp = new Region();
        HBox.setHgrow(tipSp, Priority.ALWAYS);
        HBox tipTop = new HBox(8, tipTitleLbl, tipSp, tipDeskBadge);
        tipTop.setAlignment(Pos.CENTER_LEFT);

        tipSubLbl.setStyle("-fx-font-size: 11px; -fx-text-fill: #1F1B16;");
        tipSubLbl.setWrapText(true);

        VBox tipTextCol = new VBox(2, tipTop, tipSubLbl);
        HBox.setHgrow(tipTextCol, Priority.ALWAYS);

        HBox tipBox = new HBox(9, pinIcon, tipTextCol);
        tipBox.getStyleClass().add("shelving-tip-box");
        tipBox.setAlignment(Pos.CENTER_LEFT);

        // Stepper Overlay HUD
        for (Button sb : List.of(stepBtn1, stepBtn2, stepBtn3)) {
            sb.getStyleClass().add("step-pill");
        }
        stepBtn1.setOnAction(e -> goToStep(1, true));
        stepBtn2.setOnAction(e -> goToStep(2, true));
        stepBtn3.setOnAction(e -> goToStep(3, true));

        btnReplay.getStyleClass().add("replay-btn-gold");
        btnReplay.setOnAction(e -> replaySequence());

        Label sep1 = new Label("➔");
        sep1.setStyle("-fx-font-size: 10px; -fx-text-fill: #665E53; -fx-font-weight: 800;");
        Label sep2 = new Label("➔");
        sep2.setStyle("-fx-font-size: 10px; -fx-text-fill: #665E53; -fx-font-weight: 800;");

        Region stSp = new Region();
        HBox.setHgrow(stSp, Priority.ALWAYS);
        HBox stepperBar = new HBox(5, stepBtn1, sep1, stepBtn2, sep2, stepBtn3, stSp, btnReplay);
        stepperBar.getStyleClass().add("stepper-overlay-bar");
        stepperBar.setAlignment(Pos.CENTER_LEFT);

        stepperCaption.getStyleClass().add("stepper-caption-pill");
        stepperCaption.setMaxWidth(Double.MAX_VALUE);

        VBox topOverlay = new VBox(5, stepperBar, stepperCaption);
        topOverlay.setPickOnBounds(false);
        topOverlay.setAlignment(Pos.TOP_LEFT);
        StackPane.setMargin(topOverlay, new Insets(8, 8, 0, 8));
        StackPane.setAlignment(topOverlay, Pos.TOP_CENTER);

        // Bas du canvas : légende & badge actif
        hintBar.setStyle("-fx-background-color: rgba(255,255,255,0.90); -fx-border-color: #E2DBD0; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 3 8; -fx-font-size: 10px; -fx-font-weight: 700; -fx-text-fill: #665E53;");
        hintBar.setMouseTransparent(true);
        StackPane.setAlignment(hintBar, Pos.BOTTOM_LEFT);
        StackPane.setMargin(hintBar, new Insets(0, 0, 8, 8));

        calloutBadge.setStyle("-fx-background-color: rgba(255,255,255,0.95); -fx-border-color: #D49B28; -fx-border-width: 1.5; -fx-border-radius: 999; -fx-background-radius: 999; -fx-padding: 3 10; -fx-font-size: 10px; -fx-font-weight: 800; -fx-text-fill: #8C610E;");
        calloutBadge.setMouseTransparent(true);
        StackPane.setAlignment(calloutBadge, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(calloutBadge, new Insets(0, 8, 8, 0));

        StackPane viewport = new StackPane(canvas, topOverlay, hintBar, calloutBadge);
        viewport.getStyleClass().add("spatial-viewport-box");
        viewport.setMinHeight(260);
        VBox.setVgrow(viewport, Priority.ALWAYS);

        getChildren().addAll(headerRow, tipBox, viewport);
        refreshModeTabs();
    }

    // ------------------------------------------------------------------------
    // API PUBLIQUE (guidage retour / recherche)
    // ------------------------------------------------------------------------

    public void guideToLivre(Livre livre) {
        String titre = livre != null ? livre.getTitre() : null;
        EmplacementLivre emp = planService.determineEmplacementForLivre(livre);
        guideToEmplacement(emp, titre);
    }

    public void guideToEmplacement(EmplacementLivre emp, String bookTitle) {
        if (emp == null) return;
        cancelGuidedTimers();
        this.currentEmp = emp;
        this.currentBookTitle = (bookTitle != null && !bookTitle.isBlank()) ? bookTitle.trim() : null;

        if (viewerMode == ViewerMode.DESK_3D) {
            viewerMode = ViewerMode.ROOM_3D;
        }

        updateAdviceBanner();
        goToStep(1, false);

        autoSequenceTimeline = new Timeline(
                new KeyFrame(Duration.millis(1650), e -> goToStep(2, false)),
                new KeyFrame(Duration.millis(3350), e -> goToStep(3, false))
        );
        autoSequenceTimeline.play();
    }

    public void showOverview() {
        cancelGuidedTimers();
        if (viewerMode == ViewerMode.SHELF_3D) {
            viewerMode = ViewerMode.ROOM_3D;
        }
        goToStep(1, true);
    }

    public void stopAnimations() {
        cancelGuidedTimers();
        if (renderTimer != null) {
            renderTimer.stop();
        }
    }

    public void replaySequence() {
        guideToEmplacement(currentEmp, currentBookTitle);
    }

    // ------------------------------------------------------------------------
    // MOTEUR DE CHORÉGRAPHIE 3 ÉTAPES
    // ------------------------------------------------------------------------

    private void cancelGuidedTimers() {
        if (autoSequenceTimeline != null) {
            autoSequenceTimeline.stop();
            autoSequenceTimeline = null;
        }
    }

    private void goToStep(int step, boolean manual) {
        if (manual) cancelGuidedTimers();
        applyStepQuiet(step);
    }

    private void applyStepQuiet(int step) {
        this.guidedStep = Math.max(1, Math.min(3, step));
        if (currentEmp == null) return;
        ZoneBcd z = currentEmp.zone();

        // Styles pilules stepper
        stepBtn1.getStyleClass().removeAll("active", "completed");
        stepBtn2.getStyleClass().removeAll("active", "completed");
        stepBtn3.getStyleClass().removeAll("active", "completed");

        if (guidedStep == 1) {
            stepBtn1.getStyleClass().add("active");
            stepperCaption.setText("① C'est cette bibliothèque : Zone " + z.getDisplayCode() + " • " + z.getNomCourt());
            stepperCaption.setStyle("-fx-background-color: rgba(140, 97, 14, 0.94); -fx-text-fill: #FFFFFF;");
            calloutBadge.setText("① " + z.getNomCourt());
        } else if (guidedStep == 2) {
            stepBtn1.getStyleClass().add("completed");
            stepBtn2.getStyleClass().add("active");
            stepperCaption.setText("② Ce côté : " + currentEmp.faceName()
                    + (currentEmp.visibleFromDesk() ? " (👁️ Côté Bureau)" : " (🔄 Contourner le meuble)"));
            stepperCaption.setStyle("-fx-background-color: rgba(15, 118, 110, 0.94); -fx-text-fill: #FFFFFF;");
            calloutBadge.setText("② " + currentEmp.faceName());
        } else {
            stepBtn1.getStyleClass().add("completed");
            stepBtn2.getStyleClass().add("completed");
            stepBtn3.getStyleClass().add("active");
            String prefix = currentBookTitle != null ? currentBookTitle + " ➔ " : "";
            stepperCaption.setText("③ " + prefix + currentEmp.tierName() + " • " + currentEmp.slotLabel());
            stepperCaption.setStyle("-fx-background-color: rgba(30, 81, 57, 0.95); -fx-text-fill: #FFFFFF;");
            calloutBadge.setText("③ " + currentEmp.tierName() + " • " + currentEmp.slotLabel());
        }

        // Caméra cible selon l'étape et le mode
        if (viewerMode != ViewerMode.PLAN_2D && viewerMode != ViewerMode.DESK_3D) {
            if (guidedStep == 1) {
                viewerMode = ViewerMode.ROOM_3D;
                targetYaw = -Math.PI * 0.25;
                targetPitch = 0.62;
                targetZoom = 0.98;
                targetFocusX = PlanBcdService.ROOM_WIDTH / 2.0;
                targetFocusZ = PlanBcdService.ROOM_DEPTH / 2.0;
            } else if (guidedStep == 2) {
                viewerMode = ViewerMode.SHELF_3D;
                targetYaw = computeYawForFace(currentEmp.faceKey());
                targetPitch = 0.44;
                targetZoom = 1.65;
                targetFocusX = z.getCenterX();
                targetFocusZ = z.getCenterZ();
            } else {
                viewerMode = ViewerMode.SHELF_3D;
                targetYaw = computeYawForFace(currentEmp.faceKey());
                targetPitch = 0.36;
                targetZoom = 1.85;
                targetFocusX = z.getCenterX();
                targetFocusZ = z.getCenterZ();
            }
        }
        refreshModeTabs();
        updateAdviceBanner();
    }

    private void setViewerMode(ViewerMode mode) {
        cancelGuidedTimers();
        this.viewerMode = mode;
        if (mode == ViewerMode.ROOM_3D) {
            goToStep(1, true);
        } else if (mode == ViewerMode.DESK_3D) {
            targetFocusX = 4.6;
            targetFocusZ = 3.8;
            targetYaw = Math.PI * 0.48;
            targetPitch = 0.30;
            targetZoom = 1.32;
            hintBar.setText("💻 Point de vue depuis votre Bureau PC");
        } else if (mode == ViewerMode.SHELF_3D) {
            goToStep(3, true);
        } else {
            hintBar.setText("📍 Plan 2D vectoriel • Cliquez sur un meuble");
        }
        refreshModeTabs();
    }

    private void refreshModeTabs() {
        for (Button b : List.of(btnTab2D, btnTabRoom, btnTabDesk, btnTabShelf)) {
            b.getStyleClass().remove("active");
        }
        switch (viewerMode) {
            case PLAN_2D -> btnTab2D.getStyleClass().add("active");
            case ROOM_3D -> btnTabRoom.getStyleClass().add("active");
            case DESK_3D -> btnTabDesk.getStyleClass().add("active");
            case SHELF_3D -> btnTabShelf.getStyleClass().add("active");
        }
    }

    private void updateAdviceBanner() {
        if (currentEmp == null) return;
        ZoneBcd z = currentEmp.zone();
        String titleHead = "Zone " + z.getDisplayCode() + " • " + z.getNomCourt();
        tipTitleLbl.setText(currentBookTitle != null ? currentBookTitle + " ➔ " + titleHead : titleHead);
        tipSubLbl.setText(currentEmp.faceName() + " • " + currentEmp.tierName() + " ➔ " + currentEmp.slotLabel());

        tipDeskBadge.getStyleClass().removeAll("desk-badge-ok", "desk-badge-around");
        tipDeskBadge.getStyleClass().add(currentEmp.visibleFromDesk() ? "desk-badge-ok" : "desk-badge-around");
        tipDeskBadge.setText(currentEmp.deskRelation());
    }

    private static double computeYawForFace(String faceKey) {
        if (faceKey == null) return -Math.PI * 0.25;
        return switch (faceKey) {
            case "droite" -> -Math.PI * 0.62;
            case "gauche" -> Math.PI * 0.35;
            case "mur" -> Math.PI * 0.42;
            case "haut" -> Math.PI * 0.85;
            case "bas" -> -0.18;
            default -> -Math.PI * 0.25;
        };
    }

    // ------------------------------------------------------------------------
    // INTERACTIONS SOURIS
    // ------------------------------------------------------------------------

    private void setupCanvasInteractions() {
        canvas.setOnMousePressed(e -> {
            cancelGuidedTimers();
            dragging = true;
            dragStartX = e.getX();
            dragStartY = e.getY();
            canvas.setCursor(Cursor.CLOSED_HAND);
        });

        canvas.setOnMouseDragged(e -> {
            if (!dragging || viewerMode == ViewerMode.PLAN_2D || guidedStep == 3) return;
            double dx = e.getX() - dragStartX;
            double dy = e.getY() - dragStartY;
            dragStartX = e.getX();
            dragStartY = e.getY();

            targetYaw += dx * 0.008;
            targetPitch = Math.max(0.18, Math.min(Math.PI * 0.46, targetPitch + dy * 0.006));
            yaw = targetYaw;
            pitch = targetPitch;
        });

        canvas.setOnMouseReleased(e -> {
            dragging = false;
            canvas.setCursor(Cursor.DEFAULT);
        });

        canvas.setOnScroll(e -> {
            if (viewerMode == ViewerMode.PLAN_2D || guidedStep == 3) return;
            cancelGuidedTimers();
            double f = e.getDeltaY() < 0 ? 0.92 : 1.08;
            targetZoom = Math.max(0.65, Math.min(2.5, targetZoom * f));
            zoom = targetZoom;
        });

        canvas.setOnMouseClicked(e -> {
            if (!e.isStillSincePress() || canvas.getWidth() <= 0) return;
            if (e.getClickCount() >= 2) {
                cancelGuidedTimers();
                MainApp.openFullPlan3D();
                return;
            }
            if (guidedStep == 3 && viewerMode != ViewerMode.PLAN_2D) return;
            ZoneBcd hit = pickZone(e.getX(), e.getY());
            if (hit != null && hit.hasNumero()) {
                SoundService.playSuccess();
                guideToEmplacement(planService.defaultEmplacementForZone(hit), null);
            }
        });
    }

    private ZoneBcd pickZone(double mx, double my) {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        ZoneBcd best = null;
        double bestDist = Double.MAX_VALUE;

        for (ZoneBcd z : planService.getAllZones()) {
            if (!z.hasNumero()) continue;
            if (viewerMode == ViewerMode.PLAN_2D) {
                double pad = 28;
                double sc = Math.min((w - pad * 2) / PlanBcdService.ROOM_WIDTH, (h - pad * 2 - 48) / PlanBcdService.ROOM_DEPTH);
                double ox = (w - PlanBcdService.ROOM_WIDTH * sc) / 2.0;
                double oy = (h - PlanBcdService.ROOM_DEPTH * sc) / 2.0 + 24;
                double cx = ox + z.getCenterX() * sc;
                double cy = oy + z.getCenterZ() * sc;
                double d = Math.hypot(mx - cx, my - cy);
                if (d < Math.max(z.getWidth(), z.getDepth()) * sc * 0.65 && d < bestDist) {
                    bestDist = d;
                    best = z;
                }
            } else {
                Pt3 p = project(z.getCenterX(), z.getCenterZ(), z.getHauteur() / 2.0, w, h);
                double d = Math.hypot(mx - p.sx(), my - p.sy());
                if (d < 34 * zoom && d < bestDist) {
                    bestDist = d;
                    best = z;
                }
            }
        }
        return best;
    }

    // ------------------------------------------------------------------------
    // BOUCLE DE RENDU 2D & 3D CHALEUREUX
    // ------------------------------------------------------------------------

    private void startRenderLoop() {
        renderTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (lastTickNanos == 0L) lastTickNanos = now;
                double dt = Math.min(0.05, (now - lastTickNanos) / 1e9);
                lastTickNanos = now;
                animPhase += dt * 4.0;

                if (!dragging) {
                    yaw += (targetYaw - yaw) * 0.12;
                    pitch += (targetPitch - pitch) * 0.12;
                    zoom += (targetZoom - zoom) * 0.12;
                    focusCenterX += (targetFocusX - focusCenterX) * 0.12;
                    focusCenterZ += (targetFocusZ - focusCenterZ) * 0.12;
                }
                renderFrame();
            }
        };
        renderTimer.start();
    }

    private void renderFrame() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w < 40 || h < 40) return;

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);
        gc.setFill(Color.web("#F5F2EB"));
        gc.fillRect(0, 0, w, h);

        if (viewerMode == ViewerMode.PLAN_2D) {
            if (guidedStep == 3) {
                renderShelfFrontElevation(gc, w, h);
            } else {
                render2dPlan(gc, w, h);
            }
            return;
        }

        if (guidedStep == 3) {
            renderShelfFrontElevation(gc, w, h);
        } else {
            render3dScene(gc, w, h);
        }
    }

    // --- MODE 3D ISOMÉTRIQUE ARCHITECTURAL (ÉTAPES 1 & 2) ---
    private void render3dScene(GraphicsContext gc, double w, double h) {
        double rw = PlanBcdService.ROOM_WIDTH;
        double rd = PlanBcdService.ROOM_DEPTH;

        // 1. Fond studio dégradé radial chaleureux
        RadialGradient studioBg = new RadialGradient(
                0, 0, w * 0.5, h * 0.45, Math.max(w, h) * 0.72, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#FDFBF7")),
                new Stop(1.0, Color.web("#EAE2D3"))
        );
        gc.setFill(studioBg);
        gc.fillRect(0, 0, w, h);

        // 2. Ombre portée douce sous l'ensemble du socle de la salle
        Pt3 sh0 = project(0.18, -0.14, -0.24, w, h);
        Pt3 sh1 = project(rw + 0.22, -0.14, -0.24, w, h);
        Pt3 sh2 = project(rw + 0.22, rd + 0.16, -0.24, w, h);
        Pt3 sh3 = project(0.18, rd + 0.16, -0.24, w, h);
        drawQuad3D(gc, sh0, sh1, sh2, sh3, Color.rgb(31, 27, 22, 0.12), null, 0);

        // 3. Socle architectural 3D de la pièce (épaisseur h = -0.20 .. 0)
        drawBox(gc, -0.16, rw + 0.16, -0.16, rd + 0.16, -0.20, 0.0,
                Color.web("#D6C9B4"), Color.web("#B3A289"), 0.8, w, h);

        // 4. Sol parquet chêne clair + lames
        Pt3 f0 = project(0, 0, 0, w, h);
        Pt3 f1 = project(rw, 0, 0, w, h);
        Pt3 f2 = project(rw, rd, 0, w, h);
        Pt3 f3 = project(0, rd, 0, w, h);
        drawQuad3D(gc, f0, f1, f2, f3, Color.web("#E7D9C1"), Color.web("#C8B9A2"), 1.2);

        gc.setStroke(Color.rgb(120, 95, 65, 0.13));
        gc.setLineWidth(1.0);
        for (double x = 0.5; x < rw; x += 0.5) {
            Pt3 a = project(x, 0, 0.002, w, h);
            Pt3 b = project(x, rd, 0.002, w, h);
            gc.strokeLine(a.sx(), a.sy(), b.sx(), b.sy());
        }
        for (double z = 1.0; z < rd; z += 1.0) {
            for (int seg = 0; seg < 9; seg++) {
                double sx0 = seg + (Math.round(z) % 2 == 0 ? 0.0 : 0.5);
                if (sx0 >= rw) continue;
                double sx1 = Math.min(rw, sx0 + 0.5);
                Pt3 a = project(sx0, z, 0.002, w, h);
                Pt3 b = project(sx1, z, 0.002, w, h);
                gc.strokeLine(a.sx(), a.sy(), b.sx(), b.sy());
            }
        }

        // Lumière douce venant des grandes fenêtres Sud
        Pt3 sun0 = project(0.6, 5.6, 0.004, w, h);
        Pt3 sun1 = project(8.4, 5.6, 0.004, w, h);
        Pt3 sun2 = project(8.4, 7.45, 0.004, w, h);
        Pt3 sun3 = project(0.6, 7.45, 0.004, w, h);
        drawQuad3D(gc, sun0, sun1, sun2, sun3, Color.web("#FEF3C7", 0.24), null, 0);

        // Paillasson d'accueil porte d'entrée
        Pt3 m0 = project(0.85, 0.08, 0.008, w, h);
        Pt3 m1 = project(1.95, 0.08, 0.008, w, h);
        Pt3 m2 = project(1.95, 0.85, 0.008, w, h);
        Pt3 m3 = project(0.85, 0.85, 0.008, w, h);
        drawQuad3D(gc, m0, m1, m2, m3, Color.web("#2563EB"), Color.web("#93C5FD"), 1.2);

        // Tapis bleu coin lecture (avec bordure claire)
        Pt3 r0 = project(6.5, 5.6, 0.008, w, h);
        Pt3 r1 = project(8.1, 5.6, 0.008, w, h);
        Pt3 r2 = project(8.1, 7.3, 0.008, w, h);
        Pt3 r3 = project(6.5, 7.3, 0.008, w, h);
        drawQuad3D(gc, r0, r1, r2, r3, Color.web("#38BDF8", 0.65), Color.web("#BAE6FD"), 1.6);

        // 5. Murs en coupe intelligents (seuls les murs à l'arrière-plan sont dessinés)
        drawCutawayWalls(gc, w, h);

        // 6. Trajet animé au sol dès l'étape 2 (sous le mobilier pour une belle intégration)
        ZoneBcd targetZone = currentEmp != null ? currentEmp.zone() : null;
        if (targetZone != null && guidedStep == 2) {
            drawStep2FloorPath3D(gc, targetZone, currentEmp, w, h);
        }

        // 7. Tri du mobilier du plus loin au plus proche
        List<ZoneBcd> sorted = new ArrayList<>(planService.getAllZones());
        sorted.sort(Comparator.comparingDouble(z -> project(z.getCenterX(), z.getCenterZ(), 0, w, h).depth()));

        for (ZoneBcd z : sorted) {
            boolean isTarget = targetZone != null && z.getId().equals(targetZone.getId());
            if (!isTarget && z.hasNumero()) {
                gc.setGlobalAlpha(0.68);
            } else {
                gc.setGlobalAlpha(1.0);
            }
            drawFurniture3D(gc, z, isTarget, w, h);
        }
        gc.setGlobalAlpha(1.0);

        // 8. Surbrillance dédiée selon l'étape
        if (targetZone != null) {
            if (guidedStep == 1) {
                drawStep1WholeHighlight3D(gc, targetZone, w, h);
            } else if (guidedStep == 2) {
                drawStep2FaceHighlight3D(gc, targetZone, currentEmp.faceKey(), w, h);
            }
        }

        // 9. Numéros flottants 1..11 + repère "VOUS ÊTES ICI"
        for (ZoneBcd z : sorted) {
            if ("m-bureau".equals(z.getId())) {
                Pt3 deskTop = project(z.getCenterX(), z.getCenterZ(), z.getHauteur() + 0.62, w, h);
                gc.setFill(Color.web("#0284C7"));
                gc.fillRoundRect(deskTop.sx() - 48, deskTop.sy() - 11, 96, 20, 10, 10);
                gc.setStroke(Color.WHITE);
                gc.setLineWidth(1.2);
                gc.strokeRoundRect(deskTop.sx() - 48, deskTop.sy() - 11, 96, 20, 10, 10);
                gc.setFill(Color.WHITE);
                gc.setFont(Font.font("System", FontWeight.BOLD, 9.5));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.fillText("💻 VOUS ÊTES ICI", deskTop.sx(), deskTop.sy() + 3);
            }
            if (z.hasNumero()) {
                boolean isTarget = targetZone != null && z.getId().equals(targetZone.getId());
                Pt3 pin = project(z.getCenterX(), z.getCenterZ(), z.getHauteur() + 0.34, w, h);
                double r = isTarget ? 12.5 : 9.5;
                gc.setFill(Color.rgb(31, 27, 22, 0.20));
                gc.fillOval(pin.sx() - r + 1.5, pin.sy() - r + 2.0, r * 2, r * 2);
                gc.setFill(isTarget ? Color.web("#D49B28") : Color.WHITE);
                gc.fillOval(pin.sx() - r, pin.sy() - r, r * 2, r * 2);
                gc.setStroke(isTarget ? Color.web("#8C610E") : Color.web("#D49B28"));
                gc.setLineWidth(2);
                gc.strokeOval(pin.sx() - r, pin.sy() - r, r * 2, r * 2);
                String code = z.getDisplayCode();
                gc.setFill(isTarget ? Color.WHITE : Color.web("#1F1B16"));
                gc.setFont(Font.font("System", FontWeight.EXTRA_BOLD,
                        code.length() > 1 ? (isTarget ? 9.5 : 8.5) : (isTarget ? 11 : 9.5)));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.fillText(code, pin.sx(), pin.sy() + 3.5);
            }
        }
    }

    private void drawCutawayWalls(GraphicsContext gc, double w, double h) {
        double rw = PlanBcdService.ROOM_WIDTH;
        double rd = PlanBcdService.ROOM_DEPTH;
        double camX = Math.sin(yaw) * Math.sin(pitch);
        double camZ = Math.cos(yaw) * Math.sin(pitch);
        double wallH = 2.02;

        // Mur Nord (z = 0) : porte d'entrée + verrière jaune couloir
        if (camZ > -0.18) {
            // Segment gauche autour de la porte
            drawBox(gc, -0.16, 0.80, -0.16, 0.0, 0, wallH, Color.web("#F2EDE3"), Color.web("#D7CEC0"), 0.8, w, h);
            // Porte bois entrée (x = 0.80 .. 2.00)
            drawBox(gc, 0.80, 2.00, -0.12, -0.02, 0, 1.94, Color.web("#C68B59"), Color.web("#9A653A"), 0.8, w, h);
            Pt3 handle = project(1.82, 0.01, 0.96, w, h);
            gc.setFill(Color.web("#FDE047"));
            gc.fillOval(handle.sx() - 2.5, handle.sy() - 2.5, 5, 5);
            // Soubassement + poteaux verrière jaune (x = 2.00 .. 9.00)
            drawBox(gc, 2.00, rw + 0.16, -0.16, 0.0, 0, 0.84, Color.web("#EFEAE0"), Color.web("#D7CEC0"), 0.8, w, h);
            drawBox(gc, 2.00, rw + 0.16, -0.16, 0.0, 1.88, wallH, Color.web("#F59E0B"), Color.web("#D97706"), 0.8, w, h);
            for (double mx = 2.05; mx <= rw; mx += 1.15) {
                drawBox(gc, mx, Math.min(rw, mx + 0.07), -0.14, 0.0, 0.84, 1.88, Color.web("#F59E0B"), Color.web("#D97706"), 0.6, w, h);
            }
            // Vitrage verrière translucide
            Pt3 g0 = project(2.07, -0.04, 0.84, w, h);
            Pt3 g1 = project(rw, -0.04, 0.84, w, h);
            Pt3 g2 = project(rw, -0.04, 1.88, w, h);
            Pt3 g3 = project(2.07, -0.04, 1.88, w, h);
            drawQuad3D(gc, g0, g1, g2, g3, Color.web("#BAE6FD", 0.34), Color.web("#93C5FD", 0.55), 1.0);
        }

        // Mur Ouest (x = 0)
        if (camX > -0.18) {
            drawBox(gc, -0.16, 0.0, 0.0, rd, 0, wallH, Color.web("#F2EDE3"), Color.web("#D7CEC0"), 0.8, w, h);
            drawBox(gc, 0.0, 0.04, 0.0, rd, 0, 0.14, Color.web("#C8B9A2"), Color.web("#B3A289"), 0.4, w, h);
        }

        // Mur Est (x = 9.0) — porte le grand linéaire mural 3
        if (camX < 0.18) {
            drawBox(gc, rw, rw + 0.16, 0.0, rd, 0, wallH, Color.web("#EAE4D7"), Color.web("#CFC4B2"), 0.8, w, h);
            drawBox(gc, rw - 0.04, rw, 0.0, rd, 0, 0.14, Color.web("#C8B9A2"), Color.web("#B3A289"), 0.4, w, h);
        }

        // Mur Sud (z = 7.5) : allège basse + grandes fenêtres extérieures
        if (camZ < 0.18) {
            drawBox(gc, -0.16, rw + 0.16, rd, rd + 0.16, 0, 0.72, Color.web("#EFEAE0"), Color.web("#D7CEC0"), 0.8, w, h);
            Pt3 s0 = project(0.0, rd + 0.04, 0.72, w, h);
            Pt3 s1 = project(rw, rd + 0.04, 0.72, w, h);
            Pt3 s2 = project(rw, rd + 0.04, 1.88, w, h);
            Pt3 s3 = project(0.0, rd + 0.04, 1.88, w, h);
            drawQuad3D(gc, s0, s1, s2, s3, Color.web("#7DD3FC", 0.38), Color.web("#E2E8F0", 0.85), 1.2);
            for (double mx = 1.5; mx < rw; mx += 1.5) {
                drawBox(gc, mx, mx + 0.07, rd, rd + 0.12, 0.72, 1.88, Color.WHITE, Color.web("#CBD5E1"), 0.5, w, h);
            }
        }
    }

    private void drawFurniture3D(GraphicsContext gc, ZoneBcd z, boolean isTarget, double w, double h) {
        // Ombre portée au sol
        Pt3 s0 = project(z.getX1() + 0.08, z.getZ1() - 0.06, 0.009, w, h);
        Pt3 s1 = project(z.getX2() + 0.11, z.getZ1() - 0.06, 0.009, w, h);
        Pt3 s2 = project(z.getX2() + 0.11, z.getZ2() - 0.03, 0.009, w, h);
        Pt3 s3 = project(z.getX1() + 0.08, z.getZ2() - 0.03, 0.009, w, h);
        drawQuad3D(gc, s0, s1, s2, s3, Color.rgb(31, 27, 22, isTarget ? 0.22 : 0.14), null, 0);

        if (z.getCategorie() == CategorieMobilier.SHELF) {
            drawShelfDetailed3D(gc, z, isTarget, w, h);
        } else if (z.getCategorie() == CategorieMobilier.BIN) {
            drawBinDetailed3D(gc, z, isTarget, w, h);
        } else if ("m-bureau".equals(z.getId())) {
            drawDeskPcDetailed3D(gc, z, w, h);
        } else if ("m-table".equals(z.getId())) {
            drawWorkTableDetailed3D(gc, z, w, h);
        } else if ("m-chaises".equals(z.getId())) {
            drawChairsDetailed3D(gc, z, w, h);
        } else if ("m-canape".equals(z.getId())) {
            drawSofaDetailed3D(gc, z, w, h);
        } else if ("m-poufs".equals(z.getId())) {
            drawPoufsDetailed3D(gc, z, w, h);
        } else {
            drawBox(gc, z.getX1(), z.getX2(), z.getZ1(), z.getZ2(), 0, z.getHauteur(),
                    Color.web("#F59E0B"), Color.web("#D97706"), 1.0, w, h);
        }
    }

    private void drawShelfDetailed3D(GraphicsContext gc, ZoneBcd z, boolean isTarget, double w, double h) {
        boolean isGreen = z.getStyle3d().contains("green");
        Color frameTop = isGreen ? Color.web("#34D399") : Color.web("#FBBF24");
        Color frameSide = isGreen ? Color.web("#059669") : Color.web("#D97706");
        Color edgeStroke = (isTarget && guidedStep == 1) ? Color.web("#FDE047") : Color.rgb(31, 27, 22, 0.28);
        double sw = (isTarget && guidedStep == 1) ? 1.5 : 0.8;

        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2(), H = z.getHauteur();
        boolean horiz = z.getWidth() >= z.getDepth();

        // Socle bas + panneau central beige + montant haut
        drawBox(gc, x1, x2, z1, z2, 0, 0.10, Color.web("#E2DBD0"), Color.web("#94A3B8"), sw, w, h);
        if (horiz) {
            drawBox(gc, x1 + 0.05, x2 - 0.05, z1 + 0.06, z2 - 0.06, 0.10, H - 0.05,
                    Color.web("#EFEAE0"), Color.web("#CFC6B8"), 0.5, w, h);
            drawBox(gc, x1, x1 + 0.06, z1, z2, 0.10, H - 0.05, frameTop, frameSide, sw, w, h);
            drawBox(gc, x2 - 0.06, x2, z1, z2, 0.10, H - 0.05, frameTop, frameSide, sw, w, h);
        } else {
            drawBox(gc, x1 + 0.06, x2 - 0.06, z1 + 0.05, z2 - 0.05, 0.10, H - 0.05,
                    Color.web("#EFEAE0"), Color.web("#CFC6B8"), 0.5, w, h);
            drawBox(gc, x1, x2, z1, z1 + 0.06, 0.10, H - 0.05, frameTop, frameSide, sw, w, h);
            drawBox(gc, x1, x2, z2 - 0.06, z2, 0.10, H - 0.05, frameTop, frameSide, sw, w, h);
        }

        // 3 tablettes grises + dos de livres 3D sur les faces visibles
        double camX = Math.sin(yaw) * Math.sin(pitch);
        double camZ = Math.cos(yaw) * Math.sin(pitch);
        int tiers = 3;
        for (int t = 0; t < tiers; t++) {
            double shelfY = 0.14 + t * ((H - 0.24) / tiers);
            drawBox(gc, x1 + 0.03, x2 - 0.03, z1 + 0.03, z2 - 0.03, shelfY, shelfY + 0.035,
                    Color.web("#F1F5F9"), Color.web("#CBD5E1"), 0.4, w, h);

            double bookBaseY = shelfY + 0.035;
            if (horiz) {
                int count = Math.min(18, Math.max(8, (int) (z.getWidth() * 8)));
                double span = (x2 - x1 - 0.16) / count;
                if (camZ > 0) {
                    drawShelfRowBooks(gc, x1 + 0.08, z2 - 0.015, span, 0, count, bookBaseY, t, z.getNumero(), true, w, h);
                }
                if (camZ < 0) {
                    drawShelfRowBooks(gc, x1 + 0.08, z1 + 0.015, span, 0, count, bookBaseY, t + 1, z.getNumero(), true, w, h);
                }
            } else {
                int count = Math.min(24, Math.max(8, (int) (z.getDepth() * 7)));
                double span = (z2 - z1 - 0.16) / count;
                boolean isWallMur = z.getStyle3d().contains("wall");
                if (!isWallMur && camX > 0) {
                    drawShelfRowBooks(gc, x2 - 0.015, z1 + 0.08, 0, span, count, bookBaseY, t, z.getNumero(), false, w, h);
                }
                if (camX < 0) {
                    drawShelfRowBooks(gc, x1 + 0.015, z1 + 0.08, 0, span, count, bookBaseY, t + 1, z.getNumero(), false, w, h);
                }
            }
        }

        // Chapeau haut du meuble
        drawBox(gc, x1, x2, z1, z2, H - 0.06, H, frameTop, frameSide, sw, w, h);
        if (isTarget && guidedStep == 1) {
            Pt3 t0 = project(x1, z1, H + 0.005, w, h);
            Pt3 t1 = project(x2, z1, H + 0.005, w, h);
            Pt3 t2 = project(x2, z2, H + 0.005, w, h);
            Pt3 t3 = project(x1, z2, H + 0.005, w, h);
            drawQuad3D(gc, t0, t1, t2, t3, Color.web("#FDE047", 0.28), edgeStroke, 2.0);
        }
    }

    private void drawShelfRowBooks(GraphicsContext gc, double startX, double startZ, double stepX, double stepZ,
                                   int count, double baseY, int tierIdx, Integer zoneNum, boolean alongX,
                                   double w, double h) {
        int seed = (zoneNum != null ? zoneNum * 7 : 13) + tierIdx * 11;
        for (int i = 0; i < count; i++) {
            double bh = 0.17 + ((seed + i * 5) % 4) * 0.026;
            Color col = BOOK_PALETTE[(seed + i * 3) % BOOK_PALETTE.length];
            double bx0 = startX + i * stepX;
            double bz0 = startZ + i * stepZ;
            double bx1 = alongX ? bx0 + stepX * 0.86 : bx0;
            double bz1 = alongX ? bz0 : bz0 + stepZ * 0.86;

            Pt3 p0 = project(bx0, bz0, baseY, w, h);
            Pt3 p1 = project(bx1, bz1, baseY, w, h);
            Pt3 p2 = project(bx1, bz1, baseY + bh, w, h);
            Pt3 p3 = project(bx0, bz0, baseY + bh, w, h);
            drawQuad3D(gc, p0, p1, p2, p3, col, Color.rgb(31, 27, 22, 0.25), 0.55);
        }
    }

    private void drawBinDetailed3D(GraphicsContext gc, ZoneBcd z, boolean isTarget, double w, double h) {
        boolean isWood = z.getStyle3d().contains("wood");
        boolean isGreen = z.getStyle3d().contains("green");
        boolean isWhite = z.getStyle3d().contains("white");

        Color bodyTop = isWood ? Color.web("#E2B070") : (isGreen ? Color.web("#34D399") : (isWhite ? Color.web("#F8FAFC") : Color.web("#FBBF24")));
        Color bodySide = isWood ? Color.web("#B47932") : (isGreen ? Color.web("#059669") : (isWhite ? Color.web("#CBD5E1") : Color.web("#D97706")));
        double sw = isTarget ? 1.3 : 0.75;

        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2(), H = z.getHauteur();

        // Petits pieds / roulettes + caisse ouverte
        drawBox(gc, x1 + 0.04, x2 - 0.04, z1 + 0.04, z2 - 0.04, 0, 0.14, Color.web("#94A3B8"), Color.web("#64748B"), 0.5, w, h);
        drawBox(gc, x1, x2, z1, z2, 0.14, H, bodyTop, bodySide, sw, w, h);

        // Intérieur sombre du bac + couvertures de livres qui dépassent
        Pt3 in0 = project(x1 + 0.07, z1 + 0.07, H + 0.004, w, h);
        Pt3 in1 = project(x2 - 0.07, z1 + 0.07, H + 0.004, w, h);
        Pt3 in2 = project(x2 - 0.07, z2 - 0.07, H + 0.004, w, h);
        Pt3 in3 = project(x1 + 0.07, z2 - 0.07, H + 0.004, w, h);
        drawQuad3D(gc, in0, in1, in2, in3, Color.web("#475569", 0.35), Color.rgb(31, 27, 22, 0.25), 0.7);

        int cols = Math.max(2, (int) Math.round(z.getWidth() / 0.35));
        int rows = Math.max(2, (int) Math.round(z.getDepth() / 0.35));
        double cwSpan = (z.getWidth() - 0.18) / cols;
        double cdSpan = (z.getDepth() - 0.18) / rows;
        int idx = z.getNumero() != null ? z.getNumero() : 1;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double bx = x1 + 0.09 + c * cwSpan;
                double bz = z1 + 0.09 + r * cdSpan;
                Color bkCol = BOOK_PALETTE[(idx + r * 3 + c) % BOOK_PALETTE.length];
                drawBox(gc, bx, bx + cwSpan * 0.82, bz, bz + cdSpan * 0.72,
                        H - 0.02, H + 0.09 + ((r + c) % 2) * 0.03, bkCol, shade(bkCol, -0.18), 0.45, w, h);
            }
        }
    }

    private void drawDeskPcDetailed3D(GraphicsContext gc, ZoneBcd z, double w, double h) {
        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2();
        // Caissons jaunes + plateau bois clair
        drawBox(gc, x1 + 0.04, x2 - 0.04, z1 + 0.04, z1 + 0.42, 0, 0.71, Color.web("#FBBF24"), Color.web("#D97706"), 0.7, w, h);
        drawBox(gc, x1 + 0.04, x2 - 0.04, z2 - 0.42, z2 - 0.04, 0, 0.71, Color.web("#FBBF24"), Color.web("#D97706"), 0.7, w, h);
        drawBox(gc, x1, x2, z1, z2, 0.71, 0.76, Color.web("#FAF6ED"), Color.web("#D7CEC0"), 0.9, w, h);

        // Écran PC BCD + clavier sur le bureau
        double mx = x1 + 0.25, mz = z.getCenterZ() - 0.24;
        drawBox(gc, mx + 0.08, mx + 0.20, mz + 0.18, mz + 0.30, 0.76, 0.86, Color.web("#475569"), Color.web("#1E293B"), 0.6, w, h);
        drawBox(gc, mx, mx + 0.09, mz, mz + 0.48, 0.85, 1.18, Color.web("#334155"), Color.web("#0F172A"), 0.7, w, h);
        Pt3 scr0 = project(mx + 0.095, mz + 0.04, 0.88, w, h);
        Pt3 scr1 = project(mx + 0.095, mz + 0.44, 0.88, w, h);
        Pt3 scr2 = project(mx + 0.095, mz + 0.44, 1.15, w, h);
        Pt3 scr3 = project(mx + 0.095, mz + 0.04, 1.15, w, h);
        drawQuad3D(gc, scr0, scr1, scr2, scr3, Color.web("#38BDF8"), Color.web("#E0F2FE"), 0.8);
        drawBox(gc, mx + 0.22, mx + 0.38, mz + 0.08, mz + 0.40, 0.76, 0.785, Color.web("#334155"), Color.web("#1E293B"), 0.5, w, h);
    }

    private void drawWorkTableDetailed3D(GraphicsContext gc, ZoneBcd z, double w, double h) {
        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2();
        // 4 pieds jaunes + caisses de tri dessous + grand plateau gris clair
        double[][] legs = {{x1 + 0.05, z1 + 0.05}, {x2 - 0.13, z1 + 0.05}, {x1 + 0.05, z2 - 0.13}, {x2 - 0.13, z2 - 0.13}};
        for (double[] leg : legs) {
            drawBox(gc, leg[0], leg[0] + 0.08, leg[1], leg[1] + 0.08, 0, 0.70, Color.web("#FBBF24"), Color.web("#D97706"), 0.6, w, h);
        }
        drawBox(gc, x1 + 0.18, x2 - 0.18, z1 + 0.25, z.getCenterZ() - 0.06, 0.04, 0.34,
                Color.web("#E0F2FE", 0.75), Color.web("#93C5FD", 0.75), 0.7, w, h);
        drawBox(gc, x1 + 0.18, x2 - 0.18, z.getCenterZ() + 0.06, z2 - 0.25, 0.04, 0.34,
                Color.web("#E0F2FE", 0.75), Color.web("#93C5FD", 0.75), 0.7, w, h);
        drawBox(gc, x1, x2, z1, z2, 0.70, 0.75, Color.web("#F8FAFC"), Color.web("#CBD5E1"), 0.9, w, h);
    }

    private void drawChairsDetailed3D(GraphicsContext gc, ZoneBcd z, double w, double h) {
        Color[] seatColors = {Color.web("#10B981"), Color.web("#38BDF8"), Color.web("#38BDF8")};
        double span = z.getWidth() / 3.0;
        for (int i = 0; i < 3; i++) {
            double cx1 = z.getX1() + i * span + 0.06;
            double cx2 = z.getX1() + (i + 1) * span - 0.06;
            Color col = seatColors[i];
            drawBox(gc, cx1 + 0.04, cx2 - 0.04, z.getZ1() + 0.04, z.getZ2() - 0.04, 0, 0.42,
                    Color.web("#E2E8F0"), Color.web("#94A3B8"), 0.5, w, h);
            drawBox(gc, cx1, cx2, z.getZ1(), z.getZ2(), 0.42, 0.47, shade(col, 0.18), col, 0.7, w, h);
            drawBox(gc, cx1, cx2, z.getZ1(), z.getZ1() + 0.08, 0.47, 0.80, shade(col, 0.12), shade(col, -0.08), 0.7, w, h);
        }
    }

    private void drawSofaDetailed3D(GraphicsContext gc, ZoneBcd z, double w, double h) {
        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2();
        Color top = Color.web("#1E5139");
        Color side = Color.web("#143B28");
        drawBox(gc, x1, x2, z1, z2, 0, 0.40, top, side, 0.8, w, h);
        drawBox(gc, x1, x2, z1, z1 + 0.18, 0.40, 0.76, shade(top, 0.12), side, 0.8, w, h);
        drawBox(gc, x1, x1 + 0.13, z1 + 0.18, z2, 0.40, 0.58, top, side, 0.7, w, h);
        drawBox(gc, x2 - 0.13, x2, z1 + 0.18, z2, 0.40, 0.58, top, side, 0.7, w, h);
    }

    private void drawPoufsDetailed3D(GraphicsContext gc, ZoneBcd z, double w, double h) {
        Color[] cols = {Color.web("#84CC16"), Color.web("#A3E635"), Color.web("#65A30D")};
        double[][] pos = {
                {z.getX1() + 0.08, z.getZ1() + 0.06},
                {z.getX1() + 0.62, z.getZ1() + 0.10},
                {z.getX1() + 0.36, z.getZ1() + 0.38}
        };
        for (int i = 0; i < pos.length; i++) {
            double px = pos[i][0], pz = pos[i][1];
            drawBox(gc, px, px + 0.42, pz, pz + 0.36, 0.02, 0.38, shade(cols[i], 0.16), cols[i], 0.8, w, h);
        }
    }

    private void drawStep1WholeHighlight3D(GraphicsContext gc, ZoneBcd z, double w, double h) {
        double pulse = Math.sin(animPhase * 1.4) * 0.5 + 0.5;
        double pad = 0.16 + pulse * 0.05;
        Pt3 f0 = project(z.getX1() - pad, z.getZ1() - pad, 0.015, w, h);
        Pt3 f1 = project(z.getX2() + pad, z.getZ1() - pad, 0.015, w, h);
        Pt3 f2 = project(z.getX2() + pad, z.getZ2() + pad, 0.015, w, h);
        Pt3 f3 = project(z.getX1() - pad, z.getZ2() + pad, 0.015, w, h);
        drawQuad3D(gc, f0, f1, f2, f3, Color.web("#FDE047", 0.25 + 0.15 * pulse), Color.web("#D49B28"), 2.4);

        // Contour lumineux filaire autour du meuble sans l'opacifier
        Pt3 t0 = project(z.getX1() - 0.04, z.getZ1() - 0.04, z.getHauteur() + 0.04, w, h);
        Pt3 t1 = project(z.getX2() + 0.04, z.getZ1() - 0.04, z.getHauteur() + 0.04, w, h);
        Pt3 t2 = project(z.getX2() + 0.04, z.getZ2() + 0.04, z.getHauteur() + 0.04, w, h);
        Pt3 t3 = project(z.getX1() - 0.04, z.getZ2() + 0.04, z.getHauteur() + 0.04, w, h);
        drawQuad3D(gc, t0, t1, t2, t3, null, Color.web("#FDE047"), 2.6);

        // Balise anneau au-dessus du meuble
        double hover = z.getHauteur() + 0.58 + Math.sin(animPhase * 1.6) * 0.08;
        Pt3 c = project(z.getCenterX(), z.getCenterZ(), hover, w, h);
        double rx = (18 + Math.sin(animPhase * 1.5) * 3) * zoom;
        double ry = rx * 0.52;
        gc.setStroke(Color.web("#F59E0B"));
        gc.setLineWidth(3.0);
        gc.strokeOval(c.sx() - rx, c.sy() - ry, rx * 2, ry * 2);
    }

    private void drawStep2FloorPath3D(GraphicsContext gc, ZoneBcd z, EmplacementLivre emp, double w, double h) {
        double deskX = 1.65;
        double deskZ = 3.5;
        String fk = emp.faceKey();
        double endX = z.getCenterX();
        double endZ = z.getCenterZ();
        if ("droite".equals(fk)) {
            endX = z.getX2() + 0.42;
        } else if ("gauche".equals(fk) || "mur".equals(fk)) {
            endX = z.getX1() - 0.42;
        } else if ("haut".equals(fk)) {
            endZ = z.getZ1() - 0.42;
        } else if ("bas".equals(fk)) {
            endZ = z.getZ2() + 0.42;
        } else {
            endX = z.getX1() - 0.42;
        }

        List<Pt3> pts = new ArrayList<>();
        pts.add(project(deskX, deskZ, 0.025, w, h));
        if (!emp.visibleFromDesk() && ("droite".equals(fk) || "gauche".equals(fk))) {
            double midZ = (z.getZ2() < 3.5) ? z.getZ2() + 0.45 : z.getZ1() - 0.45;
            pts.add(project(z.getCenterX(), midZ, 0.025, w, h));
        }
        pts.add(project(endX, endZ, 0.025, w, h));

        gc.save();
        gc.setStroke(Color.web("#10B981"));
        gc.setLineWidth(3.2);
        gc.setLineDashes(9, 7);
        gc.setLineDashOffset(-animPhase * 4.5);
        for (int i = 0; i < pts.size() - 1; i++) {
            gc.strokeLine(pts.get(i).sx(), pts.get(i).sy(), pts.get(i + 1).sx(), pts.get(i + 1).sy());
        }
        gc.restore();
    }

    private void drawStep2FaceHighlight3D(GraphicsContext gc, ZoneBcd z, String faceKey, double w, double h) {
        double pulse = 0.44 + 0.22 * (Math.sin(animPhase * 1.5) * 0.5 + 0.5);
        double H = z.getHauteur();
        double nx = 0, nz = 0;

        Pt3 p0, p1, p2, p3;
        if ("droite".equals(faceKey)) {
            nx = 1;
            p0 = project(z.getX2() + 0.03, z.getZ1(), 0.06, w, h);
            p1 = project(z.getX2() + 0.03, z.getZ2(), 0.06, w, h);
            p2 = project(z.getX2() + 0.03, z.getZ2(), H, w, h);
            p3 = project(z.getX2() + 0.03, z.getZ1(), H, w, h);
        } else if ("gauche".equals(faceKey) || "mur".equals(faceKey)) {
            nx = -1;
            p0 = project(z.getX1() - 0.03, z.getZ1(), 0.06, w, h);
            p1 = project(z.getX1() - 0.03, z.getZ2(), 0.06, w, h);
            p2 = project(z.getX1() - 0.03, z.getZ2(), H, w, h);
            p3 = project(z.getX1() - 0.03, z.getZ1(), H, w, h);
        } else if ("haut".equals(faceKey)) {
            nz = -1;
            p0 = project(z.getX1(), z.getZ1() - 0.03, 0.06, w, h);
            p1 = project(z.getX2(), z.getZ1() - 0.03, 0.06, w, h);
            p2 = project(z.getX2(), z.getZ1() - 0.03, H, w, h);
            p3 = project(z.getX1(), z.getZ1() - 0.03, H, w, h);
        } else {
            nz = 1;
            p0 = project(z.getX1(), z.getZ2() + 0.03, 0.06, w, h);
            p1 = project(z.getX2(), z.getZ2() + 0.03, 0.06, w, h);
            p2 = project(z.getX2(), z.getZ2() + 0.03, H, w, h);
            p3 = project(z.getX1(), z.getZ2() + 0.03, H, w, h);
        }

        drawQuad3D(gc, p0, p1, p2, p3, Color.web("#10B981", pulse), Color.web("#34D399"), 2.6);

        // Flèche directionnelle 3D animée qui pointe vers la bonne face
        double slide = Math.sin(animPhase * 1.8) * 0.14;
        double targetX = (nx > 0 ? z.getX2() : (nx < 0 ? z.getX1() : z.getCenterX()));
        double targetZ = (nz > 0 ? z.getZ2() : (nz < 0 ? z.getZ1() : z.getCenterZ()));
        double fy = H * 0.62;

        Pt3 pTail = project(targetX + nx * (1.0 + slide), targetZ + nz * (1.0 + slide), fy, w, h);
        Pt3 pHead = project(targetX + nx * (0.14 + slide * 0.4), targetZ + nz * (0.14 + slide * 0.4), fy, w, h);

        gc.setStroke(Color.web("#059669"));
        gc.setLineWidth(6.5);
        gc.strokeLine(pTail.sx(), pTail.sy(), pHead.sx(), pHead.sy());
        drawArrowHead(gc, pTail.sx(), pTail.sy(), pHead.sx(), pHead.sy(), 14, Color.web("#10B981"), Color.web("#064E3B"));
    }

    // --- ÉTAPE 3 : COUPE DE FACE DÉTAILLÉE (CETTE ÉTAGÈRE, À CET ENDROIT) ---
    private void renderShelfFrontElevation(GraphicsContext gc, double w, double h) {
        if (currentEmp == null) return;
        ZoneBcd z = currentEmp.zone();
        boolean isGreen = z.getStyle3d().contains("green");
        boolean isWood = z.getStyle3d().contains("wood");

        double padX = Math.max(36, w * 0.08);
        double topY = 84; // laisse de la place sous le bandeau stepper HUD
        double bottomY = h - 42;
        double rackW = Math.max(220, w - padX * 2);
        double rackH = Math.max(150, bottomY - topY);

        // Ombre portée du caisson
        gc.setFill(Color.rgb(31, 27, 22, 0.10));
        gc.fillRoundRect(padX - 10, topY - 7, rackW + 28, rackH + 26, 16, 16);

        // Fond panneau
        gc.setFill(Color.web("#FFFFFF", 0.98));
        gc.fillRoundRect(padX - 14, topY - 12, rackW + 28, rackH + 24, 16, 16);
        gc.setStroke(Color.web("#1E5139"));
        gc.setLineWidth(2);
        gc.strokeRoundRect(padX - 14, topY - 12, rackW + 28, rackH + 24, 16, 16);

        // Cadre + fond intérieur dégradé pour donner de la profondeur
        Color frameCol = isGreen ? Color.web("#10B981") : (isWood ? Color.web("#D99B52") : Color.web("#F59E0B"));
        LinearGradient cabBg = new LinearGradient(0, topY, 0, topY + rackH, false, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web("#F3EDE0")),
                new Stop(1.0, Color.web("#E3DAC8")));
        gc.setFill(cabBg);
        gc.fillRoundRect(padX, topY, rackW, rackH, 10, 10);
        gc.setStroke(frameCol);
        gc.setLineWidth(6.5);
        gc.strokeRoundRect(padX, topY, rackW, rackH, 10, 10);

        int levels = Math.max(1, currentEmp.levels());
        int activeTier = Math.max(0, Math.min(levels - 1, currentEmp.tierIndex()));
        double tierH = (rackH - 16) / levels;

        for (int t = 0; t < levels; t++) {
            int visualRow = (levels - 1) - t; // haut en bas
            double y0 = topY + 8 + visualRow * tierH;
            double boardY = y0 + tierH - 8;
            boolean isTarget = (t == activeTier);

            // Ombre portée sous la tablette supérieure
            gc.setFill(new LinearGradient(0, y0, 0, y0 + 10, false, CycleMethod.NO_CYCLE,
                    new Stop(0.0, Color.rgb(31, 27, 22, 0.14)),
                    new Stop(1.0, Color.TRANSPARENT)));
            gc.fillRect(padX + 4, y0, rackW - 8, 10);

            if (isTarget) {
                double glow = 0.24 + 0.14 * (Math.sin(animPhase * 1.4) * 0.5 + 0.5);
                gc.setFill(Color.web("#FDE047", glow));
                gc.fillRect(padX + 5, y0 + 2, rackW - 10, tierH - 10);
            }

            // Tablette biseautée 3D
            gc.setFill(isTarget ? Color.web("#D49B28") : Color.web("#CBD5E1"));
            gc.fillRect(padX + 4, boardY, rackW - 8, 7);
            gc.setFill(isTarget ? Color.web("#FDE68A") : Color.web("#F1F5F9"));
            gc.fillRect(padX + 4, boardY, rackW - 8, 2.2);

            // Livres décoratifs détaillés avec étiquette de dos blanche
            int count = Math.max(14, (int) (rackW / 24));
            double bw = (rackW - 28) / count;
            for (int b = 0; b < count; b++) {
                double bx = padX + 14 + b * bw;
                double ratioHere = (b + 0.5) / count;
                if (isTarget && Math.abs(ratioHere - currentEmp.slotRatio()) < 0.055) {
                    continue;
                }
                double bh = Math.min(tierH - 16, tierH * (0.48 + (b % 3) * 0.12));
                double bookWReal = Math.max(8, bw - 3);
                Color bCol = BOOK_PALETTE[(b + t * 2) % BOOK_PALETTE.length];
                gc.setFill(bCol);
                gc.fillRoundRect(bx + 1, boardY - bh, bookWReal, bh, 3, 3);
                gc.setFill(Color.rgb(255, 255, 255, 0.22));
                gc.fillRect(bx + 2, boardY - bh + 1, Math.max(2, bookWReal * 0.28), bh - 2);
                gc.setFill(Color.web("#FFFDF8", 0.88));
                gc.fillRect(bx + 2.5, boardY - 12, Math.max(3, bookWReal - 3), 5);
            }

            // Numéro / étiquette d'étage à gauche
            String tierTxt = levels == 1 ? "Bac principal" : ("Rayon " + t + (t == levels - 1 ? " (Haut)" : (t == 0 ? " (Bas)" : "")));
            gc.setFill(isTarget ? Color.web("#8C610E") : Color.web("#665E53"));
            gc.setFont(Font.font("System", isTarget ? FontWeight.EXTRA_BOLD : FontWeight.BOLD, 10.5));
            gc.setTextAlign(TextAlignment.LEFT);
            gc.fillText(tierTxt, padX + 12, y0 + 16);

            // Livre fantôme + épingle + pilule à l'endroit EXACT
            if (isTarget) {
                double slotX = padX + 18 + (rackW - 36) * currentEmp.slotRatio();
                double bounce = Math.sin(animPhase * 2.0) * 5.0;
                double bookH = Math.min(tierH - 18, tierH * 0.72);
                double bookW = Math.min(26, Math.max(16, bw * 1.15));

                gc.setFill(Color.web("#FDE047", 0.70));
                gc.fillOval(slotX - bookW, boardY - 6, bookW * 2, 10);

                double liftY = boardY - bookH - 3 - Math.abs(bounce * 0.5);
                gc.setFill(Color.web("#10B981"));
                gc.fillRoundRect(slotX - bookW / 2.0, liftY, bookW, bookH, 4, 4);
                gc.setFill(Color.web("#FFFDF8", 0.90));
                gc.fillRect(slotX - bookW / 2.0 + 3, liftY + bookH - 12, bookW - 6, 5);
                gc.setStroke(Color.web("#FDE047"));
                gc.setLineWidth(2.4);
                gc.strokeRoundRect(slotX - bookW / 2.0, liftY, bookW, bookH, 4, 4);

                double pinY = boardY - bookH - 14 + bounce;
                String pill = "📍 " + currentEmp.slotLabel();
                double pillW = Math.min(rackW - 24, pill.length() * 6.8 + 22);
                double pillX = Math.max(padX + 8, Math.min(padX + rackW - pillW - 8, slotX - pillW / 2.0));
                double pillY = Math.max(topY + 18, pinY - 24);

                gc.setFill(Color.web("#1E5139"));
                gc.fillRoundRect(pillX, pillY, pillW, 22, 999, 999);
                gc.setStroke(Color.web("#FDE047"));
                gc.setLineWidth(1.8);
                gc.strokeRoundRect(pillX, pillY, pillW, 22, 999, 999);

                gc.setFill(Color.WHITE);
                gc.setFont(Font.font("System", FontWeight.EXTRA_BOLD, 10.5));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.fillText(pill, pillX + pillW / 2.0, pillY + 15);

                gc.setFill(Color.web("#1E5139"));
                gc.fillPolygon(
                        new double[]{slotX - 6, slotX + 6, slotX},
                        new double[]{pillY + 22, pillY + 22, pillY + 30},
                        3);
            }
        }
    }

    // --- MODE PLAN 2D (ÉTAPES 1 & 2) ---
    private void render2dPlan(GraphicsContext gc, double w, double h) {
        double pad = 28;
        double sc = Math.min((w - pad * 2) / PlanBcdService.ROOM_WIDTH, (h - pad * 2 - 48) / PlanBcdService.ROOM_DEPTH);
        double ox = (w - PlanBcdService.ROOM_WIDTH * sc) / 2.0;
        double oy = (h - PlanBcdService.ROOM_DEPTH * sc) / 2.0 + 24;
        double rw = PlanBcdService.ROOM_WIDTH * sc;
        double rd = PlanBcdService.ROOM_DEPTH * sc;

        gc.setFill(Color.web("#FAFAF8"));
        gc.fillRect(ox, oy, rw, rd);
        gc.setStroke(Color.web("#D1C7B7"));
        gc.setLineWidth(2);
        gc.strokeRect(ox, oy, rw, rd);

        // Tapis bleu lecture
        gc.setFill(Color.web("#BAE6FD", 0.55));
        gc.fillRoundRect(ox + 6.5 * sc, oy + 5.6 * sc, 1.6 * sc, 1.7 * sc, 10, 10);

        ZoneBcd targetZone = currentEmp != null ? currentEmp.zone() : null;

        for (ZoneBcd z : planService.getAllZones()) {
            double x = ox + z.getX1() * sc;
            double y = oy + z.getZ1() * sc;
            double zw = z.getWidth() * sc;
            double zd = z.getDepth() * sc;
            boolean isTarget = targetZone != null && z.getId().equals(targetZone.getId());

            Color baseFill = z.getStyle3d().contains("green") ? Color.web("#10B981")
                    : (z.getCategorie() == CategorieMobilier.DESK ? Color.web("#38BDF8")
                    : (z.getCategorie() == CategorieMobilier.BIN ? Color.web("#06B6D4") : Color.web("#F59E0B")));

            gc.setFill(baseFill);
            gc.fillRoundRect(x, y, zw, zd, 6, 6);
            gc.setStroke(isTarget ? Color.web("#D49B28") : Color.web("#475569"));
            gc.setLineWidth(isTarget ? 3.5 : 1.2);
            gc.strokeRoundRect(x, y, zw, zd, 6, 6);

            // À l'étape 2 : éclairer uniquement le bon côté en émeraude + trajet animé depuis bureau
            if (isTarget && guidedStep == 2 && currentEmp != null) {
                String fk = currentEmp.faceKey();
                double hx = x, hy = y, hw = zw, hh = zd;
                double tipX = x + zw / 2.0, tipY = y + zd / 2.0;
                if ("droite".equals(fk)) {
                    hx = x + zw / 2.0; hw = zw / 2.0; tipX = x + zw;
                } else if ("gauche".equals(fk)) {
                    hw = zw / 2.0; tipX = x;
                } else if ("haut".equals(fk)) {
                    hh = zd / 2.0; tipY = y;
                } else if ("bas".equals(fk)) {
                    hy = y + zd / 2.0; hh = zd / 2.0; tipY = y + zd;
                } else if ("mur".equals(fk)) {
                    tipX = x;
                }
                gc.setFill(Color.web("#10B981"));
                gc.fillRoundRect(hx, hy, hw, hh, 5, 5);

                // Ligne pointillée animée depuis Bureau PC
                double deskX = ox + 1.45 * sc;
                double deskY = oy + 3.5 * sc;
                gc.save();
                gc.setStroke(Color.web("#059669"));
                gc.setLineWidth(3);
                gc.setLineDashes(8, 6);
                gc.setLineDashOffset(-animPhase * 4.0);
                gc.strokeLine(deskX, deskY, tipX, tipY);
                gc.restore();
                drawArrowHead(gc, deskX, deskY, tipX, tipY, 10, Color.web("#10B981"), Color.web("#064E3B"));
            }

            if (z.hasNumero()) {
                double cx = x + zw / 2.0, cy = y + zd / 2.0;
                gc.setFill(Color.WHITE);
                gc.fillOval(cx - 10, cy - 10, 20, 20);
                gc.setStroke(Color.web("#475569"));
                gc.setLineWidth(1.2);
                gc.strokeOval(cx - 10, cy - 10, 20, 20);
                String code = z.getDisplayCode();
                gc.setFill(Color.web("#1F1B16"));
                gc.setFont(Font.font("System", FontWeight.EXTRA_BOLD, code.length() > 1 ? 8.5 : 10));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.fillText(code, cx, cy + 3.5);
            } else if ("m-bureau".equals(z.getId())) {
                gc.setFill(Color.web("#0284C7"));
                gc.fillRoundRect(x + zw / 2.0 - 40, y + zd + 4, 80, 16, 6, 6);
                gc.setFill(Color.WHITE);
                gc.setFont(Font.font("System", FontWeight.BOLD, 8.5));
                gc.setTextAlign(TextAlignment.CENTER);
                gc.fillText("VOUS ÊTES ICI", x + zw / 2.0, y + zd + 15);
            }
        }
    }

    // ------------------------------------------------------------------------
    // OUTILS GÉOMÉTRIE 3D
    // ------------------------------------------------------------------------

    private Pt3 project(double x, double z, double vHeight, double cw, double ch) {
        double dx = x - focusCenterX;
        double dy = z - focusCenterZ;
        double dz = vHeight;

        double cosY = Math.cos(yaw);
        double sinY = Math.sin(yaw);
        double x1 = dx * cosY - dy * sinY;
        double y1 = dx * sinY + dy * cosY;

        double cosP = Math.cos(pitch);
        double sinP = Math.sin(pitch);
        double y2 = y1 * cosP - dz * sinP;
        double z2 = y1 * sinP + dz * cosP;

        double scale = (Math.min(cw, ch) / 10.8) * zoom;
        double sx = cw / 2.0 + x1 * scale;
        double sy = ch * 0.56 + y2 * scale;
        return new Pt3(sx, sy, z2);
    }

    private static Color shade(Color base, double delta) {
        if (delta >= 0) {
            return base.interpolate(Color.WHITE, Math.min(1.0, delta));
        }
        return base.interpolate(Color.web("#1E1914"), Math.min(1.0, -delta));
    }

    private static void drawQuad3D(GraphicsContext gc, Pt3 p0, Pt3 p1, Pt3 p2, Pt3 p3,
                                   Color fill, Color stroke, double strokeWidth) {
        double[] xs = {p0.sx(), p1.sx(), p2.sx(), p3.sx()};
        double[] ys = {p0.sy(), p1.sy(), p2.sy(), p3.sy()};
        if (fill != null) {
            gc.setFill(fill);
            gc.fillPolygon(xs, ys, 4);
        }
        if (stroke != null && strokeWidth > 0) {
            gc.setStroke(stroke);
            gc.setLineWidth(strokeWidth);
            gc.strokePolygon(xs, ys, 4);
        }
    }

    private void drawBox(GraphicsContext gc, double x1, double x2, double z1, double z2, double h1, double h2,
                         Color topCol, Color sideCol, double strokeWidth, double cw, double ch) {
        Pt3 b0 = project(x1, z1, h1, cw, ch);
        Pt3 b1 = project(x2, z1, h1, cw, ch);
        Pt3 b2 = project(x2, z2, h1, cw, ch);
        Pt3 b3 = project(x1, z2, h1, cw, ch);

        Pt3 t0 = project(x1, z1, h2, cw, ch);
        Pt3 t1 = project(x2, z1, h2, cw, ch);
        Pt3 t2 = project(x2, z2, h2, cw, ch);
        Pt3 t3 = project(x1, z2, h2, cw, ch);

        double camX = Math.sin(yaw) * Math.sin(pitch);
        double camZ = Math.cos(yaw) * Math.sin(pitch);
        double camH = Math.cos(pitch);
        Color edge = Color.rgb(31, 27, 22, 0.24);

        if (camZ < 0) {
            drawQuad3D(gc, b0, b1, t1, t0, shade(sideCol, -0.22), edge, strokeWidth);
        } else {
            drawQuad3D(gc, b2, b3, t3, t2, shade(sideCol, -0.04), edge, strokeWidth);
        }
        if (camX > 0) {
            drawQuad3D(gc, b1, b2, t2, t1, shade(sideCol, -0.18), edge, strokeWidth);
        } else {
            drawQuad3D(gc, b3, b0, t0, t3, shade(sideCol, 0.04), edge, strokeWidth);
        }
        if (camH > 0) {
            drawQuad3D(gc, t0, t1, t2, t3, shade(topCol, 0.14), edge, strokeWidth);
        }
    }

    private static void drawArrowHead(GraphicsContext gc, double x1, double y1, double x2, double y2,
                                      double size, Color fill, Color stroke) {
        double angle = Math.atan2(y2 - y1, x2 - x1);
        double a1 = angle - Math.PI / 6.0;
        double a2 = angle + Math.PI / 6.0;
        double[] xs = {x2, x2 - size * Math.cos(a1), x2 - size * Math.cos(a2)};
        double[] ys = {y2, y2 - size * Math.sin(a1), y2 - size * Math.sin(a2)};
        gc.setFill(fill);
        gc.fillPolygon(xs, ys, 3);
        gc.setStroke(stroke);
        gc.setLineWidth(1.5);
        gc.strokePolygon(xs, ys, 3);
    }
}

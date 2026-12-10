package fr.ecole.bcd.controller;

import fr.ecole.bcd.MainApp;
import fr.ecole.bcd.database.LivreDao;
import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.model.ZoneBcd;
import fr.ecole.bcd.model.ZoneBcd.CategorieMobilier;
import fr.ecole.bcd.model.ZoneBcd.FaceBcd;
import fr.ecole.bcd.service.PlanBcdService;
import fr.ecole.bcd.service.SoundService;
import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

import java.io.File;
import java.sql.SQLException;
import java.util.*;

/**
 * Contrôleur de l'onglet Plan 3D de la BCD &amp; Emplacement des Livres.
 *
 * <p>Design 100% fidèle au prototype web (blueprint CAD sombre, projection 3D isométrique
 * avec rotation 360°, élévation au survol, livres colorés sur étagères, boussole dynamique,
 * et fiche d'inspection détaillée avec jauge de capacité et livres réels SQLite).</p>
 *
 * @author JC ART
 * @since 2026-11-23
 */
public class Plan3DController {

    @FXML private Button btnAssistantDouchette;
    @FXML private Button btnEtiquettesRayon;
    @FXML private Button btnOuvrirVueWeb;

    @FXML private TextField mapSearchField;
    @FXML private Button btnClearSearch;
    @FXML private Label lblSearchStatus;

    @FXML private HBox pillsContainer;
    @FXML private Button pillAll;
    @FXML private Button pillShelves;
    @FXML private Button pillIlots;
    @FXML private Button pillBins;
    @FXML private Button pillBD;
    @FXML private Button pillRomans;
    @FXML private Button pillAlbums;
    @FXML private Button pillDocs;
    @FXML private Button pillRevues;

    @FXML private StackPane canvasContainer;
    @FXML private Canvas mapCanvas;

    @FXML private Button btnView3D;
    @FXML private Button btnView2D;
    @FXML private Button btnZoomIn;
    @FXML private Button btnZoomOut;
    @FXML private ToggleButton btnToggleLabels;
    @FXML private Button btnToggleAmbiance;

    @FXML private Canvas compassCanvas;
    @FXML private Label lblOrientation;

    @FXML private VBox tooltipBox;
    @FXML private Label tooltipTitle;
    @FXML private Label tooltipSub;
    @FXML private Label tooltipHint;

    @FXML private VBox sidebarCard;
    @FXML private VBox sidebarContent;

    private final PlanBcdService planService = new PlanBcdService();
    private final LivreDao livreDao = new LivreDao();

    /** Angles de caméra 3D (360° yaw, pitch, zoom) - Calqués 1:1 sur le prototype web */
    private double cameraYaw = -Math.PI / 4.0;      // -45° (vue isométrique classique exacte)
    private double cameraPitch = Math.PI / 5.2;    // ~ 34.6° d'inclinaison exacte
    private double cameraZoom = 1.0;
    private double panOffsetX = 0.0;
    private double panOffsetY = -15.0;

    private double targetYaw = -Math.PI / 4.0;
    private double targetPitch = Math.PI / 5.2;
    private double targetZoom = 1.0;

    /** Mode de vue : Vue 3D Isométrique activée par défaut ! */
    private boolean isView3D = true;
    private boolean isWarmAmbiance = false;

    /** Meuble actuellement sélectionné. */
    private ZoneBcd selectedZone = null;

    /** Meuble actuellement survolé. */
    private ZoneBcd hoveredZone = null;

    /** Épingle animée sur un livre repéré par douchette ou recherche. */
    private ZoneBcd pinnedZone = null;
    private String pinnedBookTitle = null;
    private String pinnedBookCote = null;

    /** Ensemble des meubles correspondants à la recherche ou au filtre actif. */
    private final Set<String> matchedZoneIds = new HashSet<>();
    private String activeFilter = "all";

    private double dragStartX;
    private double dragStartY;
    private boolean isDragging = false;

    /** Animation douce pour la rotation, le survol et le pulse doré */
    private double animationTick = 0.0;
    private AnimationTimer animTimer;

    @FXML
    public void initialize() {
        // Redimensionnement réactif du Canvas
        canvasContainer.widthProperty().addListener((obs, oldW, newW) -> {
            double w = newW.doubleValue();
            if (w > 0 && Math.abs(mapCanvas.getWidth() - w) > 0.5) {
                mapCanvas.setWidth(w);
                render();
            }
        });
        canvasContainer.heightProperty().addListener((obs, oldH, newH) -> {
            double h = newH.doubleValue();
            if (h > 0 && Math.abs(mapCanvas.getHeight() - h) > 0.5) {
                mapCanvas.setHeight(h);
                render();
            }
        });

        setupMouseInteractions();
        setupSearchInteractions();

        // Boucle d'animation fluide 60fps pour la décélération de caméra et les effets
        animTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                animationTick += 0.04;
                boolean needRender = false;

                if (Math.abs(targetYaw - cameraYaw) > 0.001) {
                    cameraYaw += (targetYaw - cameraYaw) * 0.22;
                    needRender = true;
                }
                if (Math.abs(targetPitch - cameraPitch) > 0.001) {
                    cameraPitch += (targetPitch - cameraPitch) * 0.22;
                    needRender = true;
                }
                if (Math.abs(targetZoom - cameraZoom) > 0.001) {
                    cameraZoom += (targetZoom - cameraZoom) * 0.22;
                    needRender = true;
                }

                if (pinnedZone != null || !matchedZoneIds.isEmpty()) {
                    needRender = true;
                }

                if (needRender) {
                    render();
                }
            }
        };
        animTimer.start();

        // Chargement initial du panneau latéral
        renderSidebarOverview();
        Platform.runLater(this::render);
    }

    /**
     * Rechargement des données et actualisation du rendu (appelé par MainApp lors du changement d'onglet).
     */
    public void loadData() {
        render();
    }

    /* ── Interactions Souris (Rotation 360°, Zoom, Survol, Clic) ─────────── */

    private void setupMouseInteractions() {
        mapCanvas.setOnMousePressed(e -> {
            if (e.isPrimaryButtonDown()) {
                isDragging = true;
                dragStartX = e.getX();
                dragStartY = e.getY();
                mapCanvas.setCursor(Cursor.CLOSED_HAND);
            }
        });

        mapCanvas.setOnMouseDragged(e -> {
            if (isDragging) {
                double dx = e.getX() - dragStartX;
                double dy = e.getY() - dragStartY;
                if (isView3D) {
                    targetYaw += dx * 0.008;
                    targetPitch = Math.max(0.18, Math.min(Math.PI / 2.05, targetPitch + dy * 0.006));
                } else {
                    panOffsetX += dx;
                    panOffsetY += dy;
                }
                dragStartX = e.getX();
                dragStartY = e.getY();
                render();
            }
        });

        mapCanvas.setOnMouseReleased(e -> {
            isDragging = false;
            mapCanvas.setCursor(Cursor.DEFAULT);
        });

        mapCanvas.setOnScroll(e -> {
            double factor = e.getDeltaY() < 0 ? 0.90 : 1.10;
            targetZoom = Math.max(0.45, Math.min(3.2, targetZoom * factor));
            render();
        });

        mapCanvas.setOnMouseMoved(e -> {
            if (!isDragging) {
                checkHover(e.getX(), e.getY());
            }
        });

        mapCanvas.setOnMouseClicked(e -> {
            if (e.isStillSincePress()) {
                ZoneBcd hit = pickZone(e.getX(), e.getY());
                selectZone(hit);
                if (hit != null) {
                    SoundService.playSuccess();
                }
            }
        });
    }

    private ZoneBcd pickZone(double mx, double my) {
        double w = mapCanvas.getWidth();
        double h = mapCanvas.getHeight();
        if (w <= 0 || h <= 0) return null;

        ZoneBcd bestHit = null;
        double bestDist = Double.MAX_VALUE;

        for (ZoneBcd z : planService.getAllZones()) {
            Point3D center = project3d(z.getCenterX(), z.getCenterZ(), z.getHauteur() / 2.0, w, h);
            double dist = Math.hypot(mx - center.sx, my - center.sy);
            double boundRadius = Math.max(18.0, Math.max(z.getWidth(), z.getDepth()) * 14.0 * cameraZoom);
            if (dist < boundRadius && dist < bestDist) {
                bestDist = dist;
                bestHit = z;
            }
        }
        return bestHit;
    }

    private void checkHover(double mx, double my) {
        ZoneBcd hit = pickZone(mx, my);
        if (!Objects.equals(hit, hoveredZone)) {
            hoveredZone = hit;
            if (hoveredZone != null) {
                String title = (hoveredZone.hasNumero() ? "Zone " + hoveredZone.getDisplayCode() + " • " : "") + hoveredZone.getNomCourt();
                tooltipTitle.setText(hoveredZone.getIcon() + "  " + title);
                tooltipSub.setText(hoveredZone.getTypeLabel() + " • " + hoveredZone.getCotePrefix());
                tooltipBox.setVisible(true);
                tooltipBox.setManaged(true);
                updateTooltipPosition(mx, my);
                mapCanvas.setCursor(Cursor.HAND);
            } else {
                hideTooltip();
                mapCanvas.setCursor(Cursor.DEFAULT);
            }
            render();
        } else if (hoveredZone != null) {
            updateTooltipPosition(mx, my);
        }
    }

    private void updateTooltipPosition(double x, double y) {
        double px = Math.min(x + 16, mapCanvas.getWidth() - 260);
        double py = Math.min(y + 16, mapCanvas.getHeight() - 100);
        tooltipBox.setTranslateX(px);
        tooltipBox.setTranslateY(py);
    }

    private void hideTooltip() {
        tooltipBox.setVisible(false);
        tooltipBox.setManaged(false);
    }

    /* ── Barre de recherche et filtres rapides ───────────────────────────── */

    private void setupSearchInteractions() {
        mapSearchField.textProperty().addListener((obs, oldV, newV) -> handleSearch(newV));
    }

    private void handleSearch(String query) {
        btnClearSearch.setVisible(query != null && !query.isBlank());
        btnClearSearch.setManaged(query != null && !query.isBlank());
        matchedZoneIds.clear();

        if (query == null || query.trim().length() < 2) {
            lblSearchStatus.setVisible(false);
            lblSearchStatus.setManaged(false);
            pinnedZone = null;
            render();
            return;
        }

        String q = query.trim().toLowerCase();
        for (ZoneBcd z : planService.getAllZones()) {
            if (z.matchesQuery(q)) {
                matchedZoneIds.add(z.getId());
            }
        }

        try {
            List<Livre> livres = livreDao.searchWithCounts(q);
            if (!livres.isEmpty()) {
                Livre best = livres.getFirst();
                ZoneBcd targetZone = planService.determineZoneForLivre(best);
                if (targetZone != null) {
                    matchedZoneIds.add(targetZone.getId());
                    pinnedZone = targetZone;
                    pinnedBookTitle = best.getTitre();
                    pinnedBookCote = computeCote(best);
                }
            }
        } catch (SQLException ignored) {}

        lblSearchStatus.setVisible(true);
        lblSearchStatus.setManaged(true);
        if (matchedZoneIds.isEmpty()) {
            lblSearchStatus.setText("⚠️ Aucun rayon trouvé pour « " + query + " »");
            lblSearchStatus.setStyle("-fx-text-fill: #C85A32; -fx-background-color: #FCEEE8; -fx-border-color: #F3C4B4; -fx-border-radius: 6;");
        } else {
            lblSearchStatus.setText("✨ " + matchedZoneIds.size() + " zone(s) surlignée(s)");
            lblSearchStatus.setStyle("-fx-text-fill: #1E5139; -fx-background-color: #E7F0EC; -fx-border-color: #B2D8C3; -fx-border-radius: 6;");
        }

        render();
    }

    @FXML
    private void handleClearSearch() {
        mapSearchField.clear();
        mapSearchField.requestFocus();
    }

    /* ── Filtres Pilules ─────────────────────────────────────────────────── */

    @FXML private void handleFilterAll() { applyFilter("all", pillAll); }
    @FXML private void handleFilterShelves() { applyFilter("shelves", pillShelves); }
    @FXML private void handleFilterIlots() { applyFilter("ilots", pillIlots); }
    @FXML private void handleFilterBins() { applyFilter("bins", pillBins); }
    @FXML private void handleFilterBD() { applyFilter("bd", pillBD); }
    @FXML private void handleFilterRomans() { applyFilter("romans", pillRomans); }
    @FXML private void handleFilterAlbums() { applyFilter("albums", pillAlbums); }
    @FXML private void handleFilterDocs() { applyFilter("docs", pillDocs); }
    @FXML private void handleFilterRevues() { applyFilter("revues", pillRevues); }

    private void applyFilter(String filter, Button activeBtn) {
        this.activeFilter = filter;
        pillsContainer.getChildren().forEach(n -> {
            if (n instanceof Button b) {
                b.getStyleClass().remove("map3d-pill-active");
            }
        });
        if (activeBtn != null) {
            activeBtn.getStyleClass().add("map3d-pill-active");
        }

        matchedZoneIds.clear();
        pinnedZone = null;

        if (!"all".equals(filter)) {
            for (ZoneBcd z : planService.getAllZones()) {
                boolean match = switch (filter) {
                    case "shelves" -> z.getCategorie() == CategorieMobilier.SHELF && (z.getId().equals("1") || z.getId().startsWith("3") || z.getId().equals("8") || z.getId().equals("11"));
                    case "ilots" -> z.getId().equals("4") || z.getId().equals("6");
                    case "bins" -> z.getCategorie() == CategorieMobilier.BIN;
                    case "bd" -> z.getId().equals("2");
                    case "romans" -> z.getId().equals("1") || z.getId().equals("3A") || z.getId().equals("3B") || z.getId().equals("3C") || z.getId().equals("4");
                    case "albums" -> z.getId().equals("6") || z.getId().equals("8") || z.getId().equals("9");
                    case "docs" -> z.getId().equals("3D") || z.getId().equals("3E") || z.getId().equals("3F") || z.getId().equals("4") || z.getId().equals("8") || z.getId().equals("9");
                    case "revues" -> z.getId().equals("6") || z.getId().equals("10");
                    default -> false;
                };
                if (match) matchedZoneIds.add(z.getId());
            }
        }
        render();
    }

    /* ── Contrôles Caméra (Toolbar Flottante 1:1 Prototype Web) ──────────── */

    @FXML
    private void handleSetView3D() {
        isView3D = true;
        targetYaw = -Math.PI / 4.0;
        targetPitch = Math.PI / 5.2;
        targetZoom = 1.0;
        panOffsetX = 0.0;
        panOffsetY = -15.0;

        btnView3D.getStyleClass().removeAll("btn-view-active", "btn-view-inactive");
        btnView3D.getStyleClass().add("btn-view-active");
        btnView2D.getStyleClass().removeAll("btn-view-active", "btn-view-inactive");
        btnView2D.getStyleClass().add("btn-view-inactive");
        render();
    }

    @FXML
    private void handleSetView2D() {
        isView3D = false;
        panOffsetX = 0.0;
        panOffsetY = 0.0;
        targetZoom = 1.0;

        btnView2D.getStyleClass().removeAll("btn-view-active", "btn-view-inactive");
        btnView2D.getStyleClass().add("btn-view-active");
        btnView3D.getStyleClass().removeAll("btn-view-active", "btn-view-inactive");
        btnView3D.getStyleClass().add("btn-view-inactive");
        render();
    }

    @FXML
    private void handleZoomIn() {
        targetZoom = Math.min(3.2, targetZoom * 1.25);
        render();
    }

    @FXML
    private void handleZoomOut() {
        targetZoom = Math.max(0.45, targetZoom * 0.8);
        render();
    }

    @FXML
    private void handleResetView() {
        if (isView3D) {
            targetYaw = -Math.PI / 4.0;
            targetPitch = Math.PI / 5.2;
            targetZoom = 1.0;
            panOffsetY = -15.0;
        } else {
            targetZoom = 1.0;
            panOffsetY = 0.0;
        }
        panOffsetX = 0.0;
        render();
    }

    @FXML
    private void handleToggleLabels() {
        btnToggleLabels.setText(btnToggleLabels.isSelected() ? "🏷️ Étiquettes : OUI" : "🏷️ Étiquettes : NON");
        render();
    }

    @FXML
    private void handleToggleAmbiance() {
        isWarmAmbiance = !isWarmAmbiance;
        btnToggleAmbiance.setText(isWarmAmbiance ? "🌙 Nuit" : "☀️ Jour");
        render();
    }

    /* ── Actions Principales (Douchette, Étiquettes, Web) ────────────────── */

    @FXML
    private void handleOpenAssistantDouchette() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Assistant Douchette — Bip & Range");
        dialog.setHeaderText("⚡ Assistant de Rangement BCD Albert Camus\nScannez ou saisissez l'ISBN / Code-barres du livre à ranger :");
        dialog.setContentText("Code-barres / ISBN :");
        MainApp.prepareDialog(dialog);

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(input -> {
            if (input.isBlank()) return;
            try {
                Livre livre = livreDao.findByIsbn(input.trim());
                if (livre == null) {
                    List<Livre> list = livreDao.searchWithCounts(input.trim());
                    if (!list.isEmpty()) livre = list.getFirst();
                }

                if (livre != null) {
                    SoundService.playSuccess();
                    ZoneBcd target = planService.determineZoneForLivre(livre);
                    selectZone(target);
                    pinnedZone = target;
                    pinnedBookTitle = livre.getTitre();
                    pinnedBookCote = computeCote(livre);
                    render();

                    Alert info = new Alert(Alert.AlertType.INFORMATION);
                    info.setTitle("Livre identifié !");
                    info.setHeaderText("📖 " + livre.getTitre() + " (" + livre.getAuteur() + ")");
                    info.setContentText("👉 À RANGER EN : Zone " + target.getDisplayCode() + " • " + target.getNom() +
                            "\n\n📍 Détail : " + target.getTypeLabel() +
                            "\n🏷️ Cote : " + pinnedBookCote +
                            "\n🎨 Couleur meuble : " + target.getCouleurReelle() +
                            "\n\nL'étagère a été automatiquement surlignée et sélectionnée sur le plan 3D.");
                    MainApp.prepareDialog(info);
                    info.showAndWait();
                } else {
                    SoundService.playWarning();
                    Alert alert = new Alert(Alert.AlertType.WARNING);
                    alert.setTitle("Livre inconnu");
                    alert.setHeaderText("⚠️ Livre non trouvé dans la base BCD");
                    alert.setContentText("Le code « " + input + " » n'a pas été trouvé.\nVous pouvez le déposer sur la Table de Tri (Accueil) pour catalogage.");
                    MainApp.prepareDialog(alert);
                    alert.showAndWait();
                }
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        });
    }

    @FXML
    private void handleOpenEtiquettesRayon() {
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("🏷️ Étiquettes de Rayon — BCD Albert Camus");
        dialog.setHeaderText("Signalétique officielle des " + planService.getNumberedZones().size() + " espaces de la BCD");
        MainApp.prepareDialog(dialog);

        VBox content = new VBox(10);
        content.setPadding(new Insets(16));
        content.setPrefWidth(540);

        Label intro = new Label("Ces étiquettes correspondent fidèlement aux meubles de la BCD pour guider les élèves :");
        intro.setStyle("-fx-font-size: 12px; -fx-text-fill: #475569;");
        content.getChildren().add(intro);

        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(420);

        VBox list = new VBox(8);
        for (ZoneBcd z : planService.getNumberedZones()) {
            HBox card = new HBox(12);
            card.setAlignment(Pos.CENTER_LEFT);
            card.setStyle("-fx-background-color: white; -fx-padding: 10 14; -fx-background-radius: 8; -fx-border-color: #E2E8F0; -fx-border-radius: 8;");

            Label num = new Label(z.getDisplayCode());
            num.setStyle("-fx-font-size: 15px; -fx-font-weight: 800; -fx-text-fill: #1D4ED8; -fx-background-color: #EFF6FF; -fx-min-width: 32px; -fx-min-height: 32px; -fx-alignment: center; -fx-background-radius: 999; -fx-border-color: #BFDBFE; -fx-border-radius: 999;");

            VBox info = new VBox(2);
            Label nom = new Label(z.getIcon() + "  " + z.getNom());
            nom.setStyle("-fx-font-weight: 700; -fx-font-size: 13px; -fx-text-fill: #0F172A;");
            Label desc = new Label(z.getTypeLabel() + " • " + z.getCotePrefix());
            desc.setStyle("-fx-font-size: 11px; -fx-text-fill: #64748B;");
            info.getChildren().addAll(nom, desc);

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label badge = new Label(z.getCategorie().getLibelle());
            badge.setStyle("-fx-font-size: 10px; -fx-font-weight: 700; -fx-padding: 3 8; -fx-background-radius: 4; -fx-background-color: " + z.getCategorie().getColorFill() + "; -fx-text-fill: " + z.getCategorie().getColorText() + ";");

            card.getChildren().addAll(num, info, spacer, badge);
            list.getChildren().add(card);
        }
        scroll.setContent(list);
        content.getChildren().add(scroll);

        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    @FXML
    private void handleOpenVueWeb() {
        File webFile = new File("docs/plan_2d_maquette_3d_bcd.html");
        if (webFile.exists()) {
            MainApp.openDocument(webFile);
        } else {
            Alert alert = new Alert(Alert.AlertType.WARNING, "Fichier maquette 3D introuvable dans docs/");
            MainApp.prepareDialog(alert);
            alert.showAndWait();
        }
    }

    /* ── Sélection & Rendu Inspecteur Latéral 1:1 Prototype Web ──────────── */

    public void selectZone(ZoneBcd zone) {
        this.selectedZone = zone;
        render();
        if (zone != null) {
            renderSidebarDetail(zone);
        } else {
            renderSidebarOverview();
        }
    }

    private void renderSidebarOverview() {
        sidebarContent.getChildren().clear();

        HBox topRow = new HBox(8);
        topRow.setAlignment(Pos.CENTER_LEFT);
        Label title = new Label("Implantation de la BCD Camus Pasteur");
        title.setStyle("-fx-font-size: 15px; -fx-font-weight: 800; -fx-text-fill: #0F172A;");
        Label countBadge = new Label(planService.getNumberedZones().size() + " ZONES");
        countBadge.setStyle("-fx-font-size: 9.5px; -fx-font-weight: 800; -fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-padding: 1 6; -fx-background-radius: 999; -fx-border-color: #FCD34D; -fx-border-radius: 999;");
        topRow.getChildren().addAll(title, countBadge);

        Label intro = new Label("Cliquez sur un meuble dans le plan 3D ou dans la liste pour voir les livres rangés.");
        intro.setWrapText(true);
        intro.setStyle("-fx-font-size: 12px; -fx-text-fill: #64748B;");

        VBox zonesBox = new VBox(6);
        for (ZoneBcd z : planService.getNumberedZones()) {
            Button btn = new Button();
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setAlignment(Pos.CENTER_LEFT);
            btn.setStyle("-fx-background-color: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 8 10; -fx-cursor: hand;");

            HBox row = new HBox(10);
            row.setAlignment(Pos.CENTER_LEFT);

            Label badge = new Label(z.getDisplayCode());
            badge.setStyle("-fx-font-size: 11px; -fx-font-weight: 800; -fx-text-fill: #0F172A; -fx-background-color: " + z.getCategorie().getColorFill() + "; -fx-min-width: 24px; -fx-min-height: 24px; -fx-alignment: center; -fx-background-radius: 999;");

            VBox textCol = new VBox(1);
            Label nom = new Label(z.getIcon() + "  " + z.getNomCourt());
            nom.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 700; -fx-text-fill: #1E293B;");
            Label sub = new Label(z.getTypeLabel());
            sub.setStyle("-fx-font-size: 11px; -fx-text-fill: #64748B;");
            textCol.getChildren().addAll(nom, sub);

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label arrow = new Label("Voir →");
            arrow.setStyle("-fx-font-size: 11px; -fx-text-fill: #1E5139; -fx-font-weight: 700;");

            row.getChildren().addAll(badge, textCol, spacer, arrow);
            btn.setGraphic(row);
            btn.setOnAction(e -> selectZone(z));
            zonesBox.getChildren().add(btn);
        }

        Label miscTitle = new Label("MOBILIER COMPLÉMENTAIRE");
        miscTitle.setStyle("-fx-font-size: 10px; -fx-font-weight: 800; -fx-text-fill: #665E53; -fx-padding: 8 0 2 0;");

        FlowPane miscPills = new FlowPane(6, 6);
        for (ZoneBcd m : planService.getMiscFurniture()) {
            Button chip = new Button(m.getIcon() + " " + m.getNomCourt());
            chip.setStyle("-fx-background-color: #F2EEE6; -fx-text-fill: #1F1B16; -fx-font-size: 11px; -fx-font-weight: 600; -fx-padding: 4 8; -fx-background-radius: 6; -fx-cursor: hand;");
            chip.setOnAction(e -> selectZone(m));
            miscPills.getChildren().add(chip);
        }

        sidebarContent.getChildren().addAll(topRow, intro, new Separator(), zonesBox, miscTitle, miscPills);
    }

    private void renderSidebarDetail(ZoneBcd z) {
        sidebarContent.getChildren().clear();

        Button btnBack = new Button("← Implantation de la BCD Camus Pasteur");
        btnBack.setStyle("-fx-background-color: transparent; -fx-text-fill: #1E5139; -fx-font-size: 11.5px; -fx-font-weight: 700; -fx-cursor: hand; -fx-padding: 0;");
        btnBack.setOnAction(e -> selectZone(null));

        // 1. En-tête Meuble (Icon 28px + Titre + Badges)
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        Label iconLbl = new Label(z.getIcon());
        iconLbl.setStyle("-fx-font-size: 28px;");

        VBox titleCol = new VBox(2);
        Label title = new Label(z.hasNumero() ? "Zone " + z.getDisplayCode() + " • " + z.getNom() : z.getNom());
        title.setWrapText(true);
        title.setStyle("-fx-font-size: 14.5px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
        Label sub = new Label(z.getTypeLabel());
        sub.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53;");
        titleCol.getChildren().addAll(title, sub);

        header.getChildren().addAll(iconLbl, titleCol);

        // Badges pilules (Catégorie, Cote)
        FlowPane badgesRow = new FlowPane(6, 6);
        Label catBadge = new Label(z.getCategorie() == CategorieMobilier.SHELF ? "🟩 Étagère / Îlot" : (z.getCategorie() == CategorieMobilier.BIN ? "🟥 Bac à livres" : "⬜ Mobilier"));
        catBadge.setStyle("-fx-font-size: 10.5px; -fx-font-weight: 700; -fx-padding: 3 8; -fx-background-radius: 4; -fx-background-color: " + (z.getCategorie() == CategorieMobilier.SHELF ? "#E7F0EC; -fx-text-fill: #1E5139;" : (z.getCategorie() == CategorieMobilier.BIN ? "#FCEEE8; -fx-text-fill: #C85A32;" : "#F2EEE6; -fx-text-fill: #665E53;")));

        Label coteBadge = new Label("Cote : " + z.getCotePrefix());
        coteBadge.setStyle("-fx-font-size: 10.5px; -fx-font-weight: 600; -fx-padding: 3 8; -fx-background-radius: 4; -fx-background-color: #FCFAF5; -fx-text-fill: #665E53; -fx-border-color: #E2DBD0; -fx-border-radius: 4;");

        badgesRow.getChildren().addAll(catBadge, coteBadge);

        // 2. Jauge de capacité (calquée 1:1 sur le prototype web)
        int estimatedCapacity = z.getCapacite() > 0 ? z.getCapacite() : 120;
        int estimatedBooks = Math.min(estimatedCapacity, (int)(estimatedCapacity * 0.72));
        int pct = Math.min(100, (int) Math.round(((double) estimatedBooks / estimatedCapacity) * 100));

        VBox gaugeCard = new VBox(6);
        gaugeCard.getStyleClass().add("shelf-capacity-gauge");

        HBox gaugeHeader = new HBox();
        Label lblGaugeTitle = new Label("Capacité estimée");
        lblGaugeTitle.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #0F172A;");
        Region gSpacer = new Region();
        HBox.setHgrow(gSpacer, Priority.ALWAYS);
        Label lblGaugeVal = new Label(estimatedBooks + " / " + estimatedCapacity + " ouvrages (" + pct + "%)");
        lblGaugeVal.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #475569;");
        gaugeHeader.getChildren().addAll(lblGaugeTitle, gSpacer, lblGaugeVal);

        ProgressBar pBar = new ProgressBar((double) pct / 100.0);
        pBar.setMaxWidth(Double.MAX_VALUE);
        pBar.setPrefHeight(7);
        String barColor = pct > 85 ? "#EF4444" : (pct > 65 ? "#F59E0B" : "#10B981");
        pBar.setStyle("-fx-accent: " + barColor + ";");

        gaugeCard.getChildren().addAll(gaugeHeader, pBar);

        // 3. Système de Cote & Rangement
        VBox deweyBox = new VBox(4);
        deweyBox.setStyle("-fx-background-color: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 10;");
        Label lblDeweyT = new Label("🏷️ Système de Cote & Rangement :");
        lblDeweyT.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #0F172A;");

        String faceDesc = z.getFaces().stream().map(FaceBcd::content).reduce((a, b) -> a + " • " + b).orElse(z.getTypeLabel());
        Label lblDeweySub = new Label(faceDesc);
        lblDeweySub.setWrapText(true);
        lblDeweySub.setStyle("-fx-font-size: 11px; -fx-text-fill: #475569;");

        Label lblCoteEx = new Label("Exemple : " + z.getCotePrefix());
        lblCoteEx.setStyle("-fx-font-size: 10.5px; -fx-font-weight: 700; -fx-text-fill: #1E5139;");

        deweyBox.getChildren().addAll(lblDeweyT, lblDeweySub, lblCoteEx);

        // 4. Boutons d'action rapides
        HBox actionsRow = new HBox(6);
        Button btnRanger = new Button("⚡ Bip & Ranger ici");
        btnRanger.getStyleClass().add("btn-douchette-indigo");
        btnRanger.setOnAction(e -> handleOpenAssistantDouchette());

        Button btnPrintLabel = new Button("🏷️ Étiquette meuble");
        btnPrintLabel.getStyleClass().add("btn-outline");
        btnPrintLabel.setOnAction(e -> handleOpenEtiquettesRayon());

        Button btnInventaire = new Button("📚 Inventaire");
        btnInventaire.getStyleClass().add("btn-outline");
        btnInventaire.setOnAction(e -> {
            MainApp.selectTab("Inventaire");
            Object ctrl = MainApp.getTabController("Inventaire");
            if (ctrl instanceof InventaireController ic) {
                ic.filterByQuery(z.getNomCourt());
            }
        });
        actionsRow.getChildren().addAll(btnRanger, btnPrintLabel, btnInventaire);

        // 5. Exemples d'ouvrages répertoriés dans ce rayon (issus de SQLite)
        VBox booksSection = new VBox(6);
        Label booksHeader = new Label("Exemples d'ouvrages répertoriés dans ce rayon :");
        booksHeader.setStyle("-fx-font-size: 12px; -fx-font-weight: 800; -fx-text-fill: #0F172A; -fx-padding: 6 0 2 0;");
        booksSection.getChildren().add(booksHeader);

        try {
            String q = z.hasNumero() ? (z.getNumero() == 2 ? "Astérix" : (z.getNumero() == 8 ? "sciences" : (z.getNumero() == 1 ? "conte" : "livre"))) : "livre";
            List<Livre> sample = livreDao.searchWithCounts(q);
            if (!sample.isEmpty()) {
                int limit = Math.min(4, sample.size());
                for (int i = 0; i < limit; i++) {
                    Livre l = sample.get(i);
                    HBox bookCard = new HBox(8);
                    bookCard.setAlignment(Pos.CENTER_LEFT);
                    bookCard.getStyleClass().add("shelf-book-card");

                    Label bEmoji = new Label(l.getGenre() != null && l.getGenre().equals("BD") ? "💬" : (l.getGenre() != null && l.getGenre().equals("Documentaire") ? "🔬" : "📖"));
                    bEmoji.setStyle("-fx-font-size: 15px; -fx-padding: 2;");

                    VBox bInfo = new VBox(2);
                    HBox.setHgrow(bInfo, Priority.ALWAYS);
                    Label bTitle = new Label(l.getTitre());
                    bTitle.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #0F172A;");
                    Label bMeta = new Label((l.getAuteur() != null ? l.getAuteur() : "Collectif") + " • " + computeCote(l));
                    bMeta.setStyle("-fx-font-size: 10.5px; -fx-text-fill: #64748B;");
                    bInfo.getChildren().addAll(bTitle, bMeta);

                    Button btnLoc = new Button("Localiser");
                    btnLoc.setStyle("-fx-font-size: 10px; -fx-padding: 3 7; -fx-background-radius: 6; -fx-cursor: hand; -fx-background-color: #E7F0EC; -fx-text-fill: #1E5139; -fx-border-color: #B2D8C3; -fx-border-radius: 6; -fx-font-weight: 700;");
                    btnLoc.setOnAction(e -> {
                        pinnedZone = z;
                        pinnedBookTitle = l.getTitre();
                        pinnedBookCote = computeCote(l);
                        SoundService.playSuccess();
                        render();
                    });

                    bookCard.getChildren().addAll(bEmoji, bInfo, btnLoc);
                    booksSection.getChildren().add(bookCard);
                }
            } else {
                Label empty = new Label("Espace de consultation ou étagère en cours de remplissage.");
                empty.setStyle("-fx-font-size: 11px; -fx-text-fill: #94A3B8; -fx-font-style: italic;");
                booksSection.getChildren().add(empty);
            }
        } catch (SQLException ex) {
            Label err = new Label("Base SQLite locale prête.");
            err.setStyle("-fx-font-size: 11px; -fx-text-fill: #94A3B8;");
            booksSection.getChildren().add(err);
        }

        sidebarContent.getChildren().addAll(
                btnBack,
                header,
                badgesRow,
                gaugeCard,
                deweyBox,
                actionsRow,
                new Separator(),
                booksSection
        );
    }

    /* ── Moteur de Rendu 3D Isométrique (1:1 Prototype Web) ─────────────── */

    private static class Point3D {
        final double sx, sy, depth;
        Point3D(double sx, double sy, double depth) {
            this.sx = sx;
            this.sy = sy;
            this.depth = depth;
        }
    }

    private Point3D project3d(double x, double y, double z, double cw, double ch) {
        double dx = x - PlanBcdService.ROOM_WIDTH / 2.0;
        double dy = y - PlanBcdService.ROOM_DEPTH / 2.0;
        double dz = z;

        double cosY = Math.cos(cameraYaw);
        double sinY = Math.sin(cameraYaw);
        double x1 = dx * cosY - dy * sinY;
        double y1 = dx * sinY + dy * cosY;

        double cosP = Math.cos(cameraPitch);
        double sinP = Math.sin(cameraPitch);
        double y2 = y1 * cosP - dz * sinP;
        double z2 = y1 * sinP + dz * cosP;

        double scale = (Math.min(cw, ch) / 11.2) * cameraZoom;
        double sx = cw / 2.0 + panOffsetX + x1 * scale;
        double sy = ch / 2.0 + panOffsetY + y2 * scale;

        return new Point3D(sx, sy, z2);
    }

    private static Color shade(Color base, double delta) {
        if (delta >= 0) {
            return base.interpolate(Color.WHITE, Math.min(1.0, delta));
        }
        return base.interpolate(Color.web("#1E1914"), Math.min(1.0, -delta));
    }

    private static void drawQuad3D(GraphicsContext gc, Point3D p0, Point3D p1, Point3D p2, Point3D p3,
                                   Color fill, Color stroke, double strokeWidth) {
        double[] xs = {p0.sx, p1.sx, p2.sx, p3.sx};
        double[] ys = {p0.sy, p1.sy, p2.sy, p3.sy};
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
        Point3D b0 = project3d(x1, z1, h1, cw, ch);
        Point3D b1 = project3d(x2, z1, h1, cw, ch);
        Point3D b2 = project3d(x2, z2, h1, cw, ch);
        Point3D b3 = project3d(x1, z2, h1, cw, ch);

        Point3D t0 = project3d(x1, z1, h2, cw, ch);
        Point3D t1 = project3d(x2, z1, h2, cw, ch);
        Point3D t2 = project3d(x2, z2, h2, cw, ch);
        Point3D t3 = project3d(x1, z2, h2, cw, ch);

        double camX = Math.sin(cameraYaw) * Math.sin(cameraPitch);
        double camZ = Math.cos(cameraYaw) * Math.sin(cameraPitch);
        double camH = Math.cos(cameraPitch);
        Color edge = Color.rgb(31, 27, 22, 0.22);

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

    private void render() {
        double w = mapCanvas.getWidth();
        double h = mapCanvas.getHeight();
        if (w <= 0 || h <= 0) return;

        GraphicsContext gc = mapCanvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);

        // Fond studio chaleureux par défaut (Jour = Le Comptoir), ou Blueprint Nuit au clic
        RadialGradient bg = new RadialGradient(
                0, 0,
                w / 2.0, h * 0.42,
                Math.max(w, h) * 0.78,
                false,
                CycleMethod.NO_CYCLE,
                new Stop(0.0, isWarmAmbiance ? Color.web("#1E293B") : Color.web("#FDFBF7")),
                new Stop(1.0, isWarmAmbiance ? Color.web("#0F172A") : Color.web("#EAE2D3"))
        );
        gc.setFill(bg);
        gc.fillRect(0, 0, w, h);

        updateCompassNeedle();

        if (isView3D) {
            render3DIsometric(gc, w, h);
        } else {
            render2DPlan(gc, w, h);
        }
    }

    private void updateCompassNeedle() {
        if (compassCanvas == null || lblOrientation == null) return;
        GraphicsContext gc = compassCanvas.getGraphicsContext2D();
        double cw = compassCanvas.getWidth();
        double ch = compassCanvas.getHeight();
        gc.clearRect(0, 0, cw, ch);

        double deg = (cameraYaw * 180.0 / Math.PI) + 45.0;
        double rad = Math.toRadians(deg);

        // Cadran circulaire
        gc.setStroke(Color.web("#A89E8E"));
        gc.setLineWidth(1.4);
        gc.strokeOval(1, 1, cw - 2, ch - 2);

        double cx = cw / 2.0;
        double cy = ch / 2.0;
        double len = cw * 0.38;

        double nx = cx + Math.sin(rad) * len;
        double ny = cy - Math.cos(rad) * len;
        double sx = cx - Math.sin(rad) * len;
        double sy = cy + Math.cos(rad) * len;

        // Pointe Nord (Terracotta/Rouge)
        gc.setStroke(Color.web("#C85A32"));
        gc.setLineWidth(2.4);
        gc.strokeLine(cx, cy, nx, ny);

        // Pointe Sud
        gc.setStroke(Color.web("#665E53"));
        gc.setLineWidth(2.2);
        gc.strokeLine(cx, cy, sx, sy);

        double normDeg = (deg % 360.0 + 360.0) % 360.0;
        if (normDeg >= 315 || normDeg < 45) {
            lblOrientation.setText("Vue Nord (Verrière)");
        } else if (normDeg >= 45 && normDeg < 135) {
            lblOrientation.setText("Vue Ouest (Entrée)");
        } else if (normDeg >= 135 && normDeg < 225) {
            lblOrientation.setText("Vue Sud (Fenêtres)");
        } else {
            lblOrientation.setText("Vue Est (Linéaire)");
        }
    }

    private void render3DIsometric(GraphicsContext gc, double cw, double ch) {
        drawFloorParquet(gc, cw, ch);
        drawArchitectureFeatures(gc, cw, ch);

        // Tri des meubles en profondeur (depth-sorting physique)
        List<ZoneBcd> sorted = new ArrayList<>(planService.getAllZones());
        sorted.sort((a, b) -> {
            Point3D pa = project3d(a.getCenterX(), a.getCenterZ(), a.getHauteur() / 2.0, cw, ch);
            Point3D pb = project3d(b.getCenterX(), b.getCenterZ(), b.getHauteur() / 2.0, cw, ch);
            return Double.compare(pa.depth, pb.depth);
        });

        for (ZoneBcd z : sorted) {
            boolean isSelected = z.equals(selectedZone);
            boolean isHovered = z.equals(hoveredZone);
            boolean isMatched = matchedZoneIds.contains(z.getId());
            boolean isDimmed = !matchedZoneIds.isEmpty() && !isMatched && !isSelected;

            gc.setGlobalAlpha(isDimmed ? 0.25 : 1.0);
            drawFurniture3D(gc, z, cw, ch, isHovered, isSelected);
            gc.setGlobalAlpha(1.0);
        }

        // Numéros circulaires 1..11 + repère "VOUS ÊTES ICI" + étiquettes flottantes
        for (ZoneBcd z : sorted) {
            boolean isSelected = z.equals(selectedZone);
            boolean isMatched = matchedZoneIds.contains(z.getId());
            boolean isDimmed = !matchedZoneIds.isEmpty() && !isMatched && !isSelected;
            if (isDimmed) continue;

            if (btnToggleLabels.isSelected()) {
                drawShelfLabelBadge(gc, z, cw, ch, isSelected);
            } else if (z.hasNumero()) {
                drawZoneNumberDisc(gc, z, cw, ch, isSelected || isMatched);
            }
        }

        if (pinnedZone != null) {
            drawHighlightedPin(gc, cw, ch);
        }
    }

    private void drawFloorParquet(GraphicsContext gc, double cw, double ch) {
        double rw = PlanBcdService.ROOM_WIDTH;
        double rd = PlanBcdService.ROOM_DEPTH;

        // Ombre portée du socle
        Point3D sh0 = project3d(0.18, -0.14, -0.24, cw, ch);
        Point3D sh1 = project3d(rw + 0.22, -0.14, -0.24, cw, ch);
        Point3D sh2 = project3d(rw + 0.22, rd + 0.16, -0.24, cw, ch);
        Point3D sh3 = project3d(0.18, rd + 0.16, -0.24, cw, ch);
        drawQuad3D(gc, sh0, sh1, sh2, sh3, Color.rgb(31, 27, 22, isWarmAmbiance ? 0.35 : 0.12), null, 0);

        // Socle 3D de la pièce
        drawBox(gc, -0.16, rw + 0.16, -0.16, rd + 0.16, -0.20, 0.0,
                isWarmAmbiance ? Color.web("#334155") : Color.web("#D6C9B4"),
                isWarmAmbiance ? Color.web("#1E293B") : Color.web("#B3A289"), 0.8, cw, ch);

        Point3D p0 = project3d(0, 0, 0, cw, ch);
        Point3D p1 = project3d(rw, 0, 0, cw, ch);
        Point3D p2 = project3d(rw, rd, 0, cw, ch);
        Point3D p3 = project3d(0, rd, 0, cw, ch);
        drawQuad3D(gc, p0, p1, p2, p3,
                isWarmAmbiance ? Color.web("#2A374A") : Color.web("#E7D9C1"),
                isWarmAmbiance ? Color.web("#475569") : Color.web("#C8B9A2"), 1.2);

        // Lames de parquet
        gc.setStroke(isWarmAmbiance ? Color.rgb(255, 255, 255, 0.06) : Color.rgb(120, 95, 65, 0.13));
        gc.setLineWidth(1.0);
        for (double x = 0.5; x < rw; x += 0.5) {
            Point3D a = project3d(x, 0, 0.002, cw, ch);
            Point3D b = project3d(x, rd, 0.002, cw, ch);
            gc.strokeLine(a.sx, a.sy, b.sx, b.sy);
        }
        for (double z = 1.0; z < rd; z += 1.0) {
            for (int seg = 0; seg < 9; seg++) {
                double sx0 = seg + (Math.round(z) % 2 == 0 ? 0.0 : 0.5);
                if (sx0 >= rw) continue;
                double sx1 = Math.min(rw, sx0 + 0.5);
                Point3D a = project3d(sx0, z, 0.002, cw, ch);
                Point3D b = project3d(sx1, z, 0.002, cw, ch);
                gc.strokeLine(a.sx, a.sy, b.sx, b.sy);
            }
        }

        if (!isWarmAmbiance) {
            Point3D sun0 = project3d(0.6, 5.6, 0.004, cw, ch);
            Point3D sun1 = project3d(8.4, 5.6, 0.004, cw, ch);
            Point3D sun2 = project3d(8.4, 7.45, 0.004, cw, ch);
            Point3D sun3 = project3d(0.6, 7.45, 0.004, cw, ch);
            drawQuad3D(gc, sun0, sun1, sun2, sun3, Color.web("#FEF3C7", 0.24), null, 0);
        }

        // Paillasson d'accueil porte d'entrée
        Point3D m0 = project3d(0.85, 0.08, 0.008, cw, ch);
        Point3D m1 = project3d(1.95, 0.08, 0.008, cw, ch);
        Point3D m2 = project3d(1.95, 0.85, 0.008, cw, ch);
        Point3D m3 = project3d(0.85, 0.85, 0.008, cw, ch);
        drawQuad3D(gc, m0, m1, m2, m3, Color.web("#2563EB"), Color.web("#93C5FD"), 1.2);

        // Tapis bleu coin lecture
        Point3D r0 = project3d(6.5, 5.6, 0.008, cw, ch);
        Point3D r1 = project3d(8.1, 5.6, 0.008, cw, ch);
        Point3D r2 = project3d(8.1, 7.3, 0.008, cw, ch);
        Point3D r3 = project3d(6.5, 7.3, 0.008, cw, ch);
        drawQuad3D(gc, r0, r1, r2, r3, Color.web("#38BDF8", 0.65), Color.web("#BAE6FD"), 1.6);
    }

    private void drawArchitectureFeatures(GraphicsContext gc, double cw, double ch) {
        double rw = PlanBcdService.ROOM_WIDTH;
        double rd = PlanBcdService.ROOM_DEPTH;
        double wallH = 2.02;
        double camX = Math.sin(cameraYaw) * Math.sin(cameraPitch);
        double camZ = Math.cos(cameraYaw) * Math.sin(cameraPitch);
        Color wallTop = isWarmAmbiance ? Color.web("#475569") : Color.web("#F2EDE3");
        Color wallSide = isWarmAmbiance ? Color.web("#334155") : Color.web("#D7CEC0");
        Color sillTop = isWarmAmbiance ? Color.web("#334155") : Color.web("#EFEAE0");

        // Mur Nord (z = 0) : porte bois + verrière jaune
        if (camZ > -0.18) {
            drawBox(gc, -0.16, 0.80, -0.16, 0.0, 0, wallH, wallTop, wallSide, 0.8, cw, ch);
            drawBox(gc, 0.80, 2.00, -0.12, -0.02, 0, 1.94, Color.web("#C68B59"), Color.web("#9A653A"), 0.8, cw, ch);
            Point3D handle = project3d(1.82, 0.01, 0.96, cw, ch);
            gc.setFill(Color.web("#FDE047"));
            gc.fillOval(handle.sx - 2.5, handle.sy - 2.5, 5, 5);

            drawBox(gc, 2.00, rw + 0.16, -0.16, 0.0, 0, 0.84, sillTop, wallSide, 0.8, cw, ch);
            drawBox(gc, 2.00, rw + 0.16, -0.16, 0.0, 1.88, wallH, Color.web("#F59E0B"), Color.web("#D97706"), 0.8, cw, ch);
            for (double mx = 2.05; mx <= rw; mx += 1.15) {
                drawBox(gc, mx, Math.min(rw, mx + 0.07), -0.14, 0.0, 0.84, 1.88, Color.web("#F59E0B"), Color.web("#D97706"), 0.6, cw, ch);
            }
            Point3D g0 = project3d(2.07, -0.04, 0.84, cw, ch);
            Point3D g1 = project3d(rw, -0.04, 0.84, cw, ch);
            Point3D g2 = project3d(rw, -0.04, 1.88, cw, ch);
            Point3D g3 = project3d(2.07, -0.04, 1.88, cw, ch);
            drawQuad3D(gc, g0, g1, g2, g3, Color.web("#BAE6FD", 0.34), Color.web("#93C5FD", 0.55), 1.0);
        }

        // Mur Ouest
        if (camX > -0.18) {
            drawBox(gc, -0.16, 0.0, 0.0, rd, 0, wallH, wallTop, wallSide, 0.8, cw, ch);
            drawBox(gc, 0.0, 0.04, 0.0, rd, 0, 0.14, Color.web("#C8B9A2"), Color.web("#B3A289"), 0.4, cw, ch);
        }

        // Mur Est
        if (camX < 0.18) {
            drawBox(gc, rw, rw + 0.16, 0.0, rd, 0, wallH,
                    isWarmAmbiance ? Color.web("#334155") : Color.web("#EAE4D7"),
                    isWarmAmbiance ? Color.web("#1E293B") : Color.web("#CFC4B2"), 0.8, cw, ch);
            drawBox(gc, rw - 0.04, rw, 0.0, rd, 0, 0.14, Color.web("#C8B9A2"), Color.web("#B3A289"), 0.4, cw, ch);
        }

        // Mur Sud : grandes fenêtres extérieures
        if (camZ < 0.18) {
            drawBox(gc, -0.16, rw + 0.16, rd, rd + 0.16, 0, 0.72, sillTop, wallSide, 0.8, cw, ch);
            Point3D s0 = project3d(0.0, rd + 0.04, 0.72, cw, ch);
            Point3D s1 = project3d(rw, rd + 0.04, 0.72, cw, ch);
            Point3D s2 = project3d(rw, rd + 0.04, 1.88, cw, ch);
            Point3D s3 = project3d(0.0, rd + 0.04, 1.88, cw, ch);
            drawQuad3D(gc, s0, s1, s2, s3, Color.web("#7DD3FC", 0.38), Color.web("#E2E8F0", 0.85), 1.2);
            for (double mx = 1.5; mx < rw; mx += 1.5) {
                drawBox(gc, mx, mx + 0.07, rd, rd + 0.12, 0.72, 1.88, Color.WHITE, Color.web("#CBD5E1"), 0.5, cw, ch);
            }
        }
    }

    private void drawFurniture3D(GraphicsContext gc, ZoneBcd z, double cw, double ch, boolean isHovered, boolean isSelected) {
        // Ombre de contact au sol
        Point3D s0 = project3d(z.getX1() + 0.08, z.getZ1() - 0.06, 0.009, cw, ch);
        Point3D s1 = project3d(z.getX2() + 0.11, z.getZ1() - 0.06, 0.009, cw, ch);
        Point3D s2 = project3d(z.getX2() + 0.11, z.getZ2() - 0.03, 0.009, cw, ch);
        Point3D s3 = project3d(z.getX1() + 0.08, z.getZ2() - 0.03, 0.009, cw, ch);
        drawQuad3D(gc, s0, s1, s2, s3, Color.rgb(31, 27, 22, isSelected || isHovered ? 0.24 : 0.14), null, 0);

        if (isSelected) {
            drawSelectionHalo(gc, z, cw, ch);
        }

        double lift = isHovered && !isSelected ? 0.10 : 0.0;

        if (z.getCategorie() == CategorieMobilier.SHELF) {
            drawBookShelf(gc, z, lift, cw, ch, isHovered, isSelected);
        } else if (z.getCategorie() == CategorieMobilier.BIN) {
            drawBookBin(gc, z, lift, cw, ch, isHovered, isSelected);
        } else if (z.getId().equals("m-bureau")) {
            drawReceptionDesk(gc, z, lift, cw, ch, isHovered, isSelected);
        } else if (z.getId().equals("m-table")) {
            drawReadingTable(gc, z, lift, cw, ch, isHovered, isSelected);
        } else if (z.getId().equals("m-chaises")) {
            drawChairs(gc, z, lift, cw, ch);
        } else if (z.getId().equals("m-canape")) {
            drawSofa(gc, z, lift, cw, ch, isHovered, isSelected);
        } else if (z.getId().equals("m-poufs")) {
            drawPoufs(gc, z, lift, cw, ch, isHovered, isSelected);
        } else {
            drawCart(gc, z, lift, cw, ch, isHovered, isSelected);
        }
    }

    private void drawSelectionHalo(GraphicsContext gc, ZoneBcd z, double cw, double ch) {
        double pad = 0.18;
        Point3D p0 = project3d(z.getX1() - pad, z.getZ1() - pad, 0.02, cw, ch);
        Point3D p1 = project3d(z.getX2() + pad, z.getZ1() - pad, 0.02, cw, ch);
        Point3D p2 = project3d(z.getX2() + pad, z.getZ2() + pad, 0.02, cw, ch);
        Point3D p3 = project3d(z.getX1() - pad, z.getZ2() + pad, 0.02, cw, ch);

        drawQuad3D(gc, p0, p1, p2, p3, Color.web("#FDE047", 0.34), null, 0);

        gc.setStroke(Color.web("#D49B28"));
        gc.setLineWidth(2.4);
        gc.setLineDashes(6.0, 4.0);
        gc.strokePolygon(new double[]{p0.sx, p1.sx, p2.sx, p3.sx},
                         new double[]{p0.sy, p1.sy, p2.sy, p3.sy}, 4);
        gc.setLineDashes(null);
    }

    private void drawBookShelf(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        boolean isGreen = z.getStyle3d().contains("green");
        Color frameTop = isSelected ? Color.web("#34D399") : (isHovered ? Color.web("#FDE047") : (isGreen ? Color.web("#34D399") : Color.web("#FBBF24")));
        Color frameSide = isSelected ? Color.web("#1E5139") : (isHovered ? Color.web("#D49B28") : (isGreen ? Color.web("#059669") : Color.web("#D97706")));
        double sw = isSelected || isHovered ? 1.4 : 0.8;

        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2(), H = z.getHauteur();
        boolean horiz = z.getWidth() >= z.getDepth();

        drawBox(gc, x1, x2, z1, z2, baseZ, baseZ + 0.10, Color.web("#E2DBD0"), Color.web("#94A3B8"), sw, cw, ch);
        if (horiz) {
            drawBox(gc, x1 + 0.05, x2 - 0.05, z1 + 0.06, z2 - 0.06, baseZ + 0.10, baseZ + H - 0.05,
                    Color.web("#EFEAE0"), Color.web("#CFC6B8"), 0.5, cw, ch);
            drawBox(gc, x1, x1 + 0.06, z1, z2, baseZ + 0.10, baseZ + H - 0.05, frameTop, frameSide, sw, cw, ch);
            drawBox(gc, x2 - 0.06, x2, z1, z2, baseZ + 0.10, baseZ + H - 0.05, frameTop, frameSide, sw, cw, ch);
        } else {
            drawBox(gc, x1 + 0.06, x2 - 0.06, z1 + 0.05, z2 - 0.05, baseZ + 0.10, baseZ + H - 0.05,
                    Color.web("#EFEAE0"), Color.web("#CFC6B8"), 0.5, cw, ch);
            drawBox(gc, x1, x2, z1, z1 + 0.06, baseZ + 0.10, baseZ + H - 0.05, frameTop, frameSide, sw, cw, ch);
            drawBox(gc, x1, x2, z2 - 0.06, z2, baseZ + 0.10, baseZ + H - 0.05, frameTop, frameSide, sw, cw, ch);
        }

        double camX = Math.sin(cameraYaw) * Math.sin(cameraPitch);
        double camZ = Math.cos(cameraYaw) * Math.sin(cameraPitch);
        Color[] bookColors = {
                Color.web("#EF4444"), Color.web("#3B82F6"), Color.web("#10B981"),
                Color.web("#F59E0B"), Color.web("#8B5CF6"), Color.web("#EC4899"), Color.web("#06B6D4")
        };
        int tiers = 3;
        for (int t = 0; t < tiers; t++) {
            double shelfY = baseZ + 0.14 + t * ((H - 0.24) / tiers);
            drawBox(gc, x1 + 0.03, x2 - 0.03, z1 + 0.03, z2 - 0.03, shelfY, shelfY + 0.035,
                    Color.web("#F1F5F9"), Color.web("#CBD5E1"), 0.4, cw, ch);

            double bookBaseY = shelfY + 0.035;
            if (horiz) {
                int count = Math.min(18, Math.max(8, (int) (z.getWidth() * 8)));
                double span = (x2 - x1 - 0.16) / count;
                if (camZ > 0) drawShelfRowBooks(gc, bookColors, x1 + 0.08, z2 - 0.015, span, 0, count, bookBaseY, t, z.getNumero(), true, cw, ch);
                if (camZ < 0) drawShelfRowBooks(gc, bookColors, x1 + 0.08, z1 + 0.015, span, 0, count, bookBaseY, t + 1, z.getNumero(), true, cw, ch);
            } else {
                int count = Math.min(24, Math.max(8, (int) (z.getDepth() * 7)));
                double span = (z2 - z1 - 0.16) / count;
                if (!z.getStyle3d().contains("wall") && camX > 0) {
                    drawShelfRowBooks(gc, bookColors, x2 - 0.015, z1 + 0.08, 0, span, count, bookBaseY, t, z.getNumero(), false, cw, ch);
                }
                if (camX < 0) {
                    drawShelfRowBooks(gc, bookColors, x1 + 0.015, z1 + 0.08, 0, span, count, bookBaseY, t + 1, z.getNumero(), false, cw, ch);
                }
            }
        }

        drawBox(gc, x1, x2, z1, z2, baseZ + H - 0.06, baseZ + H, frameTop, frameSide, sw, cw, ch);
    }

    private void drawShelfRowBooks(GraphicsContext gc, Color[] palette, double startX, double startZ,
                                   double stepX, double stepZ, int count, double baseY, int tierIdx,
                                   Integer zoneNum, boolean alongX, double cw, double ch) {
        int seed = (zoneNum != null ? zoneNum * 7 : 13) + tierIdx * 11;
        for (int i = 0; i < count; i++) {
            double bh = 0.17 + ((seed + i * 5) % 4) * 0.026;
            Color col = palette[(seed + i * 3) % palette.length];
            double bx0 = startX + i * stepX;
            double bz0 = startZ + i * stepZ;
            double bx1 = alongX ? bx0 + stepX * 0.86 : bx0;
            double bz1 = alongX ? bz0 : bz0 + stepZ * 0.86;
            Point3D p0 = project3d(bx0, bz0, baseY, cw, ch);
            Point3D p1 = project3d(bx1, bz1, baseY, cw, ch);
            Point3D p2 = project3d(bx1, bz1, baseY + bh, cw, ch);
            Point3D p3 = project3d(bx0, bz0, baseY + bh, cw, ch);
            drawQuad3D(gc, p0, p1, p2, p3, col, Color.rgb(31, 27, 22, 0.25), 0.55);
        }
    }

    private void drawBookBin(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        boolean isWood = z.getStyle3d().contains("wood");
        boolean isGreen = z.getStyle3d().contains("green");
        boolean isWhite = z.getStyle3d().contains("white");

        Color bodyTop = isSelected ? Color.web("#34D399")
                : (isWood ? Color.web("#E2B070") : (isGreen ? Color.web("#34D399") : (isWhite ? Color.web("#F8FAFC") : Color.web("#FBBF24"))));
        Color bodySide = isSelected ? Color.web("#1E5139")
                : (isWood ? Color.web("#B47932") : (isGreen ? Color.web("#059669") : (isWhite ? Color.web("#CBD5E1") : Color.web("#D97706"))));
        double sw = isSelected || isHovered ? 1.3 : 0.75;

        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2(), H = z.getHauteur();
        drawBox(gc, x1 + 0.04, x2 - 0.04, z1 + 0.04, z2 - 0.04, baseZ, baseZ + 0.14, Color.web("#94A3B8"), Color.web("#64748B"), 0.5, cw, ch);
        drawBox(gc, x1, x2, z1, z2, baseZ + 0.14, baseZ + H, bodyTop, bodySide, sw, cw, ch);

        Point3D in0 = project3d(x1 + 0.07, z1 + 0.07, baseZ + H + 0.004, cw, ch);
        Point3D in1 = project3d(x2 - 0.07, z1 + 0.07, baseZ + H + 0.004, cw, ch);
        Point3D in2 = project3d(x2 - 0.07, z2 - 0.07, baseZ + H + 0.004, cw, ch);
        Point3D in3 = project3d(x1 + 0.07, z2 - 0.07, baseZ + H + 0.004, cw, ch);
        drawQuad3D(gc, in0, in1, in2, in3, Color.web("#475569", 0.35), Color.rgb(31, 27, 22, 0.25), 0.7);

        Color[] bookColors = {Color.web("#EF4444"), Color.web("#3B82F6"), Color.web("#10B981"), Color.web("#F59E0B"), Color.web("#8B5CF6")};
        int cols = Math.max(2, (int) Math.round(z.getWidth() / 0.35));
        int rows = Math.max(2, (int) Math.round(z.getDepth() / 0.35));
        double cwSpan = (z.getWidth() - 0.18) / cols;
        double cdSpan = (z.getDepth() - 0.18) / rows;
        int idx = z.getNumero() != null ? z.getNumero() : 1;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double bx = x1 + 0.09 + c * cwSpan;
                double bz = z1 + 0.09 + r * cdSpan;
                Color bkCol = bookColors[(idx + r * 3 + c) % bookColors.length];
                drawBox(gc, bx, bx + cwSpan * 0.82, bz, bz + cdSpan * 0.72,
                        baseZ + H - 0.02, baseZ + H + 0.09 + ((r + c) % 2) * 0.03, bkCol, shade(bkCol, -0.18), 0.45, cw, ch);
            }
        }
    }

    private void drawReceptionDesk(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2();
        Color topFrame = isSelected ? Color.web("#34D399") : Color.web("#FBBF24");
        Color sideFrame = isSelected ? Color.web("#1E5139") : Color.web("#D97706");
        drawBox(gc, x1 + 0.04, x2 - 0.04, z1 + 0.04, z1 + 0.42, baseZ, baseZ + 0.71, topFrame, sideFrame, 0.7, cw, ch);
        drawBox(gc, x1 + 0.04, x2 - 0.04, z2 - 0.42, z2 - 0.04, baseZ, baseZ + 0.71, topFrame, sideFrame, 0.7, cw, ch);
        drawBox(gc, x1, x2, z1, z2, baseZ + 0.71, baseZ + 0.76, Color.web("#FAF6ED"), Color.web("#D7CEC0"), 0.9, cw, ch);

        double mx = x1 + 0.25, mz = z.getCenterZ() - 0.24;
        drawBox(gc, mx + 0.08, mx + 0.20, mz + 0.18, mz + 0.30, baseZ + 0.76, baseZ + 0.86, Color.web("#475569"), Color.web("#1E293B"), 0.6, cw, ch);
        drawBox(gc, mx, mx + 0.09, mz, mz + 0.48, baseZ + 0.85, baseZ + 1.18, Color.web("#334155"), Color.web("#0F172A"), 0.7, cw, ch);
        Point3D scr0 = project3d(mx + 0.095, mz + 0.04, baseZ + 0.88, cw, ch);
        Point3D scr1 = project3d(mx + 0.095, mz + 0.44, baseZ + 0.88, cw, ch);
        Point3D scr2 = project3d(mx + 0.095, mz + 0.44, baseZ + 1.15, cw, ch);
        Point3D scr3 = project3d(mx + 0.095, mz + 0.04, baseZ + 1.15, cw, ch);
        drawQuad3D(gc, scr0, scr1, scr2, scr3, Color.web("#38BDF8"), Color.web("#E0F2FE"), 0.8);
        drawBox(gc, mx + 0.22, mx + 0.38, mz + 0.08, mz + 0.40, baseZ + 0.76, baseZ + 0.785, Color.web("#334155"), Color.web("#1E293B"), 0.5, cw, ch);
    }

    private void drawReadingTable(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2();
        double[][] legs = {{x1 + 0.05, z1 + 0.05}, {x2 - 0.13, z1 + 0.05}, {x1 + 0.05, z2 - 0.13}, {x2 - 0.13, z2 - 0.13}};
        for (double[] leg : legs) {
            drawBox(gc, leg[0], leg[0] + 0.08, leg[1], leg[1] + 0.08, baseZ, baseZ + 0.70, Color.web("#FBBF24"), Color.web("#D97706"), 0.6, cw, ch);
        }
        drawBox(gc, x1 + 0.18, x2 - 0.18, z1 + 0.25, z.getCenterZ() - 0.06, baseZ + 0.04, baseZ + 0.34,
                Color.web("#E0F2FE", 0.75), Color.web("#93C5FD", 0.75), 0.7, cw, ch);
        drawBox(gc, x1 + 0.18, x2 - 0.18, z.getCenterZ() + 0.06, z2 - 0.25, baseZ + 0.04, baseZ + 0.34,
                Color.web("#E0F2FE", 0.75), Color.web("#93C5FD", 0.75), 0.7, cw, ch);
        drawBox(gc, x1, x2, z1, z2, baseZ + 0.70, baseZ + 0.75,
                isSelected ? Color.web("#E7F0EC") : Color.web("#F8FAFC"), Color.web("#CBD5E1"), 0.9, cw, ch);
    }

    private void drawChairs(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch) {
        Color[] seatColors = {Color.web("#10B981"), Color.web("#38BDF8"), Color.web("#38BDF8")};
        double span = z.getWidth() / 3.0;
        for (int i = 0; i < 3; i++) {
            double cx1 = z.getX1() + i * span + 0.06;
            double cx2 = z.getX1() + (i + 1) * span - 0.06;
            Color col = seatColors[i];
            drawBox(gc, cx1 + 0.04, cx2 - 0.04, z.getZ1() + 0.04, z.getZ2() - 0.04, baseZ, baseZ + 0.42,
                    Color.web("#E2E8F0"), Color.web("#94A3B8"), 0.5, cw, ch);
            drawBox(gc, cx1, cx2, z.getZ1(), z.getZ2(), baseZ + 0.42, baseZ + 0.47, shade(col, 0.18), col, 0.7, cw, ch);
            drawBox(gc, cx1, cx2, z.getZ1(), z.getZ1() + 0.08, baseZ + 0.47, baseZ + 0.80, shade(col, 0.12), shade(col, -0.08), 0.7, cw, ch);
        }
    }

    private void drawSofa(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        double x1 = z.getX1(), x2 = z.getX2(), z1 = z.getZ1(), z2 = z.getZ2();
        Color top = isSelected ? Color.web("#34D399") : Color.web("#1E5139");
        Color side = Color.web("#143B28");
        drawBox(gc, x1, x2, z1, z2, baseZ, baseZ + 0.40, top, side, 0.8, cw, ch);
        drawBox(gc, x1, x2, z1, z1 + 0.18, baseZ + 0.40, baseZ + 0.76, shade(top, 0.12), side, 0.8, cw, ch);
        drawBox(gc, x1, x1 + 0.13, z1 + 0.18, z2, baseZ + 0.40, baseZ + 0.58, top, side, 0.7, cw, ch);
        drawBox(gc, x2 - 0.13, x2, z1 + 0.18, z2, baseZ + 0.40, baseZ + 0.58, top, side, 0.7, cw, ch);
    }

    private void drawPoufs(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        Color[] cols = {Color.web("#84CC16"), Color.web("#A3E635"), Color.web("#65A30D")};
        double[][] pos = {
                {z.getX1() + 0.08, z.getZ1() + 0.06},
                {z.getX1() + 0.62, z.getZ1() + 0.10},
                {z.getX1() + 0.36, z.getZ1() + 0.38}
        };
        for (int i = 0; i < pos.length; i++) {
            double px = pos[i][0], pz = pos[i][1];
            drawBox(gc, px, px + 0.42, pz, pz + 0.36, baseZ + 0.02, baseZ + 0.38, shade(cols[i], 0.16), cols[i], 0.8, cw, ch);
        }
    }

    private void drawCart(GraphicsContext gc, ZoneBcd z, double baseZ, double cw, double ch, boolean isHovered, boolean isSelected) {
        Color col = isSelected ? Color.web("#1E5139") : (isHovered ? Color.web("#94A3B8") : Color.web("#E2E8F0"));
        drawBox(gc, z.getX1(), z.getX2(), z.getZ1(), z.getZ2(), baseZ, baseZ + z.getHauteur(), Color.WHITE, col, 0.8, cw, ch);
    }

    private void drawZoneNumberDisc(GraphicsContext gc, ZoneBcd z, double cw, double ch, boolean highlight) {
        Point3D pin = project3d(z.getCenterX(), z.getCenterZ(), z.getHauteur() + 0.34, cw, ch);
        double r = highlight ? 12.5 : 10.0;
        gc.setFill(Color.rgb(31, 27, 22, 0.20));
        gc.fillOval(pin.sx - r + 1.5, pin.sy - r + 2.0, r * 2, r * 2);
        gc.setFill(highlight ? Color.web("#D49B28") : Color.WHITE);
        gc.fillOval(pin.sx - r, pin.sy - r, r * 2, r * 2);
        gc.setStroke(highlight ? Color.web("#8C610E") : Color.web("#D49B28"));
        gc.setLineWidth(2.0);
        gc.strokeOval(pin.sx - r, pin.sy - r, r * 2, r * 2);
        String code = z.getDisplayCode();
        gc.setFill(highlight ? Color.WHITE : Color.web("#1F1B16"));
        gc.setFont(Font.font("System", FontWeight.EXTRA_BOLD,
                code.length() > 1 ? (highlight ? 9.5 : 8.5) : (highlight ? 11 : 9.5)));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.fillText(code, pin.sx, pin.sy + 3.5);
    }

    private void drawShelfLabelBadge(GraphicsContext gc, ZoneBcd z, double cw, double ch, boolean isSelected) {
        if ("m-bureau".equals(z.getId())) {
            Point3D deskTop = project3d(z.getCenterX(), z.getCenterZ(), z.getHauteur() + 0.62, cw, ch);
            gc.setFill(Color.web("#0284C7"));
            gc.fillRoundRect(deskTop.sx - 48, deskTop.sy - 11, 96, 20, 10, 10);
            gc.setStroke(Color.WHITE);
            gc.setLineWidth(1.2);
            gc.strokeRoundRect(deskTop.sx - 48, deskTop.sy - 11, 96, 20, 10, 10);
            gc.setFill(Color.WHITE);
            gc.setFont(Font.font("System", FontWeight.BOLD, 9.5));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.fillText("💻 VOUS ÊTES ICI", deskTop.sx, deskTop.sy + 3);
            return;
        }

        Point3D pTop = project3d(z.getCenterX(), z.getCenterZ(), z.getHauteur() + 0.44, cw, ch);
        String text = (z.hasNumero() ? z.getDisplayCode() + ". " + z.getNomCourt() : z.getIcon() + " " + z.getNomCourt());
        gc.setFont(Font.font("System", FontWeight.BOLD, 10));

        Text t = new Text(text);
        t.setFont(gc.getFont());
        double tw = t.getLayoutBounds().getWidth();
        double pad = 8.0;
        double bw = tw + pad * 2.0;
        double bh = 20.0;
        double bx = pTop.sx - bw / 2.0;
        double by = pTop.sy - bh / 2.0;

        gc.setFill(Color.rgb(31, 27, 22, 0.14));
        gc.fillRoundRect(bx + 1, by + 2, bw, bh, 999, 999);
        gc.setFill(isSelected ? Color.web("#1E5139") : Color.rgb(255, 254, 251, 0.94));
        gc.fillRoundRect(bx, by, bw, bh, 999, 999);
        gc.setStroke(isSelected ? Color.web("#FDE047") : (z.hasNumero() ? Color.web("#D49B28") : Color.web("#D7CEC0")));
        gc.setLineWidth(isSelected ? 1.8 : 1.1);
        gc.strokeRoundRect(bx, by, bw, bh, 999, 999);

        gc.setFill(isSelected ? Color.WHITE : Color.web("#1F1B16"));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.fillText(text, pTop.sx, pTop.sy + 3.5);
    }

    private void drawHighlightedPin(GraphicsContext gc, double cw, double ch) {
        if (pinnedZone == null) return;
        Point3D top = project3d(pinnedZone.getCenterX(), pinnedZone.getCenterZ(), pinnedZone.getHauteur() + 0.75, cw, ch);
        double bounce = Math.sin(animationTick * 3.0) * 8.0;
        double py = top.sy + bounce;

        gc.setFill(Color.web("#EF4444"));
        gc.fillPolygon(new double[]{top.sx - 8, top.sx + 8, top.sx},
                       new double[]{py - 24, py - 24, py}, 3);
        gc.fillOval(top.sx - 12, py - 36, 24, 24);

        gc.setFill(Color.WHITE);
        gc.setFont(Font.font("System", FontWeight.BOLD, 12));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.fillText("📍", top.sx, py - 20);

        if (pinnedBookTitle != null) {
            String label = pinnedBookTitle + (pinnedBookCote != null ? " (" + pinnedBookCote + ")" : "");
            Text t = new Text(label);
            t.setFont(Font.font("System", FontWeight.BOLD, 11));
            double tw = t.getLayoutBounds().getWidth();
            double bw = tw + 16;
            double bh = 22;
            double bx = top.sx - bw / 2.0;
            double by = py - 64;

            gc.setFill(Color.rgb(15, 23, 42, 0.95));
            gc.fillRoundRect(bx, by, bw, bh, 6, 6);
            gc.setStroke(Color.web("#F59E0B"));
            gc.setLineWidth(1.5);
            gc.strokeRoundRect(bx, by, bw, bh, 6, 6);

            gc.setFill(Color.web("#FDE68A"));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.fillText(label, top.sx, by + 15);
        }
    }

    /* ── Moteur de Rendu 2D Architectural (Plan du Dessus CAD) ──────────── */

    private void render2DPlan(GraphicsContext gc, double cw, double ch) {
        double roomW = PlanBcdService.ROOM_WIDTH;
        double roomD = PlanBcdService.ROOM_DEPTH;

        double margin = 48.0;
        double scaleX = (cw - margin * 2) / roomW;
        double scaleY = (ch - margin * 2) / roomD;
        double scale = Math.min(scaleX, scaleY) * cameraZoom;

        double originX = (cw - roomW * scale) / 2.0 + panOffsetX;
        double originY = (ch - roomD * scale) / 2.0 + panOffsetY;

        // Sol 2D clair (Jour) ou blueprint sombre (Nuit)
        gc.setFill(isWarmAmbiance ? Color.web("#1E293B") : Color.web("#FAFAF8"));
        gc.fillRect(originX, originY, roomW * scale, roomD * scale);

        gc.setStroke(isWarmAmbiance ? Color.rgb(255, 255, 255, 0.08) : Color.rgb(120, 95, 65, 0.12));
        gc.setLineWidth(1.0);
        for (double x = 1.0; x < roomW; x += 1.0) {
            gc.strokeLine(originX + x * scale, originY, originX + x * scale, originY + roomD * scale);
        }
        for (double z = 1.0; z < roomD; z += 1.0) {
            gc.strokeLine(originX, originY + z * scale, originX + roomW * scale, originY + z * scale);
        }

        // Tapis bleu coin lecture en 2D aussi
        gc.setFill(Color.web("#BAE6FD", 0.55));
        gc.fillRoundRect(originX + 6.5 * scale, originY + 5.6 * scale, 1.6 * scale, 1.7 * scale, 10, 10);

        // Contour de la salle
        gc.setStroke(isWarmAmbiance ? Color.web("#475569") : Color.web("#D1C7B7"));
        gc.setLineWidth(2.5);
        gc.strokeRect(originX, originY, roomW * scale, roomD * scale);

        // Verrière jaune (Nord)
        gc.setStroke(Color.web("#EAB308"));
        gc.setLineWidth(5.0);
        gc.strokeLine(originX + 2.1 * scale, originY, originX + 8.8 * scale, originY);

        gc.setFont(Font.font("System", FontWeight.BOLD, 10));
        gc.setFill(isWarmAmbiance ? Color.web("#FCD34D") : Color.web("#8C610E"));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.fillText("VERRIÈRE JAUNE (COULOIR)", originX + 5.45 * scale, originY - 10);

        // Porte d'entrée
        gc.setFill(Color.web("#2563EB"));
        gc.fillRect(originX + 1.0 * scale, originY - 2, 1.0 * scale, 5);
        gc.fillText("PORTE D'ENTRÉE", originX + 1.5 * scale, originY - 10);

        // Fenêtres (Sud)
        gc.setStroke(Color.web("#38BDF8"));
        gc.setLineWidth(5.0);
        gc.strokeLine(originX + 0.4 * scale, originY + roomD * scale, originX + 8.6 * scale, originY + roomD * scale);
        gc.setFill(isWarmAmbiance ? Color.web("#38BDF8") : Color.web("#0284C7"));
        gc.fillText("GRANDES FENÊTRES EXTÉRIEURES", originX + 4.5 * scale, originY + roomD * scale + 18);

        // Dessin des meubles 2D
        for (ZoneBcd z : planService.getAllZones()) {
            double rx = originX + z.getX1() * scale;
            double ry = originY + z.getZ1() * scale;
            double rw = z.getWidth() * scale;
            double rh = z.getDepth() * scale;

            boolean isSelected = z.equals(selectedZone);
            boolean isHovered = z.equals(hoveredZone);
            boolean isMatched = matchedZoneIds.contains(z.getId());
            boolean isDimmed = !matchedZoneIds.isEmpty() && !isMatched && !isSelected;

            gc.setGlobalAlpha(isDimmed ? 0.28 : 1.0);

            Color fillColor = Color.web(z.getCategorie().getColorFill());
            Color strokeColor = Color.web(z.getCategorie().getColorStroke());
            if ("8".equals(z.getId())) {
                fillColor = Color.web("#BBF7D0");
                strokeColor = Color.web("#16A34A");
            }

            gc.setFill(fillColor);
            gc.fillRoundRect(rx, ry, rw, rh, 6, 6);

            if (isSelected) {
                gc.setStroke(Color.web("#60A5FA"));
                gc.setLineWidth(3.0);
            } else if (isMatched) {
                double pulse = 2.0 + Math.sin(animationTick * 2.0) * 1.5;
                gc.setStroke(Color.web("#F59E0B"));
                gc.setLineWidth(pulse);
            } else if (isHovered) {
                gc.setStroke(Color.WHITE);
                gc.setLineWidth(2.0);
            } else {
                gc.setStroke(strokeColor);
                gc.setLineWidth(1.5);
            }
            gc.strokeRoundRect(rx, ry, rw, rh, 6, 6);

            if (btnToggleLabels.isSelected()) {
                double cx = rx + rw / 2.0;
                double cy = ry + rh / 2.0;
                if (z.hasNumero()) {
                    double badgeR = Math.max(9, Math.min(13, 11 * cameraZoom));
                    gc.setFill(Color.rgb(15, 23, 42, 0.90));
                    gc.fillOval(cx - badgeR, cy - badgeR, badgeR * 2, badgeR * 2);
                    gc.setStroke(strokeColor);
                    gc.setLineWidth(1.2);
                    gc.strokeOval(cx - badgeR, cy - badgeR, badgeR * 2, badgeR * 2);

                    String code = z.getDisplayCode();
                    gc.setFill(Color.WHITE);
                    gc.setFont(Font.font("System", FontWeight.BOLD,
                            code.length() > 1 ? Math.max(8, badgeR * 0.88) : Math.max(9, badgeR * 1.1)));
                    gc.setTextAlign(TextAlignment.CENTER);
                    gc.fillText(code, cx, cy + badgeR * 0.36);
                } else {
                    gc.setFill(Color.web(z.getCategorie().getColorText()));
                    gc.setFont(Font.font("System", FontWeight.BOLD, Math.max(8, 10 * cameraZoom)));
                    gc.setTextAlign(TextAlignment.CENTER);
                    gc.fillText(z.getNomCourt(), cx, cy + 3);
                }
            }
            gc.setGlobalAlpha(1.0);
        }

        if (pinnedZone != null) {
            drawPin2D(gc, originX + pinnedZone.getCenterX() * scale, originY + pinnedZone.getCenterZ() * scale);
        }
    }

    private void drawPin2D(GraphicsContext gc, double x, double y) {
        double bounce = Math.sin(animationTick * 3.0) * 5.0;
        double py = y + bounce;

        gc.setFill(Color.web("#EF4444"));
        gc.fillPolygon(new double[]{x - 7, x + 7, x}, new double[]{py - 20, py - 20, py}, 3);
        gc.fillOval(x - 10, py - 30, 20, 20);

        gc.setFill(Color.WHITE);
        gc.setFont(Font.font("System", FontWeight.BOLD, 10));
        gc.setTextAlign(TextAlignment.CENTER);
        gc.fillText("📍", x, py - 16);
    }

    private static String computeCote(Livre l) {
        if (l == null) return "BCD";
        String genre = l.getGenre() != null ? l.getGenre().toUpperCase() : "ROM";
        String auteur = l.getAuteur() != null ? l.getAuteur().trim().toUpperCase() : "INC";
        String prefix = switch (genre) {
            case "BD", "BANDE DESSINÉE" -> "BD";
            case "DOCUMENTAIRE" -> "DOC";
            case "ALBUM" -> "ALB";
            case "CONTE" -> "CON";
            case "POÉSIE" -> "POE";
            case "THÉÂTRE" -> "THE";
            case "REVUE", "MAGAZINE" -> "REV";
            default -> "ROM";
        };
        char tri = PlanBcdService.getNomFamilleLettre(auteur);
        return prefix + " " + tri;
    }
}

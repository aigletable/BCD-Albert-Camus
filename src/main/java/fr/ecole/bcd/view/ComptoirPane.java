package fr.ecole.bcd.view;

import fr.ecole.bcd.MainApp;
import fr.ecole.bcd.database.EmpruntDao;
import fr.ecole.bcd.database.ExemplaireDao;
import fr.ecole.bcd.database.LivreDao;
import fr.ecole.bcd.database.UtilisateurDao;
import fr.ecole.bcd.model.Emprunt;
import fr.ecole.bcd.model.Exemplaire;
import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.model.Utilisateur;
import fr.ecole.bcd.model.Utilisateur.TypeCompte;
import fr.ecole.bcd.service.BadgeEleveService;
import fr.ecole.bcd.service.EmpruntService;
import fr.ecole.bcd.service.EmpruntService.RegleMetierException;
import fr.ecole.bcd.service.SessionContext;
import fr.ecole.bcd.service.SoundService;
import fr.ecole.bcd.view.IconHelper.Icon;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Vue principale « Le Comptoir » côte à côte :
 * <ul>
 *   <li>Colonne gauche : Scan / recherche élève + fiche & sac de l'élève actif + prêt direct.</li>
 *   <li>Colonne droite : Retours express à la douchette + assistant de rangement 3 étapes ({@link BcdSpatialGuidePane}).</li>
 * </ul>
 */
public class ComptoirPane extends GridPane {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final EmpruntService empruntService = new EmpruntService();
    private final EmpruntDao empruntDao = new EmpruntDao();
    private final UtilisateurDao utilisateurDao = new UtilisateurDao();
    private final LivreDao livreDao = new LivreDao();
    private final ExemplaireDao exemplaireDao = new ExemplaireDao();

    private final BcdSpatialGuidePane spatialGuide = new BcdSpatialGuidePane();

    // Colonne gauche : Scan & Sac Élève (Mode rafale 2 étapes)
    private VBox scanHeroCard;
    private final TextField scanHeroField = new TextField();
    private final Label badgeScan = new Label("👤 ÉLÈVE");
    private final Button btnValiderScan = new Button("Choisir");
    private final Button step1Pill = new Button("1. Choisir un élève");
    private final Label step2Pill = new Label("2. Bipez le livre");
    private final Button btnNextStudent = new Button("👤 Élève suivant ➔");
    private final Label pillsPrefix = new Label("Élèves :");
    private final HBox scanFeedbackBar = new HBox(8);
    private final Label scanFeedbackText = new Label();
    private final HBox scanFeedbackActions = new HBox(6);
    private final FlowPane studentPillsFlow = new FlowPane(6, 6);

    private final Label studentAvatarLabel = new Label();
    private final Label studentNameLabel = new Label("Sélectionnez un élève");
    private final Label studentSubLabel = new Label("Cliquez sur une pilule ou scannez une carte");
    private final Label quotaLabel = new Label("0 / 3 livres");
    private final ProgressBar quotaBar = new ProgressBar(0);
    private final Button btnPrintActiveBadge = new Button("🪪 Badge");

    private final VBox loansListBox = new VBox(8);

    // Suggestions rapides de livres depuis le catalogue
    private final VBox bookQuickResultsBox = new VBox(5);

    // Colonne droite : Retours Express
    private final TextField expressReturnField = new TextField();
    private final Label expressReturnFeedback = new Label();

    private enum LeftCardMode {
        BAG,
        ALL_LOANS
    }

    private enum LoansFilter {
        ALL,
        LATE,
        TODAY
    }

    // Bandeau haut KPIs + Actions rapides (ex-onglet Liste & Bilan)
    private final Button btnKpiEnCours = new Button("📖 0 en cours");
    private final Button btnKpiRetards = new Button("⏰ 0 retard");
    private final Button btnKpiToday = new Button("📅 0 du jour");

    // Mode bas-gauche : Sac élève <-> Liste complète de tous les prêts
    private final Button btnModeBag = new Button("🎒 Sac de l'élève");
    private final Button btnModeAllLoans = new Button("📋 Tous les prêts (0)");
    private final VBox bagViewBox = new VBox(10);
    private final VBox allLoansViewBox = new VBox(8);

    private final TextField allLoansSearchField = new TextField();
    private final Button btnFilterAll = new Button("Tous");
    private final Button btnFilterLate = new Button("⚠️ En retard");
    private final Button btnFilterToday = new Button("📅 Aujourd'hui");
    private final VBox allLoansListBox = new VBox(7);

    private LeftCardMode leftCardMode = LeftCardMode.BAG;
    private LoansFilter loansFilter = LoansFilter.ALL;

    private List<Utilisateur> scopedStudents = new ArrayList<>();
    private List<Emprunt> scopedActiveLoans = new ArrayList<>();
    private Map<String, Integer> activeLoanCounts = new HashMap<>();
    private Utilisateur selectedStudent = null;

    public ComptoirPane() {
        getStyleClass().add("comptoir-root");
        setHgap(16);
        setVgap(10);
        setPadding(new Insets(12, 22, 14, 22));

        ColumnConstraints colLeft = new ColumnConstraints();
        colLeft.setPercentWidth(51);
        colLeft.setHgrow(Priority.ALWAYS);
        ColumnConstraints colRight = new ColumnConstraints();
        colRight.setPercentWidth(49);
        colRight.setHgrow(Priority.ALWAYS);
        getColumnConstraints().addAll(colLeft, colRight);

        RowConstraints rowStrip = new RowConstraints();
        rowStrip.setVgrow(Priority.NEVER);
        RowConstraints rowFull = new RowConstraints();
        rowFull.setVgrow(Priority.ALWAYS);
        getRowConstraints().addAll(rowStrip, rowFull);

        Node topStrip = buildTopStrip();
        VBox leftCol = buildLeftColumn();
        VBox rightCol = buildRightColumn();

        add(topStrip, 0, 0, 2, 1);
        add(leftCol, 0, 1);
        add(rightCol, 1, 1);

        loadData();
        Platform.runLater(() -> scanHeroField.requestFocus());
    }

    private HBox buildTopStrip() {
        btnKpiEnCours.getStyleClass().add("kpi-chip-btn");
        btnKpiRetards.getStyleClass().add("kpi-chip-btn");
        btnKpiToday.getStyleClass().add("kpi-chip-btn");

        btnKpiEnCours.setOnAction(e -> openAllLoansWithFilter(LoansFilter.ALL));
        btnKpiRetards.setOnAction(e -> openAllLoansWithFilter(LoansFilter.LATE));
        btnKpiToday.setOnAction(e -> openAllLoansWithFilter(LoansFilter.TODAY));

        FlowPane leftKpis = new FlowPane(8, 6, btnKpiEnCours, btnKpiRetards, btnKpiToday);
        leftKpis.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(leftKpis, Priority.SOMETIMES);

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        Button btnPanier = new Button("🧺 Panier Enseignant");
        btnPanier.getStyleClass().addAll("btn-outline", "btn-sm");
        btnPanier.setOnAction(e -> {
            Object ctrl = MainApp.getTabController("Prêts");
            if (ctrl instanceof fr.ecole.bcd.controller.PretsController pc) {
                pc.openPretPanier();
                loadData();
                MainApp.refreshHeaderKpisGlobal();
            }
        });

        Button btnBilan = new Button("📊 Bilan & Stats");
        btnBilan.getStyleClass().addAll("btn-outline", "btn-sm");
        btnBilan.setOnAction(e -> {
            Object ctrl = MainApp.getTabController("Prêts");
            if (ctrl instanceof fr.ecole.bcd.controller.PretsController pc) {
                pc.openBilanActivite();
            }
        });

        Button btnExport = new Button("📤 Exporter retards");
        btnExport.getStyleClass().addAll("btn-outline", "btn-sm");
        btnExport.setOnAction(e -> {
            Object ctrl = MainApp.getTabController("Prêts");
            if (ctrl instanceof fr.ecole.bcd.controller.PretsController pc) {
                pc.openExportRetards();
            }
        });

        FlowPane rightActions = new FlowPane(8, 6, btnPanier, btnBilan, btnExport);
        rightActions.setAlignment(Pos.CENTER_RIGHT);
        HBox.setHgrow(rightActions, Priority.SOMETIMES);

        HBox strip = new HBox(10, leftKpis, sp, rightActions);
        strip.getStyleClass().add("comptoir-kpi-strip");
        strip.setAlignment(Pos.CENTER_LEFT);
        return strip;
    }

    private VBox buildLeftColumn() {
        VBox col = new VBox(12);
        col.setFillWidth(true);

        // ── 1. BOÎTE DE SCAN & MODE RAFALE 2 ÉTAPES ──────────────────────
        step1Pill.getStyleClass().addAll("scan-step-pill", "active");
        step1Pill.setOnAction(e -> {
            if (selectedStudent != null) {
                resetToStudentSelection();
            }
        });

        Label stepArrow = new Label("➔");
        stepArrow.setStyle("-fx-font-size: 11px; -fx-font-weight: 800; -fx-text-fill: #8C8275;");

        step2Pill.getStyleClass().add("scan-step-pill");

        Region stepSpacer = new Region();
        HBox.setHgrow(stepSpacer, Priority.ALWAYS);

        btnNextStudent.getStyleClass().addAll("btn-outline", "btn-sm");
        btnNextStudent.setTooltip(new Tooltip("Passer à l'élève suivant (Échap)"));
        btnNextStudent.setOnAction(e -> resetToStudentSelection());
        btnNextStudent.setVisible(false);
        btnNextStudent.setManaged(false);

        HBox stepperRow = new HBox(6, step1Pill, stepArrow, step2Pill, stepSpacer, btnNextStudent);
        stepperRow.setAlignment(Pos.CENTER_LEFT);

        badgeScan.getStyleClass().add("scan-badge");

        scanHeroField.setPromptText("Bipez le badge de l'élève (E-101) ou tapez son prénom…");
        scanHeroField.setStyle("-fx-background-color: transparent; -fx-border-color: transparent; -fx-font-size: 13.5px; -fx-font-weight: 600;");
        scanHeroField.setOnAction(e -> handleHeroScan());
        scanHeroField.setOnKeyPressed(ev -> {
            if (ev.getCode() == KeyCode.ESCAPE && selectedStudent != null) {
                resetToStudentSelection();
                ev.consume();
            }
        });
        scanHeroField.textProperty().addListener((obs, ov, nv) -> {
            if (selectedStudent == null) {
                renderStudentPills();
            }
        });
        HBox.setHgrow(scanHeroField, Priority.ALWAYS);

        btnValiderScan.getStyleClass().add("btn-blue");
        btnValiderScan.setOnAction(e -> handleHeroScan());

        HBox scanBar = new HBox(10, badgeScan, scanHeroField, btnValiderScan);
        scanBar.setAlignment(Pos.CENTER_LEFT);

        scanFeedbackText.setWrapText(true);
        scanFeedbackText.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #1F1B16;");
        HBox.setHgrow(scanFeedbackText, Priority.ALWAYS);
        scanFeedbackActions.setAlignment(Pos.CENTER_RIGHT);

        scanFeedbackBar.getStyleClass().add("scan-feedback-bar");
        scanFeedbackBar.setAlignment(Pos.CENTER_LEFT);
        scanFeedbackBar.getChildren().setAll(scanFeedbackText, scanFeedbackActions);
        scanFeedbackBar.setVisible(false);
        scanFeedbackBar.setManaged(false);

        pillsPrefix.setStyle("-fx-font-size: 11px; -fx-font-weight: 800; -fx-text-fill: #665E53;");

        ScrollPane pillsScroll = new ScrollPane(studentPillsFlow);
        pillsScroll.setFitToWidth(true);
        pillsScroll.setPrefViewportHeight(76);
        pillsScroll.setMaxHeight(96);
        pillsScroll.getStyleClass().add("tab-scroll-pane");

        VBox pillsRow = new VBox(4, pillsPrefix, pillsScroll);

        bookQuickResultsBox.setVisible(false);
        bookQuickResultsBox.setManaged(false);

        scanHeroCard = new VBox(8, stepperRow, scanBar, scanFeedbackBar, bookQuickResultsBox, pillsRow);
        scanHeroCard.getStyleClass().add("scan-hero-card");

        // ── 2. CARTE ÉLÈVE & SAC EN COURS ────────────────────────────────
        studentAvatarLabel.setText(null);
        studentAvatarLabel.setGraphic(IconHelper.icon(Icon.USER, 22, "#1E5139"));
        studentAvatarLabel.setStyle("-fx-min-width: 44; -fx-pref-width: 44; -fx-min-height: 44; -fx-pref-height: 44; "
                + "-fx-alignment: center; -fx-background-color: #E7F0EC; -fx-background-radius: 12;");

        studentNameLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
        studentSubLabel.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53;");
        VBox studentInfoCol = new VBox(2, studentNameLabel, studentSubLabel);
        HBox.setHgrow(studentInfoCol, Priority.ALWAYS);

        quotaLabel.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #1E5139;");
        quotaBar.setPrefWidth(135);
        quotaBar.setPrefHeight(7);
        quotaBar.setStyle("-fx-accent: #1E5139;");
        VBox quotaCol = new VBox(4, quotaLabel, quotaBar);
        quotaCol.setAlignment(Pos.CENTER_RIGHT);

        btnPrintActiveBadge.getStyleClass().addAll("btn-outline", "btn-sm");
        btnPrintActiveBadge.setTooltip(new Tooltip("Imprimer la carte lecteur de cet élève"));
        btnPrintActiveBadge.setVisible(false);
        btnPrintActiveBadge.setManaged(false);
        btnPrintActiveBadge.setOnAction(e -> handlePrintActiveStudentBadge());

        HBox studentHead = new HBox(10, studentAvatarLabel, studentInfoCol, btnPrintActiveBadge, quotaCol);
        studentHead.setAlignment(Pos.CENTER_LEFT);
        studentHead.setStyle("-fx-border-color: transparent transparent #EAE3D5 transparent; -fx-border-width: 0 0 1 0; -fx-padding: 0 0 10 0;");

        Label sacHeading = new Label("LIVRES ACTUELLEMENT DANS SON SAC");
        sacHeading.setStyle("-fx-font-size: 10.5px; -fx-font-weight: 800; -fx-text-fill: #665E53;");

        ScrollPane loansScroll = new ScrollPane(loansListBox);
        loansScroll.setFitToWidth(true);
        loansScroll.getStyleClass().add("tab-scroll-pane");
        VBox.setVgrow(loansScroll, Priority.ALWAYS);

        // Vue 1 : Sac de l'élève actif
        bagViewBox.getChildren().addAll(studentHead, sacHeading, loansScroll);
        VBox.setVgrow(bagViewBox, Priority.ALWAYS);

        // Vue 2 : Tous les prêts actifs + filtres (ex-onglet Liste complète)
        allLoansSearchField.setPromptText("🔍 Filtrer par élève, livre, classe, N° ex…");
        allLoansSearchField.textProperty().addListener((o, ov, nv) -> renderAllLoansList());
        HBox.setHgrow(allLoansSearchField, Priority.ALWAYS);

        for (Button fb : List.of(btnFilterAll, btnFilterLate, btnFilterToday)) {
            fb.getStyleClass().add("bag-mode-btn");
        }
        btnFilterAll.setOnAction(e -> { loansFilter = LoansFilter.ALL; renderAllLoansList(); });
        btnFilterLate.setOnAction(e -> { loansFilter = LoansFilter.LATE; renderAllLoansList(); });
        btnFilterToday.setOnAction(e -> { loansFilter = LoansFilter.TODAY; renderAllLoansList(); });

        HBox filterPills = new HBox(4, btnFilterAll, btnFilterLate, btnFilterToday);
        filterPills.getStyleClass().add("bag-mode-bar");
        filterPills.setAlignment(Pos.CENTER);

        HBox allLoansToolbar = new HBox(8, allLoansSearchField, filterPills);
        allLoansToolbar.setAlignment(Pos.CENTER_LEFT);

        ScrollPane allLoansScroll = new ScrollPane(allLoansListBox);
        allLoansScroll.setFitToWidth(true);
        allLoansScroll.getStyleClass().add("tab-scroll-pane");
        VBox.setVgrow(allLoansScroll, Priority.ALWAYS);

        allLoansViewBox.getChildren().addAll(allLoansToolbar, allLoansScroll);
        VBox.setVgrow(allLoansViewBox, Priority.ALWAYS);
        allLoansViewBox.setVisible(false);
        allLoansViewBox.setManaged(false);

        // Bascule entre Sac élève & Tous les prêts
        btnModeBag.getStyleClass().add("bag-mode-btn");
        btnModeAllLoans.getStyleClass().add("bag-mode-btn");
        btnModeBag.setOnAction(e -> switchLeftCardMode(LeftCardMode.BAG));
        btnModeAllLoans.setOnAction(e -> switchLeftCardMode(LeftCardMode.ALL_LOANS));

        HBox modeBar = new HBox(4, btnModeBag, btnModeAllLoans);
        modeBar.getStyleClass().add("bag-mode-bar");
        modeBar.setAlignment(Pos.CENTER_LEFT);

        HBox cardModeHead = new HBox(modeBar);
        cardModeHead.setAlignment(Pos.CENTER_LEFT);

        VBox studentCard = new VBox(10, cardModeHead, bagViewBox, allLoansViewBox);
        studentCard.getStyleClass().add("student-bag-card");
        VBox.setVgrow(studentCard, Priority.ALWAYS);
        switchLeftCardMode(LeftCardMode.BAG);

        col.getChildren().addAll(scanHeroCard, studentCard);
        return col;
    }

    private VBox buildRightColumn() {
        VBox col = new VBox(12);
        col.setFillWidth(true);

        // ── 1. BOÎTE DE RETOURS EXPRESS DOUCHETTE ────────────────────────
        Label retTitle = new Label("📦 Retours Express Douchette");
        retTitle.setStyle("-fx-font-size: 13px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
        Label retHint = new Label("Piles du matin • Bip ➔ Localisation auto");
        retHint.setStyle("-fx-font-size: 11px; -fx-font-weight: 700; -fx-text-fill: #665E53;");
        Region rSp = new Region();
        HBox.setHgrow(rSp, Priority.ALWAYS);
        HBox retHead = new HBox(8, retTitle, rSp, retHint);
        retHead.setAlignment(Pos.CENTER_LEFT);

        expressReturnField.setPromptText("Bipez un livre retourné (ISBN, N° exemplaire ou titre)…");
        expressReturnField.setOnAction(e -> handleExpressReturn());
        HBox.setHgrow(expressReturnField, Priority.ALWAYS);

        Button btnBip = new Button("Bip ↩️");
        btnBip.setStyle("-fx-background-color: #2A5C8A; -fx-text-fill: white; -fx-font-weight: 800; "
                + "-fx-background-radius: 10; -fx-padding: 8 16; -fx-cursor: hand;");
        btnBip.setOnAction(e -> handleExpressReturn());

        HBox retInputRow = new HBox(8, expressReturnField, btnBip);
        retInputRow.setAlignment(Pos.CENTER_LEFT);

        expressReturnFeedback.setWrapText(true);
        expressReturnFeedback.setVisible(false);
        expressReturnFeedback.setManaged(false);

        VBox returnsCard = new VBox(8, retHead, retInputRow, expressReturnFeedback);
        returnsCard.getStyleClass().add("returns-express-card");

        // ── 2. ASSISTANT DE RANGEMENT 3D / 2D EN 3 ÉTAPES ────────────────
        VBox.setVgrow(spatialGuide, Priority.ALWAYS);

        col.getChildren().addAll(returnsCard, spatialGuide);
        return col;
    }

    // ========================================================================
    // CHARGEMENT DES DONNÉES & FILTRAGE PAR SESSION
    // ========================================================================

    public void loadData() {
        try {
            List<Utilisateur> allUsers = utilisateurDao.findAll();
            scopedStudents = allUsers.stream()
                    .filter(u -> u.getTypeCompte() == TypeCompte.ELEVE)
                    .filter(u -> SessionContext.matchesActiveClass(u.getClasse()))
                    .toList();

            activeLoanCounts.clear();
            List<Emprunt> allEnCours = empruntService.getEmpruntsEnCoursWithDetails();
            scopedActiveLoans = allEnCours.stream()
                    .filter(emp -> SessionContext.matchesActiveClass(emp.getUtilisateurClasse()))
                    .toList();

            int lateCount = 0;
            int todayCount = 0;
            LocalDate today = LocalDate.now();
            for (Emprunt emp : scopedActiveLoans) {
                if (emp.getUtilisateurNumero() != null) {
                    activeLoanCounts.merge(emp.getUtilisateurNumero(), 1, Integer::sum);
                }
                if (emp.isEnRetard()) lateCount++;
                if (emp.getDateLimite() != null && emp.getDateLimite().equals(today)) todayCount++;
            }

            btnKpiEnCours.setText("📖 " + scopedActiveLoans.size() + " en cours");
            btnKpiRetards.setText("⏰ " + lateCount + " retard" + (lateCount > 1 ? "s" : ""));
            btnKpiRetards.getStyleClass().remove("late");
            if (lateCount > 0) btnKpiRetards.getStyleClass().add("late");
            btnKpiToday.setText("📅 " + todayCount + " du jour");
            btnModeAllLoans.setText("📋 Tous les prêts (" + scopedActiveLoans.size() + ")");

            if (selectedStudent != null
                    && scopedStudents.stream().noneMatch(u -> u.getNumero().equals(selectedStudent.getNumero()))
                    && !(SessionContext.isAdmin() && selectedStudent.getTypeCompte() == TypeCompte.ENSEIGNANT)) {
                selectedStudent = null;
            }

            updateScanStepUi();
            renderStudentPills();
            renderActiveStudentBag();
            renderAllLoansList();
        } catch (SQLException e) {
            showScanMessage("❌ Erreur SQLite : " + e.getMessage(), true);
        }
    }

    private void switchLeftCardMode(LeftCardMode mode) {
        this.leftCardMode = mode;
        boolean showBag = (mode == LeftCardMode.BAG);
        bagViewBox.setVisible(showBag);
        bagViewBox.setManaged(showBag);
        allLoansViewBox.setVisible(!showBag);
        allLoansViewBox.setManaged(!showBag);

        btnModeBag.getStyleClass().remove("active");
        btnModeAllLoans.getStyleClass().remove("active");
        if (showBag) btnModeBag.getStyleClass().add("active");
        else btnModeAllLoans.getStyleClass().add("active");

        updateKpiStripHighlight();
        if (!showBag) renderAllLoansList();
    }

    private void openAllLoansWithFilter(LoansFilter filter) {
        this.loansFilter = filter;
        switchLeftCardMode(LeftCardMode.ALL_LOANS);
    }

    private void updateKpiStripHighlight() {
        btnKpiEnCours.getStyleClass().remove("active");
        btnKpiRetards.getStyleClass().remove("active");
        btnKpiToday.getStyleClass().remove("active");
        if (leftCardMode == LeftCardMode.ALL_LOANS) {
            if (loansFilter == LoansFilter.ALL) btnKpiEnCours.getStyleClass().add("active");
            else if (loansFilter == LoansFilter.LATE) btnKpiRetards.getStyleClass().add("active");
            else if (loansFilter == LoansFilter.TODAY) btnKpiToday.getStyleClass().add("active");
        }
    }

    private void renderAllLoansList() {
        btnFilterAll.getStyleClass().remove("active");
        btnFilterLate.getStyleClass().remove("active");
        btnFilterToday.getStyleClass().remove("active");
        if (loansFilter == LoansFilter.ALL) btnFilterAll.getStyleClass().add("active");
        else if (loansFilter == LoansFilter.LATE) btnFilterLate.getStyleClass().add("active");
        else btnFilterToday.getStyleClass().add("active");
        updateKpiStripHighlight();

        allLoansListBox.getChildren().clear();
        String q = allLoansSearchField.getText() != null ? allLoansSearchField.getText().trim().toLowerCase(Locale.ROOT) : "";
        LocalDate today = LocalDate.now();

        List<Emprunt> filtered = new ArrayList<>();
        for (Emprunt emp : scopedActiveLoans) {
            if (loansFilter == LoansFilter.LATE && !emp.isEnRetard()) continue;
            if (loansFilter == LoansFilter.TODAY && (emp.getDateLimite() == null || !emp.getDateLimite().equals(today))) continue;
            if (!q.isEmpty()) {
                String hay = ((emp.getUtilisateurPrenom() != null ? emp.getUtilisateurPrenom() : "") + " "
                        + (emp.getUtilisateurNom() != null ? emp.getUtilisateurNom() : "") + " "
                        + (emp.getUtilisateurClasse() != null ? emp.getUtilisateurClasse() : "") + " "
                        + (emp.getLivreTitre() != null ? emp.getLivreTitre() : "") + " "
                        + emp.getExemplaireId()).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            filtered.add(emp);
        }

        if (filtered.isEmpty()) {
            Label empty = new Label("Aucun emprunt actif ne correspond à ce filtre.");
            empty.setStyle("-fx-font-size: 12px; -fx-text-fill: #665E53; -fx-font-style: italic; -fx-padding: 16;");
            allLoansListBox.getChildren().add(empty);
            return;
        }

        for (Emprunt emp : filtered) {
            allLoansListBox.getChildren().add(createGlobalLoanRow(emp));
        }
    }

    private HBox createGlobalLoanRow(Emprunt emp) {
        String titre = emp.getLivreTitre() != null ? emp.getLivreTitre() : ("Ex. #" + emp.getExemplaireId());
        String eleve = ((emp.getUtilisateurPrenom() != null ? emp.getUtilisateurPrenom() : "") + " "
                + (emp.getUtilisateurNom() != null ? emp.getUtilisateurNom().toUpperCase(Locale.ROOT) : "")).trim();
        String cls = emp.getUtilisateurClasse() != null ? emp.getUtilisateurClasse() : "";

        Label titleLbl = new Label(titre + "  •  #" + emp.getExemplaireId());
        titleLbl.setStyle("-fx-font-size: 12px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

        Button btnStudentJump = new Button("👤 " + eleve + (!cls.isBlank() ? " (" + cls + ")" : ""));
        btnStudentJump.setStyle("-fx-background-color: #F2EEE6; -fx-text-fill: #1E5139; -fx-font-size: 10.5px; "
                + "-fx-font-weight: 700; -fx-padding: 2 8; -fx-background-radius: 999; -fx-cursor: hand;");
        btnStudentJump.setOnAction(e -> {
            selectStudentByNumero(emp.getUtilisateurNumero());
            switchLeftCardMode(LeftCardMode.BAG);
        });

        Label statusPill = new Label();
        if (emp.isEnRetard()) {
            statusPill.setText("⚠️ Retard " + emp.getJoursRetard() + " j");
            statusPill.getStyleClass().add("pill-red");
        } else {
            String due = emp.getDateLimite() != null ? emp.getDateLimite().format(DATE_FMT) : "–";
            statusPill.setText((emp.isEstRenouvele() ? "🔄 " : "⏳ ") + due);
            statusPill.getStyleClass().add("pill-green");
        }

        HBox subRow = new HBox(6, btnStudentJump, statusPill);
        subRow.setAlignment(Pos.CENTER_LEFT);

        VBox info = new VBox(3, titleLbl, subRow);
        HBox.setHgrow(info, Priority.ALWAYS);

        Button btnRenew = new Button("🔄 +7j");
        btnRenew.getStyleClass().addAll("btn-outline", "btn-sm");
        btnRenew.setDisable(emp.isEstRenouvele());
        btnRenew.setOnAction(e -> handleRenewLoan(emp));

        Button btnReturn = new Button("Rendre ↩️");
        btnReturn.getStyleClass().addAll("btn-blue", "btn-sm");
        btnReturn.setOnAction(e -> handleReturnLoan(emp));

        HBox row = new HBox(8, info, btnRenew, btnReturn);
        row.getStyleClass().add("loan-item-card");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    public void locateBook(Livre livre) {
        if (livre != null) {
            spatialGuide.guideToLivre(livre);
        }
    }

    public void selectStudentByNumero(String numero) {
        loadData();
        if (numero == null || numero.isBlank()) return;
        Utilisateur target = scopedStudents.stream()
                .filter(u -> numero.equalsIgnoreCase(u.getNumero()))
                .findFirst()
                .orElse(null);
        if (target == null && SessionContext.isAdmin()) {
            try {
                target = utilisateurDao.findByNumero(numero);
            } catch (SQLException ignored) {}
        }
        if (target != null) {
            selectStudent(target, true);
        }
    }

    private void selectStudent(Utilisateur student, boolean announce) {
        this.selectedStudent = student;
        switchLeftCardMode(LeftCardMode.BAG);
        scanHeroField.clear();
        hideQuickBookResults();
        updateScanStepUi();
        renderStudentPills();
        renderActiveStudentBag();
        SoundService.playSuccess();
        if (announce && student != null) {
            String shortName = formatStudentShortName(student, scopedStudents);
            showScanMessage("📖 Prêt pour " + shortName + " : bipez directement son livre !", false);
        }
        focusScanInput();
    }

    private void resetToStudentSelection() {
        this.selectedStudent = null;
        scanHeroField.clear();
        hideQuickBookResults();
        hideScanFeedback();
        updateScanStepUi();
        renderStudentPills();
        renderActiveStudentBag();
        focusScanInput();
    }

    private void focusScanInput() {
        Platform.runLater(() -> {
            scanHeroField.requestFocus();
            scanHeroField.positionCaret(scanHeroField.getText() != null ? scanHeroField.getText().length() : 0);
        });
    }

    private void updateScanStepUi() {
        scanHeroCard.getStyleClass().remove("book-mode");
        badgeScan.getStyleClass().remove("book-mode");
        step1Pill.getStyleClass().removeAll("active", "done");
        step2Pill.getStyleClass().removeAll("book-ready", "quota-full");

        if (selectedStudent == null) {
            step1Pill.setText("① Choisir un élève");
            step1Pill.getStyleClass().add("active");
            step2Pill.setText("② Bipez le livre");
            btnNextStudent.setVisible(false);
            btnNextStudent.setManaged(false);
            badgeScan.setText("👤 ÉLÈVE");
            scanHeroField.setPromptText("Bipez le badge de l'élève (E-101) ou tapez son prénom…");
            btnValiderScan.setText("Choisir");
        } else {
            String shortName = formatStudentShortName(selectedStudent, scopedStudents);
            String prenom = selectedStudent.getPrenom() != null && !selectedStudent.getPrenom().isBlank()
                    ? selectedStudent.getPrenom()
                    : selectedStudent.getNom();
            String nom = selectedStudent.getNom() != null ? selectedStudent.getNom().toUpperCase(Locale.ROOT) : "";
            int count = activeLoanCounts.getOrDefault(selectedStudent.getNumero(), 0);
            int max = 3;
            try {
                max = empruntService.getMaxEmprunts(selectedStudent);
            } catch (Exception ignored) {}
            boolean quotaFull = count >= max;

            scanHeroCard.getStyleClass().add("book-mode");
            badgeScan.getStyleClass().add("book-mode");

            step1Pill.setText(("✓ ① " + prenom + " " + nom).trim());
            step1Pill.getStyleClass().add("done");

            if (quotaFull) {
                step2Pill.setText("② Sac plein (" + count + "/" + max + ") — Élève suivant");
                step2Pill.getStyleClass().add("quota-full");
                scanHeroField.setPromptText("Sac plein pour " + shortName + " — Bipez le badge de l'élève suivant…");
            } else {
                step2Pill.setText("② Scannez le livre à prêter !");
                step2Pill.getStyleClass().add("book-ready");
                scanHeroField.setPromptText("Bipez le livre pour " + shortName + " (ISBN, N° ex, titre)… ou bipez l'élève suivant");
            }

            btnNextStudent.setVisible(true);
            btnNextStudent.setManaged(true);
            badgeScan.setText("📖 LIVRE ➔ " + shortName);
            btnValiderScan.setText("Prêter ⚡");
        }
    }

    private void renderStudentPills() {
        studentPillsFlow.getChildren().clear();
        if (scopedStudents.isEmpty()) {
            pillsPrefix.setText("Élèves (0) :");
            Label none = new Label(SessionContext.isTeacherMode()
                    ? "Aucun élève enregistré dans la classe " + SessionContext.getActiveClass()
                    : "Aucun élève dans la base.");
            none.setStyle("-fx-font-size: 11px; -fx-text-fill: #665E53; -fx-font-style: italic;");
            studentPillsFlow.getChildren().add(none);
            return;
        }

        String filter = (selectedStudent == null && scanHeroField.getText() != null)
                ? scanHeroField.getText().trim().toLowerCase(Locale.ROOT)
                : "";
        String normFilter = BadgeEleveService.normalizeBadgeCode(filter);

        List<Utilisateur> candidates = new ArrayList<>();
        for (Utilisateur u : scopedStudents) {
            if (!filter.isEmpty()) {
                String hay = ((u.getPrenom() != null ? u.getPrenom() : "") + " "
                        + (u.getNom() != null ? u.getNom() : "") + " "
                        + (u.getNumero() != null ? u.getNumero() : "")).toLowerCase(Locale.ROOT);
                boolean matchesText = hay.contains(filter);
                boolean matchesNormNum = !normFilter.isEmpty()
                        && BadgeEleveService.normalizeBadgeCode(u.getNumero()).contains(normFilter);
                if (!matchesText && !matchesNormNum) continue;
            }
            candidates.add(u);
        }

        pillsPrefix.setText("Élèves (" + candidates.size() + ") :");

        if (candidates.isEmpty()) {
            Label noMatch = new Label("Aucun élève ne correspond à « " + scanHeroField.getText().trim() + " ».");
            noMatch.setStyle("-fx-font-size: 11px; -fx-text-fill: #665E53; -fx-font-style: italic;");
            studentPillsFlow.getChildren().add(noMatch);
            return;
        }

        int limit = Math.min(candidates.size(), 40);
        for (int i = 0; i < limit; i++) {
            Utilisateur u = candidates.get(i);
            int nb = activeLoanCounts.getOrDefault(u.getNumero(), 0);
            boolean active = selectedStudent != null && u.getNumero().equals(selectedStudent.getNumero());

            String baseName = formatStudentShortName(u, scopedStudents);
            String text = (nb > 0 ? "✓ " : "") + baseName + (nb > 0 ? " (" + nb + ")" : "");
            Button pill = new Button(text);
            String fullTip = ((u.getPrenom() != null ? u.getPrenom() : "") + " "
                    + (u.getNom() != null ? u.getNom().toUpperCase(Locale.ROOT) : "")).trim()
                    + (u.getClasse() != null && !u.getClasse().isBlank() ? " • " + u.getClasse() : "")
                    + (u.getNumero() != null ? " • " + u.getNumero() : "");
            pill.setTooltip(new Tooltip(fullTip));
            pill.getStyleClass().add("student-pill");
            if (active) {
                pill.getStyleClass().add("active");
            } else if (nb > 0) {
                pill.getStyleClass().add("has-loans");
            }
            pill.setOnAction(e -> selectStudent(u, true));
            studentPillsFlow.getChildren().add(pill);
        }

        if (candidates.size() > limit) {
            Label more = new Label("+" + (candidates.size() - limit) + " autres (tapez un nom ci-dessus)");
            more.setStyle("-fx-font-size: 10.5px; -fx-text-fill: #665E53; -fx-padding: 3 4;");
            studentPillsFlow.getChildren().add(more);
        }
    }

    private void renderActiveStudentBag() {
        loansListBox.getChildren().clear();
        if (selectedStudent == null) {
            studentAvatarLabel.setText(null);
            studentAvatarLabel.setGraphic(IconHelper.icon(Icon.USER, 22, "#1E5139"));
            studentNameLabel.setText("Prêt pour les emprunts de la classe");
            studentSubLabel.setText("Étape 1 : bipez ou cliquez un élève • Étape 2 : bipez son livre");
            quotaLabel.setText("Mode rafale");
            quotaLabel.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #665E53;");
            quotaBar.setProgress(0);
            quotaBar.setStyle("-fx-accent: #1E5139;");
            btnPrintActiveBadge.setVisible(false);
            btnPrintActiveBadge.setManaged(false);

            VBox guideEmpty = new VBox(6);
            guideEmpty.setAlignment(Pos.CENTER);
            guideEmpty.setPadding(new Insets(22));
            guideEmpty.setStyle("-fx-background-color: #FCFAF5; -fx-border-color: #E2DBD0; -fx-border-style: segments(6,4); -fx-border-radius: 12; -fx-background-radius: 12;");
            Label title = new Label("⚡ Enchaînez toute la classe sans perte de temps");
            title.setStyle("-fx-font-size: 13px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
            Label sub = new Label("① Bipez la carte d'un élève ou cliquez son prénom ci-dessus\n② Bipez son livre : le prêt est enregistré immédiatement en 1 bip !");
            sub.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53; -fx-text-alignment: center;");
            sub.setWrapText(true);
            guideEmpty.getChildren().addAll(title, sub);
            loansListBox.getChildren().add(guideEmpty);
            return;
        }

        btnPrintActiveBadge.setVisible(true);
        btnPrintActiveBadge.setManaged(true);

        String p = selectedStudent.getPrenom() != null ? selectedStudent.getPrenom() : "";
        String n = selectedStudent.getNom() != null ? selectedStudent.getNom().toUpperCase(Locale.ROOT) : "";
        studentAvatarLabel.setText(null);
        studentAvatarLabel.setGraphic(IconHelper.icon(
                selectedStudent.getTypeCompte() == TypeCompte.ENSEIGNANT ? Icon.GRADUATION_CAP : Icon.USER,
                22, "#1E5139"));
        studentNameLabel.setText(p + " " + n + "  •  " + selectedStudent.getClasse());
        studentSubLabel.setText("Carte " + selectedStudent.getNumero() + " • Prêt sur 7 jours");

        try {
            List<Emprunt> loans = empruntService.getEmpruntsEnCours(selectedStudent.getNumero());
            int max = empruntService.getMaxEmprunts(selectedStudent);
            int nb = loans.size();
            boolean hasLate = loans.stream().anyMatch(Emprunt::isEnRetard);

            quotaLabel.setText(nb + " / " + max + " livre" + (max > 1 ? "s" : "") + (hasLate ? " (⚠️ retard)" : ""));
            quotaBar.setProgress(Math.min(1.0, max > 0 ? (double) nb / max : 0.0));
            if (hasLate) {
                quotaBar.setStyle("-fx-accent: #C85A32;");
                quotaLabel.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #C85A32;");
            } else if (nb >= max) {
                quotaBar.setStyle("-fx-accent: #D49B28;");
                quotaLabel.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #8C610E;");
            } else {
                quotaBar.setStyle("-fx-accent: #1E5139;");
                quotaLabel.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #1E5139;");
            }

            if (loans.isEmpty()) {
                VBox empty = new VBox(4);
                empty.setAlignment(Pos.CENTER);
                empty.setPadding(new Insets(18));
                empty.setStyle("-fx-background-color: #FCFAF5; -fx-border-color: #E2DBD0; -fx-border-style: segments(6,4); -fx-border-radius: 10; -fx-background-radius: 10;");
                Label emptyTitle = new Label("🎒 Sac vide pour le moment");
                emptyTitle.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
                Label emptySub = new Label("Scannez ou tapez un titre ci-dessus pour préparer un prêt.");
                emptySub.setStyle("-fx-font-size: 11px; -fx-text-fill: #665E53;");
                empty.getChildren().addAll(emptyTitle, emptySub);
                loansListBox.getChildren().add(empty);
                return;
            }

            for (Emprunt emp : loans) {
                loansListBox.getChildren().add(createLoanCard(emp));
            }
        } catch (SQLException e) {
            showScanMessage("❌ Impossible de lire le sac : " + e.getMessage(), true);
        }
    }

    private HBox createLoanCard(Emprunt emp) {
        StackPane cover = new StackPane(IconHelper.icon(Icon.BOOK_OPEN, 17, "#FFFFFF"));
        cover.setStyle("-fx-min-width: 34; -fx-pref-width: 34; -fx-min-height: 44; -fx-pref-height: 44; "
                + "-fx-alignment: center; -fx-background-color: #1E5139; -fx-background-radius: 6;");

        String titre = emp.getLivreTitre() != null ? emp.getLivreTitre() : ("Exemplaire #" + emp.getExemplaireId());
        String auteur = emp.getLivreAuteur() != null && !emp.getLivreAuteur().isBlank() ? emp.getLivreAuteur() + " • " : "";
        Label titleLbl = new Label(titre);
        titleLbl.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

        Label metaLbl = new Label(auteur + "Ex. #" + emp.getExemplaireId());
        metaLbl.setStyle("-fx-font-size: 11px; -fx-text-fill: #665E53;");

        Label duePill = new Label();
        if (emp.isEnRetard()) {
            duePill.setText("⚠️ En retard (" + emp.getJoursRetard() + " j)");
            duePill.getStyleClass().add("pill-red");
        } else {
            String dateStr = emp.getDateLimite() != null ? emp.getDateLimite().format(DATE_FMT) : "–";
            duePill.setText((emp.isEstRenouvele() ? "🔄 Prolongé " : "⏳ À rendre le ") + dateStr);
            duePill.getStyleClass().add("pill-green");
        }

        VBox infoCol = new VBox(2, titleLbl, metaLbl, duePill);
        HBox.setHgrow(infoCol, Priority.ALWAYS);

        Button btnRenew = new Button("🔄 +7j");
        btnRenew.getStyleClass().addAll("btn-outline", "btn-sm");
        btnRenew.setDisable(emp.isEstRenouvele());
        btnRenew.setOnAction(e -> handleRenewLoan(emp));

        Button btnReturn = new Button("Rendre ↩️");
        btnReturn.getStyleClass().addAll("btn-blue", "btn-sm");
        btnReturn.setOnAction(e -> handleReturnLoan(emp));

        HBox card = new HBox(10, cover, infoCol, btnRenew, btnReturn);
        card.getStyleClass().add("loan-item-card");
        card.setAlignment(Pos.CENTER_LEFT);
        return card;
    }

    // ========================================================================
    // ACTIONS DOUCHETTE, PRÊTS & RETOURS
    // ========================================================================

    /**
     * Injecte un code scanné depuis la Douchette Téléphone Wi-Fi dans le champ principal du Comptoir.
     */
    public void handleExternalScan(String code) {
        if (code == null || code.isBlank()) return;
        Platform.runLater(() -> {
            scanHeroField.setText(code.trim());
            handleHeroScan();
        });
    }

    private void handleHeroScan() {
        String raw = scanHeroField.getText() != null ? scanHeroField.getText().trim() : "";
        if (raw.isEmpty()) {
            focusScanInput();
            return;
        }
        scanHeroField.clear();
        hideQuickBookResults();

        String lower = raw.toLowerCase(Locale.ROOT);

        // 1. Correspondance avec un ou plusieurs élèves (permet d'enchaîner ou lever une homonymie)
        List<Utilisateur> studentMatches = findMatchingStudents(raw);
        String normRaw = BadgeEleveService.normalizeBadgeCode(raw);
        if (studentMatches.isEmpty() && SessionContext.isAdmin()
                && !normRaw.isEmpty() && normRaw.matches("[EP][0-9A-Z]+")) {
            try {
                Utilisateur found = utilisateurDao.findByNumero(raw.toUpperCase(Locale.ROOT));
                if (found == null) {
                    for (Utilisateur u : utilisateurDao.findAll()) {
                        if (normRaw.equals(BadgeEleveService.normalizeBadgeCode(u.getNumero()))) {
                            found = u;
                            break;
                        }
                    }
                }
                if (found != null) {
                    studentMatches = List.of(found);
                }
            } catch (SQLException ignored) {}
        }
        if (studentMatches.size() == 1) {
            selectStudent(studentMatches.getFirst(), true);
            return;
        }
        String numCandidatePre = raw.startsWith("#") ? raw.substring(1).trim() : raw;
        String cleanDigitsPre = raw.replaceAll("[-\\s]", "");
        boolean looksLikeBookCode = numCandidatePre.matches("\\d{1,7}")
                || cleanDigitsPre.matches("[0-9X]{10}|[0-9]{13}");
        if (studentMatches.size() > 1 && (selectedStudent == null || !looksLikeBookCode)) {
            showQuickStudentSuggestions(raw, studentMatches);
            SoundService.playWarning();
            focusScanInput();
            return;
        }

        if (selectedStudent == null) {
            SoundService.playWarning();
            showScanMessage("👤 Bipez d'abord le badge d'un élève ou cliquez son prénom ci-dessous.", true);
            focusScanInput();
            return;
        }

        // 2. N° d'exemplaire (#12 ou 12) -> prêt immédiat en 1 bip
        String numCandidate = raw.startsWith("#") ? raw.substring(1).trim() : raw;
        if (numCandidate.matches("\\d{1,7}")) {
            try {
                int exId = Integer.parseInt(numCandidate);
                Exemplaire ex = exemplaireDao.findById(exId);
                if (ex != null) {
                    Livre livre = livreDao.findByIsbn(ex.getIsbn());
                    lendBookImmediately(livre, ex);
                    return;
                }
            } catch (SQLException ignored) {}
        }

        // 3. ISBN direct (10 ou 13 chiffres) -> prêt immédiat en 1 bip
        String cleanDigits = raw.replaceAll("[-\\s]", "");
        if (cleanDigits.matches("[0-9X]{10}|[0-9]{13}")) {
            try {
                Livre livre = livreDao.findByIsbn(cleanDigits);
                if (livre != null) {
                    lendFirstAvailableOrRecover(livre);
                    return;
                }
            } catch (SQLException ignored) {}
        }

        // 4. Recherche par titre / auteur dans le catalogue
        try {
            List<Livre> matches = livreDao.searchWithCounts(lower);
            if (matches.size() == 1) {
                lendFirstAvailableOrRecover(matches.getFirst());
                return;
            } else if (!matches.isEmpty()) {
                showQuickBookSuggestions(matches);
                focusScanInput();
                return;
            }
        } catch (SQLException ignored) {}

        SoundService.playError();
        showScanMessage("❌ Aucun élève ou livre trouvé pour « " + raw + " ».", true);
        focusScanInput();
    }

    private void lendFirstAvailableOrRecover(Livre livre) throws SQLException {
        List<Exemplaire> dispos = exemplaireDao.findDisponiblesByIsbn(livre.getIsbn());
        if (!dispos.isEmpty()) {
            lendBookImmediately(livre, dispos.getFirst());
            return;
        }
        List<Exemplaire> allCopies = exemplaireDao.findByIsbn(livre.getIsbn());
        if (!allCopies.isEmpty()) {
            lendBookImmediately(livre, allCopies.getFirst());
            return;
        }
        SoundService.playWarning();
        showScanMessage("⚠️ Aucun exemplaire enregistré pour « " + livre.getTitre() + " ».", true);
        focusScanInput();
    }

    /**
     * Formate un prénom court sans ambiguïté : ajoute l'initiale du nom (ex. {@code Lucas D.})
     * s'il y a des homonymes dans la classe, ou le nom complet si même l'initiale coïncide.
     */
    public static String formatStudentShortName(Utilisateur target, List<Utilisateur> pool) {
        if (target == null) return "";
        String prenom = target.getPrenom() != null ? target.getPrenom().trim() : "";
        String nom = target.getNom() != null ? target.getNom().trim() : "";
        if (prenom.isEmpty()) {
            return !nom.isEmpty() ? nom.toUpperCase(Locale.ROOT)
                    : (target.getNumero() != null ? target.getNumero() : "");
        }
        if (pool == null || pool.isEmpty()) {
            return prenom;
        }

        List<Utilisateur> otherHomonyms = new ArrayList<>();
        for (Utilisateur u : pool) {
            if (u == null) continue;
            boolean sameObj = (u == target) || (target.getNumero() != null
                    && target.getNumero().equalsIgnoreCase(u.getNumero()));
            if (sameObj) continue;
            String up = u.getPrenom() != null ? u.getPrenom().trim() : "";
            if (!up.isEmpty() && up.equalsIgnoreCase(prenom)) {
                otherHomonyms.add(u);
            }
        }
        if (otherHomonyms.isEmpty()) {
            return prenom;
        }
        if (nom.isEmpty()) {
            return target.getNumero() != null ? (prenom + " (" + target.getNumero() + ")") : prenom;
        }
        String initial = nom.substring(0, 1).toUpperCase(Locale.ROOT);
        boolean initialCollides = false;
        for (Utilisateur other : otherHomonyms) {
            String on = other.getNom() != null ? other.getNom().trim() : "";
            if (!on.isEmpty() && on.substring(0, 1).equalsIgnoreCase(initial)) {
                initialCollides = true;
                break;
            }
        }
        return initialCollides
                ? (prenom + " " + nom.toUpperCase(Locale.ROOT))
                : (prenom + " " + initial + ".");
    }

    private List<Utilisateur> findMatchingStudents(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        String normQ = BadgeEleveService.normalizeBadgeCode(query);
        for (Utilisateur u : scopedStudents) {
            if (u.getNumero() != null && (u.getNumero().equalsIgnoreCase(q)
                    || (!normQ.isEmpty() && normQ.equals(BadgeEleveService.normalizeBadgeCode(u.getNumero()))))) {
                return List.of(u);
            }
        }
        List<Utilisateur> hits = new ArrayList<>();
        for (Utilisateur u : scopedStudents) {
            String p = u.getPrenom() != null ? u.getPrenom().trim() : "";
            String n = u.getNom() != null ? u.getNom().trim() : "";
            String full = (p + " " + n).trim().toLowerCase(Locale.ROOT);
            String rev = (n + " " + p).trim().toLowerCase(Locale.ROOT);
            if (full.equals(q) || rev.equals(q) || full.contains(q) || rev.contains(q)) {
                hits.add(u);
            }
        }
        return hits;
    }

    private void showQuickStudentSuggestions(String query, List<Utilisateur> matches) {
        bookQuickResultsBox.getChildren().clear();
        Label head = new Label("👥 " + matches.size() + " élèves trouvés pour « " + query + " » — cliquez le bon :");
        head.setStyle("-fx-font-size: 11px; -fx-font-weight: 800; -fx-text-fill: #8C610E;");
        bookQuickResultsBox.getChildren().add(head);

        int max = Math.min(matches.size(), 6);
        for (int i = 0; i < max; i++) {
            Utilisateur u = matches.get(i);
            String p = u.getPrenom() != null ? u.getPrenom().trim() : "";
            String n = u.getNom() != null ? u.getNom().trim().toUpperCase(Locale.ROOT) : "";
            String cls = u.getClasse() != null && !u.getClasse().isBlank() ? " • " + u.getClasse() : "";
            String num = u.getNumero() != null ? " (" + u.getNumero() + ")" : "";
            Button rowBtn = new Button("👤 " + (p + " " + n).trim() + cls + num);
            rowBtn.getStyleClass().addAll("btn-outline", "btn-sm");
            rowBtn.setMaxWidth(Double.MAX_VALUE);
            rowBtn.setAlignment(Pos.CENTER_LEFT);
            rowBtn.setOnAction(e -> selectStudent(u, true));
            bookQuickResultsBox.getChildren().add(rowBtn);
        }
        bookQuickResultsBox.setVisible(true);
        bookQuickResultsBox.setManaged(true);
    }

    private void showQuickBookSuggestions(List<Livre> matches) {
        bookQuickResultsBox.getChildren().clear();
        Label head = new Label("📚 Plusieurs titres trouvés — cliquez pour prêter immédiatement :");
        head.setStyle("-fx-font-size: 11px; -fx-font-weight: 800; -fx-text-fill: #1E5139;");
        bookQuickResultsBox.getChildren().add(head);

        int max = Math.min(matches.size(), 4);
        for (int i = 0; i < max; i++) {
            Livre l = matches.get(i);
            Button rowBtn = new Button("⚡ 📖 " + l.getTitre()
                    + (l.getAuteur() != null && !l.getAuteur().isBlank() ? " — " + l.getAuteur() : "")
                    + " (" + l.getNbDisponibles() + " dispo)");
            rowBtn.getStyleClass().addAll("btn-outline", "btn-sm");
            rowBtn.setMaxWidth(Double.MAX_VALUE);
            rowBtn.setAlignment(Pos.CENTER_LEFT);
            rowBtn.setOnAction(e -> {
                hideQuickBookResults();
                try {
                    lendFirstAvailableOrRecover(l);
                } catch (SQLException ex) {
                    showScanMessage("❌ Erreur : " + ex.getMessage(), true);
                    focusScanInput();
                }
            });
            bookQuickResultsBox.getChildren().add(rowBtn);
        }
        bookQuickResultsBox.setVisible(true);
        bookQuickResultsBox.setManaged(true);
    }

    private void hideQuickBookResults() {
        bookQuickResultsBox.getChildren().clear();
        bookQuickResultsBox.setVisible(false);
        bookQuickResultsBox.setManaged(false);
    }

    private void lendBookImmediately(Livre livre, Exemplaire ex) {
        if (selectedStudent == null || ex == null) return;
        String studentShort = formatStudentShortName(selectedStudent, scopedStudents);
        String bookTitle = livre != null ? livre.getTitre() : ("Exemplaire #" + ex.getId());

        if (ex.getStatut() != Exemplaire.Statut.DISPONIBLE) {
            SoundService.playWarning();
            Emprunt activeEmp = null;
            try {
                activeEmp = empruntDao.findEnCoursByExemplaire(ex.getId());
            } catch (SQLException ignored) {}

            List<Button> actions = new ArrayList<>();
            if (activeEmp != null) {
                final Emprunt prevLoan = activeEmp;
                Button btnRecover = new Button("↩️ Retourner & prêter à " + studentShort);
                btnRecover.getStyleClass().addAll("btn-blue", "btn-sm");
                btnRecover.setOnAction(e -> {
                    try {
                        empruntService.retourner(prevLoan.getId());
                        Exemplaire fresh = exemplaireDao.findById(ex.getId());
                        if (fresh != null) {
                            lendBookImmediately(livre, fresh);
                        }
                    } catch (RegleMetierException | SQLException err) {
                        SoundService.playError();
                        showScanMessage("⛔ " + err.getMessage(), true);
                        focusScanInput();
                    }
                });
                actions.add(btnRecover);
            }
            Button btnNext = new Button("👤 Élève suivant ➔");
            btnNext.getStyleClass().addAll("btn-outline", "btn-sm");
            btnNext.setOnAction(e -> resetToStudentSelection());
            actions.add(btnNext);

            showScanFeedbackWithActions(
                    "⚠️ L'exemplaire #" + ex.getId() + " (« " + bookTitle + " ») est encore noté emprunté.",
                    "warning",
                    actions
            );
            focusScanInput();
            return;
        }

        try {
            Emprunt created = empruntService.emprunter(selectedStudent, ex.getId());
            SoundService.playSuccess();
            loadData();
            MainApp.refreshHeaderKpisGlobal();
            if (livre != null) {
                spatialGuide.guideToLivre(livre);
            }

            int nbNow = activeLoanCounts.getOrDefault(selectedStudent.getNumero(), 0);
            int max = empruntService.getMaxEmprunts(selectedStudent);
            boolean quotaFull = nbNow >= max;

            String msg = "✅ Prêté à " + studentShort + " : « " + bookTitle + " » (#" + ex.getId() + ")"
                    + (quotaFull
                    ? " — 🎒 Sac plein (" + nbNow + "/" + max + "), passez à l'élève suivant !"
                    : " — Bipez un autre livre ou l'élève suivant !");

            Button btnUndo = new Button("↩️ Annuler");
            btnUndo.getStyleClass().addAll("btn-outline", "btn-sm");
            btnUndo.setOnAction(e -> {
                try {
                    empruntService.retourner(created.getId());
                    SoundService.playSuccess();
                    loadData();
                    MainApp.refreshHeaderKpisGlobal();
                    showScanMessage("↩️ Prêt annulé pour « " + bookTitle + " ».", false);
                } catch (RegleMetierException | SQLException err) {
                    SoundService.playError();
                    showScanMessage("⛔ " + err.getMessage(), true);
                }
                focusScanInput();
            });

            Button btnNext = new Button("👤 Élève suivant ➔");
            btnNext.getStyleClass().addAll(quotaFull ? "btn-blue" : "btn-outline", "btn-sm");
            btnNext.setOnAction(e -> resetToStudentSelection());

            showScanFeedbackWithActions(msg, "success", List.of(btnUndo, btnNext));
        } catch (RegleMetierException exRule) {
            SoundService.playError();
            Button btnNext = new Button("👤 Élève suivant ➔");
            btnNext.getStyleClass().addAll("btn-outline", "btn-sm");
            btnNext.setOnAction(e -> resetToStudentSelection());
            showScanFeedbackWithActions("⛔ " + exRule.getMessage(), "error", List.of(btnNext));
        } catch (SQLException exSql) {
            SoundService.playError();
            showScanMessage("❌ Erreur SQLite : " + exSql.getMessage(), true);
        }
        focusScanInput();
    }

    private void handleRenewLoan(Emprunt emp) {
        try {
            empruntService.renouveler(emp.getId());
            SoundService.playSuccess();
            renderActiveStudentBag();
            showScanMessage("🔄 Prêt prolongé de 7 jours pour « " + emp.getLivreTitre() + " ».", false);
        } catch (RegleMetierException | SQLException ex) {
            SoundService.playError();
            showScanMessage("⛔ " + ex.getMessage(), true);
        }
    }

    private void handleReturnLoan(Emprunt emp) {
        try {
            empruntService.retourner(emp.getId());
            SoundService.playSuccess();
            Livre livre = resolveLivreFromEmprunt(emp);
            loadData();
            MainApp.refreshHeaderKpisGlobal();
            if (livre != null) {
                spatialGuide.guideToLivre(livre);
            }
            showReturnFeedback("📦 Retour de « " + (livre != null ? livre.getTitre() : ("Ex. #" + emp.getExemplaireId())) + " » enregistré — suivez le guide !", false);
        } catch (RegleMetierException | SQLException ex) {
            SoundService.playError();
            showScanMessage("❌ " + ex.getMessage(), true);
        }
    }

    private void handleExpressReturn() {
        String raw = expressReturnField.getText() != null ? expressReturnField.getText().trim() : "";
        if (raw.isEmpty()) return;
        expressReturnField.clear();

        try {
            Emprunt returned;
            String numCandidate = raw.startsWith("#") ? raw.substring(1).trim() : raw;
            String cleanDigits = raw.replaceAll("[-\\s]", "");

            if (numCandidate.matches("\\d{1,7}")) {
                returned = empruntService.retournerParExemplaire(Integer.parseInt(numCandidate));
            } else if (cleanDigits.matches("[0-9X]{10}|[0-9]{13}")) {
                returned = empruntService.retournerParIsbn(cleanDigits);
            } else {
                returned = empruntService.retournerParTitre(raw);
            }

            SoundService.playSuccess();
            Livre livre = resolveLivreFromEmprunt(returned);
            loadData();
            MainApp.refreshHeaderKpisGlobal();

            String bookName = livre != null ? livre.getTitre() : ("Exemplaire #" + returned.getExemplaireId());
            if (livre != null) {
                spatialGuide.guideToLivre(livre);
            }
            showReturnFeedback("✅ Retour validé : « " + bookName + " » ➔ rangement guidé en 3 étapes !", false);
        } catch (RegleMetierException ex) {
            // Si le livre existe au catalogue mais n'était pas emprunté, on aide quand même à le ranger !
            try {
                List<Livre> fallback = livreDao.searchWithCounts(raw);
                if (!fallback.isEmpty()) {
                    Livre l = fallback.getFirst();
                    SoundService.playWarning();
                    spatialGuide.guideToLivre(l);
                    showReturnFeedback("ℹ️ « " + l.getTitre() + " » n'était pas noté emprunté — son rayon est affiché ci-dessous.", false);
                    return;
                }
            } catch (SQLException ignored) {}
            SoundService.playError();
            showReturnFeedback("⛔ " + ex.getMessage(), true);
        } catch (SQLException ex) {
            SoundService.playError();
            showReturnFeedback("❌ Erreur SQLite : " + ex.getMessage(), true);
        }
    }

    private Livre resolveLivreFromEmprunt(Emprunt emp) {
        if (emp == null) return null;
        try {
            if (emp.getLivreIsbn() != null && !emp.getLivreIsbn().isBlank()) {
                Livre l = livreDao.findByIsbn(emp.getLivreIsbn());
                if (l != null) return l;
            }
            Exemplaire ex = exemplaireDao.findById(emp.getExemplaireId());
            if (ex != null && ex.getIsbn() != null) {
                return livreDao.findByIsbn(ex.getIsbn());
            }
        } catch (SQLException ignored) {}
        return null;
    }

    private void hideScanFeedback() {
        scanFeedbackBar.setVisible(false);
        scanFeedbackBar.setManaged(false);
        scanFeedbackActions.getChildren().clear();
    }

    private void showScanMessage(String msg, boolean error) {
        showScanFeedbackWithActions(msg, error ? "error" : "success", List.of());
    }

    private void showScanFeedbackWithActions(String msg, String variant, List<Button> actions) {
        scanFeedbackBar.getStyleClass().removeAll("success", "warning", "error");
        scanFeedbackBar.getStyleClass().add(variant != null ? variant : "success");
        scanFeedbackText.setText(msg);
        String textColor = "error".equals(variant) ? "#C85A32"
                : ("warning".equals(variant) ? "#8C610E" : "#1E5139");
        scanFeedbackText.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: " + textColor + ";");

        scanFeedbackActions.getChildren().clear();
        if (actions != null && !actions.isEmpty()) {
            scanFeedbackActions.getChildren().addAll(actions);
        }
        scanFeedbackBar.setVisible(true);
        scanFeedbackBar.setManaged(true);
    }

    private void showReturnFeedback(String msg, boolean error) {
        expressReturnFeedback.setText(msg);
        expressReturnFeedback.setStyle(error
                ? "-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #C85A32; -fx-background-color: #FCEEE8; -fx-padding: 6 10; -fx-background-radius: 8;"
                : "-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #1E5139; -fx-background-color: #E7F0EC; -fx-padding: 6 10; -fx-background-radius: 8;");
        expressReturnFeedback.setVisible(true);
        expressReturnFeedback.setManaged(true);
    }

    private void handlePrintActiveStudentBadge() {
        if (selectedStudent == null) return;
        try {
            String p = selectedStudent.getPrenom() != null ? selectedStudent.getPrenom().trim() : "";
            String n = selectedStudent.getNom() != null ? selectedStudent.getNom().trim().toUpperCase(Locale.ROOT) : "";
            String label = (p + " " + n).trim();
            if (label.isEmpty()) label = selectedStudent.getNumero();
            java.io.File file = new BadgeEleveService().exportBadgesToTempHtml(label, List.of(selectedStudent));
            SoundService.playSuccess();
            MainApp.openDocument(file);
            showScanMessage("🪪 Badge prêt à imprimer pour " + label, false);
        } catch (Exception ex) {
            SoundService.playError();
            showScanMessage("❌ Erreur badge : " + ex.getMessage(), true);
        }
    }
}

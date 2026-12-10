package fr.ecole.bcd.view;

import fr.ecole.bcd.MainApp;
import fr.ecole.bcd.controller.EtiquettesController;
import fr.ecole.bcd.database.ExemplaireDao;
import fr.ecole.bcd.database.IntakeQueueDao;
import fr.ecole.bcd.database.IntakeQueueDao.QueuedBook;
import fr.ecole.bcd.database.LivreDao;
import fr.ecole.bcd.model.Exemplaire;
import fr.ecole.bcd.model.Exemplaire.Statut;
import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.service.CoverCacheService;
import fr.ecole.bcd.service.LivreClassificationService;
import fr.ecole.bcd.service.LivreClassificationService.ClassificationResult;
import fr.ecole.bcd.service.LivreMetadataService;
import fr.ecole.bcd.service.LivreMetadataService.MetadataResult;
import fr.ecole.bcd.service.PlanBcdService;
import fr.ecole.bcd.service.PlanBcdService.EmplacementLivre;
import fr.ecole.bcd.service.SoundService;
import fr.ecole.bcd.view.IconHelper.Icon;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Studio unifié d'ajout de livres (Douchette rafale, Recherche API titre/auteur,
 * Sans code-barres CAMUS-xxxx et Saisie manuelle dans une seule fenêtre rapide).
 * <p>
 * Protégé contre toute fermeture accidentelle et adossé à {@link IntakeQueueDao}
 * pour conserver la pile d'étiquettes même sur de gros lots (300+ étiquettes).
 * </p>
 */
public final class BookIntakeStudioDialog {

    private static final int MAX_VISIBLE_ROWS = 80;
    private static volatile StudioInstance activeInstance;

    private BookIntakeStudioDialog() {
    }

    public static void show(Runnable onCatalogChanged) {
        new StudioInstance(onCatalogChanged).open();
    }

    /**
     * Transmet un code-barres scanné depuis la Douchette Téléphone Wi-Fi vers le Studio
     * s'il est actuellement ouvert.
     *
     * @return {@code true} si le Studio est ouvert et a pris en charge le scan
     */
    public static boolean handleExternalScan(String code) {
        StudioInstance inst = activeInstance;
        if (inst == null || code == null || code.isBlank()) {
            return false;
        }
        String trimmed = code.trim();
        Platform.runLater(() -> {
            inst.omnibarField.setText(trimmed);
            inst.handleOmnibarSubmit();
        });
        return true;
    }

    private static final class StudioInstance {

        private final Runnable onCatalogChanged;
        private final LivreDao livreDao = new LivreDao();
        private final ExemplaireDao exemplaireDao = new ExemplaireDao();
        private final IntakeQueueDao intakeQueueDao = new IntakeQueueDao();
        private final PlanBcdService planBcdService = new PlanBcdService();
        private final LivreMetadataService metadataService = new LivreMetadataService();
        private final LivreClassificationService classificationService = new LivreClassificationService();

        private Dialog<Void> dialog;
        private boolean allowClose = false;

        // Omnibar
        private final TextField omnibarField = new TextField();
        private final CheckBox chkRafale = new CheckBox("⚡ Mode Rafale Douchette (ajoute automatiquement dès qu'un ISBN est scanné)");
        private final ProgressIndicator apiSpinner = new ProgressIndicator();
        private final Label lblOmniStatus = new Label("Scannez un code-barres au dos du livre ou tapez un titre / auteur.");

        // Aperçu & vérification visuelle du livre scanné / sélectionné
        private Livre previewedLivre;
        private String selectedPileIsbn;
        private String editingExistingIsbn;
        private final Label lblPreviewBadge = new Label("En attente de scan");
        private final StackPane previewCoverSlot = new StackPane();
        private final Label lblPreviewTitle = new Label("Aucun livre sélectionné");
        private final Label lblPreviewAuthorPub = new Label("Scannez un livre ou cliquez sur un titre de la pile à droite pour vérifier sa couverture, son titre et son édition en grand.");
        private final FlowPane previewBadges = new FlowPane(6, 5);
        private final Label lblPreviewDesc = new Label();
        private final Button btnPreviewEdit = new Button("✏️ Modifier cette fiche");
        private final Button btnPreviewLoc = new Button("🗺️ Voir rayon");
        private final Button btnPreviewSearchAlt = new Button("🔄 Autres éditions / couvertures");

        // Résultats API
        private final VBox apiResultsBox = new VBox(8);
        private final ScrollPane apiResultsScroll = new ScrollPane(apiResultsBox);

        // Formulaire manuel / édition / sans code-barres
        private final Label lblManualHead = new Label("✏️ Complément manuel ou livre ancien sans code-barres");
        private final TextField tfTitle = new TextField();
        private final TextField tfAuthor = new TextField();
        private final TextField tfPublisher = new TextField();
        private final TextField tfIsbn = new TextField();
        private final TextField tfCoverUrl = new TextField();
        private final CheckBox chkNoBarcode = new CheckBox("🏷️ Sans code-barres (générer CAMUS-…)");
        private final ComboBox<String> cbGenre = new ComboBox<>();
        private final ComboBox<String> cbNiveau = new ComboBox<>();
        private final Spinner<Integer> spQty = new Spinner<>(1, 50, 1);
        private final Button btnSaveManual = new Button("➕ Enregistrer dans le catalogue");
        private final Button btnCancelEdit = new Button("Annuler modif");
        private final VBox manualCard = new VBox(8);

        // Pile persistante à droite (jusqu'à 300+ étiquettes)
        private List<QueuedBook> sessionItems = new ArrayList<>();
        private boolean showAllSessionItems = false;
        private final Label lblSessionCount = new Label("0 titre • 0 ét.");
        private final TextField tfSessionFilter = new TextField();
        private final VBox inlineLocationBanner = new VBox(4);
        private final Label lblInlineLocTitle = new Label();
        private final Label lblInlineLocDetail = new Label();
        private final VBox sessionListBox = new VBox(8);
        private final Button btnSendLabels = new Button("🏷️ Préparer 0 étiquette A4");

        private StudioInstance(Runnable onCatalogChanged) {
            this.onCatalogChanged = onCatalogChanged;
        }

        private void open() {
            dialog = new Dialog<>();
            MainApp.prepareDialog(dialog);
            dialog.setTitle("⚡ Ajouter des livres — Studio Unifié");
            dialog.setResizable(true);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

            Rectangle2D bounds = Screen.getPrimary().getVisualBounds();
            double prefW = Math.min(bounds.getWidth() * 0.94, 1480);
            double prefH = Math.min(bounds.getHeight() * 0.90, 920);
            dialog.getDialogPane().setMinWidth(Math.min(680, bounds.getWidth() * 0.90));
            dialog.getDialogPane().setMinHeight(Math.min(460, bounds.getHeight() * 0.85));
            dialog.getDialogPane().setPrefWidth(prefW);
            dialog.getDialogPane().setPrefHeight(prefH);

            VBox leftPane = buildLeftPane();
            VBox rightPane = buildRightSessionPane();
            leftPane.setMinWidth(320);
            rightPane.setMinWidth(300);

            SplitPane splitPane = new SplitPane(leftPane, rightPane);
            splitPane.setDividerPositions(0.52);

            VBox root = new VBox(splitPane);
            root.setPadding(new Insets(10, 14, 8, 14));
            VBox.setVgrow(splitPane, Priority.ALWAYS);

            dialog.getDialogPane().setContent(root);
            installCloseProtection();
            reloadSessionItems();
            Platform.runLater(omnibarField::requestFocus);
            activeInstance = this;
            try {
                dialog.showAndWait();
            } finally {
                if (activeInstance == this) {
                    activeInstance = null;
                }
            }
        }

        private void installCloseProtection() {
            // Bloquer la touche Échap pour ne jamais perdre une session par accident
            dialog.getDialogPane().addEventFilter(KeyEvent.KEY_PRESSED, ev -> {
                if (ev.getCode() == KeyCode.ESCAPE) {
                    ev.consume();
                }
            });

            // Confirmation obligatoire sur le bouton Fermer
            Node closeBtn = dialog.getDialogPane().lookupButton(ButtonType.CLOSE);
            if (closeBtn != null) {
                if (closeBtn instanceof Button b) {
                    b.setText("Fermer (garder la pile)");
                }
                closeBtn.addEventFilter(ActionEvent.ACTION, ev -> {
                    if (!allowClose) {
                        if (confirmCloseDialog()) {
                            allowClose = true;
                        } else {
                            ev.consume();
                            Platform.runLater(omnibarField::requestFocus);
                        }
                    }
                });
            }

            // Confirmation obligatoire sur la croix fenêtre (X)
            dialog.setOnCloseRequest(ev -> {
                if (!allowClose && !confirmCloseDialog()) {
                    ev.consume();
                    Platform.runLater(omnibarField::requestFocus);
                }
            });
        }

        private boolean confirmCloseDialog() {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            MainApp.prepareDialog(confirm);
            confirm.setTitle("Confirmer la fermeture");
            confirm.setHeaderText("Fermer la fenêtre d'ajout de livres ?");
            if (!sessionItems.isEmpty()) {
                int totalEx = sessionItems.stream().mapToInt(QueuedBook::quantite).sum();
                confirm.setContentText("Votre pile contient " + sessionItems.size() + " titre(s) (" + totalEx + " étiquette(s)).\n"
                        + "Elle est sauvegardée automatiquement : vous pourrez rouvrir cette fenêtre et continuer à scanner jusqu'à 300+ étiquettes.");
            } else {
                confirm.setContentText("Voulez-vous fermer la fenêtre d'ajout de livres ?");
            }

            ButtonType stayBtn = new ButtonType("Rester & scanner", ButtonBar.ButtonData.CANCEL_CLOSE);
            ButtonType closeBtn = new ButtonType("Fermer (garder la pile)", ButtonBar.ButtonData.OK_DONE);
            confirm.getButtonTypes().setAll(stayBtn, closeBtn);

            Optional<ButtonType> res = confirm.showAndWait();
            return res.isPresent() && res.get() == closeBtn;
        }

        private VBox buildLeftPane() {
            // ── 1. OMNIBAR UNIVERSELLE (toujours visible en haut) ─────────
            Label badge = new Label("⚡");
            badge.getStyleClass().add("scan-badge");

            omnibarField.setPromptText("Code-barres ISBN ou titre / auteur (ex: Petit Prince, Dahl)…");
            omnibarField.setStyle("-fx-background-color: transparent; -fx-border-color: transparent; -fx-font-size: 13.5px; -fx-font-weight: 600;");
            omnibarField.setOnAction(e -> handleOmnibarSubmit());
            HBox.setHgrow(omnibarField, Priority.ALWAYS);

            apiSpinner.setMaxSize(20, 20);
            apiSpinner.setVisible(false);
            apiSpinner.setManaged(false);

            Button btnGo = new Button("Rechercher / Ajouter");
            btnGo.getStyleClass().add("btn-blue");
            btnGo.setOnAction(e -> handleOmnibarSubmit());

            Button btnPhone = new Button("Téléphone");
            btnPhone.getStyleClass().add("btn-outline");
            IconHelper.applyIcon(btnPhone, Icon.SMARTPHONE, 14);
            btnPhone.setTooltip(new Tooltip("Utiliser votre iPhone/smartphone comme douchette sans fil Wi-Fi"));
            btnPhone.setOnAction(e -> {
                PhoneScannerDialog.show();
                Platform.runLater(omnibarField::requestFocus);
            });

            HBox omniRow = new HBox(8, badge, omnibarField, apiSpinner, btnGo, btnPhone);
            omniRow.setAlignment(Pos.CENTER_LEFT);

            chkRafale.setSelected(true);
            chkRafale.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #1E5139;");

            lblOmniStatus.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 600; -fx-text-fill: #665E53;");
            lblOmniStatus.setWrapText(true);

            VBox omniCard = new VBox(8, omniRow, chkRafale, lblOmniStatus);
            omniCard.getStyleClass().add("scan-hero-card");

            // ── 2. APERÇU VISUEL & CONTRÔLE DE COUVERTURE ────────────────
            VBox previewCard = buildPreviewCard();

            // ── 3. RÉSULTATS API TITRE / AUTEUR ──────────────────────────
            apiResultsScroll.setFitToWidth(true);
            apiResultsScroll.setPrefViewportHeight(230);
            apiResultsScroll.setMaxHeight(340);
            apiResultsScroll.setVisible(false);
            apiResultsScroll.setManaged(false);
            apiResultsScroll.getStyleClass().add("tab-scroll-pane");

            // ── 4. FICHE RAPIDE / ÉDITION / SANS CODE-BARRES ─────────────
            lblManualHead.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

            tfTitle.setPromptText("Titre du livre *");
            tfAuthor.setPromptText("Auteur");
            tfPublisher.setPromptText("Éditeur");
            tfIsbn.setPromptText("ISBN (laisser vide ou cocher Sans code)");
            tfCoverUrl.setPromptText("URL de couverture (auto ou lien image)…");

            chkNoBarcode.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #8C610E;");
            chkNoBarcode.selectedProperty().addListener((obs, o, checked) -> {
                if (editingExistingIsbn != null) return;
                tfIsbn.setDisable(checked);
                if (checked) tfIsbn.setPromptText("Code CAMUS-xxxx généré automatiquement");
                else tfIsbn.setPromptText("ISBN (laisser vide ou cocher Sans code)");
            });

            cbGenre.getItems().addAll("", "Roman", "Album", "BD", "Documentaire", "Conte",
                    "Poésie / Théâtre", "Revue / Magazine", "Manga", "Autre");
            cbGenre.setPromptText("Genre (auto si vide)");
            cbGenre.setMaxWidth(Double.MAX_VALUE);

            cbNiveau.getItems().addAll("", "Maternelle", "CP", "CE1", "CE2", "CM1", "CM2", "Cycle 2", "Cycle 3");
            cbNiveau.setPromptText("Niveau (auto si vide)");
            cbNiveau.setMaxWidth(Double.MAX_VALUE);

            spQty.setPrefWidth(76);
            spQty.setEditable(true);

            GridPane formGrid = new GridPane();
            formGrid.setHgap(10);
            formGrid.setVgap(8);
            ColumnConstraints c1 = new ColumnConstraints();
            c1.setPercentWidth(50);
            c1.setHgrow(Priority.ALWAYS);
            ColumnConstraints c2 = new ColumnConstraints();
            c2.setPercentWidth(50);
            c2.setHgrow(Priority.ALWAYS);
            formGrid.getColumnConstraints().addAll(c1, c2);

            formGrid.add(tfTitle, 0, 0);
            formGrid.add(tfAuthor, 1, 0);
            formGrid.add(tfPublisher, 0, 1);
            formGrid.add(tfIsbn, 1, 1);
            formGrid.add(cbGenre, 0, 2);
            formGrid.add(cbNiveau, 1, 2);
            formGrid.add(tfCoverUrl, 0, 3);
            GridPane.setColumnSpan(tfCoverUrl, 2);

            Label qtyLbl = new Label("Exemplaires :");
            qtyLbl.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #665E53;");

            Region rSp = new Region();
            HBox.setHgrow(rSp, Priority.ALWAYS);

            btnCancelEdit.getStyleClass().addAll("btn-outline", "btn-sm");
            btnCancelEdit.setVisible(false);
            btnCancelEdit.setManaged(false);
            btnCancelEdit.setOnAction(e -> {
                exitEditMode();
                Platform.runLater(omnibarField::requestFocus);
            });

            btnSaveManual.getStyleClass().add("btn-blue");
            btnSaveManual.setOnAction(e -> handleSaveManual());

            HBox bottomManualRow = new HBox(8, chkNoBarcode, rSp, qtyLbl, spQty, btnCancelEdit, btnSaveManual);
            bottomManualRow.setAlignment(Pos.CENTER_LEFT);

            manualCard.getStyleClass().add("intake-manual-card");
            manualCard.getChildren().addAll(lblManualHead, formGrid, bottomManualRow);

            VBox leftBody = new VBox(10, previewCard, apiResultsScroll, manualCard);
            leftBody.setPadding(new Insets(0, 4, 4, 0));

            ScrollPane leftScroll = new ScrollPane(leftBody);
            leftScroll.setFitToWidth(true);
            leftScroll.getStyleClass().add("tab-scroll-pane");
            VBox.setVgrow(leftScroll, Priority.ALWAYS);

            VBox leftPane = new VBox(10, omniCard, leftScroll);
            leftPane.setPadding(new Insets(0, 6, 0, 0));
            return leftPane;
        }

        private VBox buildPreviewCard() {
            Label headTitle = new Label("Aperçu & vérification visuelle");
            IconHelper.applyIcon(headTitle, Icon.SEARCH, 14, "#1E5139");
            headTitle.setStyle("-fx-font-size: 12.5px; -fx-font-weight: 800; -fx-text-fill: #1E5139;");

            lblPreviewBadge.getStyleClass().add("intake-meta-pill");

            Region headSp = new Region();
            HBox.setHgrow(headSp, Priority.ALWAYS);
            HBox head = new HBox(8, headTitle, headSp, lblPreviewBadge);
            head.setAlignment(Pos.CENTER_LEFT);

            previewCoverSlot.setMinSize(100, 142);
            previewCoverSlot.setPrefSize(100, 142);
            previewCoverSlot.setMaxSize(100, 142);
            previewCoverSlot.getChildren().setAll(createCoverNode(null, 100, 142, true));

            lblPreviewTitle.setStyle("-fx-font-size: 15px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
            lblPreviewTitle.setWrapText(true);
            lblPreviewTitle.setMaxWidth(Double.MAX_VALUE);

            lblPreviewAuthorPub.setStyle("-fx-font-size: 12px; -fx-font-weight: 600; -fx-text-fill: #4A433B;");
            lblPreviewAuthorPub.setWrapText(true);
            lblPreviewAuthorPub.setMaxWidth(Double.MAX_VALUE);

            lblPreviewDesc.setStyle("-fx-font-size: 11px; -fx-text-fill: #665E53;");
            lblPreviewDesc.setWrapText(true);
            lblPreviewDesc.setMaxWidth(Double.MAX_VALUE);
            lblPreviewDesc.setVisible(false);
            lblPreviewDesc.setManaged(false);

            btnPreviewEdit.getStyleClass().addAll("btn-outline", "btn-sm");
            btnPreviewEdit.setDisable(true);
            btnPreviewEdit.setOnAction(e -> {
                if (previewedLivre != null) enterEditMode(previewedLivre);
            });

            btnPreviewLoc.getStyleClass().addAll("btn-outline", "btn-sm");
            btnPreviewLoc.setDisable(true);
            btnPreviewLoc.setOnAction(e -> {
                if (previewedLivre != null) showInlineLocation(previewedLivre);
            });

            btnPreviewSearchAlt.getStyleClass().addAll("btn-outline", "btn-sm");
            btnPreviewSearchAlt.setDisable(true);
            btnPreviewSearchAlt.setTooltip(new Tooltip("Rechercher d'autres éditions ou couvertures sur BnF / Google Books"));
            btnPreviewSearchAlt.setOnAction(e -> {
                if (previewedLivre != null && previewedLivre.getTitre() != null && !previewedLivre.getTitre().isBlank()) {
                    handleTitleAuthorSearch(previewedLivre.getTitre());
                }
            });

            FlowPane actions = new FlowPane(6, 5, btnPreviewEdit, btnPreviewLoc, btnPreviewSearchAlt);
            actions.setAlignment(Pos.CENTER_LEFT);

            VBox infoCol = new VBox(5, lblPreviewTitle, lblPreviewAuthorPub, previewBadges, lblPreviewDesc, actions);
            HBox.setHgrow(infoCol, Priority.ALWAYS);
            infoCol.setMinWidth(0);

            HBox body = new HBox(14, previewCoverSlot, infoCol);
            body.setAlignment(Pos.TOP_LEFT);

            VBox card = new VBox(8, head, body);
            card.getStyleClass().add("intake-preview-card");
            return card;
        }

        private void showPreview(Livre l, String contextLabel) {
            previewedLivre = l;
            if (l == null) {
                selectedPileIsbn = null;
                lblPreviewBadge.setText("En attente de scan");
                previewCoverSlot.getChildren().setAll(createCoverNode(null, 100, 142, true));
                lblPreviewTitle.setText("Aucun livre sélectionné");
                lblPreviewAuthorPub.setText("Scannez un livre ou cliquez sur un titre de la pile à droite pour vérifier sa couverture, son titre et son édition en grand.");
                previewBadges.getChildren().clear();
                lblPreviewDesc.setVisible(false);
                lblPreviewDesc.setManaged(false);
                btnPreviewEdit.setDisable(true);
                btnPreviewLoc.setDisable(true);
                btnPreviewSearchAlt.setDisable(true);
                refreshPileSelectionStyles();
                return;
            }

            selectedPileIsbn = l.getIsbn();
            lblPreviewBadge.setText(contextLabel != null && !contextLabel.isBlank() ? contextLabel : "Aperçu");
            previewCoverSlot.getChildren().setAll(createCoverNode(l.getCouvertureUrl(), 100, 142, true));

            String title = (l.getTitre() != null && !l.getTitre().isBlank()) ? l.getTitre() : "(Titre non renseigné)";
            lblPreviewTitle.setText(title);

            String author = (l.getAuteur() != null && !l.getAuteur().isBlank()) ? l.getAuteur() : "Auteur non renseigné";
            String publisher = (l.getEditeur() != null && !l.getEditeur().isBlank()) ? " • Éd. " + l.getEditeur() : "";
            lblPreviewAuthorPub.setText(author + publisher);

            previewBadges.getChildren().clear();
            if (l.getIsbn() != null && !l.getIsbn().isBlank()) {
                Label pIsbn = new Label("🔖 " + l.getIsbn());
                pIsbn.getStyleClass().add("intake-meta-pill");
                previewBadges.getChildren().add(pIsbn);
            }
            if (l.getGenre() != null && !l.getGenre().isBlank()) {
                Label pGenre = new Label(l.getGenre());
                pGenre.getStyleClass().add("intake-meta-pill");
                previewBadges.getChildren().add(pGenre);
            }
            if (l.getNiveau() != null && !l.getNiveau().isBlank()) {
                Label pNiv = new Label(l.getNiveau());
                pNiv.getStyleClass().add("book-card-niveau");
                previewBadges.getChildren().add(pNiv);
            }
            var zone = planBcdService.determineZoneForLivre(l);
            if (zone != null) {
                Label pZone = new Label("📍 Zone " + zone.getDisplayCode() + " — " + zone.getNomCourt());
                pZone.getStyleClass().add("emplacement-pill-gold");
                previewBadges.getChildren().add(pZone);
            }
            var taille = fr.ecole.bcd.service.BarcodeService.detectTailleLivre(l);
            String fmtText = (l.getFormatCm() != null && !l.getFormatCm().isBlank()) ? " (" + l.getFormatCm() + ")" : "";
            Label pTaille = new Label(taille.getLibelle() + fmtText);
            pTaille.getStyleClass().add("intake-meta-pill");
            previewBadges.getChildren().add(pTaille);
            if (l.getCouvertureUrl() == null || l.getCouvertureUrl().isBlank()) {
                Label pNoCover = new Label("⚠️ Sans couverture");
                pNoCover.getStyleClass().add("intake-meta-pill-warn");
                previewBadges.getChildren().add(pNoCover);
            }

            String desc = l.getDescription() != null ? l.getDescription().trim() : "";
            if (!desc.isEmpty()) {
                if (desc.length() > 240) desc = desc.substring(0, 237) + "…";
                lblPreviewDesc.setText(desc);
                lblPreviewDesc.setVisible(true);
                lblPreviewDesc.setManaged(true);
            } else {
                lblPreviewDesc.setVisible(false);
                lblPreviewDesc.setManaged(false);
            }

            btnPreviewEdit.setDisable(l.getIsbn() == null || l.getIsbn().isBlank());
            btnPreviewLoc.setDisable(false);
            btnPreviewSearchAlt.setDisable(l.getTitre() == null || l.getTitre().isBlank());
            refreshPileSelectionStyles();
        }

        private void refreshPileSelectionStyles() {
            for (Node node : sessionListBox.getChildren()) {
                Object data = node.getUserData();
                if (data instanceof String isbn) {
                    node.getStyleClass().remove("intake-session-item-selected");
                    if (selectedPileIsbn != null && selectedPileIsbn.equals(isbn)) {
                        node.getStyleClass().add("intake-session-item-selected");
                    }
                }
            }
        }

        private void enterEditMode(Livre l) {
            if (l == null || l.getIsbn() == null || l.getIsbn().isBlank()) return;
            editingExistingIsbn = l.getIsbn();
            fillManualFormFromLivre(l, false);
            tfIsbn.setText(l.getIsbn());
            tfIsbn.setDisable(true);
            chkNoBarcode.setSelected(false);
            chkNoBarcode.setDisable(true);
            spQty.setDisable(true);
            lblManualHead.setText("✏️ Modification de la fiche (" + l.getIsbn() + ")");
            btnSaveManual.setText("💾 Mettre à jour la fiche");
            btnCancelEdit.setVisible(true);
            btnCancelEdit.setManaged(true);
            tfTitle.requestFocus();
            tfTitle.selectAll();
        }

        private void exitEditMode() {
            editingExistingIsbn = null;
            tfTitle.clear();
            tfAuthor.clear();
            tfPublisher.clear();
            tfIsbn.clear();
            tfCoverUrl.clear();
            tfIsbn.setDisable(false);
            chkNoBarcode.setDisable(false);
            chkNoBarcode.setSelected(false);
            spQty.setDisable(false);
            spQty.getValueFactory().setValue(1);
            cbGenre.setValue("");
            cbNiveau.setValue("");
            lblManualHead.setText("✏️ Complément manuel ou livre ancien sans code-barres");
            btnSaveManual.setText("➕ Enregistrer dans le catalogue");
            btnCancelEdit.setVisible(false);
            btnCancelEdit.setManaged(false);
        }

        private StackPane createCoverNode(String url, double width, double height, boolean large) {
            StackPane frame = new StackPane();
            frame.getStyleClass().add(large ? "intake-cover-frame" : "intake-cover-thumb");
            frame.setMinSize(width, height);
            frame.setPrefSize(width, height);
            frame.setMaxSize(width, height);

            Node placeholder;
            if (large) {
                Label noCovLbl = new Label("Pas de\ncouverture");
                noCovLbl.setStyle("-fx-font-size: 11px; -fx-font-weight: 700; -fx-text-fill: #8A8175; -fx-text-alignment: center;");
                noCovLbl.setWrapText(true);
                noCovLbl.setAlignment(Pos.CENTER);
                VBox phBox = new VBox(6, IconHelper.icon(Icon.BOOK_OPEN, 28, "#8A8175"), noCovLbl);
                phBox.setAlignment(Pos.CENTER);
                placeholder = phBox;
            } else {
                placeholder = IconHelper.icon(Icon.BOOK_OPEN, 18, "#8A8175");
            }
            frame.getChildren().add(placeholder);

            if (url != null && !url.isBlank()) {
                String cleanUrl = url.trim();
                ImageView iv = new ImageView();
                iv.setFitWidth(width - 4);
                iv.setFitHeight(height - 4);
                iv.setPreserveRatio(true);
                iv.setSmooth(true);
                iv.setVisible(false);
                frame.getChildren().add(iv);

                Image ready = CoverCacheService.getCachedIfReady(cleanUrl);
                if (ready != null) {
                    iv.setImage(ready);
                    iv.setVisible(true);
                    placeholder.setVisible(false);
                } else {
                    CoverCacheService.loadCover(cleanUrl, img -> {
                        iv.setImage(img);
                        iv.setVisible(true);
                        placeholder.setVisible(false);
                    }, () -> {});
                }
            }
            return frame;
        }

        private VBox buildRightSessionPane() {
            Label headTitle = new Label("Pile d'ajout & étiquettes");
            IconHelper.applyIcon(headTitle, Icon.PACKAGE, 14, "#1F1B16");
            headTitle.setStyle("-fx-font-size: 13px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
            lblSessionCount.getStyleClass().add("pill-green");

            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            HBox head = new HBox(8, headTitle, sp, lblSessionCount);
            head.setAlignment(Pos.CENTER_LEFT);

            tfSessionFilter.setPromptText("🔍 Filtrer dans la pile (titre, auteur, ISBN)…");
            tfSessionFilter.textProperty().addListener((obs, o, n) -> renderSessionList());

            Label hintLbl = new Label("Cliquez sur un livre pour voir sa grande couverture et vérifier sa fiche à gauche.");
            hintLbl.setStyle("-fx-font-size: 10.5px; -fx-text-fill: #665E53; -fx-font-style: italic;");
            hintLbl.setWrapText(true);

            // Bandeau de repérage INLINE (jamais de fermeture de la fenêtre !)
            lblInlineLocTitle.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 800; -fx-text-fill: #8C610E;");
            lblInlineLocTitle.setWrapText(true);
            lblInlineLocDetail.setStyle("-fx-font-size: 11px; -fx-text-fill: #1F1B16;");
            lblInlineLocDetail.setWrapText(true);

            Button btnHideLoc = new Button("✕");
            btnHideLoc.getStyleClass().addAll("btn-outline", "btn-sm");
            btnHideLoc.setOnAction(e -> {
                inlineLocationBanner.setVisible(false);
                inlineLocationBanner.setManaged(false);
                Platform.runLater(omnibarField::requestFocus);
            });
            Region locSp = new Region();
            HBox.setHgrow(locSp, Priority.ALWAYS);
            HBox locTopRow = new HBox(6, lblInlineLocTitle, locSp, btnHideLoc);
            locTopRow.setAlignment(Pos.CENTER_LEFT);

            inlineLocationBanner.getStyleClass().add("shelving-tip-box");
            inlineLocationBanner.getChildren().setAll(locTopRow, lblInlineLocDetail);
            inlineLocationBanner.setVisible(false);
            inlineLocationBanner.setManaged(false);

            ScrollPane listScroll = new ScrollPane(sessionListBox);
            listScroll.setFitToWidth(true);
            listScroll.getStyleClass().add("tab-scroll-pane");
            VBox.setVgrow(listScroll, Priority.ALWAYS);

            btnSendLabels.getStyleClass().add("btn-blue");
            btnSendLabels.setMaxWidth(Double.MAX_VALUE);
            btnSendLabels.setDisable(true);
            btnSendLabels.setOnAction(e -> sendSessionToEtiquettes());

            Button btnTodayRecovery = new Button("📅 Ajouts du jour");
            btnTodayRecovery.getStyleClass().addAll("btn-outline", "btn-sm");
            btnTodayRecovery.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(btnTodayRecovery, Priority.ALWAYS);
            btnTodayRecovery.setTooltip(new Tooltip("Récupérer dans la pile tous les livres ajoutés aujourd'hui"));
            btnTodayRecovery.setOnAction(e -> handleImportAddedToday());

            Button btnClearPile = new Button("🧹 Vider la pile");
            btnClearPile.getStyleClass().addAll("btn-danger-outline", "btn-sm");
            btnClearPile.setOnAction(e -> handleClearPile());

            HBox secondaryRow = new HBox(8, btnTodayRecovery, btnClearPile);
            secondaryRow.setAlignment(Pos.CENTER_LEFT);

            VBox panel = new VBox(8, head, tfSessionFilter, hintLbl, inlineLocationBanner, listScroll, btnSendLabels, secondaryRow);
            panel.getStyleClass().add("intake-session-panel");
            return panel;
        }

        // ====================================================================
        // LOGIQUE OMNIBAR (ISBN DOUCHETTE vs RECHERCHE TITRE/AUTEUR API)
        // ====================================================================

        private void handleOmnibarSubmit() {
            String raw = omnibarField.getText() != null ? omnibarField.getText().trim() : "";
            if (raw.isEmpty()) return;

            String cleanIsbn = LivreMetadataService.cleanIsbn(raw);
            boolean looksLikeIsbn = !cleanIsbn.isEmpty()
                    && (cleanIsbn.length() == 10 || cleanIsbn.length() == 13)
                    && raw.replaceAll("[-\\s]", "").matches("(?i)[0-9X]{10,13}");

            if (looksLikeIsbn) {
                handleIsbnInput(cleanIsbn);
            } else {
                handleTitleAuthorSearch(raw);
            }
        }

        private void handleIsbnInput(String cleanIsbn) {
            omnibarField.clear();
            try {
                Livre existing = livreDao.findByIsbn(cleanIsbn);
                if (existing != null) {
                    if (chkRafale.isSelected()) {
                        saveBookAndCopies(existing, 1, false);
                        setStatus("✅ +1 exemplaire ajouté pour « " + existing.getTitre() + " ».", false);
                        omnibarField.requestFocus();
                    } else {
                        showPreview(existing, "Déjà au catalogue");
                        fillManualFormFromLivre(existing, false);
                        setStatus("ℹ️ Déjà au catalogue : « " + existing.getTitre() + " » — ajustez ou cliquez Enregistrer.", false);
                    }
                    return;
                }
            } catch (SQLException ex) {
                setStatus("❌ Erreur SQLite : " + ex.getMessage(), true);
                return;
            }

            // Requête API cascade pour ISBN inconnu
            setLoading(true, "🔎 Recherche BnF / Google Books / OpenLibrary pour " + cleanIsbn + "…");
            Task<MetadataResult> task = new Task<>() {
                @Override
                protected MetadataResult call() {
                    return metadataService.rechercher(cleanIsbn);
                }
            };
            task.setOnSucceeded(e -> {
                setLoading(false, null);
                MetadataResult res = task.getValue();
                if (res != null && res.isFound()) {
                    if (chkRafale.isSelected()) {
                        Livre l = enrichWithAutoClassification(res.toLivre());
                        saveBookAndCopies(l, 1, false);
                        setStatus("⚡ Ajouté via " + res.getSource() + " : « " + l.getTitre() + " ».", false);
                        omnibarField.requestFocus();
                    } else {
                        renderApiResults(List.of(res));
                        Livre previewL = enrichWithAutoClassification(res.toLivre());
                        showPreview(previewL, "Résultat " + res.getSource());
                        fillManualFormFromLivre(previewL, false);
                        setStatus("✨ Trouvé sur " + res.getSource() + " : vérifiez la couverture et validez.", false);
                    }
                } else {
                    tfIsbn.setText(cleanIsbn);
                    chkNoBarcode.setSelected(false);
                    tfTitle.requestFocus();
                    SoundService.playWarning();
                    setStatus("⚠️ ISBN " + cleanIsbn + " introuvable en ligne — saisissez le titre ci-dessous.", true);
                }
            });
            task.setOnFailed(e -> {
                setLoading(false, "⚠️ Hors ligne ou erreur API — complétez manuellement.");
                tfIsbn.setText(cleanIsbn);
                tfTitle.requestFocus();
            });
            runDaemon(task);
        }

        private void handleTitleAuthorSearch(String query) {
            setLoading(true, "🔎 Recherche de « " + query + " » sur BnF, Google Books & OpenLibrary…");
            Task<List<MetadataResult>> task = new Task<>() {
                @Override
                protected List<MetadataResult> call() {
                    return metadataService.rechercherParTitreAuteur(query, "", 6);
                }
            };
            task.setOnSucceeded(e -> {
                setLoading(false, null);
                List<MetadataResult> results = task.getValue();
                if (results != null && !results.isEmpty()) {
                    renderApiResults(results);
                    setStatus("📚 " + results.size() + " correspondance(s) API trouvée(s) — cliquez ⚡ Ajouter ou 🏷️ Sans code.", false);
                } else {
                    apiResultsScroll.setVisible(false);
                    apiResultsScroll.setManaged(false);
                    tfTitle.setText(query);
                    tfAuthor.requestFocus();
                    setStatus("✏️ Aucun résultat API : formulaire pré-rempli avec « " + query + " ».", false);
                }
            });
            task.setOnFailed(e -> {
                setLoading(false, "✏️ Mode hors-ligne : formulaire pré-rempli avec « " + query + " ».");
                tfTitle.setText(query);
                tfAuthor.requestFocus();
            });
            runDaemon(task);
        }

        private void renderApiResults(List<MetadataResult> results) {
            apiResultsBox.getChildren().clear();
            for (MetadataResult res : results) {
                HBox card = new HBox(10);
                card.getStyleClass().add("intake-api-card");
                card.setAlignment(Pos.TOP_LEFT);
                card.setStyle("-fx-cursor: hand;");

                StackPane thumb = createCoverNode(res.getCouvertureUrl(), 48, 68, false);

                String src = res.getSource() != null ? res.getSource() : "API";
                Label srcBadge = new Label(src);
                String srcLower = src.toLowerCase(Locale.ROOT);
                srcBadge.getStyleClass().add(srcLower.contains("bnf") ? "source-badge-bnf"
                        : (srcLower.contains("google") ? "source-badge-google" : "source-badge-openlib"));

                Label titleLbl = new Label(res.getTitre());
                titleLbl.setStyle("-fx-font-size: 13px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
                titleLbl.setWrapText(true);
                titleLbl.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(titleLbl, Priority.ALWAYS);

                HBox titleRow = new HBox(6, srcBadge, titleLbl);
                titleRow.setAlignment(Pos.TOP_LEFT);

                StringBuilder metaSb = new StringBuilder();
                metaSb.append(res.getAuteur() != null && !res.getAuteur().isBlank() ? res.getAuteur() : "Auteur inconnu");
                if (res.getEditeur() != null && !res.getEditeur().isBlank()) metaSb.append(" • ").append(res.getEditeur());
                if (res.getDatePublication() != null && !res.getDatePublication().isBlank()) metaSb.append(" (").append(res.getDatePublication()).append(")");
                metaSb.append(res.getIsbn() != null && !res.getIsbn().isBlank() ? " • " + res.getIsbn() : " • Sans ISBN");
                Label metaLbl = new Label(metaSb.toString());
                metaLbl.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53;");
                metaLbl.setWrapText(true);

                Button btnQuickAdd = new Button("⚡ Ajouter");
                btnQuickAdd.getStyleClass().addAll("btn-blue", "btn-sm");
                btnQuickAdd.setOnAction(e -> {
                    e.consume();
                    Livre l = enrichWithAutoClassification(res.toLivre());
                    boolean generated = false;
                    if (l.getIsbn() == null || l.getIsbn().isBlank()) {
                        try {
                            l.setIsbn(livreDao.generateUniqueBcdCode());
                            generated = true;
                        } catch (SQLException ignored) {}
                    }
                    saveBookAndCopies(l, 1, generated);
                    omnibarField.clear();
                    omnibarField.requestFocus();
                });

                Button btnSansCode = new Button("🏷️ Sans code");
                btnSansCode.getStyleClass().addAll("btn-outline", "btn-sm");
                btnSansCode.setOnAction(e -> {
                    e.consume();
                    try {
                        Livre l = enrichWithAutoClassification(res.toLivre());
                        l.setIsbn(livreDao.generateUniqueBcdCode());
                        saveBookAndCopies(l, 1, true);
                        omnibarField.clear();
                        omnibarField.requestFocus();
                    } catch (SQLException ex) {
                        setStatus("❌ Erreur : " + ex.getMessage(), true);
                    }
                });

                Button btnInspectRes = new Button("Aperçu");
                btnInspectRes.getStyleClass().addAll("btn-outline", "btn-sm");
                IconHelper.applyIcon(btnInspectRes, Icon.EYE, 12);
                btnInspectRes.setTooltip(new Tooltip("Afficher cette édition et sa couverture en grand"));
                btnInspectRes.setOnAction(e -> {
                    e.consume();
                    showPreview(res.toLivre(), "Résultat " + src);
                });

                Button btnEditFill = new Button("Utiliser");
                btnEditFill.getStyleClass().addAll("btn-outline", "btn-sm");
                IconHelper.applyIcon(btnEditFill, Icon.EDIT, 12);
                btnEditFill.setTooltip(new Tooltip("Copier ces infos (et la couverture) dans le formulaire ci-dessous"));
                btnEditFill.setOnAction(e -> {
                    e.consume();
                    Livre chosen = res.toLivre();
                    if (editingExistingIsbn != null) {
                        tfTitle.setText(chosen.getTitre() != null ? chosen.getTitre() : "");
                        tfAuthor.setText(chosen.getAuteur() != null ? chosen.getAuteur() : "");
                        tfPublisher.setText(chosen.getEditeur() != null ? chosen.getEditeur() : "");
                        tfCoverUrl.setText(chosen.getCouvertureUrl() != null ? chosen.getCouvertureUrl() : "");
                        cbGenre.setValue(chosen.getGenre() != null ? chosen.getGenre() : "");
                        cbNiveau.setValue(chosen.getNiveau() != null ? chosen.getNiveau() : "");
                        tfTitle.requestFocus();
                    } else {
                        fillManualFormFromLivre(chosen, false);
                        showPreview(chosen, "Résultat " + src);
                        tfTitle.requestFocus();
                    }
                });

                FlowPane actionRow = new FlowPane(6, 5, btnQuickAdd, btnSansCode, btnInspectRes, btnEditFill);
                actionRow.setAlignment(Pos.CENTER_LEFT);

                VBox infoCol = new VBox(4, titleRow, metaLbl, actionRow);
                HBox.setHgrow(infoCol, Priority.ALWAYS);
                infoCol.setMinWidth(0);

                card.getChildren().addAll(thumb, infoCol);
                card.setOnMouseClicked(e -> showPreview(res.toLivre(), "Résultat " + src));
                apiResultsBox.getChildren().add(card);
            }
            apiResultsScroll.setVisible(true);
            apiResultsScroll.setManaged(true);
        }

        private void fillManualFormFromLivre(Livre l, boolean noBarcode) {
            tfTitle.setText(l.getTitre() != null ? l.getTitre() : "");
            tfAuthor.setText(l.getAuteur() != null ? l.getAuteur() : "");
            tfPublisher.setText(l.getEditeur() != null ? l.getEditeur() : "");
            tfCoverUrl.setText(l.getCouvertureUrl() != null ? l.getCouvertureUrl() : "");
            boolean emptyIsbn = noBarcode || l.getIsbn() == null || l.getIsbn().isBlank();
            chkNoBarcode.setSelected(emptyIsbn);
            tfIsbn.setDisable(emptyIsbn);
            tfIsbn.setText(!emptyIsbn ? l.getIsbn() : "");
            cbGenre.setValue(l.getGenre() != null ? l.getGenre() : "");
            cbNiveau.setValue(l.getNiveau() != null ? l.getNiveau() : "");
        }

        private void handleSaveManual() {
            String title = tfTitle.getText() != null ? tfTitle.getText().trim() : "";
            if (title.isEmpty()) {
                SoundService.playWarning();
                setStatus("⚠️ Le titre du livre est obligatoire.", true);
                tfTitle.requestFocus();
                return;
            }

            try {
                if (editingExistingIsbn != null) {
                    Livre existing = livreDao.findByIsbn(editingExistingIsbn);
                    if (existing == null) {
                        SoundService.playError();
                        setStatus("❌ Fiche introuvable en base : " + editingExistingIsbn, true);
                        exitEditMode();
                        return;
                    }
                    existing.setTitre(title);
                    existing.setAuteur(tfAuthor.getText() != null ? tfAuthor.getText().trim() : "");
                    existing.setEditeur(tfPublisher.getText() != null ? tfPublisher.getText().trim() : "");
                    existing.setCouvertureUrl(tfCoverUrl.getText() != null ? tfCoverUrl.getText().trim() : "");
                    existing.setGenre(cbGenre.getValue() != null ? cbGenre.getValue() : "");
                    existing.setNiveau(cbNiveau.getValue() != null ? cbNiveau.getValue() : "");
                    enrichWithAutoClassification(existing);

                    livreDao.update(existing);
                    SoundService.playSuccess();
                    exitEditMode();
                    reloadSessionItems();
                    showPreview(existing, "Fiche mise à jour");
                    if (onCatalogChanged != null) onCatalogChanged.run();
                    MainApp.refreshHeaderKpisGlobal();
                    setStatus("✅ Fiche mise à jour : « " + existing.getTitre() + " ».", false);
                    omnibarField.requestFocus();
                    return;
                }

                boolean noCode = chkNoBarcode.isSelected() || tfIsbn.getText() == null || tfIsbn.getText().isBlank();
                String code = noCode ? livreDao.generateUniqueBcdCode() : LivreMetadataService.cleanIsbn(tfIsbn.getText());
                if (code.isEmpty()) code = livreDao.generateUniqueBcdCode();

                Livre l = new Livre();
                l.setIsbn(code);
                l.setTitre(title);
                l.setAuteur(tfAuthor.getText() != null ? tfAuthor.getText().trim() : "");
                l.setEditeur(tfPublisher.getText() != null ? tfPublisher.getText().trim() : "");
                l.setCouvertureUrl(tfCoverUrl.getText() != null ? tfCoverUrl.getText().trim() : "");
                l.setGenre(cbGenre.getValue() != null ? cbGenre.getValue() : "");
                l.setNiveau(cbNiveau.getValue() != null ? cbNiveau.getValue() : "");

                l = enrichWithAutoClassification(l);
                int qty = spQty.getValue() != null ? Math.max(1, spQty.getValue()) : 1;

                saveBookAndCopies(l, qty, noCode || code.startsWith("CAMUS-"));

                // Reset formulaire manuel
                exitEditMode();
                omnibarField.requestFocus();
            } catch (SQLException ex) {
                SoundService.playError();
                setStatus("❌ Erreur SQLite : " + ex.getMessage(), true);
            }
        }

        private Livre enrichWithAutoClassification(Livre l) {
            if (l == null) return null;
            ClassificationResult cr = classificationService.classifyFromLivre(l);
            if ((l.getGenre() == null || l.getGenre().isBlank()) && cr.getGenre() != null) l.setGenre(cr.getGenre());
            if ((l.getTheme() == null || l.getTheme().isBlank()) && cr.getTheme() != null) l.setTheme(cr.getTheme());
            if ((l.getNiveau() == null || l.getNiveau().isBlank()) && cr.getNiveau() != null) l.setNiveau(cr.getNiveau());
            return l;
        }

        private void saveBookAndCopies(Livre l, int qty, boolean needsLabel) {
            try {
                Livre existing = livreDao.findByIsbn(l.getIsbn());
                if (existing == null) {
                    livreDao.insert(l);
                    existing = l;
                }
                for (int i = 0; i < qty; i++) {
                    exemplaireDao.insert(new Exemplaire(existing.getIsbn(), Statut.DISPONIBLE, LocalDate.now()));
                }
                boolean labelFlag = needsLabel || (existing.getIsbn() != null && existing.getIsbn().startsWith("CAMUS-"));
                intakeQueueDao.recordAdded(existing.getIsbn(), qty, labelFlag);

                SoundService.playSuccess();
                reloadSessionItems();
                showPreview(existing, "Enregistré dans la pile");
                if (onCatalogChanged != null) onCatalogChanged.run();
                MainApp.refreshHeaderKpisGlobal();
                setStatus("✅ Enregistré : « " + existing.getTitre() + " » (+" + qty + " ex. dans la pile).", false);
            } catch (SQLException ex) {
                SoundService.playError();
                setStatus("❌ Impossible d'enregistrer : " + ex.getMessage(), true);
            }
        }

        private void reloadSessionItems() {
            try {
                sessionItems = intakeQueueDao.findAllWithLivres();
            } catch (SQLException ex) {
                sessionItems = new ArrayList<>();
            }
            renderSessionList();
            if (previewedLivre == null && !sessionItems.isEmpty()) {
                showPreview(sessionItems.get(0).livre(), "Dernier livre de la pile");
            }
        }

        private void renderSessionList() {
            sessionListBox.getChildren().clear();
            int totalEx = sessionItems.stream().mapToInt(QueuedBook::quantite).sum();
            lblSessionCount.setText(sessionItems.size() + " titre" + (sessionItems.size() > 1 ? "s" : "")
                    + " • " + totalEx + " ét.");
            btnSendLabels.setText("🏷️ Préparer " + totalEx + " étiquette" + (totalEx > 1 ? "s" : "") + " A4");
            btnSendLabels.setDisable(sessionItems.isEmpty());

            if (sessionItems.isEmpty()) {
                Label emptyLbl = new Label("La pile est vide.\nScannez des livres ou cliquez « 📅 Ajouts du jour » pour récupérer les ajouts d'aujourd'hui.");
                emptyLbl.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53; -fx-font-style: italic;");
                emptyLbl.setWrapText(true);
                sessionListBox.getChildren().add(emptyLbl);
                return;
            }

            String filter = tfSessionFilter.getText() != null ? tfSessionFilter.getText().trim().toLowerCase(Locale.ROOT) : "";
            List<QueuedBook> filtered = new ArrayList<>();
            for (QueuedBook item : sessionItems) {
                if (filter.isEmpty()) {
                    filtered.add(item);
                } else {
                    Livre l = item.livre();
                    String hay = ((l.getTitre() != null ? l.getTitre() : "") + " "
                            + (l.getAuteur() != null ? l.getAuteur() : "") + " "
                            + (l.getEditeur() != null ? l.getEditeur() : "") + " "
                            + (l.getIsbn() != null ? l.getIsbn() : "")).toLowerCase(Locale.ROOT);
                    if (hay.contains(filter)) filtered.add(item);
                }
            }

            if (filtered.isEmpty()) {
                Label none = new Label("Aucun livre dans la pile ne correspond à « " + filter + " ».");
                none.setStyle("-fx-font-size: 11px; -fx-text-fill: #665E53; -fx-font-style: italic;");
                sessionListBox.getChildren().add(none);
                return;
            }

            int maxRender = (showAllSessionItems || !filter.isEmpty())
                    ? filtered.size()
                    : Math.min(filtered.size(), MAX_VISIBLE_ROWS);

            for (int i = 0; i < maxRender; i++) {
                QueuedBook item = filtered.get(i);
                Livre l = item.livre();
                String zoneCode = planBcdService.determineZoneForLivre(l).getDisplayCode();
                boolean hasCover = l.getCouvertureUrl() != null && !l.getCouvertureUrl().isBlank();

                StackPane thumb = createCoverNode(l.getCouvertureUrl(), 46, 64, false);

                Label titleLbl = new Label(l.getTitre() != null && !l.getTitre().isBlank() ? l.getTitre() : "(Sans titre)");
                titleLbl.setStyle("-fx-font-size: 13px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
                titleLbl.setWrapText(true);
                titleLbl.setMaxWidth(Double.MAX_VALUE);

                StringBuilder metaSb = new StringBuilder();
                if (l.getAuteur() != null && !l.getAuteur().isBlank()) metaSb.append(l.getAuteur()).append(" • ");
                if (l.getEditeur() != null && !l.getEditeur().isBlank()) metaSb.append(l.getEditeur()).append(" • ");
                metaSb.append(l.getIsbn());
                if (!zoneCode.isEmpty()) metaSb.append(" • Zone ").append(zoneCode);
                if (item.needsLabel()) metaSb.append("  🏷️ À étiqueter");
                if (!hasCover) metaSb.append("  ⚠️ Sans couv.");

                Label metaLbl = new Label(metaSb.toString());
                metaLbl.setStyle("-fx-font-size: 11px; -fx-text-fill: " + (item.needsLabel() ? "#8C610E;" : "#665E53;"));
                metaLbl.setWrapText(true);
                metaLbl.setMaxWidth(Double.MAX_VALUE);

                Button btnMinus = new Button("−");
                btnMinus.getStyleClass().addAll("btn-outline", "btn-sm");
                btnMinus.setOnAction(e -> {
                    e.consume();
                    updateQueuedQuantity(l.getIsbn(), item.quantite() - 1);
                });

                Label lblQty = new Label("×" + item.quantite());
                lblQty.setStyle("-fx-font-size: 11px; -fx-font-weight: 800; -fx-text-fill: #1E5139; -fx-min-width: 26; -fx-alignment: center;");

                Button btnPlus = new Button("+");
                btnPlus.getStyleClass().addAll("btn-outline", "btn-sm");
                btnPlus.setOnAction(e -> {
                    e.consume();
                    updateQueuedQuantity(l.getIsbn(), item.quantite() + 1);
                });

                Region actionSp = new Region();
                HBox.setHgrow(actionSp, Priority.ALWAYS);

                Button btnInspect = new Button();
                btnInspect.getStyleClass().addAll("btn-outline", "btn-sm");
                IconHelper.applyIcon(btnInspect, Icon.EYE, 13);
                btnInspect.setTooltip(new Tooltip("Voir la couverture et la fiche complète à gauche"));
                btnInspect.setOnAction(e -> {
                    e.consume();
                    showPreview(l, "Dans la pile");
                });

                Button btnEdit = new Button();
                btnEdit.getStyleClass().addAll("btn-outline", "btn-sm");
                IconHelper.applyIcon(btnEdit, Icon.EDIT, 13);
                btnEdit.setTooltip(new Tooltip("Corriger le titre, l'auteur ou la couverture de cette fiche"));
                btnEdit.setOnAction(e -> {
                    e.consume();
                    showPreview(l, "Modification en cours");
                    enterEditMode(l);
                });

                Button btnLoc = new Button();
                btnLoc.getStyleClass().addAll("btn-outline", "btn-sm");
                IconHelper.applyIcon(btnLoc, Icon.MAP, 13);
                btnLoc.setTooltip(new Tooltip("Voir le rayon exact sans quitter l'ajout"));
                btnLoc.setOnAction(e -> {
                    e.consume();
                    showPreview(l, "Dans la pile");
                    showInlineLocation(l);
                });

                Button btnRemove = new Button("✕");
                btnRemove.getStyleClass().addAll("btn-danger-outline", "btn-sm");
                btnRemove.setTooltip(new Tooltip("Retirer de la pile d'étiquettes (le livre reste au catalogue)"));
                btnRemove.setOnAction(e -> {
                    e.consume();
                    updateQueuedQuantity(l.getIsbn(), 0);
                });

                HBox controlsRow = new HBox(5, btnMinus, lblQty, btnPlus, actionSp, btnInspect, btnEdit, btnLoc, btnRemove);
                controlsRow.setAlignment(Pos.CENTER_LEFT);

                VBox col = new VBox(4, titleLbl, metaLbl, controlsRow);
                HBox.setHgrow(col, Priority.ALWAYS);
                col.setMinWidth(0);

                HBox row = new HBox(10, thumb, col);
                row.getStyleClass().add("intake-session-item");
                if (selectedPileIsbn != null && selectedPileIsbn.equals(l.getIsbn())) {
                    row.getStyleClass().add("intake-session-item-selected");
                }
                row.setUserData(l.getIsbn());
                row.setAlignment(Pos.TOP_LEFT);
                row.setOnMouseClicked(e -> showPreview(l, "Dans la pile"));
                sessionListBox.getChildren().add(row);
            }

            if (maxRender < filtered.size()) {
                Button btnShowAll = new Button("Afficher tous les " + filtered.size() + " titres de la pile…");
                btnShowAll.getStyleClass().addAll("btn-outline", "btn-sm");
                btnShowAll.setMaxWidth(Double.MAX_VALUE);
                btnShowAll.setOnAction(e -> {
                    showAllSessionItems = true;
                    renderSessionList();
                });
                sessionListBox.getChildren().add(btnShowAll);
            }
        }

        private void showInlineLocation(Livre l) {
            EmplacementLivre emp = planBcdService.determineEmplacementForLivre(l);
            if (emp == null || emp.zone() == null) return;
            lblInlineLocTitle.setText("📍 " + l.getTitre() + " ➔ Zone " + emp.zone().getDisplayCode()
                    + " (" + emp.zone().getNomCourt() + ")");
            lblInlineLocDetail.setText(emp.faceName() + " • " + emp.tierName() + " • " + emp.slotLabel()
                    + "\n" + emp.deskRelation());
            inlineLocationBanner.setVisible(true);
            inlineLocationBanner.setManaged(true);
            SoundService.playSuccess();
            Platform.runLater(omnibarField::requestFocus);
        }

        private void updateQueuedQuantity(String isbn, int newQty) {
            try {
                intakeQueueDao.updateQuantity(isbn, newQty);
                reloadSessionItems();
            } catch (SQLException ex) {
                setStatus("❌ Erreur mise à jour pile : " + ex.getMessage(), true);
            }
            Platform.runLater(omnibarField::requestFocus);
        }

        private void handleImportAddedToday() {
            try {
                int added = intakeQueueDao.importAddedToday();
                reloadSessionItems();
                SoundService.playSuccess();
                setStatus(added > 0
                        ? ("📅 " + added + " titre(s) ajouté(s) aujourd'hui récupéré(s) dans la pile.")
                        : "📅 Tous les livres ajoutés aujourd'hui sont déjà dans la pile.", false);
            } catch (SQLException ex) {
                SoundService.playError();
                setStatus("❌ Erreur récupération : " + ex.getMessage(), true);
            }
            Platform.runLater(omnibarField::requestFocus);
        }

        private void handleClearPile() {
            if (sessionItems.isEmpty()) return;
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            MainApp.prepareDialog(confirm);
            confirm.setTitle("Vider la pile d'étiquettes");
            confirm.setHeaderText("Vider les " + sessionItems.size() + " titre(s) de la pile d'étiquettes ?");
            confirm.setContentText("Tous les livres restent bien enregistrés dans le catalogue.\nSeule la liste d'attente pour les étiquettes sera vidée.");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
                try {
                    intakeQueueDao.clearAll();
                    showAllSessionItems = false;
                    reloadSessionItems();
                    setStatus("🧹 Pile d'étiquettes vidée (catalogue conservé).", false);
                } catch (SQLException ex) {
                    setStatus("❌ Erreur : " + ex.getMessage(), true);
                }
            }
            Platform.runLater(omnibarField::requestFocus);
        }

        private void sendSessionToEtiquettes() {
            if (sessionItems.isEmpty()) return;
            int totalEx = sessionItems.stream().mapToInt(QueuedBook::quantite).sum();

            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
            MainApp.prepareDialog(confirm);
            confirm.setTitle("Préparer les étiquettes A4");
            confirm.setHeaderText("Ouvrir l'onglet Étiquettes A4 avec " + sessionItems.size()
                    + " titre(s) (" + totalEx + " étiquette(s)) ?");
            confirm.setContentText("Votre pile reste sauvegardée ici tant que vous ne la videz pas :\nvous pourrez revenir ajouter d'autres livres plus tard si besoin.");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
                Platform.runLater(omnibarField::requestFocus);
                return;
            }

            Map<String, Integer> qtyMap = new LinkedHashMap<>();
            for (QueuedBook item : sessionItems) {
                if (item.livre() != null && item.livre().getIsbn() != null) {
                    qtyMap.put(item.livre().getIsbn(), item.quantite());
                }
            }

            allowClose = true;
            dialog.close();
            MainApp.selectTab("Étiquettes");
            Object ctrl = MainApp.getTabController("Étiquettes");
            if (ctrl instanceof EtiquettesController ec) {
                ec.selectLivresWithQuantities(qtyMap);
            }
        }

        private void setLoading(boolean loading, String msg) {
            apiSpinner.setVisible(loading);
            apiSpinner.setManaged(loading);
            if (msg != null) {
                lblOmniStatus.setText(msg);
                lblOmniStatus.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 600; -fx-text-fill: #2A5C8A;");
            }
        }

        private void setStatus(String msg, boolean error) {
            lblOmniStatus.setText(msg);
            lblOmniStatus.setStyle(error
                    ? "-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #C85A32;"
                    : "-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #1E5139;");
        }

        private static void runDaemon(Task<?> task) {
            Thread t = new Thread(task, "BcdIntakeStudio-Worker");
            t.setDaemon(true);
            t.start();
        }
    }
}

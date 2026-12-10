package fr.ecole.bcd.view;

import fr.ecole.bcd.database.EmpruntDao;
import fr.ecole.bcd.database.UtilisateurDao;
import fr.ecole.bcd.model.Utilisateur;
import fr.ecole.bcd.model.Utilisateur.TypeCompte;
import fr.ecole.bcd.service.BadgeEleveService;
import fr.ecole.bcd.service.SessionContext;
import fr.ecole.bcd.service.SoundService;
import fr.ecole.bcd.view.IconHelper.Icon;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Écran d'accueil façon sélecteur de profils (Enseignants par classe ou Admin BCD).
 * <p>
 * Permet à chaque enseignant de choisir sa tuile en un clic (ou via scan du badge)
 * pour n'afficher que ses élèves et ses prêts, tout en réservant la gestion complète
 * (récolement, étiquettes, passage d'année, sauvegardes) à l'Admin / Bénévole BCD.
 * </p>
 */
public class ProfileSplashPane extends StackPane {

    private static final String[] GRADIENTS = {
            "linear-gradient(to bottom right, #1E5139, #388E67)",
            "linear-gradient(to bottom right, #D49B28, #F59E0B)",
            "linear-gradient(to bottom right, #2A5C8A, #3B82F6)",
            "linear-gradient(to bottom right, #C85A32, #EA580C)",
            "linear-gradient(to bottom right, #6B21A8, #9333EA)"
    };

    private static final Icon[] TEACHER_AVATAR_ICONS = {
            Icon.GRADUATION_CAP, Icon.BOOK_OPEN, Icon.SPARKLES, Icon.BOOKS, Icon.COMPASS
    };

    private record ProfileEntry(String displayName, String classe, String numero,
                                String emoji, Icon avatarIcon, String gradient, int nbEleves, int nbPrets) {}

    private final Runnable onProfileSelected;
    private final UtilisateurDao utilisateurDao = new UtilisateurDao();
    private final EmpruntDao empruntDao = new EmpruntDao();

    private final FlowPane tilesFlow = new FlowPane(16, 16);
    private final VBox pinCard = new VBox(10);
    private final PasswordField pinField = new PasswordField();
    private final Label pinErrorLabel = new Label();
    private final TextField badgeField = new TextField();
    private final Label badgeFeedbackLabel = new Label();

    private final List<ProfileEntry> loadedEntries = new ArrayList<>();

    public ProfileSplashPane(Runnable onProfileSelected) {
        this.onProfileSelected = onProfileSelected;
        getStyleClass().add("profile-splash-overlay");
        buildLayout();
        reloadProfiles();
    }

    private void buildLayout() {
        Label brandLbl = new Label("BCD Albert Camus • École Élémentaire Pasteur (Meudon)");
        brandLbl.setGraphic(IconHelper.createBrandLogo(20));
        brandLbl.setGraphicTextGap(8);
        brandLbl.getStyleClass().add("profile-splash-brand");

        Label titleLbl = new Label("Qui ouvre le comptoir BCD aujourd'hui ?");
        titleLbl.getStyleClass().add("profile-splash-title");

        Label subLbl = new Label("Choisissez votre classe pour voir uniquement vos élèves, ou ouvrez la session Admin / Bénévole.");
        subLbl.getStyleClass().add("profile-splash-sub");
        subLbl.setWrapText(true);
        subLbl.setAlignment(Pos.CENTER);

        tilesFlow.setAlignment(Pos.CENTER);
        tilesFlow.prefWrapLengthProperty().bind(
                javafx.beans.binding.Bindings.max(300.0, javafx.beans.binding.Bindings.min(940.0, widthProperty().subtract(80))));
        tilesFlow.setPadding(new Insets(10, 8, 10, 8));

        ScrollPane flowScroll = new ScrollPane(tilesFlow);
        flowScroll.setFitToWidth(true);
        flowScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        flowScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        flowScroll.getStyleClass().add("tab-scroll-pane");
        flowScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        flowScroll.maxHeightProperty().bind(heightProperty().multiply(0.55));

        // Cartouche PIN Admin (affiché sur demande)
        pinCard.getStyleClass().add("profile-pin-card");
        pinCard.setAlignment(Pos.CENTER);
        pinCard.setVisible(false);
        pinCard.setManaged(false);

        Label pinTitle = new Label("Accès Admin / Bénévole BCD");
        IconHelper.applyIcon(pinTitle, Icon.LOCK, 15, "#1F1B16");
        pinTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");
        Label pinHint = new Label("Saisissez le code PIN administrateur (défaut : 1234)");
        pinHint.setStyle("-fx-font-size: 11.5px; -fx-text-fill: #665E53;");

        pinField.setPromptText("Code PIN");
        pinField.setMaxWidth(150);
        pinField.setAlignment(Pos.CENTER);
        pinField.setOnAction(e -> submitAdminPin());

        Button btnUnlock = new Button("Déverrouiller");
        btnUnlock.getStyleClass().add("btn-blue");
        btnUnlock.setOnAction(e -> submitAdminPin());

        Button btnCancelPin = new Button("Annuler");
        btnCancelPin.getStyleClass().add("btn-outline");
        btnCancelPin.setOnAction(e -> hidePinCard());

        HBox pinRow = new HBox(8, pinField, btnUnlock, btnCancelPin);
        pinRow.setAlignment(Pos.CENTER);

        pinErrorLabel.setStyle("-fx-text-fill: #C85A32; -fx-font-size: 11.5px; -fx-font-weight: 700;");
        pinErrorLabel.setVisible(false);
        pinErrorLabel.setManaged(false);

        pinCard.getChildren().addAll(pinTitle, pinHint, pinRow, pinErrorLabel);

        // Barre de scan badge enseignant / saisie rapide classe
        Label scannerPrefix = new Label("Badge enseignant / classe :");
        IconHelper.applyIcon(scannerPrefix, Icon.ID_CARD, 15, "#1E5139");
        scannerPrefix.setStyle("-fx-font-size: 12px; -fx-font-weight: 800; -fx-text-fill: #1E5139;");

        badgeField.setPromptText("Ex : P-01, CM1-A, Roy ou ADMIN…");
        badgeField.setStyle("-fx-background-color: transparent; -fx-border-color: transparent;");
        badgeField.setOnAction(e -> submitBadgeSearch());
        HBox.setHgrow(badgeField, Priority.ALWAYS);

        Button btnBadgeGo = new Button("Accéder");
        btnBadgeGo.getStyleClass().addAll("btn-blue", "btn-sm");
        btnBadgeGo.setOnAction(e -> submitBadgeSearch());

        HBox scannerBar = new HBox(10, scannerPrefix, badgeField, btnBadgeGo);
        scannerBar.getStyleClass().add("profile-badge-scanner");
        scannerBar.setAlignment(Pos.CENTER_LEFT);

        badgeFeedbackLabel.setStyle("-fx-font-size: 11.5px; -fx-font-weight: 700; -fx-text-fill: #C85A32;");
        badgeFeedbackLabel.setVisible(false);
        badgeFeedbackLabel.setManaged(false);

        VBox centerCol = new VBox(14, brandLbl, titleLbl, subLbl, flowScroll, pinCard, scannerBar, badgeFeedbackLabel);
        centerCol.setAlignment(Pos.CENTER);
        centerCol.setMaxWidth(980);

        getChildren().add(centerCol);
        setAlignment(Pos.CENTER);
    }

    /**
     * Recharge dynamiquement les tuiles enseignants / classes et compteurs depuis SQLite.
     */
    public void reloadProfiles() {
        hidePinCard();
        badgeField.clear();
        badgeFeedbackLabel.setVisible(false);
        badgeFeedbackLabel.setManaged(false);

        loadedEntries.clear();
        tilesFlow.getChildren().clear();

        try {
            List<Utilisateur> all = utilisateurDao.findAll();
            Map<String, Integer> studentCountsByClass = new LinkedHashMap<>();
            Map<String, Utilisateur> teacherByClass = new LinkedHashMap<>();

            for (Utilisateur u : all) {
                String cls = u.getClasse() != null ? u.getClasse().trim() : "";
                if (u.getTypeCompte() == TypeCompte.ELEVE && !cls.isBlank()) {
                    studentCountsByClass.merge(cls, 1, Integer::sum);
                } else if (u.getTypeCompte() == TypeCompte.ENSEIGNANT) {
                    if (!cls.isBlank() && !isAdminOnlyClassName(cls)) {
                        teacherByClass.putIfAbsent(cls, u);
                    }
                }
            }

            // Construire la liste ordonnée des classes + enseignants
            Map<String, Utilisateur> mergedClasses = new LinkedHashMap<>();
            for (Map.Entry<String, Utilisateur> entry : teacherByClass.entrySet()) {
                mergedClasses.put(entry.getKey(), entry.getValue());
            }
            for (String cls : studentCountsByClass.keySet()) {
                mergedClasses.putIfAbsent(cls, null);
            }

            int idx = 0;
            for (Map.Entry<String, Utilisateur> entry : mergedClasses.entrySet()) {
                String cls = entry.getKey();
                Utilisateur teacher = entry.getValue();
                int nbEleves = studentCountsByClass.getOrDefault(cls, 0);
                int nbPrets = 0;
                try {
                    nbPrets = empruntDao.countEnCoursByClasse(cls);
                } catch (SQLException ignored) {}

                String emoji = pickEmojiForClass(cls, idx);
                Icon avatarIcon = TEACHER_AVATAR_ICONS[idx % TEACHER_AVATAR_ICONS.length];
                String gradient = GRADIENTS[idx % GRADIENTS.length];
                String display = teacher != null
                        ? formatTeacherName(teacher)
                        : ("Classe " + cls);
                String numero = teacher != null ? teacher.getNumero() : null;

                ProfileEntry pe = new ProfileEntry(display, cls, numero, emoji, avatarIcon, gradient, nbEleves, nbPrets);
                loadedEntries.add(pe);
                tilesFlow.getChildren().add(createTeacherTile(pe));
                idx++;
            }
        } catch (SQLException ignored) {}

        // Tuile Admin / Bénévole toujours disponible en fin de grille
        tilesFlow.getChildren().add(createAdminTile());
    }

    private VBox createTeacherTile(ProfileEntry pe) {
        StackPane avatar = new StackPane(IconHelper.icon(pe.avatarIcon(), 30, "#FFFFFF"));
        avatar.getStyleClass().add("profile-avatar-box");
        avatar.setStyle("-fx-background-color: " + pe.gradient() + ";");

        Label name = new Label(pe.displayName());
        name.getStyleClass().add("profile-name-lbl");
        name.setWrapText(true);
        name.setAlignment(Pos.CENTER);

        String metaText = pe.classe() + " • " + pe.nbEleves() + " élève" + (pe.nbEleves() > 1 ? "s" : "")
                + (pe.nbPrets() > 0 ? " (" + pe.nbPrets() + " prêt" + (pe.nbPrets() > 1 ? "s" : "") + ")" : "");
        Label meta = new Label(metaText);
        meta.getStyleClass().add("profile-meta-lbl");
        meta.setWrapText(true);
        meta.setAlignment(Pos.CENTER);

        VBox tile = new VBox(8, avatar, name, meta);
        tile.getStyleClass().add("profile-tile");
        tile.setAlignment(Pos.CENTER);
        tile.setOnMouseClicked(e -> activateTeacherProfile(pe));
        return tile;
    }

    private VBox createAdminTile() {
        StackPane avatar = new StackPane(IconHelper.icon(Icon.SHIELD, 30, "#FFFFFF"));
        avatar.getStyleClass().add("profile-avatar-box");
        avatar.setStyle("-fx-background-color: linear-gradient(to bottom right, #4A433B, #1F1B16);");

        Label name = new Label("Admin / Bénévole");
        name.getStyleClass().add("profile-name-lbl");
        name.setAlignment(Pos.CENTER);

        Label meta = new Label("Toutes classes • Récolement & A4");
        meta.getStyleClass().add("profile-meta-lbl");
        meta.setWrapText(true);
        meta.setAlignment(Pos.CENTER);

        VBox tile = new VBox(8, avatar, name, meta);
        tile.getStyleClass().add("profile-tile-admin");
        tile.setAlignment(Pos.CENTER);
        tile.setOnMouseClicked(e -> showPinCard());
        return tile;
    }

    private void activateTeacherProfile(ProfileEntry pe) {
        hidePinCard();
        SoundService.playSuccess();
        SessionContext.selectTeacher(pe.displayName(), pe.classe(), pe.numero(), pe.emoji());
        if (onProfileSelected != null) {
            onProfileSelected.run();
        }
    }

    private void showPinCard() {
        pinField.clear();
        pinErrorLabel.setVisible(false);
        pinErrorLabel.setManaged(false);
        pinCard.setVisible(true);
        pinCard.setManaged(true);
        pinField.requestFocus();
    }

    private void hidePinCard() {
        pinCard.setVisible(false);
        pinCard.setManaged(false);
        pinErrorLabel.setVisible(false);
        pinErrorLabel.setManaged(false);
    }

    private void submitAdminPin() {
        String candidate = pinField.getText();
        if (SessionContext.verifyAdminPin(candidate)) {
            SoundService.playSuccess();
            hidePinCard();
            SessionContext.selectAdmin();
            if (onProfileSelected != null) {
                onProfileSelected.run();
            }
        } else {
            SoundService.playError();
            pinErrorLabel.setText("❌ Code PIN incorrect (défaut : 1234).");
            pinErrorLabel.setVisible(true);
            pinErrorLabel.setManaged(true);
            pinField.selectAll();
            pinField.requestFocus();
        }
    }

    /**
     * Reçoit un scan de badge enseignant/classe depuis la Douchette Téléphone Wi-Fi.
     */
    public void handleExternalScan(String code) {
        if (code == null || code.isBlank()) return;
        String clean = code.trim();
        Runnable apply = () -> {
            badgeField.setText(clean);
            badgeField.requestFocus();
            badgeField.positionCaret(clean.length());
            submitBadgeSearch();
        };
        if (javafx.application.Platform.isFxApplicationThread()) apply.run();
        else javafx.application.Platform.runLater(apply);
    }

    private void submitBadgeSearch() {
        String raw = badgeField.getText() != null ? badgeField.getText().trim() : "";
        if (raw.isEmpty()) return;
        String q = raw.toLowerCase(Locale.ROOT);

        if ("admin".equals(q) || "bcd".equals(q) || "benevole".equals(q) || "bénévole".equals(q)) {
            showPinCard();
            badgeFeedbackLabel.setVisible(false);
            badgeFeedbackLabel.setManaged(false);
            return;
        }

        String normRaw = BadgeEleveService.normalizeBadgeCode(raw);
        for (ProfileEntry pe : loadedEntries) {
            boolean matchNum = pe.numero() != null && (pe.numero().equalsIgnoreCase(raw)
                    || (!normRaw.isEmpty() && normRaw.equals(BadgeEleveService.normalizeBadgeCode(pe.numero()))));
            boolean matchCls = pe.classe() != null && pe.classe().toLowerCase(Locale.ROOT).contains(q);
            boolean matchName = pe.displayName() != null && pe.displayName().toLowerCase(Locale.ROOT).contains(q);
            if (matchNum || matchCls || matchName) {
                badgeFeedbackLabel.setVisible(false);
                badgeFeedbackLabel.setManaged(false);
                activateTeacherProfile(pe);
                return;
            }
        }

        SoundService.playWarning();
        badgeFeedbackLabel.setText("Aucun enseignant ou classe trouvé pour « " + raw + " ».");
        badgeFeedbackLabel.setVisible(true);
        badgeFeedbackLabel.setManaged(true);
    }

    private static boolean isAdminOnlyClassName(String cls) {
        String lower = cls.trim().toLowerCase(Locale.ROOT);
        return lower.equals("direction") || lower.equals("bcd") || lower.equals("admin");
    }

    private static String formatTeacherName(Utilisateur u) {
        String prenom = u.getPrenom() != null ? u.getPrenom().trim() : "";
        String nom = u.getNom() != null ? u.getNom().trim() : "";
        if (prenom.isEmpty()) return nom;
        if (nom.isEmpty()) return prenom;
        return prenom + " " + nom;
    }

    private static String pickEmojiForClass(String cls, int index) {
        String upper = cls.toUpperCase(Locale.ROOT);
        if (upper.startsWith("CP")) return "🌱";
        if (upper.startsWith("CE1")) return "🦊";
        if (upper.startsWith("CE2")) return "🦉";
        if (upper.startsWith("CM1")) return "📚";
        if (upper.startsWith("CM2")) return "🚀";
        if (upper.contains("MAT") || upper.contains("PS") || upper.contains("MS") || upper.contains("GS")) return "🧸";
        String[] fallback = {"📖", "✏️", "🎨", "🌟", "🧩"};
        return fallback[index % fallback.length];
    }
}

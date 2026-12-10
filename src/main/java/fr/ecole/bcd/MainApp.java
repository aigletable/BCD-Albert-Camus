package fr.ecole.bcd;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import fr.ecole.bcd.database.DatabaseManager;
import fr.ecole.bcd.database.EmpruntDao;
import fr.ecole.bcd.database.LivreDao;
import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.model.Utilisateur;
import fr.ecole.bcd.service.SessionContext;
import fr.ecole.bcd.service.ThemeService;
import fr.ecole.bcd.view.BackupDialogHelper;
import fr.ecole.bcd.view.ComptoirPane;
import fr.ecole.bcd.view.IconHelper;
import fr.ecole.bcd.view.IconHelper.Icon;
import fr.ecole.bcd.view.ProfileSplashPane;
import fr.ecole.bcd.view.UiPolishHelper;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Application principale JavaFX et gestionnaire de scène pour BCD Albert Camus (École Albert Camus Pasteur - Meudon).
 * <p>
 * Architecture de navigation « Le Comptoir » en 4 espaces :
 * {@code 🖥️ Le Comptoir}, {@code 📚 Les Livres}, {@code 🎒 Mallettes} et {@code ⚙️ Gestion}
 * (transformé en {@code 👧 Ma Classe} lorsqu'un profil enseignant est actif via {@link SessionContext}),
 * avec écran d'accueil façon sélecteur de profils ({@link ProfileSplashPane}).
 * </p>
 */
public class MainApp extends Application {

    private static MainApp instance;
    private static Stage primaryStage;

    private static final Map<String, Node> VIEWS = new LinkedHashMap<>();
    private static final Map<String, Object> CONTROLLERS = new LinkedHashMap<>();
    private static final java.util.List<ScrollPane> RESPONSIVE_SCROLL_PANES = new java.util.ArrayList<>();

    private static StackPane rootStack;
    private static StackPane contentHost;
    private static StackPane gestionBodyHost;
    private static VBox gestionContainer;
    private static HBox gestionSubnavBar;
    private static VBox fullPlan3DWrapper;
    private static Label headerSchoolSub;
    private static HBox headerKpiBox;

    private static Button btnNavComptoir;
    private static Button btnNavLivres;
    private static Button btnNavMallettes;
    private static Button btnNavGestion;

    private static Button btnSubUtilisateurs;
    private static Button btnSubEtiquettes;
    private static Button btnSubRecolement;

    private static Button btnProfileHeader;
    private static Button btnPhoneScannerHeader;
    private static Label headerKpiLivres;
    private static Label headerKpiPrets;
    private static ProfileSplashPane profileSplash;

    private static String currentMainSection = "comptoir";
    private static String currentGestionSub = "utilisateurs";

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void init() {
        DatabaseManager.initializeDatabase();
    }

    @Override
    public void stop() {
        try {
            new fr.ecole.bcd.service.BackupService().creerSauvegardeAutomatique();
        } catch (Exception ex) {
            System.err.println("⚠️ Sauvegarde automatique à la fermeture : " + ex.getMessage());
        }
        try {
            fr.ecole.bcd.service.PhoneScannerServerService.getInstance().stop();
        } catch (Exception ignored) {}
        fr.ecole.bcd.service.SoundService.shutdown();
        DatabaseManager.closeConnection();
        System.out.println("👋 BCD Albert Camus fermé.");
    }

    public static MainApp getInstance() {
        return instance;
    }

    public static Stage getPrimaryStage() {
        return primaryStage;
    }

    /**
     * Bascule vers l'espace correspondant au mot-clé (compatibilité avec les contrôleurs existants).
     */
    public static void selectTab(String titleContains) {
        if (titleContains == null || contentHost == null) return;
        String lower = titleContains.toLowerCase();

        if (lower.contains("inventaire") || lower.contains("livres")) {
            switchMainSection("livres");
        } else if (lower.contains("mallettes")) {
            switchMainSection("mallettes");
        } else if (lower.contains("étiquettes") || lower.contains("etiquettes")) {
            switchGestionSub("etiquettes");
            switchMainSection("gestion");
        } else if (lower.contains("récolement") || lower.contains("recolement")) {
            switchGestionSub("recolement");
            switchMainSection("gestion");
        } else if (lower.contains("utilisateurs") || lower.contains("élèves") || lower.contains("classe")) {
            switchGestionSub("utilisateurs");
            switchMainSection("gestion");
        } else if (lower.contains("plan")) {
            openFullPlan3D();
        } else {
            switchMainSection("comptoir");
        }
    }

    /**
     * Ouvre le Grand Plan 3D interactif plein écran directement depuis la miniature du Comptoir.
     */
    public static void openFullPlan3D() {
        if (contentHost == null || fullPlan3DWrapper == null) return;
        currentMainSection = "plan3d_full";
        if (btnNavComptoir != null) setActiveClass(btnNavComptoir, true);
        if (btnNavLivres != null) setActiveClass(btnNavLivres, false);
        if (btnNavMallettes != null) setActiveClass(btnNavMallettes, false);
        if (btnNavGestion != null) setActiveClass(btnNavGestion, false);
        invokeLoadData("plan3d");
        contentHost.getChildren().setAll(fullPlan3DWrapper);
    }

    /**
     * Bascule sur « Le Comptoir » et lance le guidage 3 étapes vers ce livre.
     */
    public static void locateBookInComptoir(Livre livre) {
        if (livre == null) return;
        switchMainSection("comptoir");
        Object ctrl = CONTROLLERS.get("comptoir_main");
        if (ctrl instanceof ComptoirPane cp) {
            cp.locateBook(livre);
        }
    }

    /**
     * Bascule sur « Le Comptoir » et ouvre directement le sac de l'élève choisi.
     */
    public static void openStudentInComptoir(Utilisateur user) {
        if (user == null) return;
        switchMainSection("comptoir");
        Object ctrl = CONTROLLERS.get("comptoir_main");
        if (ctrl instanceof ComptoirPane cp) {
            cp.selectStudentByNumero(user.getNumero());
        }
    }

    /**
     * Force le rafraîchissement des compteurs du bandeau supérieur.
     */
    public static void refreshHeaderKpisGlobal() {
        refreshHeaderKpis(headerKpiLivres, headerKpiPrets);
    }

    /**
     * Route un code-barres reçu depuis la Douchette Téléphone Wi-Fi vers le champ texte
     * actuellement cliqué/actif (comme une douchette clavier), ou à défaut vers l'écran
     * visible sans jamais changer d'onglet contre la volonté de l'utilisateur.
     */
    public static String dispatchPhoneScan(String code) {
        if (code == null || code.isBlank()) return "BCD Albert Camus";
        final String cleanCode = code.trim();
        try {
            if (javafx.application.Platform.isFxApplicationThread()) {
                return dispatchPhoneScanOnFx(cleanCode);
            }
            java.util.concurrent.CompletableFuture<String> future = new java.util.concurrent.CompletableFuture<>();
            javafx.application.Platform.runLater(() -> {
                try {
                    future.complete(dispatchPhoneScanOnFx(cleanCode));
                } catch (Throwable t) {
                    future.complete("BCD Albert Camus");
                }
            });
            return future.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (IllegalStateException ignored) {
            // Toolkit JavaFX non démarré (ex. tests headless)
        } catch (Exception ignored) {
            // Délai dépassé ou interruption
        }
        return "BCD Albert Camus";
    }

    private static String dispatchPhoneScanOnFx(String cleanCode) {
        // Priorité 1 : Injecter directement dans le champ éditable cliqué (focus actif)
        java.util.List<javafx.stage.Window> candidates = new java.util.ArrayList<>();
        java.util.List<javafx.stage.Window> allWindows = new java.util.ArrayList<>(javafx.stage.Window.getWindows());
        for (int i = allWindows.size() - 1; i >= 0; i--) {
            javafx.stage.Window w = allWindows.get(i);
            if (!w.isShowing() || w.getScene() == null) continue;
            if (Boolean.TRUE.equals(w.getProperties().get("bcd.phoneScannerWindow"))) continue;
            if (w != primaryStage && w.isFocused()) candidates.add(w);
        }
        for (int i = allWindows.size() - 1; i >= 0; i--) {
            javafx.stage.Window w = allWindows.get(i);
            if (!w.isShowing() || w.getScene() == null) continue;
            if (Boolean.TRUE.equals(w.getProperties().get("bcd.phoneScannerWindow"))) continue;
            if (w != primaryStage && !candidates.contains(w)) candidates.add(w);
        }
        if (primaryStage != null && primaryStage.isShowing() && primaryStage.getScene() != null
                && !candidates.contains(primaryStage)) {
            candidates.add(primaryStage);
        }

        for (javafx.stage.Window win : candidates) {
            Node focusOwner = win.getScene().getFocusOwner();
            javafx.scene.control.TextInputControl target = resolveEditableTarget(focusOwner);
            if (target != null) {
                target.setText(cleanCode);
                target.positionCaret(cleanCode.length());
                if (target instanceof javafx.scene.control.TextField tf && tf.getOnAction() != null) {
                    tf.fireEvent(new javafx.event.ActionEvent());
                }
                return "Champ actif (" + describeScanWindow(win) + ")";
            }
        }

        // Priorité 2 : Aucun champ sélectionné -> rester sur l'écran actuellement affiché
        if (fr.ecole.bcd.view.BookIntakeStudioDialog.handleExternalScan(cleanCode)) {
            return "Studio d'ajout";
        }
        if (profileSplash != null && profileSplash.isVisible()) {
            profileSplash.handleExternalScan(cleanCode);
            return "Accueil Profils";
        }

        switch (currentMainSection) {
            case "livres" -> {
                Object ctrl = CONTROLLERS.get("inventaire");
                if (ctrl instanceof fr.ecole.bcd.controller.InventaireController ic) {
                    ic.handleExternalScan(cleanCode);
                }
                return "Les Livres";
            }
            case "mallettes" -> {
                Object ctrl = CONTROLLERS.get("mallettes");
                if (ctrl instanceof fr.ecole.bcd.controller.MallettesController mc) {
                    mc.handleExternalScan(cleanCode);
                }
                return "Mallettes";
            }
            case "gestion" -> {
                if ("etiquettes".equals(currentGestionSub)) {
                    Object ctrl = CONTROLLERS.get("etiquettes");
                    if (ctrl instanceof fr.ecole.bcd.controller.EtiquettesController ec) {
                        ec.handleExternalScan(cleanCode);
                    }
                    return "Étiquettes A4";
                } else if ("recolement".equals(currentGestionSub)) {
                    Object ctrl = CONTROLLERS.get("recolement");
                    if (ctrl instanceof fr.ecole.bcd.controller.RecolementController rc) {
                        rc.handleExternalScan(cleanCode);
                    }
                    return "Récolement";
                } else {
                    Object ctrl = CONTROLLERS.get("utilisateurs");
                    if (ctrl instanceof fr.ecole.bcd.controller.UtilisateursController uc) {
                        uc.handleExternalScan(cleanCode);
                    }
                    return "Élèves & Classes";
                }
            }
            case "plan3d_full" -> {
                return "Plan 3D";
            }
            default -> {
                Object cCtrl = CONTROLLERS.get("comptoir_main");
                if (cCtrl instanceof ComptoirPane cp) {
                    cp.handleExternalScan(cleanCode);
                }
                return "Le Comptoir";
            }
        }
    }

    private static javafx.scene.control.TextInputControl resolveEditableTarget(Node focusOwner) {
        if (focusOwner instanceof javafx.scene.control.TextInputControl tic) {
            if (tic.isEditable() && !tic.isDisabled() && isEffectivelyVisible(tic)) {
                return tic;
            }
        } else if (focusOwner instanceof javafx.scene.control.ComboBox<?> cb) {
            if (cb.isEditable() && !cb.isDisabled() && isEffectivelyVisible(cb) && cb.getEditor() != null) {
                return cb.getEditor();
            }
        }
        return null;
    }

    private static boolean isEffectivelyVisible(Node node) {
        Node cur = node;
        while (cur != null) {
            if (!cur.isVisible()) return false;
            cur = cur.getParent();
        }
        return true;
    }

    private static String describeScanWindow(javafx.stage.Window win) {
        if (win != primaryStage && win instanceof Stage st && st.getTitle() != null && !st.getTitle().isBlank()) {
            return st.getTitle();
        }
        if (profileSplash != null && profileSplash.isVisible()) {
            return "Accueil Profils";
        }
        return switch (currentMainSection) {
            case "livres" -> "Les Livres";
            case "mallettes" -> "Mallettes";
            case "gestion" -> switch (currentGestionSub) {
                case "etiquettes" -> "Étiquettes A4";
                case "recolement" -> "Récolement";
                default -> "Élèves & Classes";
            };
            case "plan3d_full" -> "Plan 3D";
            default -> "Le Comptoir";
        };
    }

    /**
     * Récupère le contrôleur d'une vue enregistrée à partir du nom d'onglet historique.
     */
    public static Object getTabController(String titleContains) {
        if (titleContains == null) return null;
        String lower = titleContains.toLowerCase();
        if (lower.contains("inventaire") || lower.contains("livres")) return CONTROLLERS.get("inventaire");
        if (lower.contains("mallettes")) return CONTROLLERS.get("mallettes");
        if (lower.contains("étiquettes") || lower.contains("etiquettes")) return CONTROLLERS.get("etiquettes");
        if (lower.contains("récolement") || lower.contains("recolement")) return CONTROLLERS.get("recolement");
        if (lower.contains("utilisateurs") || lower.contains("élèves") || lower.contains("classe")) return CONTROLLERS.get("utilisateurs");
        if (lower.contains("plan")) return CONTROLLERS.get("plan3d");
        if (lower.contains("prêt") || lower.contains("pret") || lower.contains("comptoir")) return CONTROLLERS.get("prets");
        return null;
    }

    public static void prepareDialog(javafx.scene.control.Dialog<?> dialog) {
        if (dialog == null) return;
        if (primaryStage != null) {
            try {
                dialog.initOwner(primaryStage);
            } catch (Exception ignored) {}
        }
        try {
            String activeCssPath = ThemeService.isDarkMode()
                    ? ThemeService.getThemePreset().getDarkCss()
                    : ThemeService.getThemePreset().getLightCss();
            String css = MainApp.class.getResource(activeCssPath) != null
                    ? MainApp.class.getResource(activeCssPath).toExternalForm() : null;
            if (css == null) {
                css = MainApp.class.getResource(ThemeService.isDarkMode() ? "/css/dark.css" : "/css/comptoir.css") != null
                        ? MainApp.class.getResource(ThemeService.isDarkMode() ? "/css/dark.css" : "/css/comptoir.css").toExternalForm() : null;
            }
            if (css != null) {
                dialog.getDialogPane().getStylesheets().setAll(css);
            }
        } catch (Exception ignored) {}
        UiPolishHelper.polishDialog(dialog);
    }

    public static void openDocument(File file) {
        if (file == null || !file.exists()) return;
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("mac")) {
                boolean opened = false;
                if (new File("/Applications/Google Chrome.app").exists()) {
                    try {
                        new ProcessBuilder("open", "-a", "Google Chrome", file.getAbsolutePath()).start();
                        opened = true;
                    } catch (Exception ignored) {}
                }
                if (!opened && new File("/Applications/Safari.app").exists()) {
                    try {
                        new ProcessBuilder("open", "-a", "Safari", file.getAbsolutePath()).start();
                        opened = true;
                    } catch (Exception ignored) {}
                }
                if (!opened) {
                    new ProcessBuilder("open", file.getAbsolutePath()).start();
                }
                return;
            } else if (os.contains("win")) {
                new ProcessBuilder("cmd.exe", "/c", "start", "\"\"", file.getAbsolutePath()).start();
                return;
            } else if (os.contains("nix") || os.contains("nux")) {
                new ProcessBuilder("xdg-open", file.getAbsolutePath()).start();
                return;
            }

            if (instance != null) {
                instance.getHostServices().showDocument(file.toURI().toString());
                return;
            }

            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(file.toURI());
            }
        } catch (Exception e) {
            System.err.println("Erreur ouverture document : " + e.getMessage());
            e.printStackTrace();
        }
    }

    @Override
    public void start(Stage stage) {
        instance = this;
        primaryStage = stage;

        if (ThemeService.isDarkMode()) {
            Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());
        } else {
            Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
        }

        // 1. Chargement des vues FXML existantes & Comptoir côte à côte (enveloppés en ScrollPane adaptatif)
        ComptoirPane comptoirMain = new ComptoirPane();
        VIEWS.put("comptoir_main", wrapResponsiveScroll(comptoirMain));
        CONTROLLERS.put("comptoir_main", comptoirMain);

        loadFxmlView("prets", "/fxml/prets.fxml", true);
        loadFxmlView("inventaire", "/fxml/inventaire.fxml", true);
        loadFxmlView("etiquettes", "/fxml/etiquettes.fxml", true);
        loadFxmlView("recolement", "/fxml/recolement.fxml", true);
        loadFxmlView("utilisateurs", "/fxml/utilisateurs.fxml", true);
        loadFxmlView("mallettes", "/fxml/mallettes.fxml", true);
        loadFxmlView("plan3d", "/fxml/plan3d.fxml", false);

        // 2. Enveloppe Grand Plan 3D (accessible au clic depuis le plan du Comptoir)
        fullPlan3DWrapper = buildFullPlan3DWrapper();

        // 3. Conteneur Gestion / Ma Classe (sans sous-dossier redondant)
        gestionContainer = buildGestionWorkspace();

        // 4. Zone centrale dynamique
        contentHost = new StackPane();
        VBox.setVgrow(contentHost, Priority.ALWAYS);

        // 5. Barre d'en-tête principale "Le Comptoir"
        HBox topBar = buildTopHeaderBar();

        VBox appShell = new VBox(topBar, contentHost);
        VBox.setVgrow(contentHost, Priority.ALWAYS);

        // 6. Écran d'accueil façon Netflix (par-dessus l'app au démarrage)
        profileSplash = new ProfileSplashPane(() -> {
            hideProfileSplash();
            switchMainSection("comptoir");
            applySessionToShell();
        });

        rootStack = new StackPane(appShell, profileSplash);

        // Écouter les changements de session (prof <-> admin)
        SessionContext.addListener(this::applySessionToShell);

        // Afficher Le Comptoir derrière le splash
        switchMainSection("comptoir");
        applySessionToShell();

        double initW = 1240;
        double initH = 800;
        try {
            Screen primary = Screen.getPrimary();
            if (primary != null) {
                Rectangle2D vb = primary.getVisualBounds();
                initW = Math.min(1240, vb.getWidth() * 0.96);
                initH = Math.min(800, vb.getHeight() * 0.94);
            }
        } catch (Exception ignored) {}

        Scene scene = new Scene(rootStack, initW, initH);
        UiPolishHelper.installOnScene(scene);
        scene.widthProperty().addListener((o, ov, nv) -> updateResponsiveLayout(nv.doubleValue(), scene.getHeight()));
        scene.heightProperty().addListener((o, ov, nv) -> updateResponsiveLayout(scene.getWidth(), nv.doubleValue()));
        updateResponsiveLayout(initW, initH);

        Button themeBtn = (Button) topBar.lookup("#btnThemeHeader");
        if (themeBtn != null) {
            themeBtn.setOnAction(e -> ThemeService.toggleTheme(scene, themeBtn));
            ThemeService.initTheme(scene, themeBtn);
        }

        stage.setTitle("BCD Albert Camus – École Albert Camus Pasteur (Meudon)");
        try {
            javafx.scene.image.Image appIcon = IconHelper.createAppWindowIcon();
            if (appIcon != null) {
                stage.getIcons().setAll(appIcon);
            }
        } catch (Exception ignored) {}
        stage.setMinWidth(700);
        stage.setMinHeight(460);
        stage.setScene(scene);

        try {
            Screen screen = Screen.getPrimary();
            if (screen != null) {
                Rectangle2D vb = screen.getVisualBounds();
                stage.setX(vb.getMinX());
                stage.setY(vb.getMinY());
                stage.setWidth(vb.getWidth());
                stage.setHeight(vb.getHeight());
            }
        } catch (Exception ignored) {}
        try {
            stage.setMaximized(true);
        } catch (Exception ignored) {}

        stage.show();
        System.out.println("✅ BCD Albert Camus démarré avec le shell Le Comptoir & sélecteur de profils.");
    }

    private HBox buildTopHeaderBar() {
        HBox topBar = new HBox(12);
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.getStyleClass().add("comptoir-header");

        StackPane logoIcon = IconHelper.createBrandLogo(34);

        Label appName = new Label("BCD Albert Camus");
        appName.getStyleClass().add("comptoir-brand-title");
        Label schoolSub = new Label("École élémentaire Pasteur • Meudon");
        schoolSub.getStyleClass().add("comptoir-brand-sub");
        headerSchoolSub = schoolSub;
        VBox brandText = new VBox(1, appName, schoolSub);

        HBox brandBox = new HBox(9, logoIcon, brandText);
        brandBox.setAlignment(Pos.CENTER_LEFT);

        // Navigation centrale 4 sections (icônes vectorielles identiques Mac/Windows)
        btnNavComptoir = new Button("Le Comptoir");
        btnNavLivres = new Button("Les Livres");
        btnNavMallettes = new Button("Mallettes");
        btnNavGestion = new Button("Gestion");

        btnNavComptoir.getStyleClass().add("comptoir-nav-btn");
        btnNavLivres.getStyleClass().add("comptoir-nav-btn");
        btnNavMallettes.getStyleClass().add("comptoir-nav-btn");
        btnNavGestion.getStyleClass().add("comptoir-nav-btn");

        IconHelper.applyIcon(btnNavComptoir, Icon.MONITOR, 15);
        IconHelper.applyIcon(btnNavLivres, Icon.BOOKS, 15);
        IconHelper.applyIcon(btnNavMallettes, Icon.BACKPACK, 15);
        IconHelper.applyIcon(btnNavGestion, Icon.SETTINGS, 15);

        btnNavComptoir.setOnAction(e -> switchMainSection("comptoir"));
        btnNavLivres.setOnAction(e -> switchMainSection("livres"));
        btnNavMallettes.setOnAction(e -> switchMainSection("mallettes"));
        btnNavGestion.setOnAction(e -> switchMainSection("gestion"));

        HBox navBar = new HBox(4, btnNavComptoir, btnNavLivres, btnNavMallettes, btnNavGestion);
        navBar.getStyleClass().add("comptoir-nav-bar");
        navBar.setAlignment(Pos.CENTER);

        headerKpiLivres = new Label("… livres");
        headerKpiLivres.getStyleClass().add("header-kpi-pill");
        IconHelper.applyIcon(headerKpiLivres, Icon.BOOKS, 13, "#1E5139");
        headerKpiPrets = new Label("… prêts");
        headerKpiPrets.getStyleClass().add("header-kpi-pill-forest");
        IconHelper.applyIcon(headerKpiPrets, Icon.BACKPACK, 13, "#1E5139");
        HBox kpiBox = new HBox(6, headerKpiLivres, headerKpiPrets);
        kpiBox.setAlignment(Pos.CENTER_LEFT);
        headerKpiBox = kpiBox;

        btnProfileHeader = new Button(SessionContext.getHeaderBadgeLabel() + " ▾");
        btnProfileHeader.getStyleClass().add("header-profile-btn");
        IconHelper.applyIcon(btnProfileHeader, SessionContext.isTeacherMode() ? Icon.GRADUATION_CAP : Icon.SHIELD, 14);
        btnProfileHeader.setOnAction(e -> showProfileSplash());

        btnPhoneScannerHeader = new Button("Douchette");
        btnPhoneScannerHeader.getStyleClass().addAll("btn-outline", "btn-sm");
        IconHelper.applyIcon(btnPhoneScannerHeader, Icon.SMARTPHONE, 14);
        btnPhoneScannerHeader.setOnAction(e -> fr.ecole.bcd.view.PhoneScannerDialog.show());
        Runnable syncPhoneBtn = () -> {
            if (btnPhoneScannerHeader == null) return;
            boolean active = fr.ecole.bcd.service.PhoneScannerServerService.getInstance().isRunning();
            btnPhoneScannerHeader.setText(active ? "Douchette ●" : "Douchette");
            btnPhoneScannerHeader.setStyle(active
                    ? "-fx-background-color: #E7F0EC; -fx-text-fill: #1E5139; -fx-border-color: #1E5139; -fx-font-weight: 800;"
                    : "");
        };
        fr.ecole.bcd.service.PhoneScannerServerService.getInstance().addStatusListener(syncPhoneBtn);
        syncPhoneBtn.run();

        Button btnTheme = new Button();
        btnTheme.setId("btnThemeHeader");
        btnTheme.getStyleClass().add("theme-toggle-btn");

        Region leftSpacer = new Region();
        HBox.setHgrow(leftSpacer, Priority.ALWAYS);
        Region rightSpacer = new Region();
        HBox.setHgrow(rightSpacer, Priority.ALWAYS);

        topBar.getChildren().addAll(brandBox, leftSpacer, navBar, rightSpacer, kpiBox, btnPhoneScannerHeader, btnProfileHeader, btnTheme);
        return topBar;
    }

    private VBox buildFullPlan3DWrapper() {
        Button btnBack = new Button("Retour au Comptoir");
        btnBack.getStyleClass().addAll("btn-outline", "btn-sm");
        IconHelper.applyIcon(btnBack, Icon.ARROW_LEFT, 14);
        btnBack.setOnAction(e -> switchMainSection("comptoir"));

        Label title = new Label("Grand Plan 3D — BCD Albert Camus Pasteur");
        IconHelper.applyIcon(title, Icon.MAP, 15, "#1E5139");
        title.setStyle("-fx-font-size: 13.5px; -fx-font-weight: 800; -fx-text-fill: #1F1B16;");

        HBox bar = new HBox(12, btnBack, title);
        bar.getStyleClass().add("comptoir-subbar");
        bar.setAlignment(Pos.CENTER_LEFT);

        Node planNode = VIEWS.get("plan3d");
        VBox box = new VBox(bar);
        if (planNode != null) {
            VBox.setVgrow(planNode, Priority.ALWAYS);
            box.getChildren().add(planNode);
        }
        return box;
    }

    private VBox buildGestionWorkspace() {
        btnSubUtilisateurs = new Button("Élèves & Classes");
        btnSubEtiquettes = new Button("Étiquettes A4");
        btnSubRecolement = new Button("Récolement");

        btnSubUtilisateurs.getStyleClass().add("gestion-subnav-btn");
        btnSubEtiquettes.getStyleClass().add("gestion-subnav-btn");
        btnSubRecolement.getStyleClass().add("gestion-subnav-btn");

        IconHelper.applyIcon(btnSubUtilisateurs, Icon.USERS, 14);
        IconHelper.applyIcon(btnSubEtiquettes, Icon.TAG, 14);
        IconHelper.applyIcon(btnSubRecolement, Icon.CLIPBOARD_CHECK, 14);

        btnSubUtilisateurs.setOnAction(e -> switchGestionSub("utilisateurs"));
        btnSubEtiquettes.setOnAction(e -> switchGestionSub("etiquettes"));
        btnSubRecolement.setOnAction(e -> switchGestionSub("recolement"));

        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);

        Button btnBackup = new Button("Sauvegardes");
        btnBackup.getStyleClass().addAll("btn-outline", "btn-sm");
        IconHelper.applyIcon(btnBackup, Icon.SAVE, 14);
        btnBackup.setOnAction(e -> BackupDialogHelper.openSauvegardeDialog(() -> {
            reloadActiveController();
            refreshHeaderKpis(headerKpiLivres, headerKpiPrets);
        }));

        gestionSubnavBar = new HBox(8, btnSubUtilisateurs, btnSubEtiquettes, btnSubRecolement, sp, btnBackup);
        gestionSubnavBar.getStyleClass().add("gestion-subnav-bar");
        gestionSubnavBar.setAlignment(Pos.CENTER_LEFT);

        gestionBodyHost = new StackPane();
        VBox.setVgrow(gestionBodyHost, Priority.ALWAYS);

        VBox box = new VBox(gestionSubnavBar, gestionBodyHost);
        VBox.setVgrow(gestionBodyHost, Priority.ALWAYS);
        VIEWS.put("gestion", box);
        return box;
    }

    private static void switchMainSection(String section) {
        currentMainSection = section;
        if (btnNavComptoir != null) setActiveClass(btnNavComptoir, "comptoir".equals(section));
        if (btnNavLivres != null) setActiveClass(btnNavLivres, "livres".equals(section));
        if (btnNavMallettes != null) setActiveClass(btnNavMallettes, "mallettes".equals(section));
        if (btnNavGestion != null) setActiveClass(btnNavGestion, "gestion".equals(section));

        if (contentHost == null) return;

        switch (section) {
            case "livres" -> {
                Node v = VIEWS.get("inventaire");
                if (v != null) contentHost.getChildren().setAll(v);
                invokeLoadData("inventaire");
            }
            case "mallettes" -> {
                Node v = VIEWS.get("mallettes");
                if (v != null) contentHost.getChildren().setAll(v);
                invokeLoadData("mallettes");
            }
            case "gestion" -> {
                if (SessionContext.isTeacherMode()) {
                    switchGestionSub("utilisateurs");
                } else {
                    switchGestionSub(currentGestionSub);
                }
                contentHost.getChildren().setAll(gestionContainer);
            }
            default -> {
                Node v = VIEWS.get("comptoir_main");
                if (v != null) contentHost.getChildren().setAll(v);
                invokeLoadData("comptoir_main");
            }
        }
        refreshHeaderKpis(headerKpiLivres, headerKpiPrets);
    }

    private static void switchGestionSub(String key) {
        currentGestionSub = SessionContext.isTeacherMode() ? "utilisateurs" : key;
        if (btnSubUtilisateurs != null) setActiveClass(btnSubUtilisateurs, "utilisateurs".equals(currentGestionSub));
        if (btnSubEtiquettes != null) setActiveClass(btnSubEtiquettes, "etiquettes".equals(currentGestionSub));
        if (btnSubRecolement != null) setActiveClass(btnSubRecolement, "recolement".equals(currentGestionSub));

        if (gestionBodyHost != null) {
            Node v = VIEWS.get(currentGestionSub);
            if (v != null) gestionBodyHost.getChildren().setAll(v);
        }
        invokeLoadData(currentGestionSub);
    }

    private static void setActiveClass(Button btn, boolean active) {
        if (btn == null) return;
        btn.getStyleClass().remove("active");
        if (active) btn.getStyleClass().add("active");
    }

    private static void invokeLoadData(String key) {
        Object ctrl = CONTROLLERS.get(key);
        if (ctrl instanceof ComptoirPane cp) cp.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.PretsController pc) pc.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.InventaireController ic) ic.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.EtiquettesController ec) ec.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.RecolementController rc) rc.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.UtilisateursController uc) uc.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.MallettesController mc) mc.loadData();
        else if (ctrl instanceof fr.ecole.bcd.controller.Plan3DController p3c) p3c.loadData();
    }

    private static void reloadActiveController() {
        switch (currentMainSection) {
            case "livres" -> invokeLoadData("inventaire");
            case "mallettes" -> invokeLoadData("mallettes");
            case "gestion" -> invokeLoadData(currentGestionSub);
            case "plan3d_full" -> invokeLoadData("plan3d");
            default -> invokeLoadData("comptoir_main");
        }
    }

    private void applySessionToShell() {
        boolean teacher = SessionContext.isTeacherMode();
        if (btnProfileHeader != null) {
            btnProfileHeader.setText(SessionContext.getHeaderBadgeLabel() + " ▾");
            IconHelper.applyIcon(btnProfileHeader, teacher ? Icon.GRADUATION_CAP : Icon.SHIELD, 14);
        }
        if (btnNavGestion != null) {
            btnNavGestion.setText(teacher ? "Ma Classe (" + SessionContext.getActiveClass() + ")" : "Gestion");
            IconHelper.applyIcon(btnNavGestion, teacher ? Icon.USERS : Icon.SETTINGS, 15);
        }
        if (gestionSubnavBar != null) {
            gestionSubnavBar.setVisible(!teacher);
            gestionSubnavBar.setManaged(!teacher);
        }
        if (teacher && "gestion".equals(currentMainSection)) {
            switchGestionSub("utilisateurs");
        }
        reloadActiveController();
        refreshHeaderKpis(headerKpiLivres, headerKpiPrets);
    }

    private void showProfileSplash() {
        if (profileSplash != null) {
            profileSplash.reloadProfiles();
            profileSplash.setVisible(true);
            profileSplash.setManaged(true);
        }
    }

    private void hideProfileSplash() {
        if (profileSplash != null) {
            profileSplash.setVisible(false);
            profileSplash.setManaged(false);
        }
    }

    private ScrollPane wrapResponsiveScroll(Node content) {
        if (content instanceof Region region) {
            region.setMinWidth(0);
            region.setMinHeight(0);
        }
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setFitToHeight(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        sp.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        sp.getStyleClass().add("tab-scroll-pane");
        sp.setStyle("-fx-background-color: transparent; -fx-background: transparent; -fx-padding: 0; -fx-border-width: 0;");
        RESPONSIVE_SCROLL_PANES.add(sp);
        return sp;
    }

    private static void updateResponsiveLayout(double width, double height) {
        if (width <= 0 || height <= 0) return;
        boolean compact = width < 1260 || height < 740;
        if (rootStack != null) {
            var classes = rootStack.getStyleClass();
            if (compact && !classes.contains("compact-ui")) {
                classes.add("compact-ui");
            } else if (!compact) {
                classes.remove("compact-ui");
            }
        }
        if (headerSchoolSub != null) {
            boolean showSub = width >= 1180;
            headerSchoolSub.setVisible(showSub);
            headerSchoolSub.setManaged(showSub);
        }
        if (headerKpiBox != null) {
            boolean showKpi = width >= 1100;
            headerKpiBox.setVisible(showKpi);
            headerKpiBox.setManaged(showKpi);
        }
        boolean fitHeight = height >= 620;
        for (ScrollPane sp : RESPONSIVE_SCROLL_PANES) {
            sp.setFitToHeight(fitHeight);
        }
    }

    private void loadFxmlView(String key, String fxmlPath, boolean wrapScroll) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlPath));
            Node content = loader.load();
            if (wrapScroll) {
                VIEWS.put(key, wrapResponsiveScroll(content));
            } else {
                VIEWS.put(key, content);
            }
            CONTROLLERS.put(key, loader.getController());
        } catch (IOException e) {
            System.err.println("❌ Erreur de chargement FXML : " + fxmlPath);
            e.printStackTrace();
            VIEWS.put(key, createPlaceholderContent(key, "⚠️ Erreur de chargement : " + e.getMessage()));
        }
    }

    private VBox createPlaceholderContent(String title, String description) {
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");
        Label descLabel = new Label(description);
        descLabel.setStyle("-fx-font-size: 14px; -fx-text-fill: #665E53;");
        VBox content = new VBox(16, titleLabel, descLabel);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(40));
        return content;
    }

    public static void refreshHeaderKpis(Label lblLivres, Label lblPrets) {
        if (lblLivres == null && lblPrets == null) return;
        final boolean teacherMode = SessionContext.isTeacherMode();
        final String activeCls = SessionContext.getActiveClass();
        javafx.concurrent.Task<int[]> task = new javafx.concurrent.Task<>() {
            @Override
            protected int[] call() {
                int nbL = 0;
                int nbP = 0;
                try {
                    nbL = new LivreDao().count();
                    EmpruntDao eDao = new EmpruntDao();
                    nbP = teacherMode ? eDao.countEnCoursByClasse(activeCls) : eDao.countTotalEnCours();
                } catch (Exception ignored) {}
                return new int[]{nbL, nbP};
            }
        };
        task.setOnSucceeded(e -> {
            int[] vals = task.getValue();
            if (lblLivres != null) lblLivres.setText(vals[0] + " livres");
            if (lblPrets != null) {
                String suffix = teacherMode ? " (" + activeCls + ")" : "";
                lblPrets.setText(vals[1] + " prêt" + (vals[1] > 1 ? "s" : "") + suffix);
            }
        });
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }
}

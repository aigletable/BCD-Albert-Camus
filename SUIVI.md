# 📚 BCD Albert Camus — Suivi du projet

> **Dernière mise à jour :** 10 décembre 2026  
> **Établissement :** École élémentaire Albert Camus Pasteur (Meudon)

---

## 🎯 Objectif du projet

Application de bureau autonome pour gérer la **BCD (Bibliothèque Centre Documentaire)** de l'école primaire sans serveur ni droits administrateur :

- **Comptoir quotidien** : prêts, retours, retours express en rafale, prolongations, alertes de retard, isolation par profil de classe et assistant visuel 3D de rangement.
- **Catalogue & Inventaire** : reconnaissance par ISBN (BnF, Google Books, OpenLibrary), ajout par titre/auteur sans code-barres, classification automatique, fiches complètes et cache hors ligne des couvertures (`covers/`).
- **Douchette Wi-Fi sans fil** : serveur HTTPS local QR Code transformant un smartphone en lecteur de codes-barres (EAN-13 / Code 128 / Code 39) dirigé vers le champ actif.
- **Mallettes pédagogiques & ressources** : séries multi-exemplaires, prêt en 1 clic à une classe, liens web et documents PDF locaux.
- **Plan 3D / 2D de la salle BCD** : modélisation des 16 meubles et zones de l'école, localisation d'ouvrage et signalétique de rayon.
- **Élèves, badges & rentrée ONDE** : fiches par classe, planches de badges lecteurs, coupons cahier de liaison et passage d'année scolaire.
- **Étiquettes A4 & récolement** : impression anti-gaspillage de codes-barres (dont format universel 62×30 mm Code 128) et session d'inventaire physique.

---

## 🏗️ Stack technique

| Composant | Technologie | Version |
|---|---|---|
| Langage | Java | 21 LTS |
| Interface graphique | JavaFX | 21.0.5 |
| Thème UI | AtlantaFX (Cupertino Light / Dark) | 2.0.1 |
| Base de données locale | SQLite (`sqlite-jdbc`) | 3.47.1.0 |
| Parsing JSON & QR Code | `org.json` + ZXing Core | 20240303 / 3.5.3 |
| Build | Maven + `maven-shade-plugin` | Fat JAR Windows/macOS |

---

## 📂 Architecture actuelle (`src/main/`)

```text
java/fr/ecole/bcd/
├── Launcher.java                        ← Point d'entrée Bootstrap (JavaFX module-path)
├── MainApp.java                         ← Fenêtre principale, splash profils, navigation, douchette & sauvegardes
├── SmokeTest.java                       ← Suite de non-régression (412 tests ✅)
├── model/
│   ├── BilanStatistiques.java           ← Statistiques et palmarès BCD
│   ├── Emprunt.java                     ← Prêt, échéance, retard, renouvellement
│   ├── EtiquetteItem.java               ← Élément d'étiquette & valeur code-barres
│   ├── Exemplaire.java                  ← Exemplaire physique (DISPONIBLE / EMPRUNTE / PERDU)
│   ├── Livre.java                       ← Fiche ouvrage (ISBN, métadonnées, classification, format)
│   ├── LivreAVerifier.java              ← Doublons / fiches à compléter
│   ├── Mallette.java / MalletteItem.java← Mallettes thématiques & exemplaires associés
│   ├── MotifEcart.java                  ← Motifs d'écart de récolement
│   ├── RecolementItem.java              ← État d'inventaire d'un exemplaire
│   ├── RessourcePedagogique.java        ← Liens web et documents locaux associés
│   ├── SessionInventaire.java           ← Session de récolement physique
│   ├── Utilisateur.java                 ← Élève ou enseignant (ELEVE / ENSEIGNANT)
│   └── ZoneBcd.java                     ← Zones et meubles du plan 2D/3D
├── database/
│   ├── DatabaseManager.java             ← Connexion SQLite (`bcd.db`) & migrations
│   ├── BoiteVerificationDao.java        ← Détection doublons et fiches incomplètes
│   ├── EmpruntDao.java                  ← Prêts, retours, prolongations, historique, statistiques
│   ├── ExemplaireDao.java               ← Gestion des exemplaires physiques
│   ├── IntakeQueueDao.java              ← Pile persistante d'ajout/étiquetage
│   ├── LivreDao.java                    ← CRUD catalogue, recherche, batch delete
│   ├── MalletteDao.java                 ← CRUD mallettes et prêts de caisses
│   ├── RessourcePedagogiqueDao.java     ← Persistance des ressources pédagogiques
│   └── UtilisateurDao.java              ← CRUD élèves/enseignants et classes
├── service/
│   ├── BackupService.java               ← Sauvegardes SQLite automatiques & restauration
│   ├── BadgeEleveService.java           ← Planches A4 de cartes lecteurs (Code 39 SVG)
│   ├── BarcodeService.java              ← Planches A4 d'étiquettes (Code 39 / Code 128)
│   ├── BilanExportService.java          ← Bilan HTML imprimable & export CSV UTF-8 BOM
│   ├── CouponsLiaisonService.java       ← Coupons cahier de liaison (retards familles)
│   ├── CoverCacheService.java           ← Cache disque local `covers/` hors ligne
│   ├── CsvImportService.java            ← Import CSV souple élèves/enseignants
│   ├── EmpruntService.java              ← Règles métier (quotas, retards, retour express)
│   ├── InventaireSessionService.java    ← Récolement physique & PV HTML
│   ├── LivreBatchImportService.java     ← Import par lots d'ouvrages
│   ├── LivreClassificationService.java  ← Classification automatique (Genre, Thème, Niveau)
│   ├── LivreMetadataService.java        ← Cascade BnF / Google Books / OpenLibrary + couvertures
│   ├── MalletteService.java             ← Gestion et fiches A4 des mallettes
│   ├── PassageAnneeService.java         ← Passage d'année scolaire & import ONDE
│   ├── PhoneScannerServerService.java   ← Serveur HTTPS local & QR Code douchette téléphone
│   ├── PlanBcdService.java              ← Modèle spatial des 16 meubles et repérage
│   ├── RessourcePedagogiqueService.java ← Stockage local & ouverture de ressources
│   ├── SessionContext.java              ← Profil actif (classe ou Admin + code PIN)
│   ├── SoundService.java                ← Signaux audio de validation/erreur
│   └── ThemeService.java                ← Thème Le Comptoir Jour / Nuit
├── controller/
│   ├── PretsController.java             ← Contrôleur du Comptoir (Prêts, Retours, Panier, Bilan)
│   ├── InventaireController.java        ← Contrôleur catalogue & fiches livres
│   ├── MallettesController.java         ← Contrôleur mallettes & ressources
│   ├── Plan3DController.java            ← Contrôleur plan 2D/3D isométrique & affichettes
│   ├── EtiquettesController.java        ← Contrôleur impression d'étiquettes A4
│   ├── UtilisateursController.java      ← Contrôleur élèves, classes, badges, ONDE & coupons
│   └── RecolementController.java        ← Contrôleur récolement & écarts
└── view/
    ├── AnimationHelper.java             ← Micro-animations de retour visuel
    ├── BackupDialogHelper.java          ← Interface sauvegardes SQLite
    ├── BcdSpatialGuidePane.java         ← Mini-plan 3D guidé dans Le Comptoir
    ├── BoiteVerificationDialogHelper.java
    ├── BookIntakeStudioDialog.java      ← Studio d'ajout rapide unifié
    ├── ComptoirPane.java                ← Ergonomie visuelle du Comptoir
    ├── CoverHelper.java                 ← Couvertures vectorielles de repli
    ├── DialogHelper.java                ← Boîtes de dialogue partagées
    ├── DouchetteDialogHelper.java       ← Session continue d'ajout au scan
    ├── EmptyStateHelper.java            ← États vides vectoriels (sans emoji système)
    ├── IconHelper.java                  ← Catalogue d'icônes SVG & emblème de l'application
    ├── LivreVerificationDialogHelper.java
    ├── PhoneScannerDialog.java          ← Fenêtre QR Code & appairage téléphone
    ├── ProfileSplashPane.java           ← Écran d'accueil par profils de classes
    ├── ResizableCanvas.java             ← Canevas JavaFX redimensionnable
    ├── RessourcesPedagogiquesDialog.java
    └── UiPolishHelper.java              ← Cohérence visuelle multiplateforme Mac/Windows & mode compact

resources/
├── css/                                 ← `comptoir.css`, `app.css`, `dark.css`
├── fxml/                                ← 7 écrans FXML (`prets`, `inventaire`, `mallettes`, `plan3d`, `etiquettes`, `utilisateurs`, `recolement`)
├── sql/schema.sql                       ← Schéma SQLite idempotent
└── web/scanner/                         ← Application web douchette (`index.html`, `zxing_reader.js`, `zxing_reader.wasm`)
```

---

## 📋 Journal des évolutions récentes

- **Décembre 2026 — Harmonisation, ergonomie multi-écrans, démo & documentation** :
  - **Harmonisation complète vers « BCD Albert Camus »** et nettoyage du dépôt : suppression des classes de test/migration ponctuelles non utilisées, des anciens thèmes CSS Primer, des fichiers système `.DS_Store`, et des imports/champs/méthodes morts.
  - **Rendu universel Windows & Mac** : remplacement des emojis système par des tracés vectoriels SVG (`IconHelper`, `UiPolishHelper`, `EmptyStateHelper`), mode compact automatique et panneaux inspecteurs défilables (dont `Mallettes`).
  - **Cache hors ligne des couvertures (`CoverCacheService`)** : stockage local persistant dans `covers/` (635 couvertures pré-enregistrées).
  - **Douchette téléphone intelligente** : routage vers le champ focalisé en cours (`MainApp.dispatchPhoneScan`).
  - **Documentation & Démo Conseil des Maîtres** : présentation illustrée HTML et PDF compacté 4 pages (`docs/BCD_Albert_Camus_Presentation.pdf`) ainsi que le dossier de démonstration isolé `BCD-Express-Demo-Conseil-des-Maitres/`.
- **Novembre 2026 — Comptoir, Plan 3D, Mallettes & Étiquettes** :
  - Écran d'accueil par profil de classe + code PIN Admin (`SessionContext`, `ProfileSplashPane`).
  - Plan 3D/2D interactif de la salle BCD avec assistant visuel de rangement.
  - Étiquettes A4 grand format universel 62×30 mm Code 128, badges lecteurs SVG Code 39, coupons de liaison familles et assistant de passage d'année ONDE.
  - Mallettes pédagogiques multi-exemplaires avec ressources Web/PDF intégrées.
- **Octobre 2026 — Socle applicatif** :
  - Architecture Java 21 + JavaFX 21 + SQLite locale (`bcd.db`), cascade BnF/Google Books/OpenLibrary, auto-classification sémantique et récolement physique.

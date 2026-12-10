package fr.ecole.bcd.service;

import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.model.ZoneBcd;
import fr.ecole.bcd.model.ZoneBcd.CategorieMobilier;
import fr.ecole.bcd.model.ZoneBcd.FaceBcd;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Service gérant le plan 2D et la maquette 3D de la BCD Albert Camus (Meudon).
 *
 * <p>Fournit la liste des 11 zones de rangement numérotées, du mobilier complémentaire
 * (chaises, canapé, poufs, bureaux) et les règles intelligentes de repérage et reclassement
 * spatial automatique pour la douchette et les élèves.</p>
 */
public class PlanBcdService {

    public static final double ROOM_WIDTH = 9.0;  // 9,0 mètres Est-Ouest
    public static final double ROOM_DEPTH = 7.5;  // 7,5 mètres Nord-Sud

    private static final List<ZoneBcd> ALL_ZONES;

    static {
        List<ZoneBcd> list = new ArrayList<>();

        // 1. Étagère Contes / Poésie & Romans (Double-face verticale)
        list.add(new ZoneBcd(
                "1", 1,
                "Étagère Contes / Poésie & Romans",
                "Contes / Romans A-P",
                "Étagère double-face verticale",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                4.1, 4.7, 0.1, 1.8, 1.45,
                "ROM A-P / CONTE / POE", 280, "shelf-mixed-yellow",
                List.of(
                        new FaceBcd("Face gauche", "Contes / Poésie (mixte : étagères droites + présentoir incliné)"),
                        new FaceBcd("Face droite", "Romans classés par ordre alphabétique d'auteur (A à P)")
                ),
                "1 contes poesie poésie romans a p alphabetique étagère jaune perrault grimm andersen"
        ));

        // 2. Grand bac à Bandes Dessinées
        list.add(new ZoneBcd(
                "2", 2,
                "Grand bac à Bandes Dessinées",
                "Bac BD & Mangas",
                "Grand bac à livres BD vertical (2 niveaux en escalier)",
                "Structure jaune, caisses blanches/grises",
                CategorieMobilier.BIN,
                5.8, 6.7, 0.1, 1.9, 1.15,
                "BD", 320, "bin-bd-tiered",
                List.of(
                        new FaceBcd("Face gauche & Face droite", "Bandes Dessinées : Astérix, Tintin, Lucky Luke, Cédric, Boule & Bill, Gaston, Garfield, Divers BD & Mangas")
                ),
                "2 bd bandes dessinees dessinées asterix astérix tintin lucky luke cedric boule bill gaston garfield bac mangas"
        ));

        // 3A..3F. Grand linéaire mural découpé en 6 bibliothèques réelles (Nord -> Sud)
        list.add(new ZoneBcd(
                "3A", 3,
                "Mur 3A — Séries Cultes & Grands Romans",
                "Mur 3A • Séries Cultes",
                "Bibliothèque murale 1/6 (Nord)",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                8.3, 8.9, 0.20, 1.32, 1.65,
                "ROM SÉRIES", 95, "shelf-wall-yellow",
                List.of(
                        new FaceBcd("Façade murale", "Séries cultes & grands romans : Harry Potter, Le Seigneur des Anneaux, Star Wars, Folio Junior")
                ),
                "3 3a mur romans harry potter seigneur des anneaux star wars folio junior series cultes"
        ));

        list.add(new ZoneBcd(
                "3B", 3,
                "Mur 3B — Collections & Petits Romans",
                "Mur 3B • Collections Romans",
                "Bibliothèque murale 2/6",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                8.3, 8.9, 1.40, 2.52, 1.65,
                "ROM COLL", 95, "shelf-wall-yellow",
                List.of(
                        new FaceBcd("Façade murale", "Collections romans jeunesse : Le Petit Nicolas, Geronimo, Folio Cadet, Milan Poche, Bibliothèque rose")
                ),
                "3 3b mur romans petit nicolas geronimo folio cadet milan poche bibliotheque rose collections"
        ));

        list.add(new ZoneBcd(
                "3C", 3,
                "Mur 3C — Romans Auteurs S à Z",
                "Mur 3C • Romans S–Z",
                "Bibliothèque murale 3/6",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                8.3, 8.9, 2.60, 3.72, 1.65,
                "ROM S–Z", 95, "shelf-wall-yellow",
                List.of(
                        new FaceBcd("Façade murale", "Romans classés par ordre alphabétique d'auteur (fin d'alphabet S à Z) & Mangas romans")
                ),
                "3 3c mur romans s z auteurs verne mangas alphabetique"
        ));

        list.add(new ZoneBcd(
                "3D", 3,
                "Mur 3D — Documentaires Société & Vie pratique",
                "Mur 3D • Docs Société 300",
                "Bibliothèque murale 4/6",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                8.3, 8.9, 3.80, 4.92, 1.65,
                "DOC 300–399", 90, "shelf-wall-yellow",
                List.of(
                        new FaceBcd("Façade murale", "Documentaires Société, Vie pratique, Citoyenneté & Cultures (Dewey 300–399)")
                ),
                "3 3d mur documentaires vie pratique sociale culturelle citoyennete vivre ensemble 300 399"
        ));

        list.add(new ZoneBcd(
                "3E", 3,
                "Mur 3E — Documentaires Histoire & Moyen Âge",
                "Mur 3E • Docs Histoire 900",
                "Bibliothèque murale 5/6",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                8.3, 8.9, 5.00, 6.12, 1.65,
                "DOC 900–949", 90, "shelf-wall-yellow",
                List.of(
                        new FaceBcd("Façade murale", "Documentaires Histoire de France, Moyen Âge, Antiquité, Préhistoire (Dewey 900–949)")
                ),
                "3 3e mur documentaires histoire france moyen age antiquite prehistoire chateau 900 944 949"
        ));

        list.add(new ZoneBcd(
                "3F", 3,
                "Mur 3F — Documentaires Géographie & Atlas",
                "Mur 3F • Docs Géo & Atlas",
                "Bibliothèque murale 6/6 (Sud)",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                8.3, 8.9, 6.20, 7.32, 1.65,
                "DOC 950–999", 85, "shelf-wall-yellow",
                List.of(
                        new FaceBcd("Façade murale", "Documentaires Géographie, Histoire du Monde, Atlas, Découverte de la planète, La Hulotte (Dewey 910 / 950–999)")
                ),
                "3 3f mur documentaires geographie atlas monde planete hulotte 910 950 999"
        ));

        // 4. Îlot central droit (Documentaires & Présentoir)
        list.add(new ZoneBcd(
                "4", 4,
                "Îlot central droit (Documentaires & Présentoir)",
                "Docs Sciences/Arts & Romans Délires",
                "Étagère double-face horizontale",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                6.1, 7.7, 3.2, 3.8, 1.45,
                "DOC 600-700 / ROM PRES", 260, "shelf-mixed-yellow-h",
                List.of(
                        new FaceBcd("Face avant (haut)", "Documentaires : Sciences, techniques, santé et industrie (600), Sports, Arts culturels (Peinture, Musique 700), Loisirs créatifs"),
                        new FaceBcd("Face arrière (bas)", "Présentoir incliné Romans (Chair de poule, Délires, sélections)")
                ),
                "4 documentaires sciences techniques sante santé sports arts culturels loisirs creatifs créatifs presentoir présentoir romans chair de poule delires délires 600 700"
        ));

        // 5. Petit bac central
        list.add(new ZoneBcd(
                "5", 5,
                "Petit bac central",
                "Bac blanc central",
                "Bac à livres d'appoint",
                "Bac blanc sur pieds métalliques jaunes",
                CategorieMobilier.BIN,
                5.3, 5.9, 3.2, 3.8, 0.85,
                "BAC DIVERS", 90, "bin-white-yellow",
                List.of(
                        new FaceBcd("Contenu", "Livres en tout genre, albums et petits formats")
                ),
                "5 bac blanc livres en tout genre albums petits formats appoint central"
        ));

        // 6. Îlot central gauche (Albums & Revues)
        list.add(new ZoneBcd(
                "6", 6,
                "Îlot central gauche (Albums & Revues)",
                "Albums A-T & Revues Jeunesse",
                "Étagère double-face horizontale",
                "Structure jaune, tablettes grises",
                CategorieMobilier.SHELF,
                3.4, 5.0, 3.2, 3.8, 1.45,
                "ALB A-T / REV", 310, "shelf-yellow",
                List.of(
                        new FaceBcd("Face haut", "Albums classés par ordre alphabétique d'auteur (A à T)"),
                        new FaceBcd("Face bas", "Revues & Magazines : Je Bouquine, Images Doc, Astrapi, J'aime Lire, Le Petit Léonard, Histoires Vraies, I Love English, Superscope")
                ),
                "6 albums a t revues magazines je bouquine images doc astrapi j aime lire petit leonard léonard histoires vraies english superscope presse"
        ));

        // 7. Bac Livres jeux
        list.add(new ZoneBcd(
                "7", 7,
                "Bac Livres jeux",
                "Bac Livres jeux & Énigmes",
                "Bac à livres sur pieds",
                "Caisse verte sur pieds blancs",
                CategorieMobilier.BIN,
                2.3, 3.2, 3.1, 3.9, 0.78,
                "JEUX", 70, "bin-green",
                List.of(
                        new FaceBcd("Contenu", "Livres jeux, cherche-et-trouve, énigmes, Charlie, devinettes")
                ),
                "7 livres jeux bac vert cherche trouve charlie enigmes énigmes devinettes"
        ));

        // 8. Bibliothèque Verte (Sciences & Premières lectures)
        list.add(new ZoneBcd(
                "8", 8,
                "Bibliothèque Verte (Sciences & Premières lectures)",
                "Biblio Verte (Sciences 500 / Albums Thème)",
                "Étagère double-face verticale",
                "Structure VERTE, tablettes blanches",
                CategorieMobilier.SHELF,
                5.6, 6.2, 5.4, 7.4, 1.55,
                "DOC 500 / ALB THEME", 340, "shelf-green",
                List.of(
                        new FaceBcd("Face droite", "Documentaires Sciences & Nature (Dewey 500-594) : Dinosaures, Animaux, Nature, Atlas des 5-8 ans"),
                        new FaceBcd("Face gauche", "Albums thématiques & Premières lectures : Princes & princesses, Sorcières, Noël, Babar, Martine & Caroline, Walt Disney, Petits albums & romans CP/CE1")
                ),
                "8 verte vert documentaires sciences nature dewey 500 594 dinosaures dino animaux atlas albums princes princesses sorcieres sorcières noel noël babar martine disney cp ce1 premieres premières lectures"
        ));

        // 9. Bacs en bois CP/CE1 (sous radiateur)
        list.add(new ZoneBcd(
                "9", 9,
                "Bacs en bois CP/CE1 (sous radiateur)",
                "Bacs bois Fenêtres (CP/CE1)",
                "2 petits bacs en bois contre le mur des fenêtres",
                "Bois clair / naturel (4 compartiments chacun)",
                CategorieMobilier.BIN,
                4.4, 5.5, 6.8, 7.4, 0.65,
                "1ERE LECT / DOC CP", 110, "bin-wood-double",
                List.of(
                        new FaceBcd("Bac gauche (sur pieds)", "Premières lectures (petits albums débutants)"),
                        new FaceBcd("Bac droit (au sol)", "Documentaires CP/CE1 (Wapiti Monde Sauvage, Talpa, etc.)")
                ),
                "9 bacs bois premieres premières lectures documentaires cp ce1 wapiti talpa radiateur fenêtres"
        ));

        // 10. Bac roulant CP/CE1
        list.add(new ZoneBcd(
                "10", 10,
                "Bac roulant CP/CE1",
                "Bac roulant Petits Romans CP",
                "Bac à livres double-face sur roulettes (6 compartiments)",
                "Structure jaune, caisse grise",
                CategorieMobilier.BIN,
                3.5, 4.8, 5.7, 6.3, 0.85,
                "CP-CE1", 150, "bin-cp-ce1",
                List.of(
                        new FaceBcd("Contenu (6 compartiments)", "CP/CE1 : Mes 1ers J'aime Lire, Je lis déjà, Youpi, Petits romans, Les Belles Histoires, Crocoscope, Mini Rose")
                ),
                "10 cp ce1 mes 1ers j aime lire youpi belles histoires petits romans crocoscope mini rose bac roulettes rouleau"
        ));

        // 11. Présentoir Nouveautés & Sur place
        list.add(new ZoneBcd(
                "11", 11,
                "Présentoir Nouveautés & Sur place",
                "Nouveautés & Pop-up Sur Place",
                "Étagère présentoir double-face verticale (tablettes inclinées)",
                "Structure jaune, tablettes grises inclinées",
                CategorieMobilier.SHELF,
                2.5, 3.1, 5.4, 7.4, 1.50,
                "NOUV / SUR PLACE", 140, "shelf-slanted-yellow",
                List.of(
                        new FaceBcd("Face droite (vers bac 10)", "Nouveautés : albums récents, documentaires phares, Le Petit Prince, Ma vallée, Légendes"),
                        new FaceBcd("Face gauche (vers table)", "À consulter sur place : grands formats, beaux livres et pop-up géants (Dino Géant, Une histoire sombre...)")
                ),
                "11 nouveautes nouveautés a consulter sur place pop up dino geant géant beaux livres grands formats presentoir présentoir petit prince"
        ));

        // --- Mobilier d'ambiance et de travail ---

        list.add(new ZoneBcd(
                "m-chaises", null,
                "3 Chaises d'attente / lecture",
                "Chaises",
                "Mobilier d'assise",
                "1 chaise verte + 2 chaises bleues",
                CategorieMobilier.SEATING,
                2.4, 3.8, 0.2, 0.7, 0.80,
                "", 0, "chairs-3",
                List.of(new FaceBcd("Emplacement", "Alignées contre la verrière jaune, entre la porte d'entrée et l'étagère 1.")),
                "chaises assise verriere couloir entree entrée"
        ));

        list.add(new ZoneBcd(
                "m-canape", null,
                "Canapé / Fauteuil vert (Coin BD)",
                "Canapé vert",
                "Mobilier d'assise",
                "Tissu vert foncé confortable",
                CategorieMobilier.SEATING,
                4.9, 5.6, 0.2, 0.8, 0.75,
                "", 0, "sofa-green",
                List.of(new FaceBcd("Emplacement", "Coin lecture confortable coincé entre l'étagère 1 et le bac à BD 2.")),
                "canape canapé fauteuil vert coin bd lecture detente détente"
        ));

        list.add(new ZoneBcd(
                "m-poufs", null,
                "Poufs verts & Tapis de lecture",
                "Poufs & Tapis",
                "Coin lecture détente",
                "Poufs vert pomme + tapis bleu à motifs",
                CategorieMobilier.SEATING,
                6.6, 7.9, 6.6, 7.3, 0.42,
                "", 0, "poufs-green",
                List.of(new FaceBcd("Emplacement", "Angle bas-droit sous les fenêtres, devant la bibliothèque verte (8) et les documentaires (3).")),
                "poufs verts tapis bleu coin lecture detente détente fenêtres"
        ));

        list.add(new ZoneBcd(
                "m-bureau", null,
                "Bureau PC (Gestion BCD)",
                "Bureau PC",
                "Poste informatique / Accueil",
                "Structure jaune, plateau clair, écran PC",
                CategorieMobilier.DESK,
                0.4, 1.4, 2.6, 4.4, 0.76,
                "", 0, "desk-pc",
                List.of(new FaceBcd("Usage", "Poste de gestion informatisée de la BCD (prêts, retours, catalogage, douchette).")),
                "bureau pc ordinateur gestion accueil scanner douchette"
        ));

        list.add(new ZoneBcd(
                "m-table", null,
                "Table de travail & Tri",
                "Table de Tri",
                "Table scolaire / Zone de tri",
                "Pieds jaunes, plateau gris, caisses transparentes dessous",
                CategorieMobilier.DESK,
                0.6, 1.6, 5.5, 7.1, 0.75,
                "", 0, "table-work",
                List.of(new FaceBcd("Usage", "Table de tri des livres, réparation, étiquetage et stockage des caisses transparentes.")),
                "table travail tri livres caisses transparentes reparation réparation"
        ));

        ALL_ZONES = Collections.unmodifiableList(list);
    }

    /**
     * Retourne l'ensemble de tous les éléments du plan (16 zones + mobilier).
     */
    public List<ZoneBcd> getAllZones() {
        return ALL_ZONES;
    }

    /**
     * Retourne uniquement les 16 zones de rangement numérotées (1 à 11, avec 3A..3F).
     */
    public List<ZoneBcd> getNumberedZones() {
        return ALL_ZONES.stream()
                .filter(ZoneBcd::hasNumero)
                .toList();
    }

    /**
     * Retourne le mobilier complémentaire (chaises, canapé, poufs, bureau, table).
     */
    public List<ZoneBcd> getMiscFurniture() {
        return ALL_ZONES.stream()
                .filter(z -> !z.hasNumero())
                .toList();
    }

    /**
     * Recherche une zone par son identifiant unique ("1", "2", ... "m-bureau").
     */
    public Optional<ZoneBcd> findById(String id) {
        if (id == null) return Optional.empty();
        return ALL_ZONES.stream()
                .filter(z -> z.getId().equalsIgnoreCase(id.trim()))
                .findFirst();
    }

    /**
     * Recherche une zone par son numéro de rayon (1 à 11).
     */
    public Optional<ZoneBcd> findByNumero(int numero) {
        return ALL_ZONES.stream()
                .filter(z -> z.getNumero() != null && z.getNumero() == numero)
                .findFirst();
    }

    /**
     * Détermine intelligemment sur quel meuble / étagère un livre doit être rangé
     * dans la BCD Albert Camus, selon son genre, son auteur, sa cote Dewey, sa collection
     * et son niveau de lecture.
     *
     * @param livre l'ouvrage à localiser
     * @return la zone de rangement la plus appropriée
     */
    public ZoneBcd determineZoneForLivre(Livre livre) {
        if (livre == null) {
            return findById("5").orElse(ALL_ZONES.getFirst());
        }

        String genre = livre.getGenre() != null ? livre.getGenre().trim() : "";
        String titre = livre.getTitre() != null ? livre.getTitre().toLowerCase(Locale.FRENCH) : "";
        String auteur = livre.getAuteur() != null ? livre.getAuteur().trim().toUpperCase(Locale.FRENCH) : "";
        String dewey = livre.getDewey() != null ? livre.getDewey().trim() : "";
        String niveau = livre.getNiveau() != null ? livre.getNiveau().trim() : "";
        String theme = livre.getTheme() != null ? livre.getTheme().trim().toLowerCase(Locale.FRENCH) : "";

        // 1. Bandes Dessinées & Mangas -> Zone 2 (Grand bac BD)
        if ("BD".equalsIgnoreCase(genre) ||
                titre.contains("astérix") || titre.contains("asterix") ||
                titre.contains("tintin") || titre.contains("lucky luke") ||
                titre.contains("cédric") || titre.contains("cedric") ||
                titre.contains("boule et bill") || titre.contains("gaston") ||
                titre.contains("garfield") || titre.contains("manga") ||
                dewey.startsWith("741.5")) {
            return findById("2").orElse(ALL_ZONES.getFirst());
        }

        // 2. Livres jeux / Cherche et trouve / Énigmes -> Zone 7
        if (titre.contains("cherche et trouve") || titre.contains("où est charlie") ||
                titre.contains("livre-jeu") || titre.contains("énigme") || titre.contains("enigme")) {
            return findById("7").orElse(ALL_ZONES.getFirst());
        }

        // 3. Pop-up géants ou grands formats à consulter sur place -> Zone 11
        if (titre.contains("pop-up") || titre.contains("géant") || titre.contains("sur place") ||
                titre.contains("petit prince") || titre.contains("ma vallée")) {
            return findById("11").orElse(ALL_ZONES.getFirst());
        }

        // 4. Revues & Magazines -> Zone 10 ou Zone 6
        if ("Revue / Magazine".equalsIgnoreCase(genre)) {
            if (titre.contains("mes premiers j'aime lire") || titre.contains("je lis déjà") ||
                    titre.contains("youpi") || "CP".equalsIgnoreCase(niveau) || "Maternelle".equalsIgnoreCase(niveau)) {
                return findById("10").orElse(ALL_ZONES.getFirst()); // Bac roulant CP/CE1
            }
            return findById("6").orElse(ALL_ZONES.getFirst()); // Îlot central gauche (Face bas)
        }

        // 5. Documentaires
        if ("Documentaire".equalsIgnoreCase(genre)) {
            // Débutants CP/CE1 sous radiateur
            if ("CP".equalsIgnoreCase(niveau) || "CE1".equalsIgnoreCase(niveau)) {
                return findById("9").orElse(ALL_ZONES.getFirst());
            }
            // Sciences de la nature & Animaux & Dinosaures (Dewey 500-594) -> Zone 8 (Bibliothèque verte)
            if (dewey.startsWith("5") || theme.contains("science") || theme.contains("animal") ||
                    titre.contains("dinosaure") || titre.contains("nature") || titre.contains("espace")) {
                return findById("8").orElse(ALL_ZONES.getFirst());
            }
            // Vie pratique, société, citoyenneté (300-399) -> Mur 3D
            if (dewey.startsWith("3") || theme.contains("société") || theme.contains("citoyen") || theme.contains("vivre ensemble")) {
                return findById("3D").orElse(ALL_ZONES.getFirst());
            }
            // Géographie, Atlas, Monde (910 / 950-999) -> Mur 3F
            if (titre.contains("atlas") || titre.contains("géographie") || titre.contains("geographie") ||
                    titre.contains("monde") || titre.contains("hulotte") || dewey.startsWith("91") ||
                    dewey.startsWith("95") || dewey.startsWith("96") || dewey.startsWith("97") ||
                    dewey.startsWith("98") || dewey.startsWith("99")) {
                return findById("3F").orElse(ALL_ZONES.getFirst());
            }
            // Histoire de France, Moyen Âge (900-949) -> Mur 3E
            if (dewey.startsWith("9") || theme.contains("histoire") ||
                    titre.contains("histoire") || titre.contains("moyen âge") || titre.contains("château")) {
                return findById("3E").orElse(ALL_ZONES.getFirst());
            }
            // Techniques (600), Arts & Sports (700) -> Zone 4 (Îlot central droit)
            return findById("4").orElse(ALL_ZONES.getFirst());
        }

        // 6. Contes, Poésie & Théâtre -> Zone 1 (Face gauche)
        if ("Conte".equalsIgnoreCase(genre) || "Poésie / Théâtre".equalsIgnoreCase(genre) ||
                theme.contains("conte") || titre.contains("conte") || titre.contains("poésie")) {
            return findById("1").orElse(ALL_ZONES.getFirst());
        }

        // 7. Romans
        if ("Roman".equalsIgnoreCase(genre)) {
            // Séries cultes -> Mur 3A
            if (titre.contains("harry potter") || titre.contains("seigneur des anneaux") ||
                    titre.contains("star wars") || titre.contains("folio junior")) {
                return findById("3A").orElse(ALL_ZONES.getFirst());
            }
            // Collections jeunesse -> Mur 3B
            if (titre.contains("petit nicolas") || titre.contains("geronimo") ||
                    titre.contains("folio cadet") || titre.contains("milan poche") || titre.contains("bibliothèque rose")) {
                return findById("3B").orElse(ALL_ZONES.getFirst());
            }
            // Chair de poule / Délires -> Zone 4 (Présentoir incliné)
            if (titre.contains("chair de poule") || titre.contains("délires") || titre.contains("delires")) {
                return findById("4").orElse(ALL_ZONES.getFirst());
            }
            // Petits romans débutants CP -> Zone 10 (Bac roulant)
            if ("CP".equalsIgnoreCase(niveau) || "Maternelle".equalsIgnoreCase(niveau)) {
                return findById("10").orElse(ALL_ZONES.getFirst());
            }
            // Classement alphabétique selon le NOM de famille de l'auteur
            char firstChar = getNomFamilleLettre(auteur);
            if (firstChar >= 'S' && firstChar <= 'Z') {
                return findById("3C").orElse(ALL_ZONES.getFirst()); // Mur 3C (S à Z)
            } else {
                return findById("1").orElse(ALL_ZONES.getFirst()); // Étagère 1 A à P
            }
        }

        // 8. Albums
        if ("Album".equalsIgnoreCase(genre)) {
            // Petits albums CP / Premières lectures
            if ("CP".equalsIgnoreCase(niveau) || "Maternelle".equalsIgnoreCase(niveau)) {
                if (titre.contains("belles histoires") || titre.contains("crocoscope")) {
                    return findById("10").orElse(ALL_ZONES.getFirst());
                }
                return findById("9").orElse(ALL_ZONES.getFirst()); // Bacs en bois fenêtres
            }
            // Albums thématiques (Babar, Sorcières, Princes, Noël, Disney) -> Zone 8 (Biblio verte)
            if (titre.contains("babar") || titre.contains("martine") || titre.contains("sorcière") ||
                    titre.contains("sorciere") || titre.contains("princesse") || titre.contains("noël") ||
                    titre.contains("noel") || titre.contains("disney")) {
                return findById("8").orElse(ALL_ZONES.getFirst());
            }
            // Grand linéaire alphabétique A à T -> Zone 6 (Îlot central gauche)
            return findById("6").orElse(ALL_ZONES.getFirst());
        }

        // Défaut
        return findById("5").orElse(ALL_ZONES.getFirst());
    }

    /**
     * Extrait la première lettre du nom de famille d'un auteur pour le rangement alphabétique.
     */
    public static char getNomFamilleLettre(String auteur) {
        if (auteur == null || auteur.isBlank()) return 'A';
        String clean = auteur.trim().toUpperCase(Locale.FRENCH);
        if (clean.contains(",")) {
            String beforeComma = clean.substring(0, clean.indexOf(',')).trim();
            if (!beforeComma.isEmpty()) return beforeComma.charAt(0);
        }
        String[] tokens = clean.split("\\s+");
        if (tokens.length > 1) {
            String last = tokens[tokens.length - 1];
            if (!last.isEmpty()) return last.charAt(0);
        }
        return clean.charAt(0);
    }

    // =====================================================================
    //  LOCALISATION PRÉCISE EN 3 ÉTAPES (MEUBLE -> CÔTÉ -> ÉTAGÈRE & ENDROIT)
    // =====================================================================

    /**
     * Localisation spatiale complète d'un livre : meuble, côté par rapport au bureau PC,
     * niveau d'étagère et position horizontale sur le rayon.
     */
    public record EmplacementLivre(
            ZoneBcd zone,
            String faceKey,
            String faceName,
            boolean visibleFromDesk,
            String deskRelation,
            int levels,
            int tierIndex,
            String tierName,
            double slotRatio,
            String slotLabel
    ) {}

    /**
     * Calcule la localisation exacte en 3 étapes pour un livre réel du catalogue.
     */
    public EmplacementLivre determineEmplacementForLivre(Livre livre) {
        ZoneBcd zone = determineZoneForLivre(livre);
        if (livre == null || zone == null) {
            return defaultEmplacementForZone(zone);
        }

        String id = zone.getId();
        String genre = livre.getGenre() != null ? livre.getGenre().trim() : "";
        String titre = livre.getTitre() != null ? livre.getTitre().toLowerCase(Locale.FRENCH) : "";
        String auteur = livre.getAuteur() != null ? livre.getAuteur().trim() : "";
        String dewey = livre.getDewey() != null ? livre.getDewey().trim() : "";
        String theme = livre.getTheme() != null ? livre.getTheme().trim().toLowerCase(Locale.FRENCH) : "";
        char authorInitial = getNomFamilleLettre(auteur);

        return switch (id) {
            case "1" -> {
                boolean isConte = "Conte".equalsIgnoreCase(genre)
                        || "Poésie / Théâtre".equalsIgnoreCase(genre)
                        || theme.contains("conte")
                        || titre.contains("conte")
                        || titre.contains("poésie");
                if (isConte) {
                    double ratio = mapCharToRatio(authorInitial, 'A', 'Z');
                    String posLbl = ratio < 0.38 ? "À gauche • Contes A–G"
                            : (ratio > 0.65 ? "À droite • Contes P–Z" : "Au milieu • Contes H–O");
                    yield new EmplacementLivre(
                            zone, "gauche", "Face Gauche (Côté Bureau)",
                            true, "👁️ Visible directement depuis votre écran PC",
                            4, 3, "Rayon 3 (Haut du meuble)", ratio, posLbl);
                } else {
                    double ratio = mapCharToRatio(authorInitial, 'A', 'P');
                    String posLbl = ratio < 0.38 ? "À gauche • Romans A–E"
                            : (ratio > 0.65 ? "À droite • Romans L–P" : "Au milieu • Romans F–K");
                    yield new EmplacementLivre(
                            zone, "droite", "Face Droite (Côté Allée)",
                            false, "🔄 Côté Allée centrale (Contourner le meuble)",
                            4, 2, "Rayon 2 (Hauteur d'yeux)", ratio, posLbl);
                }
            }
            case "2" -> {
                char key = !titre.isEmpty() ? Character.toUpperCase(titre.charAt(0)) : authorInitial;
                double ratio = mapCharToRatio(key, 'A', 'Z');
                String posLbl = ratio < 0.38 ? "Bac gauche • Séries A–G"
                        : (ratio > 0.65 ? "Bac droit • Séries Q–Z" : "Bac central • Séries H–P");
                yield new EmplacementLivre(
                        zone, "bac", "Bacs supérieurs BD",
                        true, "👁️ Visible depuis le bureau (près du canapé vert)",
                        2, 1, "Niveau 1 (Bac supérieur)", ratio, posLbl);
            }
            case "3A" -> new EmplacementLivre(
                    zone, "mur", "Façade murale — Meuble 3A (Nord)",
                    true, "👁️ Mur Est (1ère bibliothèque côté verrière)",
                    4, 3, "Rayon 3 (Haut • Séries cultes)",
                    0.45, "Meuble 3A • Séries Cultes & Grands Romans");
            case "3B" -> new EmplacementLivre(
                    zone, "mur", "Façade murale — Meuble 3B",
                    true, "👁️ Mur Est (2e bibliothèque)",
                    4, 2, "Rayon 2 (Collections Romans)",
                    0.50, "Meuble 3B • Petits Romans & Collections");
            case "3C" -> {
                double ratio = mapCharToRatio(authorInitial, 'S', 'Z');
                yield new EmplacementLivre(
                        zone, "mur", "Façade murale — Meuble 3C",
                        true, "👁️ Mur Est (3e bibliothèque)",
                        4, 2, "Rayon 2 (Romans S–Z)",
                        ratio, "Meuble 3C • Romans Auteurs S à Z");
            }
            case "3D" -> new EmplacementLivre(
                    zone, "mur", "Façade murale — Meuble 3D",
                    true, "👁️ Mur Est (4e bibliothèque)",
                    4, 1, "Rayon 1 (Docs Société 300–399)",
                    0.48, "Meuble 3D • Société & Vie pratique");
            case "3E" -> new EmplacementLivre(
                    zone, "mur", "Façade murale — Meuble 3E",
                    true, "👁️ Mur Est (5e bibliothèque)",
                    4, 1, "Rayon 1 (Docs Histoire 900–949)",
                    0.50, "Meuble 3E • Histoire & Moyen Âge");
            case "3F" -> new EmplacementLivre(
                    zone, "mur", "Façade murale — Meuble 3F (Sud)",
                    true, "👁️ Mur Est (6e bibliothèque côté fenêtres)",
                    4, 1, "Rayon 1 (Docs Géo & Atlas 950–999)",
                    0.52, "Meuble 3F • Géographie, Monde & Atlas");
            case "4" -> {
                boolean isRomanPres = "Roman".equalsIgnoreCase(genre)
                        || titre.contains("chair de poule") || titre.contains("délire") || titre.contains("delire");
                if (isRomanPres) {
                    yield new EmplacementLivre(
                            zone, "bas", "Face Arrière (Côté Bacs CP)",
                            false, "🔄 Face Sud de l'îlot 4 (Contourner)",
                            4, 1, "Rayon 1 (Présentoir Romans)",
                            0.45, "Au milieu • Chair de poule & Sélections");
                }
                boolean isArts = dewey.startsWith("7") || theme.contains("sport") || theme.contains("art");
                yield new EmplacementLivre(
                        zone, "haut", "Face Avant (Côté Verrière)",
                        true, "👁️ Visible en biais depuis le bureau",
                        4, 2, "Rayon 2 (Sciences, Arts & Sports)",
                        isArts ? 0.72 : 0.30,
                        isArts ? "À droite • Arts & Sports 700" : "À gauche • Techniques & Santé 600");
            }
            case "6" -> {
                if ("Revue / Magazine".equalsIgnoreCase(genre)) {
                    yield new EmplacementLivre(
                            zone, "bas", "Face Arrière (Côté Bacs CP)",
                            false, "🔄 Face Sud de l'îlot 6 (vers les bacs CP)",
                            4, 1, "Rayon 1 (Revues & Magazines)",
                            0.62, "Tiers droit • Revues Jeunesse");
                }
                double ratio = mapCharToRatio(authorInitial, 'A', 'T');
                String posLbl = ratio < 0.38 ? "Tiers gauche • Albums A–G"
                        : (ratio > 0.65 ? "Tiers droit • Albums N–T" : "Au milieu • Albums H–M");
                yield new EmplacementLivre(
                        zone, "haut", "Face Avant (Côté Verrière)",
                        true, "👁️ Visible directement depuis le bureau",
                        4, 2, "Rayon 2 (Albums A–T)", ratio, posLbl);
            }
            case "8" -> {
                boolean isAlbumCp = "Album".equalsIgnoreCase(genre)
                        || titre.contains("sorci") || titre.contains("babar")
                        || titre.contains("martine") || titre.contains("princesse")
                        || titre.contains("noël") || titre.contains("noel") || titre.contains("disney");
                if (isAlbumCp) {
                    yield new EmplacementLivre(
                            zone, "gauche", "Face Gauche (Côté Bureau)",
                            true, "👁️ Visible directement depuis votre écran PC",
                            4, 3, "Rayon 3 (Albums thèmes & CP)",
                            0.65, "Milieu-droite • Albums thématiques & CP");
                }
                boolean isDino = titre.contains("dinosaure");
                yield new EmplacementLivre(
                        zone, "droite", "Face Droite (Côté Tapis)",
                        false, "🔄 Côté Tapis bleu / Fenêtres (Contourner la biblio)",
                        4, 2, "Rayon 2 (Sciences & Nature)",
                        isDino ? 0.50 : 0.32,
                        isDino ? "Au milieu • Dewey 567 Dinosaures" : "Tiers gauche • Sciences & Nature 500");
            }
            case "9" -> {
                boolean isDocCp = "Documentaire".equalsIgnoreCase(genre);
                yield new EmplacementLivre(
                        zone, "haut", "Bac bois sous fenêtres",
                        false, "🔄 Sous les grandes fenêtres (fond de salle)",
                        1, 0, "Compartiments bas CP/CE1",
                        isDocCp ? 0.72 : 0.28,
                        isDocCp ? "Bac droit • Documentaires CP/CE1" : "Bac gauche • Premières lectures CP");
            }
            case "11" -> {
                boolean isSurPlace = titre.contains("pop-up") || titre.contains("géant") || titre.contains("sur place");
                if (isSurPlace) {
                    yield new EmplacementLivre(
                            zone, "gauche", "Face Gauche (Côté Table)",
                            true, "👁️ Côté Table de tri / Bureau",
                            4, 2, "Rayon 2 (Consultation sur place)",
                            0.35, "À gauche • Beaux livres & Pop-up");
                }
                yield new EmplacementLivre(
                        zone, "droite", "Face Droite (Côté Bac 10)",
                        false, "🔄 Face tournée vers le bac 10",
                        4, 2, "Rayon 2 (Nouveautés)",
                        0.55, "Au milieu • Nouveautés à emprunter");
            }
            default -> defaultEmplacementForZone(zone);
        };
    }

    /**
     * Retourne un emplacement guidé par défaut lorsqu'on clique directement sur un meuble du plan.
     */
    public EmplacementLivre defaultEmplacementForZone(ZoneBcd zone) {
        if (zone == null) {
            zone = findById("1").orElse(ALL_ZONES.getFirst());
        }
        return switch (zone.getId()) {
            case "1" -> new EmplacementLivre(zone, "droite", "Face Droite (Côté Allée)", false,
                    "🔄 Côté Allée centrale (Contourner le meuble)", 4, 2, "Rayon 2 (Hauteur d'yeux)",
                    0.28, "À gauche • Romans A–G");
            case "2" -> new EmplacementLivre(zone, "bac", "Bacs supérieurs BD", true,
                    "👁️ Visible depuis le bureau (près du canapé vert)", 2, 1, "Niveau 1 (Bac supérieur)",
                    0.32, "Bac avant-gauche • Séries BD");
            case "3A" -> new EmplacementLivre(zone, "mur", "Façade murale — Meuble 3A (Nord)", true,
                    "👁️ Mur Est (1ère bibliothèque côté verrière)", 4, 3, "Rayon 3 (Haut)",
                    0.45, "Meuble 3A • Séries cultes");
            case "3B" -> new EmplacementLivre(zone, "mur", "Façade murale — Meuble 3B", true,
                    "👁️ Mur Est (2e bibliothèque)", 4, 2, "Rayon 2",
                    0.50, "Meuble 3B • Collections Romans");
            case "3C" -> new EmplacementLivre(zone, "mur", "Façade murale — Meuble 3C", true,
                    "👁️ Mur Est (3e bibliothèque)", 4, 2, "Rayon 2",
                    0.50, "Meuble 3C • Romans S–Z");
            case "3D" -> new EmplacementLivre(zone, "mur", "Façade murale — Meuble 3D", true,
                    "👁️ Mur Est (4e bibliothèque)", 4, 1, "Rayon 1",
                    0.50, "Meuble 3D • Docs Société 300");
            case "3E" -> new EmplacementLivre(zone, "mur", "Façade murale — Meuble 3E", true,
                    "👁️ Mur Est (5e bibliothèque)", 4, 1, "Rayon 1",
                    0.50, "Meuble 3E • Docs Histoire 900");
            case "3F" -> new EmplacementLivre(zone, "mur", "Façade murale — Meuble 3F (Sud)", true,
                    "👁️ Mur Est (6e bibliothèque côté fenêtres)", 4, 1, "Rayon 1",
                    0.50, "Meuble 3F • Docs Géo & Atlas");
            case "4" -> new EmplacementLivre(zone, "haut", "Face Avant (Côté Verrière)", true,
                    "👁️ Visible en biais depuis le bureau", 4, 2, "Rayon 2 (Sciences, Arts & Sports)",
                    0.45, "Au milieu • Documentaires 600–700");
            case "6" -> new EmplacementLivre(zone, "haut", "Face Avant (Côté Verrière)", true,
                    "👁️ Visible directement depuis le bureau", 4, 2, "Rayon 2 (Albums A–T)",
                    0.38, "Tiers gauche • Albums illustrés");
            case "8" -> new EmplacementLivre(zone, "droite", "Face Droite (Côté Tapis)", false,
                    "🔄 Côté Tapis bleu / Fenêtres (Contourner la biblio)", 4, 2, "Rayon 2 (Sciences & Nature)",
                    0.50, "Au milieu • Dewey 567 Dinosaures");
            case "9" -> new EmplacementLivre(zone, "haut", "Bac bois sous fenêtres", false,
                    "🔄 Sous les grandes fenêtres (fond de salle)", 1, 0, "Compartiments bas CP/CE1",
                    0.30, "Bac gauche • Premières lectures CP");
            case "11" -> new EmplacementLivre(zone, "droite", "Face Droite (Côté Bac 10)", false,
                    "🔄 Face tournée vers le bac 10", 4, 2, "Rayon 2 (Nouveautés)",
                    0.50, "Au milieu • Nouveautés");
            default -> new EmplacementLivre(zone, "bac", zone.getNomCourt(), true,
                    "👁️ Zone centrale accessible depuis le bureau", 1, 0, "Bac principal",
                    0.50, "Au centre du bac");
        };
    }

    private static double mapCharToRatio(char ch, char minChar, char maxChar) {
        char up = Character.toUpperCase(ch);
        if (up <= minChar) return 0.16;
        if (up >= maxChar) return 0.84;
        return 0.16 + ((double) (up - minChar) / Math.max(1, maxChar - minChar)) * 0.68;
    }
}

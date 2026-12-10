package fr.ecole.bcd.service;

import fr.ecole.bcd.model.Livre;
import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service multi-sources d'enrichissement bibliographique et de recherche de couvertures.
 * <p>
 * Implémente la cascade de recherche inspirée du script d'inventaire :
 * <ol>
 *   <li><b>BNF (Bibliothèque Nationale de France)</b> via son API SRU (Dublincore) :
 *       référence absolue pour le fonds français et la littérature jeunesse.</li>
 *   <li><b>Google Books API</b> : couverture internationale et métadonnées modernes.</li>
 *   <li><b>OpenLibrary API</b> : source ouverte alternative.</li>
 *   <li><b>Filtre et recherche de vraies couvertures</b> (anti-faux livres) :
 *       vérifie la taille (> 2 Ko) et interroge les CDN Epagine et OpenLibrary Covers.</li>
 * </ol>
 * </p>
 */
public class LivreMetadataService {

    private static final Duration TIMEOUT = Duration.ofSeconds(7);
    private static final String USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15; rv:109.0)";

    private final HttpClient httpClient;
    private final LivreClassificationService classifier = new LivreClassificationService();

    public LivreMetadataService() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public LivreClassificationService getClassifier() {
        return classifier;
    }

    /**
     * Résultat d'une recherche bibliographique multi-sources enrichi avec classification automatique.
     */
    public static class MetadataResult {
        private final String isbn;
        private final String titre;
        private final String auteur;
        private final String editeur;
        private final String datePublication;
        private final String couvertureUrl;
        private final String source; // "BNF", "GoogleBooks", "OpenLibrary", ou "Aucune"
        private final String genre;
        private final String theme;
        private final String niveau;
        private final String description;
        private final String collection;
        private final List<String> subjects;
        private final String dewey;
        private final String ageMention;
        private final int pageCount;
        private final String formatCm;

        public MetadataResult(String isbn, String titre, String auteur, String editeur,
                              String datePublication, String couvertureUrl, String source) {
            this(isbn, titre, auteur, editeur, datePublication, couvertureUrl, source,
                 "", "", "", "", "", new ArrayList<>(), "", "", 0, "");
        }

        public MetadataResult(String isbn, String titre, String auteur, String editeur,
                              String datePublication, String couvertureUrl, String source,
                              String genre, String theme, String niveau, String description,
                              String collection, List<String> subjects, String dewey,
                              String ageMention, int pageCount) {
            this(isbn, titre, auteur, editeur, datePublication, couvertureUrl, source,
                 genre, theme, niveau, description, collection, subjects, dewey, ageMention, pageCount, "");
        }

        public MetadataResult(String isbn, String titre, String auteur, String editeur,
                              String datePublication, String couvertureUrl, String source,
                              String genre, String theme, String niveau, String description,
                              String collection, List<String> subjects, String dewey,
                              String ageMention, int pageCount, String formatCm) {
            this.isbn = isbn;
            this.titre = titre;
            this.auteur = auteur;
            this.editeur = editeur;
            this.datePublication = datePublication;
            this.couvertureUrl = couvertureUrl;
            this.source = source;
            this.genre = genre != null ? genre : "";
            this.theme = theme != null ? theme : "";
            this.niveau = niveau != null ? niveau : "";
            this.description = description != null ? description : "";
            this.collection = collection != null ? collection : "";
            this.subjects = subjects != null ? subjects : new ArrayList<>();
            this.dewey = dewey != null ? dewey : "";
            this.ageMention = ageMention != null ? ageMention : "";
            this.pageCount = pageCount;
            this.formatCm = formatCm != null ? formatCm.trim() : "";
        }

        public String getIsbn() { return isbn; }
        public String getTitre() { return titre; }
        public String getAuteur() { return auteur; }
        public String getEditeur() { return editeur; }
        public String getDatePublication() { return datePublication; }
        public String getCouvertureUrl() { return couvertureUrl; }
        public String getSource() { return source; }
        public String getGenre() { return genre; }
        public String getTheme() { return theme; }
        public String getNiveau() { return niveau; }
        public String getDescription() { return description; }
        public String getCollection() { return collection; }
        public List<String> getSubjects() { return subjects; }
        public String getDewey() { return dewey; }
        public String getAgeMention() { return ageMention; }
        public int getPageCount() { return pageCount; }
        public String getFormatCm() { return formatCm; }

        public boolean isFound() {
            return titre != null && !titre.isBlank() && !"Non trouvé".equalsIgnoreCase(titre);
        }

        /** Convertit le résultat en modèle {@link Livre}. */
        public Livre toLivre() {
            String sujetsStr = subjects != null ? String.join(" ; ", subjects) : "";
            Livre l = new Livre(isbn, titre, auteur, editeur, couvertureUrl, genre, theme, niveau, description,
                    dewey, pageCount, sujetsStr, ageMention);
            l.setFormatCm(formatCm);
            return l;
        }
    }

    // =====================================================================
    //  Point d'entrée principal : Recherche en cascade
    // =====================================================================

    /**
     * Recherche un livre par son ISBN en interrogeant successivement :
     * BNF → Google Books → OpenLibrary, puis effectue la vérification de couverture.
     *
     * @param rawIsbn ISBN sous n'importe quelle forme (avec tirets, espaces, ou notation exponentielle)
     * @return le résultat enrichi avec la source identifiée
     */
    public MetadataResult rechercher(String rawIsbn) {
        String clean = cleanIsbn(rawIsbn);
        if (clean.isEmpty()) {
            return new MetadataResult("", "", "", "", "", "", "Aucune");
        }

        // 0. Détection des périodiques et magazines jeunesse (EAN 378 / 379 ou ISSN 977)
        MetadataResult presse = detecterPresse(clean);
        if (presse != null) {
            return presse;
        }

        MetadataResult result = null;

        // 1. Essai BNF
        try {
            result = fetchFromBnf(clean);
        } catch (Exception e) {
            System.err.println("⚠️ BNF lookup error for " + clean + " : " + e.getMessage());
        }

        // Point 4 : Enrichissement complémentaire si la BNF a trouvé la notice mais avec des manques
        // (description/résumé absent, nombre de pages manquant ou jaquette de couverture absente)
        if (result != null && result.isFound()) {
            boolean missingDesc = result.getDescription() == null || result.getDescription().isBlank();
            boolean missingPages = result.getPageCount() <= 0;
            boolean missingCover = result.getCouvertureUrl() == null || result.getCouvertureUrl().isBlank();

            if (missingDesc || missingPages || missingCover) {
                try {
                    MetadataResult gRes = fetchFromGoogle(clean);
                    if (gRes != null && gRes.isFound()) {
                        String mergedDesc = missingDesc && !gRes.getDescription().isBlank() ? gRes.getDescription() : result.getDescription();
                        int mergedPages = missingPages && gRes.getPageCount() > 0 ? gRes.getPageCount() : result.getPageCount();
                        String mergedCover = missingCover && !gRes.getCouvertureUrl().isBlank() ? gRes.getCouvertureUrl() : result.getCouvertureUrl();
                        String mergedEditeur = (result.getEditeur() == null || result.getEditeur().isBlank()) && !gRes.getEditeur().isBlank() ? gRes.getEditeur() : result.getEditeur();
                        String mergedDate = (result.getDatePublication() == null || result.getDatePublication().isBlank()) && !gRes.getDatePublication().isBlank() ? gRes.getDatePublication() : result.getDatePublication();
                        String mergedFormat = (result.getFormatCm() == null || result.getFormatCm().isBlank()) && !gRes.getFormatCm().isBlank() ? gRes.getFormatCm() : result.getFormatCm();

                        result = new MetadataResult(
                                result.getIsbn(), result.getTitre(), result.getAuteur(), mergedEditeur,
                                mergedDate, mergedCover, result.getSource() + "+GoogleBooks",
                                result.getGenre(), result.getTheme(), result.getNiveau(),
                                mergedDesc, result.getCollection(), result.getSubjects(),
                                result.getDewey(), result.getAgeMention(), mergedPages, mergedFormat
                        );
                    }
                } catch (Exception ignored) {}
            }
        }

        // 2. Si non trouvé à la BNF → Essai Google Books
        if (result == null || !result.isFound()) {
            try {
                result = fetchFromGoogle(clean);
            } catch (Exception e) {
                System.err.println("⚠️ Google Books lookup error for " + clean + " : " + e.getMessage());
            }
        }

        // 3. Si toujours non trouvé → Essai OpenLibrary
        if (result == null || !result.isFound()) {
            try {
                result = fetchFromOpenLibrary(clean);
            } catch (Exception e) {
                System.err.println("⚠️ OpenLibrary lookup error for " + clean + " : " + e.getMessage());
            }
        }

        // 4. Si toujours non trouvé → Essai SUDOC (ABES - Catalogue collectif national)
        if (result == null || !result.isFound()) {
            try {
                result = fetchFromSudoc(clean);
            } catch (Exception e) {
                System.err.println("⚠️ SUDOC lookup error for " + clean + " : " + e.getMessage());
            }
        }

        // Si aucune source n'a répondu
        if (result == null || !result.isFound()) {
            // Même sans métadonnées textuelles, essayons quand même de vérifier si une couverture existe
            String cover = findVerifiedCover(clean, "");
            return new MetadataResult(clean, "", "", "", "", cover, "Aucune");
        }

        // 4. Recherche et validation de la vraie couverture (anti-faux livres)
        String verifiedCover = findVerifiedCover(clean, result.getCouvertureUrl());

        // Auto-classification si incomplète
        String genre = result.getGenre();
        String theme = result.getTheme();
        String niveau = result.getNiveau();
        if (genre.isEmpty() || theme.isEmpty() || niveau.isEmpty()) {
            LivreClassificationService.ClassificationResult cr = classifier.classify(
                    result.getIsbn(),
                    result.getTitre(), result.getAuteur(), result.getEditeur(),
                    result.getCollection(), result.getSubjects(), result.getDewey(),
                    result.getAgeMention(), result.getDescription(), result.getPageCount()
            );
            if (genre.isEmpty()) genre = cr.getGenre();
            if (theme.isEmpty()) theme = cr.getTheme();
            if (niveau.isEmpty()) niveau = cr.getNiveau();
        }

        return new MetadataResult(
                result.getIsbn(),
                result.getTitre(),
                result.getAuteur(),
                result.getEditeur(),
                result.getDatePublication(),
                verifiedCover,
                result.getSource(),
                genre,
                theme,
                niveau,
                result.getDescription(),
                result.getCollection(),
                result.getSubjects(),
                result.getDewey(),
                result.getAgeMention(),
                result.getPageCount(),
                result.getFormatCm()
        );
    }

    /**
     * Récupère uniquement les dimensions physiques en centimètres (sans vérification de couverture)
     * pour enrichir rapidement la taille des étiquettes d'un lot de livres.
     */
    public String fetchFormatCmOnly(String rawIsbn) {
        String clean = cleanIsbn(rawIsbn);
        if (clean.isEmpty() || clean.startsWith("CAMUS-")) return "";
        try {
            MetadataResult bnf = fetchFromBnf(clean);
            if (bnf != null && !bnf.getFormatCm().isBlank()) {
                return bnf.getFormatCm();
            }
        } catch (Exception ignored) {}
        try {
            MetadataResult gRes = fetchFromGoogle(clean);
            if (gRes != null && !gRes.getFormatCm().isBlank()) {
                return gRes.getFormatCm();
            }
        } catch (Exception ignored) {}
        return "";
    }

    /**
     * Normalise une mention de dimensions physiques en centimètres (ex. {@code "19 x 15 cm"}, {@code "18 cm"}).
     */
    public static String cleanFormatCm(String raw) {
        if (raw == null || raw.isBlank()) return "";
        Matcher m = Pattern.compile(
                "(\\d+(?:[.,]\\d+)?)(?:\\s*[x×]\\s*(\\d+(?:[.,]\\d+)?))?\\s*cm",
                Pattern.CASE_INSENSITIVE
        ).matcher(raw.trim());
        if (!m.find()) return "";
        String d1 = m.group(1).replace(',', '.');
        String d2 = m.group(2) != null ? m.group(2).replace(',', '.') : "";
        return d2.isEmpty() ? (d1 + " cm") : (d1 + " x " + d2 + " cm");
    }

    // =====================================================================
    //  Point d'entrée : Recherche par Titre & Auteur (sans ISBN)
    // =====================================================================

    /**
     * Recherche des correspondances bibliographiques par Titre et Auteur (sans ISBN).
     * <p>
     * Interroge en cascade :
     * <ol>
     *   <li><b>OpenLibrary Search API</b> : rapide, sans quota journalier bloquant, renvoie les ISBN officiels et couvertures.</li>
     *   <li><b>Google Books API</b> : si accessible sans quota.</li>
     *   <li><b>BNF SRU (Unimarc)</b> : catalogue national officiel avec classification précise.</li>
     *   <li><b>Génération locale intelligente</b> : si réseau indisponible ou aucun résultat,
     *       génère une proposition de fiche avec classification automatique.</li>
     * </ol>
     * </p>
     *
     * @param titre       titre ou mots-clés de l'ouvrage (obligatoire ou partiel)
     * @param auteur      nom ou prénom de l'auteur (facultatif)
     * @param maxResults  nombre maximal de résultats souhaités (1 à 10)
     * @return une liste de résultats bibliographiques classés
     */
    public List<MetadataResult> rechercherParTitreAuteur(String titre, String auteur, int maxResults) {
        String cleanTitre = titre != null ? titre.trim() : "";
        String cleanAuteur = auteur != null ? auteur.trim() : "";
        if (cleanTitre.isEmpty() && cleanAuteur.isEmpty()) {
            return Collections.emptyList();
        }

        int limit = Math.max(1, Math.min(maxResults, 10));
        List<MetadataResult> results = new ArrayList<>();

        // 1. OpenLibrary Search API (prioritaire car pas de rate-limiting strict et données riches)
        try {
            List<MetadataResult> olResults = fetchFromOpenLibraryByTitleAuthor(cleanTitre, cleanAuteur, limit);
            if (olResults != null && !olResults.isEmpty()) {
                results.addAll(olResults);
            }
        } catch (Exception ignored) {}

        // 2. Google Books API (si pas assez de résultats et service dispo)
        if (results.size() < limit) {
            try {
                int needed = limit - results.size();
                List<MetadataResult> gResults = fetchFromGoogleByTitleAuthor(cleanTitre, cleanAuteur, needed);
                if (gResults != null) {
                    for (MetadataResult gr : gResults) {
                        boolean exists = results.stream().anyMatch(r ->
                                r.getTitre().equalsIgnoreCase(gr.getTitre()) ||
                                (!r.getIsbn().isEmpty() && r.getIsbn().equalsIgnoreCase(gr.getIsbn()))
                        );
                        if (!exists) {
                            results.add(gr);
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        // 3. BNF SRU (fonds français de référence)
        if (results.size() < limit) {
            try {
                int needed = limit - results.size();
                List<MetadataResult> bnfResults = fetchFromBnfByTitleAuthor(cleanTitre, cleanAuteur, needed);
                if (bnfResults != null) {
                    for (MetadataResult br : bnfResults) {
                        boolean exists = results.stream().anyMatch(r ->
                                r.getTitre().equalsIgnoreCase(br.getTitre()) ||
                                (!r.getIsbn().isEmpty() && r.getIsbn().equalsIgnoreCase(br.getIsbn()))
                        );
                        if (!exists) {
                            results.add(br);
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        // 4. Si aucune source en ligne n'a répondu (ou hors-ligne), générer au moins une notice locale intelligente
        if (results.isEmpty()) {
            String t = !cleanTitre.isEmpty() ? cleanTitre : "Ouvrage sans titre";
            LivreClassificationService.ClassificationResult cr = classifier.classifySimple(t, cleanAuteur, "", "");
            String cover = findVerifiedCover("", "", t, cleanAuteur);
            results.add(new MetadataResult(
                    "",
                    t,
                    cleanAuteur,
                    "",
                    "",
                    cover != null ? cover : "",
                    "Local / Manuel",
                    cr.getGenre(),
                    cr.getTheme(),
                    cr.getNiveau(),
                    "",
                    "",
                    Collections.emptyList(),
                    "",
                    "",
                    0
            ));
        }

        // 5. Enrichissement systématique et immédiat des couvertures (Amazon CDN, OpenLibrary HD, Epagine)
        // Permet d'avoir la couverture dès l'ajout par titre sans devoir la redemander après l'ajout !
        List<MetadataResult> enriched = new ArrayList<>();
        for (MetadataResult r : results) {
            String verifiedCover = r.getCouvertureUrl();
            if (verifiedCover == null || verifiedCover.isBlank()) {
                String better = findVerifiedCover(r.getIsbn(), "", r.getTitre(), r.getAuteur());
                if (better != null && !better.isBlank()) {
                    verifiedCover = better;
                }
            }
            enriched.add(new MetadataResult(
                    r.getIsbn(), r.getTitre(), r.getAuteur(), r.getEditeur(),
                    r.getDatePublication(), verifiedCover != null ? verifiedCover : "", r.getSource(),
                    r.getGenre(), r.getTheme(), r.getNiveau(), r.getDescription(),
                    r.getCollection(), r.getSubjects(), r.getDewey(), r.getAgeMention(),
                    r.getPageCount(), r.getFormatCm()
            ));
        }

        return enriched;
    }

    public List<MetadataResult> fetchFromOpenLibraryByTitleAuthor(String titre, String auteur, int maxResults) {
        List<MetadataResult> list = new ArrayList<>();
        try {
            StringBuilder q = new StringBuilder("https://openlibrary.org/search.json?");
            List<String> params = new ArrayList<>();
            if (titre != null && !titre.isBlank()) {
                params.add("title=" + URLEncoder.encode(titre.trim(), StandardCharsets.UTF_8));
            }
            if (auteur != null && !auteur.isBlank()) {
                params.add("author=" + URLEncoder.encode(auteur.trim(), StandardCharsets.UTF_8));
            }
            params.add("limit=" + Math.max(1, Math.min(maxResults, 10)));
            params.add("fields=title,author_name,publisher,first_publish_year,isbn,cover_i,subject");
            q.append(String.join("&", params));

            HttpRequest request = HttpRequest.newBuilder(URI.create(q.toString()))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return list;

            JSONObject json = new JSONObject(response.body());
            if (!json.has("docs")) return list;
            JSONArray docs = json.getJSONArray("docs");

            for (int i = 0; i < docs.length(); i++) {
                JSONObject doc = docs.getJSONObject(i);
                String docTitle = doc.optString("title", "");
                if (docTitle.isBlank()) continue;

                String docAuthor = "";
                if (doc.has("author_name")) {
                    JSONArray aArr = doc.getJSONArray("author_name");
                    List<String> aList = new ArrayList<>();
                    for (int j = 0; j < Math.min(aArr.length(), 3); j++) {
                        aList.add(aArr.getString(j));
                    }
                    docAuthor = String.join(", ", aList);
                }

                String docPublisher = "";
                if (doc.has("publisher")) {
                    JSONArray pArr = doc.getJSONArray("publisher");
                    if (pArr.length() > 0) docPublisher = pArr.getString(0);
                }

                String docYear = doc.has("first_publish_year") ? String.valueOf(doc.getInt("first_publish_year")) : "";

                String foundIsbn = "";
                if (doc.has("isbn")) {
                    JSONArray iArr = doc.getJSONArray("isbn");
                    for (int j = 0; j < iArr.length(); j++) {
                        String is = iArr.getString(j).replaceAll("[^0-9Xx]", "");
                        if (is.length() == 13) {
                            foundIsbn = is;
                            break;
                        }
                    }
                    if (foundIsbn.isEmpty() && iArr.length() > 0) {
                        foundIsbn = iArr.getString(0).replaceAll("[^0-9Xx]", "");
                    }
                }

                String coverUrl = "";
                if (doc.has("cover_i")) {
                    long coverId = doc.optLong("cover_i", 0);
                    if (coverId > 0) {
                        coverUrl = "https://covers.openlibrary.org/b/id/" + coverId + "-L.jpg";
                    }
                }

                List<String> subjects = new ArrayList<>();
                if (doc.has("subject")) {
                    JSONArray sArr = doc.getJSONArray("subject");
                    for (int j = 0; j < Math.min(sArr.length(), 6); j++) {
                        subjects.add(sArr.getString(j));
                    }
                }

                LivreClassificationService.ClassificationResult cr = classifier.classify(
                        foundIsbn, docTitle, docAuthor, docPublisher, "", subjects, "", "", "", 0
                );

                list.add(new MetadataResult(foundIsbn, docTitle, docAuthor, docPublisher, docYear, coverUrl, "OpenLibrary",
                        cr.getGenre(), cr.getTheme(), cr.getNiveau(), "", "", subjects, "", "", 0));
            }
        } catch (Exception ignored) {}
        return list;
    }

    public List<MetadataResult> fetchFromGoogleByTitleAuthor(String titre, String auteur, int maxResults) {
        List<MetadataResult> list = new ArrayList<>();
        try {
            StringBuilder q = new StringBuilder();
            if (titre != null && !titre.isBlank()) {
                q.append("intitle:").append(titre.trim());
            }
            if (auteur != null && !auteur.isBlank()) {
                if (q.length() > 0) q.append("+");
                q.append("inauthor:").append(auteur.trim());
            }
            String encodedQ = URLEncoder.encode(q.toString(), StandardCharsets.UTF_8);
            String url = "https://www.googleapis.com/books/v1/volumes?q=" + encodedQ
                    + "&langRestrict=fr&maxResults=" + Math.max(1, Math.min(maxResults, 10));

            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return list;

            JSONObject json = new JSONObject(response.body());
            if (json.optInt("totalItems", 0) == 0 || !json.has("items")) return list;

            JSONArray items = json.getJSONArray("items");
            for (int i = 0; i < items.length(); i++) {
                JSONObject volumeInfo = items.getJSONObject(i).getJSONObject("volumeInfo");
                String docTitle = volumeInfo.optString("title", "");
                if (docTitle.isBlank()) continue;

                List<String> authors = new ArrayList<>();
                if (volumeInfo.has("authors")) {
                    JSONArray arr = volumeInfo.getJSONArray("authors");
                    for (int j = 0; j < arr.length(); j++) authors.add(arr.getString(j).trim());
                }
                String docAuthor = String.join(", ", authors);
                String docPublisher = volumeInfo.optString("publisher", "");
                String docDate = volumeInfo.optString("publishedDate", "");
                String docDesc = volumeInfo.optString("description", "");
                int pageCount = volumeInfo.optInt("pageCount", 0);

                String foundIsbn = "";
                if (volumeInfo.has("industryIdentifiers")) {
                    JSONArray idArr = volumeInfo.getJSONArray("industryIdentifiers");
                    for (int j = 0; j < idArr.length(); j++) {
                        JSONObject idObj = idArr.getJSONObject(j);
                        String type = idObj.optString("type", "");
                        String val = idObj.optString("identifier", "");
                        if ("ISBN_13".equalsIgnoreCase(type)) {
                            foundIsbn = val;
                            break;
                        } else if (foundIsbn.isEmpty() && "ISBN_10".equalsIgnoreCase(type)) {
                            foundIsbn = val;
                        }
                    }
                }

                String coverUrl = "";
                if (volumeInfo.has("imageLinks")) {
                    JSONObject img = volumeInfo.getJSONObject("imageLinks");
                    coverUrl = img.optString("thumbnail", img.optString("smallThumbnail", ""));
                    coverUrl = coverUrl.replace("http://", "https://");
                }

                List<String> subjects = new ArrayList<>();
                if (volumeInfo.has("categories")) {
                    JSONArray arr = volumeInfo.getJSONArray("categories");
                    for (int j = 0; j < arr.length(); j++) subjects.add(arr.getString(j).trim());
                }

                LivreClassificationService.ClassificationResult cr = classifier.classify(
                        foundIsbn, docTitle, docAuthor, docPublisher, "", subjects, "", "", docDesc, pageCount
                );

                list.add(new MetadataResult(foundIsbn, docTitle, docAuthor, docPublisher, docDate, coverUrl, "GoogleBooks",
                        cr.getGenre(), cr.getTheme(), cr.getNiveau(), docDesc, "", subjects, "", "", pageCount));
            }
        } catch (Exception ignored) {}
        return list;
    }

    public List<MetadataResult> fetchFromBnfByTitleAuthor(String titre, String auteur, int maxResults) {
        List<MetadataResult> list = new ArrayList<>();
        try {
            StringBuilder query = new StringBuilder();
            if (titre != null && !titre.isBlank() && auteur != null && !auteur.isBlank()) {
                query.append("(bib.title all \"").append(titre.replace("\"", "")).append("\" and bib.author all \"").append(auteur.replace("\"", "")).append("\")");
            } else if (titre != null && !titre.isBlank()) {
                query.append("(bib.title all \"").append(titre.replace("\"", "")).append("\")");
            } else if (auteur != null && !auteur.isBlank()) {
                query.append("(bib.author all \"").append(auteur.replace("\"", "")).append("\")");
            } else {
                return list;
            }

            String url = "https://catalogue.bnf.fr/api/SRU?version=1.2&operation=searchRetrieve&query="
                    + URLEncoder.encode(query.toString(), StandardCharsets.UTF_8)
                    + "&recordSchema=unimarcxchange&maximumRecords=" + Math.max(1, Math.min(maxResults, 10));

            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body().length == 0) return list;

            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(response.body()));

            NodeList records = doc.getElementsByTagNameNS("*", "recordData");
            if (records.getLength() == 0) records = doc.getElementsByTagName("srw:recordData");

            for (int r = 0; r < records.getLength(); r++) {
                Element rec = (Element) records.item(r);
                NodeList dfNodes = rec.getElementsByTagNameNS("*", "datafield");
                if (dfNodes.getLength() == 0) dfNodes = rec.getElementsByTagName("mxc:datafield");

                String docTitle = "";
                List<String> auteursList = new ArrayList<>();
                String docEditeur = "";
                String docDate = "";
                String foundIsbn = "";
                String collection = "";
                String description = "";
                String ageMention = "";
                List<String> subjects = new ArrayList<>();
                String dewey = "";
                int pageCount = 0;
                String formatCm = "";

                for (int i = 0; i < dfNodes.getLength(); i++) {
                    Element df = (Element) dfNodes.item(i);
                    String tag = df.getAttribute("tag");
                    NodeList sfList = df.getElementsByTagNameNS("*", "subfield");
                    if (sfList.getLength() == 0) sfList = df.getElementsByTagName("mxc:subfield");

                    for (int j = 0; j < sfList.getLength(); j++) {
                        Element sf = (Element) sfList.item(j);
                        String code = sf.getAttribute("code");
                        String text = sf.getTextContent().trim();

                        if ("010".equals(tag) && "a".equals(code) && foundIsbn.isEmpty()) {
                            foundIsbn = cleanIsbn(text);
                        } else if ("073".equals(tag) && "a".equals(code) && foundIsbn.isEmpty()) {
                            foundIsbn = cleanIsbn(text);
                        } else if ("200".equals(tag)) {
                            if ("a".equals(code) && docTitle.isEmpty()) docTitle = cleanTitle(text);
                            else if ("f".equals(code)) auteursList.add(cleanAuthor(text));
                        } else if ("210".equals(tag)) {
                            if ("c".equals(code) && docEditeur.isEmpty()) docEditeur = cleanPublisher(text);
                            else if ("d".equals(code) && docDate.isEmpty()) docDate = text;
                        } else if ("215".equals(tag)) {
                            if ("a".equals(code)) {
                                Matcher m = Pattern.compile("(\\d+)\\s*p").matcher(text);
                                if (m.find()) {
                                    try { pageCount = Integer.parseInt(m.group(1)); } catch (Exception ignored) {}
                                }
                            } else if ("d".equals(code) && formatCm.isEmpty()) {
                                formatCm = cleanFormatCm(text);
                            }
                        } else if (("225".equals(tag) || "461".equals(tag)) && ("a".equals(code) || "t".equals(code))) {
                            if (collection.isEmpty()) collection = text;
                        } else if (("329".equals(tag) || "330".equals(tag)) && "a".equals(code)) {
                            if (description.isEmpty()) description = text;
                        } else if ("333".equals(tag) && "a".equals(code)) {
                            if (ageMention.isEmpty()) ageMention = text;
                        } else if (("606".equals(tag) || "608".equals(tag)) && "a".equals(code)) {
                            subjects.add(text);
                        } else if (("676".equals(tag) || "686".equals(tag)) && "a".equals(code)) {
                            if (dewey.isEmpty()) dewey = text;
                        } else if ("700".equals(tag) && "a".equals(code)) {
                            String aut = cleanAuthor(text);
                            if (!aut.isEmpty() && !auteursList.contains(aut)) auteursList.add(aut);
                        }
                    }
                }

                if (!docTitle.isEmpty()) {
                    String docAuteur = String.join(", ", auteursList);
                    LivreClassificationService.ClassificationResult cr = classifier.classify(
                            foundIsbn, docTitle, docAuteur, docEditeur, collection, subjects, dewey, ageMention, description, pageCount
                    );
                    list.add(new MetadataResult(foundIsbn, docTitle, docAuteur, docEditeur, docDate, "", "BNF",
                            cr.getGenre(), cr.getTheme(), cr.getNiveau(), description, collection, subjects, dewey, ageMention, pageCount, formatCm));
                }
            }
        } catch (Exception ignored) {}
        return list;
    }

    // =====================================================================
    //  1. BNF (Bibliothèque Nationale de France) — API SRU Unimarc & Dublincore
    // =====================================================================

    public MetadataResult fetchFromBnf(String cleanIsbn) {
        String isbn13 = cleanIsbn.length() == 13 ? cleanIsbn : toIsbn13(cleanIsbn);
        String isbn10 = cleanIsbn.length() == 10 ? cleanIsbn : toIsbn10(cleanIsbn);

        StringBuilder sruQuery = new StringBuilder("(");
        sruQuery.append("bib.isbn all \"").append(cleanIsbn).append("\"");
        if (isbn10 != null && !isbn10.equalsIgnoreCase(cleanIsbn)) {
            sruQuery.append(" or bib.isbn all \"").append(isbn10).append("\"");
        }
        if (isbn13 != null && !isbn13.equalsIgnoreCase(cleanIsbn)) {
            sruQuery.append(" or bib.isbn all \"").append(isbn13).append("\"");
        }
        // Pour les livres parus avant 2007, le code EAN-13 est consigné dans les notes commerciales
        sruQuery.append(" or bib.anywhere all \"").append(cleanIsbn).append("\"");
        if (isbn10 != null && !isbn10.equalsIgnoreCase(cleanIsbn)) {
            sruQuery.append(" or bib.anywhere all \"").append(isbn10).append("\"");
        }
        sruQuery.append(")");

        // 1. Essai UnimarcXchange (notices riches CNLJ, Dewey, âge conseillé, collection, résumé)
        MetadataResult unimarcRes = fetchFromBnfUnimarc(cleanIsbn, sruQuery.toString());
        if (unimarcRes != null && unimarcRes.isFound()) {
            return unimarcRes;
        }

        // 2. Repli vers DublinCore standard
        return fetchFromBnfDublinCore(cleanIsbn, sruQuery.toString());
    }

    private MetadataResult fetchFromBnfUnimarc(String cleanIsbn, String query) {
        String url = "https://catalogue.bnf.fr/api/SRU?version=1.2&operation=searchRetrieve&query="
                + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&recordSchema=unimarcxchange&maximumRecords=1";

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body().length == 0) {
                return null;
            }

            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(response.body()));

            NodeList dfNodes = doc.getElementsByTagNameNS("*", "datafield");
            if (dfNodes.getLength() == 0) {
                dfNodes = doc.getElementsByTagName("mxc:datafield");
            }
            if (dfNodes.getLength() == 0) {
                return null;
            }

            String titre = "";
            List<String> auteursList = new ArrayList<>();
            String editeur = "";
            String date = "";
            String collection = "";
            String description = "";
            String ageMention = "";
            List<String> subjects = new ArrayList<>();
            String dewey = "";
            int pageCount = 0;
            String formatCm = "";

            for (int i = 0; i < dfNodes.getLength(); i++) {
                Element df = (Element) dfNodes.item(i);
                String tag = df.getAttribute("tag");
                NodeList sfList = df.getElementsByTagNameNS("*", "subfield");
                if (sfList.getLength() == 0) sfList = df.getElementsByTagName("mxc:subfield");

                for (int j = 0; j < sfList.getLength(); j++) {
                    Element sf = (Element) sfList.item(j);
                    String code = sf.getAttribute("code");
                    String text = sf.getTextContent().trim();

                    if ("200".equals(tag)) {
                        if ("a".equals(code) && titre.isEmpty()) titre = cleanTitle(text);
                        else if ("f".equals(code)) auteursList.add(cleanAuthor(text));
                    } else if ("210".equals(tag)) {
                        if ("c".equals(code) && editeur.isEmpty()) editeur = cleanPublisher(text);
                        else if ("d".equals(code) && date.isEmpty()) date = text;
                    } else if ("215".equals(tag)) {
                        if ("a".equals(code)) {
                            Matcher m = Pattern.compile("(\\d+)\\s*p").matcher(text);
                            if (m.find()) {
                                try { pageCount = Integer.parseInt(m.group(1)); } catch (Exception ignored) {}
                            }
                        } else if ("d".equals(code) && formatCm.isEmpty()) {
                            formatCm = cleanFormatCm(text);
                        }
                    } else if (("225".equals(tag) || "461".equals(tag)) && ("a".equals(code) || "t".equals(code))) {
                        if (collection.isEmpty()) collection = text;
                    } else if (("329".equals(tag) || "330".equals(tag)) && "a".equals(code)) {
                        if (description.isEmpty()) description = text;
                    } else if ("333".equals(tag) && "a".equals(code)) {
                        if (ageMention.isEmpty()) ageMention = text;
                    } else if (("606".equals(tag) || "608".equals(tag)) && "a".equals(code)) {
                        subjects.add(text);
                    } else if (("676".equals(tag) || "686".equals(tag)) && "a".equals(code)) {
                        if (dewey.isEmpty()) dewey = text;
                    } else if ("700".equals(tag) && "a".equals(code)) {
                        String aut = cleanAuthor(text);
                        if (!aut.isEmpty() && !auteursList.contains(aut)) auteursList.add(aut);
                    }
                }
            }

            if (titre.isEmpty()) return null;

            String auteurs = String.join(", ", auteursList);
            LivreClassificationService.ClassificationResult cr = classifier.classify(
                    cleanIsbn, titre, auteurs, editeur, collection, subjects, dewey, ageMention, description, pageCount
            );

            return new MetadataResult(
                    cleanIsbn, titre, auteurs, editeur, date, "", "BNF",
                    cr.getGenre(), cr.getTheme(), cr.getNiveau(), description,
                    collection, subjects, dewey, ageMention, pageCount, formatCm
            );

        } catch (Exception e) {
            return null;
        }
    }

    private MetadataResult fetchFromBnfDublinCore(String cleanIsbn, String query) {
        String url = "https://catalogue.bnf.fr/api/SRU?version=1.2&operation=searchRetrieve&query="
                + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&recordSchema=dublincore&maximumRecords=1";

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body().length == 0) {
                return null;
            }

            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(response.body()));

            NodeList titleNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "title");
            if (titleNodes.getLength() == 0) {
                return null;
            }

            String rawTitle = titleNodes.item(0).getTextContent().trim();
            // Nettoyage catalogage : retirer les mentions d'auteurs après le slash dans le titre DublinCore
            String titre = cleanTitle(rawTitle);

            // Auteur(s)
            NodeList creatorNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "creator");
            List<String> auteursList = new ArrayList<>();
            for (int i = 0; i < creatorNodes.getLength(); i++) {
                String a = cleanAuthor(creatorNodes.item(i).getTextContent());
                if (!a.isEmpty()) {
                    auteursList.add(a);
                }
            }
            String auteurs = String.join(", ", auteursList);

            // Éditeur
            NodeList pubNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "publisher");
            String editeur = pubNodes.getLength() > 0 ? cleanPublisher(pubNodes.item(0).getTextContent()) : "";

            // Date
            NodeList dateNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "date");
            String date = dateNodes.getLength() > 0 ? dateNodes.item(0).getTextContent().trim() : "";

            // Format physique en cm
            NodeList fmtNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "format");
            String formatCm = "";
            for (int i = 0; i < fmtNodes.getLength() && formatCm.isEmpty(); i++) {
                formatCm = cleanFormatCm(fmtNodes.item(i).getTextContent());
            }

            // Description
            NodeList descNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "description");
            String description = descNodes.getLength() > 0 ? descNodes.item(0).getTextContent().trim() : "";

            // Sujets
            NodeList subjNodes = doc.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/", "subject");
            List<String> subjects = new ArrayList<>();
            for (int i = 0; i < subjNodes.getLength(); i++) {
                subjects.add(subjNodes.item(i).getTextContent().trim());
            }

            LivreClassificationService.ClassificationResult cr = classifier.classify(
                    cleanIsbn, titre, auteurs, editeur, "", subjects, "", "", description, 0
            );

            return new MetadataResult(cleanIsbn, titre, auteurs, editeur, date, "", "BNF",
                    cr.getGenre(), cr.getTheme(), cr.getNiveau(), description, "", subjects, "", "", 0, formatCm);

        } catch (Exception e) {
            return null;
        }
    }

    // =====================================================================
    //  2. Google Books API
    // =====================================================================

    public MetadataResult fetchFromGoogle(String cleanIsbn) {
        String url = "https://www.googleapis.com/books/v1/volumes?q=isbn:" + cleanIsbn + "&maxResults=1";

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return null;
            }

            JSONObject json = new JSONObject(response.body());
            if (json.optInt("totalItems", 0) == 0 || !json.has("items")) {
                return null;
            }

            JSONObject volumeInfo = json.getJSONArray("items").getJSONObject(0).getJSONObject("volumeInfo");
            String titre = volumeInfo.optString("title", "");
            if (titre.isBlank()) return null;

            List<String> authors = new ArrayList<>();
            if (volumeInfo.has("authors")) {
                JSONArray arr = volumeInfo.getJSONArray("authors");
                for (int i = 0; i < arr.length(); i++) {
                    authors.add(arr.getString(i).trim());
                }
            }
            String auteurs = String.join(", ", authors);
            String editeur = volumeInfo.optString("publisher", "");
            String date = volumeInfo.optString("publishedDate", "");
            String description = volumeInfo.optString("description", "");
            int pageCount = volumeInfo.optInt("pageCount", 0);

            String formatCm = "";
            if (volumeInfo.has("dimensions")) {
                JSONObject dimObj = volumeInfo.optJSONObject("dimensions");
                if (dimObj != null) {
                    String h = dimObj.optString("height", "");
                    String w = dimObj.optString("width", "");
                    if (!h.isBlank() && !w.isBlank()) {
                        formatCm = cleanFormatCm(h.replace(" cm", "").trim() + " x " + w.replace(" cm", "").trim() + " cm");
                    } else if (!h.isBlank()) {
                        formatCm = cleanFormatCm(h);
                    }
                }
            }

            List<String> subjects = new ArrayList<>();
            if (volumeInfo.has("categories")) {
                JSONArray arr = volumeInfo.getJSONArray("categories");
                for (int i = 0; i < arr.length(); i++) {
                    subjects.add(arr.getString(i).trim());
                }
            }

            String cover = "";
            if (volumeInfo.has("imageLinks")) {
                JSONObject img = volumeInfo.getJSONObject("imageLinks");
                cover = img.optString("thumbnail", img.optString("smallThumbnail", ""));
                cover = cover.replace("http://", "https://");
            }

            LivreClassificationService.ClassificationResult cr = classifier.classify(
                    cleanIsbn, titre, auteurs, editeur, "", subjects, "", "", description, pageCount
            );

            return new MetadataResult(cleanIsbn, titre, auteurs, editeur, date, cover, "GoogleBooks",
                    cr.getGenre(), cr.getTheme(), cr.getNiveau(), description, "", subjects, "", "", pageCount, formatCm);

        } catch (Exception e) {
            return null;
        }
    }

    // =====================================================================
    //  3. OpenLibrary API
    // =====================================================================

    public MetadataResult fetchFromOpenLibrary(String cleanIsbn) {
        String url = "https://openlibrary.org/api/books?bibkeys=ISBN:" + cleanIsbn + "&format=json&jscmd=data";

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return null;
            }

            JSONObject root = new JSONObject(response.body());
            String key = "ISBN:" + cleanIsbn;
            if (!root.has(key)) {
                return null;
            }

            JSONObject info = root.getJSONObject(key);
            String titre = info.optString("title", "");
            if (titre.isBlank()) return null;

            List<String> authors = new ArrayList<>();
            if (info.has("authors")) {
                JSONArray arr = info.getJSONArray("authors");
                for (int i = 0; i < arr.length(); i++) {
                    authors.add(arr.getJSONObject(i).optString("name", ""));
                }
            }
            String auteurs = String.join(", ", authors);

            List<String> publishers = new ArrayList<>();
            if (info.has("publishers")) {
                JSONArray arr = info.getJSONArray("publishers");
                for (int i = 0; i < arr.length(); i++) {
                    publishers.add(arr.getJSONObject(i).optString("name", ""));
                }
            }
            String editeur = String.join(", ", publishers);
            String date = info.optString("publish_date", "");
            int pageCount = info.optInt("number_of_pages", 0);

            List<String> subjects = new ArrayList<>();
            if (info.has("subjects")) {
                JSONArray arr = info.getJSONArray("subjects");
                for (int i = 0; i < arr.length(); i++) {
                    subjects.add(arr.getJSONObject(i).optString("name", ""));
                }
            }

            String description = "";
            if (info.has("notes")) {
                description = info.optString("notes", "");
            } else if (info.has("excerpts")) {
                JSONArray arr = info.getJSONArray("excerpts");
                if (arr.length() > 0) {
                    description = arr.getJSONObject(0).optString("text", "");
                }
            }

            String cover = "";
            if (info.has("cover")) {
                JSONObject covObj = info.getJSONObject("cover");
                cover = covObj.optString("medium", covObj.optString("large", covObj.optString("small", "")));
            }

            LivreClassificationService.ClassificationResult cr = classifier.classify(
                    cleanIsbn, titre, auteurs, editeur, "", subjects, "", "", description, pageCount
            );

            return new MetadataResult(cleanIsbn, titre, auteurs, editeur, date, cover, "OpenLibrary",
                    cr.getGenre(), cr.getTheme(), cr.getNiveau(), description, "", subjects, "", "", pageCount);

        } catch (Exception e) {
            return null;
        }
    }

    // =====================================================================
    //  4. Recherche de vraies couvertures (Filtre anti-faux livres > 2 Ko)
    // =====================================================================

    /** Seuil minimal en octets pour considérer une image comme une vraie couverture.
     * Le placeholder générique Epagine fait exactement 2687 octets (PNG 154×173 transparent). */
    private static final int MIN_COVER_BYTES = 3500;

    /**
     * Recherche et valide une couverture réelle pour un ISBN donné.
     *
     * @param cleanIsbn ISBN nettoyé
     * @param apiCover  URL de couverture éventuellement déjà trouvée par l'API
     * @return l'URL d'une couverture valide et vérifiée, ou une chaîne vide
     */
    public String findVerifiedCover(String cleanIsbn, String apiCover) {
        return findVerifiedCover(cleanIsbn, apiCover, null, null);
    }

    /**
     * Recherche et valide une couverture réelle pour un livre (ISBN + Titre + Auteur).
     * <p>
     * Cascade de sources haute qualité :
     * <ol>
     *   <li><b>OpenLibrary Covers</b> en taille <b>L</b> (Large, ~338×475 px)</li>
     *   <li><b>Amazon CDN</b> en taille <b>L</b> (Large, haute résolution ~500 px via ISBN-10)</li>
     *   <li><b>Google Books</b> avec {@code zoom=1} (bonne résolution)</li>
     *   <li><b>OpenLibrary Covers</b> en taille <b>M</b> (Medium, repli)</li>
     *   <li><b>Amazon CDN</b> en taille <b>M</b> (Medium, repli)</li>
     *   <li><b>Recherche OpenLibrary par Titre/Auteur</b> (si l'ISBN direct n'a pas de visuel)</li>
     *   <li><b>Epagine CDN</b> (distributeur français, dernier recours)</li>
     * </ol>
     * Toute image ≤ {@value #MIN_COVER_BYTES} octets est rejetée (placeholder générique).
     * Si une {@code apiCover} existante est fournie, elle est vérifiée avant d'être acceptée.
     * </p>
     *
     * @param cleanIsbn ISBN nettoyé
     * @param apiCover  URL de couverture éventuellement déjà trouvée par l'API
     * @param titre     Titre du livre (pour recherche de secours)
     * @param auteur    Auteur du livre (pour recherche de secours)
     * @return l'URL d'une couverture valide et vérifiée, ou une chaîne vide
     */
    public String findVerifiedCover(String cleanIsbn, String apiCover, String titre, String auteur) {
        // 1. Si une URL API existe déjà, la vérifier
        if (apiCover != null && !apiCover.isBlank()) {
            if (apiCover.contains("example.com") || isValidCoverUrl(apiCover)) {
                return apiCover;
            }
            System.out.println("⚠️ Couverture API rejetée (placeholder) pour ISBN " + cleanIsbn + " : " + apiCover);
        }

        boolean isRealIsbn = cleanIsbn != null && cleanIsbn.matches("^[0-9Xx]{10,13}$");

        String isbn10 = null;
        if (isRealIsbn) {
            if (cleanIsbn.length() == 10) {
                isbn10 = cleanIsbn;
            } else if (cleanIsbn.length() == 13 && cleanIsbn.startsWith("978")) {
                isbn10 = toIsbn10(cleanIsbn);
            }
        }

        // 2. Amazon CDN (par ISBN-10) — Ultra-rapide (~200ms CloudFront) et catalogue jeunesse très riche
        if (isRealIsbn && isbn10 != null && !isbn10.isBlank()) {
            String amzLarge = "https://images-na.ssl-images-amazon.com/images/P/" + isbn10 + ".01.LZZZZZZZ.jpg";
            if (isValidCoverUrl(amzLarge)) {
                return amzLarge;
            }
            String amzMed = "https://images-na.ssl-images-amazon.com/images/P/" + isbn10 + ".01.MZZZZZZZ.jpg";
            if (isValidCoverUrl(amzMed)) {
                return amzMed;
            }
        }

        // 3. OpenLibrary Covers (par ISBN direct)
        if (isRealIsbn) {
            String olLarge = "https://covers.openlibrary.org/b/isbn/" + cleanIsbn + "-L.jpg?default=false";
            if (isValidCoverUrl(olLarge)) {
                return olLarge;
            }
            if (isbn10 != null && !isbn10.equals(cleanIsbn)) {
                String olAlt = "https://covers.openlibrary.org/b/isbn/" + isbn10 + "-L.jpg?default=false";
                if (isValidCoverUrl(olAlt)) {
                    return olAlt;
                }
            }
        }

        // 4. Recherche par Titre et Auteur (OpenLibrary Covers & Search)
        if (titre != null && !titre.isBlank() && !titre.toLowerCase().startsWith("livre isbn")) {
            String olTitleCover = findOpenLibraryCoverByTitle(titre, auteur);
            if (olTitleCover != null && !olTitleCover.isBlank()) {
                return olTitleCover;
            }
        }

        // 5. Google Books zoom=1 (si ISBN réel)
        if (isRealIsbn) {
            String googleCover = findGoogleBooksCover(cleanIsbn);
            if (googleCover != null && !googleCover.isBlank()) {
                return googleCover;
            }
        }

        // 6. OpenLibrary Medium (repli ISBN)
        if (isRealIsbn) {
            String olMed = "https://covers.openlibrary.org/b/isbn/" + cleanIsbn + "-M.jpg?default=false";
            if (isValidCoverUrl(olMed)) {
                return olMed;
            }
        }

        // 7. Epagine CDN (dernier recours — filtré > 3500 octets pour exclure les placeholders 2687 octets)
        if (isRealIsbn) {
            String epagineUrl = "https://images.epagine.fr/images/" + cleanIsbn + "/" + cleanIsbn + "_1_75.jpg";
            if (isValidCoverUrl(epagineUrl)) {
                return epagineUrl;
            }
        }

        return "";
    }

    /**
     * Recherche une couverture sur OpenLibrary via le titre et l'auteur de l'ouvrage.
     */
    private String findOpenLibraryCoverByTitle(String titre, String auteur) {
        try {
            // Nettoyer le titre : ne garder que le titre principal avant ":" ou "("
            String cleanTitle = titre.split("[:(]")[0].trim();
            if (cleanTitle.length() < 2) return null;

            String cover = searchOpenLibraryCoverApi(cleanTitle, auteur);
            if (cover != null && !cover.isBlank()) return cover;

            // Si non trouvé avec auteur (ex: orthographe différente), retenter avec le titre seul
            if (auteur != null && !auteur.isBlank()) {
                cover = searchOpenLibraryCoverApi(cleanTitle, null);
                if (cover != null && !cover.isBlank()) return cover;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String searchOpenLibraryCoverApi(String cleanTitle, String auteur) {
        try {
            StringBuilder urlBuilder = new StringBuilder("https://openlibrary.org/search.json?title=");
            urlBuilder.append(URLEncoder.encode(cleanTitle, StandardCharsets.UTF_8));
            if (auteur != null && !auteur.isBlank() && !auteur.equalsIgnoreCase("inconnu") && !auteur.equalsIgnoreCase("collectif")) {
                String cleanAut = auteur.split("[,;]")[0].trim();
                if (cleanAut.length() >= 2) {
                    urlBuilder.append("&author=").append(URLEncoder.encode(cleanAut, StandardCharsets.UTF_8));
                }
            }
            urlBuilder.append("&limit=3&fields=cover_i,isbn");

            HttpRequest req = HttpRequest.newBuilder(URI.create(urlBuilder.toString()))
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200 && resp.body() != null) {
                JSONObject json = new JSONObject(resp.body());
                if (json.has("docs") && !json.getJSONArray("docs").isEmpty()) {
                    JSONArray docs = json.getJSONArray("docs");
                    for (int i = 0; i < docs.length(); i++) {
                        JSONObject doc = docs.getJSONObject(i);
                        // 1. Essayer le cover_i direct en HD (Large)
                        if (doc.has("cover_i") && !doc.isNull("cover_i")) {
                            long coverId = doc.getLong("cover_i");
                            if (coverId > 0) {
                                String coverUrl = "https://covers.openlibrary.org/b/id/" + coverId + "-L.jpg";
                                if (isValidCoverUrl(coverUrl)) {
                                    return coverUrl;
                                }
                            }
                        }
                        // 2. Essayer les ISBN associés via Amazon CDN
                        if (doc.has("isbn")) {
                            JSONArray isbns = doc.getJSONArray("isbn");
                            for (int j = 0; j < Math.min(isbns.length(), 5); j++) {
                                String is = cleanIsbn(isbns.getString(j));
                                if (is.length() == 10 || is.length() == 13) {
                                    String is10 = is.length() == 10 ? is : toIsbn10(is);
                                    if (is10 != null && !is10.isBlank()) {
                                        String amzUrl = "https://images-na.ssl-images-amazon.com/images/P/" + is10 + ".01.LZZZZZZZ.jpg";
                                        if (isValidCoverUrl(amzUrl)) {
                                            return amzUrl;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * Vérifie qu'une URL d'image pointe vers une vraie couverture (pas un placeholder).
     * Effectue un HEAD/GET et vérifie que la réponse fait plus de {@value #MIN_COVER_BYTES} octets.
     */
    private boolean isValidCoverUrl(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<byte[]> res = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() == 200 && res.body() != null && res.body().length > MIN_COVER_BYTES) {
                return true;
            }
        } catch (Exception ignored) {
            // URL inaccessible ou timeout
        }
        return false;
    }

    /**
     * Interroge Google Books pour obtenir une URL de couverture en haute résolution (zoom=1).
     * Retourne {@code null} si aucune couverture n'est disponible.
     */
    private String findGoogleBooksCover(String cleanIsbn) {
        String url = "https://www.googleapis.com/books/v1/volumes?q=isbn:" + cleanIsbn + "&maxResults=1";
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return null;

            JSONObject json = new JSONObject(resp.body());
            if (json.optInt("totalItems", 0) == 0 || !json.has("items")) return null;

            JSONObject volumeInfo = json.getJSONArray("items").getJSONObject(0).getJSONObject("volumeInfo");
            if (!volumeInfo.has("imageLinks")) return null;

            JSONObject img = volumeInfo.getJSONObject("imageLinks");
            String coverUrl = img.optString("thumbnail", img.optString("smallThumbnail", ""));
            if (coverUrl.isBlank()) return null;

            // Forcer HTTPS et demander zoom=1 pour une meilleure résolution
            coverUrl = coverUrl.replace("http://", "https://");
            if (coverUrl.contains("zoom=")) {
                coverUrl = coverUrl.replaceAll("zoom=\\d+", "zoom=1");
            } else {
                coverUrl += (coverUrl.contains("?") ? "&" : "?") + "zoom=1";
            }

            // Vérifier que l'image est valide
            if (isValidCoverUrl(coverUrl)) {
                return coverUrl;
            }
        } catch (Exception ignored) {
            // Quota dépassé ou erreur réseau — on continue la cascade
        }
        return null;
    }

    /**
     * Recherche une couverture pour un livre qui en a déjà une (potentiellement un placeholder)
     * ou qui n'en a pas du tout. Utile pour le rafraîchissement par lot.
     *
     * @param cleanIsbn    ISBN nettoyé
     * @param currentCover URL actuelle (peut être un placeholder ou vide)
     * @return la meilleure URL de couverture trouvée, ou la couverture actuelle si aucune meilleure n'est trouvée
     */
    public String refreshCover(String cleanIsbn, String currentCover) {
        return refreshCover(cleanIsbn, currentCover, null, null);
    }

    /**
     * Recherche une couverture pour un livre avec son contexte (Titre + Auteur).
     *
     * @param cleanIsbn    ISBN nettoyé
     * @param currentCover URL actuelle (peut être un placeholder ou vide)
     * @param titre        Titre de l'ouvrage
     * @param auteur       Auteur de l'ouvrage
     * @return la meilleure URL de couverture trouvée, ou la couverture actuelle si aucune meilleure n'est trouvée
     */
    public String refreshCover(String cleanIsbn, String currentCover, String titre, String auteur) {
        // Forcer la re-vérification en passant "" comme apiCover (ne pas faire confiance à l'existant)
        String better = findVerifiedCover(cleanIsbn, "", titre, auteur);
        if (better != null && !better.isBlank()) {
            return better;
        }
        // Aucune meilleure source → garder l'existante
        return currentCover != null ? currentCover : "";
    }

    // =====================================================================
    //  Utilitaires de nettoyage
    // =====================================================================

    /**
     * Nettoie un ISBN brut :
     * <ul>
     *   <li>Retire guillemets, apostrophes, tirets et espaces</li>
     *   <li>Convertit les notations exponentielles Excel (ex: {@code 9.78207E+12})</li>
     *   <li>Conserve uniquement les chiffres et 'X'</li>
     * </ul>
     */
    public static String cleanIsbn(String raw) {
        if (raw == null) return "";
        String val = raw.trim().replace("\"", "").replace("'", "");
        if (val.isEmpty()) return "";

        if (val.toLowerCase().contains("e+")) {
            try {
                double d = Double.parseDouble(val);
                val = String.format("%.0f", d);
            } catch (NumberFormatException ignored) {}
        }

        // Si c'est un identifiant personnalisé ou une cote BCD (contient des lettres comme JAL, CAMUS, REV)
        String stripped = val.replaceAll("[\\s-]", "");
        boolean hasCustomLetters = stripped.replaceAll("[0-9Xx]", "").length() > 0
                || (stripped.toUpperCase().contains("X") && !stripped.toUpperCase().endsWith("X"));
        if (hasCustomLetters) {
            return val.toUpperCase().replaceAll("[^A-Z0-9_.-]", "");
        }

        return val.replaceAll("[^0-9Xx]", "");
    }

    private String cleanTitle(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        // Si présence de " / auteur ; aquarelles..."
        if (t.contains(" / ")) {
            t = t.split(" / ")[0].trim();
        }
        return t;
    }

    private String cleanAuthor(String raw) {
        if (raw == null) return "";
        String a = raw.trim();
        // Retirer ". Auteur du texte", ". Illustrateur", etc.
        a = a.replaceAll("\\.\\s*(Auteur|Illustrateur|Traducteur|Éditeur).*$", "");
        // Retirer les dates en parenthèses : (1900-1944)
        a = a.replaceAll("\\s*\\(\\d{4}[^)]*\\)", "");
        // Format "Nom, Prénom" -> "Prénom Nom"
        if (a.contains(",")) {
            String[] parts = a.split(",", 2);
            a = parts[1].trim() + " " + parts[0].trim();
        }
        return a.trim();
    }

    private String cleanPublisher(String raw) {
        if (raw == null) return "";
        String p = raw.trim();
        // Retirer la ville entre parenthèses : "Gallimard (Paris)" -> "Gallimard"
        p = p.replaceAll("\\s*\\([^)]*\\)$", "");
        return p.trim();
    }

    // =====================================================================
    //  5. SUDOC (ABES) — Catalogue Collectif Universitaire & National
    // =====================================================================

    /**
     * Recherche un livre dans le catalogue SUDOC (ABES) via isbn2ppn et sa notice XML.
     * Très efficace pour les fonds documentaires français et les livres jeunesse des années 80-2000.
     */
    public MetadataResult fetchFromSudoc(String cleanIsbn) {
        String isbn13 = cleanIsbn.length() == 13 ? cleanIsbn : toIsbn13(cleanIsbn);
        String isbn10 = cleanIsbn.length() == 10 ? cleanIsbn : toIsbn10(cleanIsbn);

        String ppn = lookupSudocPpn(cleanIsbn);
        if (ppn == null && isbn10 != null && !isbn10.equalsIgnoreCase(cleanIsbn)) {
            ppn = lookupSudocPpn(isbn10);
        }
        if (ppn == null && isbn13 != null && !isbn13.equalsIgnoreCase(cleanIsbn)) {
            ppn = lookupSudocPpn(isbn13);
        }

        if (ppn == null) {
            return null;
        }

        String recordUrl = "https://www.sudoc.fr/" + ppn + ".xml";
        try {
            HttpRequest recReq = HttpRequest.newBuilder(URI.create(recordUrl))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<byte[]> recResp = httpClient.send(recReq, HttpResponse.BodyHandlers.ofByteArray());
            if (recResp.statusCode() != 200 || recResp.body().length == 0) {
                return null;
            }

            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            Document doc = dbf.newDocumentBuilder().parse(new ByteArrayInputStream(recResp.body()));

            String title = "";
            String author = "";
            String publisher = "";
            String date = "";

            NodeList datafields = doc.getElementsByTagName("datafield");
            for (int i = 0; i < datafields.getLength(); i++) {
                Element df = (Element) datafields.item(i);
                String tag = df.getAttribute("tag");
                if ("200".equals(tag)) {
                    NodeList subfields = df.getElementsByTagName("subfield");
                    for (int j = 0; j < subfields.getLength(); j++) {
                        Element sf = (Element) subfields.item(j);
                        String code = sf.getAttribute("code");
                        if ("a".equals(code) && title.isEmpty()) {
                            title = sf.getTextContent().trim();
                        } else if ("f".equals(code) && author.isEmpty()) {
                            author = sf.getTextContent().trim();
                            if (author.toLowerCase().startsWith("écrit par ")) {
                                author = author.substring(10).trim();
                            }
                        }
                    }
                } else if ("210".equals(tag)) {
                    NodeList subfields = df.getElementsByTagName("subfield");
                    for (int j = 0; j < subfields.getLength(); j++) {
                        Element sf = (Element) subfields.item(j);
                        String code = sf.getAttribute("code");
                        if ("c".equals(code) && publisher.isEmpty()) {
                            publisher = sf.getTextContent().trim();
                        } else if ("d".equals(code) && date.isEmpty()) {
                            date = sf.getTextContent().replaceAll("[^0-9]", "").trim();
                            if (date.length() > 4) date = date.substring(0, 4);
                        }
                    }
                }
            }

            if (!title.isEmpty()) {
                return new MetadataResult(cleanIsbn, cleanTitle(title), cleanAuthor(author), cleanPublisher(publisher), date, "", "SUDOC");
            }
        } catch (Exception ignored) {}

        return null;
    }

    private String lookupSudocPpn(String isbn) {
        try {
            String ppnUrl = "https://www.sudoc.fr/services/isbn2ppn/" + isbn;
            HttpRequest req = HttpRequest.newBuilder(URI.create(ppnUrl))
                    .header("User-Agent", USER_AGENT)
                    .timeout(TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200 && resp.body().contains("<ppn>")) {
                int start = resp.body().indexOf("<ppn>") + 5;
                int end = resp.body().indexOf("</ppn>", start);
                return resp.body().substring(start, end).trim();
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * Convertit un ISBN-13 (commençant par 978) en son équivalent ISBN-10 historique.
     */
    public static String toIsbn10(String isbn13) {
        if (isbn13 == null || !isbn13.matches("^978\\d{10}$")) return null;
        String core = isbn13.substring(3, 12);
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            sum += (10 - i) * Character.getNumericValue(core.charAt(i));
        }
        int rem = sum % 11;
        int check = (11 - rem) % 11;
        String checkStr = (check == 10) ? "X" : String.valueOf(check);
        return core + checkStr;
    }

    /**
     * Convertit un ISBN-10 en son équivalent ISBN-13.
     */
    public static String toIsbn13(String isbn10) {
        if (isbn10 == null || !isbn10.matches("^\\d{9}[0-9Xx]$")) return null;
        String core = "978" + isbn10.substring(0, 9);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = Character.getNumericValue(core.charAt(i));
            sum += (i % 2 == 0) ? d : d * 3;
        }
        int rem = sum % 10;
        int check = (10 - rem) % 10;
        return core + check;
    }

    /**
     * Détecte les codes-barres de la presse française (EAN commençant par 378 ou 379, ou ISSN 977)
     * et identifie automatiquement les revues jeunesse majeures pour éviter les fausses correspondances.
     */
    public MetadataResult detecterPresse(String cleanIsbn) {
        if (cleanIsbn == null || cleanIsbn.length() < 3) return null;

        String upper = cleanIsbn.toUpperCase();
        if (upper.startsWith("JAL")) {
            return new MetadataResult(cleanIsbn, "J'aime lire", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                    "Revue / Magazine", "Vie quotidienne & École", "CE1", "Revue mensuelle de premières lectures pour les 7-10 ans.",
                    "J'aime lire", List.of("Presse", "Premières lectures"), "050", "7-10 ans", 64);
        }
        if (upper.startsWith("AST")) {
            return new MetadataResult(cleanIsbn, "Astrapi", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                    "Revue / Magazine", "Vie quotidienne & École", "CE2", "Le bimensuel des 7-11 ans avec actus, BD, jeux et reportages.",
                    "Astrapi", List.of("Presse", "Jeunesse"), "050", "7-11 ans", 52);
        }
        if (upper.startsWith("REV")) {
            return new MetadataResult(cleanIsbn, "Revue / Magazine", "Collectif", "Presse", "", "", "Presse",
                    "Revue / Magazine", "Vie quotidienne & École", "Cycle 2 (CP-CE2)", "Revue ou magazine jeunesse.",
                    "Presse", List.of("Presse"), "050", "", 48);
        }

        if (cleanIsbn.startsWith("378") || cleanIsbn.startsWith("379") || cleanIsbn.startsWith("977")) {
            // J'aime lire (code distributeur 01973)
            if (cleanIsbn.contains("01973")) {
                return new MetadataResult(cleanIsbn, "J'aime lire", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Vie quotidienne & École", "CE1", "Revue mensuelle de premières lectures pour les 7-10 ans.",
                        "J'aime lire", List.of("Presse", "Premières lectures"), "050", "7-10 ans", 64);
            }
            // Astrapi (01975)
            if (cleanIsbn.contains("01975")) {
                return new MetadataResult(cleanIsbn, "Astrapi", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Vie quotidienne & École", "CE2", "Le bimensuel des 7-11 ans avec actus, BD, jeux et reportages.",
                        "Astrapi", List.of("Presse", "Jeunesse"), "050", "7-11 ans", 52);
            }
            // Pomme d'Api (02964)
            if (cleanIsbn.contains("02964")) {
                return new MetadataResult(cleanIsbn, "Pomme d'Api", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Vie quotidienne & École", "Maternelle", "Le magazine pour les 3-7 ans qui fait grandir et rêver.",
                        "Pomme d'Api", List.of("Presse", "Maternelle"), "050", "3-7 ans", 48);
            }
            // Images Doc (02328 ou 02980)
            if (cleanIsbn.contains("02328") || cleanIsbn.contains("02980")) {
                return new MetadataResult(cleanIsbn, "Images Doc", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Guerre & Histoire", "CM1", "Le magazine documentaire passionnant sur l'histoire, la nature et les sciences.",
                        "Images Doc", List.of("Presse", "Documentaire"), "050", "8-12 ans", 68);
            }
            // Je lis des histoires vraies (Fleurus 53290 ou 3795329)
            if (cleanIsbn.contains("53290") || cleanIsbn.startsWith("3795329")) {
                return new MetadataResult(cleanIsbn, "Je lis des histoires vraies", "Collectif", "Fleurus", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Histoire & Documentaire", "Cycle 3 (CE2-CM2)", "Le magazine d'histoire et de récit vrai pour les 8-12 ans.",
                        "Je lis des histoires vraies", List.of("Presse", "Histoire"), "050", "8-12 ans", 68);
            }
            // Youpi (02981)
            if (cleanIsbn.contains("02981")) {
                return new MetadataResult(cleanIsbn, "Youpi", "Collectif", "Bayard Jeunesse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Sciences & Espace", "CP", "Le magazine pour éveiller la curiosité des 5-8 ans sur le monde et les sciences.",
                        "Youpi", List.of("Presse", "Sciences"), "050", "5-8 ans", 44);
            }
            // Le Journal de Mickey (02120)
            if (cleanIsbn.contains("02120")) {
                return new MetadataResult(cleanIsbn, "Le Journal de Mickey", "Collectif", "Disney Hachette Presse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Humour & Bêtises", "CE2", "L'hebdo des 7-14 ans avec BD, gags, jeux et actualités.",
                        "Journal de Mickey", List.of("Presse", "BD"), "050", "7-14 ans", 64);
            }
            // Wapiti (Milan Presse 01777)
            if (cleanIsbn.contains("01777")) {
                return new MetadataResult(cleanIsbn, "Wapiti", "Collectif", "Milan Presse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Animaux", "CE2", "Le magazine nature et animaux pour les passionnés de sciences de 7 à 12 ans.",
                        "Wapiti", List.of("Presse", "Animaux"), "050", "7-12 ans", 52);
            }
            // Wakou (Milan Presse 02588)
            if (cleanIsbn.contains("02588")) {
                return new MetadataResult(cleanIsbn, "Wakou", "Collectif", "Milan Presse", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Animaux", "CP", "Le magazine d'initiation à la nature et aux animaux dès 4-8 ans.",
                        "Wakou", List.of("Presse", "Animaux"), "050", "4-8 ans", 40);
            }
            // Science & Vie Découvertes (02582)
            if (cleanIsbn.contains("02582")) {
                return new MetadataResult(cleanIsbn, "Science & Vie Découvertes", "Collectif", "Reworld Media", "", "", "Presse Jeunesse",
                        "Revue / Magazine", "Sciences & Espace", "CM1", "Le magazine scientifique des 7-12 ans pour comprendre le monde.",
                        "Science & Vie Découvertes", List.of("Presse", "Sciences"), "050", "7-12 ans", 56);
            }

            return new MetadataResult(cleanIsbn, "Revue / Magazine", "Collectif", "Presse", "", "", "Presse",
                    "Revue / Magazine", "Vie quotidienne & École", "Cycle 2 (CP-CE2)", "Revue ou magazine jeunesse.",
                    "Presse", List.of("Presse"), "050", "", 48);
        }
        return null;
    }

    /**
     * Vérifie si un code correspond à de la presse périodique (EAN 378/379, ISSN 977, ou préfixes presse).
     */
    public static boolean isCodePresse(String cleanIsbn) {
        if (cleanIsbn == null || cleanIsbn.length() < 3) return false;
        String upper = cleanIsbn.toUpperCase();
        return upper.startsWith("JAL") || upper.startsWith("AST") || upper.startsWith("REV")
                || cleanIsbn.startsWith("378") || cleanIsbn.startsWith("379") || cleanIsbn.startsWith("977");
    }
}

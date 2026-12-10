package fr.ecole.bcd.database;

import fr.ecole.bcd.model.Livre;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO persistant pour la file d'attente d'étiquettes issues du Studio d'ajout de livres.
 * <p>
 * Permet de scanner jusqu'à 300+ livres en plusieurs fois sans jamais perdre sa sélection
 * ni fermer accidentellement le lot, et de récupérer les livres ajoutés aujourd'hui.
 * </p>
 */
public class IntakeQueueDao {

    public record QueuedBook(Livre livre, int quantite, boolean needsLabel, String updatedAt) {}

    public IntakeQueueDao() {
    }

    /**
     * Crée la table {@code intake_label_queue} si elle n'existe pas encore.
     */
    public void ensureTable() throws SQLException {
        String sql = "CREATE TABLE IF NOT EXISTS intake_label_queue ("
                + "isbn TEXT PRIMARY KEY, "
                + "quantite INTEGER NOT NULL DEFAULT 1, "
                + "needs_label INTEGER NOT NULL DEFAULT 1, "
                + "updated_at TEXT NOT NULL DEFAULT (DATETIME('now'))"
                + ")";
        try (Statement st = DatabaseManager.getConnection().createStatement()) {
            st.execute(sql);
        }
    }

    /**
     * Enregistre ou incrémente un livre dans la file d'étiquettes à imprimer.
     */
    public void recordAdded(String isbn, int deltaQty, boolean needsLabel) throws SQLException {
        if (isbn == null || isbn.isBlank()) return;
        ensureTable();
        int safeDelta = Math.max(1, deltaQty);
        String sql = "INSERT INTO intake_label_queue (isbn, quantite, needs_label, updated_at) "
                + "VALUES (?, ?, ?, DATETIME('now')) "
                + "ON CONFLICT(isbn) DO UPDATE SET "
                + "quantite = intake_label_queue.quantite + excluded.quantite, "
                + "needs_label = MAX(intake_label_queue.needs_label, excluded.needs_label), "
                + "updated_at = DATETIME('now')";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, isbn.trim());
            ps.setInt(2, safeDelta);
            ps.setInt(3, needsLabel ? 1 : 0);
            ps.executeUpdate();
        }
    }

    /**
     * Retourne toute la file d'étiquettes jointe avec les fiches {@link Livre} SQLite,
     * du plus récemment scanné au plus ancien.
     */
    public List<QueuedBook> findAllWithLivres() throws SQLException {
        ensureTable();
        String sql = "SELECT l.isbn, l.titre, l.auteur, l.editeur, l.couverture_url, "
                + "l.genre, l.theme, l.niveau, l.description, l.dewey, l.page_count, l.sujets_api, l.age_api, l.format_cm, "
                + "q.quantite, q.needs_label, q.updated_at "
                + "FROM intake_label_queue q "
                + "JOIN livres l ON q.isbn = l.isbn "
                + "ORDER BY q.updated_at DESC, q.rowid DESC";
        List<QueuedBook> list = new ArrayList<>();
        try (Statement st = DatabaseManager.getConnection().createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                Livre l = new Livre();
                l.setIsbn(rs.getString("isbn"));
                l.setTitre(rs.getString("titre"));
                l.setAuteur(rs.getString("auteur"));
                l.setEditeur(rs.getString("editeur"));
                l.setCouvertureUrl(rs.getString("couverture_url"));
                l.setGenre(nonNull(rs.getString("genre")));
                l.setTheme(nonNull(rs.getString("theme")));
                l.setNiveau(nonNull(rs.getString("niveau")));
                l.setDescription(nonNull(rs.getString("description")));
                l.setDewey(nonNull(rs.getString("dewey")));
                l.setPageCount(rs.getInt("page_count"));
                l.setSujetsApi(nonNull(rs.getString("sujets_api")));
                l.setAgeApi(nonNull(rs.getString("age_api")));
                try {
                    l.setFormatCm(nonNull(rs.getString("format_cm")));
                } catch (SQLException ignored) {}

                int qty = Math.max(1, rs.getInt("quantite"));
                boolean needsLabel = rs.getInt("needs_label") == 1;
                String updatedAt = rs.getString("updated_at");
                list.add(new QueuedBook(l, qty, needsLabel, updatedAt));
            }
        }
        return list;
    }

    /**
     * Met à jour le nombre d'étiquettes souhaitées pour un livre (supprime de la pile si &lt;= 0).
     */
    public void updateQuantity(String isbn, int newQty) throws SQLException {
        if (isbn == null || isbn.isBlank()) return;
        ensureTable();
        if (newQty <= 0) {
            remove(isbn);
            return;
        }
        String sql = "UPDATE intake_label_queue SET quantite = ?, updated_at = DATETIME('now') WHERE isbn = ?";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setInt(1, newQty);
            ps.setString(2, isbn.trim());
            ps.executeUpdate();
        }
    }

    /**
     * Retire un livre de la file d'étiquettes sans supprimer sa fiche du catalogue.
     */
    public void remove(String isbn) throws SQLException {
        if (isbn == null || isbn.isBlank()) return;
        ensureTable();
        String sql = "DELETE FROM intake_label_queue WHERE isbn = ?";
        try (PreparedStatement ps = DatabaseManager.getConnection().prepareStatement(sql)) {
            ps.setString(1, isbn.trim());
            ps.executeUpdate();
        }
    }

    /**
     * Vide entièrement la file d'étiquettes sans modifier le catalogue.
     */
    public void clearAll() throws SQLException {
        ensureTable();
        try (Statement st = DatabaseManager.getConnection().createStatement()) {
            st.executeUpdate("DELETE FROM intake_label_queue");
        }
    }

    /**
     * Récupère automatiquement dans la pile tous les livres dont au moins un exemplaire
     * a été ajouté aujourd'hui ({@code date_ajout = DATE('now')}) et qui ne sont pas encore dans la pile.
     *
     * @return nombre de nouveaux titres ajoutés à la file
     */
    public int importAddedToday() throws SQLException {
        ensureTable();
        Connection conn = DatabaseManager.getConnection();
        String selectSql = "SELECT e.isbn, COUNT(*) AS cnt "
                + "FROM exemplaires e "
                + "JOIN livres l ON l.isbn = e.isbn "
                + "WHERE e.date_ajout = DATE('now') "
                + "  AND e.isbn NOT IN (SELECT isbn FROM intake_label_queue) "
                + "GROUP BY e.isbn "
                + "ORDER BY MAX(e.id) DESC";
        String insertSql = "INSERT INTO intake_label_queue (isbn, quantite, needs_label, updated_at) "
                + "VALUES (?, ?, ?, DATETIME('now'))";
        int added = 0;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(selectSql);
             PreparedStatement ps = conn.prepareStatement(insertSql)) {
            while (rs.next()) {
                String isbn = rs.getString("isbn");
                int cnt = Math.max(1, rs.getInt("cnt"));
                boolean needsLabel = isbn != null && isbn.startsWith("CAMUS-");
                ps.setString(1, isbn);
                ps.setInt(2, cnt);
                ps.setInt(3, needsLabel ? 1 : 0);
                ps.addBatch();
                added++;
            }
            if (added > 0) {
                ps.executeBatch();
            }
        }
        return added;
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }
}

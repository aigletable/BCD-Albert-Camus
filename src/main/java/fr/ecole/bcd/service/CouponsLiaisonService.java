package fr.ecole.bcd.service;

import fr.ecole.bcd.model.Emprunt;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Générateur de coupons A4 prêts à imprimer pour le cahier de liaison des élèves.
 * <p>
 * Regroupe les emprunts en cours par élève sous forme de coupons découpables à
 * coller dans le cahier de liaison (avec alerte claire en cas de retard).
 * </p>
 */
public class CouponsLiaisonService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public String generateCouponsHtml(String scopeLabel, List<Emprunt> emprunts) {
        Map<String, List<Emprunt>> byStudent = new LinkedHashMap<>();
        if (emprunts != null) {
            for (Emprunt emp : emprunts) {
                if (emp == null || !emp.isEnCours()) continue;
                String key = emp.getUtilisateurNumero() != null ? emp.getUtilisateurNumero() : ("U-" + emp.getId());
                byStudent.computeIfAbsent(key, k -> new ArrayList<>()).add(emp);
            }
        }

        StringBuilder cardsHtml = new StringBuilder();
        for (List<Emprunt> list : byStudent.values()) {
            Emprunt first = list.getFirst();
            String prenom = first.getUtilisateurPrenom() != null ? first.getUtilisateurPrenom().trim() : "";
            String nom = first.getUtilisateurNom() != null ? first.getUtilisateurNom().trim().toUpperCase() : "";
            String classe = first.getUtilisateurClasse() != null ? first.getUtilisateurClasse().trim() : "";
            boolean anyLate = list.stream().anyMatch(Emprunt::isEnRetard);

            StringBuilder booksHtml = new StringBuilder();
            for (Emprunt emp : list) {
                String titre = emp.getLivreTitre() != null ? emp.getLivreTitre() : ("Exemplaire #" + emp.getExemplaireId());
                String due = emp.getDateLimite() != null ? emp.getDateLimite().format(DATE_FMT) : "–";
                String badge = emp.isEnRetard()
                        ? "<span class=\"badge-late\">⚠️ En retard (" + emp.getJoursRetard() + " j)</span>"
                        : "<span class=\"badge-due\">À rendre le " + escapeHtml(due) + "</span>";
                booksHtml.append("<li><strong>")
                        .append(escapeHtml(titre))
                        .append("</strong> ")
                        .append(badge)
                        .append("</li>");
            }

            cardsHtml.append("<article class=\"coupon").append(anyLate ? " coupon-late" : "").append("\">")
                    .append("<div class=\"coupon-head\">")
                    .append("<span>📖 BCD École Albert Camus Pasteur</span>")
                    .append("<span class=\"classe-pill\">").append(escapeHtml(classe.isEmpty() ? "BCD" : classe)).append("</span>")
                    .append("</div>")
                    .append("<h2>").append(escapeHtml((prenom + " " + nom).trim())).append("</h2>")
                    .append("<p class=\"intro\">")
                    .append(anyLate
                            ? "Merci de rapporter prochainement à la BCD les livres suivants :"
                            : "Votre enfant a actuellement emprunté à la BCD :")
                    .append("</p>")
                    .append("<ul>").append(booksHtml).append("</ul>")
                    .append("<div class=\"coupon-foot\">Édité le ")
                    .append(LocalDate.now().format(DATE_FMT))
                    .append(" • Merci aux familles 🌿</div>")
                    .append("</article>");
        }

        String titleScope = (scopeLabel == null || scopeLabel.isBlank()) ? "Toute l'école" : scopeLabel.trim();

        return """
                <!DOCTYPE html>
                <html lang="fr">
                <head>
                    <meta charset="UTF-8">
                    <title>Coupons Cahier de Liaison — BCD Albert Camus</title>
                    <style>
                        @page { size: A4; margin: 11mm; }
                        * { box-sizing: border-box; }
                        body {
                            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
                            background: #F7F4ED; color: #1F1B16; margin: 0; padding: 14px;
                        }
                        .no-print {
                            display: flex; align-items: center; justify-content: space-between;
                            background: #FFFFFF; border: 1px solid #D7CEC0; border-radius: 12px;
                            padding: 10px 16px; margin-bottom: 14px;
                        }
                        .btn-print {
                            background: #1E5139; color: #FFFFFF; border: none; border-radius: 8px;
                            padding: 8px 16px; font-weight: 800; cursor: pointer; font-size: 13px;
                        }
                        .sheet-grid {
                            display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px;
                        }
                        .coupon {
                            background: #FFFFFF; border: 1.5px dashed #8C8275; border-radius: 10px;
                            padding: 10px 12px; break-inside: avoid; page-break-inside: avoid;
                        }
                        .coupon-late { border-color: #C85A32; background: #FFFCFA; }
                        .coupon-head {
                            display: flex; justify-content: space-between; align-items: center;
                            font-size: 10px; font-weight: 800; color: #665E53; margin-bottom: 4px;
                        }
                        .classe-pill {
                            background: #E7F0EC; color: #1E5139; padding: 2px 7px; border-radius: 999px;
                        }
                        h2 { font-size: 14px; margin: 2px 0 4px; color: #1F1B16; }
                        .intro { font-size: 11px; color: #665E53; margin: 0 0 6px; }
                        ul { margin: 0 0 8px; padding-left: 16px; font-size: 11.5px; line-height: 1.45; }
                        li { margin-bottom: 3px; }
                        .badge-due {
                            display: inline-block; font-size: 10px; font-weight: 700;
                            color: #1E5139; background: #E7F0EC; padding: 1px 6px; border-radius: 999px;
                        }
                        .badge-late {
                            display: inline-block; font-size: 10px; font-weight: 800;
                            color: #C85A32; background: #FCEEE8; padding: 1px 6px; border-radius: 999px;
                        }
                        .coupon-foot {
                            font-size: 9.5px; color: #665E53; border-top: 1px solid #EAE3D5; padding-top: 4px;
                        }
                        @media print {
                            body { background: #FFFFFF; padding: 0; }
                            .no-print { display: none !important; }
                        }
                    </style>
                </head>
                <body>
                    <div class="no-print">
                        <div>
                            <strong>✂️ Coupons Cahier de Liaison A4</strong> — %s (%d élève(s))
                        </div>
                        <button class="btn-print" onclick="window.print()">🖨️ Imprimer cette planche A4</button>
                    </div>
                    <div class="sheet-grid">
                        %s
                    </div>
                </body>
                </html>
                """.formatted(escapeHtml(titleScope), byStudent.size(), cardsHtml.toString());
    }

    public File exportCouponsToTempHtml(String scopeLabel, List<Emprunt> emprunts) throws IOException {
        String html = generateCouponsHtml(scopeLabel, emprunts);
        File tmp = File.createTempFile("bcd_coupons_liaison_", ".html");
        Files.writeString(tmp.toPath(), html, StandardCharsets.UTF_8);
        return tmp;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}

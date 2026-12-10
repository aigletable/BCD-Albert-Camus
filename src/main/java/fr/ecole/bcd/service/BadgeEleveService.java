package fr.ecole.bcd.service;

import fr.ecole.bcd.model.Utilisateur;
import fr.ecole.bcd.model.Utilisateur.TypeCompte;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Générateur de cartes lecteur / badges élèves &amp; enseignants au format A4
 * prêt pour l'impression, la découpe et la plastification (85,6 × 54 mm).
 * <p>
 * Chaque badge intègre un véritable code-barres vectoriel Code 39 scannable à la
 * douchette au Comptoir BCD via {@link BarcodeService#generateCode39Svg(String, int)}.
 * </p>
 */
public class BadgeEleveService {

    private static final int BADGES_PER_PAGE = 8;

    private record BadgeTheme(
            String primary,
            String lightBg,
            String accentText,
            String mascot,
            String cardTypeLabel
    ) {}

    /**
     * Génère une planche HTML A4 prête à imprimer contenant 8 badges par page.
     *
     * @param scopeLabel    libellé du périmètre (ex. "Classe CM1-A", "Lucas DUPONT")
     * @param utilisateurs  liste des élèves / enseignants à éditer
     * @return document HTML UTF-8 autonome
     */
    public String generateBadgesHtml(String scopeLabel, List<Utilisateur> utilisateurs) {
        List<Utilisateur> validUsers = new ArrayList<>();
        if (utilisateurs != null) {
            for (Utilisateur u : utilisateurs) {
                if (u != null) {
                    validUsers.add(u);
                }
            }
        }

        String safeScope = (scopeLabel == null || scopeLabel.isBlank()) ? "Toute l'école" : scopeLabel.trim();
        int totalBadges = validUsers.size();
        int pageCount = Math.max(1, (int) Math.ceil((double) totalBadges / BADGES_PER_PAGE));
        String schoolYear = currentSchoolYear();

        StringBuilder html = new StringBuilder(8192);
        html.append("<!DOCTYPE html>\n<html lang=\"fr\">\n<head>\n");
        html.append("<meta charset=\"UTF-8\">\n");
        html.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n");
        html.append("<title>Badges Lecteur BCD — ").append(escapeHtml(safeScope)).append("</title>\n");
        html.append("<style>\n");
        html.append("  @page {\n");
        html.append("    size: A4 portrait;\n");
        html.append("    margin: 0 !important;\n");
        html.append("  }\n");
        html.append("  *, *::before, *::after { box-sizing: border-box; }\n");
        html.append("  html, body {\n");
        html.append("    margin: 0;\n");
        html.append("    padding: 0;\n");
        html.append("    background: #F2EEE6;\n");
        html.append("    color: #1F1B16;\n");
        html.append("    font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;\n");
        html.append("    -webkit-print-color-adjust: exact;\n");
        html.append("    print-color-adjust: exact;\n");
        html.append("  }\n");

        // Barre d'actions écran (.no-print)
        html.append("  .no-print {\n");
        html.append("    position: sticky;\n");
        html.append("    top: 0;\n");
        html.append("    z-index: 999;\n");
        html.append("    background: #1F1B16;\n");
        html.append("    color: #FDFBF7;\n");
        html.append("    padding: 12px 22px;\n");
        html.append("    display: flex;\n");
        html.append("    flex-wrap: wrap;\n");
        html.append("    align-items: center;\n");
        html.append("    justify-content: space-between;\n");
        html.append("    gap: 12px;\n");
        html.append("    box-shadow: 0 4px 16px rgba(0,0,0,0.18);\n");
        html.append("  }\n");
        html.append("  .toolbar-meta { display: flex; flex-direction: column; gap: 2px; }\n");
        html.append("  .toolbar-title { font-size: 14px; font-weight: 800; color: #FFFFFF; }\n");
        html.append("  .toolbar-sub { font-size: 12px; color: #D7CEC0; }\n");
        html.append("  .toolbar-tip {\n");
        html.append("    background: rgba(255,255,255,0.09);\n");
        html.append("    border: 1px solid rgba(255,255,255,0.18);\n");
        html.append("    padding: 6px 11px;\n");
        html.append("    border-radius: 8px;\n");
        html.append("    font-size: 11.5px;\n");
        html.append("    color: #F7F4ED;\n");
        html.append("  }\n");
        html.append("  .toolbar-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }\n");
        html.append("  .btn-tool {\n");
        html.append("    background: #332D25;\n");
        html.append("    color: #F7F4ED;\n");
        html.append("    border: 1px solid #595045;\n");
        html.append("    padding: 8px 13px;\n");
        html.append("    border-radius: 8px;\n");
        html.append("    font-size: 12px;\n");
        html.append("    font-weight: 700;\n");
        html.append("    cursor: pointer;\n");
        html.append("  }\n");
        html.append("  .btn-tool:hover { background: #463E33; }\n");
        html.append("  .btn-print {\n");
        html.append("    background: #1E5139;\n");
        html.append("    color: #FFFFFF;\n");
        html.append("    border: none;\n");
        html.append("    padding: 9px 18px;\n");
        html.append("    border-radius: 8px;\n");
        html.append("    font-size: 13px;\n");
        html.append("    font-weight: 800;\n");
        html.append("    cursor: pointer;\n");
        html.append("    box-shadow: 0 2px 8px rgba(30,81,57,0.4);\n");
        html.append("  }\n");
        html.append("  .btn-print:hover { background: #163E2B; }\n");

        // Feuille A4 stricte
        html.append("  .sheet-page {\n");
        html.append("    width: 210mm;\n");
        html.append("    height: 296.2mm;\n");
        html.append("    max-height: 296.2mm;\n");
        html.append("    margin: 12mm auto;\n");
        html.append("    background: #FFFFFF;\n");
        html.append("    box-shadow: 0 6px 26px rgba(31, 27, 22, 0.14);\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    justify-content: center;\n");
        html.append("    overflow: hidden;\n");
        html.append("    page-break-inside: avoid;\n");
        html.append("    break-inside: avoid;\n");
        html.append("    page-break-after: always;\n");
        html.append("    break-after: page;\n");
        html.append("  }\n");
        html.append("  .sheet-page:last-of-type {\n");
        html.append("    page-break-after: auto !important;\n");
        html.append("    break-after: auto !important;\n");
        html.append("  }\n");

        // Grille 2x4 cartes plastifiables 85.6 x 54 mm
        html.append("  .badges-grid {\n");
        html.append("    display: grid;\n");
        html.append("    grid-template-columns: repeat(2, 85.6mm);\n");
        html.append("    grid-template-rows: repeat(4, 54mm);\n");
        html.append("    gap: 8mm 10mm;\n");
        html.append("    justify-content: center;\n");
        html.append("    align-content: center;\n");
        html.append("  }\n");

        html.append("  .badge-slot {\n");
        html.append("    width: 85.6mm;\n");
        html.append("    height: 54mm;\n");
        html.append("    padding: 0.8mm;\n");
        html.append("    border-radius: 4mm;\n");
        html.append("    display: flex;\n");
        html.append("    page-break-inside: avoid;\n");
        html.append("    break-inside: avoid;\n");
        html.append("  }\n");
        html.append("  .badge-slot.cut-visible { border: 0.35mm dashed #9C9183; }\n");
        html.append("  .badge-slot.cut-hidden { border: 0.35mm solid transparent; }\n");

        // Carte lecteur
        html.append("  .badge-card {\n");
        html.append("    width: 100%;\n");
        html.append("    height: 100%;\n");
        html.append("    border-radius: 3.5mm;\n");
        html.append("    border: 0.45mm solid var(--badge-primary);\n");
        html.append("    background: radial-gradient(circle at 92% 18%, var(--badge-light) 0%, #FFFDF9 56%);\n");
        html.append("    overflow: hidden;\n");
        html.append("    display: flex;\n");
        html.append("    flex-direction: column;\n");
        html.append("    justify-content: space-between;\n");
        html.append("  }\n");

        html.append("  .badge-header {\n");
        html.append("    background: var(--badge-primary);\n");
        html.append("    color: #FFFFFF;\n");
        html.append("    padding: 1.5mm 3mm;\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    justify-content: space-between;\n");
        html.append("    gap: 2mm;\n");
        html.append("  }\n");
        html.append("  .school-brand {\n");
        html.append("    font-size: 6.8pt;\n");
        html.append("    font-weight: 800;\n");
        html.append("    letter-spacing: 0.2px;\n");
        html.append("    white-space: nowrap;\n");
        html.append("    overflow: hidden;\n");
        html.append("    text-overflow: ellipsis;\n");
        html.append("  }\n");
        html.append("  .header-right {\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    gap: 1.5mm;\n");
        html.append("    flex-shrink: 0;\n");
        html.append("  }\n");
        html.append("  .school-year {\n");
        html.append("    font-size: 6.2pt;\n");
        html.append("    font-weight: 700;\n");
        html.append("    opacity: 0.92;\n");
        html.append("  }\n");
        html.append("  .card-type-pill {\n");
        html.append("    background: rgba(255,255,255,0.22);\n");
        html.append("    color: #FFFFFF;\n");
        html.append("    border: 0.25mm solid rgba(255,255,255,0.45);\n");
        html.append("    border-radius: 999px;\n");
        html.append("    padding: 0.35mm 1.8mm;\n");
        html.append("    font-size: 5.5pt;\n");
        html.append("    font-weight: 800;\n");
        html.append("    letter-spacing: 0.4px;\n");
        html.append("  }\n");

        html.append("  .badge-body {\n");
        html.append("    padding: 1.6mm 3.2mm 1mm;\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    gap: 2.8mm;\n");
        html.append("    flex: 1;\n");
        html.append("    min-height: 0;\n");
        html.append("  }\n");
        html.append("  .mascot-medallion {\n");
        html.append("    width: 13mm;\n");
        html.append("    height: 13mm;\n");
        html.append("    flex-shrink: 0;\n");
        html.append("    border-radius: 50%;\n");
        html.append("    background: var(--badge-light);\n");
        html.append("    border: 1.5px solid var(--badge-primary);\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    justify-content: center;\n");
        html.append("    font-size: 19pt;\n");
        html.append("    line-height: 1;\n");
        html.append("  }\n");
        html.append("  .identity-col {\n");
        html.append("    min-width: 0;\n");
        html.append("    flex: 1;\n");
        html.append("    display: flex;\n");
        html.append("    flex-direction: column;\n");
        html.append("    justify-content: center;\n");
        html.append("    gap: 0.6mm;\n");
        html.append("  }\n");
        html.append("  .student-prenom {\n");
        html.append("    font-size: 12.5pt;\n");
        html.append("    font-weight: 800;\n");
        html.append("    color: #1F1B16;\n");
        html.append("    line-height: 1.08;\n");
        html.append("    white-space: nowrap;\n");
        html.append("    overflow: hidden;\n");
        html.append("    text-overflow: ellipsis;\n");
        html.append("  }\n");
        html.append("  .student-nom {\n");
        html.append("    font-size: 9.5pt;\n");
        html.append("    font-weight: 800;\n");
        html.append("    color: #4B4339;\n");
        html.append("    letter-spacing: 0.3px;\n");
        html.append("    line-height: 1.1;\n");
        html.append("    white-space: nowrap;\n");
        html.append("    overflow: hidden;\n");
        html.append("    text-overflow: ellipsis;\n");
        html.append("  }\n");
        html.append("  .identity-meta-row {\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    gap: 1.8mm;\n");
        html.append("    margin-top: 0.6mm;\n");
        html.append("  }\n");
        html.append("  .classe-pill {\n");
        html.append("    background: var(--badge-light);\n");
        html.append("    color: var(--badge-accent);\n");
        html.append("    border: 0.25mm solid var(--badge-primary);\n");
        html.append("    border-radius: 999px;\n");
        html.append("    padding: 0.35mm 2.1mm;\n");
        html.append("    font-size: 7.2pt;\n");
        html.append("    font-weight: 800;\n");
        html.append("    white-space: nowrap;\n");
        html.append("  }\n");
        html.append("  .loan-rule-hint {\n");
        html.append("    font-size: 6.4pt;\n");
        html.append("    font-weight: 600;\n");
        html.append("    color: #665E53;\n");
        html.append("    white-space: nowrap;\n");
        html.append("  }\n");

        // Zone blanche code-barres avec quiet-zone latérale fiable sous plastification
        html.append("  .barcode-dock {\n");
        html.append("    margin: 0 2.6mm 2mm;\n");
        html.append("    padding: 1.2mm 4mm 1mm;\n");
        html.append("    background: #FFFFFF;\n");
        html.append("    border: 0.3mm solid #E2DBD0;\n");
        html.append("    border-radius: 2mm;\n");
        html.append("    display: flex;\n");
        html.append("    flex-direction: column;\n");
        html.append("    align-items: center;\n");
        html.append("  }\n");
        html.append("  .barcode-svg-box {\n");
        html.append("    width: 100%;\n");
        html.append("    height: 9.5mm;\n");
        html.append("    display: flex;\n");
        html.append("    align-items: center;\n");
        html.append("    justify-content: center;\n");
        html.append("    overflow: hidden;\n");
        html.append("  }\n");
        html.append("  .barcode-svg-box svg {\n");
        html.append("    width: 100%;\n");
        html.append("    height: 9.5mm;\n");
        html.append("    display: block;\n");
        html.append("  }\n");
        html.append("  .barcode-id {\n");
        html.append("    margin-top: 0.5mm;\n");
        html.append("    font-family: 'Courier New', Courier, monospace;\n");
        html.append("    font-size: 8.5pt;\n");
        html.append("    font-weight: 800;\n");
        html.append("    letter-spacing: 1.4px;\n");
        html.append("    color: #1F1B16;\n");
        html.append("    line-height: 1;\n");
        html.append("  }\n");

        // Mode économie d'encre
        html.append("  body.ink-saver .badge-card {\n");
        html.append("    background: #FFFFFF !important;\n");
        html.append("  }\n");
        html.append("  body.ink-saver .badge-header {\n");
        html.append("    background: #FFFFFF !important;\n");
        html.append("    color: var(--badge-accent) !important;\n");
        html.append("    border-bottom: 0.4mm solid var(--badge-primary);\n");
        html.append("  }\n");
        html.append("  body.ink-saver .card-type-pill {\n");
        html.append("    background: #FFFFFF !important;\n");
        html.append("    color: var(--badge-accent) !important;\n");
        html.append("    border-color: var(--badge-primary) !important;\n");
        html.append("  }\n");
        html.append("  body.ink-saver .mascot-medallion,\n");
        html.append("  body.ink-saver .classe-pill {\n");
        html.append("    background: #FFFFFF !important;\n");
        html.append("  }\n");

        html.append("  .empty-badge-msg {\n");
        html.append("    grid-column: 1 / -1;\n");
        html.append("    text-align: center;\n");
        html.append("    padding: 20mm;\n");
        html.append("    color: #665E53;\n");
        html.append("    font-size: 11pt;\n");
        html.append("  }\n");

        html.append("  @media print {\n");
        html.append("    html, body {\n");
        html.append("      background: transparent !important;\n");
        html.append("      width: 210mm !important;\n");
        html.append("      height: 297mm !important;\n");
        html.append("    }\n");
        html.append("    .no-print { display: none !important; }\n");
        html.append("    .sheet-page {\n");
        html.append("      margin: 0 !important;\n");
        html.append("      box-shadow: none !important;\n");
        html.append("      width: 210mm !important;\n");
        html.append("      height: 296.2mm !important;\n");
        html.append("      max-height: 296.2mm !important;\n");
        html.append("    }\n");
        html.append("  }\n");
        html.append("</style>\n");

        html.append("<script>\n");
        html.append("  function toggleCutLines() {\n");
        html.append("    var slots = document.querySelectorAll('.badge-slot');\n");
        html.append("    var showNext = true;\n");
        html.append("    slots.forEach(function(el, idx) {\n");
        html.append("      if (idx === 0) showNext = !el.classList.contains('cut-visible');\n");
        html.append("      el.classList.toggle('cut-visible', showNext);\n");
        html.append("      el.classList.toggle('cut-hidden', !showNext);\n");
        html.append("    });\n");
        html.append("    var btn = document.getElementById('btnCutLines');\n");
        html.append("    if (btn) btn.textContent = showNext ? '✂️ Masquer les traits de découpe' : '✂️ Afficher les traits de découpe';\n");
        html.append("  }\n");
        html.append("  function toggleInkSaver() {\n");
        html.append("    var active = document.body.classList.toggle('ink-saver');\n");
        html.append("    var btn = document.getElementById('btnInkSaver');\n");
        html.append("    if (btn) btn.textContent = active ? '🎨 Mode couleur' : '🖨️ Mode économie d\\'encre';\n");
        html.append("  }\n");
        html.append("</script>\n");
        html.append("</head>\n<body>\n");

        // Bandeau écran
        html.append("<div class=\"no-print\">\n");
        html.append("  <div class=\"toolbar-meta\">\n");
        html.append("    <div class=\"toolbar-title\">🪪 Badges Lecteur BCD — ").append(escapeHtml(safeScope)).append("</div>\n");
        html.append("    <div class=\"toolbar-sub\">")
                .append(totalBadges).append(" badge(s) • ")
                .append(pageCount).append(" page(s) A4 • Format carte plastifiable 85,6 × 54 mm</div>\n");
        html.append("  </div>\n");
        html.append("  <div class=\"toolbar-tip\">💡 Imprimer à l'échelle 100% avec « Graphiques d'arrière-plan » activés</div>\n");
        html.append("  <div class=\"toolbar-actions\">\n");
        html.append("    <button id=\"btnCutLines\" class=\"btn-tool\" onclick=\"toggleCutLines()\">✂️ Masquer les traits de découpe</button>\n");
        html.append("    <button id=\"btnInkSaver\" class=\"btn-tool\" onclick=\"toggleInkSaver()\">🖨️ Mode économie d'encre</button>\n");
        html.append("    <button class=\"btn-print\" onclick=\"window.print()\">🖨️ Imprimer les badges</button>\n");
        html.append("  </div>\n");
        html.append("</div>\n");

        // Pages A4
        for (int p = 0; p < pageCount; p++) {
            html.append("<section class=\"sheet-page\">\n");
            html.append("  <div class=\"badges-grid\">\n");
            if (validUsers.isEmpty()) {
                html.append("    <div class=\"empty-badge-msg\">Aucun élève ou enseignant à imprimer.</div>\n");
            } else {
                int start = p * BADGES_PER_PAGE;
                int end = Math.min(totalBadges, start + BADGES_PER_PAGE);
                for (int i = start; i < end; i++) {
                    appendBadgeCard(html, validUsers.get(i), schoolYear);
                }
            }
            html.append("  </div>\n");
            html.append("</section>\n");
        }

        html.append("</body>\n</html>\n");
        return html.toString();
    }

    /**
     * Exporte les badges vers un fichier HTML temporaire prêt à être ouvert dans le navigateur pour impression.
     */
    public File exportBadgesToTempHtml(String scopeLabel, List<Utilisateur> utilisateurs) throws IOException {
        String html = generateBadgesHtml(scopeLabel, utilisateurs);
        File tmp = File.createTempFile("bcd_badges_eleves_", ".html");
        Files.writeString(tmp.toPath(), html, StandardCharsets.UTF_8);
        return tmp;
    }

    /**
     * Normalise un code badge en majuscules alphanumériques pures (sans tiret ni symbole AZERTY).
     */
    public static String normalizeBadgeCode(String raw) {
        if (raw == null) return "";
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /**
     * Convertit un identifiant utilisateur (ex. {@code E-0123456789C}) en code Code 39
     * sans symbole ni ponctuation ({@code E0123456789C}) compatible avec toute douchette AZERTY/QWERTY.
     */
    public static String toScannerSafeCode(String numero) {
        String clean = normalizeBadgeCode(numero);
        return clean.isEmpty() ? "E000" : clean;
    }

    private void appendBadgeCard(StringBuilder html, Utilisateur u, String schoolYear) {
        BadgeTheme theme = resolveTheme(u);
        String prenom = safeText(u.getPrenom(), "Lecteur");
        String nom = safeText(u.getNom(), "").toUpperCase(Locale.ROOT);
        String classe = safeText(u.getClasse(), u.getTypeCompte() == TypeCompte.ENSEIGNANT ? "Équipe" : "BCD");
        String barcodeCode = toScannerSafeCode(u.getNumero());
        String ruleHint = u.getTypeCompte() == TypeCompte.ENSEIGNANT ? "Accès Enseignant" : "Prêt 7 j • 3 livres";
        String svgBarcode = BarcodeService.generateCode39Svg(barcodeCode, 24);

        html.append("    <div class=\"badge-slot cut-visible\">\n");
        html.append("      <article class=\"badge-card\" style=\"--badge-primary:")
                .append(theme.primary()).append(";--badge-light:")
                .append(theme.lightBg()).append(";--badge-accent:")
                .append(theme.accentText()).append(";\">\n");

        html.append("        <div class=\"badge-header\">\n");
        html.append("          <span class=\"school-brand\">📚 BCD Albert Camus • Meudon</span>\n");
        html.append("          <span class=\"header-right\">\n");
        html.append("            <span class=\"school-year\">").append(escapeHtml(schoolYear)).append("</span>\n");
        html.append("            <span class=\"card-type-pill\">").append(escapeHtml(theme.cardTypeLabel())).append("</span>\n");
        html.append("          </span>\n");
        html.append("        </div>\n");

        html.append("        <div class=\"badge-body\">\n");
        html.append("          <div class=\"mascot-medallion\">").append(theme.mascot()).append("</div>\n");
        html.append("          <div class=\"identity-col\">\n");
        html.append("            <div class=\"student-prenom\">").append(escapeHtml(prenom)).append("</div>\n");
        html.append("            <div class=\"student-nom\">").append(escapeHtml(nom)).append("</div>\n");
        html.append("            <div class=\"identity-meta-row\">\n");
        html.append("              <span class=\"classe-pill\">").append(escapeHtml(classe)).append("</span>\n");
        html.append("              <span class=\"loan-rule-hint\">").append(ruleHint).append("</span>\n");
        html.append("            </div>\n");
        html.append("          </div>\n");
        html.append("        </div>\n");

        html.append("        <div class=\"barcode-dock\">\n");
        html.append("          <div class=\"barcode-svg-box\">").append(svgBarcode).append("</div>\n");
        html.append("          <div class=\"barcode-id\">").append(escapeHtml(barcodeCode)).append("</div>\n");
        html.append("        </div>\n");

        html.append("      </article>\n");
        html.append("    </div>\n");
    }

    private static BadgeTheme resolveTheme(Utilisateur u) {
        if (u.getTypeCompte() == TypeCompte.ENSEIGNANT) {
            return new BadgeTheme("#1E5139", "#FDF6E3", "#8C610E", "🎓", "BADGE ENSEIGNANT");
        }
        String cls = u.getClasse() != null ? u.getClasse().trim().toUpperCase(Locale.ROOT) : "";
        if (cls.contains("CP") || cls.contains("GS") || cls.contains("MS") || cls.contains("PS") || cls.contains("MAT")) {
            return new BadgeTheme("#1E7A4F", "#E7F6EE", "#145335", "🌱", "CARTE LECTEUR");
        }
        if (cls.contains("CE1")) {
            return new BadgeTheme("#D97706", "#FEF3C7", "#92400E", "🦊", "CARTE LECTEUR");
        }
        if (cls.contains("CE2")) {
            return new BadgeTheme("#0284C7", "#E0F2FE", "#075985", "🦉", "CARTE LECTEUR");
        }
        if (cls.contains("CM1")) {
            return new BadgeTheme("#1E5139", "#E7F0EC", "#143B28", "📚", "CARTE LECTEUR");
        }
        if (cls.contains("CM2")) {
            return new BadgeTheme("#4F46E5", "#EEF2FF", "#3730A3", "🚀", "CARTE LECTEUR");
        }
        return new BadgeTheme("#C85A32", "#FCEEE8", "#8F3B1D", "📖", "CARTE LECTEUR");
    }

    private static String currentSchoolYear() {
        LocalDate today = LocalDate.now();
        int year = today.getYear();
        return today.getMonthValue() >= 8
                ? (year + "-" + (year + 1))
                : ((year - 1) + "-" + year);
    }

    private static String safeText(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}

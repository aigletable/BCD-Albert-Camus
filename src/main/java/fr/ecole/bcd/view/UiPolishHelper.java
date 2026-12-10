package fr.ecole.bcd.view;

import javafx.collections.ListChangeListener;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Labeled;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.paint.Color;
import javafx.stage.Screen;
import javafx.stage.Window;

/**
 * Moteur de cohérence graphique multi-plateformes (macOS &amp; Windows) pour BCD Albert Camus.
 *
 * <p>Intercepte dynamiquement les émojis Unicode dans l'arbre JavaFX (boutons, libellés,
 * cellules de tableaux recyclées, onglets, menus contextuels, infobulles et dialogues) afin de les
 * remplacer automatiquement par des icônes vectorielles SVG {@link IconHelper}, garantissant ainsi
 * zéro carré vide ({@code □}) sur Windows.</p>
 */
public final class UiPolishHelper {

    private static final String KEY_WIRED = "bcd.uiPolished";
    private static final String KEY_POLISHING = "bcd.polishing";
    private static final String KEY_AUTO_GRAPHIC = "bcd.autoGraphic";

    private UiPolishHelper() {
    }

    /**
     * Indique si une chaîne contient au moins un émoji ou symbole hors-police standard.
     */
    public static boolean containsEmoji(String s) {
        if (s == null || s.isEmpty()) return false;
        int len = s.length();
        for (int i = 0; i < len; ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (isEmojiCodePoint(cp)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEmojiCodePoint(int cp) {
        if (cp >= 0x1F000 && cp <= 0x1FAFF) return true;
        if (cp >= 0x2600 && cp <= 0x27BF && cp != 0x2713) return true;
        if (cp >= 0x231A && cp <= 0x23FF) return true;
        if (cp >= 0x2B00 && cp <= 0x2BFF) return true;
        return cp == 0x2139 || cp == 0xFE0E || cp == 0xFE0F || cp == 0x200D || cp == 0x20E3;
    }

    /**
     * Extrait la première séquence émoji située en tout début de chaîne (après espaces éventuels),
     * ou {@code null} si le texte ne commence pas par un émoji.
     */
    public static String extractLeadingEmoji(String s) {
        if (s == null || s.isBlank()) return null;
        String trimmed = s.stripLeading();
        int len = trimmed.length();
        int firstCp = trimmed.codePointAt(0);
        if (!isEmojiCodePoint(firstCp) || firstCp == 0x2794 || firstCp == 0x2715) {
            return null;
        }
        int end = Character.charCount(firstCp);
        while (end < len) {
            int cp = trimmed.codePointAt(end);
            if (cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3) {
                end += Character.charCount(cp);
            } else if (cp == 0x200D) {
                end += Character.charCount(cp);
                if (end < len) {
                    int next = trimmed.codePointAt(end);
                    end += Character.charCount(next);
                }
            } else {
                break;
            }
        }
        return trimmed.substring(0, end);
    }

    /**
     * Nettoie une chaîne pour Windows/macOS : convertit {@code ➔} en {@code →}, {@code ✕} en {@code ×},
     * supprime tous les émojis système tout en préservant les sauts de ligne et l'espacement propre.
     */
    public static String sanitizeText(String s) {
        if (s == null || s.isEmpty()) return s;
        StringBuilder out = new StringBuilder(s.length());
        int len = s.length();
        for (int i = 0; i < len; ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0x2794) { // ➔ -> →
                out.append('\u2192');
            } else if (cp == 0x2715) { // ✕ -> ×
                out.append('\u00D7');
            } else if (isEmojiCodePoint(cp)) {
                // Ignorer pour supprimer les émojis
            } else {
                out.appendCodePoint(cp);
            }
        }
        String raw = out.toString();
        if (!raw.contains("\n")) {
            return raw.replaceAll("[ \\t]{2,}", " ").trim();
        }
        String[] lines = raw.split("\\n", -1);
        StringBuilder joined = new StringBuilder(raw.length());
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) joined.append('\n');
            joined.append(lines[i].replaceAll("[ \\t]{2,}", " ").trim());
        }
        return joined.toString().trim();
    }

    /**
     * Installe l'observateur vectoriel sur toute une scène JavaFX.
     */
    public static void installOnScene(Scene scene) {
        if (scene == null) return;
        scene.rootProperty().addListener((obs, oldRoot, newRoot) -> {
            if (newRoot != null) {
                installOnNode(newRoot);
            }
        });
        if (scene.getRoot() != null) {
            installOnNode(scene.getRoot());
        }
    }

    /**
     * Installe l'observateur vectoriel sur un conteneur {@link Parent} et ses descendants.
     */
    public static void installOnParent(Parent root) {
        if (root != null) {
            installOnNode(root);
        }
    }

    /**
     * Nettoie un dialogue ({@link javafx.scene.control.Alert}, {@link Dialog}, etc.),
     * vectorise son contenu et borne sa taille à l'écran actif pour les petits moniteurs.
     */
    public static void polishDialog(Dialog<?> dialog) {
        if (dialog == null) return;

        sanitizeDialogStrings(dialog);
        dialog.titleProperty().addListener((o, ov, nv) -> {
            if (nv != null && (containsEmoji(nv) || nv.indexOf('\u2794') >= 0 || nv.indexOf('\u2715') >= 0)) {
                dialog.setTitle(sanitizeText(nv));
            }
        });
        dialog.headerTextProperty().addListener((o, ov, nv) -> {
            if (nv != null && (containsEmoji(nv) || nv.indexOf('\u2794') >= 0 || nv.indexOf('\u2715') >= 0)) {
                dialog.setHeaderText(sanitizeText(nv));
            }
        });
        dialog.contentTextProperty().addListener((o, ov, nv) -> {
            if (nv != null && (containsEmoji(nv) || nv.indexOf('\u2794') >= 0 || nv.indexOf('\u2715') >= 0)) {
                dialog.setContentText(sanitizeText(nv));
            }
        });

        DialogPane pane = dialog.getDialogPane();
        if (pane != null) {
            installOnParent(pane);
            pane.sceneProperty().addListener((obs, oldSc, newSc) -> {
                if (newSc != null) {
                    installOnScene(newSc);
                    clampDialogToScreen(dialog, pane);
                }
            });
            if (pane.getScene() != null) {
                installOnScene(pane.getScene());
                clampDialogToScreen(dialog, pane);
            }
        }
        dialog.setOnShowing(e -> {
            if (pane != null) {
                installOnParent(pane);
                clampDialogToScreen(dialog, pane);
            }
        });
    }

    private static void sanitizeDialogStrings(Dialog<?> dialog) {
        String title = dialog.getTitle();
        if (title != null && (containsEmoji(title) || title.indexOf('\u2794') >= 0)) {
            dialog.setTitle(sanitizeText(title));
        }
        String header = dialog.getHeaderText();
        if (header != null && (containsEmoji(header) || header.indexOf('\u2794') >= 0)) {
            dialog.setHeaderText(sanitizeText(header));
        }
        String content = dialog.getContentText();
        if (content != null && (containsEmoji(content) || content.indexOf('\u2794') >= 0)) {
            dialog.setContentText(sanitizeText(content));
        }
    }

    private static void clampDialogToScreen(Dialog<?> dialog, DialogPane pane) {
        try {
            Screen targetScreen = Screen.getPrimary();
            Window owner = dialog.getOwner();
            if (owner != null && owner.getWidth() > 0) {
                var screens = Screen.getScreensForRectangle(owner.getX(), owner.getY(), owner.getWidth(), owner.getHeight());
                if (screens != null && !screens.isEmpty()) {
                    targetScreen = screens.get(0);
                }
            }
            if (targetScreen != null) {
                Rectangle2D vb = targetScreen.getVisualBounds();
                double maxW = Math.max(480, vb.getWidth() * 0.94);
                double maxH = Math.max(360, vb.getHeight() * 0.90);
                pane.setMaxWidth(maxW);
                pane.setMaxHeight(maxH);
                if (pane.getPrefWidth() > maxW) pane.setPrefWidth(maxW);
                if (pane.getPrefHeight() > maxH) pane.setPrefHeight(maxH);
            }
        } catch (Exception ignored) {}
    }

    private static void installOnNode(Node node) {
        if (node == null) return;
        if (Boolean.TRUE.equals(node.getProperties().get(KEY_WIRED))) {
            return;
        }
        node.getProperties().put(KEY_WIRED, Boolean.TRUE);

        if (node instanceof Labeled labeled) {
            wireLabeled(labeled);
        }
        if (node instanceof TextInputControl tic) {
            wireTextInput(tic);
        }
        if (node instanceof MenuButton mb) {
            wireMenuItems(mb.getItems());
            mb.getItems().addListener((ListChangeListener<MenuItem>) c -> wireMenuItems(mb.getItems()));
        }
        if (node instanceof Control ctrl) {
            wireTooltip(ctrl.getTooltip());
            ctrl.tooltipProperty().addListener((o, ov, nv) -> wireTooltip(nv));
            wireContextMenu(ctrl.getContextMenu());
            ctrl.contextMenuProperty().addListener((o, ov, nv) -> wireContextMenu(nv));
        }
        if (node instanceof TableView<?> tv) {
            wireTableColumns(tv);
            tv.getColumns().addListener((ListChangeListener<TableColumn<?, ?>>) c -> wireTableColumns(tv));
        }
        if (node instanceof ScrollPane sp) {
            if (sp.getContent() != null) installOnNode(sp.getContent());
            sp.contentProperty().addListener((o, ov, nv) -> {
                if (nv != null) installOnNode(nv);
            });
        }
        if (node instanceof SplitPane split) {
            for (Node item : split.getItems()) installOnNode(item);
            split.getItems().addListener((ListChangeListener<Node>) c -> {
                while (c.next()) {
                    if (c.wasAdded()) {
                        for (Node added : c.getAddedSubList()) installOnNode(added);
                    }
                }
            });
        }
        if (node instanceof TitledPane tp) {
            if (tp.getContent() != null) installOnNode(tp.getContent());
            tp.contentProperty().addListener((o, ov, nv) -> {
                if (nv != null) installOnNode(nv);
            });
        }
        if (node instanceof TabPane tabPane) {
            for (Tab tab : tabPane.getTabs()) wireTab(tab);
            tabPane.getTabs().addListener((ListChangeListener<Tab>) c -> {
                while (c.next()) {
                    if (c.wasAdded()) {
                        for (Tab tab : c.getAddedSubList()) wireTab(tab);
                    }
                }
            });
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                installOnNode(child);
            }
            parent.getChildrenUnmodifiable().addListener((ListChangeListener<Node>) c -> {
                while (c.next()) {
                    if (c.wasAdded()) {
                        for (Node added : c.getAddedSubList()) installOnNode(added);
                    }
                }
            });
        }
    }

    private static void wireTab(Tab tab) {
        if (tab == null) return;
        String text = tab.getText();
        if (text != null) {
            String leading = extractLeadingEmoji(text);
            if (leading != null && tab.getGraphic() == null) {
                tab.setGraphic(IconHelper.nodeForEmoji(leading, 14, Color.web("#475569")));
            }
            String cleaned = sanitizeText(text);
            if (!cleaned.equals(text)) tab.setText(cleaned);
        }
        if (tab.getContent() != null) installOnNode(tab.getContent());
        tab.contentProperty().addListener((o, ov, nv) -> {
            if (nv != null) installOnNode(nv);
        });
    }

    private static void wireLabeled(Labeled labeled) {
        polishLabeled(labeled);
        labeled.textProperty().addListener((obs, ov, nv) -> polishLabeled(labeled));
    }

    private static void polishLabeled(Labeled labeled) {
        if (Boolean.TRUE.equals(labeled.getProperties().get(KEY_POLISHING))) {
            return;
        }
        String text = labeled.getText();
        if (text == null || text.isBlank()) {
            if (Boolean.TRUE.equals(labeled.getProperties().get(KEY_AUTO_GRAPHIC))) {
                labeled.setGraphic(null);
                labeled.getProperties().remove(KEY_AUTO_GRAPHIC);
            }
            return;
        }

        String leading = extractLeadingEmoji(text);
        if (leading != null && (labeled.getGraphic() == null
                || Boolean.TRUE.equals(labeled.getProperties().get(KEY_AUTO_GRAPHIC)))) {
            double fontSize = labeled.getFont() != null ? labeled.getFont().getSize() : 13.0;
            boolean isKpiBox = labeled.getStyleClass().stream().anyMatch(sc -> sc.startsWith("kpi-icon-box"));
            double iconSize = isKpiBox ? 22.0 : Math.min(26.0, Math.max(12.5, fontSize * 1.05));
            labeled.setGraphic(IconHelper.nodeForEmoji(leading, iconSize, labeled));
            labeled.setGraphicTextGap(Math.max(5.0, Math.round(iconSize * 0.4)));
            labeled.getProperties().put(KEY_AUTO_GRAPHIC, Boolean.TRUE);
        }

        if (containsEmoji(text) || text.indexOf('\u2794') >= 0 || text.indexOf('\u2715') >= 0) {
            String cleaned = sanitizeText(text);
            if (!cleaned.equals(text)) {
                labeled.getProperties().put(KEY_POLISHING, Boolean.TRUE);
                try {
                    labeled.setText(cleaned);
                } finally {
                    labeled.getProperties().remove(KEY_POLISHING);
                }
            }
        }
    }

    private static void wireTextInput(TextInputControl tic) {
        String p = tic.getPromptText();
        if (p != null && (containsEmoji(p) || p.indexOf('\u2794') >= 0)) {
            tic.setPromptText(sanitizeText(p));
        }
        tic.promptTextProperty().addListener((obs, ov, nv) -> {
            if (nv != null && (containsEmoji(nv) || nv.indexOf('\u2794') >= 0)) {
                String cleaned = sanitizeText(nv);
                if (!cleaned.equals(nv)) tic.setPromptText(cleaned);
            }
        });
    }

    private static void wireTooltip(Tooltip tooltip) {
        if (tooltip == null) return;
        String t = tooltip.getText();
        if (t != null && (containsEmoji(t) || t.indexOf('\u2794') >= 0)) {
            tooltip.setText(sanitizeText(t));
        }
        tooltip.textProperty().addListener((o, ov, nv) -> {
            if (nv != null && (containsEmoji(nv) || nv.indexOf('\u2794') >= 0)) {
                String cleaned = sanitizeText(nv);
                if (!cleaned.equals(nv)) tooltip.setText(cleaned);
            }
        });
    }

    private static void wireContextMenu(ContextMenu cm) {
        if (cm == null) return;
        wireMenuItems(cm.getItems());
        cm.getItems().addListener((ListChangeListener<MenuItem>) c -> wireMenuItems(cm.getItems()));
    }

    private static void wireMenuItems(java.util.List<MenuItem> items) {
        if (items == null) return;
        for (MenuItem item : items) {
            polishMenuItem(item);
            if (item instanceof Menu subMenu) {
                wireMenuItems(subMenu.getItems());
                subMenu.getItems().addListener((ListChangeListener<MenuItem>) c -> wireMenuItems(subMenu.getItems()));
            }
        }
    }

    private static void polishMenuItem(MenuItem item) {
        if (item == null || Boolean.TRUE.equals(item.getProperties().get(KEY_WIRED))) return;
        item.getProperties().put(KEY_WIRED, Boolean.TRUE);
        applyMenuItemPolish(item);
        item.textProperty().addListener((o, ov, nv) -> applyMenuItemPolish(item));
    }

    private static void applyMenuItemPolish(MenuItem item) {
        String text = item.getText();
        if (text == null || text.isBlank()) return;
        String leading = extractLeadingEmoji(text);
        if (leading != null && item.getGraphic() == null) {
            item.setGraphic(IconHelper.nodeForEmoji(leading, 14, Color.web("#334155")));
        }
        if (containsEmoji(text) || text.indexOf('\u2794') >= 0 || text.indexOf('\u2715') >= 0) {
            String cleaned = sanitizeText(text);
            if (!cleaned.equals(text)) {
                item.setText(cleaned);
            }
        }
    }

    private static void wireTableColumns(TableView<?> tv) {
        for (TableColumn<?, ?> col : tv.getColumns()) {
            polishTableColumn(col);
        }
    }

    private static void polishTableColumn(TableColumn<?, ?> col) {
        if (col == null || Boolean.TRUE.equals(col.getProperties().get(KEY_WIRED))) return;
        col.getProperties().put(KEY_WIRED, Boolean.TRUE);
        applyColumnPolish(col);
        col.textProperty().addListener((o, ov, nv) -> applyColumnPolish(col));
        for (TableColumn<?, ?> sub : col.getColumns()) {
            polishTableColumn(sub);
        }
    }

    private static void applyColumnPolish(TableColumn<?, ?> col) {
        String text = col.getText();
        if (text == null || text.isBlank()) return;
        String leading = extractLeadingEmoji(text);
        if (leading != null && col.getGraphic() == null) {
            col.setGraphic(IconHelper.nodeForEmoji(leading, 13, Color.web("#475569")));
        }
        if (containsEmoji(text) || text.indexOf('\u2794') >= 0 || text.indexOf('\u2715') >= 0) {
            String cleaned = sanitizeText(text);
            if (!cleaned.equals(text)) {
                col.setText(cleaned);
            }
        }
    }
}

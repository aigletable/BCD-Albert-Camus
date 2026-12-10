package fr.ecole.bcd.service;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.prefs.Preferences;

/**
 * Contexte de session actif de l'application (Profil Enseignant par classe ou Admin BCD).
 * <p>
 * Permet un accueil rapide façon sélecteur de profils : un enseignant ne voit que les
 * élèves et les prêts de sa classe, tandis que l'Admin / Bénévole BCD accède à toute
 * l'école et aux outils de gestion (récolement, étiquettes, passage d'année, sauvegardes).
 * </p>
 */
public final class SessionContext {

    public enum Role {
        ADMIN,
        ENSEIGNANT
    }

    private static final Preferences PREFS = Preferences.userNodeForPackage(SessionContext.class);
    private static final String PREF_ADMIN_PIN = "admin_pin_code";

    private static volatile Role role = Role.ADMIN;
    private static volatile String activeClass = null;
    private static volatile String displayName = "Admin BCD";
    private static volatile String teacherNumero = null;
    private static volatile String avatarEmoji = "🛡️";

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private SessionContext() {
    }

    public static void selectAdmin() {
        role = Role.ADMIN;
        activeClass = null;
        displayName = "Admin BCD";
        teacherNumero = null;
        avatarEmoji = "🛡️";
        notifyListeners();
    }

    public static void selectTeacher(String nomAffiche, String classe, String numero, String emoji) {
        role = Role.ENSEIGNANT;
        activeClass = (classe != null && !classe.isBlank()) ? classe.trim() : null;
        displayName = (nomAffiche != null && !nomAffiche.isBlank()) ? nomAffiche.trim() : "Enseignant";
        teacherNumero = (numero != null && !numero.isBlank()) ? numero.trim() : null;
        avatarEmoji = (emoji != null && !emoji.isBlank()) ? emoji : "📚";
        notifyListeners();
    }

    public static boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public static boolean isTeacherMode() {
        return role == Role.ENSEIGNANT && activeClass != null && !activeClass.isBlank();
    }

    public static Role getRole() {
        return role;
    }

    public static String getActiveClass() {
        return activeClass;
    }

    public static String getDisplayName() {
        return displayName;
    }

    public static String getTeacherNumero() {
        return teacherNumero;
    }

    public static String getAvatarEmoji() {
        return avatarEmoji;
    }

    /**
     * Indique si une classe donnée appartient au périmètre visible du profil courant.
     */
    public static boolean matchesActiveClass(String classe) {
        if (!isTeacherMode()) {
            return true;
        }
        return classe != null && classe.trim().equalsIgnoreCase(activeClass);
    }

    public static String getHeaderBadgeText() {
        if (!isTeacherMode()) {
            return "🛡️ Admin BCD";
        }
        return avatarEmoji + " " + displayName + " • " + activeClass;
    }

    /**
     * Retourne le libellé du badge d'en-tête sans emoji système (pour affichage avec icône vectorielle).
     */
    public static String getHeaderBadgeLabel() {
        if (!isTeacherMode()) {
            return "Admin BCD";
        }
        return displayName + " • " + activeClass;
    }

    public static String getAdminPin() {
        return PREFS.get(PREF_ADMIN_PIN, "1234");
    }

    public static boolean verifyAdminPin(String candidate) {
        if (candidate == null) return false;
        return getAdminPin().equals(candidate.trim());
    }

    public static void setAdminPin(String newPin) {
        if (newPin != null && newPin.trim().length() >= 4) {
            try {
                PREFS.put(PREF_ADMIN_PIN, newPin.trim());
            } catch (Exception ignored) {}
        }
    }

    public static void addListener(Runnable listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    private static void notifyListeners() {
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (Exception ignored) {}
        }
    }
}

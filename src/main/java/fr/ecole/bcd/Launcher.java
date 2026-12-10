package fr.ecole.bcd;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Point d'entrée d'amorçage standard (« Bootstrap Launcher ») pour l'application BCD Albert Camus.
 *
 * <p>Cette classe joue un rôle fondamental dans l'architecture d'exécution de l'application :</p>
 * <ul>
 *   <li><b>Résolution du module-path JavaFX :</b> Lorsque JavaFX est exécuté dans un environnement
 *       non modularisé (sans descripteur {@code module-info.java}), la JVM refuse de démarrer directement
 *       une classe principale héritant de {@link javafx.application.Application} en levant une exception.</li>
 *   <li><b>Délégation d'amorçage :</b> En ne dérivant d'aucune classe JavaFX dans sa hiérarchie de types,
 *       {@code Launcher} permet à la JVM de charger la machine virtuelle et les dépendances du classpath
 *       avant de déléguer l'initialisation du runtime graphique à {@link MainApp#main(String[])}.</li>
 *   <li><b>Compatibilité multiplateforme :</b> Assure une exécution transparente sur macOS, Windows et Linux,
 *       aussi bien via Maven ({@code javafx:run}) qu'à partir d'un JAR exécutable unifié (Fat JAR).</li>
 * </ul>
 *
 * @author JC ART
 * @since 2026-10-12
 * @version 1.0 (Dernière modification : 2026-11-10)
 */
public class Launcher {

    /**
     * Constructeur privé pour empêcher l'instanciation de cette classe utilitaire d'amorce.
     */
    private Launcher() {
    }

    /**
     * Point d'entrée principal de la JVM lors de l'exécution de l'application BCD Albert Camus.
     *
     * @param args arguments passés en ligne de commande (transmis intégralement à {@link MainApp#main(String[])})
     */
    public static void main(String[] args) {
        configureNetworkForSchoolEnvironment();
        MainApp.main(args);
    }

    /**
     * Active les proxys système et, sous Windows, combine les certificats racines
     * {@code Windows-ROOT} (Mairie / proxy académique) avec le magasin Java standard.
     */
    private static void configureNetworkForSchoolEnvironment() {
        if (System.getProperty("java.net.useSystemProxies") == null) {
            System.setProperty("java.net.useSystemProxies", "true");
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            return;
        }
        try {
            X509TrustManager jvmTm = findX509TrustManager(null);
            KeyStore winKs = KeyStore.getInstance("Windows-ROOT");
            winKs.load(null, null);
            X509TrustManager winTm = findX509TrustManager(winKs);
            if (jvmTm == null || winTm == null) {
                return;
            }

            List<X509Certificate> merged = new ArrayList<>();
            if (jvmTm.getAcceptedIssuers() != null) {
                for (X509Certificate c : jvmTm.getAcceptedIssuers()) merged.add(c);
            }
            if (winTm.getAcceptedIssuers() != null) {
                for (X509Certificate c : winTm.getAcceptedIssuers()) merged.add(c);
            }
            X509Certificate[] issuers = merged.toArray(new X509Certificate[0]);

            X509TrustManager compositeTm = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                    try {
                        jvmTm.checkClientTrusted(chain, authType);
                    } catch (CertificateException ex) {
                        winTm.checkClientTrusted(chain, authType);
                    }
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                    try {
                        jvmTm.checkServerTrusted(chain, authType);
                    } catch (CertificateException ex) {
                        winTm.checkServerTrusted(chain, authType);
                    }
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return issuers;
                }
            };

            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{compositeTm}, null);
            SSLContext.setDefault(ctx);
        } catch (Exception ignored) {
            // Magasin Windows-ROOT indisponible : on conserve le SSLContext par défaut
        }
    }

    private static X509TrustManager findX509TrustManager(KeyStore ks) throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager x509) {
                return x509;
            }
        }
        return null;
    }
}

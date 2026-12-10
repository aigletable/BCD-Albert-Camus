package fr.ecole.bcd.service;

import javafx.application.Platform;
import javafx.scene.image.Image;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Service centralisé de chargement et de mise en cache mémoire + disque ({@code covers/})
 * des couvertures de livres pour BCD Albert Camus.
 *
 * <p>Permet un affichage instantané et 100 % hors-ligne sur macOS et Windows sans bloquer
 * l'interface JavaFX ni dépendre du filtrage HTTPS de l'école.</p>
 */
public final class CoverCacheService {

    private static final Path DEFAULT_CACHE_DIR = Path.of("covers");

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    /** Ne pas annoncer webp/avif : JavaFX Image décode uniquement JPEG, PNG, GIF et BMP. */
    private static final String ACCEPT_HEADER = "image/jpeg,image/png,image/gif,*/*;q=0.8";

    private static final Map<String, Image> MEMORY_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> FAILED_URLS = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, List<LoadCallback>> IN_FLIGHT = new ConcurrentHashMap<>();

    private record LoadCallback(Consumer<Image> onSuccess, Runnable onFailure) {}

    private static final ExecutorService DISK_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "BcdCover-Disk");
        t.setDaemon(true);
        return t;
    });

    private static final ExecutorService NET_EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "BcdCover-Net");
        t.setDaemon(true);
        return t;
    });

    private static volatile HttpClient sharedClient;

    private CoverCacheService() {
    }

    private static HttpClient getHttpClient() {
        HttpClient client = sharedClient;
        if (client == null) {
            synchronized (CoverCacheService.class) {
                client = sharedClient;
                if (client == null) {
                    client = HttpClient.newBuilder()
                            .followRedirects(HttpClient.Redirect.NORMAL)
                            .connectTimeout(Duration.ofSeconds(6))
                            .build();
                    sharedClient = client;
                }
            }
        }
        return client;
    }

    /**
     * Retourne le chemin déterministe du fichier cache disque pour une URL donnée.
     */
    public static Path cacheFileFor(String url) {
        return cacheFileFor(DEFAULT_CACHE_DIR, url);
    }

    /**
     * Retourne le chemin déterministe du fichier cache dans un répertoire spécifique.
     */
    public static Path cacheFileFor(Path dir, String url) {
        String clean = url != null ? url.trim() : "";
        return dir.resolve(sha1Hex(clean) + ".img");
    }

    private static String sha1Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    /**
     * Vérifie de façon purement binaire (utilisable sans toolkit JavaFX) qu'il s'agit
     * d'une image réelle JPEG, PNG, GIF ou BMP (et non d'un pixel transparent de 43 octets ni de HTML).
     */
    public static boolean isValidImageBytes(byte[] bytes) {
        if (bytes == null || bytes.length <= 500) {
            return false;
        }
        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;
        int b2 = bytes[2] & 0xFF;
        int b3 = bytes[3] & 0xFF;

        // JPEG: FF D8 FF
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return true;
        // PNG: 89 50 4E 47
        if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return true;
        // GIF: 47 49 46 38 ("GIF8")
        if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return true;
        // BMP: 42 4D ("BM")
        return b0 == 0x42 && b1 == 0x4D;
    }

    /**
     * Retourne immédiatement l'image en cache mémoire si déjà décodée et prête, sinon {@code null}.
     */
    public static Image getCachedIfReady(String url) {
        if (url == null || url.isBlank()) return null;
        return MEMORY_CACHE.get(url.trim());
    }

    /**
     * Charge une couverture depuis le cache mémoire, le cache disque {@code covers/},
     * ou le réseau si nécessaire, en regroupant les requêtes concurrentes sur une même URL.
     */
    public static void loadCover(String url, Consumer<Image> onSuccess, Runnable onFailure) {
        if (url == null || url.isBlank()) {
            runFailure(onFailure);
            return;
        }
        String cleanUrl = url.trim();

        Image mem = MEMORY_CACHE.get(cleanUrl);
        if (mem != null) {
            if (onSuccess != null) {
                onSuccess.accept(mem);
            }
            return;
        }

        if (FAILED_URLS.contains(cleanUrl)) {
            runFailure(onFailure);
            return;
        }

        LoadCallback callback = new LoadCallback(onSuccess, onFailure);
        List<LoadCallback> waiters = IN_FLIGHT.computeIfAbsent(cleanUrl, k -> new ArrayList<>());
        boolean shouldStart;
        synchronized (waiters) {
            waiters.add(callback);
            shouldStart = (waiters.size() == 1);
        }

        if (!shouldStart) {
            return;
        }

        Path diskFile = cacheFileFor(cleanUrl);
        try {
            if (Files.isRegularFile(diskFile) && Files.size(diskFile) > 250) {
                DISK_EXECUTOR.execute(() -> loadFromDiskThenNetworkFallback(cleanUrl, diskFile));
                return;
            }
        } catch (IOException ignored) {}

        NET_EXECUTOR.execute(() -> downloadAndCache(cleanUrl, diskFile));
    }

    private static void loadFromDiskThenNetworkFallback(String cleanUrl, Path diskFile) {
        try {
            byte[] bytes = Files.readAllBytes(diskFile);
            if (isValidImageBytes(bytes)) {
                Image img = decodeJavaFxImage(bytes);
                if (img != null) {
                    MEMORY_CACHE.put(cleanUrl, img);
                    completeSuccess(cleanUrl, img);
                    return;
                }
            }
            // Fichier corrompu ou obsolète sur disque : on supprime et on retente le réseau
            try {
                Files.deleteIfExists(diskFile);
            } catch (IOException ignored) {}
        } catch (IOException ignored) {}

        NET_EXECUTOR.execute(() -> downloadAndCache(cleanUrl, diskFile));
    }

    private static void downloadAndCache(String cleanUrl, Path diskFile) {
        try {
            byte[] bytes = fetchImageBytes(cleanUrl);
            if (bytes != null) {
                Image img = decodeJavaFxImage(bytes);
                if (img != null) {
                    writeAtomically(diskFile, bytes);
                    MEMORY_CACHE.put(cleanUrl, img);
                    completeSuccess(cleanUrl, img);
                    return;
                }
            }
        } catch (Exception ignored) {}

        FAILED_URLS.add(cleanUrl);
        completeFailure(cleanUrl);
    }

    private static byte[] fetchImageBytes(String cleanUrl) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(cleanUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", ACCEPT_HEADER)
                    .GET()
                    .build();
            HttpResponse<byte[]> resp = getHttpClient().send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() == 200) {
                byte[] body = resp.body();
                if (isValidImageBytes(body)) {
                    return body;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Image decodeJavaFxImage(byte[] bytes) {
        if (!isValidImageBytes(bytes)) return null;
        Image img = new Image(new ByteArrayInputStream(bytes));
        if (img.isError() || img.getWidth() <= 5 || img.getHeight() <= 5) {
            return null;
        }
        return img;
    }

    private static void writeAtomically(Path target, byte[] bytes) {
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {}
    }

    private static void completeSuccess(String cleanUrl, Image img) {
        List<LoadCallback> callbacks = drainWaiters(cleanUrl);
        if (callbacks.isEmpty()) return;
        runOnFxThread(() -> {
            for (LoadCallback cb : callbacks) {
                if (cb.onSuccess() != null) {
                    try {
                        cb.onSuccess().accept(img);
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private static void completeFailure(String cleanUrl) {
        List<LoadCallback> callbacks = drainWaiters(cleanUrl);
        if (callbacks.isEmpty()) return;
        runOnFxThread(() -> {
            for (LoadCallback cb : callbacks) {
                if (cb.onFailure() != null) {
                    try {
                        cb.onFailure().run();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private static List<LoadCallback> drainWaiters(String cleanUrl) {
        List<LoadCallback> list = IN_FLIGHT.remove(cleanUrl);
        if (list == null) return List.of();
        synchronized (list) {
            return new ArrayList<>(list);
        }
    }

    private static void runFailure(Runnable onFailure) {
        if (onFailure == null) return;
        try {
            onFailure.run();
        } catch (Exception ignored) {}
    }

    private static void runOnFxThread(Runnable r) {
        try {
            if (Platform.isFxApplicationThread()) {
                r.run();
            } else {
                Platform.runLater(r);
            }
        } catch (IllegalStateException ignored) {
            // Toolkit JavaFX non démarré (ex. tests headless)
        }
    }

    /**
     * Invalide une URL dans le cache mémoire, la liste d'échecs et le cache disque.
     */
    public static void invalidate(String url) {
        if (url == null || url.isBlank()) return;
        String cleanUrl = url.trim();
        MEMORY_CACHE.remove(cleanUrl);
        FAILED_URLS.remove(cleanUrl);
        try {
            Files.deleteIfExists(cacheFileFor(cleanUrl));
        } catch (IOException ignored) {}
    }

    /**
     * Pré-télécharge en parallèle (mode headless) toutes les couvertures uniques de la base SQLite
     * dans {@code targetCoversDir}.
     *
     * @return tableau {@code [alreadyCached, downloaded, failed]}
     */
    public static int[] prefetchAllFromDatabase(Path dbPath, Path targetCoversDir) throws Exception {
        Files.createDirectories(targetCoversDir);
        Set<String> urls = new LinkedHashSet<>();
        String jdbcUrl = "jdbc:sqlite:" + dbPath.toAbsolutePath();
        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT DISTINCT couverture_url FROM livres "
                     + "WHERE couverture_url IS NOT NULL AND TRIM(couverture_url) != ''")) {
            while (rs.next()) {
                String u = rs.getString(1);
                if (u != null && !u.isBlank()) {
                    urls.add(u.trim());
                }
            }
        }

        AtomicInteger alreadyCached = new AtomicInteger();
        AtomicInteger downloaded = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(8, r -> {
            Thread t = new Thread(r, "BcdCover-Prefetch");
            t.setDaemon(true);
            return t;
        });

        CountDownLatch latch = new CountDownLatch(urls.size());
        for (String url : urls) {
            pool.execute(() -> {
                try {
                    Path target = cacheFileFor(targetCoversDir, url);
                    if (Files.isRegularFile(target) && Files.size(target) > 500) {
                        byte[] existing = Files.readAllBytes(target);
                        if (isValidImageBytes(existing)) {
                            alreadyCached.incrementAndGet();
                            return;
                        }
                    }
                    byte[] bytes = fetchImageBytes(url);
                    if (bytes != null) {
                        writeAtomically(target, bytes);
                        downloaded.incrementAndGet();
                    } else {
                        failed.incrementAndGet();
                    }
                } catch (Exception e) {
                    failed.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdownNow();
        return new int[]{alreadyCached.get(), downloaded.get(), failed.get()};
    }

    /**
     * Point d'entrée CLI pour pré-remplir le dossier {@code covers/} avant empaquetage USB.
     */
    public static void main(String[] args) throws Exception {
        Path dbPath = args.length >= 1 ? Path.of(args[0]) : Path.of("bcd.db");
        Path coversDir = args.length >= 2 ? Path.of(args[1]) : DEFAULT_CACHE_DIR;
        System.out.println("Pré-téléchargement des couvertures depuis " + dbPath + " -> " + coversDir + " ...");
        int[] stats = prefetchAllFromDatabase(dbPath, coversDir);
        System.out.printf("Terminé : %d déjà en cache, %d téléchargées, %d en échec (total URLs = %d)%n",
                stats[0], stats[1], stats[2], stats[0] + stats[1] + stats[2]);
    }
}

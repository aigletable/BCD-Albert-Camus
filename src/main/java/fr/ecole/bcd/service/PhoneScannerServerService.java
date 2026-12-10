package fr.ecole.bcd.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;

import fr.ecole.bcd.MainApp;
import fr.ecole.bcd.database.LivreDao;
import fr.ecole.bcd.database.UtilisateurDao;
import fr.ecole.bcd.model.Livre;
import fr.ecole.bcd.model.Utilisateur;
import fr.ecole.bcd.model.ZoneBcd;

import javafx.application.Platform;
import org.json.JSONObject;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Serveur HTTPS local embarqué permettant d'utiliser un smartphone (iPhone / Android)
 * comme une douchette Wi-Fi sans fil directement connectée à BCD Albert Camus.
 */
public final class PhoneScannerServerService {

    public record ScanLogEntry(String time, String code, String label, String targetScreen) {}

    private static final PhoneScannerServerService INSTANCE = new PhoneScannerServerService();
    private static final char[] KEYSTORE_PASS = "bcdexpress123".toCharArray();
    private static final String TOKEN_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private volatile HttpsServer server;
    private volatile ExecutorService executor;
    private volatile String hostIp = "127.0.0.1";
    private volatile int port = 8443;
    private volatile String sessionToken = "";
    private volatile String lastError = "";

    private final List<ScanLogEntry> recentScans = new CopyOnWriteArrayList<>();
    private final List<Runnable> statusListeners = new CopyOnWriteArrayList<>();

    private PhoneScannerServerService() {
    }

    public static PhoneScannerServerService getInstance() {
        return INSTANCE;
    }

    public synchronized void start() throws Exception {
        if (isRunning()) {
            return;
        }
        lastError = "";
        String detectedIp = detectLocalIpv4();
        this.hostIp = detectedIp;
        this.sessionToken = generateToken(6);

        SSLContext sslContext = buildSslContext(detectedIp);

        IOException bindErr = null;
        HttpsServer started = null;
        int chosenPort = 8443;
        for (int candidate = 8443; candidate <= 8450; candidate++) {
            try {
                HttpsServer s = HttpsServer.create(new InetSocketAddress("0.0.0.0", candidate), 0);
                s.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
                    @Override
                    public void configure(HttpsParameters params) {
                        SSLParameters sslParams = getSSLContext().getDefaultSSLParameters();
                        params.setSSLParameters(sslParams);
                    }
                });
                started = s;
                chosenPort = candidate;
                break;
            } catch (IOException ex) {
                bindErr = ex;
            }
        }
        if (started == null) {
            lastError = bindErr != null ? bindErr.getMessage() : "Aucun port libre (8443-8450)";
            throw new IOException("Impossible de démarrer la douchette téléphone : " + lastError, bindErr);
        }

        this.port = chosenPort;
        started.createContext("/", this::handleHttpRequest);
        this.executor = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "BcdPhoneScanner-HTTP");
            t.setDaemon(true);
            return t;
        });
        started.setExecutor(this.executor);
        started.start();
        this.server = started;
        System.out.println("📱 Serveur Douchette Téléphone HTTPS actif : " + getPairingUrl());
        notifyListeners();
    }

    public synchronized void stop() {
        HttpsServer s = this.server;
        this.server = null;
        if (s != null) {
            try {
                s.stop(0);
            } catch (Exception ignored) {}
        }
        ExecutorService ex = this.executor;
        this.executor = null;
        if (ex != null) {
            ex.shutdownNow();
        }
        notifyListeners();
    }

    public boolean isRunning() {
        return server != null;
    }

    public String getHostIp() {
        return hostIp;
    }

    public int getPort() {
        return port;
    }

    public String getSessionToken() {
        return sessionToken;
    }

    public String getLastError() {
        return lastError;
    }

    public String getPairingUrl() {
        return "https://" + hostIp + ":" + port + "/?token=" + sessionToken;
    }

    public List<ScanLogEntry> getRecentScans() {
        return new ArrayList<>(recentScans);
    }

    public void addStatusListener(Runnable listener) {
        if (listener != null && !statusListeners.contains(listener)) {
            statusListeners.add(listener);
        }
    }

    public void removeStatusListener(Runnable listener) {
        statusListeners.remove(listener);
    }

    private void notifyListeners() {
        for (Runnable r : statusListeners) {
            try {
                Platform.runLater(r);
            } catch (IllegalStateException notInitialized) {
                try {
                    r.run();
                } catch (Exception ignored) {}
            } catch (Exception ignored) {}
        }
    }

    public static BitMatrix generateQrMatrix(String content, int size) throws WriterException {
        return new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size);
    }

    private void handleHttpRequest(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        if (path == null) path = "/";

        try {
            if ("GET".equalsIgnoreCase(method)) {
                if ("/".equals(path) || "/index.html".equals(path)) {
                    serveResource(ex, "/web/scanner/index.html", "text/html; charset=utf-8");
                } else if ("/zxing_reader.js".equals(path)) {
                    serveResource(ex, "/web/scanner/zxing_reader.js", "application/javascript; charset=utf-8");
                } else if ("/zxing_reader.wasm".equals(path)) {
                    serveResource(ex, "/web/scanner/zxing_reader.wasm", "application/wasm");
                } else if ("/health".equals(path)) {
                    JSONObject obj = new JSONObject();
                    obj.put("status", "ok");
                    obj.put("ip", hostIp);
                    obj.put("port", port);
                    sendJson(ex, 200, obj);
                } else {
                    sendBytes(ex, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8));
                }
                return;
            }

            if ("POST".equalsIgnoreCase(method) && "/scan".equals(path)) {
                String hdrToken = ex.getRequestHeaders().getFirst("X-Scanner-Token");
                if (hdrToken == null || !hdrToken.equals(sessionToken)) {
                    JSONObject err = new JSONObject();
                    err.put("ok", false);
                    err.put("error", "Jeton de session invalide — re-scannez le QR Code.");
                    sendJson(ex, 403, err);
                    return;
                }

                byte[] bodyBytes = ex.getRequestBody().readAllBytes();
                String bodyStr = new String(bodyBytes, StandardCharsets.UTF_8);
                String code = "";
                try {
                    JSONObject req = new JSONObject(bodyStr);
                    code = req.optString("code", "").trim();
                } catch (Exception ignored) {}

                if (code.isEmpty()) {
                    JSONObject err = new JSONObject();
                    err.put("ok", false);
                    err.put("error", "Code vide.");
                    sendJson(ex, 400, err);
                    return;
                }

                JSONObject resp = processIncomingScan(code);
                sendJson(ex, 200, resp);
                return;
            }

            sendBytes(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed".getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            JSONObject err = new JSONObject();
            err.put("ok", false);
            err.put("error", e.getMessage() != null ? e.getMessage() : "Erreur serveur");
            sendJson(ex, 500, err);
        }
    }

    private JSONObject processIncomingScan(String rawCode) {
        JSONObject res = new JSONObject();
        res.put("ok", true);
        res.put("code", rawCode);

        if ("TEST-PING".equalsIgnoreCase(rawCode)) {
            res.put("matchType", "ping");
            res.put("title", "✅ Liaison Wi-Fi active !");
            res.put("subtitle", "BCD Albert Camus reçoit bien votre téléphone en direct");
            res.put("coverUrl", "");
            res.put("zone", "");
            res.put("targetScreen", "Test connexion");
            recordScan(rawCode, "Test connexion Wi-Fi", "OK");
            return res;
        }

        String matchType = "inconnu";
        String title = "📚 Code envoyé vers BCD Albert Camus";
        String subtitle = "Recherche ou prêt automatique dans l'écran actif";
        String coverUrl = "";
        String zoneLabel = "";

        try {
            LivreDao livreDao = new LivreDao();
            Livre livre = livreDao.findByIsbn(rawCode);
            if (livre == null) {
                String cleaned = LivreMetadataService.cleanIsbn(rawCode);
                if (!cleaned.isBlank()) {
                    livre = livreDao.findByIsbn(cleaned);
                }
            }
            if (livre != null) {
                matchType = "livre";
                title = "📖 " + (livre.getTitre() != null ? livre.getTitre() : rawCode);
                String aut = livre.getAuteur() != null && !livre.getAuteur().isBlank() ? livre.getAuteur() : "Auteur non renseigné";
                String gen = livre.getGenre() != null && !livre.getGenre().isBlank() ? " • " + livre.getGenre() : "";
                subtitle = aut + gen;
                coverUrl = livre.getCouvertureUrl() != null ? livre.getCouvertureUrl() : "";
                ZoneBcd z = new PlanBcdService().determineZoneForLivre(livre);
                if (z != null) {
                    zoneLabel = "Zone " + z.getDisplayCode() + " (" + z.getNomCourt() + ")";
                }
            } else {
                String cleanAlnum = rawCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
                if (!cleanAlnum.isEmpty()) {
                    for (Utilisateur u : new UtilisateurDao().findAll()) {
                        String uNorm = u.getNumero() != null
                                ? u.getNumero().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")
                                : "";
                        if (uNorm.equals(cleanAlnum)) {
                            matchType = "utilisateur";
                            title = "👤 " + u.getPrenom() + " " + u.getNom();
                            subtitle = (u.getTypeCompte() != null ? u.getTypeCompte().name() : "MEMBRE")
                                    + " • Classe " + u.getClasse();
                            break;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        String targetScreen = MainApp.dispatchPhoneScan(rawCode);
        recordScan(rawCode, title, targetScreen);

        res.put("matchType", matchType);
        res.put("title", title);
        res.put("subtitle", subtitle);
        res.put("coverUrl", coverUrl);
        res.put("zone", zoneLabel);
        res.put("targetScreen", targetScreen);
        return res;
    }

    private void recordScan(String code, String label, String targetScreen) {
        recentScans.add(0, new ScanLogEntry(LocalTime.now().format(TIME_FMT), code, label, targetScreen));
        while (recentScans.size() > 30) {
            recentScans.remove(recentScans.size() - 1);
        }
        notifyListeners();
    }

    private void serveResource(HttpExchange ex, String resourcePath, String contentType) throws IOException {
        try (InputStream is = PhoneScannerServerService.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                sendBytes(ex, 404, "text/plain; charset=utf-8", ("Missing resource: " + resourcePath).getBytes(StandardCharsets.UTF_8));
                return;
            }
            byte[] data = is.readAllBytes();
            sendBytes(ex, 200, contentType, data);
        }
    }

    private void sendJson(HttpExchange ex, int status, JSONObject obj) throws IOException {
        sendBytes(ex, status, "application/json; charset=utf-8", obj.toString().getBytes(StandardCharsets.UTF_8));
    }

    private void sendBytes(HttpExchange ex, int status, String contentType, byte[] data) throws IOException {
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", contentType);
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, data.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(data);
        }
    }

    private static SSLContext buildSslContext(String ip) throws Exception {
        Path appDir = Path.of(System.getProperty("user.home"), ".bcd-express");
        Files.createDirectories(appDir);
        Path ksPath = appDir.resolve("scanner-keystore.p12");
        Path ipFile = appDir.resolve("scanner-ip.txt");

        String prevIp = Files.exists(ipFile) ? Files.readString(ipFile, StandardCharsets.UTF_8).trim() : "";
        if (!Files.exists(ksPath) || !ip.equals(prevIp)) {
            Files.deleteIfExists(ksPath);
            boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
            String keytoolName = isWindows ? "keytool.exe" : "keytool";
            String keytoolBin = Path.of(System.getProperty("java.home"), "bin", keytoolName).toString();
            if (!Files.exists(Path.of(keytoolBin))) {
                keytoolBin = keytoolName;
            }
            List<String> cmd = List.of(
                    keytoolBin, "-genkeypair",
                    "-alias", "bcdscanner",
                    "-keyalg", "RSA",
                    "-keysize", "2048",
                    "-storetype", "PKCS12",
                    "-keystore", ksPath.toAbsolutePath().toString(),
                    "-validity", "3650",
                    "-storepass", new String(KEYSTORE_PASS),
                    "-keypass", new String(KEYSTORE_PASS),
                    "-dname", "CN=" + ip + ", O=BCD Albert Camus",
                    "-ext", "SAN=ip:" + ip + ",ip:127.0.0.1",
                    "-noprompt"
            );
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = p.waitFor();
            if (exit != 0 || !Files.exists(ksPath)) {
                throw new IOException("keytool a échoué (code " + exit + ") : " + out);
            }
            Files.writeString(ipFile, ip, StandardCharsets.UTF_8);
        }

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream is = Files.newInputStream(ksPath)) {
            ks.load(is, KEYSTORE_PASS);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, KEYSTORE_PASS);

        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        return ctx;
    }

    /**
     * Détecte l'adresse IPv4 locale la plus pertinente (Wi-Fi ou Ethernet scolaire).
     */
    public static String detectLocalIpv4() {
        String best = null;
        int bestScore = -1;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            for (NetworkInterface nif : Collections.list(ifaces)) {
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) continue;
                String name = nif.getName() != null ? nif.getName().toLowerCase(Locale.ROOT) : "";
                String disp = nif.getDisplayName() != null ? nif.getDisplayName().toLowerCase(Locale.ROOT) : "";
                if (name.startsWith("utun") || name.startsWith("awdl") || name.startsWith("llw")
                        || name.startsWith("docker") || name.startsWith("bridge")
                        || disp.contains("hyper-v") || disp.contains("vethernet") || disp.contains("virtualbox")
                        || disp.contains("vmware") || disp.contains("wsl") || disp.contains("tailscale")
                        || disp.contains("vpn")) {
                    continue;
                }
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (!(addr instanceof Inet4Address ipv4) || addr.isLoopbackAddress() || addr.isLinkLocalAddress()) {
                        continue;
                    }
                    String ip = ipv4.getHostAddress();
                    int score = 10;
                    if (ipv4.isSiteLocalAddress()) score += 50;
                    if (name.startsWith("en0") || name.startsWith("wlan") || name.startsWith("wi")) score += 30;
                    if (ip.startsWith("10.") || ip.startsWith("192.168.")) score += 20;
                    if (score > bestScore) {
                        bestScore = score;
                        best = ip;
                    }
                }
            }
        } catch (Exception ignored) {}
        return best != null ? best : "127.0.0.1";
    }

    private static String generateToken(int len) {
        SecureRandom rng = new SecureRandom();
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(TOKEN_CHARS.charAt(rng.nextInt(TOKEN_CHARS.length())));
        }
        return sb.toString();
    }
}

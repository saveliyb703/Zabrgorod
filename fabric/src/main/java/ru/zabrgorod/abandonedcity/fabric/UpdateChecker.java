package ru.zabrgorod.abandonedcity.fabric;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;

public final class UpdateChecker {
    private static final String RELEASE_API =
            "https://api.github.com/repos/saveliyb703/Zabrgorod/releases/latest";
    private static final long CHECK_COOLDOWN_NANOS = 30_000_000_000L;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AbandonedCity-Updater");
        t.setDaemon(true);
        return t;
    });
    private static final Logger LOGGER = LoggerFactory.getLogger("AbandonedCity/Updater");
    private static final AtomicBoolean CHECKING = new AtomicBoolean(false);
    private static volatile boolean checked;
    private static volatile long lastCheckNanos;
    private static volatile Release available;
    private static volatile String lastCheckMessage = "Проверка обновлений ещё не выполнялась.";
    private static boolean shown;
    private static boolean updateMenuWasOpen;

    private UpdateChecker() {}

    public static void initialize() {
        requestCheck("game startup");
    }

    private static boolean requestCheck(String reason) {
        long now = System.nanoTime();
        if (now - lastCheckNanos < CHECK_COOLDOWN_NANOS
                || !CHECKING.compareAndSet(false, true)) {
            return false;
        }
        lastCheckNanos = now;
        checked = false;
        available = null;
        lastCheckMessage = "Проверяем наличие обновлений...";
        LOGGER.info("Checking for updates ({})", reason);
        WORKER.submit(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) URI.create(RELEASE_API).toURL().openConnection();
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "AbandonedCity-Mod-Updater");
                connection.setConnectTimeout(7000);
                connection.setReadTimeout(7000);
                int response = connection.getResponseCode();
                if (response != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("GitHub вернул HTTP " + response);
                }
                try (InputStream input = connection.getInputStream()) {
                    JsonObject json = JsonParser.parseString(new String(input.readAllBytes(),
                            StandardCharsets.UTF_8)).getAsJsonObject();
                    String tag = json.get("tag_name").getAsString();
                    String current = FabricLoader.getInstance().getModContainer("abandonedcity")
                            .orElseThrow().getMetadata().getVersion().getFriendlyString();
                    if (compareVersions(tag, current) <= 0) {
                        available = null;
                        lastCheckMessage = "Установлена последняя версия (" + current + ").";
                        LOGGER.info("Mod is up to date (installed {}, latest {})", current, tag);
                        return;
                    }

                    var assets = json.getAsJsonArray("assets");
                    Release found = null;
                    for (var element : assets) {
                        JsonObject asset = element.getAsJsonObject();
                        String name = asset.get("name").getAsString();
                        String digest = asset.has("digest") && !asset.get("digest").isJsonNull()
                                ? asset.get("digest").getAsString() : "";
                        if (name.endsWith(".jar") && !name.endsWith("-sources.jar")
                                && digest.matches("sha256:[0-9a-fA-F]{64}")) {
                            found = new Release(tag, name,
                                    asset.get("browser_download_url").getAsString(),
                                    digest.substring("sha256:".length()).toLowerCase());
                            break;
                        }
                    }
                    available = found;
                    if (found == null) {
                        lastCheckMessage = "Найдена версия " + tag + ", но в релизе нет проверяемого JAR.";
                        LOGGER.warn("Release {} has no JAR asset with a SHA-256 digest", tag);
                    } else {
                        lastCheckMessage = "Доступно обновление " + tag + ".";
                        LOGGER.info("Update available: {} (installed {})", tag, current);
                    }
                }
            } catch (Exception error) {
                String message = error.getMessage() == null
                        ? error.getClass().getSimpleName() : error.getMessage();
                lastCheckMessage = "Ошибка проверки: " + message;
                LOGGER.warn("Update check failed: {}", error.toString());
            } finally {
                if (connection != null) connection.disconnect();
                checked = true;
                CHECKING.set(false);
            }
        });
        return true;
    }

    public static void openUpdateMenu(Minecraft minecraft) {
        if (!CHECKING.get() && (!checked
                || System.nanoTime() - lastCheckNanos >= CHECK_COOLDOWN_NANOS)) {
            requestCheck("pause menu update button");
        }

        if (CHECKING.get()) {
            minecraft.setScreen(UpdateScreen.checking());
        } else if (available != null) {
            shown = true;
            minecraft.setScreen(new UpdateScreen(available));
        } else {
            minecraft.setScreen(new UpdateScreen(null, lastCheckMessage));
        }
    }

    public static void onClientTick(Minecraft minecraft) {
        if (minecraft.screen instanceof UpdateScreen updateScreen
                && updateScreen.isWaitingForCheck() && checked && !CHECKING.get()) {
            if (available != null) {
                shown = true;
                minecraft.setScreen(new UpdateScreen(available));
            } else {
                minecraft.setScreen(new UpdateScreen(null, lastCheckMessage));
            }
            return;
        }

        boolean menuOpen = minecraft.screen instanceof InventoryScreen
                || minecraft.screen instanceof CreativeModeInventoryScreen
                || minecraft.screen instanceof PauseScreen;
        if (menuOpen && !updateMenuWasOpen) {
            requestCheck(minecraft.screen instanceof PauseScreen ? "pause menu opened" : "inventory opened");
        }
        updateMenuWasOpen = menuOpen;

        if (!checked || shown || available == null || minecraft.player == null
                || minecraft.level == null || minecraft.screen != null) return;
        shown = true;
        minecraft.setScreen(new UpdateScreen(available));
    }

    static void downloadAndSchedule(Minecraft minecraft, Release release) {
        WORKER.submit(() -> {
            Path staged = null;
            try {
                Path gameDir = FabricLoader.getInstance().getGameDir();
                Path updates = gameDir.resolve(".abandonedcity-update");
                Files.createDirectories(updates);
                staged = updates.resolve(release.fileName + ".download");

                HttpURLConnection connection = (HttpURLConnection) URI.create(release.downloadUrl).toURL().openConnection();
                connection.setRequestProperty("User-Agent", "AbandonedCity-Mod-Updater");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                try {
                    int response = connection.getResponseCode();
                    if (response != HttpURLConnection.HTTP_OK) {
                        throw new IllegalStateException("Сервер загрузки вернул HTTP " + response);
                    }
                    try (InputStream input = connection.getInputStream()) {
                        Files.copy(input, staged, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    connection.disconnect();
                }

                if (Files.size(staged) < 10000) {
                    throw new IllegalStateException("Загруженный файл слишком маленький");
                }
                String actualDigest = HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(staged)));
                if (!MessageDigest.isEqual(actualDigest.getBytes(StandardCharsets.US_ASCII),
                        release.sha256.getBytes(StandardCharsets.US_ASCII))) {
                    throw new IllegalStateException("Контрольная сумма JAR не совпала");
                }
                validateModJar(staged, release.tag);

                Path target = FabricLoader.getInstance().getModContainer("abandonedcity").orElseThrow()
                        .getOrigin().getPaths().stream()
                        .filter(p -> p.toString().toLowerCase().endsWith(".jar"))
                        .findFirst().orElseThrow(() -> new IllegalStateException("Не найден установленный JAR мода"));
                if (target.toAbsolutePath().normalize().equals(staged.toAbsolutePath().normalize())) {
                    throw new IllegalStateException("Путь обновления совпадает с путём установленного мода");
                }

                Path installer = updates.resolve("InstallUpdate.java");
                Files.writeString(installer, INSTALLER_SOURCE, StandardCharsets.UTF_8);
                String java = Path.of(System.getProperty("java.home"), "bin",
                        System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java").toString();
                new ProcessBuilder(java, installer.toString(), Long.toString(ProcessHandle.current().pid()),
                        staged.toString(), target.toString())
                        .directory(gameDir.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(updates.resolve("installer.log").toFile())
                        .start();
                minecraft.execute(() -> minecraft.setScreen(new UpdateScreen(
                        release, "Файл проверен и скачан. Обновление установится после закрытия Minecraft.")));
            } catch (Exception error) {
                if (staged != null) {
                    try { Files.deleteIfExists(staged); } catch (Exception ignored) {}
                }
                String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                minecraft.execute(() -> minecraft.setScreen(new UpdateScreen(
                        release, "Не удалось подготовить обновление: " + message)));
            }
        });
    }

    private static void validateModJar(Path jar, String tag) throws Exception {
        try (JarFile file = new JarFile(jar.toFile())) {
            var metadata = file.getJarEntry("fabric.mod.json");
            if (metadata == null) throw new IllegalStateException("В скачанном JAR нет fabric.mod.json");
            try (InputStream input = file.getInputStream(metadata)) {
                JsonObject json = JsonParser.parseString(new String(input.readAllBytes(),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                String expectedVersion = tag.replaceFirst("^[vV]", "");
                if (!"abandonedcity".equals(json.get("id").getAsString())
                        || !expectedVersion.equals(json.get("version").getAsString())) {
                    throw new IllegalStateException("JAR не соответствует версии " + tag);
                }
            }
        }
    }

    private static int compareVersions(String remote, String local) {
        String[] a = remote.replaceFirst("^[vV]", "").split("[.-]");
        String[] b = local.replaceFirst("^[vV]", "").split("[.-]");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? number(a[i]) : 0;
            int y = i < b.length ? number(b[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int number(String value) {
        try { return Integer.parseInt(value.replaceAll("[^0-9].*$", "")); }
        catch (Exception ignored) { return 0; }
    }

    record Release(String tag, String fileName, String downloadUrl, String sha256) {}

    private static final String INSTALLER_SOURCE = """
            import java.nio.file.*;
            public class InstallUpdate {
              public static void main(String[] a) throws Exception {
                long pid = Long.parseLong(a[0]);
                Path staged = Path.of(a[1]), target = Path.of(a[2]);
                while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) Thread.sleep(1000);
                Path backup = target.resolveSibling(target.getFileName().toString() + ".bak");
                if (Files.exists(target)) Files.move(target, backup, StandardCopyOption.REPLACE_EXISTING);
                try {
                  try { Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                  catch (Exception e) { Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING); }
                  Files.deleteIfExists(backup);
                } catch (Exception e) {
                  if (Files.exists(backup)) Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING);
                  throw e;
                }
              }
            }
            """;
}

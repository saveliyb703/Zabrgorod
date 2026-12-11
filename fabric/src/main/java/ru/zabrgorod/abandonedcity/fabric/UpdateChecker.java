package ru.zabrgorod.abandonedcity.fabric;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class UpdateChecker {
    private static final String RELEASE_API =
            "https://api.github.com/repos/saveliyb703/Zabrgorod/releases/latest";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AbandonedCity-Updater");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicBoolean CHECKED = new AtomicBoolean(false);
    private static volatile Release available;
    private static boolean shown;

    private UpdateChecker() {}

    public static void initialize() {
        WORKER.submit(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) URI.create(RELEASE_API).toURL().openConnection();
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "AbandonedCity-Mod-Updater");
                connection.setConnectTimeout(7000);
                connection.setReadTimeout(7000);
                try (InputStream input = connection.getInputStream()) {
                    JsonObject json = JsonParser.parseString(new String(input.readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    String tag = json.get("tag_name").getAsString();
                    String current = FabricLoader.getInstance().getModContainer("abandonedcity")
                            .orElseThrow().getMetadata().getVersion().getFriendlyString();
                    if (compareVersions(tag, current) <= 0) return;
                    var assets = json.getAsJsonArray("assets");
                    for (var element : assets) {
                        JsonObject asset = element.getAsJsonObject();
                        String name = asset.get("name").getAsString();
                        if (name.endsWith(".jar") && !name.endsWith("-sources.jar")) {
                            available = new Release(tag, name, asset.get("browser_download_url").getAsString());
                            break;
                        }
                    }
                } finally {
                    connection.disconnect();
                }
            } catch (Exception ignored) {
                // Offline, rate-limited, or no public release: keep the game unaffected.
            } finally {
                CHECKED.set(true);
            }
        });
    }

    public static void onClientTick(Minecraft minecraft) {
        if (!CHECKED.get() || shown || available == null || minecraft.player == null
                || minecraft.level == null || minecraft.screen != null) return;
        shown = true;
        minecraft.setScreen(new UpdateScreen(available));
    }

    static void downloadAndSchedule(Minecraft minecraft, Release release) {
        WORKER.submit(() -> {
            try {
                Path gameDir = FabricLoader.getInstance().getGameDir();
                Path updates = gameDir.resolve(".abandonedcity-update");
                Files.createDirectories(updates);
                Path staged = updates.resolve(release.fileName + ".download");
                HttpURLConnection connection = (HttpURLConnection) URI.create(release.downloadUrl).toURL().openConnection();
                connection.setRequestProperty("User-Agent", "AbandonedCity-Mod-Updater");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                try (InputStream input = connection.getInputStream()) {
                    Files.copy(input, staged, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    connection.disconnect();
                }
                if (Files.size(staged) < 10000) throw new IllegalStateException("Downloaded file is too small");
                Path target = FabricLoader.getInstance().getModContainer("abandonedcity").orElseThrow()
                        .getOrigin().getPaths().stream()
                        .filter(p -> p.toString().toLowerCase().endsWith(".jar"))
                        .findFirst().orElseThrow(() -> new IllegalStateException("Cannot locate installed mod JAR"));
                Path installer = updates.resolve("InstallUpdate.java");
                Files.writeString(installer, INSTALLER_SOURCE, java.nio.charset.StandardCharsets.UTF_8);
                String java = Path.of(System.getProperty("java.home"), "bin",
                        System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java").toString();
                new ProcessBuilder(java, installer.toString(), Long.toString(ProcessHandle.current().pid()),
                        staged.toString(), target.toString())
                        .directory(gameDir.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(updates.resolve("installer.log").toFile())
                        .start();
                minecraft.execute(() -> minecraft.setScreen(new UpdateScreen(
                        release, "Файл скачан. Обновление установится после закрытия Minecraft.")));
            } catch (Exception error) {
                minecraft.execute(() -> minecraft.setScreen(new UpdateScreen(
                        release, "Не удалось подготовить обновление: " + error.getMessage())));
            }
        });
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

    record Release(String tag, String fileName, String downloadUrl) {}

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

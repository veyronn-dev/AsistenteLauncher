import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipInputStream;

/** Small self-contained Gradle wrapper bootstrap for environments without a prebuilt wrapper JAR. */
public final class WrapperBootstrap {
  public static void main(String[] args) throws Exception {
    Path root = Paths.get(System.getProperty("user.dir"));
    Properties p = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("gradle/wrapper/gradle-wrapper.properties"))) { p.load(in); }
    String dist = p.getProperty("distributionUrl");
    String zipName = dist.substring(dist.lastIndexOf('/') + 1);
    String folder = zipName.replace("-bin.zip", "");
    String gradleHome = System.getenv("GRADLE_USER_HOME");
    // Keep the cache beside the checkout when a sandbox supplies no writable user home.
    Path cache = (gradleHome == null || gradleHome.isEmpty() ? root.resolve(".gradle") : Paths.get(gradleHome))
        .resolve("wrapper").resolve("dists").resolve(folder).resolve("asistentelauncher");
    Path home = cache.resolve(folder);
    if (!Files.exists(home.resolve("bin"))) {
      Files.createDirectories(cache);
      Path zip = cache.resolve(zipName);
      if (!Files.exists(zip)) try (InputStream in = URI.create(dist).toURL().openStream()) { Files.copy(in, zip); }
      try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(zip))) {
        for (java.util.zip.ZipEntry e; (e = zin.getNextEntry()) != null;) {
          Path target = cache.resolve(e.getName()).normalize();
          if (!target.startsWith(cache)) throw new IOException("Invalid ZIP entry");
          if (e.isDirectory()) Files.createDirectories(target); else { Files.createDirectories(target.getParent()); Files.copy(zin, target, StandardCopyOption.REPLACE_EXISTING); }
        }
      }
    }
    boolean win = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    if (!win) home.resolve("bin/gradle").toFile().setExecutable(true);
    List<String> cmd = new ArrayList<>();
    if (win) { cmd.add("cmd"); cmd.add("/c"); cmd.add(home.resolve("bin/gradle.bat").toString()); }
    else cmd.add(home.resolve("bin/gradle").toString());
    Collections.addAll(cmd, args);
    Process child = new ProcessBuilder(cmd).inheritIO().directory(root.toFile()).start();
    System.exit(child.waitFor());
  }
}

package com.nokia.ultra;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Copies validated first-generation card trees into the QD E: drive without replacing user data. */
final class NgageCardInstaller {
  private NgageCardInstaller() {}

  /** System wins over standalone apps folders, including through download/package wrappers. */
  static File recognize(File source) throws IOException {
    List<File> roots = roots(source, "system");
    if (roots.isEmpty()) roots = roots(source, "apps");
    if (roots.isEmpty()) return null;
    return roots.size() == 1 && !roots.get(0).equals(source)
        ? roots.get(0).getParentFile() : source;
  }

  /** The guest filesystem is case-insensitive even when the Android filesystem is not. */
  static File appsDirectory(File drive) throws IOException {
    return resolve(drive, "system/apps");
  }

  /**
   * Enumerates only the fixed legacy application directory, matching UID headers rather than a
   * caption or folder name. AIF-only remnants remain identifiable after an old native uninstall
   * removed the executable and package registry. APP-only entries require an E32 signature/CRC.
   */
  static List<File> applicationDirectories(File drives, Set<Long> appUids) throws IOException {
    List<File> result = new ArrayList<>();
    Set<Long> found = new LinkedHashSet<>();
    int count = 0;
    for (char letter : new char[] {'c', 'd', 'e'}) {
      File apps = appsDirectory(SafeStoragePaths.child(drives, new File(drives, String.valueOf(letter))));
      if (!apps.exists()) continue;
      if (!apps.isDirectory()) throw new IOException("Caminho de registro de apps antigo não é um diretório");
      File[] directories = apps.listFiles();
      if (directories == null) throw new IOException("Não foi possível ler o diretório de registro de aplicativo antigo");
      for (File directory : directories) {
        if (++count > InstallPackagePolicy.MAX_ARCHIVE_ENTRIES) throw new IOException("O número de apps antigos excedeu o limite");
        SafeStoragePaths.child(apps, directory);
        if (!directory.isDirectory()) continue;
        Set<Long> uids = applicationUids(directory);
        boolean selected = false;
        for (Long uid : uids) if (appUids.contains(uid)) selected = true;
        if (!selected) continue;
        if (!appUids.containsAll(uids)) throw new IOException("O diretório do aplicativo contém outros apps e não pode ser desinstalado por completo");
        for (Long uid : uids) if (!found.add(uid)) throw new IOException("O mesmo UID de app corresponde a vários diretórios, impossível desinstalar com segurança");
        result.add(directory);
      }
    }
    return result;
  }

  private static Set<Long> applicationUids(File directory) throws IOException {
    Set<Long> result = new LinkedHashSet<>();
    File[] files = directory.listFiles();
    if (files == null || files.length > InstallPackagePolicy.MAX_ARCHIVE_ENTRIES)
      throw new IOException("Não foi possível ler o diretório de apps antigo ou o número de arquivos excedeu o limite");
    for (File file : files) {
      String name = file.getName().toLowerCase(Locale.ROOT);
      if (!(name.endsWith(".aif") || name.endsWith(".app"))) continue;
      SafeStoragePaths.child(directory, file);
      if (!file.isFile()) continue;
      long uid = applicationUid(file, name.endsWith(".aif"));
      if (uid > 0) result.add(uid);
    }
    return result;
  }

  static long applicationUid(File file, boolean aif) throws IOException {
    int length = aif ? 12 : 20;
    if (file.length() < length) return -1;
    byte[] header = new byte[length];
    try (InputStream input = new FileInputStream(file)) {
      int at = 0, n;
      while (at < length && (n = input.read(header, at, length - at)) > 0) at += n;
      if (at < length) return -1;
    }
    if (aif) return legacyUid(header);
    return SisPackageRegistry.executableUidFromHeader(header);
  }

  static long legacyUid(byte[] header) {
    if (header == null || header.length < 12 || word(header, 0) != 0x10000037
        || word(header, 4) != 0x10003a38) return -1;
    return word(header, 8) & 0xffffffffL;
  }

  private static int word(byte[] bytes, int at) {
    return (bytes[at] & 255) | ((bytes[at + 1] & 255) << 8)
        | ((bytes[at + 2] & 255) << 16) | ((bytes[at + 3] & 255) << 24);
  }

  static void install(File source, File driveE) throws IOException {
    source = SafeStoragePaths.normalize(source);
    driveE = SafeStoragePaths.normalize(driveE);
    List<File> roots = roots(source, "system");
    boolean system = !roots.isEmpty();
    if (!system) roots = roots(source, "apps");
    if (roots.isEmpty()) throw new IOException("Cartucho não possui diretório System ou apps");
    if (!driveE.isDirectory()) throw new IOException("QD E: Unidade indisponível");
    requirePlainPath(driveE);

    // Preflight the complete merged mapping before creating anything on E:. Distinct wrappers
    // may contain multiple apps/System trees; identical files coalesce, conflicting bytes fail.
    Map<String, Node> nodes = new LinkedHashMap<>();
    String prefix = system ? "System" : "system/apps";
    addDirectory(nodes, system ? "System" : "system");
    if (!system) addDirectory(nodes, prefix);
    long[] counts = {0, 0};
    for (File root : roots) collect(root, prefix, nodes, counts, 0);
    for (Node node : nodes.values()) {
      File target = resolve(driveE, node.path);
      if (target.exists()) {
        if (node.source == null ? !target.isDirectory()
            : !target.isFile() || !same(node.source, target))
          throw new IOException("Destino do cartucho existe e tem conteúdo diferente, dados do usuário não sobrescritos:" + node.path);
      }
    }

    List<File> created = new ArrayList<>();
    try {
      for (Node node : nodes.values()) {
        // Re-resolve after each created directory so casing is inherited at every path segment.
        File target = resolve(driveE, node.path);
        if (node.source == null) {
          if (!target.exists()) {
            if (!target.mkdir()) throw new IOException("Não foi possível criar diretório de cartuchos:" + node.path);
            created.add(target);
          } else if (!target.isDirectory()) throw new IOException("Destino do cartucho não é mais um diretório:" + node.path);
          continue;
        }
        if (target.exists()) {
          if (!target.isFile() || !same(node.source, target))
            throw new IOException("Destino do cartucho mudou, não sobrescrito:" + node.path);
          continue;
        }
        // All writes are new files. createNewFile prevents accidental truncation; on failure only
        // files/directories created by this attempt are rolled back, never existing saves/resources.
        if (!target.createNewFile()) throw new IOException("Destino do cartucho já existe, não sobrescrito:" + node.path);
        created.add(target);
        copy(node.source, target);
      }
    } catch (IOException | RuntimeException error) {
      for (int i = created.size() - 1; i >= 0; i--)
        if (!created.get(i).delete())
          error.addSuppressed(new IOException("Não foi possível reverter o novo caminho de cartucho:" + created.get(i)));
      throw error;
    }
  }

  private static List<File> roots(File source, String name) throws IOException {
    List<File> result = new ArrayList<>();
    find(SafeStoragePaths.normalize(source), name, result, new int[] {0}, 0);
    return result;
  }

  private static void find(File directory, String name, List<File> result, int[] count, int depth)
      throws IOException {
    if (++count[0] > InstallPackagePolicy.MAX_ARCHIVE_ENTRIES || depth > 64)
      throw new IOException("Quantidade ou nível de diretórios do cartucho excede o limite");
    requirePlainPath(directory);
    if (!directory.isDirectory()) return;
    if (directory.getName().equalsIgnoreCase(name)) {
      result.add(directory);
      return;
    }
    File[] children = directory.listFiles();
    if (children == null) throw new IOException("Não foi possible ler o diretório de cartuchos");
    for (File child : children) if (child.isDirectory()) find(child, name, result, count, depth + 1);
  }

  private static void addDirectory(Map<String, Node> nodes, String path) throws IOException {
    add(nodes, new Node(path, null));
  }

  private static void add(Map<String, Node> nodes, Node node) throws IOException {
    String key = node.path.toLowerCase(Locale.ROOT);
    Node previous = nodes.get(key);
    if (previous == null) nodes.put(key, node);
    else if ((previous.source == null) != (node.source == null)
        || (node.source != null && !same(previous.source, node.source)))
      throw new IOException("Múltiplos diretórios do cartucho mapeados para conteúdos diferentes:" + node.path);
  }

  private static void collect(File source, String path, Map<String, Node> nodes, long[] counts,
      int depth) throws IOException {
    if (++counts[0] > InstallPackagePolicy.MAX_ARCHIVE_ENTRIES || depth > 64)
      throw new IOException("Quantidade ou nível de diretórios do cartucho excede o limite");
    requirePlainPath(source);
    if (source.isDirectory()) {
      addDirectory(nodes, path);
      File[] children = source.listFiles();
      if (children == null) throw new IOException("Não foi possible ler o diretório de cartuchos");
      for (File child : children) {
        String name = InstallPackagePolicy.normalizeEntry(child.getName());
        if (name.indexOf('/') >= 0) throw new IOException("Nome do arquivo do cartucho contém separador de caminho");
        collect(child, path + "/" + name, nodes, counts, depth + 1);
      }
    } else if (source.isFile()) {
      counts[1] += source.length();
      if (source.length() > InstallPackagePolicy.MAX_ENTRY_BYTES
          || counts[1] > InstallPackagePolicy.MAX_ARCHIVE_BYTES)
        throw new IOException("Tamanho do cartucho excede o limite");
      add(nodes, new Node(path, source));
    } else throw new IOException("Cartucho contém arquivos não convencionais");
  }

  /** Use a unique existing case-insensitive spelling; ambiguity and symlinks always fail. */
  static File resolve(File base, String path) throws IOException {
    base = SafeStoragePaths.normalize(base);
    File current = base;
    for (String part : path.split("/")) {
      File next = new File(current, part);
      if (current.exists()) {
        if (!current.isDirectory()) throw new IOException("Caminho pai do destino do cartucho não é um diretório");
        File[] children = current.listFiles();
        if (children == null) throw new IOException("Não foi possível ler o diretório de destino dos cartuchos");
        boolean found = false;
        for (File child : children) if (child.getName().equalsIgnoreCase(part)) {
          if (found) throw new IOException("Diretório de destino do cartucho possui conflito de maiúsculas/minúsculas:" + path);
          next = child;
          found = true;
        }
      }
      requirePlainPath(next);
      if (!next.getCanonicalPath().startsWith(base.getCanonicalPath() + File.separator))
        throw new IOException("Caminho de destino do cartucho fora dos limites");
      current = next;
    }
    return current;
  }

  private static void requirePlainPath(File path) throws IOException {
    if (!path.getAbsoluteFile().equals(path.getCanonicalFile()))
      throw new IOException("Caminho do cartucho contém link simbólico ou caminho não padronizado:" + path.getName());
  }

  private static boolean same(File first, File second) throws IOException {
    if (first.length() != second.length()) return false;
    try (InputStream a = new BufferedInputStream(new FileInputStream(first));
        InputStream b = new BufferedInputStream(new FileInputStream(second))) {
      byte[] left = new byte[32768], right = new byte[32768];
      int size;
      while ((size = a.read(left)) != -1) {
        int at = 0, read;
        while (at < size && (read = b.read(right, at, size - at)) > 0) at += read;
        if (at != size) return false;
        for (int i = 0; i < size; i++) if (left[i] != right[i]) return false;
      }
      return b.read() == -1;
    }
  }

  private static void copy(File source, File target) throws IOException {
    long copied = 0;
    try (InputStream input = new BufferedInputStream(new FileInputStream(source));
        FileOutputStream output = new FileOutputStream(target)) {
      byte[] buffer = new byte[32768];
      int n;
      while ((n = input.read(buffer)) != -1) {
        copied += n;
        if (copied > InstallPackagePolicy.MAX_ENTRY_BYTES) throw new IOException("Limites de arquivos do cartucho excedidos");
        output.write(buffer, 0, n);
      }
      if (copied != source.length()) throw new IOException("Cópia de arquivo do cartucho incompleta");
      output.getFD().sync();
    }
  }

  private static final class Node {
    final String path;
    final File source;
    Node(String path, File source) { this.path = path; this.source = source; }
  }
}

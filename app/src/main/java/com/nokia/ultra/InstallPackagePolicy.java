package com.nokia.ultra;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Bounded, Android-independent package staging. No guest drive is modified by recognition. */
public final class InstallPackagePolicy {
  public static final long MAX_ARCHIVE_BYTES = 1024L * 1024L * 1024L;
  public static final long MAX_ENTRY_BYTES = 256L * 1024L * 1024L;
  public static final int MAX_ARCHIVE_ENTRIES = 30000;
  /** Games shell and standalone guest importer are separate registered applications. */
  public static final int NGAGE_CLIENT_UID = 0x20003b78;
  public static final int NGAGE_INSTALLER_UID = 0x20007b38;

  public enum Kind { SIS, NGAGE_CARD, NGAGE2 }

  public interface Progress {
    void update(String stage, int done, int total);
  }

  /** A plan owns only its temporary extraction directory, never the caller's source. */
  public static final class Plan implements AutoCloseable {
    public final Kind kind;
    public final File payload;
    private final File owned;

    private Plan(Kind kind, File payload, File owned) {
      this.kind = kind;
      this.payload = payload;
      this.owned = owned;
    }

    @Override
    public void close() throws IOException {
      if (owned != null && !deleteTree(owned))
        throw new IOException("Não foi possível limpar diretório temporário de instalação:" + owned);
    }
  }

  private InstallPackagePolicy() {}

  /** Use a broad MIME picker plus this suffix filter: .n-gage is often octet-stream. */
  public static boolean acceptsFileName(String name) {
    if (name == null) return false;
    String lower = name.toLowerCase(Locale.ROOT);
    return lower.endsWith(".sis") || lower.endsWith(".sisx")
        || lower.endsWith(".n-gage") || lower.endsWith(".zip");
  }

  public static Plan prepare(File source, File stagingParent, Progress progress) throws IOException {
    if (source == null || !source.exists()) throw new IOException("Arquivo de instalação não existe");
    source = SafeStoragePaths.normalize(source);
    if (source.isDirectory()) {
      validateDirectory(source, source, new long[] {0, 0}, 0);
      File card = NgageCardInstaller.recognize(source);
      if (card != null) return new Plan(Kind.NGAGE_CARD, card, null);
      List<File> packages = new ArrayList<>();
      collect(source, source, packages, new int[] {0}, 0);
      return select(packages, null);
    }
    if (!source.isFile() || source.length() == 0) throw new IOException("Arquivo de instalação vazio ou ilegível");
    String lower = source.getName().toLowerCase(Locale.ROOT);
    if (!lower.endsWith(".zip")) {
      if (source.length() > MAX_ENTRY_BYTES) throw new IOException("Tamanho do arquivo de instalação excede o limite de 256 MB");
      Kind kind = fileKind(lower);
      if (kind == null) throw new IOException("Selecione um arquivo de instalação .sis, .sisx, .n-gage ou .zip");
      return new Plan(kind, source, null);
    }
    if (source.length() > MAX_ARCHIVE_BYTES) throw new IOException("Tamanho do ZIP de instalação excede o limite de 1 GB");
    stagingParent = SafeStoragePaths.normalize(stagingParent);
    ensureDirectory(stagingParent);
    File owned = new File(stagingParent, ".eka-install-" + UUID.randomUUID());
    if (!owned.mkdir()) throw new IOException("Não foi possível criar diretório temporário de instalação autônoma");
    try {
      extract(source, owned, progress);
      File card = NgageCardInstaller.recognize(owned);
      if (card != null) return new Plan(Kind.NGAGE_CARD, card, owned);
      List<File> packages = new ArrayList<>();
      collect(owned, owned, packages, new int[] {0}, 0);
      return select(packages, owned);
    } catch (IOException | RuntimeException error) {
      if (!deleteTree(owned)) error.addSuppressed(new IOException("Não foi possível limpar diretório temporário de instalação:" + owned));
      throw error;
    }
  }

  private static Plan select(List<File> packages, File owned) throws IOException {
    if (packages.size() == 1) {
      File payload = packages.get(0);
      if (payload.length() == 0 || payload.length() > MAX_ENTRY_BYTES)
        throw new IOException("Pacote de instalação vazio ou tamanho excede o limite de 256 MB");
      return new Plan(fileKind(payload.getName().toLowerCase(Locale.ROOT)), payload, owned);
    }
    if (packages.isEmpty())
      throw new IOException("Diretório System ou apps de SIS/SISX, .n-gage ou N-Gage 1ª geração não encontrado");
    throw new IOException("Contém vários pacotes SIS/N-Gage2, escolha um pacote por vez para evitar instalação parcial");
  }

  private static Kind fileKind(String lower) {
    if (lower.endsWith(".sis") || lower.endsWith(".sisx")) return Kind.SIS;
    if (lower.endsWith(".n-gage")) return Kind.NGAGE2;
    return null;
  }

  private static void collect(File base, File directory, List<File> packages,
      int[] count, int depth) throws IOException {
    if (depth > 64) throw new IOException("Nível de diretórios de instalação excede o limite");
    File[] children = directory.listFiles();
    if (children == null) throw new IOException("Não foi possível ler o diretório de instalação:" + directory);
    for (File child : children) {
      if (++count[0] > MAX_ARCHIVE_ENTRIES) throw new IOException("Quantidade de arquivos no diretório de instalação excede o limite");
      SafeStoragePaths.child(base, child);
      if (child.isDirectory()) {
        collect(base, child, packages, count, depth + 1);
      } else if (child.isFile() && fileKind(child.getName().toLowerCase(Locale.ROOT)) != null) {
        packages.add(child);
      }
    }
  }

  private static void validateDirectory(File base, File directory, long[] counts, int depth)
      throws IOException {
    if (depth > 64) throw new IOException("Nível de diretórios de instalação excede o limite");
    File[] children = directory.listFiles();
    if (children == null) throw new IOException("Não foi possível ler o diretório de instalação:" + directory);
    for (File child : children) {
      if (++counts[0] > MAX_ARCHIVE_ENTRIES) throw new IOException("Quantidade de arquivos no diretório de instalação excede o limite");
      SafeStoragePaths.child(base, child);
      if (child.isDirectory()) validateDirectory(base, child, counts, depth + 1);
      else if (child.isFile()) {
        counts[1] += child.length();
        if (child.length() > MAX_ENTRY_BYTES || counts[1] > MAX_ARCHIVE_BYTES)
          throw new IOException("Tamanho do diretório de instalação excede o limite");
      } else throw new IOException("Diretório de instalação contém arquivos não convencionais");
    }
  }

  private static void extract(File archive, File destination, Progress progress) throws IOException {
    // ZipFile validates the central directory, unlike a stream that may accept a truncated ZIP.
    try (ZipFile zip = new ZipFile(archive)) {
      if (zip.size() > MAX_ARCHIVE_ENTRIES) throw new IOException("Quantidade de arquivos no ZIP de instalação excede o limite");
      Enumeration<? extends ZipEntry> entries = zip.entries();
      Map<String, String> paths = new HashMap<>();
      byte[] buffer = new byte[32768];
      long expanded = 0;
      int count = 0;
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        String name = normalizeEntry(entry.getName());
        String[] pieces = name.split("/");
        String current = "";
        for (int i = 0; i < pieces.length; i++) {
          current += (i == 0 ? "" : "/") + pieces[i];
          String key = current.toLowerCase(Locale.ROOT);
          String previous = paths.get(key);
          if (previous == null) paths.put(key, current);
          if (previous != null && !previous.equals(current))
            throw new IOException("O ZIP contém caminhos com conflito de maiúsculas/minúsculas:" + name);
        }
        String key = name.toLowerCase(Locale.ROOT) + "/";
        if (paths.put(key, name) != null) throw new IOException("O ZIP contém caminhos duplicados:" + name);
        File target = new File(destination, name);
        requireContained(destination, target);
        if (entry.isDirectory() || entry.getName().endsWith("\\")) {
          ensureDirectory(target);
        } else {
          if (entry.getSize() > MAX_ENTRY_BYTES) throw new IOException("O tamanho de um único arquivo ZIP excede o limite de 256 MB");
          ensureDirectory(target.getParentFile());
          long bytes = 0;
          CRC32 crc = new CRC32();
          try (InputStream input = new BufferedInputStream(zip.getInputStream(entry));
              FileOutputStream output = new FileOutputStream(target)) {
            int n;
            while ((n = input.read(buffer)) != -1) {
              bytes += n;
              expanded += n;
              if (bytes > MAX_ENTRY_BYTES || expanded > MAX_ARCHIVE_BYTES)
                throw new IOException("Tamanho descompactado do ZIP de instalação excede o limite");
              crc.update(buffer, 0, n);
              output.write(buffer, 0, n);
            }
            if (bytes != entry.getSize() || crc.getValue() != entry.getCrc())
              throw new IOException("Falha na verificação do arquivo de instalação ZIP:" + name);
            output.getFD().sync();
          }
        }
        if (progress != null) progress.update("Identificando e descompactando pacote de instalação", ++count, zip.size());
      }
    }
  }

  static String normalizeEntry(String entry) throws IOException {
    if (entry == null || entry.isEmpty() || entry.length() > 4096 || entry.indexOf('\0') >= 0)
      throw new IOException("Caminho do ZIP vazio ou muito longo");
    String value = entry.replace('\\', '/');
    if (value.startsWith("/") || value.indexOf(':') >= 0)
      throw new IOException("O ZIP contém um caminho absoluto:" + entry);
    String[] parts = value.split("/", -1);
    if (parts.length > 65) throw new IOException("O nível de diretório do ZIP excede o limite");
    StringBuilder result = new StringBuilder();
    for (int i = 0; i < parts.length; i++) {
      String part = parts[i];
      if (part.equals(".") || part.equals("..") || (part.isEmpty() && i != parts.length - 1))
        throw new IOException("O ZIP contém um caminho inválido ou travessia:" + entry);
      if (part.isEmpty()) continue;
      for (int j = 0; j < part.length(); j++)
        if (Character.isISOControl(part.charAt(j))) throw new IOException("Caminho do ZIP contém caracteres de controle");
      if (result.length() > 0) result.append('/');
      result.append(part);
    }
    if (result.length() == 0) throw new IOException("Caminho do ZIP vazio");
    return result.toString();
  }

  /** Atomically publishes a pending N-Gage2 container, preserving an existing same-named import. */
  public static File importNgage2(File source, File driveE) throws IOException {
    source = SafeStoragePaths.normalize(source);
    driveE = SafeStoragePaths.normalize(driveE);
    if (!source.isFile() || source.length() == 0 || source.length() > MAX_ENTRY_BYTES)
      throw new IOException("O pacote de instalação N-Gage2 está vazio, ilegível ou excede o limite de tamanho");
    if (!source.getName().toLowerCase(Locale.ROOT).endsWith(".n-gage"))
      throw new IOException("O pacote de instalação N-Gage2 deve ser um arquivo .n-gage");
    ensureDirectory(driveE);
    File destination = new File(driveE, "n-gage");
    File[] driveChildren = driveE.listFiles();
    if (driveChildren == null) throw new IOException("Não foi possível ler a unidade E:");
    boolean foundDirectory = false;
    for (File child : driveChildren) {
      if (!child.getName().equalsIgnoreCase("n-gage")) continue;
      if (foundDirectory) throw new IOException("E: O diretório do N-Gage possui conflitos de maiúsculas/minúsculas");
      destination = child;
      foundDirectory = true;
    }
    SafeStoragePaths.child(driveE, destination);
    ensureDirectory(destination);
    File target = new File(destination, source.getName());
    requireContained(destination, target);
    File[] pending = destination.listFiles();
    if (pending == null) throw new IOException("Não foi possível ler o diretório de instalação do N-Gage2");
    for (File file : pending)
      if (file.getName().equalsIgnoreCase(source.getName()))
        throw new IOException("O pacote de instalação N-Gage2 de mesmo nome já está em E:\\n-gage; processe-o ou exclua-o no cliente primeiro");
    File temp = new File(destination, ".ngage-import-" + UUID.randomUUID());
    try {
      long bytes = 0;
      try (InputStream input = new BufferedInputStream(new FileInputStream(source));
          FileOutputStream output = new FileOutputStream(temp)) {
        byte[] buffer = new byte[32768];
        int n;
        while ((n = input.read(buffer)) != -1) {
          bytes += n;
          if (bytes > MAX_ENTRY_BYTES) throw new IOException("Tamanho do pacote de instalação N-Gage2 excede o limite");
          output.write(buffer, 0, n);
        }
        if (bytes == 0 || bytes != source.length()) throw new IOException("Cópia do pacote de instalação N-Gage2 incompleta");
        output.getFD().sync();
      }
      if (target.exists() || !temp.renameTo(target)) throw new IOException("Não foi possível importar atomicamente o pacote de instalação do N-Gage2");
      return target;
    } finally {
      if (temp.exists() && !temp.delete()) throw new IOException("Não foi possível limpar arquivos temporários de importação do N-Gage2");
    }
  }

  private static void ensureDirectory(File directory) throws IOException {
    if (directory == null || (!directory.isDirectory() && !directory.mkdirs()))
      throw new IOException("Não foi possible criar diretório de instalação:" + directory);
  }

  private static void requireContained(File base, File target) throws IOException {
    SafeStoragePaths.child(base, target);
  }

  private static boolean deleteTree(File file) {
    if (!file.exists()) return true;
    if (file.isDirectory()) {
      File[] children = file.listFiles();
      if (children == null) return false;
      for (File child : children) if (!deleteTree(child)) return false;
    }
    return file.delete();
  }
}

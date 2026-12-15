package com.nokia.ultra;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Additive firmware installation. The mixed source archive is never an on-device input. */
public final class EkaFirmwareStore {
  public static final String QD_CODE = "rh-29";
  public static final String QD_METADATA = "RH-29:\n  platver: epoc6\n  manufacturer: (c)NMP\n"
      + "  firmcode: RH-29\n  model: N-Gage QD\n  machine-uid: 270512817\n  isolated-drives: false\n";
  private EkaFirmwareStore() {}

  /** Result of the non-destructive old isolated-QD to upstream shared-drive merge. */
  public static final class MigrationResult {
    public final boolean changed, alreadyComplete;
    public final int copiedFiles, preservedConflicts;
    private MigrationResult(boolean changed, boolean alreadyComplete, int copiedFiles, int preservedConflicts) {
      this.changed = changed; this.alreadyComplete = alreadyComplete;
      this.copiedFiles = copiedFiles; this.preservedConflicts = preservedConflicts;
    }
  }

  private static final String SHARED_QD_MARKER = ".qd-shared-drives-v1";

  /**
   * Restore upstream's shared C:/D:/E: before publishing non-isolated device metadata.
   * Every old isolated C/D/E file is copied and SHA-256 verified, then the complete original
   * rh-29 directory is atomically archived at .qd-isolated-drives-backup-v1 outside guest drives.
   * Neither saves nor games are deleted. Shared destination
   * files always win; differing old bytes are additionally retained outside guest drives at
   * .qd-shared-drive-conflicts/<drive>/<relative>.<sha256>. The old .qd-legacy-apps-v1 receipt
   * is historical only and never moves shared files back into rh-29.
   * A failure leaves source files and verified copies intact, without a completion receipt.
   */
  public static synchronized MigrationResult migrateQdSharedDrives(File root) throws IOException {
    root = root.getCanonicalFile();
    directory(root);
    File marker = new File(root, SHARED_QD_MARKER);
    plainPath(marker);
    if (marker.exists()) {
      if (!marker.isDirectory()) throw new IOException("Marca de migração da unidade compartilhada QD inválida:" + marker);
      return new MigrationResult(false, true, 0, 0);
    }
    MigrationState state = new MigrationState(root);
    recoverCopies(state);
    File isolated = existingCaseDirectory(root, "data", "drives", QD_CODE);
    for (String drive : new String[] {"c", "d", "e"}) {
      File target = caseDirectory(root, "data", "drives", drive);
      if (isolated == null) continue;
      File source = existingCaseDirectory(isolated, drive);
      if (source != null) mergeSharedTree(state, source, target, drive, 0);
    }
    archiveIsolated(state, isolated);
    if (!marker.mkdir() && !marker.isDirectory()) throw new IOException("Marca de conclusão da migração da unidade compartilhada QD não gravada");
    return new MigrationResult(state.changed, false, state.copied, state.conflicts);
  }

  /** Whole-directory archival is itself restartable; an unrelated existing backup is never used. */
  private static void archiveIsolated(MigrationState state, File isolated) throws IOException {
    File backup = caseChild(state.root, ".qd-isolated-drives-backup-v1"); plainPath(backup);
    File pending = caseChild(state.root, ".qd-isolated-archive-pending-v1"); plainPath(pending);
    if (pending.exists() && !pending.isDirectory()) throw new IOException("Transação de arquivamento do disco original QD inválida");
    File ready = new File(pending, "ready"); plainPath(ready);
    if (pending.exists() && !ready.exists()) {
      // No reservation can precede ready. Keep unexpected entries rather than guessing ownership.
      if (migrationChildren(pending).length != 0 || !pending.delete())
        throw new IOException("A transação de arquivamento do disco original QD não foi enviada e contém conteúdo desconhecido");
    }
    if (isolated == null) {
      if ((backup.exists() || pending.exists())
          && !(pending.isDirectory() && ready.isDirectory() && backup.isDirectory()))
        throw new IOException("O local de arquivamento do disco original QD possui conteúdo não confirmado, marca de conclusão não emitida");
      return; // A prior atomic rename may have succeeded immediately before interruption.
    }
    if (!pending.exists()) {
      if (backup.exists()) throw new IOException("O local de backup do disco original QD já existe, nenhum arquivo original foi sobrescrito:" + backup);
      if (!pending.mkdir() || !ready.mkdir()) throw new IOException("Não foi possível registrar a transação de arquivamento do disco original QD");
    }
    if (!ready.isDirectory()) throw new IOException("Marca de envio da transação de arquivamento do disco original QD inválida");
    if (!backup.exists() && !backup.mkdir()) throw new IOException("Não foi possível reservar local de backup do disco original QD");
    plainPath(backup); plainPath(isolated);
    if (!backup.isDirectory() || migrationChildren(backup).length != 0)
      throw new IOException("O local de backup do disco original QD está ocupado, não sobrescrito:" + backup);
    // A stale drives/rh-29 directory makes upstream rescan_devices infer isolation again.
    // Rename the complete original outside active drives, including every non-C/D/E extra.
    if (!isolated.renameTo(backup) || isolated.exists() || !backup.isDirectory())
      throw new IOException("O disco original QD foi copiado, mas não pôde ser arquivado; o diretório original foi mantido:" + isolated);
    state.changed = true;
  }

  /** Compatibility entry point; the 0.2.5 shared-to-isolated move is permanently retired. */
  @Deprecated
  public static MigrationResult migrateLegacyQdApps(File root) throws IOException {
    return migrateQdSharedDrives(root);
  }

  private static final class MigrationState {
    final File root;
    boolean changed;
    int copied, conflicts, entries;
    MigrationState(File root) { this.root = root; }
  }

  private static File existingCaseDirectory(File root, String... parts) throws IOException {
    File current = root;
    for (String part : parts) {
      current = caseChild(current, part);
      plainPath(current);
      if (!current.exists()) return null;
      if (!current.isDirectory()) throw new IOException("O caminho da unidade antiga QD não é um diretório:" + current);
    }
    return current;
  }

  private static void mergeSharedTree(MigrationState state, File source, File destination,
      String relative, int depth) throws IOException {
    if (depth > 128 || ++state.entries > 100000) throw new IOException("A profundidade do diretório ou o número de arquivos da unidade antiga QD excede o limite");
    plainPath(source); plainPath(destination);
    if (source.isDirectory()) {
      if (destination.exists() && !destination.isDirectory()) {
        archiveSharedTree(state, source, relative, depth);
      } else {
        directory(destination);
        for (File child : migrationChildren(source))
          mergeSharedTree(state, child, caseChild(destination, child.getName()),
              relative + "/" + child.getName(), depth + 1);
      }
      return;
    }
    if (!source.isFile()) throw new IOException("A unidade antiga QD contém arquivos não suportados:" + source);
    if (destination.exists() && (!destination.isFile() || !sameBytes(source, destination))) {
      archiveSharedFile(state, source, relative);
      return;
    }
    copyVerified(state, source, destination);
  }

  private static void archiveSharedTree(MigrationState state, File source, String relative, int depth)
      throws IOException {
    if (depth > 128) throw new IOException("A profundidade do diretório em conflito QD excede o limite");
    for (File child : migrationChildren(source)) {
      if (++state.entries > 100000) throw new IOException("O número de arquivos em conflito QD excede o limite");
      plainPath(child);
      if (child.isDirectory()) archiveSharedTree(state, child, relative + "/" + child.getName(), depth + 1);
      else if (child.isFile()) archiveSharedFile(state, child, relative + "/" + child.getName());
      else throw new IOException("A unidade antiga QD contém arquivos não suportados:" + child);
    }
  }

  private static void archiveSharedFile(MigrationState state, File source, String relative) throws IOException {
    File backup = caseDirectory(state.root, ".qd-shared-drive-conflicts");
    String[] parts = relative.split("/");
    for (int i = 0; i < parts.length - 1; i++) backup = caseDirectory(backup, parts[i]);
    File destination = caseChild(backup, parts[parts.length - 1] + "." + sha256(source));
    if (destination.exists() && (!destination.isFile() || !sameBytes(source, destination)))
      throw new IOException("O backup de conflito QD já existe e tem conteúdo diferente:" + destination);
    copyVerified(state, source, destination);
    state.conflicts++;
  }

  private static final String COPY_PENDING = ".qd-shared-drive-pending-v1";

  private static void copyVerified(MigrationState state, File source, File destination) throws IOException {
    String expected = sha256(source);
    if (!destination.exists()) {
      File pending = caseDirectory(state.root, COPY_PENDING);
      File transaction = new File(pending, "copy-" + UUID.randomUUID());
      if (!transaction.mkdir()) throw new IOException("Não foi possível criar a transação de cópia de arquivo QD");
      File staged = new File(transaction, "content");
      try (InputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(staged)) {
        byte[] buffer = new byte[32768]; int n;
        while ((n = input.read(buffer)) != -1) output.write(buffer, 0, n);
        output.getFD().sync();
      }
      if (!expected.equals(sha256(staged)) || !expected.equals(sha256(source)))
        throw new IOException("O arquivo antigo QD mudou durante a cópia:" + source);
      String relative = destination.getCanonicalPath().substring(state.root.getCanonicalPath().length() + 1);
      try (FileOutputStream bytes = new FileOutputStream(new File(transaction, "record"));
           DataOutputStream record = new DataOutputStream(bytes)) {
        record.writeUTF(relative); record.writeUTF(expected); record.flush(); bytes.getFD().sync();
      }
      if (!new File(transaction, "ready").mkdir()) throw new IOException("Não foi possível enviar transação de cópia de arquivo QD");
      if (publishNew(staged, destination)) { state.copied++; state.changed = true; }
      if (destination.isFile() && expected.equals(sha256(destination))) finishCopy(transaction);
    }
    plainPath(destination);
    if (!destination.isFile() || !expected.equals(sha256(destination)) || !expected.equals(sha256(source)))
      throw new IOException("Falha na verificação do destino da mesclagem de arquivos QD, arquivo fonte mantido:" + source);
  }

  /**
   * The app serializes storage writes. Exclusively reserve an absent path, then atomically rename
   * a fully synced stage over our empty reservation. Never stream into an active game file.
   * The durable ready transaction lets the next launch recover a kill between these operations.
   */
  private static boolean publishNew(File staged, File destination) throws IOException {
    plainPath(destination); plainPath(staged);
    if (!destination.createNewFile()) return false;
    plainPath(destination);
    if (!destination.isFile() || destination.length() != 0)
      throw new IOException("O local reservado para novos arquivos QD mudou, não sobrescrito:" + destination);
    if (!staged.renameTo(destination)) throw new IOException("Não foi possível publicar arquivo QD atomicamente, mantendo transação para tentar novamente:" + destination);
    return true;
  }

  private static void recoverCopies(MigrationState state) throws IOException {
    File pending = caseChild(state.root, COPY_PENDING); plainPath(pending);
    if (!pending.exists()) return;
    if (!pending.isDirectory()) throw new IOException("Diretório da transação de cópia de arquivos QD inválido");
    for (File transaction : migrationChildren(pending)) {
      plainPath(transaction);
      if (!transaction.isDirectory() || !transaction.getName().matches("copy-[0-9a-f-]{36}"))
        throw new IOException("Transação de cópia de arquivos QD inválida:" + transaction);
      File ready = new File(transaction, "ready"); plainPath(ready);
      if (!ready.exists()) { finishCopy(transaction); continue; }
      if (!ready.isDirectory()) throw new IOException("Marca de envio da transação de cópia de arquivos QD inválida");
      File record = new File(transaction, "record"), staged = new File(transaction, "content");
      plainPath(record); plainPath(staged);
      String relative, expected;
      try (DataInputStream input = new DataInputStream(new FileInputStream(record))) {
        relative = input.readUTF(); expected = input.readUTF();
        if (input.read() != -1) throw new IOException("A transação de cópia de arquivos QD contém dados adicionais");
      }
      if (!expected.matches("[0-9a-f]{64}") || relative.isEmpty() || relative.startsWith("/")
          || relative.contains("\\") || relative.indexOf(0) >= 0) throw new IOException("Caminho da transação de cópia de arquivos QD inválido");
      String[] parts = relative.split("/", -1);
      for (String part : parts) if (part.isEmpty() || part.equals(".") || part.equals(".."))
        throw new IOException("Caminho da transação de cópia de arquivos QD fora dos limites");
      if (!(parts[0].equalsIgnoreCase(".qd-shared-drive-conflicts")
          || (parts.length >= 4 && parts[0].equalsIgnoreCase("data")
              && parts[1].equalsIgnoreCase("drives") && parts[2].matches("(?i)[cde]"))))
        throw new IOException("O destino da transação de cópia de arquivos QD não pertence à unidade compartilhada");
      File destination = state.root;
      for (int i = 0; i < parts.length; i++) {
        destination = caseChild(destination, parts[i]); plainPath(destination);
        if (i < parts.length - 1 && !destination.isDirectory())
          throw new IOException("O diretório pai de destino da transação de cópia de arquivos QD mudou");
      }
      if (destination.isFile() && expected.equals(sha256(destination))) { finishCopy(transaction); continue; }
      if (!staged.isFile() || !expected.equals(sha256(staged)))
        throw new IOException("Falta arquivo temporário completo na transação QD não concluída, disco original mantido");
      if (destination.exists()) {
        if (!destination.isFile() || destination.length() != 0) {
          // A nonempty existing user file always wins; normal merge archives the original source.
          finishCopy(transaction); continue;
        }
        // An interruption may leave our empty reservation. Preserve even an ambiguous empty
        // user version outside guest drives before recovering the complete verified content.
        File empties = caseDirectory(state.root, ".qd-shared-drive-empty-recovery-v1");
        File savedEmpty = new File(empties, transaction.getName()); plainPath(savedEmpty);
        if (!savedEmpty.createNewFile() && (!savedEmpty.isFile() || savedEmpty.length() != 0))
          throw new IOException("O local de backup para recuperação de arquivo vazio QD já existe e é diferente, não sobrescrito");
        try (FileOutputStream saved = new FileOutputStream(savedEmpty, true)) { saved.getFD().sync(); }
        if (!savedEmpty.isFile() || savedEmpty.length() != 0
            || !sha256(savedEmpty).equals(sha256(destination)) || !expected.equals(sha256(staged)))
          throw new IOException("Falha na verificação do backup ou conteúdo temporário da recuperação de arquivo vazio QD");
        plainPath(destination);
        if (!destination.isFile() || destination.length() != 0 || !staged.renameTo(destination))
          throw new IOException("Falha na recuperação de arquivo reservado vazio QD, mantendo transação para tentar novamente");
      } else if (!publishNew(staged, destination)) {
        throw new IOException("O destino da recuperação de arquivos QD apareceu, mantendo transação para tentar novamente");
      }
      if (!destination.isFile() || !expected.equals(sha256(destination)))
        throw new IOException("Falha na verificação do destino da recuperação de arquivos QD");
      state.changed = true; state.copied++;
      finishCopy(transaction);
    }
  }

  /** Delete only our known temporary entries, never recursively remove unknown files. */
  private static void finishCopy(File transaction) throws IOException {
    for (File child : migrationChildren(transaction)) {
      plainPath(child);
      if (!(child.getName().equals("content") || child.getName().equals("record") || child.getName().equals("ready")))
        throw new IOException("A transação QD contém arquivos desconhecidos, não limpos:" + child);
      if (child.getName().equals("ready") ? !child.isDirectory() : !child.isFile())
        throw new IOException("O tipo de arquivo da transação QD mudou, não limpo:" + child);
    }
    // Retire the committed state first. A kill during cleanup must never leave ready without stage.
    for (String name : new String[] {"ready", "content", "record"}) {
      File child = new File(transaction, name); plainPath(child);
      if (child.exists() && !child.delete()) throw new IOException("Não foi possível limpar a transação de arquivo concluída do QD:" + child);
    }
    if (!transaction.delete()) throw new IOException("Não foi possível limpar o diretório de transações concluídas do QD");
  }

  private static boolean sameBytes(File a, File b) throws IOException {
    return a.length() == b.length() && sha256(a).equals(sha256(b));
  }

  private static String sha256(File file) throws IOException {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      try (InputStream input = new FileInputStream(file)) {
        byte[] buffer = new byte[32768]; int n;
        while ((n = input.read(buffer)) != -1) digest.update(buffer, 0, n);
      }
      StringBuilder result = new StringBuilder();
      for (byte value : digest.digest()) result.append(String.format(Locale.ROOT, "%02x", value & 255));
      return result.toString();
    } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
  }

  private static File[] migrationChildren(File parent) throws IOException {
    plainPath(parent);
    File[] files = parent.listFiles();
    if (files == null) throw new IOException("Não foi possible ler o diretório de migração do QD:" + parent);
    Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
    return files;
  }

  private static List<File> caseMatches(File parent, String name) throws IOException {
    List<File> result = new ArrayList<>();
    for (File child : migrationChildren(parent)) if (name.equalsIgnoreCase(child.getName())) {
      plainPath(child); result.add(child);
    }
    return result;
  }

  private static File caseChild(File parent, String name) throws IOException {
    List<File> matches = caseMatches(parent, name);
    if (matches.size() > 1) throw new IOException("Conflito de maiúsculas/minúsculas no destino QD, mantendo arquivo original para tentar novamente:" + parent + "/" + name);
    return matches.isEmpty() ? new File(parent, name) : matches.get(0);
  }

  private static File caseDirectory(File root, String... parts) throws IOException {
    File current = root;
    for (String part : parts) {
      current = caseChild(current, part); plainPath(current); directory(current);
    }
    return current;
  }

  private static void plainPath(File file) throws IOException {
    if (!file.getAbsoluteFile().equals(file.getCanonicalFile()))
      throw new IOException("A migração QD recusou link simbólico ou alias de caminho:" + file);
  }

  /** Install only absent files; publish device metadata last, before native initialization. */
  public static void installQd(File root, InputStream preset) throws IOException {
    File data = new File(root, "data");
    File metadata = new File(data, "devices.yml");
    String existing = metadata.exists() ? new String(read(metadata), StandardCharsets.UTF_8) : "";
    // Reject incompatible existing QD metadata before publishing any firmware files.
    String merged = withQdDevice(existing);
    File rom = new File(data, "roms/rh-29/SYM.ROM");
    File menu = new File(data, "drives/z/rh-29/system/apps/menu/menu.app");
    File marker = new File(root, ".qd-firmware-v1");
    if (marker.isFile() && rom.isFile() && rom.length() == 19464192L && menu.isFile()) {
      preset.close();
    } else {
      extractMissing(root, preset, true);
    }
    if (!rom.isFile() || rom.length() != 19464192L || !menu.isFile())
      throw new IOException("O firmware do N-Gage QD não possui ROM RH-29 ou apps do sistema");
    migrateQdSharedDrives(root);
    if (!merged.equals(existing)) atomic(metadata, merged.getBytes(StandardCharsets.UTF_8));
    if (!marker.exists()) atomic(marker, "RH-29 04.24 shared\n".getBytes(StandardCharsets.UTF_8));
  }

  /** The asset is the inspected installer/client package closure, without user games or licenses. */
  public static void repairNgage2Client(File root, InputStream preset) throws IOException {
    File marker = new File(root, ".ngage2-client-v1");
    if (marker.isFile()
        && new File(root, "data/drives/c/sys/bin/ngiinstaller.exe").isFile()
        && new File(root, "data/drives/e/sys/bin/ngiplay0x20003b78.exe").isFile()) {
      preset.close();
      return;
    }
    extractMissing(root, preset, false);
    atomic(marker, "Games 20003B78 / Installer 20007B38\n".getBytes(StandardCharsets.UTF_8));
  }

  static String withQdDevice(String existing) throws IOException {
    String[] lines = existing.split("\n", -1);
    int start = -1, end = lines.length, isolationLine = -1;
    boolean epoc6 = false, machine = false;
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i];
      if (line.isEmpty() || line.trim().isEmpty() || line.trim().startsWith("#")) continue;
      if (!Character.isWhitespace(line.charAt(0))) {
        boolean header = line.trim().matches("(?i)(?:RH-29|\"RH-29\"|'RH-29'):\\s*(?:#.*)?");
        if (header) {
          if (start >= 0) throw new IOException("Múltiplos metadados de dispositivos RH-29 existentes, configuração não sobrescrita");
          start = i;
        } else if (start >= 0 && end == lines.length) end = i;
      }
    }
    if (start < 0)
      return existing + (existing.isEmpty() || existing.endsWith("\n") ? "" : "\n") + QD_METADATA;
    for (int i = start + 1; i < end; i++) {
      String value = lines[i].trim().split("#", 2)[0].trim();
      if (value.startsWith("platver:")) {
        if (epoc6 || !value.matches("platver:\\s*epoc6"))
          throw new IOException("Versão do Symbian do RH-29 existente não corresponde, configuração de firmware não sobrescrita");
        epoc6 = true;
      } else if (value.startsWith("machine-uid:")) {
        if (machine || !value.matches("machine-uid:\\s*270512817"))
          throw new IOException("UID do aparelho RH-29 existente não corresponde, configuração de firmware não sobrescrita");
        machine = true;
      } else if (value.startsWith("isolated-drives:")) {
        if (isolationLine >= 0 || !value.matches("isolated-drives:\\s*(?:true|false)"))
          throw new IOException("Metadados da unidade RH-29 existente inválidos, configuração não sobrescrita");
        isolationLine = i;
      }
    }
    if (!epoc6 || !machine)
      throw new IOException("Identidade do firmware do RH-29 existente incompleta, unidade de usuário ou configuração de dispositivo não sobrescrita");
    if (isolationLine >= 0) {
      lines[isolationLine] = lines[isolationLine].replaceFirst("(isolated-drives:\\s*)true(?=\\s|$)", "$1false");
      return String.join("\n", lines);
    }
    String newline = lines[start].endsWith("\r") ? "\r\n" : "\n";
    String prefix = String.join("\n", Arrays.copyOfRange(lines, 0, end));
    String suffix = String.join("\n", Arrays.copyOfRange(lines, end, lines.length));
    return prefix + (prefix.endsWith("\n") ? "" : newline) + "  isolated-drives: false" + newline + suffix;
  }

  private static void extractMissing(File root, InputStream preset, boolean qd) throws IOException {
    directory(root);
    File stage = new File(root, ".firmware-" + UUID.randomUUID());
    directory(stage);
    try {
      Set<String> seen = new HashSet<>();
      int entries = 0;
      long total = 0;
      try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(preset))) {
        ZipEntry entry;
        byte[] buffer = new byte[32768];
        while ((entry = zip.getNextEntry()) != null) {
          if (++entries > 30000) throw new IOException("Quantidade de arquivos de recursos de firmware excede o limite");
          String name = InstallPackagePolicy.normalizeEntry(entry.getName());
          if (!seen.add(name.toLowerCase(Locale.ROOT))) throw new IOException("Recurso de firmware contém caminhos duplicados:" + name);
          boolean allowed = qd
              ? name.equals("data/devices.yml") || name.startsWith("data/roms/rh-29/")
                  || name.startsWith("data/drives/z/rh-29/")
              : name.startsWith("data/drives/c/") || name.startsWith("data/drives/e/");
          if (!allowed) throw new IOException("Recurso de firmware contém caminho de dispositivo não permitido:" + name);
          File staged = contained(stage, name);
          if (entry.isDirectory()) { directory(staged); continue; }
          directory(staged.getParentFile());
          long bytes = 0;
          try (FileOutputStream output = new FileOutputStream(staged)) {
            int n;
            while ((n = zip.read(buffer)) != -1) {
              total += n;
              bytes += n;
              if (bytes > 256L * 1024 * 1024 || total > 512L * 1024 * 1024)
                throw new IOException("Tamanho descompactado dos recursos de firmware excede o limite");
              output.write(buffer, 0, n);
            }
            output.getFD().sync();
          }
          zip.closeEntry(); // Includes CRC verification before publication.
        }
      }
      if (entries == 0) throw new IOException("Recurso de firmware vazio");
      publishMissing(stage, stage, root, qd);
    } finally {
      if (!deleteTree(stage)) throw new IOException("Não foi possível limpar diretório temporário do firmware:" + stage);
    }
  }

  private static void publishMissing(File base, File directory, File root, boolean qd) throws IOException {
    File[] files = directory.listFiles();
    if (files == null) throw new IOException("Não foi possível ler o diretório temporário do firmware");
    for (File file : files) {
      if (file.isDirectory()) { publishMissing(base, file, root, qd); continue; }
      String relative = base.toURI().relativize(file.toURI()).getPath();
      if (qd && relative.equals("data/devices.yml")) continue;
      File destination = contained(root, relative);
      if (destination.exists()) {
        if (!destination.isFile()) throw new IOException("O destino do arquivo de firmware não é um arquivo comum:" + relative);
        continue;
      }
      directory(destination.getParentFile());
      if (!file.renameTo(destination) && !destination.isFile())
        throw new IOException("Não foi possível publicar arquivos de firmware:" + relative);
    }
  }

  private static File contained(File root, String name) throws IOException {
    File target = new File(root, name);
    if (!target.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator))
      throw new IOException("Caminho de firmware fora dos limites:" + name);
    return target;
  }
  private static void directory(File directory) throws IOException {
    if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory())
      throw new IOException("Não foi possível criar diretório de firmware:" + directory);
  }
  private static byte[] read(File file) throws IOException {
    if (file.length() > 1024 * 1024) throw new IOException("O tamanho dos metadados do dispositivo excede o limite");
    try (InputStream input = new FileInputStream(file); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      byte[] bytes = new byte[8192]; int n;
      while ((n = input.read(bytes)) >= 0) output.write(bytes, 0, n);
      return output.toByteArray();
    }
  }
  private static void atomic(File target, byte[] bytes) throws IOException {
    File temp = new File(target.getParentFile(), ".device-" + UUID.randomUUID());
    try {
      try (FileOutputStream output = new FileOutputStream(temp)) { output.write(bytes); output.getFD().sync(); }
      if (!temp.renameTo(target)) throw new IOException("Não foi possível publicar metadados do dispositivo QD");
    } finally { if (temp.exists()) temp.delete(); }
  }
  private static boolean deleteTree(File file) {
    if (file.isDirectory()) {
      File[] children = file.listFiles();
      if (children == null) return false;
      for (File child : children) if (!deleteTree(child)) return false;
    }
    return !file.exists() || file.delete();
  }
}

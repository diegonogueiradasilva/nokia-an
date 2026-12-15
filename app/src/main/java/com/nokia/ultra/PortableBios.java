package com.nokia.ultra;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Prepares only the firmware explicitly supplied with this project's console integration. */
final class PortableBios {
  interface Assets { InputStream open(String name) throws IOException; }
  static final String FDS_SHA256 = "99c18490ed9002d9c6d999b9d8d15be5c051bdfa7cc7e73318053c9a994b0178";
  private PortableBios() {}

  static File prepare(File filesDir, Assets assets) throws IOException {
    File directory = new File(filesDir.getCanonicalFile(), "console-system");
    if (!directory.getAbsoluteFile().equals(directory.getCanonicalFile())) throw new IOException("O diretório do BIOS contém um link simbólico");
    if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Não foi possível criar o diretório do BIOS");
    File target = new File(directory, "disksys.rom");
    if (!target.getAbsoluteFile().equals(target.getCanonicalFile())) throw new IOException("O arquivo de BIOS contém um link simbólico");
    // User imports take priority; a damaged custom file is reported rather than overwritten.
    if (target.exists()) {
      if (!target.isFile() || target.length() != 8192) throw new IOException("O tamanho de disksys.rom deve ser 8192 bytes, reimporte");
      return directory;
    }
    File temp = File.createTempFile("fds-bios-", ".tmp", directory);
    try {
      MessageDigest digest;
      try { digest = MessageDigest.getInstance("SHA-256"); }
      catch (NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
      int total = 0;
      try (InputStream input = assets.open("portable-bios/disksys.rom"); FileOutputStream output = new FileOutputStream(temp)) {
        if (input == null) throw new IOException("FDS BIOS integrado não existe");
        byte[] bytes = new byte[4096]; int n;
        while ((n = input.read(bytes)) != -1) {
          if (n > 8192 - total) throw new IOException("Tamanho do FDS BIOS integrado incorreto");
          digest.update(bytes, 0, n); output.write(bytes, 0, n); total += n;
        }
        output.getFD().sync();
      }
      StringBuilder hex = new StringBuilder(); for (byte b : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
      if (total != 8192 || !FDS_SHA256.equals(hex.toString())) throw new IOException("Falha na verificação do FDS BIOS integrado");
      if (!temp.renameTo(target)) throw new IOException("Não foi possível preparar BIOS FDS");
      return directory;
    } finally { if (temp.exists()) temp.delete(); }
  }
}

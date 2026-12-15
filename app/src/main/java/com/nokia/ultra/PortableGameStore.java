package com.nokia.ultra;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Private, Android-independent store for small-console ROMs and original WIE ZIP packages. */
public final class PortableGameStore {
  public static final String CONSOLE = "console";
  public static final String KOREAN = "korean";
  public static final long MAX_BYTES = 128L * 1024 * 1024;
  public static final int MAX_ZIP_ENTRIES = 4096;

  private static final String[] CONSOLE_EXTENSIONS = {
      "nes", "fds", "sfc", "smc", "gb", "gbc", "gba", "md", "gen", "bin", "pce"};
  private final File root, items, saves, staging;
  private final String category;

  /** A committed item. Only one of rom and packageFile is non-null. */
  public static final class Entry {
    public final String id, title, system;
    public final File rom, packageFile;
    public final long size;
    private Entry(String id, String title, String system, File rom, File packageFile, long size) {
      this.id = id; this.title = title; this.system = system;
      this.rom = rom; this.packageFile = packageFile; this.size = size;
    }
  }

  /** category must be exactly {@link #CONSOLE} or {@link #KOREAN}. */
  public PortableGameStore(File filesDir, String category) {
    if (filesDir == null || (!CONSOLE.equals(category) && !KOREAN.equals(category)))
      throw new IllegalArgumentException("filesDir/category invalid");
    this.category = category;
    try {
      File base = filesDir.getCanonicalFile();
      root = child(base, "portable-games");
      File cat = child(root, category);
      items = child(cat, "items"); saves = child(cat, "saves"); staging = child(cat, ".staging");
    } catch (IOException e) { throw new IllegalArgumentException("filesDir invalid", e); }
  }

  /** Caller owns the input stream. ZIP packages are retained byte-for-byte for WIE. */
  public synchronized Entry importPackage(InputStream input, String filename) throws IOException {
    if (input == null) throw new IllegalArgumentException("input == null");
    String name = baseName(filename);
    verifyRoots();
    File temp = child(staging, "import-" + UUID.randomUUID()); ensureDir(temp);
    try {
      File source = child(temp, "source.tmp");
      long sourceSize = copyBounded(input, source, MAX_BYTES);
      String ext = extension(name);
      String system;
      String title = stripExtension(name);
      File payload;
      long payloadSize;
      String digest;
      if (CONSOLE.equals(category)) {
        if ("zip".equals(ext)) {
          ZipChoice choice = extractUniqueRom(source, temp);
          system = systemFor(choice.extension);
          title = stripExtension(choice.name);
          payload = choice.file; payloadSize = choice.size; digest = sha256(payload);
        } else {
          system = systemFor(ext);
          payload = child(temp, "payload." + ext);
          if (!source.renameTo(payload)) copyFile(source, payload, MAX_BYTES);
          payloadSize = payload.length(); digest = sha256(payload);
        }
      } else {
        if (!"zip".equals(ext)) throw new IOException("Jogos WIE da versão coreana devem ser o arquivo ZIP original");
        validateZip(source, true);
        system = "WIE"; payload = source; payloadSize = sourceSize; digest = sha256(payload);
      }
      String id = digest;
      File existing = child(items, id);
      if (existing.exists()) { deleteTree(temp); return readEntry(existing); }
      Properties metadata = new Properties();
      metadata.setProperty("id", id);
      metadata.setProperty("title", title);
      metadata.setProperty("system", system);
      metadata.setProperty("size", Long.toString(payloadSize));
      metadata.setProperty("file", CONSOLE.equals(category) ? "rom." + ("zip".equals(ext) ? payload.getName().substring("payload.".length()) : ext) : "package.zip");
      // Normalize the console payload name before moving the staged directory.
      String storedName = CONSOLE.equals(category) ? "rom." + extension(payload.getName()) : "package.zip";
      if (!payload.getName().equals(storedName)) {
        File normalized = child(temp, storedName);
        if (!payload.renameTo(normalized)) throw new IOException("Não foi possível organizar os arquivos do jogo");
        payload = normalized;
      }
      metadata.setProperty("file", storedName);
      writePropertiesAtomic(child(temp, "entry.properties"), metadata);
      if (!source.equals(payload) && source.exists() && !source.delete()) throw new IOException("Não foi possível limpar arquivos temporários");
      if (existing.exists()) { deleteTree(temp); return readEntry(existing); }
      if (!temp.renameTo(existing)) throw new IOException("Não foi possível enviar os arquivos do jogo");
      return readEntry(existing);
    } finally { if (temp.exists()) deleteTree(temp); }
  }

  public synchronized List<Entry> list() throws IOException {
    verifyRoots();
    File[] dirs = items.listFiles();
    if (dirs == null) throw new IOException("Não foi possible ler o diretório do jogo");
    List<Entry> result = new ArrayList<>();
    for (File dir : dirs) {
      requirePlain(dir);
      if (!dir.isDirectory()) throw new IOException("Diretório de jogos corrompido");
      result.add(readEntry(dir));
    }
    Collections.sort(result, (left, right) -> {
      int titleOrder = String.CASE_INSENSITIVE_ORDER.compare(left.title, right.title);
      return titleOrder != 0 ? titleOrder : left.id.compareTo(right.id);
    });
    return Collections.unmodifiableList(result);
  }

  /** Removes the selected package and its isolated save directory; never touches other IDs. */
  public synchronized void remove(String id) throws IOException {
    Entry entry = find(id);
    File item = child(items, entry.id);
    File save = child(saves, entry.id);
    validateTree(item);
    if (save.exists()) validateTree(save);
    if (!deleteTree(item)) throw new IOException("Não foi possível excluir os arquivos do jogo");
    if (save.exists() && !deleteTree(save)) throw new IOException("Não foi possível excluir o save do jogo");
  }

  /** Returns/creates this game's private save directory. */
  public synchronized File saveDirectory(String id) throws IOException {
    find(id);
    File save = child(saves, id); ensureDir(save); return save;
  }

  private Entry find(String id) throws IOException {
    verifyRoots();
    checkedId(id);
    File dir = child(items, id);
    if (!dir.isDirectory()) throw new IOException("O jogo não existe");
    return readEntry(dir);
  }

  private Entry readEntry(File dir) throws IOException {
    String id = checkedId(dir.getName()); requirePlain(dir);
    File record = child(dir, "entry.properties"); requirePlain(record);
    Properties p = new Properties();
    try (InputStream in = new FileInputStream(record)) { p.load(in); }
    if (!id.equals(p.getProperty("id"))) throw new IOException("Índice de jogos corrompido");
    String filename = p.getProperty("file", "");
    if (!filename.matches("(?:rom\\.(?:nes|fds|sfc|smc|gb|gbc|gba|md|gen|bin|pce)|package\\.zip)"))
      throw new IOException("Índice de arquivo do jogo inválido");
    File payload = child(dir, filename); requirePlain(payload);
    if (!payload.isFile() || payload.length() != parseSize(p.getProperty("size"))) throw new IOException("Arquivos do jogo ausentes ou com tamanho incorreto");
    String title = p.getProperty("title", "");
    String system = p.getProperty("system", "");
    boolean consoleItem = CONSOLE.equals(category);
    boolean knownConsoleSystem = "FC".equals(system) || "SFC".equals(system)
        || "GB".equals(system) || "GBC".equals(system) || "GBA".equals(system)
        || "MD".equals(system) || "PCE".equals(system);
    if (consoleItem != filename.startsWith("rom.") || title.isEmpty()
        || (consoleItem && !knownConsoleSystem)
        || (!consoleItem && !"WIE".equals(system))) throw new IOException("Informações do jogo inválidas");
    return new Entry(id, title, system, consoleItem ? payload : null, consoleItem ? null : payload, payload.length());
  }

  private static final class ZipChoice { final File file; final String extension, name; final long size; ZipChoice(File f,String e,String n,long s){file=f;extension=e;name=n;size=s;} }
  private ZipChoice extractUniqueRom(File archive, File temp) throws IOException {
    validateZip(archive, false);
    int count = 0; String ext = null, selectedName = null; long size = 0, total = 0; int entries = 0;
    try (ZipInputStream zin = new ZipInputStream(new FileInputStream(archive))) {
      ZipEntry ze;
      while ((ze = zin.getNextEntry()) != null) {
        if (++entries > MAX_ZIP_ENTRIES) throw new IOException("Muitas entradas no arquivo ZIP");
        validateEntryName(ze.getName());
        if (ze.isDirectory()) {
          byte[] buffer = new byte[32768]; int n;
          while ((n = zin.read(buffer)) != -1) {
            if (n == 0) continue;
            if (n > MAX_BYTES - total) throw new IOException("Tamanho total descompactado do ZIP excede 128 MB");
            total += n;
          }
          zin.closeEntry();
          continue;
        }
        String e = extension(zipBaseName(ze.getName()));
        boolean candidate = isConsoleExtension(e);
        File out = null; FileOutputStream output = null;
        if (candidate) {
          if (++count > 1) throw new IOException("O ZIP contém múltiplas ROMs, importe apenas um jogo por vez");
          ext = e; selectedName = zipBaseName(ze.getName()); out = child(temp, "payload." + e); output = new FileOutputStream(out);
        }
        try {
          byte[] buffer = new byte[32768]; int n;
          while ((n = zin.read(buffer)) != -1) {
            if (n == 0) continue;
            if (n > MAX_BYTES - total) throw new IOException("Tamanho total descompactado do ZIP excede 128 MB");
            total += n;
            if (output != null) { size += n; output.write(buffer,0,n); }
          }
        } finally { if (output != null) output.close(); }
        zin.closeEntry();
      }
    }
    if (count != 1) throw new IOException("Nenhum arquivo ROM suportado foi encontrado no ZIP");
    return new ZipChoice(child(temp, "payload." + ext), ext, selectedName, size);
  }

  /** Validates every archive member and enforces expanded limits before accepting the ZIP. */
  private static void validateZip(File archive, boolean requireNonEmpty) throws IOException {
    int count = 0; long total = 0;
    try (ZipFile zip = new ZipFile(archive)) {
      java.util.Enumeration<? extends ZipEntry> all = zip.entries();
      while (all.hasMoreElements()) {
        ZipEntry entry = all.nextElement();
        if (++count > MAX_ZIP_ENTRIES) throw new IOException("Muitas entradas no arquivo ZIP");
        validateEntryName(entry.getName());
        try (InputStream in = zip.getInputStream(entry)) {
          byte[] buffer = new byte[32768]; int n;
          while ((n=in.read(buffer))!=-1) {
            if (n==0) continue;
            if (n > MAX_BYTES - total) throw new IOException("Tamanho total descompactado do ZIP excede 128 MB");
            total += n;
          }
        }
      }
    } catch (java.util.zip.ZipException e) { throw new IOException("Arquivo ZIP corrompido ou formato inválido", e); }
    if (requireNonEmpty && count == 0) throw new IOException("Pacote ZIP WIE está vazio");
  }

  private static void validateEntryName(String name) throws IOException {
    if (name == null || name.isEmpty() || name.length() > 4096 || name.indexOf('\0') >= 0 || name.indexOf(':') >= 0)
      throw new IOException("Caminho do ZIP inválido");
    String normalized = name.replace('\\','/');
    if (normalized.startsWith("/") || normalized.matches("(?i)^[a-z]:.*")) throw new IOException("Caminho do ZIP fora dos limites");
    String[] parts = normalized.split("/", -1);
    for (int i = 0; i < parts.length; i++) {
      String part = parts[i];
      boolean trailingDirectorySeparator = i == parts.length - 1 && part.isEmpty();
      if (part.equals("..") || part.equals(".") || (part.isEmpty() && !trailingDirectorySeparator))
        throw new IOException("Caminho do ZIP fora dos limites ou formato inválido");
    }
  }

  private static String systemFor(String ext) throws IOException {
    switch (ext) {
      case "nes": case "fds": return "FC";
      case "sfc": case "smc": return "SFC";
      case "gb": return "GB";
      case "gbc": return "GBC";
      case "gba": return "GBA";
      case "md": case "gen": case "bin": return "MD";
      case "pce": return "PCE";
      default: throw new IOException("Formato de ROM de console não suportado: " + ext);
    }
  }
  private static boolean isConsoleExtension(String e) { for (String allowed:CONSOLE_EXTENSIONS) if (allowed.equals(e)) return true; return false; }
  private static String extension(String name) { int dot=name.lastIndexOf('.'); return dot < 0 ? "" : name.substring(dot+1).toLowerCase(Locale.ROOT); }
  private static String stripExtension(String name) { int dot=name.lastIndexOf('.'); return dot > 0 ? name.substring(0,dot) : name; }
  private static String baseName(String name) throws IOException {
    if (name == null || name.length() > 4096 || name.matches("(?s).*\\p{Cntrl}.*")
        || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0)
      throw new IOException("Nome de arquivo inválido");
    if (name.isEmpty() || name.equals(".") || name.equals("..")) throw new IOException("Nome de arquivo inválido");
    return name;
  }
  private static String zipBaseName(String name) throws IOException {
    String normalized = name.replace('\\', '/');
    String base = normalized.substring(normalized.lastIndexOf('/') + 1);
    if (base.isEmpty() || base.equals(".") || base.equals("..")) throw new IOException("Nome de arquivo ZIP inválido");
    return base;
  }
  private static String checkedId(String id) throws IOException { if (id==null || !id.matches("[0-9a-f]{64}")) throw new IOException("ID do jogo inválido"); return id; }
  private static long parseSize(String s) throws IOException { try { long n=Long.parseLong(s); if(n<0||n>MAX_BYTES) throw new Exception(); return n; } catch(Exception e){ throw new IOException("Índice do tamanho do jogo inválido",e); } }
  private static String sha256(File f) throws IOException {
    try { MessageDigest md=MessageDigest.getInstance("SHA-256"); try(InputStream in=new FileInputStream(f)){ byte[] b=new byte[32768]; int n; while((n=in.read(b))!=-1) md.update(b,0,n); } StringBuilder out=new StringBuilder(); for(byte v:md.digest()) out.append(String.format(Locale.ROOT,"%02x",v&255)); return out.toString(); }
    catch(NoSuchAlgorithmException e){ throw new IOException(e); }
  }
  private static long copyBounded(InputStream in,File out,long max) throws IOException { long total=0; try(FileOutputStream os=new FileOutputStream(out)){ byte[] b=new byte[32768]; int n; while((n=in.read(b))!=-1){ if(n==0) continue; total+=n; if(total>max) throw new IOException("Arquivo de entrada excede 128 MB"); os.write(b,0,n); } os.getFD().sync(); } return total; }
  private static void copyFile(File from,File to,long max) throws IOException { try(InputStream in=new FileInputStream(from)){ copyBounded(in,to,max); } }
  private static void writePropertiesAtomic(File file,Properties p) throws IOException { File temp=new File(file.getParentFile(),"meta-"+UUID.randomUUID()+".tmp"); try(FileOutputStream out=new FileOutputStream(temp)){p.store(out,"portable game");out.getFD().sync();} if(!temp.renameTo(file)) throw new IOException("Não foi possível salvar o índice do jogo"); }
  private void verifyRoots() throws IOException {
    ensureDir(root); ensureDir(items); ensureDir(saves); ensureDir(staging);
    requirePlain(root); requirePlain(items); requirePlain(saves); requirePlain(staging);
  }
  private static File child(File parent,String name) throws IOException { if(name.contains("/")||name.contains("\\")||name.equals(".")||name.equals("..")) throw new IOException("Caminho de armazenamento inválido"); File f=new File(parent,name); if(!f.getCanonicalFile().equals(f.getAbsoluteFile())) throw new IOException("Caminho de armazenamento contém link simbólico"); return f; }
  private static void ensureDir(File f) throws IOException { requirePlain(f); if(!f.exists()&&!f.mkdirs()) throw new IOException("Não foi possível criar o diretório do jogo"); if(!f.isDirectory()) throw new IOException("O caminho do jogo não é um diretório"); }
  private static void requirePlain(File f) throws IOException { if(!f.getAbsoluteFile().equals(f.getCanonicalFile())) throw new IOException("Caminho de armazenamento contém link simbólico"); }
  private static boolean deleteTree(File f) { if(!f.exists()) return true; File[] children=f.listFiles(); if(children!=null) for(File c:children) if(!deleteTree(c)) return false; return f.delete(); }
  private static void validateTree(File f) throws IOException { requirePlain(f); if(f.isDirectory()){ File[] c=f.listFiles(); if(c==null) throw new IOException("Não foi possível verificar o diretório do jogo"); for(File x:c) validateTree(x); } }
}

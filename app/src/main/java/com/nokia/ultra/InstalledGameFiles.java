package com.nokia.ultra;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deletes only one installed MIDlet's converted package, settings and record stores. */
final class InstalledGameFiles {
  private InstalledGameFiles() {}

  static boolean isInstalledGame(String key) {
    return key != null && ((key.startsWith("sis:") && key.length() > 4)
        || (key.startsWith("java:") && key.length() > 5));
  }

  static List<File> javaPackageTrees(File workDir, String installedPath) throws IOException {
    if (workDir == null || installedPath == null || installedPath.isEmpty())
      throw new IOException("Caminho do pacote Java inválido");
    File root = workDir.getCanonicalFile();
    File selected = new File(installedPath).getAbsoluteFile();
    File converted = ownedDirectory(root, "converted");
    File target = selected.getCanonicalFile();
    if (selected.getParentFile() == null || !converted.equals(selected.getParentFile().getCanonicalFile())
        || !converted.equals(target.getParentFile())
        || !new File(converted, selected.getName()).equals(target))
      throw new IOException("Apenas pacotes Java instalados localmente podem ser desinstalados");
    ArrayList<File> result = new ArrayList<>();
    result.add(target);
    result.add(new File(ownedDirectory(root, "configs"), target.getName()));
    result.add(new File(ownedDirectory(root, "data"), target.getName()));
    for (File tree : result) {
      if (!tree.equals(tree.getCanonicalFile()))
        throw new IOException("O diretório do pacote Java não pode ser um link: " + tree.getName());
    }
    return Collections.unmodifiableList(result);
  }

  static void deleteJavaPackage(File workDir, String installedPath) throws IOException {
    List<File> trees = javaPackageTrees(workDir, installedPath);
    ArrayList<File> deletionOrder = new ArrayList<>();
    // Validate every target before removing any file, including links inside save/config folders.
    for (File tree : trees) collectOwnedTree(tree, tree, deletionOrder);
    for (int index = deletionOrder.size() - 1; index >= 0; index--) {
      File file = deletionOrder.get(index);
      if (file.exists() && !file.delete()) throw new IOException("Não foi possível excluir o arquivo Java:" + file.getName());
    }
    for (File tree : trees) if (tree.exists()) throw new IOException("Pacote Java não foi completamente excluído");
  }

  /**
   * A preflighted host-side completion for the pinned SIS core. Only explicitly listed files and
   * UID-verified application trees belong here. Keep the original paths so a missing target cannot
   * be redirected through a newly introduced symlink after the native uninstall.
   */
  static final class Removal {
    private final File anchor;
    private final List<File> targets;
    private final List<File> order = new ArrayList<>();

    private Removal(File anchor, List<File> files, List<File> trees) throws IOException {
      this.anchor = SafeStoragePaths.normalize(anchor);
      targets = new ArrayList<>();
      for (File file : files) {
        File target = SafeStoragePaths.child(this.anchor, file);
        if (target.isDirectory()) throw new IOException("O destino do arquivo SIS não pode ser um diretório:" + target.getName());
        targets.add(target);
        if (target.exists() && !order.contains(target)) order.add(target);
      }
      for (File tree : trees) {
        File target = SafeStoragePaths.child(this.anchor, tree);
        if (target.exists() && !target.isDirectory())
          throw new IOException("O diretório do aplicativo não é mais um diretório:" + target.getName());
        targets.add(target);
        ArrayList<File> contents = new ArrayList<>();
        collectRemovalTree(this.anchor, target, contents, 0);
        for (File entry : contents) if (!order.contains(entry)) order.add(entry);
      }
      // Listed files can also be inside a selected application tree. Children must always go first.
      Collections.sort(order, (left, right) -> Integer.compare(right.getPath().length(), left.getPath().length()));
    }

    void delete() throws IOException {
      // Revalidate the entire snapshot before deleting anything, including targets native removed.
      for (File target : targets) SafeStoragePaths.child(anchor, target);
      for (File file : order) SafeStoragePaths.child(anchor, file);
      for (File file : order) {
        SafeStoragePaths.child(anchor, file);
        if (file.exists() && !file.delete()) throw new IOException("Não foi possible excluir arquivo de aplicativo instalado:" + file.getName());
      }
      verifyRemoved();
    }

    void verifyRemoved() throws IOException {
      for (File target : targets) {
        SafeStoragePaths.child(anchor, target);
        if (target.exists()) throw new IOException("Arquivos ou diretórios do aplicativo instalado ainda não foram excluídos:" + target.getName());
      }
    }
  }

  static Removal prepareRemoval(File anchor, List<File> files, List<File> trees) throws IOException {
    return new Removal(anchor, files, trees);
  }

  private static void collectRemovalTree(File anchor, File file, List<File> result, int depth)
      throws IOException {
    SafeStoragePaths.child(anchor, file);
    if (!file.exists()) return;
    if (depth > 64 || result.size() >= InstallPackagePolicy.MAX_ARCHIVE_ENTRIES)
      throw new IOException("A quantidade de arquivos ou níveis do diretório do aplicativo excede o limite");
    result.add(file);
    if (!file.isDirectory()) return;
    File[] children = file.listFiles();
    if (children == null) throw new IOException("Não foi possível ler o diretório do aplicativo:" + file.getName());
    for (File child : children) collectRemovalTree(anchor, child, result, depth + 1);
  }

  private static File ownedDirectory(File root, String name) throws IOException {
    File directory = new File(root, name);
    if (!directory.equals(directory.getCanonicalFile()))
      throw new IOException("O diretório de instalação do Java não pode ser um link: " + name);
    return directory;
  }

  private static void collectOwnedTree(File root, File file, List<File> result) throws IOException {
    File canonical = file.getCanonicalFile();
    if (!file.equals(canonical)
        || !(canonical.equals(root) || canonical.getPath().startsWith(root.getPath() + File.separator)))
      throw new IOException("O pacote Java contém um caminho externo: " + file.getName());
    if (!file.exists()) return;
    result.add(file);
    if (!file.isDirectory()) return;
    File[] children = file.listFiles();
    if (children == null) throw new IOException("Não foi possível ler o diretório de pacotes Java:" + file.getName());
    for (File child : children) collectOwnedTree(root, child, result);
  }
}

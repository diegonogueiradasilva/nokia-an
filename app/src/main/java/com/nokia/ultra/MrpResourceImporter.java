package com.nokia.ultra;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Bounded directory import; storage owns per-file atomic commits and existing-save protection. */
final class MrpResourceImporter {
  interface Node {
    String name();
    boolean directory();
    List<Node> children() throws IOException;
    InputStream open() throws IOException;
  }
  interface Sink {
    boolean copy(String relativePath, InputStream input) throws IOException;
  }
  static final class Result {
    int imported;
    int retained;
    int visited;
    String sourceName;
    String summary() { return "Importar " + imported + " arquivos, mantendo os existentes " + retained + " arquivos."; }
  }
  private static final int MAX_NODES = 32768;
  private static final int MAX_FILES = 8192;
  private static final int MAX_DEPTH = 32;

  static Result copy(Node selected, Sink sink) throws IOException {
    if (selected == null || !selected.directory()) throw new IOException("Selecione a pasta de recursos mythroad.");
    Result result = new Result();
    Node root = selected;
    if (!"mythroad".equalsIgnoreCase(selected.name())) {
      for (Node child : checkedChildren(selected)) {
        if (child.directory() && "mythroad".equalsIgnoreCase(child.name())) {
          if (root != selected) throw new IOException("Existem várias pastas mythroad com o mesmo nome, escolha diretamente o diretório desejado.");
          root = child;
        }
      }
    }
    result.sourceName = root.name();
    copyChildren(root, "", 0, sink, result);
    return result;
  }

  private static List<Node> checkedChildren(Node node) throws IOException {
    List<Node> children = node.children();
    if (children == null) throw new IOException("Não foi possível ler o diretório de recursos.");
    if (children.size() > MAX_NODES) throw new IOException("Muitas entradas no diretório de recursos; selecione um diretório mythroad específico.");
    return children;
  }

  private static void copyChildren(Node directory, String prefix, int depth, Sink sink, Result result)
      throws IOException {
    if (depth > MAX_DEPTH) throw new IOException("A hierarquia do diretório de recursos excede 32 níveis.");
    for (Node child : checkedChildren(directory)) {
      if (++result.visited > MAX_NODES) throw new IOException("As entradas do diretório de recursos excedem o limite máximo.");
      String name = child.name();
      if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
          || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0)
        throw new IOException("O diretório de recursos contém nomes de arquivos inválidos.");
      for (int n = 0; n < name.length(); n++)
        if (Character.isISOControl(name.charAt(n))) throw new IOException("O nome do arquivo de recurso contém caracteres de controle.");
      String path = prefix + name;
      if (child.directory()) copyChildren(child, path + "/", depth + 1, sink, result);
      else {
        if (result.imported + result.retained >= MAX_FILES) throw new IOException("Mais de 8192 arquivos de recurso.");
        try (InputStream input = child.open()) {
          if (input == null) throw new IOException("Não foi possível abrir arquivo de recurso:" + path);
          if (sink.copy(path, input)) result.imported++;
          else result.retained++;
        }
      }
    }
  }
}

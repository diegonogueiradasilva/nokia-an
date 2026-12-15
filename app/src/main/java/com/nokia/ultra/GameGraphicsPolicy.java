package com.nokia.ultra;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.microedition.lcdui.graphics.PresentationPolicy;

/** Independent raster resolution and display-filter choices; never guest screen modes. */
public final class GameGraphicsPolicy {
  private GameGraphicsPolicy() {}

  private static final List<String> FILTERS = Collections.unmodifiableList(Arrays.asList(
      "nearest", "linear", "sharp", "hq2x", "hq3x", "hq4x",
      "xbr2x", "xbr3x", "xbr4x", "scanlines", "dot", "crt"));

  private static final List<String> COMPOSITE_PRESETS = Collections.unmodifiableList(Arrays.asList(
      "hq2x+sharp", "xbr2x+sharp", "linear+crt", "hq2x+dot",
      "xbr3x+sharp+crt", "sharp+scanlines"));

  public static List<String> filters() { return FILTERS; }

  public static List<String> compositePresets() { return COMPOSITE_PRESETS; }

  public static String normalizeFilter(String value) {
    try {
      return PresentationPolicy.normalizeFilterChain(value);
    } catch (IllegalArgumentException invalid) {
      return "nearest";
    }
  }

  /** Preserve the established raw 1x behavior for Java, SIS, and MRP renderers. */
  public static String effectiveFilter(String filter, int scale) {
    return PresentationPolicy.effectiveFilter(filter, normalizeUpscale(scale));
  }

  /** Prefix executed before the scaled texture is presented on the physical LCD. */
  public static String lcdBufferFilter(String value) {
    String[] layers = normalizeFilter(value).split("\\+");
    int split = layers.length;
    while (split > 0 && PresentationPolicy.isScreenMask(layers[split - 1])) split--;
    if (split == 0) return "nearest";
    return join(layers, 0, split);
  }

  /** Screen-mask suffix executed at final LCD pixel density, after any supersampled FBO. */
  public static String lcdOutputFilter(String value) {
    String[] layers = normalizeFilter(value).split("\\+");
    int split = layers.length;
    while (split > 0 && PresentationPolicy.isScreenMask(layers[split - 1])) split--;
    return split == layers.length ? "nearest" : join(layers, split, layers.length);
  }

  private static String join(String[] values, int start, int end) {
    StringBuilder result = new StringBuilder();
    for (int i = start; i < end; i++) {
      if (result.length() != 0) result.append('+');
      result.append(values[i]);
    }
    return result.toString();
  }

  public static int normalizeUpscale(int value) {
    return value >= 1 && value <= 4 ? value : 2;
  }

  /** Pixel-art reconstruction has its own factor, independent of raster resolution. */
  public static int filterScale(String value) {
    int scale = 1;
    for (String filter : normalizeFilter(value).split("\\+")) {
      if (filter.startsWith("hq")) scale = Math.max(scale, filter.charAt(2) - '0');
      if (filter.startsWith("xbr")) scale = Math.max(scale, filter.charAt(3) - '0');
    }
    return scale;
  }

  public static String filterLabel(String value) {
    String filter = normalizeFilter(value);
    if (filter.indexOf('+') >= 0) {
      StringBuilder label = new StringBuilder();
      for (String layer : filter.split("\\+")) {
        if (label.length() > 0) label.append(" → ");
        label.append(filterLabel(layer));
      }
      return label.toString();
    }
    switch (filter) {
      case "nearest": return "Pixels originais";
      case "sharp": return "Nitidez clara";
      case "hq2x": return "HQX 2×";
      case "hq3x": return "HQX 3×";
      case "hq4x": return "HQX 4×";
      case "xbr2x": return "xBR 2×";
      case "xbr3x": return "xBR 3×";
      case "xbr4x": return "xBR 4×";
      case "scanlines": return "Linhas de varredura";
      case "dot": return "Matriz de pontos (Dot)";
      case "crt": return "Grade fina CRT";
      default: return "Filtro de suavização";
    }
  }

  public static String filterDescription(String value) {
    String filter = normalizeFilter(value);
    if (filter.indexOf('+') >= 0)
      return "Sobrepor na ordem das setas " + filter.split("\\+").length + " camadas de efeito; multiplicadores de reconstrução não se multiplicam diretamente";
    switch (filter) {
      case "nearest": return "Sem suavização, manter bordas de pixels";
      case "sharp": return "Realçar contornos, limitar nitidez excessiva";
      case "hq2x": case "hq3x": case "hq4x":
        return "Reconstrução de bordas pixel art HQX; o multiplicador do filtro é independente da resolução de renderização";
      case "xbr2x": case "xbr3x": case "xbr4x":
        return "Reconstrução de diagonais e contornos xBR; escala de filtro independente da resolução de renderização";
      case "scanlines": return "Linhas de varredura horizontais finas, desenhadas por pixels de exibição finais";
      case "dot": return "Matriz de pontos finos e grade escura visíveis, desenhados de acordo com os pixels de exibição finais";
      case "crt": return "Grade fina RGB tricolor e textura de varredura horizontal";
      default: return "Aostragem bilinear e suavização leve de vizinhança para suavizar bordas de pixels";
    }
  }

  /** MRP currently uses a fixed guest framebuffer; this is presentation size only. */
  public static String mrpPresentationLabel(int value) {
    int scale = normalizeUpscale(value);
    return scale == 1 ? "1× Buffer de apresentação em tamanho original" : scale + "× Buffer de exibição (não aumenta resolução do objeto)";
  }

  public static String upscaleLabel(int value) {
    int scale = normalizeUpscale(value);
    return scale == 1 ? "1× Renderização nativa" : scale + "× Resolução de renderização";
  }
}

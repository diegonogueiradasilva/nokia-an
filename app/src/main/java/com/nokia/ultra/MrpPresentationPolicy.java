package com.nokia.ultra;

/** Fixed MRP guest geometry and host-only presentation buffers. Never changes mr_screen_w/h. */
final class MrpPresentationPolicy {
  static final int WIDTH = 240;
  static final int HEIGHT = 320;
  final String filter;
  final int scale;
  final int width;
  final int height;

  MrpPresentationPolicy(String filter, int scale) {
    this.scale = GameGraphicsPolicy.normalizeUpscale(scale);
    this.filter = GameGraphicsPolicy.effectiveFilter(filter, this.scale);
    width = WIDTH * this.scale;
    height = HEIGHT * this.scale;
  }

  String description() {
    return "Lógica do jogo 240×320; buffer de renderização" + width + "×" + height + "（" + scale
        + "×, sem aumentar detalhes nativos do jogo)";
  }

  static int guestCoordinate(float position, int offset, int extent, int guestExtent) {
    if (extent <= 0) return 0;
    return Math.max(0, Math.min(guestExtent - 1,
        (int) ((position - offset) * guestExtent / extent)));
  }
}

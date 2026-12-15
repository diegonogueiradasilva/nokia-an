package com.nokia.ultra;

/** Immutable LCD content-color and optical-surface settings; no Android dependency. */
public final class LcdScreenFilter {
  public static final String OFF = "off", TFT = "tft", IPS = "ips", STN = "stn", CUSTOM = "custom";
  public static final String GLASS = "glass", GREEN_LCD = "green-lcd", AMBER_LCD = "amber-lcd",
      NOKIA_LCD = "nokia-lcd";
  public static final String CRT = "crt", NTSC = "ntsc", VIVID = "vivid";
  public static final String ORIGINAL = "original", GRAYSCALE = "grayscale", LOW_COLOR = "low-color",
      GREEN = "green", AMBER = "amber", NOKIA = "nokia";

  public enum Control {
    STRENGTH("Intensidade total", 0, 100),
    PIXEL_GRID("Grade de pixels RGB", 0, 100),
    SCANLINES("Linhas de varredura", 0, 100),
    BACKLIGHT("Névoa de retroiluminação", 0, 100),
    WARMTH("Tom frio/quente", -100, 100),
    VIGNETTE("Vinheta nas bordas", 0, 100),
    GLARE("Reflexo de superfície", 0, 100),
    PITCH("Espaçamento da textura", 1, 4),
    GLASS_THICKNESS("Espessura do vidro", 0, 100),
    FROST("Textura fosca sutil", 0, 100),
    NOISE("Ruído fino", 0, 100),
    SATURATION("Saturação", -100, 100),
    CONTRAST("Contraste", -100, 100),
    BRIGHTNESS("Brilho", -100, 100),
    GAMMA("Gama", -100, 100),
    NTSC("NTSC (TV antiga)", 0, 100);

    public final String label;
    public final int min, max;
    Control(String label, int min, int max) { this.label = label; this.min = min; this.max = max; }
    public int normalize(int value) { return Math.max(min, Math.min(max, value)); }
  }

  public final boolean enabled;
  public final String preset, style;
  public final int strength, pixelGrid, scanlines, backlight, warmth, vignette, glare, pitch;
  public final int glassThickness, frost, noise;
  public final int saturation, contrast, brightness, gamma, ntsc;

  /** Legacy storage/constructor: retains original colors and adds no new material layers. */
  public LcdScreenFilter(boolean enabled, String preset, int strength, int pixelGrid,
      int scanlines, int backlight, int warmth, int vignette, int glare, int pitch) {
    this(enabled, preset, strength, pixelGrid, scanlines, backlight, warmth, vignette, glare, pitch,
        ORIGINAL, 0, 0, 0);
  }

  public LcdScreenFilter(boolean enabled, String preset, int strength, int pixelGrid,
      int scanlines, int backlight, int warmth, int vignette, int glare, int pitch,
      String style, int glassThickness, int frost, int noise) {
    this(enabled, preset, strength, pixelGrid, scanlines, backlight, warmth, vignette, glare,
        pitch, style, glassThickness, frost, noise, 0, 0, 0, 0, 0);
  }

  public LcdScreenFilter(boolean enabled, String preset, int strength, int pixelGrid,
      int scanlines, int backlight, int warmth, int vignette, int glare, int pitch,
      String style, int glassThickness, int frost, int noise,
      int saturation, int contrast, int brightness, int gamma, int ntsc) {
    this.enabled = enabled;
    String normalizedPreset = normalizePreset(preset);
    this.preset = enabled && OFF.equals(normalizedPreset) ? CUSTOM : normalizedPreset;
    this.style = normalizeStyle(style);
    this.strength = Control.STRENGTH.normalize(strength);
    this.pixelGrid = Control.PIXEL_GRID.normalize(pixelGrid);
    this.scanlines = Control.SCANLINES.normalize(scanlines);
    this.backlight = Control.BACKLIGHT.normalize(backlight);
    this.warmth = Control.WARMTH.normalize(warmth);
    this.vignette = Control.VIGNETTE.normalize(vignette);
    this.glare = Control.GLARE.normalize(glare);
    this.pitch = Control.PITCH.normalize(pitch);
    this.glassThickness = Control.GLASS_THICKNESS.normalize(glassThickness);
    this.frost = Control.FROST.normalize(frost);
    this.noise = Control.NOISE.normalize(noise);
    this.saturation = Control.SATURATION.normalize(saturation);
    this.contrast = Control.CONTRAST.normalize(contrast);
    this.brightness = Control.BRIGHTNESS.normalize(brightness);
    this.gamma = Control.GAMMA.normalize(gamma);
    this.ntsc = Control.NTSC.normalize(ntsc);
  }

  public static String[] presetIds() {
    return new String[] {OFF, TFT, IPS, STN, GLASS, GREEN_LCD, AMBER_LCD, NOKIA_LCD, CRT, NTSC, VIVID};
  }

  public static String[] styleIds() {
    return new String[] {ORIGINAL, GRAYSCALE, LOW_COLOR, GREEN, AMBER, NOKIA};
  }

  public static String normalizeStyle(String key) {
    if (key == null) return ORIGINAL;
    String normalized = key.trim().toLowerCase(java.util.Locale.ROOT);
    return GRAYSCALE.equals(normalized) || LOW_COLOR.equals(normalized) || GREEN.equals(normalized)
        || AMBER.equals(normalized) || NOKIA.equals(normalized) ? normalized : ORIGINAL;
  }

  public static String styleLabel(String key) {
    switch (normalizeStyle(key)) {
      case GRAYSCALE: return "Preto e branco";
      case LOW_COLOR: return "Cores baixas";
      case GREEN: return "Verde monocromático";
      case AMBER: return "Âmbar monocromático";
      case NOKIA: return "Nokia antigo";
      default: return "Cor original";
    }
  }

  public static LcdScreenFilter normalize(boolean enabled, String preset, int strength, int pixelGrid,
      int scanlines, int backlight, int warmth, int vignette, int glare, int pitch) {
    return new LcdScreenFilter(enabled, preset, strength, pixelGrid, scanlines, backlight,
        warmth, vignette, glare, pitch);
  }

  public static LcdScreenFilter normalize(boolean enabled, String preset, int strength, int pixelGrid,
      int scanlines, int backlight, int warmth, int vignette, int glare, int pitch,
      String style, int glassThickness, int frost, int noise) {
    return new LcdScreenFilter(enabled, preset, strength, pixelGrid, scanlines, backlight,
        warmth, vignette, glare, pitch, style, glassThickness, frost, noise);
  }

  /** Reset means disabled, not a barely-visible enabled effect. */
  public static LcdScreenFilter defaults() {
    return new LcdScreenFilter(false, OFF, 65, 35, 12, 8, 6, 18, 10, 1);
  }

  public static String normalizePreset(String key) {
    if (key == null) return OFF;
    String normalized = key.trim().toLowerCase(java.util.Locale.ROOT);
    return TFT.equals(normalized) || IPS.equals(normalized) || STN.equals(normalized)
        || GLASS.equals(normalized) || GREEN_LCD.equals(normalized) || AMBER_LCD.equals(normalized)
        || NOKIA_LCD.equals(normalized) || CUSTOM.equals(normalized)
        || CRT.equals(normalized) || NTSC.equals(normalized) || VIVID.equals(normalized)
        ? normalized : OFF;
  }

  public static String presetLabel(String key) {
    switch (normalizePreset(key)) {
      case TFT: return "TFT Clássico";
      case IPS: return "IPS suave";
      case STN: return "STN Retrô";
      case GLASS: return "TFT Vidro Espesso";
      case GREEN_LCD: return "LCD Verde monocromático";
      case AMBER_LCD: return "LCD Âmbar monocromático";
      case NOKIA_LCD: return "LCD Nokia antigo";
      case CRT: return "CRT (TV de tubo)";
      case NTSC: return "NTSC (TV antiga)";
      case VIVID: return "Cores vivas";
      case CUSTOM: return "Personalizado";
      default: return "Desligado";
    }
  }

  /** A fresh value, suitable for persistence; old presets retain their old optical values. */
  public static LcdScreenFilter preset(String key) {
    switch (normalizePreset(key)) {
      case TFT: return new LcdScreenFilter(true, TFT, 65, 48, 16, 12, 8, 24, 14, 1);
      case IPS: return new LcdScreenFilter(true, IPS, 45, 16, 3, 5, 0, 10, 8, 1);
      case STN: return new LcdScreenFilter(true, STN, 75, 35, 44, 24, 50, 36, 18, 2);
      case GLASS: return new LcdScreenFilter(true, GLASS, 72, 30, 10, 8, 4, 20, 38, 1,
          ORIGINAL, 62, 14, 16);
      case GREEN_LCD: return new LcdScreenFilter(true, GREEN_LCD, 100, 22, 18, 2, 0, 15, 12, 1,
          GREEN, 32, 10, 14);
      case AMBER_LCD: return new LcdScreenFilter(true, AMBER_LCD, 100, 14, 24, 2, 0, 20, 12, 1,
          AMBER, 38, 8, 16);
      case NOKIA_LCD: return new LcdScreenFilter(true, NOKIA_LCD, 100, 36, 22, 4, 0, 22, 20, 2,
          NOKIA, 52, 18, 18);
      case CRT: return new LcdScreenFilter(true, CRT, 80, 55, 60, 4, 12, 42, 16, 1,
          ORIGINAL, 30, 0, 10, 18, 12, 0, 0, 0);
      case NTSC: return new LcdScreenFilter(true, NTSC, 80, 30, 45, 6, 20, 30, 12, 2,
          ORIGINAL, 24, 4, 22, 24, 6, 2, 0, 75);
      case VIVID: return new LcdScreenFilter(true, VIVID, 100, 0, 0, 0, 0, 0, 0, 1,
          ORIGINAL, 0, 0, 0, 45, 18, 4, 0, 0);
      case CUSTOM: return defaults().withEnabled(true).withControl(Control.STRENGTH, 65);
      default: return defaults();
    }
  }

  public LcdScreenFilter withEnabled(boolean enabled) {
    return new LcdScreenFilter(enabled, preset, strength, pixelGrid, scanlines, backlight,
        warmth, vignette, glare, pitch, style, glassThickness, frost, noise,
        saturation, contrast, brightness, gamma, ntsc);
  }

  public LcdScreenFilter withStyle(String style) {
    return new LcdScreenFilter(enabled, CUSTOM, strength, pixelGrid, scanlines, backlight,
        warmth, vignette, glare, pitch, style, glassThickness, frost, noise,
        saturation, contrast, brightness, gamma, ntsc);
  }

  /** Adjusting a control keeps every other value and labels the result as custom. */
  public LcdScreenFilter withControl(Control control, int value) {
    if (control == null) return this;
    return new LcdScreenFilter(enabled, CUSTOM,
        control == Control.STRENGTH ? value : strength,
        control == Control.PIXEL_GRID ? value : pixelGrid,
        control == Control.SCANLINES ? value : scanlines,
        control == Control.BACKLIGHT ? value : backlight,
        control == Control.WARMTH ? value : warmth,
        control == Control.VIGNETTE ? value : vignette,
        control == Control.GLARE ? value : glare,
        control == Control.PITCH ? value : pitch, style,
        control == Control.GLASS_THICKNESS ? value : glassThickness,
        control == Control.FROST ? value : frost,
        control == Control.NOISE ? value : noise,
        control == Control.SATURATION ? value : saturation,
        control == Control.CONTRAST ? value : contrast,
        control == Control.BRIGHTNESS ? value : brightness,
        control == Control.GAMMA ? value : gamma,
        control == Control.NTSC ? value : ntsc);
  }

  public int value(Control control) {
    switch (control) {
      case STRENGTH: return strength;
      case PIXEL_GRID: return pixelGrid;
      case SCANLINES: return scanlines;
      case BACKLIGHT: return backlight;
      case WARMTH: return warmth;
      case VIGNETTE: return vignette;
      case GLARE: return glare;
      case PITCH: return pitch;
      case GLASS_THICKNESS: return glassThickness;
      case FROST: return frost;
      case NOISE: return noise;
      case SATURATION: return saturation;
      case CONTRAST: return contrast;
      case BRIGHTNESS: return brightness;
      case GAMMA: return gamma;
      case NTSC: return ntsc;
      default: throw new IllegalArgumentException("Unknown LCD control");
    }
  }

  /** Bounded source-over surface opacities. Content conversion is separate from these overlays. */
  public int alpha(Control control) {
    if (!enabled || strength == 0) return 0;
    int maximum;
    switch (control) {
      case PIXEL_GRID: maximum = 36; break;
      case SCANLINES: maximum = 38; break;
      case BACKLIGHT: maximum = 32; break;
      case WARMTH: maximum = 38; break;
      case VIGNETTE: maximum = 65; break;
      case GLARE: maximum = 44; break;
      case GLASS_THICKNESS: maximum = 54; break;
      case FROST: maximum = 24; break;
      case NOISE: maximum = 22; break;
      case NTSC: maximum = 40; break;
      default: return 0;
    }
    return (Math.abs(value(control)) * strength * maximum + 5000) / 10000;
  }

  public boolean hasColorAdjustments() {
    return saturation != 0 || contrast != 0 || brightness != 0 || gamma != 0;
  }

  public boolean hasContentTransform() {
    return enabled && strength != 0 && (!ORIGINAL.equals(style) || hasColorAdjustments());
  }

  /** Android-standard matrix (RGB offsets 0..255), fresh copy; identity when disabled/zero/original. */
  public float[] contentColorMatrix() {
    float[] base = LcdContentColor.matrix(style, enabled ? strength : 0);
    if (!enabled || strength == 0 || !hasColorAdjustments()) return base;
    return multiply(adjustmentMatrix(), base);
  }

  /** Saturation/contrast/brightness/gamma as one 4x5 matrix, scaled by total strength. */
  private float[] adjustmentMatrix() {
    float amount = strength / 100f;
    float sat = 1f + saturation / 100f * amount;
    float[] lum = {.2126f, .7152f, .0722f};
    float[] satM = new float[20];
    for (int row = 0; row < 3; row++)
      for (int col = 0; col < 3; col++)
        satM[row * 5 + col] = lum[col] * (1 - sat) + (row == col ? sat : 0);
    satM[18] = 1;
    // Gamma approximated by a midtone-pivot slope (ColorMatrix has no power curve).
    float gammaSlope = (float) Math.pow(2.0, gamma / 100.0 * amount);
    float slope = (1f + contrast / 100f * amount) * gammaSlope;
    float offset = 127.5f * (1f - slope) + brightness * 1.275f * amount;
    float[] cbM = new float[20];
    for (int row = 0; row < 3; row++) { cbM[row * 5 + row] = slope; cbM[row * 5 + 4] = offset; }
    cbM[18] = 1;
    return multiply(cbM, satM);
  }

  private static float[] multiply(float[] a, float[] b) {
    float[] out = new float[20];
    for (int row = 0; row < 4; row++)
      for (int col = 0; col < 5; col++) {
        float sum = col == 4 ? a[row * 5 + 4] : 0;
        for (int k = 0; k < 4; k++) sum += a[row * 5 + k] * b[k * 5 + col];
        out[row * 5 + col] = sum;
      }
    return out;
  }

  public boolean isOverlayVisible() {
    if (!enabled || strength == 0) return false;
    return alpha(Control.PIXEL_GRID) != 0 || alpha(Control.SCANLINES) != 0
        || alpha(Control.BACKLIGHT) != 0 || alpha(Control.WARMTH) != 0
        || alpha(Control.VIGNETTE) != 0 || alpha(Control.GLARE) != 0
        || alpha(Control.GLASS_THICKNESS) != 0 || alpha(Control.FROST) != 0
        || alpha(Control.NOISE) != 0 || alpha(Control.NTSC) != 0;
  }

  public boolean isVisible() { return hasContentTransform() || isOverlayVisible(); }
  public int texturePeriod() { return pitch * 3; }
  public int noisePeriod() { return 32; }
  public int frostPeriod() { return 16; }
  public float glassEdgePixels() { return glassThickness == 0 ? 0 : 1f + glassThickness * .06f; }

  /** Surface tints follow a monochrome style instead of reintroducing RGB color stripes. */
  public int opticalRgb(int rgb) {
    return LcdContentColor.opticalRgb(rgb, style);
  }

  /** A balanced repeating RGB tile in original-color mode; no column is replaced by a seam. */
  public int gridArgb(int x, int y) {
    int alpha = alpha(Control.PIXEL_GRID);
    if (alpha == 0) return 0;
    int period = texturePeriod();
    int px = positiveModulo(x, period), py = positiveModulo(y, period);
    if (py == period - 1) return (alpha / 2) << 24;
    int channel = px / pitch;
    int color = channel == 0 ? 0x00ff7070 : channel == 1 ? 0x0070ff70 : 0x007070ff;
    return (alpha << 24) | opticalRgb(color);
  }

  /** Static paired light/dark grain: deterministic, zero time input, no drifting "TV snow". */
  public int noiseArgb(int x, int y) {
    int alpha = alpha(Control.NOISE);
    if (alpha == 0) return 0;
    int px = positiveModulo(x, noisePeriod()), py = positiveModulo(y, noisePeriod());
    int hash = textureHash(px / 2, py);
    int opacity = (alpha * (64 + (hash & 191)) + 127) / 255;
    boolean light = ((px & 1) ^ ((hash >>> 8) & 1)) == 0;
    return (opacity << 24) | opticalRgb(light ? 0xffffff : 0x000000);
  }

  /** Fine static diffuse coating; this simulates frosted glass, it does not blur/sample the scene. */
  public int frostArgb(int x, int y) {
    int alpha = alpha(Control.FROST);
    if (alpha == 0) return 0;
    int hash = textureHash(positiveModulo(x, frostPeriod()), positiveModulo(y, frostPeriod()));
    int opacity = (alpha * (96 + (hash & 127)) + 127) / 255;
    return (opacity << 24) | opticalRgb(0xfffaf0);
  }

  /** NTSC chroma bleed: repeating vertical RGB fringes like an old composite TV signal. */
  public int ntscArgb(int x, int y) {
    int alpha = alpha(Control.NTSC);
    if (alpha == 0) return 0;
    int period = pitch * 3;
    int px = positiveModulo(x, period);
    int channel = px / pitch;
    int color = channel == 0 ? 0xff4040 : channel == 1 ? 0x40ff40 : 0x4040ff;
    int opacity = alpha * (y % 2 == 0 ? 255 : 170) / 255;
    return (opacity << 24) | opticalRgb(color);
  }

  private static int textureHash(int x, int y) {
    int hash = (x + 1) * 0x45d9f3b ^ (y + 7) * 0x119de1f3;
    hash ^= hash >>> 16;
    hash *= 0x45d9f3b;
    return hash ^ (hash >>> 16);
  }

  private static int positiveModulo(int value, int period) {
    int result = value % period;
    return result < 0 ? result + period : result;
  }

  @Override public boolean equals(Object other) {
    if (this == other) return true;
    if (!(other instanceof LcdScreenFilter)) return false;
    LcdScreenFilter that = (LcdScreenFilter) other;
    return enabled == that.enabled && preset.equals(that.preset) && style.equals(that.style)
        && strength == that.strength && pixelGrid == that.pixelGrid && scanlines == that.scanlines
        && backlight == that.backlight && warmth == that.warmth && vignette == that.vignette
        && glare == that.glare && pitch == that.pitch && glassThickness == that.glassThickness
        && frost == that.frost && noise == that.noise && saturation == that.saturation
        && contrast == that.contrast && brightness == that.brightness && gamma == that.gamma
        && ntsc == that.ntsc;
  }

  @Override public int hashCode() {
    int hash = enabled ? 1 : 0;
    hash = 31 * hash + preset.hashCode(); hash = 31 * hash + style.hashCode();
    hash = 31 * hash + strength; hash = 31 * hash + pixelGrid; hash = 31 * hash + scanlines;
    hash = 31 * hash + backlight; hash = 31 * hash + warmth; hash = 31 * hash + vignette;
    hash = 31 * hash + glare; hash = 31 * hash + pitch; hash = 31 * hash + glassThickness;
    hash = 31 * (31 * hash + frost) + noise;
    hash = 31 * hash + saturation; hash = 31 * hash + contrast;
    hash = 31 * hash + brightness; hash = 31 * hash + gamma;
    return 31 * hash + ntsc;
  }
}

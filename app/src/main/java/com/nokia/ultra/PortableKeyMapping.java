package com.nokia.ultra;

import com.nokia.ultra.wie.WieKey;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure handset-to-core bindings. The host keeps its LCD settings affordance independent. */
final class PortableKeyMapping {
  static final class Control {
    final String id;
    final String label;

    private Control(String id, String label) {
      this.id = id;
      this.label = label;
    }
  }

  static final class Target {
    final String id;
    final String label;
    final int bits;

    private Target(String id, String label, int bits) {
      this.id = id;
      this.label = label;
      this.bits = bits;
    }
  }

  private static final List<Control> CONTROLS;
  private static final Map<String, List<Target>> TARGETS;
  static {
    List<Control> controls = new ArrayList<>();
    control(controls, "UP", "Direção cima ↑");
    control(controls, "DOWN", "Direção baixo ↓");
    control(controls, "LEFT", "Direção esquerda ←");
    control(controls, "RIGHT", "Direção direita →");
    control(controls, "OK", "OK / OK");
    control(controls, "SOFT_LEFT", "Tecla de seleção esquerda");
    control(controls, "SOFT_RIGHT", "Tecla de seleção direita");
    control(controls, "CALL", "Tecla Discar / Atender");
    control(controls, "END", "Tecla Desligar (pressionar brevemente)");
    control(controls, "CLEAR", "Excluir / Tecla C");
    control(controls, "MENU", "Tecla Menu (toque curto)");
    control(controls, "POWER", "Tecla Liga/Desliga (toque curto)");
    control(controls, "EDIT", "Editar / Tecla Lápis");
    for (char digit : "1234567890".toCharArray())
      control(controls, String.valueOf(digit), "Números " + digit);
    control(controls, "*", "Asterisco *");
    control(controls, "#", "Cerquilha #");
    control(controls, "CAMERA", "Tecla da câmera");
    control(controls, "PROFILE", "Tecla de perfil");
    control(controls, "MEDIA", "Música / Tecla Play");
    control(controls, "MEDIA_PREVIOUS", "Tecla Faixa Anterior");
    control(controls, "MEDIA_NEXT", "Tecla Próxima Faixa");
    control(controls, "VOLUME_UP", "Volume +");
    control(controls, "VOLUME_DOWN", "Volume −");
    CONTROLS = Collections.unmodifiableList(controls);

    Map<String, List<Target>> platforms = new LinkedHashMap<>();
    List<Target> korean = specialTargets();
    // Share the wire contract with WieCore; Android KEYCODE order is not this ABI.
    for (WieKey key : WieKey.values())
      target(korean, key.targetId, label(key.targetId), key.bitIndex);
    platforms.put("KOREAN", Collections.unmodifiableList(korean));
    for (String platform : new String[] {"FC", "SFC", "GB", "GBC", "GBA", "MD", "PCE"}) {
      List<Target> targets = specialTargets();
      target(targets, "UP", "Cima ↑", 4);
      target(targets, "DOWN", "Baixo ↓", 5);
      target(targets, "LEFT", "← esquerdo", 6);
      target(targets, "RIGHT", "Direita →", 7);
      if (platform.equals("MD")) {
        // Actual Genesis Plus GX descriptors: Y/A, B/B, A/C, L/X, X/Y, R/Z.
        target(targets, "A", "A", 1);
        target(targets, "B", "B", 0);
        target(targets, "C", "C", 8);
        target(targets, "X", "X", 10);
        target(targets, "Y", "Y", 9);
        target(targets, "Z", "Z", 11);
        target(targets, "MODE", "Mode", 2);
        target(targets, "START", "Start", 3);
      } else if (platform.equals("PCE")) {
        // Actual Geargrafx six-button descriptors; turbo toggles are not native buttons.
        target(targets, "I", "I", 8);
        target(targets, "II", "II", 0);
        target(targets, "III", "III", 1);
        target(targets, "IV", "IV", 9);
        target(targets, "V", "V", 10);
        target(targets, "VI", "VI", 11);
        target(targets, "RUN", "Run", 3);
        target(targets, "SELECT", "Select", 2);
      } else {
        target(targets, "A", "A", 8);
        target(targets, "B", "B", 0);
        target(targets, "SELECT", "Select", 2);
        target(targets, "START", "Start", 3);
        if (platform.equals("SFC")) {
          target(targets, "X", "X", 9);
          target(targets, "Y", "Y", 1);
        }
        if (platform.equals("SFC") || platform.equals("GBA")) {
          target(targets, "L", "L", 10);
          target(targets, "R", "R", 11);
        }
      }
      addCombinationTargets(platform, targets);
      platforms.put(platform, Collections.unmodifiableList(targets));
    }
    TARGETS = Collections.unmodifiableMap(platforms);
  }

  private static void addCombinationTargets(String platform, List<Target> targets) {
    Map<String, Integer> bits = new LinkedHashMap<>();
    for (Target target : targets) if (target.bits != 0) bits.put(target.id, target.bits);
    if (platform.equals("MD")) {
      combination(targets, bits, "A+B+C", "A + B + C pressionados juntos", "A", "B", "C");
      combination(targets, bits, "X+Y+Z", "X + Y + Z pressionados juntos", "X", "Y", "Z");
    } else if (platform.equals("PCE")) {
      combination(targets, bits, "I+II", "I + II pressionados juntos", "I", "II");
    } else {
      combination(targets, bits, "A+B", "A + B pressionados juntos", "A", "B");
      if (platform.equals("SFC") || platform.equals("GBA"))
        combination(targets, bits, "L+R", "L + R pressionados juntos", "L", "R");
      if (platform.equals("SFC"))
        combination(targets, bits, "X+Y", "X + Y pressionados juntos", "X", "Y");
    }
  }

  private static void combination(List<Target> targets, Map<String, Integer> bits, String id,
      String label, String... buttons) {
    int combined = 0;
    for (String button : buttons) {
      Integer bit = bits.get(button);
      if (bit == null) return;
      combined |= bit;
    }
    targets.add(new Target(id, label, combined));
  }

  private static void control(List<Control> controls, String id, String label) {
    controls.add(new Control(id, label));
  }

  private static List<Target> specialTargets() {
    List<Target> result = new ArrayList<>();
    result.add(new Target("NONE", "Não vincular", 0));
    result.add(new Target("MENU", "Menu de configurações do jogo", 0));
    return result;
  }

  private static void target(List<Target> targets, String id, String label, int bit) {
    targets.add(new Target(id, label, 1 << bit));
  }

  static List<Control> controls() { return CONTROLS; }

  static List<Target> targets(String platform) {
    List<Target> result = TARGETS.get(platformId(platform));
    return result == null ? Collections.emptyList() : result;
  }

  private static String platformId(String platform) {
    return platform == null ? "" : platform.trim().toUpperCase(Locale.ROOT);
  }

  static String canonicalControl(String control) {
    if (control == null) return null;
    String id = control.trim().toUpperCase(Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
    switch (id) {
      case "CENTER": case "CENTRE": case "SELECT": case "ENTER": case "DPADCENTER": return "OK";
      case "DPADUP": return "UP";
      case "DPADDOWN": return "DOWN";
      case "DPADLEFT": return "LEFT";
      case "DPADRIGHT": return "RIGHT";
      case "SOFTLEFT": case "LEFTSOFT": case "LSK": return "SOFT_LEFT";
      case "SOFTRIGHT": case "RIGHTSOFT": case "RSK": return "SOFT_RIGHT";
      case "ENDCALL": case "HANGUP": return "END";
      case "BACKSPACE": case "DELETE": case "DEL": return "CLEAR";
      case "PENCIL": return "EDIT";
      case "STAR": case "ASTERISK": return "*";
      case "POUND": case "HASH": return "#";
      case "PLAY": case "PLAYPAUSE": case "MEDIAPLAYPAUSE": return "MEDIA";
      case "PREVIOUS": case "PREV": case "MEDIAPREV": case "MEDIAPREVIOUS": return "MEDIA_PREVIOUS";
      case "NEXT": case "MEDIANEXT": return "MEDIA_NEXT";
      case "VOLUMEUP": case "VOLUP": return "VOLUME_UP";
      case "VOLUMEDOWN": case "VOLDOWN": return "VOLUME_DOWN";
      default:
        if (id.length() == 4 && id.startsWith("NUM")) id = id.substring(3);
        for (Control candidate : CONTROLS) if (candidate.id.equals(id)) return id;
        return null;
    }
  }

  static String label(String control) {
    String id = canonicalControl(control);
    for (Control candidate : CONTROLS) if (candidate.id.equals(id)) return candidate.label;
    return "";
  }

  private final String platform;
  private final Map<String, Target> available = new LinkedHashMap<>();
  private final Map<String, String> bindings = new LinkedHashMap<>();

  PortableKeyMapping(String platform) {
    this.platform = platformId(platform);
    if (!TARGETS.containsKey(this.platform))
      throw new IllegalArgumentException("Unsupported platform: " + platform);
    for (Target target : targets(this.platform)) available.put(target.id, target);
    reset();
  }

  int bits(String control) { return available.get(targetId(control)).bits; }

  String targetId(String control) {
    String id = canonicalControl(control);
    return id == null ? "NONE" : bindings.get(id);
  }

  boolean set(String control, String targetId) {
    String id = canonicalControl(control);
    if (id == null || !available.containsKey(targetId)) return false;
    bindings.put(id, targetId);
    return true;
  }

  static final int KOREAN_SCHEMA = 2;

  /**
   * Saved targets are semantic IDs, so even old custom numeric/directional bindings
   * remain intact. The reference JNI never supported the old volume targets; an
   * obsolete/invalid target falls back to that control's corrected default.
   */
  void restore(Map<String, String> saved) {
    reset();
    for (Map.Entry<String, String> item : saved.entrySet()) set(item.getKey(), item.getValue());
  }

  /** Detached, read-only persistence snapshot, with canonical control and target IDs. */
  Map<String, String> bindings() {
    return Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
  }

  void reset() {
    bindings.clear();
    for (Control control : CONTROLS) bindings.put(control.id, "NONE");
    set("MENU", "MENU");
    set("END", "MENU");
    set("CLEAR", "MENU");
    if (platform.equals("KOREAN")) {
      for (Target target : targets(platform)) if (target.bits != 0) set(target.id, target.id);
      // The reference ABI exposes CALL/HANGUP/CLEAR, but no volume events.
      set("POWER", "END");
      return;
    }
    for (String direction : new String[] {"UP", "DOWN", "LEFT", "RIGHT"}) set(direction, direction);
    set("2", "UP");
    set("8", "DOWN");
    set("4", "LEFT");
    set("6", "RIGHT");
    set("OK", platform.equals("PCE") ? "I" : "A");
    set("5", platform.equals("PCE") ? "I" : "A");
    set("0", platform.equals("PCE") ? "II" : "B");
    set("*", platform.equals("MD") ? "MODE" : "SELECT");
    set("#", platform.equals("PCE") ? "RUN" : "START");
    if (platform.equals("MD")) {
      set("3", "C");
      set("1", "X");
      set("7", "Y");
      set("9", "Z");
    } else if (platform.equals("PCE")) {
      set("1", "III");
      set("3", "IV");
      set("7", "V");
      set("9", "VI");
    } else {
      set("1", "Y");
      set("3", "X");
      set("7", "L");
      set("9", "R");
    }
  }

  /** Owners are distinct input sources, even when two sources resolve to the same button. */
  static final class HeldButtons {
    private final Map<String, Integer> owners = new LinkedHashMap<>();

    /** Replaces this owner's previous chord; repeated key-downs do not accumulate. */
    int press(String owner, int bits) {
      if (owner == null || owner.trim().isEmpty()) return bits();
      if (bits == 0) owners.remove(owner);
      else owners.put(owner, bits);
      return bits();
    }

    int release(String owner) {
      owners.remove(owner);
      return bits();
    }

    int clear() {
      owners.clear();
      return bits();
    }

    int bits() {
      int result = 0;
      for (int held : owners.values()) result |= held;
      return result;
    }
  }
}

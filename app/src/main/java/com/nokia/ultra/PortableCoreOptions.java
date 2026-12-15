package com.nokia.ultra;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Curated options backed by the retained emulator cores' declared option keys and values. */
public final class PortableCoreOptions {
  private PortableCoreOptions() {}

  /** The UI label and exact case-sensitive value accepted by the native core. */
  public static final class Option {
    public final String key;
    public final String title;
    public final String[] labels;
    public final String[] values;

    private Option(String key, String title, String[] labels, String[] values) {
      if (key == null || title == null || labels == null || values == null
          || labels.length == 0 || labels.length != values.length)
        throw new IllegalArgumentException("Invalid option schema");
      this.key = key;
      this.title = title;
      this.labels = labels.clone();
      this.values = values.clone();
    }
  }

  /** Returns a stable, immutable list; option arrays are independent copies. */
  public static List<Option> forSystem(String system) {
    if (system == null) return Collections.emptyList();
    List<Option> options = new ArrayList<>();
    switch (system.toUpperCase(java.util.Locale.ROOT)) {
      case "FC":
        // FCEUX is a direct engine, not FCEUmm/libretro. Its JNI setRegion API
        // maps 0=NTSC and 1=PAL (rom_loader.cpp:622-626).
        options.add(option("@region", "Sistema", new String[] {"NTSC（60 Hz）", "PAL（50 Hz）"},
            new String[] {"0", "1"}));
        options.add(option("fceumm_overclocking", "Overclock da CPU / Reduzir lentidão", new String[] {"Desligado (temporização original)", "2× · Postrender", "2× · VBlank"},
            new String[] {"disabled", "2x-Postrender", "2x-VBlank"}));
        break;
      case "SFC":
        options.add(option("snes9x_region", "Região do console", new String[] {"Reconhecimento automático", "NTSC", "PAL"},
            new String[] {"auto", "ntsc", "pal"}));
        options.add(option("snes9x_audio_interpolation", "Interpolação de áudio", new String[] {"Gaussiano", "3 vezes", "Sinc", "Fechar", "Linear"},
            new String[] {"gaussian", "cubic", "sinc", "none", "linear"}));
        options.add(option("snes9x_overclock_cycles", "Overclock da CPU / Reduzir lentidão", new String[] {"Desligado (temporização original)", "Leve", "Modo de compatibilidade", "Máximo (pode quebrar a sincronização)"},
            new String[] {"disabled", "light", "compatible", "max"}));
        options.add(option("snes9x_overclock_superfx", "Frequência do coprocessador SuperFX", new String[] {"100% (Original)", "50%", "60%", "70%", "80%", "90%", "150%", "200%", "250%", "300%", "350%", "400%", "450%", "500%"},
            new String[] {"100%", "50%", "60%", "70%", "80%", "90%", "150%", "200%", "250%", "300%", "350%", "400%", "450%", "500%"}));
        options.add(option("snes9x_reduce_sprite_flicker", "Reduzir cintilação de sprites (aumentar limite)", new String[] {"Fechar", "Ativar"},
            new String[] {"disabled", "enabled"}));
        break;
      case "GB":
      case "GBC":
      case "GBA":
        // This trimmed mGBA runtime does not register custom model/filter options.
        break;
      case "MD":
        options.add(option("genesis_plus_gx_region_detect", "Região do console", new String[] {"Reconhecimento automático", "NTSC Américas", "Europa PAL", "Japão NTSC"},
            new String[] {"auto", "ntsc-u", "pal", "ntsc-j"}));
        break;
      case "PCE":
        options.add(option("geargrafx_console_type", "Modelo do console", new String[] {"Reconhecimento automático", "PC Engine (Japão)", "SuperGrafx (Japão)", "TurboGrafx-16 (EUA)"},
            new String[] {"Auto", "PC Engine (JAP)", "SuperGrafx (JAP)", "TurboGrafx-16 (USA)"}));
        options.add(option("geargrafx_no_sprite_limit", "Remover limite de quantidade de sprites", new String[] {"Fechar", "Ativar"},
            new String[] {"Disabled", "Enabled"}));
        break;
      default:
        return Collections.emptyList();
    }
    return Collections.unmodifiableList(options);
  }

  private static Option option(String key, String title, String[] labels, String[] values) {
    return new Option(key, title, labels, values);
  }
}

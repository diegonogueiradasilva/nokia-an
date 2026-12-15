package com.nokia.ultra;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

/** Immutable, Android-independent sound provenance and explicit cue mappings. */
public final class NokiaSoundCatalog {
  public enum Cue {
    KEY,
    MOVE,
    CONFIRM,
    BACK,
    ERROR
  }

  public static final String SYNTHETIC = "synthetic-v1";
  public static final String DEFAULT_SCHEME = "5320-system";
  public static final String COVERAGE_NOTICE =
      "Verificados 9 sons curtos de operação do Nokia 5320; não cobre todos os modelos Nokia. Não foi encontrado WAV original independente de tecla, o mapeamento de teclas reutiliza cenários claramente rotulados. É possível importar arquivos WAV curtos autorizados para expansão.";

  public static final class Sample {
    public final String assetPath;
    public final String title;
    public final String originalRole;
    public final boolean originalFirmwareAudio;
    public final boolean fallback;
    public final String mappingNote;

    private Sample(
        String path, String title, String role, boolean original, boolean fallback, String note) {
      this.assetPath = path;
      this.title = title;
      this.originalRole = role;
      this.originalFirmwareAudio = original;
      this.fallback = fallback;
      this.mappingNote = note;
    }
  }

  public static final class Scheme {
    public final String id;
    public final String title;
    public final String description;
    public final String source;
    public final String rights;
    public final boolean imported;
    private final EnumMap<Cue, Sample> samples;

    private Scheme(
        String id,
        String title,
        String description,
        String source,
        String rights,
        boolean imported,
        EnumMap<Cue, Sample> samples) {
      this.id = id;
      this.title = title;
      this.description = description;
      this.source = source;
      this.rights = rights;
      this.imported = imported;
      this.samples = new EnumMap<>(samples);
      for (Cue cue : Cue.values()) {
        if (!this.samples.containsKey(cue))
          throw new IllegalArgumentException("Missing cue: " + cue);
      }
    }

    public Sample sample(Cue cue) {
      if (cue == null) throw new IllegalArgumentException("Missing cue");
      return samples.get(cue);
    }

    /** UI should show this before committing a selection, especially for key schemes. */
    public String mappingSummary() {
      StringBuilder text = new StringBuilder(description);
      for (Cue cue : Cue.values()) {
        Sample sample = sample(cue);
        text.append('\n')
            .append(cue)
            .append(": ")
            .append(sample.title)
            .append(" — ")
            .append(sample.mappingNote);
      }
      return text.toString();
    }
  }

  private static final String FIRMWARE_SOURCE =
      "Firmware existente Nokia 5320 RM-409 do projeto em assets/presets/nokia-5320.zip.000…003;"
          + "SHA-256 e32aa3a1b630d9206ed04b1127145f5e9b085d55dc22930f93f520ee061f78e9；"
          + "Caminho original z:/system/sounds/digital/; veja detalhes em sounds/nokia-5320/provenance.json";
  private static final String FIRMWARE_RIGHTS =
      "Áudio de firmware proprietário Nokia; extraído apenas de firmwares existentes no projeto do usuário, sem reivindicação de licença aberta ou permissão de redistribuição. Verifique os direitos de firmware/áudio antes de distribuir o APK.";
  private static final List<Scheme> BUILT_INS = createBuiltIns();

  private NokiaSoundCatalog() {}

  public static List<Scheme> builtIns() {
    return BUILT_INS;
  }

  public static Scheme findBuiltIn(String id) {
    for (Scheme scheme : BUILT_INS) if (scheme.id.equals(id)) return scheme;
    return null;
  }

  public static boolean isSafeImportedId(String id) {
    return id != null && id.matches("local-[a-f0-9]{32}");
  }

  /** Local files never acquire a Nokia-original claim, even if the user labels them Nokia. */
  public static Scheme imported(String id, String title, String rightsNote) {
    if (!isSafeImportedId(id)) throw new IllegalArgumentException("Invalid imported sound id");
    EnumMap<Cue, Sample> map = new EnumMap<>(Cue.class);
    for (Cue cue : Cue.values())
      map.put(
          cue,
          new Sample(
              null, title, "Áudio local do usuário", false, true, "O mesmo som curto importado pelo usuário é usado para " + cue + "; origem não verificada pelo app, não alegado som original Nokia"));
    return new Scheme(
        id, title, "Importação local · Mesmo WAV mapeado para 5 tipos de operações", "WAV PCM16 local selecionado pelo usuário", rightsNote, true, map);
  }

  private static Sample original(String file, String title, boolean repurposed, String note) {
    return new Sample("sounds/nokia-5320/" + file + ".wav", title, file, true, repurposed, note);
  }

  private static List<Scheme> createBuiltIns() {
    List<Scheme> schemes = new ArrayList<>();
    EnumMap<Cue, Sample> system = new EnumMap<>(Cue.class);
    system.put(
        Cue.KEY, original("basic_tone", "5320 Tom de alerta básico", true, "Tom de tecla independente não encontrado; usando basic_tone original, não o som original"));
    system.put(
        Cue.MOVE, original("basic_tone", "5320 Tom de alerta básico", true, "A cena de navegação reusa o basic_tone original, não um mapeamento de navegação original verificado"));
    system.put(
        Cue.CONFIRM, original("namediallerconfirmtone", "5320 Confirmação de voz", true, "Confirmar reutilização do som original de confirmação de discagem por voz no cenário"));
    system.put(Cue.BACK, original("stopping_tone", "5320 Aviso de parada", true, "Cenário de retorno reusa stopping_tone original"));
    system.put(Cue.ERROR, original("error_tone", "5320 Aviso de erro", false, "error_tone original; para aviso de erro, não sintetizado"));
    schemes.add(
        new Scheme(
            DEFAULT_SCHEME,
            "Nokia 5320 · Som original do sistema",
            "Combinação de sons originais do sistema; a reutilização em cenários específicos é claramente indicada.",
            FIRMWARE_SOURCE,
            FIRMWARE_RIGHTS,
            false,
            system));

    EnumMap<Cue, Sample> camera = new EnumMap<>(Cue.class);
    camera.put(Cue.KEY, original("camcorderstart", "5320 Início de câmera", true, "Tom de tecla independente não encontrado; usando som de início de câmera original, não o som original"));
    camera.put(Cue.MOVE, original("camcorderstart", "5320 Início de câmera", true, "A cena de navegação reusa o som de inicialização de câmera original"));
    camera.put(Cue.CONFIRM, original("camcordercapture", "5320 Obturador de câmera", true, "Confirmar reutilização do som original do obturador da câmera no cenário"));
    camera.put(Cue.BACK, original("camcorderstop", "5320 Parada de câmera", true, "Cenário de retorno reusa som de parada de câmera original"));
    camera.put(
        Cue.ERROR, original("error_tone", "5320 Aviso de erro", true, "O esquema da câmera carece de som de erro dedicado; revertendo para o error_tone original do sistema 5320"));
    schemes.add(
        new Scheme(
            "5320-camera",
            "Nokia 5320 · Som original da câmera",
            "Som original de início/obturador/parada da câmera; áudio PCM8 apenas expandido sem perdas para PCM16.",
            FIRMWARE_SOURCE,
            FIRMWARE_RIGHTS,
            false,
            camera));

    EnumMap<Cue, Sample> voice = new EnumMap<>(Cue.class);
    voice.put(
        Cue.KEY, original("namediallerconfirmtone", "5320 Confirmação de voz", true, "Tom de tecla independente não encontrado; usando som de confirmação de voz original, não o som original"));
    voice.put(Cue.MOVE, original("namediallerstarttone", "5320 Início de voz", true, "A cena de navegação reusa o som de discagem por voz original"));
    voice.put(
        Cue.CONFIRM, original("namediallerconfirmtone", "5320 Confirmação de voz", true, "Confirmar reutilização do som original de confirmação de discagem por voz no cenário"));
    voice.put(
        Cue.BACK,
        original("stopping_tone", "5320 Aviso de parada", true, "Esquema de voz sem som de voltar dedicado; fallback para stopping_tone do sistema 5320"));
    voice.put(
        Cue.ERROR,
        original(
            "camcorderjavacapture", "5320 Obturador de câmera Java", true, "Esquema de voz sem som de erro dedicado; reusando obturador da câmera Java original, não mapeamento de erro original"));
    schemes.add(
        new Scheme(
            "5320-voice",
            "Nokia 5320 · Som original da voz",
            "Som original de ativação/confirmação de voz; fallback para som original do 5320 quando ausente.",
            FIRMWARE_SOURCE,
            FIRMWARE_RIGHTS,
            false,
            voice));

    EnumMap<Cue, Sample> synthetic = new EnumMap<>(Cue.class);
    String[] files = {"move", "move", "confirm", "back", "error"};
    for (Cue cue : Cue.values())
      synthetic.put(
          cue,
          new Sample(
              "sounds/" + files[cue.ordinal()] + ".wav",
              "Sintetizado original " + cue,
              "Sintetizado pelo próprio projeto",
              false,
              false,
              "Sintetizado via código original, gravação não original Nokia"));
    schemes.add(
        new Scheme(
            SYNTHETIC,
            "Sintetizado retrô original · Som não original Nokia",
            "Manter efeitos sonoros sintetizados originais como esquema independente.",
            "tools/generate-nokia-sounds.py",
            "Sintetizado por programa original do projeto; não contém amostras de dispositivos Nokia.",
            false,
            synthetic));
    return Collections.unmodifiableList(schemes);
  }
}

package com.nokia.ultra;

import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** PC keyboard identities for handset mappings, independent of the handset's layout.
 *
 * <p>Printable keys use an unshifted US layout; IntlRo/IntlYen and IME keys retain their
 * Japanese/Korean identities. Numpad digits describe NumLock-on input. Legacy keyCode
 * follows common Chromium/Windows values (0 where there is no portable legacy value).
 * androidCode is -1 when Android has no exact physical key or would perform system
 * navigation instead. Such entries must be delivered through the DOM bridge.
 */
final class BrowserKeyboard {
  static final class Key {
    final String id;
    final String label;
    final String category;
    final String key;
    final String code;
    final int keyCode;
    final int location;
    final int androidCode;
    final int metaState;

    private Key(String id, String label, String category, String key, String code,
        int keyCode, int location, int androidCode, int metaState) {
      this.id = id;
      this.label = label;
      this.category = category;
      this.key = key;
      this.code = code;
      this.keyCode = keyCode;
      this.location = location;
      this.androidCode = androidCode;
      this.metaState = metaState;
    }
  }

  private static final String LETTERS = "Letras";
  private static final String DIGITS = "Números";
  private static final String PUNCTUATION = "Pontuação";
  private static final String CONTROL = "Controle e modificadores";
  private static final String NAVIGATION = "Cursor e navegação";
  private static final String NUMPAD = "Teclado numérico";
  private static final String FUNCTION = "Tecla de função";
  private static final String INTERNATIONAL = "Idioma e método de entrada";
  private static final String MEDIA = "Mídia e volume";
  private static final String APPLICATION = "Navegador e apps";
  private static final String EDITING = "Edição estendida";
  private static final String DEVICE = "Controle do dispositivo";

  private static final Map<String, Key> BY_ID;
  private static final List<Key> KEYS;
  private static final Map<String, List<Key>> BY_CATEGORY;
  private static final String[] CATEGORIES;

  static {
    Builder b = new Builder();
    for (int i = 0; i < 26; i++) {
      char upper = (char) ('A' + i);
      b.add(LETTERS, "Key" + upper, String.valueOf(upper),
          String.valueOf((char) ('a' + i)), 65 + i, 0, KeyEvent.KEYCODE_A + i);
    }
    for (int i = 0; i < 10; i++) {
      b.add(DIGITS, "Digit" + i, String.valueOf(i), String.valueOf(i),
          48 + i, 0, KeyEvent.KEYCODE_0 + i);
    }

    b.add(PUNCTUATION, "Backquote", "` / ~", "`", 192, 0, KeyEvent.KEYCODE_GRAVE);
    b.add(PUNCTUATION, "Minus", "- / _", "-", 189, 0, KeyEvent.KEYCODE_MINUS);
    b.add(PUNCTUATION, "Equal", "= / +", "=", 187, 0, KeyEvent.KEYCODE_EQUALS);
    b.add(PUNCTUATION, "BracketLeft", "[ / {", "[", 219, 0, KeyEvent.KEYCODE_LEFT_BRACKET);
    b.add(PUNCTUATION, "BracketRight", "] / }", "]", 221, 0, KeyEvent.KEYCODE_RIGHT_BRACKET);
    b.add(PUNCTUATION, "Backslash", "\\ / |", "\\", 220, 0, KeyEvent.KEYCODE_BACKSLASH);
    b.add(PUNCTUATION, "Semicolon", "; / :", ";", 186, 0, KeyEvent.KEYCODE_SEMICOLON);
    b.add(PUNCTUATION, "Quote", "' / \"", "'", 222, 0, KeyEvent.KEYCODE_APOSTROPHE);
    b.add(PUNCTUATION, "Comma", ", / <", ",", 188, 0, KeyEvent.KEYCODE_COMMA);
    b.add(PUNCTUATION, "Period", ". / >", ".", 190, 0, KeyEvent.KEYCODE_PERIOD);
    b.add(PUNCTUATION, "Slash", "/ / ?", "/", 191, 0, KeyEvent.KEYCODE_SLASH);
    // Convenience identity: preserves a handset # without pretending it is unshifted Digit3.
    b.add(new Key("Hash", "# Sustenido", PUNCTUATION, "#", "Digit3", 51, 0,
        KeyEvent.KEYCODE_3, KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON));

    b.add(CONTROL, "Escape", "Esc Sair", "Escape", 27, 0, KeyEvent.KEYCODE_ESCAPE);
    b.add(CONTROL, "Tab", "Tab Tabulação", "Tab", 9, 0, KeyEvent.KEYCODE_TAB);
    b.add(CONTROL, "CapsLock", "Caps Lock", "CapsLock", 20, 0, KeyEvent.KEYCODE_CAPS_LOCK);
    b.add(CONTROL, "Backspace", "Backspace", "Backspace", 8, 0, KeyEvent.KEYCODE_DEL);
    b.add(CONTROL, "Enter", "Enter", "Enter", 13, 0, KeyEvent.KEYCODE_ENTER);
    b.add(CONTROL, "Space", "Espaço Space", " ", 32, 0, KeyEvent.KEYCODE_SPACE);
    b.add(CONTROL, "ShiftLeft", "Shift esquerdo", "Shift", 16, 1, KeyEvent.KEYCODE_SHIFT_LEFT);
    b.add(CONTROL, "ShiftRight", "Shift Direito", "Shift", 16, 2, KeyEvent.KEYCODE_SHIFT_RIGHT);
    b.add(CONTROL, "ControlLeft", "Ctrl esquerdo", "Control", 17, 1, KeyEvent.KEYCODE_CTRL_LEFT);
    b.add(CONTROL, "ControlRight", "Ctrl Direito", "Control", 17, 2, KeyEvent.KEYCODE_CTRL_RIGHT);
    b.add(CONTROL, "AltLeft", "Alt Esquerdo", "Alt", 18, 1, KeyEvent.KEYCODE_ALT_LEFT);
    b.add(CONTROL, "AltRight", "Alt Direito", "Alt", 18, 2, KeyEvent.KEYCODE_ALT_RIGHT);
    b.add(CONTROL, "MetaLeft", "Win esquerdo / Meta", "Meta", 91, 1, KeyEvent.KEYCODE_META_LEFT);
    b.add(CONTROL, "MetaRight", "Win / Meta Direito", "Meta", 92, 2, KeyEvent.KEYCODE_META_RIGHT);
    b.add(CONTROL, "ContextMenu", "Menu Menu", "ContextMenu", 93, 0, KeyEvent.KEYCODE_MENU);
    b.add(CONTROL, "Fn", "Fn Modificador de função", "Fn", 0, 0, KeyEvent.KEYCODE_FUNCTION);
    b.add(CONTROL, "FnLock", "Bloqueio Fn", "FnLock", 0, 0, -1);

    b.add(NAVIGATION, "ArrowUp", "↑ Cima", "ArrowUp", 38, 0, KeyEvent.KEYCODE_DPAD_UP);
    b.add(NAVIGATION, "ArrowDown", "↓ Baixo", "ArrowDown", 40, 0, KeyEvent.KEYCODE_DPAD_DOWN);
    b.add(NAVIGATION, "ArrowLeft", "← Esquerda", "ArrowLeft", 37, 0, KeyEvent.KEYCODE_DPAD_LEFT);
    b.add(NAVIGATION, "ArrowRight", "→ Direita", "ArrowRight", 39, 0, KeyEvent.KEYCODE_DPAD_RIGHT);
    b.add(NAVIGATION, "Insert", "Insert Inserir", "Insert", 45, 0, KeyEvent.KEYCODE_INSERT);
    b.add(NAVIGATION, "Delete", "Delete Excluir", "Delete", 46, 0, KeyEvent.KEYCODE_FORWARD_DEL);
    // KEYCODE_HOME means Android's launcher, not the PC Home key.
    b.add(NAVIGATION, "Home", "Home Início da linha", "Home", 36, 0, KeyEvent.KEYCODE_MOVE_HOME);
    b.add(NAVIGATION, "End", "End Fim da linha", "End", 35, 0, KeyEvent.KEYCODE_MOVE_END);
    b.add(NAVIGATION, "PageUp", "Page Up Pág acima", "PageUp", 33, 0, KeyEvent.KEYCODE_PAGE_UP);
    b.add(NAVIGATION, "PageDown", "Page Down Pág abaixo", "PageDown", 34, 0, KeyEvent.KEYCODE_PAGE_DOWN);

    for (int i = 0; i < 10; i++) {
      b.add(NUMPAD, "Numpad" + i, "Teclado numérico " + i, String.valueOf(i),
          96 + i, 3, KeyEvent.KEYCODE_NUMPAD_0 + i);
    }
    b.add(NUMPAD, "NumLock", "Num Lock", "NumLock", 144, 3, KeyEvent.KEYCODE_NUM_LOCK);
    b.add(NUMPAD, "NumpadDivide", "Teclado numérico /", "/", 111, 3, KeyEvent.KEYCODE_NUMPAD_DIVIDE);
    b.add(NUMPAD, "NumpadMultiply", "Teclado numérico *", "*", 106, 3, KeyEvent.KEYCODE_NUMPAD_MULTIPLY);
    b.add(NUMPAD, "NumpadSubtract", "Teclado numérico -", "-", 109, 3, KeyEvent.KEYCODE_NUMPAD_SUBTRACT);
    b.add(NUMPAD, "NumpadAdd", "Teclado numérico +", "+", 107, 3, KeyEvent.KEYCODE_NUMPAD_ADD);
    b.add(NUMPAD, "NumpadDecimal", "Teclado numérico .", ".", 110, 3, KeyEvent.KEYCODE_NUMPAD_DOT);
    b.add(NUMPAD, "NumpadEnter", "Teclado numérico Enter", "Enter", 13, 3, KeyEvent.KEYCODE_NUMPAD_ENTER);
    b.add(NUMPAD, "NumpadEqual", "Teclado numérico =", "=", 187, 3, KeyEvent.KEYCODE_NUMPAD_EQUALS);
    b.add(NUMPAD, "NumpadComma", "Teclado numérico ,", ",", 108, 3, KeyEvent.KEYCODE_NUMPAD_COMMA);
    b.add(NUMPAD, "NumpadParenLeft", "Teclado numérico (", "(", 0, 3, KeyEvent.KEYCODE_NUMPAD_LEFT_PAREN);
    b.add(NUMPAD, "NumpadParenRight", "Teclado numérico )", ")", 0, 3, KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN);
    b.add(NUMPAD, "NumpadBackspace", "Teclado numérico Backspace", "Backspace", 8, 3, -1);
    b.add(NUMPAD, "NumpadClear", "Teclado numérico Limpar", "Clear", 12, 3, -1);
    b.add(NUMPAD, "NumpadClearEntry", "Teclado numérico Limpar Entrada", "Clear", 12, 3, -1);
    b.add(NUMPAD, "NumpadHash", "Teclado numérico #", "#", 0, 3, -1);
    b.add(NUMPAD, "NumpadStar", "Teclado numérico do telefone *", "*", 0, 3, -1);
    b.add(NUMPAD, "NumpadMemoryAdd", "Teclado numérico Somar Memória", "MemoryAdd", 0, 3, -1);
    b.add(NUMPAD, "NumpadMemoryClear", "Teclado numérico Limpar Memória", "MemoryClear", 0, 3, -1);
    b.add(NUMPAD, "NumpadMemoryRecall", "Teclado numérico Ler Memória", "MemoryRecall", 0, 3, -1);
    b.add(NUMPAD, "NumpadMemoryStore", "Teclado numérico Armazenar Memória", "MemoryStore", 0, 3, -1);
    b.add(NUMPAD, "NumpadMemorySubtract", "Teclado numérico Subtrair Memória", "MemorySubtract", 0, 3, -1);

    for (int i = 1; i <= 24; i++) {
      b.add(FUNCTION, "F" + i, "F" + i, "F" + i, 111 + i, 0,
          i <= 12 ? KeyEvent.KEYCODE_F1 + i - 1 : -1);
    }
    b.add(FUNCTION, "PrintScreen", "Print Captura de tela", "PrintScreen", 44, 0, KeyEvent.KEYCODE_SYSRQ);
    b.add(FUNCTION, "ScrollLock", "Scroll Lock", "ScrollLock", 145, 0, KeyEvent.KEYCODE_SCROLL_LOCK);
    b.add(FUNCTION, "Pause", "Pause Pausa", "Pause", 19, 0, KeyEvent.KEYCODE_BREAK);

    // IntlBackslash is the extra ISO key, not the ANSI Backslash key.
    b.add(INTERNATIONAL, "IntlBackslash", "ISO \\ / |", "\\", 226, 0, -1);
    b.add(INTERNATIONAL, "IntlRo", "Japonês ろ", "\\", 226, 0, KeyEvent.KEYCODE_RO);
    b.add(INTERNATIONAL, "IntlYen", "Japonês ¥ / |", "¥", 220, 0, KeyEvent.KEYCODE_YEN);
    b.add(INTERNATIONAL, "Convert", "Converter Convert", "Convert", 28, 0, KeyEvent.KEYCODE_HENKAN);
    b.add(INTERNATIONAL, "NonConvert", "Sem conversão NonConvert", "NonConvert", 29, 0, KeyEvent.KEYCODE_MUHENKAN);
    b.add(INTERNATIONAL, "KanaMode", "かな Kana", "KanaMode", 21, 0, KeyEvent.KEYCODE_KATAKANA_HIRAGANA);
    b.add(INTERNATIONAL, "Lang1", "Coreano Hangul", "HangulMode", 21, 0, -1);
    b.add(INTERNATIONAL, "Lang2", "Hanja Hanja", "HanjaMode", 25, 0, -1);
    b.add(INTERNATIONAL, "Lang3", "Katakana Katakana", "Katakana", 0, 0, -1);
    b.add(INTERNATIONAL, "Lang4", "Hiragana", "Hiragana", 0, 0, -1);
    b.add(INTERNATIONAL, "Lang5", "Largura inteira / Meia largura", "ZenkakuHankaku", 0, 0, KeyEvent.KEYCODE_ZENKAKU_HANKAKU);

    b.add(MEDIA, "AudioVolumeMute", "Silencioso", "AudioVolumeMute", 173, 0, KeyEvent.KEYCODE_VOLUME_MUTE);
    b.add(MEDIA, "AudioVolumeDown", "Volume -", "AudioVolumeDown", 174, 0, KeyEvent.KEYCODE_VOLUME_DOWN);
    b.add(MEDIA, "AudioVolumeUp", "Volume +", "AudioVolumeUp", 175, 0, KeyEvent.KEYCODE_VOLUME_UP);
    b.add(MEDIA, "MediaPlayPause", "Reproduzir / Pausar", "MediaPlayPause", 179, 0, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    b.add(MEDIA, "MediaStop", "Parar reprodução", "MediaStop", 178, 0, KeyEvent.KEYCODE_MEDIA_STOP);
    b.add(MEDIA, "MediaTrackNext", "Próxima faixa", "MediaTrackNext", 176, 0, KeyEvent.KEYCODE_MEDIA_NEXT);
    b.add(MEDIA, "MediaTrackPrevious", "Faixa anterior", "MediaTrackPrevious", 177, 0, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    b.add(MEDIA, "MediaSelect", "Player de mídia", "LaunchMediaPlayer", 181, 0, KeyEvent.KEYCODE_MUSIC);
    b.add(MEDIA, "MediaRecord", "Gravar", "MediaRecord", 0, 0, KeyEvent.KEYCODE_MEDIA_RECORD);
    b.add(MEDIA, "MediaRewind", "Retroceder", "MediaRewind", 0, 0, KeyEvent.KEYCODE_MEDIA_REWIND);
    b.add(MEDIA, "MediaFastForward", "Avanço rápido", "MediaFastForward", 0, 0, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD);
    b.add(MEDIA, "Eject", "Ejetar disco óptico", "Eject", 0, 0, KeyEvent.KEYCODE_MEDIA_EJECT);

    // Browser commands are DOM-only: Android Back/Home/Explorer/Search can leave the page.
    b.add(APPLICATION, "BrowserBack", "Voltar no navegador", "BrowserBack", 166, 0, -1);
    b.add(APPLICATION, "BrowserForward", "Avançar no navegador", "BrowserForward", 167, 0, -1);
    b.add(APPLICATION, "BrowserRefresh", "Atualizar navegador", "BrowserRefresh", 168, 0, -1);
    b.add(APPLICATION, "BrowserStop", "Parar carregamento", "BrowserStop", 169, 0, -1);
    b.add(APPLICATION, "BrowserSearch", "Busca do navegador", "BrowserSearch", 170, 0, -1);
    b.add(APPLICATION, "BrowserFavorites", "Favoritos do navegador", "BrowserFavorites", 171, 0, -1);
    b.add(APPLICATION, "BrowserHome", "Página inicial do navegador", "BrowserHome", 172, 0, -1);
    b.add(APPLICATION, "LaunchMail", "E-mail", "LaunchMail", 180, 0, KeyEvent.KEYCODE_ENVELOPE);
    b.add(APPLICATION, "LaunchApp1", "Aplicativo 1 / Meu Computador", "LaunchApplication1", 182, 0, -1);
    b.add(APPLICATION, "LaunchApp2", "Aplicativo 2 / Calculadora", "LaunchApplication2", 183, 0, -1);

    b.add(EDITING, "Again", "Refazer", "Again", 0, 0, -1);
    b.add(EDITING, "Undo", "Desfazer Undo", "Undo", 0, 0, -1);
    b.add(EDITING, "Cut", "Recortar Cut", "Cut", 0, 0, KeyEvent.KEYCODE_CUT);
    b.add(EDITING, "Copy", "Copiar Copy", "Copy", 0, 0, KeyEvent.KEYCODE_COPY);
    b.add(EDITING, "Paste", "Colar Paste", "Paste", 0, 0, KeyEvent.KEYCODE_PASTE);
    b.add(EDITING, "Find", "Buscar Find", "Find", 0, 0, -1);
    b.add(EDITING, "Open", "Abrir Open", "Open", 0, 0, -1);
    b.add(EDITING, "Props", "Propriedades Props", "Props", 0, 0, -1);
    b.add(EDITING, "Select", "Selecionar (Select)", "Select", 41, 0, -1);
    b.add(EDITING, "Help", "Ajuda Help", "Help", 47, 0, KeyEvent.KEYCODE_HELP);

    b.add(DEVICE, "Power", "Liga/Desliga Power", "Power", 0, 0, -1);
    b.add(DEVICE, "Sleep", "Repouso Sleep", "Standby", 95, 0, -1);
    b.add(DEVICE, "WakeUp", "Despertar Wake", "WakeUp", 0, 0, -1);

    BY_ID = Collections.unmodifiableMap(new LinkedHashMap<>(b.byId));
    KEYS = Collections.unmodifiableList(new ArrayList<>(b.byId.values()));
    Map<String, List<Key>> categories = new LinkedHashMap<>();
    for (Key key : KEYS) {
      List<Key> list = categories.get(key.category);
      if (list == null) {
        list = new ArrayList<>();
        categories.put(key.category, list);
      }
      list.add(key);
    }
    Map<String, List<Key>> immutableCategories = new LinkedHashMap<>();
    for (Map.Entry<String, List<Key>> entry : categories.entrySet()) {
      immutableCategories.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
    }
    BY_CATEGORY = Collections.unmodifiableMap(immutableCategories);
    CATEGORIES = categories.keySet().toArray(new String[0]);
  }

  private BrowserKeyboard() {}

  static Key find(String id) { return BY_ID.get(id); }

  static List<Key> keys() { return KEYS; }

  static String[] categories() { return CATEGORIES.clone(); }

  static List<Key> keysInCategory(String category) {
    List<Key> keys = BY_CATEGORY.get(category);
    return keys == null ? Collections.emptyList() : keys;
  }

  private static final class Builder {
    final Map<String, Key> byId = new LinkedHashMap<>();

    void add(String category, String code, String label, String key, int keyCode,
        int location, int androidCode) {
      add(new Key(code, label, category, key, code, keyCode, location, androidCode, 0));
    }

    void add(Key key) {
      if (byId.put(key.id, key) != null) throw new IllegalStateException("Duplicate key: " + key.id);
    }
  }
}

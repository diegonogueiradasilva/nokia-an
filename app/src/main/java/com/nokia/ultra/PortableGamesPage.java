package com.nokia.ultra;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.widget.AppCompatTextView;
import com.nokia.ultra.consolecore.ConsoleCore;
import com.nokia.ultra.wie.WieCore;
import com.nokia.ultra.wie.WieSpeedPolicy;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** All portable-emulator pages live in the handset's logical LCD coordinate space. */
final class PortableGamesPage extends FrameLayout {
  interface Host {
    void exit();
    void lcdOrientation(String orientation);
    void requestPhoneStorage();
    void requestDirectory();
  }
  private static final String[] SYSTEMS = {"Tudo", "FC", "SFC", "GB", "GBC", "GBA", "MD", "PCE"};
  private final Activity activity;
  private final DeviceServices device;
  private final Host host;
  private final String category;
  private final PortableGameStore store;
  private final SharedPreferences settings;
  private final ExecutorService io = Executors.newSingleThreadExecutor();
  private final FrameLayout viewport, pages;
  private final ArrayList<TextView> choices = new ArrayList<>();
  private final ArrayList<Runnable> actions = new ArrayList<>();
  private final PortableKeyMapping.HeldButtons held = new PortableKeyMapping.HeldButtons();
  private final java.util.Set<String> commandOwners = new java.util.HashSet<>();
  private LinearLayout content;
  private TextView heading, footer;
  private ScrollView scroll;
  private PortableGameView game;
  private PortableGameStore.Entry current;
  private PortableKeyMapping mapping;
  private Runnable backAction, redraw;
  private String system = "Tudo", pageKind = "library";
  private boolean active, destroyed, busy, playing, overlayPaused;
  private int index, columns = 1, gridStart, slot, revision, statePage = -1;
  private long session;
  private String navigationOwner = "", navigationDirection = "";
  private final Runnable navigationRepeat = new Runnable() {
    @Override public void run() {
      if (destroyed || !active || overlayPaused || playing || navigationDirection.isEmpty()
          || !commandOwners.contains(navigationOwner)) return;
      moveMenu(navigationDirection);
      postDelayed(this, 80);
    }
  };

  PortableGamesPage(Activity activity, DeviceServices device, String category, Host host) {
    super(activity);
    this.activity = activity; this.device = device; this.host = host;
    this.category = "korean".equals(category) ? "korean" : "console";
    store = new PortableGameStore(activity.getFilesDir(), this.category);
    settings = activity.getSharedPreferences("portable_" + this.category, Activity.MODE_PRIVATE);
    slot = Math.max(0, Math.min(9, settings.getInt("slot", 0)));
    setBackgroundColor(Color.BLACK); setClipChildren(true); setClipToPadding(true);
    viewport = new FrameLayout(activity); addView(viewport, new LayoutParams(-1, -1));
    pages = new FrameLayout(activity); addView(pages, new LayoutParams(-1, -1));
    setContentDescription(title() + ", todas as páginas na LCD do aparelho, controladas pelo teclado físico");
    library();
  }
  String resourceKind() { return "portable:" + category; }
  private boolean korean() { return "korean".equals(category); }
  private String title() { return korean() ? "Emulador da versão coreana" : "Miniconsole"; }
  private TextView text(String value, int size) {
    TextView v = new TextView(activity); v.setText(value); v.setTextColor(Color.WHITE);
    v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size); v.setIncludeFontPadding(false);
    v.setPadding(5, 5, 5, 5); v.setGravity(Gravity.CENTER_VERTICAL); return v;
  }
  private final class SquareTile extends AppCompatTextView {
    SquareTile() { super(activity); }
    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
      int side = MeasureSpec.getSize(widthMeasureSpec);
      if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) side = getSuggestedMinimumWidth();
      side = Math.max(1, side);
      super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
    }
  }
  /** Fixed cells avoid GridLayout's zero-width/weight measurement changing row heights. */
  private final class ConsoleGrid extends GridLayout {
    ConsoleGrid() { super(activity); setColumnCount(3); }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
      int width = MeasureSpec.getSize(widthSpec);
      int side = Math.max(1, (width - 12) / 3);
      for (int i = 0; i < getChildCount(); i++) {
        GridLayout.LayoutParams p = (GridLayout.LayoutParams) getChildAt(i).getLayoutParams();
        p.width = side; p.height = side;
        p.rowSpec = GridLayout.spec(i / 3);
        p.columnSpec = GridLayout.spec(i % 3);
      }
      super.onMeasure(widthSpec, heightSpec);
    }
  }
  private android.graphics.drawable.Drawable tileFace(boolean selected) {
    android.graphics.drawable.GradientDrawable shadow = new android.graphics.drawable.GradientDrawable();
    shadow.setColor(0xff031522); shadow.setCornerRadius(7);
    android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
        selected ? new int[] {0xffe8faff, 0xffa6daf4, 0xff69acd4}
                 : new int[] {0xff447995, 0xff28516d, 0xff17364f});
    face.setCornerRadius(6); face.setStroke(1, selected ? 0xffeffcff : 0xff6695ad);
    android.graphics.drawable.GradientDrawable highlight = new android.graphics.drawable.GradientDrawable();
    highlight.setColor(Color.TRANSPARENT); highlight.setCornerRadius(5);
    highlight.setStroke(1, selected ? 0xffbfe9fa : 0xff365d76);
    android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
        new android.graphics.drawable.Drawable[] {shadow, face, highlight});
    layers.setLayerInset(0, 0, 3, 0, 0);
    layers.setLayerInset(1, 0, 0, 0, 4);
    layers.setLayerInset(2, 2, 2, 2, 6);
    return layers;
  }
  private void styleTile(TextView tile) {
    android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
    states.addState(new int[] {android.R.attr.state_selected}, tileFace(true));
    states.addState(new int[] {android.R.attr.state_pressed}, tileFace(true));
    states.addState(new int[] {}, tileFace(false));
    tile.setBackground(states);
    tile.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15);
    tile.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    tile.setEllipsize(android.text.TextUtils.TruncateAt.END);
    tile.setPadding(5, 5, 5, 9);
  }
  private Bitmap gameIcon(PortableGameStore.Entry entry) {
    if (!korean() || entry.packageFile == null) return null;
    try (ZipFile archive = new ZipFile(entry.packageFile)) {
      String[] preferred = {"small.png", "middle.png", "big.png"};
      for (String wanted : preferred) {
        java.util.Enumeration<? extends ZipEntry> all = archive.entries();
        while (all.hasMoreElements()) {
          ZipEntry candidate = all.nextElement();
          String name = candidate.getName(); int slash = name.lastIndexOf('/');
          if (!candidate.isDirectory() && name.substring(slash + 1).equalsIgnoreCase(wanted)) {
            try (InputStream input = archive.getInputStream(candidate)) {
              Bitmap decoded = BitmapFactory.decodeStream(input);
              if (decoded != null) return decoded;
            }
          }
        }
      }
    } catch (Exception ignored) { }
    return null;
  }
  private void pauseInput() { releaseKeys(); if (game != null) game.setPaused(true); }
  private void page(String title, String kind, Runnable back, Runnable refresh) {
    removeCallbacks(navigationRepeat); navigationDirection = ""; navigationOwner = "";
    pauseInput(); playing = false; revision++; pageKind = kind; redraw = refresh;
    pages.removeAllViews(); pages.setVisibility(VISIBLE); pages.setBackgroundColor(0xff092744);
    choices.clear(); actions.clear(); index = 0; columns = 1; gridStart = Integer.MAX_VALUE; backAction = back;
    LinearLayout root = new LinearLayout(activity); root.setOrientation(LinearLayout.VERTICAL);
    pages.addView(root, new LayoutParams(-1, -1));
    heading = text(title, 20); heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    heading.setSingleLine(true); heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
    heading.setBackgroundColor(0xff164b71); root.addView(heading, new LinearLayout.LayoutParams(-1, 32));
    scroll = new ScrollView(activity); scroll.setFillViewport(false);
    content = new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout keys = new LinearLayout(activity); keys.setBackgroundColor(0xff164b71);
    TextView select = text("Selecionar", 18); select.setGravity(Gravity.CENTER);
    select.setOnClickListener(v -> accept()); keys.addView(select, new LinearLayout.LayoutParams(0, 30, 1));
    footer = text("Menu", 18); footer.setGravity(Gravity.CENTER); footer.setOnClickListener(v -> options());
    keys.addView(footer, new LinearLayout.LayoutParams(0, 30, 1));
    TextView cancel = text("Voltar", 18); cancel.setGravity(Gravity.CENTER); cancel.setOnClickListener(v -> back());
    keys.addView(cancel, new LinearLayout.LayoutParams(0, 30, 1)); root.addView(keys);
  }
  private TextView choice(String label, Runnable action) { return choice(label, action, false); }
  private TextView choice(String label, Runnable action, boolean square) {
    TextView row = square ? new SquareTile() : new TextView(activity);
    row.setText(label); row.setTextColor(Color.WHITE); row.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20);
    row.setIncludeFontPadding(false); row.setPadding(5, 5, 5, 5); row.setGravity(Gravity.CENTER_VERTICAL);
    row.setFocusable(true); row.setFocusableInTouchMode(true); final int position = choices.size();
    choices.add(row); actions.add(action);
    row.setOnClickListener(v -> { select(position); action.run(); });
    row.setOnFocusChangeListener((v, focus) -> { if (focus) select(position); });
    return row;
  }
  private void row(String label, Runnable action) { content.addView(choice(label, action), new LinearLayout.LayoutParams(-1, -2)); }
  private void explanation(String body) { content.addView(text(body, 18), new LinearLayout.LayoutParams(-1, -2)); }
  private void select(int position) {
    if (choices.isEmpty()) return;
    index = Math.max(0, Math.min(position, choices.size() - 1));
    for (int i = 0; i < choices.size(); i++) {
      TextView v = choices.get(i); boolean selected = index == i;
      v.setSelected(selected); v.setTextColor(selected ? 0xff092744 : Color.WHITE);
      if (!(v instanceof SquareTile)) v.setBackgroundColor(selected ? 0xffb8e8ff : 0xff17405d);
      else v.setShadowLayer(1, 0, 1, selected ? 0x55ffffff : 0xff10283b);
    }
    TextView v = choices.get(index);
    v.post(() -> { if (!destroyed && index < choices.size() && choices.get(index) == v)
      v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), false); });
  }
  private void accept() { if (!actions.isEmpty()) actions.get(index).run(); }
  private void move(String direction) { select(PortableMenuNavigation.move(index, choices.size(), gridStart, columns, direction)); }
  private void moveMenu(String direction) {
    if ("message".equals(pageKind) && ("UP".equals(direction) || "DOWN".equals(direction)))
      scroll.smoothScrollBy(0, "UP".equals(direction) ? -90 : 90);
    else move(direction);
  }
  void back() { if (playing) options(); else if (backAction != null) backAction.run(); }

  private void library() {
    if (destroyed) return;
    page(title() + (korean() ? "" : " · " + system), "library", host::exit, this::library);
    row(busy ? "Processando arquivos do jogo…" : "+ Importar" + (korean() ? "ZIP original" : " ROM / ZIP"), () -> { if (!busy) fileRoots(false); });
    if (!korean()) row("Filtro de console:" + system, () -> choose("Selecionar host", SYSTEMS, Arrays.asList(SYSTEMS).indexOf(system),
        i -> { system = SYSTEMS[i]; library(); }, this::library));
    columns = korean() ? 1 : 3;
    gridStart = choices.size();
    final int owner = revision;
    io.execute(() -> {
      try {
        List<PortableGameStore.Entry> entries = store.list();
        post(() -> {
          if (destroyed || owner != revision) return;
            GridLayout grid = korean() ? new GridLayout(activity) : new ConsoleGrid(); grid.setColumnCount(korean() ? 1 : 3); columns = korean() ? 1 : 3; gridStart = choices.size();
            content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
            int count = 0;
            // Korean ZIP entries display the game's bundled S/M/L icon in a one-column list.
            // Console systems use square, three-column tiles, matching the reference launcher.
            for (PortableGameStore.Entry entry : entries) {
              if (!"Tudo".equals(system) && !system.equals(entry.system)) continue;
              TextView tile = choice(korean() ? "" : entry.system + "\n" + entry.title,
                  () -> { if (!busy) run(entry); }, !korean());
              tile.setMinHeight(korean() ? 76 : 0); tile.setMaxLines(2); tile.setGravity(Gravity.CENTER);
              if (korean()) {
                Bitmap icon = gameIcon(entry);
                tile.setMinHeight(76);
                tile.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
                tile.setPadding(8, 6, 8, 6);
                if (icon != null) {
                  android.graphics.drawable.Drawable drawable = new BitmapDrawable(activity.getResources(), icon);
                  drawable.setBounds(0, 0, 60, 60); tile.setCompoundDrawables(drawable, null, null, null);
                  tile.setText(entry.title); tile.setCompoundDrawablePadding(10);
                } else tile.setText("🎮  " + entry.title);
                tile.setContentDescription(entry.title);
              }
              tile.setOnLongClickListener(v -> { if (!busy) remove(entry); return true; });
              GridLayout.LayoutParams p = new GridLayout.LayoutParams();
              p.width = korean() ? -1 : 0; p.height = korean() ? -2 : -2;
              if (!korean()) { p.rowSpec = GridLayout.spec(count / 3); p.columnSpec = GridLayout.spec(count % 3); styleTile(tile); }
              p.setMargins(2, 2, 2, 2);
              grid.addView(tile, p); count++;
            }
            if (count == 0) explanation("Nenhum jogo local. Após importar, selecione na grade da tela para executar. Pressione e segure o jogo para desinstalar.");
            select(0);
        });
      } catch (Exception error) { post(() -> { if (!destroyed && owner == revision) message("Falha na leitura", error.getMessage(), this::library); }); }
    });
    select(0);
  }
  private void fileRoots(boolean bios) {
    page(bios ? "Selecionar diretório da BIOS" : "Selecionar diretório do jogo", "files", this::returnFromFiles, () -> fileRoots(bios));
    row("Arquivos do celular", () -> files("Arquivos do celular", device.defaultFilesDirectory().getAbsolutePath(), bios, () -> fileRoots(bios)));
    row("F: Armazenamento compartilhado" + (PhoneStorage.isGranted(activity) ? "" : " (autorizado)"), () -> {
      if (!PhoneStorage.isGranted(activity)) { host.requestPhoneStorage(); return; }
      try { files("F: Memória do telefone", PhoneStorage.primaryRoot().getAbsolutePath(), bios, () -> fileRoots(bios)); }
      catch (Exception failure) { message("Não foi possível abrir", failure.getMessage(), () -> fileRoots(bios)); }
    });
    for (DeviceServices.Row root : device.documentRoots()) row(root.title, () -> files(root.title, root.key, bios, () -> fileRoots(bios)));
    row("Adicionar diretório de armazenamento (autorização do sistema)", host::requestDirectory);
    explanation("A navegação de arquivos e confirmação de importação estão no LCD; a autorização de novos diretórios é fornecida pelo sistema Android."); select(0);
  }
  private boolean supported(String name, boolean bios) {
    String lower = name.toLowerCase(Locale.ROOT);
    if (bios) return lower.endsWith(".bin") || lower.equals("disksys.rom");
    if (lower.endsWith(".zip")) return true;
    return !korean() && lower.matches(".*\\.(nes|fds|sfc|smc|gb|gbc|gba|md|gen|bin|pce)$");
  }
  private void files(String title, String key, boolean bios, Runnable parent) {
    page(title, "files", parent, () -> files(title, key, bios, parent));
    explanation("Selecionar" + (bios ? "BIOS própria" : korean() ? "ZIP original" : " ROM ou ZIP de jogo único"));
    final int owner = revision;
    io.execute(() -> {
      try {
        List<DeviceServices.Row> rows = key.startsWith("content:") ? device.documents(key) : device.files(new File(key));
        post(() -> {
          if (destroyed || owner != revision) return;
          for (DeviceServices.Row item : rows) {
            if ("Pasta".equals(item.detail)) row("▸ " + item.title, () -> files(item.title, item.key, bios, () -> files(title, key, bios, parent)));
            else if (supported(item.title, bios)) row(item.title, () -> {
              if (busy) return;
              confirm(bios ? "Instalar BIOS" : "Importar jogo", item.title, () -> importFile(item, bios), () -> files(title, key, bios, parent));
            });
          }
          if (choices.isEmpty()) explanation("Diretório vazio ou sem arquivos compatíveis."); select(0);
        });
      } catch (Exception e) { post(() -> { if (!destroyed && owner == revision) message("Falha na leitura", e.getMessage(), parent); }); }
    });
  }
  boolean followsHostRotation() { return game == null || "auto".equals(settings.getString("orientation", "auto")); }
  void refreshExternalStorage() { if (!destroyed && "files".equals(pageKind) && redraw != null) redraw.run(); }
  void storageAccessResult(boolean granted) {
    if (destroyed) return;
    if (granted) refreshExternalStorage();
    else message("Acesso ao armazenamento não autorizado", "Pode adicionar um diretório de armazenamento separado ou usar o diretório de arquivos do celular.", () -> fileRoots(false));
  }
  private void returnFromFiles() { if (game != null) options(); else library(); }
  private void importFile(DeviceServices.Row item, boolean bios) {
    if (busy) return;
    busy = true; page("Importando…", "import", this::returnFromFiles, null);
    explanation(item.title + "\nVerificando e salvando, aguarde.");
    final int owner = revision;
    io.execute(() -> {
      try (InputStream in = device.open(item.key)) {
        if (in == null) throw new java.io.IOException("Não foi possível ler o arquivo");
        String result;
        if (bios) { installBios(in, item.title); result = item.title + " Instalado, surtirá efeito na próxima inicialização."; }
        else result = store.importPackage(in, item.title).title + " Salvo na biblioteca de jogos local.";
        post(() -> { busy = false; if (!destroyed && owner == revision) message("Importação concluída", result, this::returnFromFiles); });
      } catch (Exception e) { post(() -> { busy = false; if (!destroyed && owner == revision) message("Falha ao importar", e.getMessage(), this::returnFromFiles); }); }
    });
  }
  private void installBios(InputStream in, String filename) throws java.io.IOException {
    String name = filename.toLowerCase(Locale.ROOT); int size;
    switch (name) {
      case "disksys.rom": size = 8192; break;
      case "gba_bios.bin": size = 16384; break;
      case "gb_bios.bin": case "sgb_bios.bin": size = 256; break;
      case "gbc_bios.bin": size = 2304; break;
      default: throw new java.io.IOException("O nome do arquivo deve ser disksys.rom, gba_bios.bin, gb_bios.bin, gbc_bios.bin ou sgb_bios.bin");
    }
    File directory = new File(activity.getFilesDir(), "console-system");
    if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("Não foi possível criar o diretório do BIOS");
    File temp = File.createTempFile("bios-", ".tmp", directory);
    try {
      int total = 0; byte[] buffer = new byte[4096]; int n;
      try (java.io.FileOutputStream out = new java.io.FileOutputStream(temp)) {
        while ((n = in.read(buffer)) != -1) { if (n > size - total) throw new java.io.IOException("Tamanho do BIOS incompatível"); out.write(buffer, 0, n); total += n; }
        out.getFD().sync();
      }
      if (total != size) throw new java.io.IOException("Tamanho do BIOS incompatível");
      if (!temp.renameTo(new File(directory, name))) throw new java.io.IOException("Não foi possible enviar o BIOS");
    } finally { if (temp.exists()) temp.delete(); }
  }
  private void remove(PortableGameStore.Entry entry) {
    if (busy) return;
    confirm("Desinstalar jogo", "Excluir “" + entry.title + "” e seus dados salvos?", () -> {
      busy = true; library();
      final int owner = revision;
      io.execute(() -> {
        try { store.remove(entry.id); post(() -> { busy = false; if (!destroyed && owner == revision) library(); }); }
        catch (Exception e) { post(() -> { busy = false; if (!destroyed && owner == revision) message("Falha ao desinstalar", e.getMessage(), this::library); }); }
      });
    }, this::library);
  }
  private void run(PortableGameStore.Entry entry) {
    if (game != null || busy || destroyed) return;
    final File saves;
    try { saves = store.saveDirectory(entry.id); }
    catch (Exception e) { message("Falha ao iniciar", e.getMessage(), this::library); return; }
    current = entry; mapping = loadMapping(korean() ? "KOREAN" : entry.system);
    final long owner = ++session;
    game = new PortableGameView(activity, makeEngine(entry, saves), new PortableGameView.Listener() {
      public void error(String error) { if (!destroyed && owner == session) {
        stopGame();
        if (korean()) {
          page("Falha na execução", "message", PortableGamesPage.this::library, PortableGamesPage.this::library);
          explanation(KoreanRuntimeDiagnostics.failure(error, entry.title, entry.id));
          row("Informações do pacote de jogo", () -> packageInfo(entry));
          row("Voltar à biblioteca", PortableGamesPage.this::library); select(0);
        } else message("Falha na execução", error, PortableGamesPage.this::library);
      } }
      public void finished() {
        if (destroyed || owner != session) return;
        stopGame();
        page("Jogo encerrado", "guest-finished", PortableGamesPage.this::library, PortableGamesPage.this::library);
        explanation("O jogo foi encerrado pelo usuário e os dados salvos foram mantidos. Alguns jogos coreanos exigem reinicialização após criar os dados pela primeira vez; isso é normal.");
        row("Reentrar no jogo", () -> run(entry));
        row("Voltar à biblioteca", PortableGamesPage.this::library);
        select(0);
      }
      public void stateResult(boolean ok) { if (!destroyed && owner == session && revision == statePage) message(ok ? "Operação de salvamento concluída" : "Falha na operação de salvamento", ok ? "Solicitação de salvamento processada" : "Núcleo não suportado ou save não existe / incompatível", PortableGamesPage.this::options); }
    });
    viewport.addView(game, new LayoutParams(-1, -1));
    if (!active) game.onPause();
    play();
  }
  private PortableGameView.Engine makeEngine(PortableGameStore.Entry entry, File saves) {
    if (korean()) return new PortableGameView.Engine() {
      final WieCore core = new WieCore();
      final String handset = settings.getString("handset", "240x320");
      final int width = "176x220".equals(handset) ? 176 : "128x160".equals(handset) ? 128 : 240;
      final int height = "176x220".equals(handset) ? 220 : "128x160".equals(handset) ? 160 : 320;
      final String runtimeDir = new File(activity.getFilesDir(), "runtime").getAbsolutePath();
      final int gameSpeedTenths = savedGameSpeedTenths(entry);
      final int gameBudgetMs = savedGameBudgetMs(entry);
      final float gameSpeed = WieSpeedPolicy.toSpeed(gameSpeedTenths);
      public boolean load() {
        core.setWorkBudgetMs(gameBudgetMs);
        if (!core.load(entry.packageFile.getAbsolutePath(), runtimeDir, width, height))
          throw new IllegalStateException(core.getLastError());
        core.setSimulationSpeed(gameSpeed);
        return true;
      }
      public void step() { core.tick(); if (!core.getLastError().isEmpty()) throw new IllegalStateException(core.getLastError()); }
      public boolean exitedByTitle() { return core.exitedByTitle(); }
      public android.graphics.Bitmap frame() { return core.frame(); }
      public void input(int bits) { core.input(bits); }
      public int audio(short[] b) { return core.readAudio(b); }
      public int sampleRate() { return core.audioSampleRate(); }
      public double refreshRate() { return 50; }
      public boolean referenceScheduler() { return true; }
      public int sleepHintMs() { return core.sleepHintMs(); }
      public void setSimulationSpeed(float value) { core.setSimulationSpeed(value); }
      public void setWorkBudgetMs(int value) { core.setWorkBudgetMs(value); }
      public boolean dedicatedNativeAudioPump() { return true; }
      public void pumpMidi() { core.pumpMidi(); }
      public boolean blockingAudioWrites() { return true; }
      public boolean state(boolean save, int slot, String path) { return false; }
      public void reset() { if (!core.reset(width, height)) throw new IllegalStateException(core.getLastError()); }
      public void close() { core.close(); }
    };
    return new PortableGameView.Engine() {
      final ConsoleCore core = new ConsoleCore();
      public boolean load() {
        final File directory;
        try { directory = PortableBios.prepare(activity.getFilesDir(), name -> activity.getAssets().open(name)); }
        catch (java.io.IOException error) { throw new IllegalStateException("Falha na inicialização do BIOS: " + error.getMessage(), error); }
        java.util.Map<String, String> options = new java.util.LinkedHashMap<>();
        for (PortableCoreOptions.Option option : PortableCoreOptions.forSystem(entry.system)) {
          String value = settings.getString("core." + entry.system + "." + option.key, option.values[0]);
          if (!Arrays.asList(option.values).contains(value)) value = option.values[0]; options.put(option.key, value);
        }
        boolean ok = core.load(ConsoleCore.System.valueOf(entry.system), entry.rom.getAbsolutePath(), directory.getAbsolutePath(), saves.getAbsolutePath(), entry.id, options);
        if (!ok) throw new IllegalStateException(entry.system + " Falha ao carregar: " + core.lastError());
        if (settings.getBoolean("autoResume", false)) { File auto = new File(saves, "auto.state"); if (auto.isFile()) core.loadState(0, auto.getAbsolutePath()); }
        return ok;
      }
      public void step() { core.stepFrame(); }
      public android.graphics.Bitmap frame() { return core.frame(); }
      public void input(int bits) { core.input(0, bits); }
      public int audio(short[] b) { return core.readAudio(b); }
      public int sampleRate() { return core.audioSampleRate(); }
      public double refreshRate() { return core.videoRefreshRate(); }
      public int diskCount() { return core.diskCount(); }
      public int diskSide() { return core.diskSide(); }
      public boolean diskInserted() { return core.diskInserted(); }
      public boolean diskInserted(boolean inserted) { return core.setDiskInserted(inserted); }
      public boolean diskSide(int side) { return core.setDiskSide(side); }
      public boolean state(boolean save, int slot, String path) { return save ? core.saveState(slot, path) : core.loadState(slot, path); }
      public void reset() { core.reset(true); }
      public void close() { try { if (settings.getBoolean("autoSave", true)) core.saveState(0, new File(saves, "auto.state").getAbsolutePath()); } finally { core.close(); } }
    };
  }
  private int savedGameSpeedTenths(PortableGameStore.Entry entry) {
    String key = "korean.speed." + entry.id;
    int saved = settings.getInt(key, WieSpeedPolicy.DEFAULT_TENTHS);
    return WieSpeedPolicy.normalizeTenths(saved);
  }
  private int savedGameBudgetMs(PortableGameStore.Entry entry) {
    return WieSpeedPolicy.normalizeWorkBudgetMs(
        settings.getInt("korean.budget." + entry.id, WieSpeedPolicy.DEFAULT_WORK_BUDGET_MS));
  }
  private void gameSpeedPage() {
    if (current == null) return;
    page("Velocidade do jogo", "game-speed", this::options, this::gameSpeedPage);
    int[] presets = WieSpeedPolicy.PRESET_TENTHS;
    int selected = 1;
    for (int i = 0; i < presets.length; i++) {
      final int tenths = presets[i];
      if (savedGameSpeedTenths(current) == tenths) selected = i;
      String label = (savedGameSpeedTenths(current) == tenths ? "● " : "○ ")
          + (tenths == 10 ? "Normal 1×" : String.format(Locale.ROOT, "%.1f×", tenths / 10f));
      row(label, () -> {
        settings.edit().putInt("korean.speed." + current.id,
            WieSpeedPolicy.normalizeTenths(tenths)).apply();
        applySettings(); gameSpeedPage();
      });
    }
    row("Orçamento de execução única do núcleo:" + savedGameBudgetMs(current) + " ms", this::gameBudgetPage);
    explanation("A velocidade de emulação usa a escala de tempo do núcleo de referência. O orçamento de execução limita o tempo máximo de trabalho de cada tick nativo, não o FPS exibido; reduzir pode desacelerar o jogo e diminuir o desempenho.");
    select(selected);
  }
  private void gameBudgetPage() {
    if (current == null) return;
    page("Orçamento de execução da versão coreana", "game-budget", this::gameSpeedPage, this::gameBudgetPage);
    int[] budgets = {1, 2, 5, 10, 20};
    int selected = 4;
    for (int i = 0; i < budgets.length; i++) {
      final int milliseconds = budgets[i];
      if (savedGameBudgetMs(current) == milliseconds) selected = i;
      row((savedGameBudgetMs(current) == milliseconds ? "● " : "○ ")
          + (milliseconds == 20 ? "Padrão de referência 20 ms" : milliseconds + " ms / tick"), () -> {
            settings.edit().putInt("korean.budget." + current.id,
                WieSpeedPolicy.normalizeWorkBudgetMs(milliseconds)).apply();
            applySettings(); gameBudgetPage();
          });
    }
    explanation("Reduzir o orçamento limita a execução nativa de jogos em loop ocupado. Isso não garante FPS e valores muito baixos podem causar lentidão ou perda de quadros.");
    select(selected);
  }
  private void applySettings() {
    if (game == null) return;
    int speedTenths = korean() && current != null
        ? savedGameSpeedTenths(current) : WieSpeedPolicy.DEFAULT_TENTHS;
    if (korean() && current != null) {
      game.setSimulationSpeed(WieSpeedPolicy.toSpeed(speedTenths));
      game.setWorkBudgetMs(savedGameBudgetMs(current));
    }
    game.configure(settings.getString("filter", "nearest"), settings.getInt("upscale", 2),
        settings.getString("aspect", "native"), settings.getBoolean("sound", true),
        korean() ? 1 : settings.getInt("speed", 1), WieSpeedPolicy.toSpeed(speedTenths));
    host.lcdOrientation(settings.getString("orientation", "auto"));
  }
  private void play() {
    if (game == null) { library(); return; }
    releaseKeys(); playing = true; pageKind = "game"; revision++;
    pages.removeAllViews(); pages.setBackgroundColor(Color.TRANSPARENT); choices.clear(); actions.clear();
    backAction = this::options; redraw = this::play; applySettings(); game.setPaused(!active || overlayPaused);
  }
  void options() {
    if (destroyed) return;
    page(title() + " · Configurações", "options", game != null ? this::play : this::library, this::options);
    if (game != null) {
      row("Continuar jogo", this::play);
      if (!korean()) { row("Salvar estado · Slot " + (slot + 1), () -> state(true)); row("Carregar estado · Slot " + (slot + 1), () -> state(false));
        row("Slot de salvamento", () -> choose("Slot de salvamento", new String[] {"1", "2", "3", "4", "5", "6", "7", "8", "9", "10"}, slot, i -> { slot = i; settings.edit().putInt("slot", i).apply(); options(); }, this::options)); }
    }
    row("Teclado do aparelho · Personalizar todas as teclas", this::mappingPlatforms);
    row("Filtros e renderização HD", this::graphics);
    row("Proporção da tela", () -> setting("Proporção da tela (no LCD)", "aspect", new String[] {"Proporção nativa", "4:3", "16:9", "1:1", "Preencher LCD"}, new String[] {"native", "4:3", "16:9", "1:1", "stretch"}, this::options));
    row("Orientação da tela LCD", () -> setting("Girar apenas tela LCD", "orientation", new String[] {"Seguir configurações de tela do aparelho", "Vertical", "Horizontal"}, new String[] {"auto", "portrait", "landscape"}, this::options));
    row("Som do jogo:" + (settings.getBoolean("sound", true) ? "Ligado" : "Desligado"), () -> toggle("sound", true));
    if (korean()) {
      if (current != null) row("Velocidade de simulação da versão coreana: " + String.format(Locale.ROOT, "%.1f×", savedGameSpeedTenths(current) / 10f), this::gameSpeedPage);
      row("Tamanho do modelo coreano", () -> setting("Tamanho (efetivado na próxima inicialização)", "handset", new String[] {"240×320", "176×220", "128×160"}, new String[] {"240x320", "176x220", "128x160"}, this::options));
      row("Informações do pacote de jogo (AID / Impressão digital do arquivo)", this::packageInfoList);
    } else {
      row("Velocidade de execução", () -> choose("Velocidade de execução", new String[] {"Normal 1×", "Avançar 2× (mudo)", "Avançar 4× (mudo)"}, settings.getInt("speed", 1) == 4 ? 2 : settings.getInt("speed", 1) == 2 ? 1 : 0,
          i -> { settings.edit().putInt("speed", new int[] {1, 2, 4}[i]).apply(); options(); }, this::options));
    }
    if (!korean()) {
      row("Configurações de compatibilidade / overclock do núcleo", this::corePlatforms); row("Status do BIOS e importação", this::biosPage);
      if (game != null && current != null && current.rom.getName().endsWith(".fds")) row("FC Disk System · Trocar lado / Ejetar", this::diskPage);
      row("Salvamento automático ao sair: " + (settings.getBoolean("autoSave", true) ? "Ligado" : "Desligado"), () -> toggle("autoSave", true));
      row("Iniciar carregamento automático:" + (settings.getBoolean("autoResume", false) ? "Ligado" : "Desligado"), () -> toggle("autoResume", false));
    }
    if (game != null) {
      row("Reiniciar", () -> confirm("Reiniciar", "Encerrar o progresso atual e recarregar?", () -> { game.resetGame(); play(); }, this::options));
      row("Sair do jogo", () -> { stopGame(); library(); });
    } else row("Desinstalar jogo", this::removeList);
    row("Instruções e teclas", this::help); select(0);
  }
  private void packageInfoList() {
    if (current != null) { packageInfo(current); return; }
    page("Selecionar pacote do jogo", "package-info", this::options, this::packageInfoList);
    final int owner = revision;
    io.execute(() -> {
      try {
        List<PortableGameStore.Entry> entries = store.list();
        post(() -> {
          if (destroyed || owner != revision) return;
          for (PortableGameStore.Entry entry : entries) row(entry.title, () -> packageInfo(entry));
          if (entries.isEmpty()) explanation("Nenhum pacote de jogo importado."); select(0);
        });
      } catch (Exception failure) { post(() -> {
        if (!destroyed && owner == revision) message("Falha na leitura", failure.getMessage(), this::options);
      }); }
    });
  }
  private void packageInfo(PortableGameStore.Entry entry) {
    page("Informações do pacote de jogo", "package-info", this::options, () -> packageInfo(entry));
    explanation("Lendo " + entry.title + "…");
    final int owner = revision;
    io.execute(() -> {
      try {
        if (entry.packageFile.length() <= 0 || entry.packageFile.length() > PortableGameStore.MAX_BYTES)
          throw new java.io.IOException("Tamanho do pacote de jogo inválido");
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream((int) entry.packageFile.length());
        try (InputStream in = new java.io.FileInputStream(entry.packageFile)) {
          byte[] buffer = new byte[32768]; int count;
          while ((count = in.read(buffer)) != -1) {
            if ((long) bytes.size() + count > PortableGameStore.MAX_BYTES) throw new java.io.IOException("O pacote do jogo excede o limite de tamanho");
            bytes.write(buffer, 0, count);
          }
        }
        String report = com.jjongjjongs.minimobile.NativeBridge.nativeInspect(bytes.toByteArray());
        String detail = KoreanRuntimeDiagnostics.packageInfo(entry.title, entry.id, entry.size, report);
        post(() -> { if (!destroyed && owner == revision) message("Informações do pacote de jogo", detail, this::options); });
      } catch (Exception | LinkageError failure) { post(() -> {
        if (!destroyed && owner == revision) message("Não foi possível ler o pacote do jogo", failure.getMessage(), this::options);
      }); }
    });
  }
  private void removeList() {
    page("Selecionar jogo para desinstalar", "remove", this::options, this::removeList); final int owner = revision;
    io.execute(() -> {
      try { List<PortableGameStore.Entry> entries = store.list(); post(() -> {
        if (destroyed || owner != revision) return;
        for (PortableGameStore.Entry entry : entries) row(entry.system + " " + entry.title, () -> remove(entry));
        if (entries.isEmpty()) explanation("Nenhum jogo instalado."); select(0);
      }); } catch (Exception e) { post(() -> { if (!destroyed && owner == revision) message("Falha na leitura", e.getMessage(), this::options); }); }
    });
  }
  private void biosPage() {
    page("Status do BIOS e importação", "bios", this::options, this::biosPage);
    explanation("O BIOS do FC Disk System vem do projeto NesStation fornecido por você. GB / GBC / GBA possuem substitutos de inicialização integrados, permitindo rodar cartuchos diretamente; também é possível usar um BIOS original importado. Cartuchos SFC e PCE não requerem BIOS.");
    File directory = new File(activity.getFilesDir(), "console-system");
    File disk = new File(directory, "disksys.rom");
    explanation("FC / FDS：" + (disk.isFile() ? "disksys.rom preparado" : "Prepara automaticamente o disksys.rom interno na primeira inicialização"));
    for (String name : new String[] {"gb_bios.bin", "gbc_bios.bin", "sgb_bios.bin", "gba_bios.bin"}) {
      File file = new File(directory, name);
      explanation(name + "：" + (file.isFile() ? "Importado · " + file.length() + " bytes" : "Não importado · Usando implementação alternativa embutida no núcleo"));
    }
    row("Importar / Substituir BIOS", () -> fileRoots(true)); select(0);
  }
  private void diskPage() {
    if (game == null) return;
    page("FC Disk System", "disk", this::options, this::diskPage);
    final long owner = session; final int pageOwner = revision;
    game.disk(PortableGameView.DISK_QUERY, 0, (ok, count, side, inserted) -> {
      if (destroyed || owner != session || pageOwner != revision) return;
      explanation("Total " + count + " Lado · Atual nº " + (side + 1) + " Lado · " + (inserted ? "Inserido" : "Ejetado"));
      row(inserted ? "Ejetar disco magnético" : "Inserir disco", () -> game.disk(PortableGameView.DISK_INSERT, inserted ? 0 : 1,
          (success, a, b, c) -> { if (!destroyed && owner == session && revision == pageOwner) { if (success) diskPage(); else message("Falha na operação do disco", "O núcleo recusou a operação", this::diskPage); } }));
      for (int i = 0; i < count; i++) {
        final int target = i;
        row("Alternar para o nº " + (i + 1) + " Lado" + (i == side ? " (atual)" : ""), () -> game.disk(PortableGameView.DISK_SIDE, target,
            (success, a, b, c) -> { if (!destroyed && owner == session && revision == pageOwner) { if (success) diskPage(); else message("Falha ao trocar de lado", "Ejete o disco antes de selecionar outro lado.", this::diskPage); } }));
      }
      if (count == 0) explanation("O jogo atual não está no formato de disquete."); select(0);
    });
  }

  private void graphics() {
    page("Filtros e renderização HD", "graphics", this::options, this::graphics);
    List<String> filters = new ArrayList<>(GameGraphicsPolicy.filters()); filters.addAll(GameGraphicsPolicy.compositePresets());
    row("Escala de renderização:" + settings.getInt("upscale", 2) + "×", () -> choose("Escala do buffer de renderização", new String[] {"1× Tamanho original", "2×", "3×", "4×"}, settings.getInt("upscale", 2) - 1,
        i -> { settings.edit().putInt("upscale", i + 1).apply(); applySettings(); graphics(); }, this::graphics));
    for (String filter : filters) row((filter.equals(settings.getString("filter", "nearest")) ? "● " : "○ ") + GameGraphicsPolicy.filterLabel(filter), () -> {
      settings.edit().putString("filter", filter).apply(); applySettings(); graphics();
    });
    select(0);
  }
  private void corePlatforms() {
    if (current != null) coreSettings(current.system);
    else choose("Selecionar host", Arrays.copyOfRange(SYSTEMS, 1, SYSTEMS.length), -1, i -> coreSettings(SYSTEMS[i + 1]), this::options);
  }
  private void coreSettings(String platform) {
    page(platform + " Configurações do núcleo", "core", this::options, () -> coreSettings(platform));
    List<PortableCoreOptions.Option> options = PortableCoreOptions.forSystem(platform);
    explanation("As seguintes opções serão aplicadas na próxima inicialização do jogo.");
    for (PortableCoreOptions.Option option : options) row(option.title, () -> setting(option.title, "core." + platform + "." + option.key, option.labels, option.values, () -> coreSettings(platform)));
    if (options.isEmpty()) explanation("O núcleo identifica o modelo automaticamente; imagem, som e teclas são ajustados nas configurações gerais."); select(0);
  }
  private void setting(String title, String key, String[] labels, String[] values, Runnable parent) {
    int old = Arrays.asList(values).indexOf(settings.getString(key, values[0]));
    choose(title, labels, old, i -> { settings.edit().putString(key, values[i]).apply(); applySettings(); parent.run(); }, parent);
  }
  private void toggle(String key, boolean fallback) { settings.edit().putBoolean(key, !settings.getBoolean(key, fallback)).apply(); applySettings(); options(); }
  private interface Choice { void select(int index); }
  private void choose(String title, String[] labels, int selected, Choice action, Runnable parent) {
    page(title, "choice", parent, parent);
    for (int i = 0; i < labels.length; i++) { final int position = i; row((i == selected ? "● " : "") + labels[i], () -> action.select(position)); } select(Math.max(0, selected));
  }
  private void state(boolean save) {
    if (game == null || current == null) return;
    try { statePage = revision; game.state(save, slot, new File(store.saveDirectory(current.id), "slot-" + slot + ".state").getAbsolutePath()); }
    catch (Exception e) { message("Falha ao salvar", e.getMessage(), this::options); }
  }
  private void mappingPlatforms() {
    if (korean() || current != null) mappingPage(korean() ? "KOREAN" : current.system);
    else choose("Selecionar esquema de teclas", Arrays.copyOfRange(SYSTEMS, 1, SYSTEMS.length), -1, i -> mappingPage(SYSTEMS[i + 1]), this::options);
  }
  private PortableKeyMapping loadMapping(String platform) {
    PortableKeyMapping value = new PortableKeyMapping(platform);
    Map<String, String> saved = new java.util.LinkedHashMap<>();
    for (PortableKeyMapping.Control control : PortableKeyMapping.controls()) {
      String target = settings.getString("keys." + platform + "." + control.id, null);
      if (target != null) saved.put(control.id, target);
    }
    value.restore(saved);
    if ("KOREAN".equals(platform)
        && settings.getInt("keys.KOREAN.schema", 0) < PortableKeyMapping.KOREAN_SCHEMA) {
      // Keep semantic custom bindings, including user-selected numeric/direction keys.
      // Unsupported legacy volume targets fall back to the new per-control defaults.
      persistMapping(platform, value);
    }
    return value;
  }
  private void persistMapping(String platform, PortableKeyMapping value) {
    SharedPreferences.Editor edit = settings.edit();
    for (Map.Entry<String, String> item : value.bindings().entrySet())
      edit.putString("keys." + platform + "." + item.getKey(), item.getValue());
    if ("KOREAN".equals(platform)) edit.putInt("keys.KOREAN.schema", PortableKeyMapping.KOREAN_SCHEMA);
    edit.apply();
  }
  private void saveMapping(String platform, PortableKeyMapping value) {
    releaseKeys(); persistMapping(platform, value);
    if (game != null && platform.equals(korean() ? "KOREAN" : current.system)) mapping = value;
  }
  private String targetLabel(String platform, String id) {
    for (PortableKeyMapping.Target target : PortableKeyMapping.targets(platform)) if (target.id.equals(id)) return target.label;
    return "Não vinculado";
  }
  private void mappingPage(String platform) {
    page(("KOREAN".equals(platform) ? "Versão coreana" : platform) + " · Mapeamento de teclas físicas", "mapping", this::options, () -> mappingPage(platform));
    PortableKeyMapping value = loadMapping(platform);
    explanation("Selecione a tecla do aparelho e depois a ação do jogo. Cada plataforma salva individualmente; todas as teclas podem ser ajustadas."
        + ("KOREAN".equals(platform) ? "A tecla Menu padrão abre as Configurações; as teclas C e Desligar enviam as ações de jogo correspondentes, personalizáveis nas configurações." : "As teclas Menu e C do aparelho abrem as configurações."));
    row("Buscar / vincular por ação do jogo", () -> targetMappings(platform));
    for (PortableKeyMapping.Control control : PortableKeyMapping.controls()) row(control.label + " → " + targetLabel(platform, value.targetId(control.id)), () -> bindControl(platform, control.id));
    row("Restaurar mapeamento padrão desta plataforma", () -> confirm("Restaurar mapeamento padrão", "Sobrescreverá " + platform + " tecla personalizada?", () -> { PortableKeyMapping defaults = new PortableKeyMapping(platform); saveMapping(platform, defaults); mappingPage(platform); }, () -> mappingPage(platform)));
    select(0);
  }
  private void bindControl(String platform, String control) {
    PortableKeyMapping value = loadMapping(platform);
    page(PortableKeyMapping.label(control) + " · Selecionar ação", "binding", () -> mappingPage(platform), () -> bindControl(platform, control));
    int selected = 0;
    for (PortableKeyMapping.Target target : PortableKeyMapping.targets(platform)) {
      if (target.id.equals(value.targetId(control))) selected = choices.size();
      row((target.id.equals(value.targetId(control)) ? "● " : "") + target.label, () -> { value.set(control, target.id); saveMapping(platform, value); mappingPage(platform); });
    }
    select(selected);
  }
  private void targetMappings(String platform) {
    page("Todas as ações do jogo", "targets", () -> mappingPage(platform), () -> targetMappings(platform));
    PortableKeyMapping value = loadMapping(platform);
    for (PortableKeyMapping.Target target : PortableKeyMapping.targets(platform)) {
      if (target.bits == 0) continue;
      StringBuilder assigned = new StringBuilder();
      for (PortableKeyMapping.Control control : PortableKeyMapping.controls()) if (target.id.equals(value.targetId(control.id))) {
        if (assigned.length() > 0) assigned.append("、"); assigned.append(control.label);
      }
      row(target.label + "：" + (assigned.length() == 0 ? "Não vinculado" : assigned), () -> {
        page("Vincular " + target.label + " p/ tecla física", "target-binding", () -> targetMappings(platform), () -> targetMappings(platform));
        for (PortableKeyMapping.Control control : PortableKeyMapping.controls()) row(control.label, () -> {
          value.set(control.id, target.id); saveMapping(platform, value); targetMappings(platform);
        }); select(0);
      });
    }
    select(0);
  }
  private void help() {
    message("Instruções de uso", "Biblioteca de jogos, importações, configurações e tela do jogo ficam dentro do LCD. D-pad move o cursor, OK / 5 seleciona, Softkey direita volta; Tecla Menu abre Configurações.\n\n"
        + "Os botões do jogo são enviados pelo teclado do dispositivo; direcionais e ações podem ser pressionados juntos. Configurações → Teclado do dispositivo permite mapear tecla por tecla ou por ação; mapeamentos salvos por plataforma."
        + (korean() ? "A tecla Menu padrão abre as Configurações; as teclas C e Desligar enviam as ações de jogo correspondentes, personalizáveis nas configurações.\n\n" : "As teclas Menu e C do aparelho abrem as configurações.\n\n")
        + (korean() ? "Importar ZIP original da versão coreana. Arquivos RMS / do jogo são salvos separadamente, suportando áudio PCM, MIDI e MMF decodificáveis pelo núcleo, sem suporte a salvamento de estado no momento. Se não houver som, verifique também o volume interno do jogo: alguns pacotes vêm com configurações de mudo e o interruptor de som do emulador não sobrescreve as configurações do jogo. Nem todos os JAR / ZIP podem ser executados.\n\n" : "Suporta FC / SFC / GB / GBC / GBA / MD / PCE. Um ROM por pacote ZIP. Fornece 10 slots de salvamento instantâneo, requer suporte do núcleo. O Famicom Disk System suporta FDS e troca de lado, usando o disksys.rom fornecido pelo projeto. GB / GBC / GBA vêm com implementação alternativa de inicialização, ou você pode importar o BIOS original. Esta versão do PCE suporta cartuchos.\n\n")
        + "Preencher a LCD pode esticar a imagem; a escala HD altera o buffer de renderização sem mudar a resolução interna do jogo. Novas permissões de diretório exigem autorização do Android.", this::options);
  }
  private void confirm(String title, String body, Runnable yes, Runnable no) {
    page(title, "confirm", no, no); explanation(body); row("OK", yes); row("Cancelar", no); select(1);
  }
  private void message(String title, String body, Runnable close) {
    if (destroyed) return;
    page(title, "message", close, close); explanation(body == null ? "Erro desconhecido" : body); row("OK", close); select(0);
    final ScrollView messageScroll = scroll; messageScroll.post(() -> messageScroll.scrollTo(0, 0));
  }
  boolean canHoldKey(String key) {
    if (destroyed || !active || overlayPaused) return false;
    if (!playing) return "UP".equals(key) || "DOWN".equals(key) || "LEFT".equals(key)
        || "RIGHT".equals(key) || "2".equals(key) || "8".equals(key);
    return game != null && mapping != null && mapping.bits(key) != 0;
  }
  boolean handleKey(String key, boolean down, String owner) {
    if (destroyed) return false;
    if (!down) {
      commandOwners.remove(owner);
      if (owner.equals(navigationOwner)) { removeCallbacks(navigationRepeat); navigationOwner = ""; navigationDirection = ""; }
      int bits = held.release(owner); if (game != null) game.setButtons(bits); return true;
    }
    if (commandOwners.contains(owner)) return true;
    if (playing && game != null) {
      if (mapping != null && mapping.bits(key) != 0) { game.setButtons(held.press(owner, mapping.bits(key))); return true; }
      commandOwners.add(owner);
      if (mapping != null && "MENU".equals(mapping.targetId(key))) options();
      return true;
    }
    commandOwners.add(owner);
    switch (key) {
      case "UP": case "DOWN": case "LEFT": case "RIGHT": case "2": case "8":
        String direction = "2".equals(key) ? "UP" : "8".equals(key) ? "DOWN" : key;
        moveMenu(direction); navigationOwner = owner; navigationDirection = direction;
        removeCallbacks(navigationRepeat); postDelayed(navigationRepeat, 350); break;
      case "OK": case "5": case "SOFT_LEFT": case "CALL": case "POWER": accept(); break;
      case "SOFT_RIGHT": case "CLEAR": case "END": back(); break;
      case "MENU": options(); break;
      default: break;
    }
    return true;
  }
  boolean hardware(KeyEvent event) {
    if (destroyed) return false;
    int code = event.getKeyCode();
    if (code == KeyEvent.KEYCODE_BACK) { if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) back(); return true; }
    String control = BrowserKeyMapping.controlForEvent(code);
    if (control == null) {
      switch (code) {
        case KeyEvent.KEYCODE_CLEAR: control = "CLEAR"; break;
        case KeyEvent.KEYCODE_VOLUME_UP: control = "VOLUME_UP"; break;
        case KeyEvent.KEYCODE_VOLUME_DOWN: control = "VOLUME_DOWN"; break;
        case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE: control = "MEDIA"; break;
        default: break;
      }
    }
    String owner = "hardware:" + event.getDeviceId() + ":" + event.getSource() + ":" + code;
    if (control == null && !playing) {
      if (code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_BUTTON_START) control = "OK";
      else if (code == KeyEvent.KEYCODE_BUTTON_B) control = "SOFT_RIGHT";
    }
    if (control == null && playing && !korean()) {
      int bit = 0;
      switch (code) {
        case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_Z: bit = 256; break;
        case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_X: bit = 1; break;
        case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_S: bit = 512; break;
        case KeyEvent.KEYCODE_BUTTON_Y: case KeyEvent.KEYCODE_A: bit = 2; break;
        case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_Q: bit = 1024; break;
        case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_W: bit = 2048; break;
        case KeyEvent.KEYCODE_BUTTON_START: bit = 8; break;
        case KeyEvent.KEYCODE_BUTTON_SELECT: case KeyEvent.KEYCODE_SPACE: bit = 4; break;
        default: break;
      }
      if (bit != 0) { if (game != null) game.setButtons(event.getAction() == KeyEvent.ACTION_DOWN ? held.press(owner, bit) : held.release(owner)); return true; }
    }
    if (control == null) return false;
    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() > 0 && (!playing || !canHoldKey(control))) return true;
    return handleKey(control, event.getAction() == KeyEvent.ACTION_DOWN, owner);
  }
  void releaseKeys() {
    removeCallbacks(navigationRepeat); navigationDirection = ""; navigationOwner = "";
    commandOwners.clear(); held.clear(); if (game != null) game.releaseButtons();
  }
  void onHostResume() { if (destroyed) return; active = true; if (game != null) { game.onResume(); game.setPaused(overlayPaused || !playing); } }
  void onHostPause() { active = false; commandOwners.clear(); releaseKeys(); if (game != null) { game.setPaused(true); game.onPause(); } }
  void setOverlayPaused(boolean paused) { overlayPaused = paused; releaseKeys(); if (game != null) game.setPaused(paused || !active || !playing); }
  private void stopGame() {
    ++session; releaseKeys(); playing = false;
    if (game != null) { game.stop(); viewport.removeView(game); game = null; }
    current = null; mapping = null; host.lcdOrientation("auto");
  }
  void destroy() { if (destroyed) return; destroyed = true; stopGame(); io.shutdown(); }
}

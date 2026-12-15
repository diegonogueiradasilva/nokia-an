package com.nokia.ultra;

import android.Manifest;
import android.app.*;
import android.app.role.RoleManager;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.net.*;
import android.os.*;
import android.provider.*;
import android.telecom.*;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Every application-owned page, editor, menu and preview is clipped to the LCD. */
public class MainActivity extends javax.microedition.shell.MicroActivity
    implements DeviceServices.Listener {
  private final Handler handler = new Handler(Looper.getMainLooper());
  private MenuNavigationRepeat menuNavigation;
  private boolean menuWindowFocused = true;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final ExecutorService imageWorker = Executors.newSingleThreadExecutor();
  private final HashMap<String, Bitmap> assets = new HashMap<>();
  private final ArrayDeque<Runnable> history = new ArrayDeque<>();
  private DeviceServices device;
  private CellularStatus cellular;
  private JSONObject iconFiles = new JSONObject();
  private EkaRuntime eka;
  private volatile boolean nativeRunning, javaRunning, nativeClosePending;
  private volatile boolean nativeLaunchReady;
  private volatile long nativeSessionGeneration;
  private volatile long javaSessionGeneration;
  private volatile String javaTaskId = "";
  private FrameLayout guestServiceInputWindow;
  private FrameLayout javaInlineInputWindow;
  private EditText javaInlineInputEditor;
  private final Map<Integer, EditText> javaEditorHandsetKeys = new HashMap<>();
  private final Map<Integer, EditText> javaEditorHardwareKeys = new HashMap<>();
  private FrameLayout nativeInputOverlay;
  private volatile long nativeInputRequestId;
  private Runnable keyboardComplete;
  private volatile boolean javaClosePending;
  private volatile String nativeTaskId = "";
  private boolean nativeAttached;
  private Surface nativeSurface;
  private SisPresentationView nativeTexture;
  // The session owns this view even while its foreground reference is parked in the task list.
  private SisPresentationView nativePresentation;
  private int nativeBufferWidth;
  private int nativeBufferHeight;
  private final Runnable nativeRenderBufferRefresh = new Runnable() {
    @Override public void run() {
      if (!nativeAttached || !nativeRunning || !resumed || nativeTexture == null) return;
      updateNativeRenderBuffer();
      handler.postDelayed(this, 250);
    }
  };
  private String runtimeHeld = "";
  private final LinkedHashSet<String> runtimePressedKeys = new LinkedHashSet<>();
  private volatile CountDownLatch nativePermission;
  private volatile boolean nativePermissionGranted;
  private long questionId;

  @Override
  protected boolean isInlineHost() {
    return true;
  }

  @Override
  protected int getInlineScreenBackgroundColor() {
    return top;
  }

  @Override
  protected int getInlineScreenTextColor() {
    return fg;
  }

  @Override
  protected int getInlineScreenAccentColor() {
    return accent;
  }

  private Shell shell;
  private LcdViewportLayout lcd;
  private LcdScreenFilter lcdScreenFilter = LcdScreenFilter.defaults();
  private FrameLayout body, overlay;
  private InputOverlayFormState inputOverlayFormState;
  private final WeakHashMap<View, int[]> overlayPreferredSizes = new WeakHashMap<>();
  private View overlayLastFocus, browserLastFocus, pendingMediaMenuParent;
  private Runnable mediaMenuRoot, overlayMenuBack;
  private LinearLayout page;
  private TextView title, left, right;
  private Runnable currentPage,
      leftAction,
      rightAction,
      acceptAction,
      optionAction,
      overlayCancel,
      overlaySubmit;
  private String pageName = "", dial = "", messageAddress = "", filter = "";
  private int editingDraftIndex = -1;
  private boolean powered, booting, resumed, muted;
  private boolean keyVibration = true;
  private HandsetModel handset = HandsetModel.ULTRA;
  private HandsetGuideView handsetGuide;
  private QdShellView qdShell;
  private final Runnable qdClockTick = new Runnable() {
    @Override public void run() {
      if (qdShell == null || !handset.isQd() || !resumed) return;
      updateQdStatus();
      checkQdInstalledAppsOnDisk();
      handler.postDelayed(this, 1000);
    }
  };
  private int homeShortcutIndex;
  private int theme, index, columns = 1;
  private volatile int pageEpoch;
  // Restoring a retained page must never let a later new page reuse an old callback token.
  private int pageEpochSequence;
  private long shellTaskSequence;
  private final HashMap<String, ShellTaskSnapshot> retainedShellTasks = new HashMap<>();
  private String themeFont = "system";
  private String lcdRotationMode = LcdDisplayPolicy.DEFAULT_MODE;
  private int lcdCornerRadius = LcdAppearancePolicy.DEFAULT_RADIUS;
  private int lcdRotation, lcdSensorRotation;
  private OrientationEventListener lcdOrientationListener;
  private final LcdAutoRotationPolicy lcdAutoRotation = new LcdAutoRotationPolicy();
  private final Runnable lcdRotationCommit = this::commitLcdAutoRotation;
  private Calendar calendarMonth;
  private TextView calendarLunarLabel;
  private long choiceGeneration;
  private int mediaMenuRootIndex;
  private String iconStyle = "auto";
  private NokiaSoundEffects soundEffects;
  private long lastHandsetKeySound = -1000;
  private List<DeviceServices.Row> folderRows, cachedGames;
  private Map<String, Bitmap> cachedGameIcons = Collections.emptyMap();
  private final InstalledCatalogLoadPolicy installedCatalog = new InstalledCatalogLoadPolicy();
  private volatile boolean installedCatalogDestroyed;
  private volatile boolean runtimePackageBusy;
  private String installedCatalogError;
  private Runnable installedCatalogPageRefresh;
  private int installedCatalogPageEpoch;
  private boolean qdDiskCheckPending;
  private long qdLastDiskCheck;
  private String pendingPhoneStorageType;
  private PortableGamesPage pendingPortableStorageOwner;
  private final HashMap<String, String> folderSelections = new HashMap<>();
  private final ArrayList<View> choices = new ArrayList<>();
  private final ArrayList<Runnable> actions = new ArrayList<>();
  private MediaPlayer bootPlayer;
  private boolean bootReady, uppercase;
  private MediaPlayerPanel mediaPanel;
  private MediaLibrary mediaLibrary;
  private List<MediaPlayerPanel.Track> activeMediaTracks = Collections.emptyList();
  private boolean pendingMediaVideo, ttpodScreen;
  // Temporary display override belongs to the current media page, never the handset preference.
  private boolean mediaWindowFullscreen;
  private int mediaPreviousLcdRotation = -1;
  private int mediaPreviousOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
  private String mediaHeld = "";
  private FlashPanel flashPlayer;
  private TtpodOnlinePage onlineMusicPage;
  private ThemeBackdrop themeBackdrop;
  private String backdropKey = "", wallpaperError = "";
  private int wallpaperImportGeneration;
  private static final int WALLPAPER_IMAGE = 6030, WALLPAPER_VIDEO = 6031;
  private static final int MEDIA_FILES = 6032, MEDIA_PERMISSION = 6033, SOUND_FILE = 6034;
  private static final int CALL_BACKGROUND_IMAGE = 6035, THEME_FONT_FILE = 6036;
  private static final int
      MRP_RESOURCE_DIRECTORY = 6037,
      PHONE_STORAGE_ACCESS = 6038,
      INSTALL_PACKAGE_DOCUMENT = 6039;
  private Bitmap callBackgroundBitmap;
  private Surface videoSurface;
  private CameraPanel camera;
  private MediaRecorder recorder;
  private BrowserPanel browser;
  private String browserHeld = "";
  private final LinkedHashMap<String, TaskSession> taskSessions = new LinkedHashMap<>();
  private final HashMap<String, View> retainedTaskViews = new HashMap<>();
  private final HashMap<String, Bitmap> retainedTaskIcons = new HashMap<>();
  private final HashMap<String, Boolean> retainedBrowserFullscreen = new HashMap<>();
  private final HashMap<String, Integer> retainedBrowserRotation = new HashMap<>();
  private int browserPreviousLcdRotation = -1;
  private String activeTaskId = "";
  private boolean taskSwitcherOpen;
  private int taskSwitcherIndex;
  private final ArrayList<TaskSession> taskSwitcherSnapshot = new ArrayList<>();
  private FrameLayout javaViewport;
  private PortableGamesPage portableGames;
  private int portableLcdRotation = -1;
  private long portableTapSerial;
  private BrickGameView brickGame;
  private String brickHeld = "";
  private long brickTapSerial;
  private final Map<String, Integer> brickPressedKeys = new LinkedHashMap<>();
  private EditText editing;
  private LinearLayout keyboard;
  private final ArrayList<EditText> formFields = new ArrayList<>();
  private View formSelection;
  private boolean calculatorKeyboard;
  private DirectionAction pageDirection;
  private String inputMode = "123";
  private volatile OfflinePinyinEngine.Dictionary pinyinDictionary;
  private OfflinePinyinEngine pinyin;
  private boolean pinyinLoading;
  private String pinyinError = "";
  private String pendingPermission = "";
  private long lastTap;
  private String lastDigit = "";
  private int tapIndex;
  private int ink = 0xff002968,
      fg = Color.WHITE,
      accent = 0xffa7e7d3,
      top = 0xff155aab,
      bottom = 0xff5cc49f;
  private final String[] mainItems = {
    "Mensagens", "Contatos", "Calendário", "Ferramentas de áudio e vídeo", "Ferramentas", "Conectividade", "Jogos", "Miniconsole", "Mopo Community", "Emulador da versão coreana", "Emulador Brick", "Notas", "Navegador", "Arquivos", "Ajuda"
  };
  private final String[] tools = {
    "Gerenciador de aplicações", "Cartão de memória", "Enviar", "Perfis", "Configurações", "Modo de tema", "Diretório", "Discagem rápida", "Assistente", "Localização", "Navegador GPS", "Marcar", "Calculadora", "Alarme"
  };
  private final String[] connections = {
    "Bluetooth", "Infravermelho", "Cabo de dados", "Modem", "Gerenc. conexões", "Gerenciamento de dispositivos", "Chamada de rede", "PTT", "Sala de bate-papo", "Processamento síncrono"
  };
  private final String[] multimedia = {"Multimídia", "RealPlyr.", "Player", "Gravador", "Serviços", "Player Flash..."};
  private final String[] shortcuts = {"Calendário", "Relógio", "Navegador", "Mensagens", "Bluetooth", "Player"};

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    preloadPinyinDictionary();
    enterImmersiveMode();
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    setVolumeControlStream(AudioManager.STREAM_MUSIC);
    theme = getPreferences(0).getInt("theme", 0);
    lcdRotationMode =
        LcdDisplayPolicy.normalizeMode(getPreferences(0).getString("lcd-rotation", LcdDisplayPolicy.DEFAULT_MODE));
    lcdRotation = LcdDisplayPolicy.rotation(lcdRotationMode, 0);
    lcdCornerRadius = LcdAppearancePolicy.normalizeRadius(
        getPreferences(0).getInt("lcd-corner-radius", LcdAppearancePolicy.DEFAULT_RADIUS));
    themeFont = ThemeTypography.normalizeKey(getPreferences(0).getString("theme_font", "system"));
    muted = getPreferences(0).getBoolean("muted", false);
    keyVibration = getPreferences(0).getBoolean("key-vibration", true);
    handset = HandsetModel.fromId(getPreferences(0).getString("handset-model", "ultra"));
    iconStyle = getPreferences(0).getString("icon-style", "auto");
    soundEffects = new NokiaSoundEffects(this);
    soundEffects.setMuted(muted);
    applyColors();
    loadAssets();
    device = new DeviceServices(this, this);
    mediaLibrary = new MediaLibrary(this);
    cellular = new CellularStatus(this, this::refreshCellularHeader);
    eka = new EkaRuntime(this, handset.isQd()
        ? EkaRuntime.Profile.NGAGE_QD : EkaRuntime.Profile.NOKIA_5320);
    applyHandsetOrientation();
    com.github.eka2l1.emu.EmulatorCamera.setActivity(this);
    com.github.eka2l1.emu.EmulatorLocation.setActivity(this);
    bindNativeHost();
    shell = new Shell();
    lcd = new LcdViewportLayout(this);
    lcdScreenFilter = loadLcdScreenFilter();
    lcd.setScreenFilter(lcdScreenFilter);
    LcdRuntimeColorBridge.apply(lcdScreenFilter);
    lcd.setBackgroundColor(Color.BLACK);
    lcd.setClipToOutline(true);
    lcd.setOutlineProvider(
        new ViewOutlineProvider() {
          public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(),
                LcdAppearancePolicy.radiusForBounds(lcdCornerRadius, v.getWidth(), v.getHeight()));
          }
        });
    shell.addView(lcd);
    setContentView(shell);
    lcdOrientationListener =
        new OrientationEventListener(this) {
          @Override
          public void onOrientationChanged(int orientation) {
            if (!resumed || !"auto".equals(lcdRotationMode)) return;
            lcdSensorRotation = lcdAutoRotation.update(orientation, SystemClock.elapsedRealtime());
            setLcdRotation(LcdDisplayPolicy.rotation(lcdRotationMode, lcdSensorRotation));
            scheduleLcdAutoRotation();
          }
        };
    UltraCallService.changed = () -> runOnUiThread(this::refreshCallPageIfVisible);
    UltraCallService.audioChanged = () -> runOnUiThread(this::refreshCallPageIfVisible);
    handleIntent(getIntent());
    if (!powered && !getPreferences(0).getBoolean("handset-guide-seen", false)) showHandsetGuide();
    requestInstalledAppsRefresh();
  }

  /** Keep the handset edge-to-edge, including display cutouts and after system dialogs. */
  private void enterImmersiveMode() {
    Window window = getWindow();
    window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false);
    if (Build.VERSION.SDK_INT >= 28) {
      WindowManager.LayoutParams attributes = window.getAttributes();
      attributes.layoutInDisplayCutoutMode =
          Build.VERSION.SDK_INT >= 30
              ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
              : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
      window.setAttributes(attributes);
    }
    androidx.core.view.WindowInsetsControllerCompat controller =
        androidx.core.view.WindowCompat.getInsetsController(window, window.getDecorView());
    controller.setSystemBarsBehavior(
        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
  }

  @Override
  public void onWindowFocusChanged(boolean hasFocus) {
    super.onWindowFocusChanged(hasFocus);
    menuWindowFocused = hasFocus;
    if (!hasFocus) {
      cancelMenuNavigation();
      if (shell != null) shell.cancelHold();
    }
    if (hasFocus) {
      enterImmersiveMode();
      restoreLcdGeometry();
    }
  }

  private void loadAssets() {
    for (HandsetModel model : HandsetModel.all()) {
      String name = model.assetName;
      try (InputStream in = getAssets().open("images/" + name)) {
        Bitmap image = BitmapFactory.decodeStream(in);
        if (image == null) throw new IOException("Não foi possível decodificar " + name);
        assets.put(name, image);
      } catch (IOException e) {
        throw new IllegalStateException("Não foi possível ler imagem do dispositivo", e);
      }
    }
    try (Reader in = new InputStreamReader(getAssets().open("icons/manifest.json"), "UTF-8")) {
      StringBuilder json = new StringBuilder();
      char[] buffer = new char[2048];
      int count;
      while ((count = in.read(buffer)) != -1) json.append(buffer, 0, count);
      iconFiles = new JSONObject(json.toString());
    } catch (IOException | JSONException e) {
      android.util.Log.w("NokiaIcons", "Diretório de ícones transparentes indisponível", e);
    }
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    handleIntent(intent);
  }

  private void handleIntent(Intent intent) {
    if (intent == null) return;
    if (intent.getBooleanExtra("call", false) || UltraCallService.active != null) {
      powered = true;
      booting = false;
      callPage();
    } else if (intent.getBooleanExtra("alarm", false)) {
      powered = true;
      clock();
    } else if (Intent.ACTION_DIAL.equals(intent.getAction())) {
      powered = true;
      dial = intent.getData() == null ? "" : intent.getData().getSchemeSpecificPart();
      dialer();
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    resumed = true;
    enterImmersiveMode();
    resetLcdAutoRotation();
    if (lcdOrientationListener != null
        && lcdOrientationListener.canDetectOrientation()
        && "auto".equals(lcdRotationMode)) lcdOrientationListener.enable();
    restoreLcdGeometry();
    cellular.start();
    if (qdShell != null) {
      handler.removeCallbacks(qdClockTick);
      handler.post(qdClockTick);
    }
    soundEffects.onResume();
    if (mrpGame != null && overlay == null) mrpGame.onHostResume();
    if (portableGames != null) { portableGames.onHostResume(); portableGames.setOverlayPaused(overlay != null); }
    if (brickGame != null && overlay == null) brickGame.onHostResume();
    if (browser != null) browser.onResume();
    if (flashPlayer != null) flashPlayer.onResume();
    if (mediaPanel != null) mediaPanel.onResume();
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values())
      if (snapshot.media != null && !snapshot.media.isVideoMode()) snapshot.media.onResume();
    updateBackdropPlayback();
    if (camera != null) camera.resume();
    if (powered
        && !booting
        && !nativeRunning
        && !javaRunning
        && overlay == null
        && "Jogos".equals(pageName)) runtimeManager();
    attachNativeSurface();
    if (pendingPhoneStorageType != null && PhoneStorage.isGranted(this)) finishPhoneStorageAccess();
    if (booting && bootReady && bootPlayer != null)
      try {
        bootPlayer.start();
      } catch (IllegalStateException ignored) {
      }
  }

  @Override
  public void onPause() {
    saveLcdScreenFilter();
    resumed = false;
    if (lcdOrientationListener != null) lcdOrientationListener.disable();
    resetLcdAutoRotation();
    if (themeBackdrop != null) themeBackdrop.pause();
    cellular.stop();
    soundEffects.onPause();
    if (portableGames != null) portableGames.onHostPause();
    shell.cancelHold();
    releaseMrpInput();
    if (mrpGame != null) mrpGame.onHostPause();
    releaseBrickInput();
    if (brickGame != null) brickGame.onHostPause();
    if (browser != null) browser.onPause();
    if (flashPlayer != null) flashPlayer.onPause();
    detachNativeSurface();
    if (camera != null) camera.close();
    if (recorder != null) stopRecording();
    pauseMedia();
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values()) snapshot.pauseForActivity();
    if (bootPlayer != null && bootReady)
      try {
        bootPlayer.pause();
      } catch (IllegalStateException ignored) {
      }
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    installedCatalogDestroyed = true;
    installedCatalog.destroy();
    installedCatalogPageRefresh = null;
    UltraCallService.changed = null;
    UltraCallService.audioChanged = null;
    if (lcdOrientationListener != null) lcdOrientationListener.disable();
    resetLcdAutoRotation();
    // An Activity can be recreated while its foreground audio service keeps playing.
    if (mediaPanel != null) mediaPanel.detachForHostDestroy();
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values())
      if (snapshot.media != null) snapshot.media.detachForHostDestroy();
    discardTaskSessions();
    releaseContent();
    releaseBackdrop();
    releaseBoot();
    device.close();
    soundEffects.release();
    cellular.stop();
    com.github.eka2l1.emu.Emulator.host = null;
    com.github.eka2l1.emu.EmulatorCamera.setActivity(null);
    com.github.eka2l1.emu.EmulatorLocation.setActivity(null);
    if (nativePermission != null) nativePermission.countDown();
    handler.removeCallbacksAndMessages(null);
    worker.shutdown();
    imageWorker.shutdown();
    super.onDestroy();
  }

  @Override
  public void onRequestPermissionsResult(int req, String[] p, int[] result) {
    super.onRequestPermissionsResult(req, p, result);
    if (req == PHONE_STORAGE_ACCESS) {
      finishPhoneStorageAccess();
      return;
    }
    if (req == MEDIA_PERMISSION) {
      scanMedia(pendingMediaVideo);
      enterImmersiveMode();
      return;
    }
    if (req == 5321) {
      cellular.stop();
      if (resumed) cellular.start();
      refreshCellularHeader();
      enterImmersiveMode();
      return;
    }
    if (req == 5320) {
      nativePermissionGranted = result.length == p.length;
      for (int r : result) nativePermissionGranted &= r == PackageManager.PERMISSION_GRANTED;
      if (nativePermission != null) nativePermission.countDown();
      return;
    }
    for (int r : result) if (r != PackageManager.PERMISSION_GRANTED) pendingPermission = "";
    device.onPermissionsResult(req, p, result);
  }

  @Override
  public void onActivityResult(int req, int result, Intent data) {
    super.onActivityResult(req, result, data);
    if (req == PHONE_STORAGE_ACCESS) {
      finishPhoneStorageAccess();
      return;
    }
    if (browser != null && browser.onActivityResult(req, result, data)) return;
    if (req == INSTALL_PACKAGE_DOCUMENT) {
      Uri uri = result == RESULT_OK ? InstallDocumentPicker.selectedUri(data) : null;
      if (uri != null) {
        String name = queryDisplayName(uri);
        if (isInstallPackageName(name))
          installPackage(new DeviceServices.Row(name, "Arquivo de instalação selecionado no gerenciador de arquivos do celular", uri.toString()));
        else notice("Tipo de arquivo não suportado", "Selecione um pacote de instalação SIS / SISX / JAR / JAD / N-Gage / ZIP.");
      } else if (result == RESULT_OK) {
        notice("Falha ao selecionar pacote de instalação", "O gerenciador de arquivos não retornou um arquivo legível, selecione novamente.");
      }
      // The returned, temporary read grant is enough for immediate streaming.
      // Do not retain a broad or unreturned grant across future app sessions.
      enterImmersiveMode();
      return;
    }
    if (req == MRP_RESOURCE_DIRECTORY) {
      String appId = pendingMrpResourceId;
      pendingMrpResourceId = "";
      if (result == RESULT_OK && data != null && data.getData() != null && !appId.isEmpty())
        importMrpResourceDirectory(appId, data.getData());
      enterImmersiveMode();
      return;
    }
    if (req == CALL_BACKGROUND_IMAGE || req == THEME_FONT_FILE) {
      if (result == RESULT_OK && data != null && data.getData() != null)
        importAppearanceFile(data.getData(), req == THEME_FONT_FILE);
      enterImmersiveMode();
      return;
    }
    if (req == WALLPAPER_IMAGE || req == WALLPAPER_VIDEO) {
      if (result == RESULT_OK && data != null && data.getData() != null)
        importWallpaper(data.getData(), req == WALLPAPER_VIDEO);
      enterImmersiveMode();
      return;
    }
    if (req == MEDIA_FILES) {
      if (result == RESULT_OK && data != null) importMediaFiles(data);
      enterImmersiveMode();
      return;
    }
    if (req == SOUND_FILE) {
      if (result == RESULT_OK && data != null && data.getData() != null)
        importSoundFile(data.getData());
      enterImmersiveMode();
      return;
    }
    if (req == 44 || req == 45) {
      if (portableGames != null) portableGames.refreshExternalStorage();
      else if (powered && !booting && currentPage != null) currentPage.run();
      enterImmersiveMode();
      return;
    }
    device.onActivityResult(req, result, data);
  }

  @Override
  public void onChanged() {
    if (!powered || booting) return;
    if (!pendingPermission.isEmpty()) {
      String target = pendingPermission;
      pendingPermission = "";
      dismissOverlay();
      launch(target);
    } else if (portableGames != null) portableGames.refreshExternalStorage();
    else if (currentPage != null) currentPage.run();
  }

  @Override
  public void onNotice(String t, String m) {
    handler.post(() -> notice(t, m));
  }

  private void applyColors() {
    if (handset.isQd()) {
      top = 0xffdcd8ef; bottom = 0xffc8c2df; accent = 0xffe8e4f6;
      ink = fg = 0xff30263e;
      refreshInlineScreenStyle();
      return;
    }
    theme = ShellThemes.normalizeIndex(theme);
    top = ShellThemes.top(theme);
    bottom = ShellThemes.bottom(theme);
    accent = ShellThemes.accent(theme);
    ink = ShellThemes.ink(theme);
    fg = ShellThemes.foreground(theme);
    refreshInlineScreenStyle();
  }

  private Drawable themeBackground() {
    if (handset.isQd()) return gradient(0xffe8e4f6, 0xffc8c2df);
    String path = ShellThemes.backgroundAsset(theme);
    if (!path.isEmpty()) {
      Bitmap image = assets.get(path);
      if (image == null) {
        try (InputStream in = getAssets().open(path)) {
          image = BitmapFactory.decodeStream(in);
          if (image != null) assets.put(path, image);
        } catch (IOException ignored) {
        }
      }
      if (image != null) {
        BitmapDrawable drawable = new BitmapDrawable(getResources(), image);
        drawable.setGravity(Gravity.FILL);
        return drawable;
      }
    }
    return gradient(top, bottom);
  }

  private GradientDrawable gradient(int first, int last) {
    return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {first, last});
  }

  private TextView label(String text, int size, int color) {
    TextView v = new TextView(this);
    v.setText(text);
    v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
    v.setTextColor(color);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setFontFeatureSettings("kern");
    v.setIncludeFontPadding(true);
    v.setSoundEffectsEnabled(false);
    v.setTypeface(ThemeTypography.load(this, themeFont));
    return v;
  }

  private LinearLayout vertical() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  private void releaseBoot() {
    bootReady = false;
    if (bootPlayer != null) {
      bootPlayer.release();
      bootPlayer = null;
    }
  }

  private void pauseMedia() {
    if (mediaPanel != null) mediaPanel.onPause();
  }

  /** A page owns its exact widgets, callbacks, navigation trail and native resources. */
  private final class ShellTaskSnapshot {
    final LinearLayout savedPage = page;
    final FrameLayout savedBody = body;
    final TextView savedTitle = title, savedLeft = left, savedRight = right;
    final String name = pageName;
    final int epoch = pageEpoch, savedIndex = index, savedColumns = columns;
    final long savedChoiceGeneration = choiceGeneration;
    final Runnable redraw = currentPage, savedLeftAction = leftAction, savedRightAction = rightAction,
        savedAccept = acceptAction, savedOption = optionAction, savedKeyboardComplete = keyboardComplete;
    final DirectionAction direction = pageDirection;
    final ArrayList<View> savedChoices = new ArrayList<>(choices);
    final ArrayList<Runnable> savedActions = new ArrayList<>(actions);
    final ArrayDeque<Runnable> trail = new ArrayDeque<>(history);
    final ArrayList<EditText> fields = new ArrayList<>(formFields);
    final EditText editor = editing;
    final LinearLayout savedKeyboard = keyboard;
    final View selection = formSelection;
    final OfflinePinyinEngine savedPinyin = pinyin;
    final String savedInputMode = inputMode, savedDial = dial, savedAddress = messageAddress,
        savedFilter = filter, savedMrpId = mrpAppId;
    final boolean savedCalculator = calculatorKeyboard, savedUppercase = uppercase,
        savedTtpod = ttpodScreen, savedPendingVideo = pendingMediaVideo;
    final int savedDraftIndex = editingDraftIndex, savedMediaMenuIndex = mediaMenuRootIndex;
    final Calendar savedMonth = calendarMonth;
    final TextView savedLunar = calendarLunarLabel;
    final List<DeviceServices.Row> rows = folderRows;
    final MediaPlayerPanel media = mediaPanel;
    final FlashPanel flash = flashPlayer;
    final TtpodOnlinePage online = onlineMusicPage;
    final List<MediaPlayerPanel.Track> tracks = activeMediaTracks;
    final CameraPanel savedCamera = camera;
    MediaRecorder savedRecorder = recorder;
    final Surface savedVideoSurface = videoSurface;
    final BrickGameView brick = brickGame;
    final MrpGameView mrp = mrpGame;
    final PortableGamesPage portable = portableGames;
    final int savedPortableHostRotation = portableLcdRotation, savedPortableRotation = lcdRotation;
    final SnakeView snake = snakeView;
    final MaopaoCommunityView community = maopaoCommunity;
    final Runnable savedMediaMenu = mediaMenuRoot, catalogRefresh = installedCatalogPageRefresh;
    final int catalogEpoch = installedCatalogPageEpoch;
    final ArrayList<Runnable> pendingMrpUi = new ArrayList<>();
    final ArrayList<Runnable> pendingPageResults = new ArrayList<>();
    boolean destroyed, catalogRefreshPending;

    void park() {
      if (shell != null) shell.cancelHold();
      releaseMrpInput();
      releaseBrickInput();
      if (mrp != null) mrp.onHostPause();
      if (portable != null) portable.onHostPause();
      if (brick != null) brick.onHostPause();
      if (media != null && !mediaHeld.isEmpty()) media.handleKey(mediaHeld, false);
      mediaHeld = "";
      // Music is owned by its media service; visual runtimes pause when parked.
      if (media != null) media.onPause();
      if (flash != null) flash.pauseForTaskSwitch();
      resetMediaDisplay();
      flashPlayer = null;
      onlineMusicPage = null;
      if (savedCamera != null) savedCamera.close();
      if (savedPage != null && savedPage.getParent() instanceof ViewGroup)
        ((ViewGroup) savedPage.getParent()).removeView(savedPage);
      mediaPanel = null;
      activeMediaTracks = Collections.emptyList();
      camera = null;
      recorder = null;
      videoSurface = null;
      brickGame = null;
      mrpGame = null;
      mrpAppId = "";
      portableGames = null;
      if (portableLcdRotation >= 0) { lcdRotation = portableLcdRotation; portableLcdRotation = -1; restoreLcdGeometry(); }
      snakeView = null;
      maopaoCommunity = null;
    }

    void restore() {
      page = savedPage; body = savedBody; title = savedTitle; left = savedLeft; right = savedRight;
      pageName = name; pageEpoch = epoch; index = savedIndex; columns = savedColumns;
      choiceGeneration = savedChoiceGeneration;
      currentPage = redraw; leftAction = savedLeftAction; rightAction = savedRightAction;
      acceptAction = savedAccept; optionAction = savedOption; pageDirection = direction;
      choices.clear(); choices.addAll(savedChoices); actions.clear(); actions.addAll(savedActions);
      history.clear(); history.addAll(trail);
      formFields.clear(); formFields.addAll(fields); editing = editor; keyboard = savedKeyboard;
      keyboardComplete = savedKeyboardComplete; formSelection = selection; pinyin = savedPinyin;
      inputMode = savedInputMode; calculatorKeyboard = savedCalculator; uppercase = savedUppercase;
      dial = savedDial; messageAddress = savedAddress; filter = savedFilter; editingDraftIndex = savedDraftIndex;
      ttpodScreen = savedTtpod; pendingMediaVideo = savedPendingVideo;
      calendarMonth = savedMonth; calendarLunarLabel = savedLunar; folderRows = rows;
      mediaPanel = media; flashPlayer = flash; onlineMusicPage = online;
      activeMediaTracks = tracks; camera = savedCamera; recorder = savedRecorder;
      videoSurface = savedVideoSurface; brickGame = brick; mrpGame = mrp; mrpAppId = savedMrpId;
      portableGames = portable; portableLcdRotation = savedPortableHostRotation;
      if (portable != null) { lcdRotation = savedPortableRotation; restoreLcdGeometry(); }
      snakeView = snake; maopaoCommunity = community;
      mediaMenuRoot = savedMediaMenu; mediaMenuRootIndex = savedMediaMenuIndex;
      installedCatalogPageRefresh = catalogRefresh; installedCatalogPageEpoch = catalogEpoch;
      lastDigit = ""; lastTap = 0;
      lcd.addView(page, new FrameLayout.LayoutParams(-1, -1));
      if (resumed) {
        if (media != null) media.onResume();
        if (flash != null) flash.resumeFromTaskSwitch();
        if (savedCamera != null) savedCamera.resume();
        if (mrp != null) mrp.onHostResume();
        if (portable != null) portable.onHostResume();
        if (brick != null) brick.onHostResume();
      }
      if (editor != null) editor.requestFocus();
      else if (selection != null) selection.requestFocusFromTouch();
      else if (index >= 0 && index < choices.size()) choices.get(index).requestFocusFromTouch();
      page.invalidate();
      ArrayList<Runnable> pending = new ArrayList<>(pendingMrpUi);
      pendingMrpUi.clear();
      for (Runnable action : pending) handler.post(action);
      ArrayList<Runnable> results = new ArrayList<>(pendingPageResults);
      pendingPageResults.clear();
      for (Runnable action : results) deliverPageResult(epoch, action);
      if (catalogRefreshPending && catalogRefresh != null && catalogEpoch == epoch)
        deliverPageResult(epoch, catalogRefresh);
    }

    void pauseForActivity() {
      if (portable != null) portable.onHostPause();
      if (media != null) media.onPause();
      if (flash != null) flash.onPause();
      if (savedCamera != null) savedCamera.close();
      if (savedRecorder != null) {
        try { savedRecorder.stop(); } catch (RuntimeException ignored) {}
        savedRecorder.release(); savedRecorder = null;
        if (savedLeft != null) savedLeft.setText("Iniciar");
      }
    }

    void destroy() {
      if (destroyed) return;
      destroyed = true;
      pendingMrpUi.clear();
      pendingPageResults.clear();
      if (media != null) media.destroy();
      if (flash != null) flash.destroy();
      if (online != null) online.destroy();
      if (savedCamera != null) savedCamera.close();
      if (mrp != null) mrp.release();
      if (portable != null) portable.destroy();
      if (brick != null) brick.release();
      if (savedVideoSurface != null) savedVideoSurface.release();
      if (savedRecorder != null) {
        try { savedRecorder.stop(); } catch (RuntimeException ignored) {}
        savedRecorder.release(); savedRecorder = null;
      }
      if (savedPage != null && savedPage.getParent() instanceof ViewGroup)
        ((ViewGroup) savedPage.getParent()).removeView(savedPage);
    }
  }

  private void retainShellPageForEnd() {
    if (page == null || "Tela inicial".equals(pageName) || qdShell != null) return;
    TaskSession active = taskSessions.get(activeTaskId);
    if (active != null && active.kind != TaskSession.Kind.SHELL) return;
    if (active == null) registerTask("shell:" + (++shellTaskSequence), TaskSession.Kind.SHELL,
        pageName, taskIcon(pageName, pageName));
    parkActiveTask();
  }

  private boolean deliverPageResult(int epoch, Runnable action) {
    if (!powered || isFinishing() || isDestroyed()) return false;
    if (pageEpoch == epoch) {
      action.run();
      return true;
    }
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values()) {
      if (snapshot.epoch == epoch && !snapshot.destroyed) {
        snapshot.pendingPageResults.add(action);
        return true;
      }
    }
    return false;
  }

  private boolean resumeRetainedShellResource(String kind) {
    for (Map.Entry<String, ShellTaskSnapshot> entry : retainedShellTasks.entrySet()) {
      ShellTaskSnapshot snapshot = entry.getValue();
      boolean matches = ("music".equals(kind) && snapshot.media != null && !snapshot.media.isVideoMode())
          || ("video".equals(kind) && snapshot.media != null && snapshot.media.isVideoMode())
          || ("flash".equals(kind) && snapshot.flash != null)
          || ("camera".equals(kind) && snapshot.savedCamera != null)
          || ("recorder".equals(kind) && "Gravador".equals(snapshot.name))
          || ("brick".equals(kind) && snapshot.brick != null)
          || ("snake".equals(kind) && snapshot.snake != null)
          || ("mrp".equals(kind) && snapshot.mrp != null)
          || (snapshot.portable != null && snapshot.portable.resourceKind().equals(kind));
      if (matches) {
        switchToTask(entry.getKey());
        return true;
      }
    }
    return false;
  }

  private ShellTaskSnapshot retainedMrpOwner(MrpGameView owner) {
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values())
      if (snapshot.mrp == owner && !snapshot.destroyed) return snapshot;
    return null;
  }

  private void finishRetainedMrp(MrpGameView owner) {
    String id = null;
    for (Map.Entry<String, ShellTaskSnapshot> entry : retainedShellTasks.entrySet())
      if (entry.getValue().mrp == owner) { id = entry.getKey(); break; }
    if (id != null) finishTask(id);
  }

  private void deferRetainedMrpUi(MrpGameView owner, Runnable action) {
    ShellTaskSnapshot snapshot = retainedMrpOwner(owner);
    if (snapshot != null) snapshot.pendingMrpUi.add(action);
  }

  /** END always belongs to the handset, before overlays or guest key maps. */
  private void endToStandby() {
    if (handsetGuide != null) handsetGuide.closeGuide();
    if (UltraCallService.active != null) {
      UltraCallService.active.disconnect();
      return;
    }
    // Closing an editor first restores the page's own input state before taking its snapshot.
    dismissOverlay();
    retainShellPageForEnd();
    home();
  }

  private boolean hasLiveRuntimeTask() {
    for (TaskSession session : taskSessions.values())
      if (session.isLive() && session.isRuntime()) return true;
    return false;
  }

  private TaskSession taskSession(String id) {
    return id == null ? null : taskSessions.get(id);
  }

  private void registerTask(String id, TaskSession.Kind kind, String name, Bitmap icon) {
    TaskSession session = taskSessions.get(id);
    if (session == null || !session.isLive()) {
      session = new TaskSession(id, kind, name);
      taskSessions.put(id, session);
    } else {
      session.foreground();
      session.updateTitle(name);
    }
    if (icon != null && !icon.isRecycled()) retainedTaskIcons.put(id, icon);
    activeTaskId = id;
    applyEffectiveLcdScreenFilter();
  }

  private void finishTask(String id) {
    TaskSession session = taskSessions.remove(id);
    if (session != null) session.finish();
    retainedTaskViews.remove(id);
    retainedTaskIcons.remove(id);
    retainedBrowserFullscreen.remove(id);
    retainedBrowserRotation.remove(id);
    ShellTaskSnapshot snapshot = retainedShellTasks.remove(id);
    if (snapshot != null) snapshot.destroy();
    if (id != null && id.equals(activeTaskId)) activeTaskId = "";
    applyEffectiveLcdScreenFilter();
  }

  /** Keep the real host/view object alive while the ordinary LCD page is replaced. */
  private void parkActiveTask() {
    if (activeTaskId.isEmpty()) return;
    if (javaRunning && activeTaskId.equals(javaTaskId)) setGuestEditorImeEnabled(false);
    TaskSession session = taskSessions.get(activeTaskId);
    if (session == null || !session.isLive()) {
      activeTaskId = "";
      return;
    }
    String id = activeTaskId;
    if (shell != null) shell.cancelHold();
    if (session.kind == TaskSession.Kind.SHELL) {
      ShellTaskSnapshot snapshot = new ShellTaskSnapshot();
      retainedShellTasks.put(id, snapshot);
      snapshot.park();
    } else if (session.kind == TaskSession.Kind.BROWSER && browser != null) {
      browser.releaseInputForOverlay();
      browserHeld = "";
      if (browserPreviousLcdRotation >= 0) retainedBrowserRotation.put(id, lcdRotation);
      else retainedBrowserRotation.remove(id);
      browser.pauseForTaskSwitch();
      setBrowserImeEnabled(false);
      if (browser.getParent() instanceof ViewGroup)
        ((ViewGroup) browser.getParent()).removeView(browser);
      retainedTaskViews.put(id, browser);
      browser = null;
      browserLastFocus = null;
    } else if (session.kind == TaskSession.Kind.SYMBIAN && nativeTexture != null) {
      releaseRuntimeInput();
      if (nativeTexture.getParent() instanceof ViewGroup)
        ((ViewGroup) nativeTexture.getParent()).removeView(nativeTexture);
      retainedTaskViews.put(id, nativeTexture);
      nativeTexture = null;
    } else if (session.kind == TaskSession.Kind.JAVA && javaViewport != null) {
      releaseRuntimeInput();
      if (javaViewport.getParent() instanceof ViewGroup)
        ((ViewGroup) javaViewport.getParent()).removeView(javaViewport);
      retainedTaskViews.put(id, javaViewport);
      javaViewport = null;
    }
    session.background();
    activeTaskId = "";
    applyEffectiveLcdScreenFilter();
    updateBackdropPlayback();
  }

  private void discardTaskSessions() {
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values()) snapshot.destroy();
    retainedShellTasks.clear();
    for (TaskSession session : taskSessions.values()) session.finish();
    taskSessions.clear();
    retainedTaskIcons.clear();
    retainedBrowserFullscreen.clear();
    retainedBrowserRotation.clear();
    activeTaskId = "";
    if (browser != null) {
      browser.destroy();
      browser = null;
    }
    for (View view : retainedTaskViews.values())
      if (view instanceof BrowserPanel) ((BrowserPanel) view).destroy();
    retainedTaskViews.clear();
    stopRuntime();
    javaViewport = null;
  }

  private void releaseContent() {
    cancelMenuNavigation();
    // A restored shell snapshot also owns this panel; detach before finishing that snapshot.
    if (mediaPanel != null && !mediaPanel.isVideoMode()) mediaPanel.detachForHostDestroy();
    TaskSession leaving = taskSessions.get(activeTaskId);
    // Ordinary navigation is an exit for a restored built-in page; only END/switch parks it.
    if (leaving != null && leaving.kind == TaskSession.Kind.SHELL) finishTask(activeTaskId);
    parkActiveTask();
    resetMediaDisplay();
    if (onlineMusicPage != null) { onlineMusicPage.destroy(); onlineMusicPage = null; }
    if (flashPlayer != null) { flashPlayer.destroy(); flashPlayer = null; }
    pageEpoch = ++pageEpochSequence;
    handler.removeCallbacks(qdClockTick);
    qdShell = null;
    if (!hasLiveRuntimeTask()) stopRuntime();
    if (portableGames != null) { portableGames.destroy(); portableGames = null; }
    if (portableLcdRotation >= 0) { lcdRotation = portableLcdRotation; portableLcdRotation = -1; restoreLcdGeometry(); }
    snakeView = null;
    releaseMrpInput();
    if (mrpGame != null) { mrpGame.release(); mrpGame = null; }
    mrpAppId = "";
    maopaoCommunity = null;
    releaseBrickInput();
    if (brickGame != null) {
      brickGame.release();
      brickGame = null;
    }
    if (camera != null) {
      camera.close();
      camera = null;
    }
    if (mediaPanel != null) {
      if (!mediaHeld.isEmpty()) mediaPanel.handleKey(mediaHeld, false);
      mediaHeld = "";
      if (!mediaPanel.isVideoMode()) mediaPanel.detachForHostDestroy();
      else mediaPanel.destroy();
      mediaPanel = null;
      activeMediaTracks = Collections.emptyList();
    }
    if (videoSurface != null) {
      videoSurface.release();
      videoSurface = null;
    }
    if (recorder != null) stopRecording();
    if (browser != null) {
      if (!browserHeld.isEmpty()) browserKey(browserHeld, false);
      browserHeld = "";
      browserLastFocus = null;
      setBrowserImeEnabled(false);
      browser.destroy();
      browser = null;
    }
    editing = null;
    keyboard = null;
    keyboardComplete = null;
    pinyin = null;
    formFields.clear();
    formSelection = null;
    pageDirection = null;
  }

  private void base(String name, Runnable redraw) {
    releaseContent();
    dismissOverlay();
    for (int child = lcd.getChildCount() - 1; child >= 0; child--)
      if (lcd.getChildAt(child) != themeBackdrop) lcd.removeViewAt(child);
    choices.clear();
    actions.clear();
    folderRows = null;
    index = 0;
    columns = 1;
    acceptAction = null;
    optionAction = null;
    pageName = name;
    calendarMonth = null;
    calendarLunarLabel = null;
    ttpodScreen = false;
    mediaMenuRoot = null;
    mediaMenuRootIndex = 0;
    pendingMediaMenuParent = null;
    currentPage = redraw;
    page = vertical();
    ensureThemeBackdrop();
    if (themeBackdrop == null) page.setBackground(themeBackground());
    else page.setBackgroundColor(Color.TRANSPARENT);
    lcd.addView(page, new FrameLayout.LayoutParams(-1, -1));
    updateBackdropPlayback();
    title = new StatusTitle();
    title.setText(name);
    title.setTypeface(ThemeTypography.load(this, themeFont), Typeface.BOLD);
    refreshCellularHeader();
    title.setBackgroundColor(handset.isQd() ? 0xffd8d2ed : 0x55001545);
    page.addView(title, new LinearLayout.LayoutParams(-1, 40));
    body = new FrameLayout(this);
    page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout footer = new LinearLayout(this);
    footer.setBackground(gradient(accent, theme < ShellThemes.LEGACY_COUNT ? bottom : accent));
    left = label("Selecionar", 25, ink);
    right = label("Voltar", 25, ink);
    left.setPadding(5, 0, 0, 0);
    right.setPadding(0, 0, 5, 0);
    right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    footer.addView(left, new LinearLayout.LayoutParams(0, 40, 1));
    footer.addView(right, new LinearLayout.LayoutParams(0, 40, 1));
    page.addView(footer);
    leftAction = this::accept;
    rightAction = this::back;
    left.setOnClickListener(
        v -> {
          tapView(v);
          leftAction.run();
        });
    right.setOnClickListener(
        v -> {
          tapView(v);
          rightAction.run();
        });
    // QD draws the whole LCD. Parent alpha fades every glyph and icon into its pale page.
    body.animate().cancel();
    if (handset.isQd()) body.setAlpha(1f);
    else {
      body.setAlpha(.2f);
      body.animate().alpha(1).setDuration(150).start();
    }
    shell.invalidate();
  }

  private void foot(String l, Runnable la, String r, Runnable ra) {
    left.setText(l);
    leftAction = la;
    right.setText(r);
    rightAction = ra;
  }

  private void push(Runnable next) {
    if (currentPage != null) history.push(currentPage);
    next.run();
  }

  private void back() {
    playEffect(NokiaSoundEffects.Effect.BACK);
    if (overlay != null) {
      if (overlayMenuBack != null) overlayMenuBack.run();
      else dismissOverlay();
      return;
    }
    if (booting || !powered) return;
    if (portableGames != null) { portableGames.back(); return; }
    // Device Back belongs to the foreground application, not the shell's folder trail.
    if (isRuntimeForeground()) { tapRuntime("SOFT_RIGHT"); return; }
    if (mrpGame != null) { mrpCommand("SOFT_RIGHT"); return; }
    if (maopaoCommunity != null && maopaoCommunity.back()) return;
    if (camera != null && camera.handleKey("BACK")) return;
    if (mediaPanel != null && mediaPanel.isVideoMode() && mediaPanel.isFullscreen()) {
      setMediaFullscreen(false);
      return;
    }
    if (mediaWindowFullscreen) {
      if (browser != null && browser.exitFullscreenForBack()) return;
      setMediaFullscreen(false);
      return;
    }
    if (mediaPanel != null && mediaPanel.dismissSettings()) return;
    if (onlineMusicPage != null && onlineMusicPage.dismissSettings()) return;
    if (flashPlayer != null && flashPlayer.onBackPressed()) return;
    if (browser != null && browserPreviousLcdRotation >= 0
        && !Boolean.TRUE.equals(retainedBrowserFullscreen.get("browser"))) {
      resetMediaDisplay();
      return;
    }
    if (browser != null && browser.onBackPressed()) return;
    if (!history.isEmpty()) history.pop().run();
    else home();
  }

  private void openMainMenu() {
    if (handset.isQd()) { history.clear(); qdMainMenu(); return; }
    // App switching starts a folder trail; returning must not reopen another app.
    history.clear();
    menu("Menu principal", mainItems);
  }

  private void home() {
    if (handset.isQd()) { history.clear(); qdStandby(); return; }
    history.clear();
    base("Tela inicial", this::home);
    refreshCellularHeader();
    title.setOnClickListener(v -> showCellularDetails());
    if (!getPreferences(0).getBoolean("dual-sim-permission-asked", false))
      handler.post(
          () -> {
            if (resumed && powered && !booting && "Tela inicial".equals(pageName)) requestCellularAccess();
          });
    ScrollView homeScroll = new ScrollView(this);
    homeScroll.setFillViewport(true);
    LinearLayout content = vertical();
    homeScroll.addView(content);
    body.addView(homeScroll, new FrameLayout.LayoutParams(-1, -1));
    String clockStyle = getPreferences(0).getString("home-clock-style", "digital");
    HomeClockView time = new HomeClockView(this, clockStyle, fg, accent);
    time.setClockTypeface(ThemeTypography.load(this, themeFont));
    time.setContentDescription("Relógio da tela inicial, toque para estilo");
    time.setOnClickListener(v -> push(this::homeClockSettings));
    content.addView(
        time, new LinearLayout.LayoutParams(-1, "digital".equals(clockStyle) ? 57 : 88));
    Calendar now = Calendar.getInstance();
    String dateText = new SimpleDateFormat("yyyy/MM/dd E", Locale.CHINA).format(now.getTime());
    if (getPreferences(0).getBoolean("home-lunar", true)) dateText += "  " + lunarShort(now);
    TextView date = label(dateText, 16, fg);
    date.setPadding(12, 0, 0, 0);
    date.setSingleLine(true);
    date.setEllipsize(TextUtils.TruncateAt.END);
    content.addView(date, new LinearLayout.LayoutParams(-1, 31));
    LinearLayout row = new LinearLayout(this);
    content.addView(row, new LinearLayout.LayoutParams(-1, 62));
    columns = 6;
    for (int slot = 0; slot < shortcuts.length; slot++) {
      final int position = slot;
      String target = homeShortcutKey(slot), caption = homeShortcutTitle(slot);
      Icon icon = new Icon(caption, false, homeShortcutIcon(target, caption));
      icon.setContentDescription("Atalho " + (slot + 1) + "：" + caption);
      row.addView(icon, new LinearLayout.LayoutParams(0, 61, 1));
      addChoice(icon, () -> openHomeShortcut(position));
      icon.setOnLongClickListener(
          v -> {
            push(() -> shortcutCategories(position));
            return true;
          });
    }
    TextView agenda = label("▦  " + events().length() + " compromissos locais  ›", 20, fg);
    agenda.setPadding(12, 4, 8, 4);
    content.addView(agenda, new LinearLayout.LayoutParams(-1, 54));
    addChoice(agenda, () -> push(() -> calendarPage(0)));
    String standbyHint = handset.usesEndAsPower() ? "Mantenha pressionado o botão vermelho de desligar · Menu ligar/desligar" : "Mantenha pressionado o botão liga/desliga quadrado central · Menu ligar/desligar";
    TextView info = label(standbyHint + "\nInstruções e ajuda de teclas  ›", 18, fg);
    info.setPadding(12, 5, 8, 5);
    content.addView(info, new LinearLayout.LayoutParams(-1, 76));
    addChoice(info, () -> push(this::help));
    foot("Mensagens", () -> push(() -> launch("Mensagens")), "Contatos", () -> push(this::contacts));
    select(homeShortcutIndex);
  }

  private void applyHandsetOrientation() {
    setRequestedOrientation(handset.isLandscapeBody()
        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    lcdRotation = handset.isQd() ? 0
        : LcdDisplayPolicy.rotation(lcdRotationMode, lcdSensorRotation);
    if (lcd != null) restoreLcdGeometry();
  }

  private void rememberMediaDisplay() {
    if (mediaPreviousLcdRotation >= 0) return;
    mediaPreviousOrientation = getRequestedOrientation();
    mediaPreviousLcdRotation = lcdRotation;
  }

  private void setMediaFullscreen(boolean fullscreen) {
    if (mediaPanel != null && mediaPanel.isVideoMode()) {
      mediaPanel.setFullscreen(fullscreen);
      if (shell != null) { shell.cancelHold(); shell.requestLayout(); shell.invalidate(); }
      return;
    }
    if (fullscreen) rememberMediaDisplay();
    mediaWindowFullscreen = fullscreen;
    if (fullscreen) lcdRotation = 0;
    else if (mediaPreviousLcdRotation >= 0) {
      lcdRotation = mediaPreviousLcdRotation;
      mediaPreviousLcdRotation = -1;
      setRequestedOrientation(mediaPreviousOrientation);
    }
    if (shell != null) { shell.cancelHold(); restoreLcdGeometry(); }
  }

  private void setBrowserLcdFullscreen(boolean fullscreen) {
    // Hide LCD chrome only. Never enlarge or rotate the physical handset.
    if (title != null) title.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
    if (left != null && left.getParent() instanceof View)
      ((View) left.getParent()).setVisibility(fullscreen ? View.GONE : View.VISIBLE);
    if (!fullscreen) resetMediaDisplay();
    restoreLcdGeometry();
  }

  private void setBrowserLcdOrientation(boolean landscape) {
    if (browserPreviousLcdRotation < 0) browserPreviousLcdRotation = lcdRotation;
    lcdRotation = landscape ? 90 : 0;
    if (shell != null) shell.cancelHold();
    restoreLcdGeometry();
  }

  private void setMediaOrientation(boolean landscape) {
    if (mediaPanel != null && mediaPanel.isVideoMode()) {
      mediaPanel.setVideoLandscape(landscape);
      setMediaFullscreen(true);
      return;
    }
    if (browser != null) {
      setBrowserLcdOrientation(landscape);
      return;
    }
    rememberMediaDisplay();
    setMediaFullscreen(true);
    setRequestedOrientation(landscape ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
  }

  private void resetMediaDisplay() {
    if (browserPreviousLcdRotation >= 0) {
      lcdRotation = browserPreviousLcdRotation;
      browserPreviousLcdRotation = -1;
      restoreLcdGeometry();
    }
    if (!mediaWindowFullscreen && mediaPreviousLcdRotation < 0) return;
    mediaWindowFullscreen = false;
    if (mediaPreviousLcdRotation >= 0) {
      lcdRotation = mediaPreviousLcdRotation;
      mediaPreviousLcdRotation = -1;
      setRequestedOrientation(mediaPreviousOrientation);
    }
    restoreLcdGeometry();
  }

  private void updateQdStatus() {
    if (qdShell == null) return;
    Date now = new Date();
    BatteryManager battery = (BatteryManager) getSystemService(BATTERY_SERVICE);
    int percent = battery == null ? -1
        : battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    qdShell.setStatus(new SimpleDateFormat("HH:mm", Locale.CHINA).format(now),
        new SimpleDateFormat("yyyy-MM-dd E", Locale.CHINA).format(now),
        cellular == null ? "Sem cartão SIM" : cellular.operator(),
        cellular == null || cellular.level() < 0 ? -1 : Math.round(cellular.level() * 7f / 4f),
        percent < 0 || percent > 100 ? -1 : Math.round(percent * 7f / 100f));
  }

  private QdShellView createQdView(QdShellView.Listener listener) {
    title.setVisibility(View.GONE);
    ((View) left.getParent()).setVisibility(View.GONE);
    QdShellView view = new QdShellView(this, listener);
    // The QD chrome owns the whole LCD; there is no S60v3 page underneath it.
    body.addView(view, new FrameLayout.LayoutParams(-1, -1));
    qdShell = view;
    updateQdStatus();
    handler.removeCallbacks(qdClockTick);
    if (resumed) handler.postDelayed(qdClockTick, 1000);
    return view;
  }

  private void qdStandby() {
    base("QD Tela inicial", this::qdStandby);
    createQdView(new QdShellView.Listener() {
      public void onOpen(String key) {
        if ("contacts".equals(key)) push(MainActivity.this::contacts);
        else if ("messages".equals(key)) push(() -> launch("Mensagens"));
        else openMainMenu();
      }
      public void onOptions(String key) { openMainMenu(); }
      public void onExit() { openMainMenu(); }
    }).showStandby();
    foot("Contatos", () -> push(this::contacts), "Mensagens", () -> push(() -> launch("Mensagens")));
  }

  private void qdMainMenu() {
    requestInstalledAppsRefresh();
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("N-Gage Arena", "Instruções de jogos locais e serviços online", "arena"));
    rows.add(new DeviceServices.Row("Contatos", "", "contacts"));
    rows.add(new DeviceServices.Row("Calendário", "", "calendar"));
    rows.add(new DeviceServices.Row("Telefone", "", "phone"));
    rows.add(new DeviceServices.Row("Mensagens", "", "messages"));
    rows.add(new DeviceServices.Row("Rede", "", "web"));
    rows.add(new DeviceServices.Row("Recursos adicionais", "", "extras"));
    rows.add(new DeviceServices.Row("Ferramentas", "", "tools"));
    if (cachedGames != null) for (DeviceServices.Row row : cachedGames)
      if (row.key.startsWith("sis:") || row.key.startsWith("java:")) rows.add(row);
    qdFolder("Menu", rows, cachedGameIcons, row -> qdOpen(row.key, row.title));
    currentPage = this::qdMainMenu;
    watchInstalledCatalogPage(this::qdMainMenu);
  }

  private void qdOpen(String key, String caption) {
    switch (key) {
      case "arena": push(() -> {
        base("N-Gage Arena", () -> qdOpen("arena", "N-Gage Arena"));
        textPage("Jogos N-Gage QD\n\nInstale e execute softwares S60v1 / N-Gage 1ª geração dos discos C:／D:／E: por padrão; compartilha o disco de usuário com o 5320. Escolha o firmware correspondente ao alternar de dispositivo.\n\nEste aplicativo não se conecta ao serviço online N-Gage Arena original; jogos locais podem ser executados pelo Menu e pela pasta Jogos.");
        foot("Jogos", () -> push(this::runtimeManager), "Voltar", this::back);
      }); return;
      case "contacts": push(this::contacts); return;
      case "calendar": push(() -> calendarPage(0)); return;
      case "phone": push(this::dialer); return;
      case "messages": push(() -> launch("Mensagens")); return;
      case "web": push(() -> webPage("")); return;
      case "extras": push(() -> menu("Recursos adicionais", new String[] {
          "Jogos", "Miniconsole", "Ferramentas de áudio e vídeo", "Mopo Community", "Emulador da versão coreana", "Emulador Brick", "Notas", "Calculadora", "Alarme"})); return;
      case "tools": push(() -> menu("Ferramentas", new String[] {
          "Gerenciador de aplicações", "Arquivos", "Bluetooth", "Perfis", "Configurações", "Ajuda"})); return;
      default: openGame(new DeviceServices.Row(caption, "", key));
    }
  }

  private void qdFolder(String name, List<DeviceServices.Row> rows,
      Map<String, Bitmap> rowIcons, RowAction open) {
    if (name.equals(pageName) && qdShell != null && qdShell.isMenuVisible())
      folderSelections.put(name, qdShell.getSelectedKey());
    base(name, () -> qdFolder(name, rows, rowIcons, open));
    folderRows = rows;
    ArrayList<QdShellView.Entry> entries = new ArrayList<>();
    for (DeviceServices.Row row : rows)
      entries.add(new QdShellView.Entry(row.title, row.key, folderIcon(row, rowIcons)));
    createQdView(new QdShellView.Listener() {
      public void onOpen(String key) {
        folderSelections.put(name, key);
        for (DeviceServices.Row row : rows) if (row.key.equals(key)) { open.accept(row); return; }
      }
      public void onOptions(String key) {
        qdFolderOptions(name, rows, open, key);
      }
      public void onExit() {
        if ("Menu".equals(name)) home(); else back();
      }
    });
    qdShell.setEntries(entries);
    qdShell.showFolder(name);
    String remembered = folderSelections.get(name);
    if (remembered != null) qdShell.selectKey(remembered);
    acceptAction = () -> {
      if (qdShell == null) return;
      String key = qdShell.getSelectedKey();
      for (DeviceServices.Row row : rows) if (row.key.equals(key)) { open.accept(row); return; }
    };
    optionAction = () -> qdFolderOptions(name, rows, open,
        qdShell == null ? "" : qdShell.getSelectedKey());
    foot("Opções", optionAction, "Voltar", "Menu".equals(name) ? this::home : this::back);
  }

  private void qdFolderOptions(String name, List<DeviceServices.Row> rows,
      RowAction open, String selectedKey) {
    ArrayList<String> labels = new ArrayList<>();
    ArrayList<Runnable> callbacks = new ArrayList<>();
    for (DeviceServices.Row row : rows) if (row.key.equals(selectedKey)) {
      labels.add("Abrir " + row.title); callbacks.add(() -> open.accept(row));
      if (InstalledGameFiles.isInstalledGame(row.key)) {
        labels.add("Desinstalar " + row.title); callbacks.add(() -> confirmUninstallGame(row));
      }
      break;
    }
    labels.add("Instalar jogo/software"); callbacks.add(() -> push(this::installationCenter));
    labels.add("Todos os jogos"); callbacks.add(() -> push(this::runtimeManager));
    labels.add("Atualizar lista de jogos"); callbacks.add(() -> { invalidateInstalledApps(); qdMainMenu(); });
    labels.add("Aparência do aparelho"); callbacks.add(() -> push(this::handsetSettings));
    labels.add("Menu"); callbacks.add(this::openMainMenu);
    labels.add("Tela inicial"); callbacks.add(this::home);
    sheet("Opções", labels.toArray(new String[0]), callbacks.toArray(new Runnable[0]));
  }

  private void menu(String name, String[] items) {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (String item : items) rows.add(new DeviceServices.Row(item, "", item));
    folder(name, rows, Collections.emptyMap(), row -> push(() -> launch(row.key)));
  }

  /** One folder model backs both views, so switching never changes the selected app or action. */
  private void folder(
      String name, List<DeviceServices.Row> rows, Map<String, Bitmap> rowIcons, RowAction open) {
    if (handset.isQd()) { qdFolder(name, rows, rowIcons, open); return; }
    String remembered = folderSelections.get(name);
    base(name, () -> folder(name, rows, rowIcons, open));
    folderRows = rows;
    boolean grid = !"list".equals(getPreferences(0).getString("menu-view", "grid"));
    columns = grid ? 3 : 1;
    ScrollView scroll = new ScrollView(this);
    scroll.setClipToPadding(true);
    LinearLayout contents = vertical();
    scroll.addView(contents);
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    if (grid) {
      for (int start = 0; start < rows.size(); start += 3) {
        LinearLayout line = new LinearLayout(this);
        contents.addView(line, new LinearLayout.LayoutParams(-1, -2));
        for (int col = 0; col < 3; col++) {
          int position = start + col;
          if (position >= rows.size()) {
            line.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1));
            continue;
          }
          DeviceServices.Row row = rows.get(position);
          Icon icon = new Icon(row.title, true, folderIcon(row, rowIcons));
          icon.setContentDescription(row.title + (row.detail.isEmpty() ? "" : "，" + row.detail));
          line.addView(icon, new LinearLayout.LayoutParams(0, -2, 1));
          addChoice(icon, () -> open.accept(row));
        }
      }
    } else {
      for (DeviceServices.Row row : rows) {
        TextView item = label(row.title + (row.detail.isEmpty() ? "" : "\n" + row.detail), 21, fg);
        item.setPadding(10, 5, 8, 5);
        item.setMinHeight(61);
        Bitmap bitmap = folderIcon(row, rowIcons);
        if (bitmap != null) {
          BitmapDrawable drawable = new BitmapDrawable(getResources(), bitmap);
          drawable.setBounds(0, 0, 44, 44);
          item.setCompoundDrawables(drawable, null, null, null);
          item.setCompoundDrawablePadding(9);
        }
        contents.addView(item, new LinearLayout.LayoutParams(-1, -2));
        addChoice(item, () -> open.accept(row));
      }
    }
    int restore = 0;
    for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(remembered)) restore = i;
    optionAction = () -> folderOptions("Jogos".equals(name));
    foot("Opções", optionAction, "Voltar", this::back);
    select(restore);
    body.post(
        () -> {
          if (folderRows == rows && !choices.isEmpty()) scrollToSelection();
        });
  }

  private Bitmap folderIcon(DeviceServices.Row row, Map<String, Bitmap> rowIcons) {
    Bitmap bitmap = rowIcons.get(row.key);
    if (bitmap != null) return bitmap;
    if ("files".equals(row.key)) return iconBitmap("Gerenciador de aplicações");
    if (row.key.startsWith("sis:") || row.key.startsWith("java:")) return iconBitmap("SIS / Java");
    return iconBitmap(row.title);
  }

  private void folderOptions(boolean games) {
    Runnable redraw = currentPage;
    boolean grid = !"list".equals(getPreferences(0).getString("menu-view", "grid"));
    ArrayList<String> labels = new ArrayList<>();
    ArrayList<Runnable> callbacks = new ArrayList<>();
    labels.add("Abrir");
    callbacks.add(this::accept);
    labels.add(grid ? "Alternar para lista" : "Alternar para grade");
    callbacks.add(
        () -> {
          getPreferences(0).edit().putString("menu-view", grid ? "list" : "grid").apply();
          if (redraw != null) redraw.run();
        });
    if (games) {
      DeviceServices.Row selectedGame = selectedInstalledGame();
      if (selectedGame != null) {
        labels.add("Desinstalar " + selectedGame.title);
        callbacks.add(() -> confirmUninstallGame(selectedGame));
      }
      labels.add("Configurações de jogos");
      callbacks.add(() -> push(selectedGame == null
          ? this::gameSettings : () -> gameTypeSettings(selectedGame.key.startsWith("java:"))));
      labels.add("Instalar SIS / Java / N-Gage");
      callbacks.add(() -> push(this::installationCenter));
      labels.add("Atualizar jogos");
      callbacks.add(
          () -> {
            invalidateInstalledApps();
            runtimeManager();
          });
    }
    labels.add("Estilo de ícones");
    callbacks.add(() -> push(this::iconStyles));
    labels.add("Menu principal");
    callbacks.add(this::openMainMenu);
    labels.add("Tela inicial");
    callbacks.add(this::home);
    sheet("Opções", labels.toArray(new String[0]), callbacks.toArray(new Runnable[0]));
  }

  private void addChoice(View v, Runnable action) {
    final int epoch = pageEpoch;
    int n = choices.size();
    choices.add(v);
    actions.add(action);
    v.setFocusable(true);
    v.setFocusableInTouchMode(true);
    v.setOnFocusChangeListener(
        (view, focused) -> {
          if (focused && overlay == null && epoch == pageEpoch) select(n);
        });
    v.setOnClickListener(
        view -> {
          select(n);
          final long choiceToken = choiceGeneration;
          tapView(view);
          handler.postDelayed(
              () -> {
                if (powered
                    && !booting
                    && epoch == pageEpoch
                    && overlay == null
                    && index == n
                    && n < choices.size()
                    && choices.get(n) == view
                    && choiceGeneration == choiceToken
                    && view.isSelected()) {
                  action.run();
                }
              },
              100);
        });
  }

  private void select(int n) {
    if (choices.isEmpty()) return;
    choiceGeneration++;
    int previous = index;
    boolean hadSelection = previous < choices.size() && choices.get(previous).isSelected();
    index = ((n % choices.size()) + choices.size()) % choices.size();
    if ("Tela inicial".equals(pageName)) {
      if (index < shortcuts.length) homeShortcutIndex = index;
      if (left != null) {
        left.setText(index < shortcuts.length ? "Mensagens" : "Abrir");
        leftAction = index < shortcuts.length ? () -> push(() -> launch("Mensagens")) : this::accept;
      }
    }
    for (int i = 0; i < choices.size(); i++) {
      View v = choices.get(i);
      boolean chosen = i == index;
      v.setSelected(chosen);
      v.animate().cancel();
      v.setScaleX(1);
      v.setScaleY(1);
      v.setAlpha(1);
      if (v instanceof Icon) ((Icon) v).choose(chosen);
      else if (ttpodScreen) TtpodUi.applySelected(v, chosen);
      else {
        // Selection is immediate; only the current item has a highlight.
        v.setBackground(chosen ? gradient(0xccdcf7ff, accent) : null);
        if (v instanceof TextView) ((TextView) v).setTextColor(chosen ? ink : fg);
      }
    }
    if (folderRows != null && index < folderRows.size())
      folderSelections.put(pageName, folderRows.get(index).key);
    if (calendarLunarLabel != null && calendarMonth != null && "Calendário".equals(pageName)) {
      Calendar date = (Calendar) calendarMonth.clone();
      date.set(Calendar.DAY_OF_MONTH, index + 1);
      calendarLunarLabel.setText(lunarFull(date));
    }
    if (hadSelection && previous != index) playEffect(NokiaSoundEffects.Effect.MOVE);
    View selected = choices.get(index);
    if (overlay == null && !selected.hasFocus()) selected.requestFocusFromTouch();
    scrollToSelection();
  }

  private void scrollToSelection() {
    if (choices.isEmpty() || index >= choices.size()) return;
    View chosen = choices.get(index);
    chosen.requestRectangleOnScreen(new Rect(0, 0, chosen.getWidth(), chosen.getHeight()), true);
  }

  private boolean isRuntimeForeground() {
    return TaskPolicy.isRuntimeForeground(
        taskSessions.get(activeTaskId), nativeRunning, javaRunning);
  }

  private boolean softwareKeyContext() {
    return isRuntimeForeground();
  }

  private void keyHaptic(boolean longPress) {
    if (shell != null && HandsetFeedbackPolicy.allowHaptics(keyVibration))
      shell.performHapticFeedback(
          longPress ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.VIRTUAL_KEY);
  }

  private void playEffect(NokiaSoundEffects.Effect effect) {
    if (soundEffects == null
        || !HandsetFeedbackPolicy.allowKeySound(powered, booting, softwareKeyContext())) return;
    // A handset press has already sounded; keep its resulting UI action from doubling the click.
    if ((effect == NokiaSoundEffects.Effect.MOVE
            || effect == NokiaSoundEffects.Effect.CONFIRM
            || effect == NokiaSoundEffects.Effect.BACK)
        && soundEffects.isKeyEnabled()
        && SystemClock.uptimeMillis() - lastHandsetKeySound < 180) return;
    soundEffects.play(effect);
  }

  private void playKeySound() {
    if (soundEffects != null
        && HandsetFeedbackPolicy.allowKeySound(powered, booting, softwareKeyContext())
        && soundEffects.playKey()) lastHandsetKeySound = SystemClock.uptimeMillis();
  }

  private void tapView(View v) {
    playEffect(NokiaSoundEffects.Effect.CONFIRM);
    pressAnimation(v);
  }

  private void pressAnimation(View v) {
    v.animate().cancel();
    v.setScaleX(.91f);
    v.setScaleY(.91f);
    v.animate().scaleX(1).scaleY(1).setDuration(170).start();
  }

  private void accept() {
    if (overlay != null) {
      if (overlaySubmit != null) {
        overlaySubmit.run();
        return;
      }
      View target = overlay.findFocus();
      if (target == null) target = overlayLastFocus;
      if (target != null && target.isClickable()) target.performClick();
      return;
    }
    playEffect(NokiaSoundEffects.Effect.CONFIRM);
    if (formSelection != null && !(formSelection instanceof EditText)) {
      formSelection.performClick();
    } else if (acceptAction != null) acceptAction.run();
    else if (!actions.isEmpty()) actions.get(index).run();
  }

  interface RowAction {
    void accept(DeviceServices.Row row);
  }

  private interface DirectionAction {
    void accept(String direction);
  }

  private interface TouchContactAction {
    void accept(int value);
  }

  private void list(String name, List<DeviceServices.Row> rows, RowAction action, Runnable redraw) {
    list(name, rows, action, redraw, Collections.emptyMap());
  }

  private void list(
      String name,
      List<DeviceServices.Row> rows,
      RowAction action,
      Runnable redraw,
      Map<String, Bitmap> rowIcons) {
    base(name, redraw);
    ScrollView scroll = new ScrollView(this);
    LinearLayout list = vertical();
    scroll.addView(list);
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    if (rows.isEmpty()) {
      TextView empty = label("Nenhum conteúdo", 22, fg);
      empty.setGravity(Gravity.CENTER);
      list.addView(empty, new LinearLayout.LayoutParams(-1, 100));
    }
    for (DeviceServices.Row row : rows) {
      String text = row.title + (row.detail.isEmpty() ? "" : "\n" + row.detail);
      SpannableString styled = new SpannableString(text);
      if (!row.detail.isEmpty())
        styled.setSpan(
            new android.text.style.RelativeSizeSpan(.80f),
            row.title.length() + 1,
            text.length(),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      TextView item = label("", 21, fg);
      item.setText(styled);
      item.setPadding(10, 5, 8, 5);
      item.setMinHeight(61);
      Bitmap icon = rowIcons.get(row.key);
      if (icon != null) {
        BitmapDrawable drawable = new BitmapDrawable(getResources(), icon);
        drawable.setBounds(0, 0, 44, 44);
        item.setCompoundDrawables(drawable, null, null, null);
        item.setCompoundDrawablePadding(9);
      }
      list.addView(item, new LinearLayout.LayoutParams(-1, -2));
      addChoice(item, () -> action.accept(row));
    }
    select(0);
    foot("Abrir", this::accept, "Voltar", this::back);
  }

  private String shorten(String s, int n) {
    return s == null ? "" : s.length() > n ? s.substring(0, n) + "…" : s;
  }

  private void dismissOverlay() {
    cancelMenuNavigation();
    FrameLayout closing = overlay;
    Runnable cancel = overlayCancel;
    InputOverlayFormState savedForm = inputOverlayFormState;
    inputOverlayFormState = null;
    overlayCancel = null;
    overlaySubmit = null;
    overlayMenuBack = null;
    overlayLastFocus = null;
    taskSwitcherOpen = false;
    if (closing != null && closing == guestServiceInputWindow) {
      guestServiceInputWindow = null;
      setGuestEditorImeEnabled(false);
    }
    if (closing != null && closing == javaInlineInputWindow) {
      javaInlineInputWindow = null;
      javaInlineInputEditor = null;
      // Runtime ownership is cleared before a later click can reopen the same editor.
      dismissInlineHostTextInput();
    }
    if (closing == nativeInputOverlay) {
      nativeInputOverlay = null;
      nativeInputRequestId = 0;
    }
    // Clear identity before removing a focused editor: Android may dispatch focus callbacks here.
    overlay = null;
    if (closing != null) lcd.removeView(closing);
    if (savedForm != null) savedForm.restore();
    if (page != null) page.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
    if (cancel != null) cancel.run();
    // A cancellation callback can replace this dialog. Never resume underneath its replacement.
    if (overlay != null) return;
    if (powered && !choices.isEmpty() && index < choices.size()) {
      View selected = choices.get(index);
      if (selected.isAttachedToWindow() && selected.isSelected()) selected.requestFocusFromTouch();
    } else if (formSelection != null && formSelection.isAttachedToWindow()) {
      View selected = formSelection;
      if (editing != null && editing.isAttachedToWindow()) editing.requestFocus();
      selectFormControl(selected);
    }
    if (mrpGame != null && resumed) mrpGame.onHostResume();
    if (portableGames != null) portableGames.setOverlayPaused(false);
    if (brickGame != null && resumed) brickGame.onHostResume();
    if (closing != null) restoreRuntimePresentationAfterOverlay();
  }

  private void restoreRuntimePresentationAfterOverlay() {
    if (!resumed || !powered || overlay != null) return;
    if (javaRunning && javaTaskId.equals(activeTaskId)) {
      setGuestEditorImeEnabled(isJavaNativeScreen() && !isInlineHostKeyboardEnabled());
      resumeInlinePresentationAfterInput();
    }
    if (nativeRunning && nativeTaskId.equals(activeTaskId) && nativeTexture != null) {
      attachNativeSurface();
      nativeTexture.requestPresentationRedraw();
    }
    if (page != null) page.invalidate();
    if (lcd != null) lcd.invalidate();
  }

  /** An overlay owns its keyboard; closing it must not leave detached fields in the host form. */
  private final class InputOverlayFormState {
    final int epoch = pageEpoch;
    final ArrayList<EditText> fields = new ArrayList<>(formFields);
    final EditText previousEditor = editing;
    final LinearLayout previousKeyboard = keyboard;
    final Runnable previousKeyboardComplete = keyboardComplete;
    final View previousSelection = formSelection;
    final String previousMode = inputMode;
    final boolean previousCalculator = calculatorKeyboard;
    final boolean previousUppercase = uppercase;
    final OfflinePinyinEngine previousPinyin = pinyin;

    InputOverlayFormState() {
      formFields.clear();
      pinyin = null;
      editing = null;
      keyboard = null;
      keyboardComplete = null;
      formSelection = null;
      lastDigit = "";
      lastTap = 0;
    }

    void restore() {
      // Navigation already cleared the old page. Do not restore its detached controls.
      if (epoch != pageEpoch) return;
      formFields.clear();
      formFields.addAll(fields);
      editing = previousEditor;
      keyboard = previousKeyboard;
      keyboardComplete = previousKeyboardComplete;
      formSelection = previousSelection;
      inputMode = previousMode;
      calculatorKeyboard = previousCalculator;
      uppercase = previousUppercase;
      pinyin = previousPinyin;
      lastDigit = "";
      lastTap = 0;
    }
  }

  private void notice(String name, String text) {
    if (name.contains("Falha") || name.contains("Erro")) playEffect(NokiaSoundEffects.Effect.ERROR);
    sheetContent(name, text, new String[] {"OK"}, new Runnable[] {() -> {}});
  }

  private void sheet(String name, String[] labels, Runnable[] run) {
    sheetContent(name, "", labels, run);
  }

  private void sheetContent(String name, String text, String[] labels, Runnable[] run) {
    if (!powered) return;
    final View parentMenu = pendingMediaMenuParent;
    pendingMediaMenuParent = null;
    final boolean floatingMediaMenu = ttpodScreen && text.isEmpty();
    boolean hasSubmenus = false;
    for (String item : labels) if (item.trim().endsWith("▶")) hasSubmenus = true;
    final boolean mediaRoot = floatingMediaMenu && parentMenu == null && hasSubmenus;
    if (mediaRoot) mediaMenuRoot = () -> sheetContent(name, text, labels, run);
    dismissOverlay();
    releaseMrpInput();
    if (mrpGame != null) mrpGame.onHostPause();
    if (portableGames != null) portableGames.setOverlayPaused(true);
    releaseBrickInput();
    if (brickGame != null) brickGame.onHostPause();
    overlay = new FrameLayout(this);
    overlay.setClickable(true);
    overlay.setBackgroundColor(ttpodScreen ? 0x33000000 : 0x99000014);
    lcd.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
    if (page != null) page.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    LinearLayout card = vertical();
    card.setPadding(10, 8, 10, 8);
    GradientDrawable bg =
        ttpodScreen ? gradient(TtpodUi.MENU_BLACK, TtpodUi.MENU_BLACK) : gradient(top, bottom);
    bg.setCornerRadius(ttpodScreen ? 4 : 10);
    bg.setStroke(ttpodScreen ? 1 : 2, ttpodScreen ? 0xff838a8d : accent);
    card.setBackground(bg);
    int textHeight = text.isEmpty() ? 0 : Math.min(190, 45 + (text.length() / 14) * 25);
    int cardHeight =
        Math.min(
            lcdContentHeight() - 24,
            floatingMediaMenu ? 16 + labels.length * 34 : 52 + textHeight + labels.length * 41);
    FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(328, cardHeight, Gravity.CENTER);
    if (ttpodScreen) {
      cp.width = floatingMediaMenu ? (mediaRoot ? 128 : parentMenu != null ? 212 : 256) : 340;
      cp.gravity = Gravity.BOTTOM | Gravity.LEFT;
      cp.leftMargin = parentMenu == null ? 6 : 134;
      cp.bottomMargin = 28;
    }
    if (parentMenu != null) {
      if (parentMenu.getParent() instanceof ViewGroup)
        ((ViewGroup) parentMenu.getParent()).removeView(parentMenu);
      FrameLayout.LayoutParams pp =
          new FrameLayout.LayoutParams(
              128, parentMenu.getLayoutParams().height, Gravity.LEFT | Gravity.BOTTOM);
      pp.leftMargin = 6;
      pp.bottomMargin = 28;
      if (parentMenu instanceof ViewGroup)
        ((ViewGroup) parentMenu).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
      overlay.addView(parentMenu, pp);
    }
    overlay.addView(card, cp);
    TextView heading = label(name, ttpodScreen ? 14 : 25, ttpodScreen ? TtpodUi.FG : fg);
    heading.setSingleLine(true);
    heading.setEllipsize(TextUtils.TruncateAt.END);
    heading.setTypeface(ThemeTypography.load(MainActivity.this, themeFont), Typeface.BOLD);
    if (!floatingMediaMenu) card.addView(heading, new LinearLayout.LayoutParams(-1, 36));
    if (!text.isEmpty()) {
      ScrollView messageScroll = new ScrollView(this);
      TextView message = label(text, ttpodScreen ? 13 : 20, ttpodScreen ? TtpodUi.FG : fg);
      message.setGravity(Gravity.TOP);
      message.setPadding(0, 5, 0, 8);
      messageScroll.addView(message, new ScrollView.LayoutParams(-1, -2));
      card.addView(messageScroll, new LinearLayout.LayoutParams(-1, textHeight));
    }
    ScrollView scroll = new ScrollView(this);
    scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
    LinearLayout content = vertical();
    scroll.addView(content);
    card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    TextView firstButton = null;
    final ArrayList<TextView> menuItems = new ArrayList<>();
    for (int i = 0; i < labels.length; i++) {
      final Runnable callback = run[i];
      final int menuIndex = i;
      TextView button =
          label(
              labels[i],
              ttpodScreen ? 14 : 22,
              ttpodScreen ? TtpodUi.FG : fg);
      button.setGravity(Gravity.CENTER_VERTICAL);
      button.setPadding(8, 3, 8, 3);
      button.setMinHeight(floatingMediaMenu ? 30 : 36);
      if (ttpodScreen) {
        button.setSingleLine(false);
        button.setHorizontallyScrolling(false);
        button.setIncludeFontPadding(false);
      }
      LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
      bp.topMargin = floatingMediaMenu ? 4 : 5;
      content.addView(button, bp);
      button.setFocusable(true);
      button.setFocusableInTouchMode(true);
      button.setTag("shell-overlay-choice");
      menuItems.add(button);
      button.setOnFocusChangeListener(
          (v, focused) -> {
            if (!focused) return;
            if (mediaRoot) mediaMenuRootIndex = menuIndex;
            for (TextView item : menuItems) {
              item.animate().cancel();
              item.setScaleX(1);
              item.setScaleY(1);
              item.setAlpha(1);
              boolean chosen = item == v;
              item.setSelected(chosen);
              if (ttpodScreen) TtpodUi.applySelected(item, chosen);
              else {
                item.setBackground(chosen ? gradient(Color.WHITE, accent) : null);
                item.setTextColor(chosen ? ink : fg);
              }
            }
            overlayLastFocus = v;
            v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
          });
      button.setOnClickListener(
          v -> {
            playEffect(NokiaSoundEffects.Effect.CONFIRM);
            if (floatingMediaMenu)
              for (TextView item : menuItems) TtpodUi.applySelected(item, item == v);
            if (mediaRoot) mediaMenuRootIndex = menuIndex;
            boolean keepParent = mediaRoot && button.getText().toString().trim().endsWith("▶");
            overlayCancel = null;
            dismissOverlay();
            if (keepParent) pendingMediaMenuParent = card;
            callback.run();
            pendingMediaMenuParent = null;
          });
      if (firstButton == null || (mediaRoot && i == mediaMenuRootIndex)) firstButton = button;
    }
    if (floatingMediaMenu) {
      overlayMenuBack =
          parentMenu != null && mediaMenuRoot != null ? mediaMenuRoot : this::dismissOverlay;
      LinearLayout keys =
          TtpodUi.createSoftKeys(
              this,
              "Selecionar",
              "Cancelar",
              () -> {
                for (TextView item : menuItems) {
                  if (item.isSelected()) {
                    item.performClick();
                    break;
                  }
                }
              },
              () -> {
                if (overlayMenuBack != null) overlayMenuBack.run();
              });
      overlay.addView(keys, new FrameLayout.LayoutParams(-1, 28, Gravity.BOTTOM));
    }
    if (firstButton != null) {
      overlayLastFocus = firstButton;
      firstButton.requestFocusFromTouch();
    }
  }

  private boolean require(String action, String... permissions) {
    ArrayList<String> missing = new ArrayList<>();
    for (String permission : permissions)
      if (!device.hasPermission(permission)) missing.add(permission);
    if (missing.isEmpty()) return true;
    pendingPermission = action;
    sheetContent(
        "Requer autorização",
        "Esta função só será exibida no dispositivo. É necessário conceder as permissões no Android para acessar os dados reais do aparelho.",
        new String[] {"Autorização", "Cancelar"},
        new Runnable[] {
          () -> device.requestPermissions(missing.toArray(new String[0])),
          () -> pendingPermission = ""
        });
    overlayCancel = () -> pendingPermission = "";
    return false;
  }

  private void launch(String action) {
    switch (action) {
      case "Menu principal":
        openMainMenu();
        break;
      case "Ferramentas":
        menu(action, tools);
        break;
      case "Conectividade":
        menu(action, connections);
        break;
      case "Ferramentas de áudio e vídeo":
        menu(action, multimedia);
        break;
      case "Multimídia":
        menu(action, new String[] {"Galeria", "Vídeo", "Câmera"});
        break;
      case "Mensagens":
        messages();
        break;
      case "Contatos":
      case "Diretório":
        contacts();
        break;
      case "Arquivos":
      case "Cartão de memória":
        fileRoots("");
        break;
      case "Enviar":
        fileRoots("");
        notice("Enviar", "Selecione um arquivo para ver na tela interna. Transmissão entre dispositivos requer serviço de rede no outro lado; esta versão não simula envio.");
        break;
      case "Discagem":
      case "Discagem rápida":
        dial = "";
        dialer();
        break;
      case "Câmera":
        cameraPage();
        break;
      case "Galeria":
        fileRoots("image/");
        break;
      case "Player":
        mediaHome(false);
        break;
      case "Vídeo":
      case "RealPlyr.":
        mediaHome(true);
        break;
      case "Player Flash...":
        flashPage();
        break;
      case "Notas":
        notes();
        break;
      case "Calendário":
        calendarPage(0);
        break;
      case "Calculadora":
        calculator();
        break;
      case "Relógio":
        clock();
        break;
      case "Alarme":
        alarms();
        break;
      case "Gravador":
        recordPage();
        break;
      case "Navegador":
      case "Serviços":
        address();
        break;
      case "Configurações":
        menu(
            action,
            new String[] {
              "Aparência do aparelho", "Rotação da tela", "Filtro global LCD", "Vibração das teclas", "Modo de tema", "Fonte do tema", "Configurações da tela inicial", "Fundo de chamada", "Perfis", "Exibição", "Data e hora", "Bluetooth",
              "Gerenc. conexões", "Interruptor de som", "Configurações de jogos", "Telefone padrão", "Guia de uso", "Licença open source"
            });
        break;
      case "Filtro global LCD":
        lcdScreenFilterSettings();
        break;
      case "Licença open source":
        openSourceLicenses();
        break;
      case "Configurações de jogos":
        gameSettings();
        break;
      case "Aparência do aparelho":
        handsetSettings();
        break;
      case "Rotação da tela":
        rotationSettings();
        break;
      case "Vibração das teclas":
        vibrationSettings();
        break;
      case "Configurações da tela inicial":
        homeSettings();
        break;
      case "Fonte do tema":
        fontSettings();
        break;
      case "Fundo de chamada":
        callBackgroundSettings();
        break;
      case "Guia de uso":
        showHandsetGuide();
        break;
      case "Modo de tema":
        themes();
        break;
      case "Interruptor de som":
        soundSettings();
        break;
      case "Jogos":
        runtimeManager();
        break;
      case "Miniconsole":
        portableGamesPage("console");
        break;
      case "Emulador da versão coreana":
        portableGamesPage("korean");
        break;
      case "Mopo Community":
        maopaoCommunityPage();
        break;
      case "Emulador Brick":
        brickGamePage();
        break;
      case "Snake":
        snakePage();
        break;
      case "Perfis":
        profiles();
        break;
      case "Exibição":
        displayPage();
        break;
      case "Data e hora":
        clock();
        break;
      case "Bluetooth":
        bluetooth();
        break;
      case "Gerenc. conexões":
      case "Chamada de rede":
      case "Modem":
        network();
        break;
      case "Telefone padrão":
        defaultPhone();
        break;
      case "Gerenciador de aplicações":
        apps();
        break;
      case "Gerenciamento de dispositivos":
      case "Cabo de dados":
        deviceInfo();
        break;
      case "Localização":
      case "Navegador GPS":
      case "Marcar":
        locationPage();
        break;
      case "Processamento síncrono":
        notice(action, "Notas, agenda, alarmes e rascunhos são salvos nos dados do aplicativo local. Esta versão não possui conta ou serviço de sincronização em nuvem.");
        break;
      case "PTT":
      case "Sala de bate-papo":
        notice(action, "Servidor de walkie-talkie ou chat não configurado. A função de SMS pode ser usada em \"Mensagens\".");
        break;
      case "Infravermelho":
        notice(action, "O protocolo infravermelho deste dispositivo ainda não foi integrado; incapaz de enviar/receber dados infravermelhos.");
        break;
      case "SIS / Java":
        runtimeManager();
        break;
      case "Ajuda":
      case "Assistente":
        help();
        break;
      default:
        notice(action, "Este item ainda não implementou o protocolo do dispositivo.");
    }
  }

  private void fileRoots(String type) {
    filter = type;
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(
        new DeviceServices.Row(
            "Arquivos do celular", "Arquivos do app, fotos, gravações", device.defaultFilesDirectory().getAbsolutePath()));
    rows.add(new DeviceServices.Row("F: Memória do telefone",
        PhoneStorage.isGranted(this) ? "Armazenamento compartilhado do celular" : "Clique para conceder acesso ao armazenamento do celular", "phone-storage"));
    for (EkaRuntime.Drive drive : eka.driveRoots())
      rows.add(
          new DeviceServices.Row(
              drive.letter + ": " + drive.label, eka.getProfile().title + " Disco emulado", drive.root.getAbsolutePath()));
    if (eka.driveRoots().isEmpty())
      rows.add(new DeviceServices.Row(eka.getProfile().title + " Disco emulado", "Expandir C: / D: / E: / Z: pela primeira vez", "prepare-drives"));
    rows.addAll(device.documentRoots());
    rows.add(new DeviceServices.Row("Adicionar diretório de armazenamento", "Autorizado pela primeira vez via Android; depois navegue na tela interna", "grant"));
    if ("packages".equals(type)) rows.add(new DeviceServices.Row("Selecionar no gerenciador do celular",
        "Autorizar apenas arquivos selecionados, suporta Android 16", "phone-picker"));
    list(
        type.isEmpty()
            ? "Arquivos"
            : "packages".equals(type) ? "Selecionar pacote de instalação"
            : "mrp".equals(type) ? "Selecionar pacote MRP"
            : type.startsWith("image") ? "Galeria" : type.startsWith("audio") ? "Player" : "Vídeo",
        rows,
        row -> {
          if (row.key.equals("grant")) device.chooseDirectory();
          else if (row.key.equals("phone-picker")) chooseInstallPackageFromPhone();
          else if (row.key.equals("phone-storage")) openPhoneStorage(type);
          else if (row.key.equals("prepare-drives")) prepareDrives(type);
          else push(() -> files(row.title, row.key, type));
        },
        () -> fileRoots(type),
        fileRowIcons(rows, true));
    optionAction =
        () ->
            sheet(
                "Diretório de armazenamento",
                new String[] {"Abrir", "Selecionar no gerenciador do celular", "F: Autorização de armazenamento", "Adicionar diretório de armazenamento", "Gerenciar / Cancelar autorização de armazenamento", "Atualizar"},
                new Runnable[] {
                  this::accept,
                  this::chooseInstallPackageFromPhone,
                  () -> openPhoneStorage(type),
                  device::chooseDirectory,
                  () -> push(this::storageGrants),
                  () -> fileRoots(type)
                });
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void openPhoneStorage(String type) {
    pendingPortableStorageOwner = null;
    if (PhoneStorage.isGranted(this)) {
      pendingPhoneStorageType = null;
      try {
        String root = PhoneStorage.primaryRoot().getAbsolutePath();
        push(() -> files("F: Memória do telefone", root, type));
      } catch (IOException | SecurityException error) {
        notice("Armazenamento do celular indisponível", errorText(error));
      }
      return;
    }
    pendingPhoneStorageType = type;
    if (Build.VERSION.SDK_INT < 30) {
      requestPermissions(PhoneStorage.legacyPermissions(), PHONE_STORAGE_ACCESS);
      return;
    }
    try {
      startActivityForResult(PhoneStorage.accessSettingsIntent(this), PHONE_STORAGE_ACCESS);
    } catch (ActivityNotFoundException | SecurityException error) {
      try {
        startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            PHONE_STORAGE_ACCESS);
      } catch (ActivityNotFoundException | SecurityException unavailable) {
        pendingPhoneStorageType = null;
        notice("Permissão de armazenamento do celular", "O sistema não disponibilizou a página de acesso a todos os arquivos; use \"Adicionar diretório de armazenamento\" para escolher uma pasta.");
      }
    }
  }

  private void finishPhoneStorageAccess() {
    if (pendingPhoneStorageType == null) return;
    String type = pendingPhoneStorageType;
    pendingPhoneStorageType = null;
    PortableGamesPage storageOwner = pendingPortableStorageOwner;
    pendingPortableStorageOwner = null;
    enterImmersiveMode();
    if ("portable".equals(type)) {
      if (storageOwner != null && portableGames == storageOwner)
        storageOwner.storageAccessResult(PhoneStorage.isGranted(this));
      return;
    }
    if (PhoneStorage.isGranted(this)) openPhoneStorage(type);
    else {
      fileRoots(type);
      notice("Permissão de armazenamento do celular", "Sem permissão de acesso ao armazenamento. Após abrir F: Armazenamento do celular, permita o acesso na página do sistema; você também pode adicionar um diretório de armazenamento separado.");
    }
  }

  private void prepareDrives(String type) {
    base(eka.getProfile().title + " Disco emulado", () -> prepareDrives(type));
    textPage("Expandindo " + eka.getProfile().title + " Letra de unidade…");
    int epoch = pageEpoch;
    worker.execute(
        () -> {
          try {
            eka.prepare(
                (stage, done, total) ->
                    handler.post(
                        () -> {
                          if (epoch == pageEpoch) title.setText(stage);
                        }));
            handler.post(
                () -> deliverPageResult(epoch, () -> fileRoots(type)));
          } catch (Exception | LinkageError e) {
            handler.post(
                () -> deliverPageResult(epoch, () -> notice("Falha na preparação", errorText(e))));
          }
        });
  }

  private void files(String name, String key, String type) {
    List<DeviceServices.Row> source =
        key.startsWith("content:") ? device.documents(key) : device.files(new File(key));
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (DeviceServices.Row row : source)
      if (row.detail.equals("Pasta") || type.isEmpty()
          || ("packages".equals(type) && isInstallPackageName(row.title))
          || ("mrp".equals(type) && row.title.toLowerCase(Locale.ROOT).endsWith(".mrp"))
          || (!"packages".equals(type) && !"mrp".equals(type)
              && device.mime(row.key).startsWith(type)))
        rows.add(row);
    list(
        name,
        rows,
        row -> {
          if (row.detail.equals("Pasta")) push(() -> files(row.title, row.key, type));
          else if (row.title.toLowerCase(Locale.ROOT).endsWith(".mrp")) confirmMrpImport(row);
          else push(() -> viewFile(row));
        },
        () -> files(name, key, type),
        fileRowIcons(rows, false));
    optionAction =
        () ->
            sheet(
                "Arquivos",
                new String[] {"Abrir", "Selecionar no gerenciador do celular", "Nova pasta", "Renomear", "Excluir", "Atualizar"},
                new Runnable[] {
                  this::accept,
                  this::chooseInstallPackageFromPhone,
                  () -> textEntry("Nova pasta", "", value -> device.createFolder(key, value)),
                  () -> {
                    if (rows.isEmpty()) return;
                    DeviceServices.Row selected = rows.get(index);
                    textEntry("Renomear", selected.title, value -> device.rename(selected.key, value));
                  },
                  () -> {
                    if (rows.isEmpty()) return;
                    DeviceServices.Row selected = rows.get(index);
                    sheetContent(
                        "Confirmar exclusão",
                        selected.title + "\nExclui apenas os itens selecionados; diretórios locais não vazios não serão excluídos recursivamente.",
                        new String[] {"Excluir", "Cancelar"},
                        new Runnable[] {
                          () -> {
                            if (device.delete(selected.key)) files(name, key, type);
                          },
                          () -> {}
                        });
                  },
                  () -> files(name, key, type)
                });
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void viewFile(DeviceServices.Row row) {
    if (row.title.toLowerCase(Locale.ROOT).endsWith(".mrp")) {
      confirmMrpImport(row);
      return;
    }
    if (isInstallPackageName(row.title)) {
      installPackage(row);
      return;
    }
    if (row.title.toLowerCase(Locale.ROOT).endsWith(".swf")) {
      flashPage();
      openFlashFile(row.title, row.key);
      return;
    }
    String mime = device.mime(row.key);
    if (mime.startsWith("audio/") || mime.startsWith("video/")) {
      playFile(row, mime.startsWith("video/"));
      return;
    }
    base(row.title, () -> viewFile(row));
    final int epoch = pageEpoch;
    TextView loading = label("Lendo…", 22, fg);
    loading.setGravity(Gravity.CENTER);
    body.addView(loading, new FrameLayout.LayoutParams(-1, -1));
    worker.execute(
        () -> {
          try {
            if (mime.startsWith("image/")) {
              BitmapFactory.Options bounds = new BitmapFactory.Options();
              bounds.inJustDecodeBounds = true;
              try (InputStream in = device.open(row.key)) {
                BitmapFactory.decodeStream(in, null, bounds);
              }
              BitmapFactory.Options opts = new BitmapFactory.Options();
              opts.inSampleSize = Math.max(1, Math.max(bounds.outWidth, bounds.outHeight) / 1024);
              Bitmap bitmap;
              try (InputStream in = device.open(row.key)) {
                bitmap = BitmapFactory.decodeStream(in, null, opts);
              }
              handler.post(
                  () -> {
                    if (!deliverPageResult(epoch, () -> {
                      body.removeAllViews();
                      ImageView image = new ImageView(this);
                      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                      image.setImageBitmap(bitmap);
                      body.addView(image, new FrameLayout.LayoutParams(-1, -1));
                    }) && bitmap != null) bitmap.recycle();
                  });
            } else {
              ByteArrayOutputStream bytes = new ByteArrayOutputStream();
              try (InputStream in = device.open(row.key)) {
                byte[] buffer = new byte[2048];
                int count;
                while (bytes.size() < 65536
                    && (count = in.read(buffer, 0, Math.min(buffer.length, 65536 - bytes.size())))
                        != -1) bytes.write(buffer, 0, count);
              }
              String text =
                  mime.startsWith("text/") || row.title.matches(".*\\.(txt|json|log|csv|md|xml)$")
                      ? new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8)
                      : "Este tipo de arquivo ainda não possui decodificador integrado.\n\n" + row.title + "\n" + mime + "\n\n" + row.detail;
              handler.post(
                  () -> {
                    deliverPageResult(epoch, () -> {
                      body.removeAllViews();
                      ScrollView scroll = new ScrollView(this);
                      TextView content = label(text, 19, fg);
                      content.setGravity(Gravity.TOP);
                      content.setPadding(10, 8, 10, 8);
                      scroll.addView(content);
                      body.addView(scroll);
                    });
                  });
            }
          } catch (Exception e) {
            handler.post(
                () -> {
                  if (epoch == pageEpoch) notice("Falha na leitura", String.valueOf(e.getMessage()));
                });
          }
        });
    foot("Detalhes", () -> notice(row.title, mime + "\n" + row.detail), "Voltar", this::back);
  }

  private void playFile(DeviceServices.Row row, boolean video) {
    String mime = device.mime(row.key);
    if (!mime.startsWith(video ? "video/" : "audio/")) {
      String inferred = MediaLibrary.mediaMime(row.title);
      mime = inferred == null ? (video ? "video/mp4" : "audio/mpeg") : inferred;
    }
    MediaLibrary.Entry entry = mediaLibrary.find(row.key);
    if (entry == null) {
      entry = new MediaLibrary.Entry(row.title, row.key, mime, "", "", true);
      mediaLibrary.add(entry);
    }
    List<MediaLibrary.Entry> queue = mediaLibrary.entries(video);
    int selected = 0;
    for (int i = 0; i < queue.size(); i++) if (queue.get(i).key.equals(row.key)) selected = i;
    playQueue(queue, selected);
  }

  private void playQueue(List<MediaLibrary.Entry> source, int selected) {
    ArrayList<MediaPlayerPanel.Track> tracks = new ArrayList<>();
    for (MediaLibrary.Entry entry : source)
      tracks.add(new MediaPlayerPanel.Track(entry.title, entry.key, device.uri(entry.key),
          entry.mime, null, entry.artist, entry.album));
    playTracks(tracks, selected);
  }

  /** Online tracks already contain their resolved HTTP URI; never reinterpret their keys. */
  private void playTracks(List<MediaPlayerPanel.Track> source, int selected) {
    if (source == null || source.isEmpty()) return;
    ArrayList<MediaPlayerPanel.Track> tracks = new ArrayList<>(source);
    int start = Math.max(0, Math.min(tracks.size() - 1, selected));
    boolean video = tracks.get(start).isVideo();
    if (resumeRetainedShellResource(video ? "video" : "music") && mediaPanel != null) {
      activeMediaTracks = tracks;
      mediaPanel.setQueue(tracks, start, true);
      return;
    }
    showMediaPlayer(tracks, start, video, false);
  }

  private void showCurrentMusic() {
    if (resumeRetainedShellResource("music")) return;
    showMediaPlayer(Collections.emptyList(), 0, false, true);
  }

  private void showMediaPlayer(List<MediaPlayerPanel.Track> source, int selected,
      boolean video, boolean restore) {
    ArrayList<MediaPlayerPanel.Track> tracks = new ArrayList<>(source);
    int start = tracks.isEmpty() ? 0 : Math.max(0, Math.min(tracks.size() - 1, selected));
    base(video ? "RealPlayer · Reprodução de vídeo" : "TTPod · Reproduzir",
        () -> showMediaPlayer(tracks, start, video, !video));
    ttpodScreen = !video;
    if (video) page.setBackgroundColor(Color.BLACK);
    else page.setBackground(TtpodUi.createBackground());
    title.setVisibility(View.GONE);
    ((View) left.getParent()).setVisibility(View.GONE);
    final int epoch = pageEpoch;
    activeMediaTracks = tracks;
    mediaPanel =
        new MediaPlayerPanel(
            this,
            new MediaPlayerPanel.Host() {
              private String recordedKey = "";

              @Override
              public void onOptions() {
                if (epoch == pageEpoch) mediaOptions(epoch);
              }

              @Override
              public void onBack() {
                if (epoch == pageEpoch) back();
              }

              @Override
              public void onOpenLibrary() {
                if (epoch == pageEpoch) push(() -> mediaHome(video));
              }

              @Override
              public void onOpenList() {
                showCurrentMediaQueue(epoch);
              }

              @Override
              public void onToggleFullscreen() {
                if (epoch == pageEpoch && mediaPanel != null) setMediaFullscreen(!mediaPanel.isFullscreen());
              }

              @Override
              public void onToggleOrientation() {
                if (epoch == pageEpoch && mediaPanel != null)
                  setMediaOrientation(!mediaPanel.isVideoLandscape());
              }

              @Override
              public void onEditText(EditText field, Runnable complete) {
                if (epoch != pageEpoch) return;
                field.setShowSoftInputOnFocus(false);
                inputOverlay("Endereço da fonte de música", field.getText().toString(), value -> {
                  if (epoch == pageEpoch) { field.setText(value.trim()); complete.run(); }
                  return true;
                }, () -> {});
              }

              @Override
              public void onUserOperation() {
                if (epoch == pageEpoch) playEffect(NokiaSoundEffects.Effect.CONFIRM);
              }

              @Override
              public void onPlaybackState(
                  MediaPlayerPanel.Track track,
                  MediaPlayerPanel.State state,
                  long positionMs,
                  long durationMs) {
                if (epoch != pageEpoch || track == null) return;
                title.setText(shorten(track.title, 22));
                if (state == MediaPlayerPanel.State.PLAYING && !recordedKey.equals(track.key)) {
                  recordedKey = track.key;
                  mediaLibrary.recordPlayed(track.key);
                }
              }

              @Override
              public void onError(MediaPlayerPanel.Track track, String message) {
                if (epoch == pageEpoch) notice("Falha na reprodução", message);
              }
            },
            video);
    body.addView(mediaPanel, new FrameLayout.LayoutParams(-1, -1));
    mediaPanel.setMuted(muted);
    if (!video && restore) mediaPanel.restoreMusicPlaybackOrSetQueue(tracks, start, false);
    else mediaPanel.setQueue(tracks, start, true);
    if (resumed) mediaPanel.onResume();
    updateBackdropPlayback();
    acceptAction = this::toggleMedia;
    optionAction = () -> mediaOptions(epoch);
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void toggleMedia() {
    if (mediaPanel != null) mediaPanel.toggle();
  }

  private void mediaOptions(int epoch) {
    if (epoch != pageEpoch || mediaPanel == null) return;
    if (mediaPanel.isVideoMode()) {
      sheet(
          "Opções do RealPlayer",
          new String[] {"Pausar / Continuar", "Vídeo anterior", "Próximo vídeo", "Playlist de vídeos", "Biblioteca de vídeos", "Adicionar arquivo", "Adicionar pasta", "Modo de reprodução", "Ferramentas de reprodução", "Tela cheia / Janela", "Paisagem / Retrato", "Sair"},
          new Runnable[] {
            this::toggleMedia,
            () -> {
              if (mediaPanel != null) mediaPanel.previous();
            },
            () -> {
              if (mediaPanel != null) mediaPanel.next();
            },
            () -> showCurrentMediaQueue(epoch),
            () -> push(() -> mediaHome(true)),
            () -> chooseMediaFiles(true),
            () -> chooseMediaFolder(true),
            () -> mediaModes(epoch, true),
            () -> mediaTools(epoch),
            () -> { if (mediaPanel != null) setMediaFullscreen(!mediaPanel.isFullscreen()); },
            () -> { if (mediaPanel != null) setMediaOrientation(!mediaPanel.isVideoLandscape()); },
            () -> { setMediaFullscreen(false); back(); }
          });
      return;
    }
    sheet(
        "Opções",
        new String[] {"1. Músicas ▶", "2. Modo ▶", "3. Ferramentas ▶", "4. Biblioteca de música online", "5. Sair do Player"},
        new Runnable[] {
          () -> mediaSongOptions(epoch),
          () -> mediaModes(epoch),
          () -> mediaTools(epoch),
          () -> push(this::onlineMusic),
          this::exitMusicPlayer
        });
  }

  private void mediaSongOptions(int epoch) {
    if (epoch != pageEpoch || mediaPanel == null) return;
    MediaPlayerPanel.Track track = mediaPanel.getCurrentTrack();
    boolean custom = track != null && mediaLibrary.isCustom(track.key);
    sheet(
        "Música",
        new String[] {
          "1. Pausar / Continuar",
          "2. Anterior",
          "3. Próxima",
          "4. Lista de reprodução atual",
          custom ? "5. Remover da lista personalizada" : "5. Adicionar à lista personalizada",
          "6. Biblioteca de música",
          "7. Adicionar arquivo",
          "8. Adicionar pasta"
        },
        new Runnable[] {
          this::toggleMedia,
          () -> {
            if (mediaPanel != null) mediaPanel.previous();
          },
          () -> {
            if (mediaPanel != null) mediaPanel.next();
          },
          () -> showCurrentMediaQueue(epoch),
          () -> {
            if (track != null) {
              mediaLibrary.toggleCustom(track.key);
              notice("Lista personalizada", custom ? "Removido; os arquivos de mídia não serão excluídos." : "Adicionado à lista personalizada.");
            }
          },
          () -> {
            if (track != null) push(() -> mediaHome(track.isVideo()));
          },
          () -> chooseMediaFiles(false),
          () -> chooseMediaFolder(false)
        });
  }

  private void showCurrentMediaQueue(int epoch) {
    if (epoch != pageEpoch || mediaPanel == null) return;
    List<MediaPlayerPanel.Track> queue = mediaPanel.getTracks();
    String[] labels = new String[queue.size()];
    Runnable[] callbacks = new Runnable[queue.size()];
    for (int i = 0; i < queue.size(); i++) {
      final int choice = i;
      labels[i] = (i == mediaPanel.getQueueIndex() ? "▶ " : "") + queue.get(i).title;
      callbacks[i] =
          () -> {
            if (epoch == pageEpoch && mediaPanel != null) mediaPanel.play(choice);
          };
    }
    sheet("Lista de reprodução atual", labels, callbacks);
  }

  private void mediaTools(int epoch) {
    if (epoch != pageEpoch || mediaPanel == null) return;
    sheet(
        "Ferramentas",
        new String[] {"Retroceder 10 seg", "Avançar 10 seg", "Volume +", "Volume −", "Exibir letra", "Importar letras LRC", "Configurações do player", "Descrição das teclas"},
        new Runnable[] {
          () -> {
            if (mediaPanel != null) mediaPanel.seekBy(-10000);
          },
          () -> {
            if (mediaPanel != null) mediaPanel.seekBy(10000);
          },
          () -> {
            if (mediaPanel != null) mediaPanel.setVolume(mediaPanel.getVolume() + .1f);
          },
          () -> {
            if (mediaPanel != null) mediaPanel.setVolume(mediaPanel.getVolume() - .1f);
          },
          () -> { if (mediaPanel != null) mediaPanel.showLyrics(); },
          () -> chooseLcdFile("lrc", (name, key) -> {
            if (epoch == pageEpoch && mediaPanel != null) mediaPanel.importLyrics(device.uri(key));
          }),
          () -> { if (mediaPanel != null) { mediaPanel.showSettings(); bindMusicSettingsEditor(mediaPanel); } },
          () ->
              notice(
                  "Instruções de operação das teclas",
                  "Direcionais: selecionar controles na tela\n"
                      + "OK: opera o controle selecionado; 5: pausa ou continua\n"
                      + (mediaPanel != null && mediaPanel.isVideoMode()
                          ? "4, 6: Vídeo anterior / próximo; manter pressionado p/ retroceder / avançar rápido\n"
                          : "4, 6: Música anterior / próxima; manter pressionado p/ retroceder / avançar rápido\n")
                      + "2, 8: Ajustar volume\n"
                      + "Barra de progresso: arraste para posicionar\n"
                      + "Tecla de seleção esq.: Opções; Tecla de seleção dir.: Voltar\n"
                      + "Teclas de volume do celular: Volume de mídia do sistema")
        });
  }

  private void mediaModes(int epoch) {
    mediaModes(epoch, mediaPanel != null && mediaPanel.isVideoMode());
  }

  private void mediaModes(int epoch, boolean video) {
    if (epoch != pageEpoch) return;
    MediaPresentationPolicy presentation = new MediaPresentationPolicy(video);
    String modePreference = presentation.playbackModePreferenceKey();
    PlaybackPolicy.Mode defaultMode = presentation.defaultPlaybackMode();
    PlaybackPolicy.Mode current = defaultMode;
    if (mediaPanel != null) current = mediaPanel.getMode();
    else
      try {
        current =
            PlaybackPolicy.Mode.valueOf(
                getSharedPreferences("ultra-media-library", MODE_PRIVATE)
                    .getString(modePreference, defaultMode.name()));
      } catch (IllegalArgumentException ignored) {
      }
    PlaybackPolicy.Mode[] modes = PlaybackPolicy.Mode.values();
    String[] labels = new String[modes.length];
    Runnable[] callbacks = new Runnable[modes.length];
    for (int i = 0; i < modes.length; i++) {
      PlaybackPolicy.Mode mode = modes[i];
      labels[i] = (i + 1) + ". " + presentation.modeLabel(mode) + (mode == current ? "  ✓" : "");
      callbacks[i] =
          () -> {
            if (epoch != pageEpoch) return;
            if (mediaPanel != null) mediaPanel.setMode(mode);
            else
              getSharedPreferences("ultra-media-library", MODE_PRIVATE)
                  .edit()
                  .putString(modePreference, mode.name())
                  .apply();
          };
    }
    sheet("Modo de reprodução", labels, callbacks);
  }

  private void mediaChrome(String name) {
    ttpodScreen = true;
    page.setBackground(TtpodUi.createBackground());
    title.setVisibility(View.GONE);
    ((View) left.getParent()).setVisibility(View.GONE);
    LinearLayout content = vertical();
    content.setBackgroundColor(Color.TRANSPARENT);
    body.addView(content, new FrameLayout.LayoutParams(-1, -1));
    content.addView(TtpodUi.createStatusBar(this, name), new LinearLayout.LayoutParams(-1, 34));
    FrameLayout center = new FrameLayout(this);
    content.addView(center, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout keys =
        TtpodUi.createSoftKeys(this, "Opções", "Voltar", () -> leftAction.run(), () -> rightAction.run());
    content.addView(keys, new LinearLayout.LayoutParams(-1, 28));
    left = (TextView) keys.getChildAt(0);
    right = (TextView) keys.getChildAt(1);
    body = center;
  }

  private void mediaList(
      boolean video,
      String name,
      List<DeviceServices.Row> rows,
      RowAction action,
      Runnable redraw) {
    if (video) {
      list(name, rows, action, redraw);
      return;
    }
    base(name, redraw);
    mediaChrome(name);
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setVerticalScrollBarEnabled(false);
    LinearLayout content = vertical();
    scroll.addView(content);
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    if (rows.isEmpty()) {
      TextView empty = label("Lista vazia\nOpções → Adicionar arquivo / Escanear mídia", 14, TtpodUi.MUTED);
      empty.setGravity(Gravity.CENTER);
      content.addView(empty, new LinearLayout.LayoutParams(-1, 150));
    }
    for (DeviceServices.Row row : rows) {
      TextView item = TtpodUi.row(this, row.title, 42);
      if ("default".equals(row.key)
          || "custom".equals(row.key)
          || "category".equals(row.key)
          || "recent".equals(row.key)
          || "Categorias de mídia".equals(name)) {
        item.setCompoundDrawablesWithIntrinsicBounds(TtpodUi.folderIcon(), null, null, null);
        item.setCompoundDrawablePadding(6);
      }
      item.setContentDescription(row.title + (row.detail.isEmpty() ? "" : "，" + row.detail));
      content.addView(item, new LinearLayout.LayoutParams(-1, 42));
      addChoice(item, () -> action.accept(row));
    }
    select(0);
    optionAction =
        () ->
            sheet("Opções", new String[] {"1. Abrir", "2. Voltar"}, new Runnable[] {this::accept, this::back});
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void mediaHome(boolean video) {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(
        new DeviceServices.Row(
            "Lista padrão",
            mediaLibrary.entries(video).size() + " locais" + (video ? "Vídeo" : "Áudio"),
            "default"));
    if (!video) {
      rows.add(0, new DeviceServices.Row("Reproduzindo", "Restaurar música em segundo plano e lista atual", "now-playing"));
      rows.add(1, new DeviceServices.Row("Biblioteca de música online", "Buscar músicas, artistas e letras online", "online"));
      rows.add(new DeviceServices.Row("Configurações do player", "Tamanho da fonte da letra, exibição e fonte de música", "settings"));
    }
    rows.add(new DeviceServices.Row("Lista personalizada", "Itens de reprodução favoritados por você", "custom"));
    rows.add(
        new DeviceServices.Row(
            video ? "Categorias de vídeo" : "Categorias de música", video ? "Navegar por formato de vídeo" : "Navegar por artista, álbum e formato", "category"));
    rows.add(new DeviceServices.Row("Tocados recentemente", "Últimos 50 itens locais", "recent"));
    rows.add(new DeviceServices.Row("Adicionar arquivo", "Navegar e selecionar mídia local na tela interna", "add"));
    rows.add(new DeviceServices.Row("Adicionar pasta", "Adicionar recursivamente à categoria atual, pulando duplicatas", "add-folder"));
    rows.add(new DeviceServices.Row("Escanear mídia", "Mídia do celular, diretório SD autorizado e discos emulados", "scan"));
    rows.add(new DeviceServices.Row("Explorar pasta", "Abrir mídia no gerenciador de arquivos interno", "browse"));
    rows.add(
        new DeviceServices.Row(
            video ? "Abrir TTPod" : "Abrir RealPlayer", video ? "Ir p/ player de música" : "Ir p/ player de vídeo", "switch"));
    mediaList(
        video,
        video ? "RealPlayer · Biblioteca de vídeos" : "TTPod · Música",
        rows,
        row -> {
          switch (row.key) {
            case "now-playing":
              push(this::showCurrentMusic); break;
            case "online":
              push(this::onlineMusic); break;
            case "settings":
              push(this::musicSettings); break;
            case "default":
            case "custom":
            case "recent":
              push(() -> mediaEntriesPage(video, row.key, "", ""));
              break;
            case "category":
              push(() -> mediaCategories(video));
              break;
            case "add":
              chooseMediaFiles(video);
              break;
            case "add-folder":
              chooseMediaFolder(video);
              break;
            case "scan":
              requestMediaScan(video);
              break;
            case "browse":
              push(() -> fileRoots(video ? "video/" : "audio/"));
              break;
            case "switch":
              push(() -> mediaHome(!video));
              break;
          }
        },
        () -> mediaHome(video));
    optionAction = () -> mediaLibraryOptions(video);
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void exitMusicPlayer() {
    if (mediaPanel != null && !mediaPanel.isVideoMode()) mediaPanel.destroy();
    mediaPanel = null;
    activeMediaTracks = Collections.emptyList();
    back();
  }

  private void onlineMusic() {
    base("TTPod · Biblioteca online", this::onlineMusic);
    mediaChrome("Biblioteca de música online");
    final int epoch = pageEpoch;
    onlineMusicPage = new TtpodOnlinePage(this, new TtpodOnlinePage.Host() {
      public void onPlay(MediaPlayerPanel.Track track) {
        if (epoch == pageEpoch && track != null)
          push(() -> playTracks(Collections.singletonList(track), 0));
      }
      public void onBack() { if (epoch == pageEpoch) back(); }
      public void onEditText(EditText field, Runnable complete) {
        if (epoch != pageEpoch) return;
        field.setShowSoftInputOnFocus(false);
        inputOverlay("Endereço da fonte de música", field.getText().toString(), value -> {
          if (epoch == pageEpoch) { field.setText(value.trim()); complete.run(); }
          return true;
        }, () -> {});
      }
      public void onUserOperation() {
        if (epoch == pageEpoch) playEffect(NokiaSoundEffects.Effect.CONFIRM);
      }
    });
    body.addView(onlineMusicPage, new FrameLayout.LayoutParams(-1, -1));
    TtpodOnlinePage owner = onlineMusicPage;
    EditText query = owner.getQueryField();
    query.setShowSoftInputOnFocus(false);
    query.setOnClickListener(v -> inputOverlay("Buscar música online", query.getText().toString(), value -> {
      if (epoch == pageEpoch && onlineMusicPage == owner) {
        owner.setQueryText(value);
        owner.submitSearch();
      }
      return true;
    }, () -> {}));
    acceptAction = owner::submitSearch;
    optionAction = () -> sheet("Música online", new String[] {"Buscar", "Configurações de fonte de música e letras", "Voltar"},
        new Runnable[] {owner::submitSearch, () -> push(this::musicSettings), this::back});
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void musicSettings() {
    base("TTPod · Configurações", this::musicSettings);
    mediaChrome("Configurações do player");
    View settings = TtpodSettings.createView(this, this::back);
    body.addView(settings, new FrameLayout.LayoutParams(-1, -1));
    bindMusicSettingsEditor(settings);
    foot("Voltar", this::back, "Voltar", this::back);
  }

  private boolean embeddedMusicKey(View root, String key) {
    boolean direction = "UP".equals(key) || "DOWN".equals(key)
        || "LEFT".equals(key) || "RIGHT".equals(key);
    if (!direction && !"OK".equals(key)) return false;
    ArrayList<View> controls = root.getFocusables(View.FOCUS_FORWARD);
    for (int i = controls.size() - 1; i >= 0; i--) {
      View control = controls.get(i);
      if (!control.isShown() || !control.isEnabled() || !control.isClickable()) controls.remove(i);
    }
    if (controls.isEmpty()) return true;
    View focused = root.findFocus();
    int selected = controls.indexOf(focused);
    if ("OK".equals(key)) {
      if (selected < 0) focused = controls.get(0);
      focused.performClick();
      return true;
    }
    int step = "UP".equals(key) || "LEFT".equals(key) ? -1 : 1;
    int next = selected < 0 ? (step < 0 ? controls.size() - 1 : 0)
        : (selected + step + controls.size()) % controls.size();
    View target = controls.get(next);
    for (View control : controls) if (control instanceof TextView && !(control instanceof EditText))
      ((TextView) control).setTextColor(control == target ? 0xff71e7ff : Color.WHITE);
    target.requestFocusFromTouch();
    target.requestRectangleOnScreen(new Rect(0, 0, target.getWidth(), target.getHeight()));
    return true;
  }

  private void bindMusicSettingsEditor(View root) {
    View target = root.findViewWithTag("ttpod-source-endpoint");
    if (!(target instanceof EditText)) return;
    EditText field = (EditText) target;
    field.setShowSoftInputOnFocus(false);
    int epoch = pageEpoch;
    field.setOnClickListener(v -> inputOverlay("Endereço da fonte de música", field.getText().toString(), value -> {
      if (epoch == pageEpoch) field.setText(value.trim());
      return true;
    }, () -> {}));
  }

  private void mediaLibraryOptions(boolean video) {
    final int epoch = pageEpoch;
    if (video) {
      sheet(
          "Biblioteca de vídeos RealPlayer",
          new String[] {"Abrir item selecionado", "Adicionar arquivo", "Adicionar pasta", "Escanear vídeos", "Explorar pasta de vídeos", "Modo de reprodução", "Descrição das teclas", "Sair"},
          new Runnable[] {
            this::accept,
            () -> chooseMediaFiles(true),
            () -> chooseMediaFolder(true),
            () -> requestMediaScan(true),
            () -> push(() -> fileRoots("video/")),
            () -> mediaModes(epoch, true),
            () ->
                notice(
                    "Botão da biblioteca de vídeos",
                    "Direcionais selecionam item, OK abre; tecla esq. abre opções, tecla dir. volta.\nAo reproduzir, direcionais selecionam controles, 5 pausa/continua, 2/8 volume, 4/6 vídeo ant./prox., pressione e segure para retroceder/avançar."),
            this::back
          });
      return;
    }
    sheet(
        "Opções",
        new String[] {"1. Músicas ▶", "2. Modo ▶", "3. Ferramentas ▶", "4. Sair"},
        new Runnable[] {
          () ->
              sheet(
                  "Música",
                  new String[] {"1. Abrir lista selecionada", "2. Escanear mídia", "3. Adicionar arquivo", "4. Adicionar pasta", "5. Navegar pelas pastas"},
                  new Runnable[] {
                    this::accept,
                    () -> requestMediaScan(video),
                    () -> chooseMediaFiles(video),
                    () -> chooseMediaFolder(video),
                    () -> push(() -> fileRoots(video ? "video/" : "audio/"))
                  }),
          () -> mediaModes(epoch),
          () ->
              sheet(
                  "Ferramentas",
                  new String[] {"1. Alternar Música / Vídeo", "2. Instruções de teclas"},
                  new Runnable[] {
                    () -> mediaHome(!video),
                    () ->
                        notice(
                            "Descrição das teclas", "Cima/Baixo: Selecionar item\nOK: Abrir item\nEsq/Dir: Abrir/Voltar menu\nSoftkey esq.: Opções/Selecionar\nSoftkey dir.: Voltar/Cancelar")
                  }),
          this::back
        });
  }

  private void mediaEntriesPage(boolean video, String group, String field, String value) {
    List<MediaLibrary.Entry> source =
        "custom".equals(group)
            ? mediaLibrary.custom(video)
            : "recent".equals(group) ? mediaLibrary.recent(video) : mediaLibrary.entries(video);
    ArrayList<MediaLibrary.Entry> selected = new ArrayList<>();
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (MediaLibrary.Entry entry : source) {
      if (!field.isEmpty() && !mediaCategoryValue(entry, field).equals(value)) continue;
      selected.add(entry);
      rows.add(
          new DeviceServices.Row(
              entry.title,
              entry.artist.isEmpty() ? entry.mime : entry.artist + " · " + entry.album,
              entry.key));
    }
    String heading =
        !field.isEmpty()
            ? value
            : "custom".equals(group) ? "Lista personalizada" : "recent".equals(group) ? "Tocados recentemente" : "Lista padrão";
    mediaList(
        video,
        video ? "RealPlayer · " + heading : heading,
        rows,
        row -> {
          int choice = 0;
          for (int i = 0; i < selected.size(); i++)
            if (selected.get(i).key.equals(row.key)) choice = i;
          final int start = choice;
          push(() -> playQueue(selected, start));
        },
        () -> mediaEntriesPage(video, group, field, value));
    optionAction =
        () -> {
          MediaLibrary.Entry entry = rows.isEmpty() ? null : mediaLibrary.find(rows.get(index).key);
          sheet(
              "Opções da lista",
              new String[] {
                "Reproduzir",
                entry != null && mediaLibrary.isCustom(entry.key) ? "Remover da lista personalizada" : "Adicionar à lista personalizada",
                "Remover da biblioteca de mídia",
                "Adicionar arquivo",
                "Adicionar pasta",
                "Escanear mídia"
              },
              new Runnable[] {
                this::accept,
                () -> {
                  if (entry != null) {
                    mediaLibrary.toggleCustom(entry.key);
                    mediaEntriesPage(video, group, field, value);
                  }
                },
                () -> {
                  if (entry != null) {
                    mediaLibrary.remove(entry.key);
                    mediaEntriesPage(video, group, field, value);
                  }
                },
                () -> chooseMediaFiles(video),
                () -> chooseMediaFolder(video),
                () -> requestMediaScan(video)
              });
        };
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private String mediaCategoryValue(MediaLibrary.Entry entry, String field) {
    if (field.equals("artist")) return entry.artist.isEmpty() ? "Artista não informado" : entry.artist;
    if (field.equals("album")) return entry.album.isEmpty() ? "Álbum não informado" : entry.album;
    return entry.mime;
  }

  private void mediaCategories(boolean video) {
    List<DeviceServices.Row> rows = new ArrayList<>();
    if (!video) {
      rows.add(new DeviceServices.Row("Artista", "Artista nas marcas da tag do arquivo", "artist"));
      rows.add(new DeviceServices.Row("Álbum", "Álbum nas marcas da tag do arquivo", "album"));
    }
    rows.add(new DeviceServices.Row("Formato", video ? "Tipo de arquivo de vídeo" : "Tipo de arquivo de áudio", "format"));
    mediaList(
        video,
        video ? "RealPlayer · Categorias de vídeo" : "Categorias de mídia",
        rows,
        row -> push(() -> mediaCategoryGroups(video, row.key)),
        () -> mediaCategories(video));
  }

  private void mediaCategoryGroups(boolean video, String field) {
    LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
    for (MediaLibrary.Entry entry : mediaLibrary.entries(video)) {
      String key = mediaCategoryValue(entry, field);
      counts.put(key, counts.containsKey(key) ? counts.get(key) + 1 : 1);
    }
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (Map.Entry<String, Integer> count : counts.entrySet())
      rows.add(new DeviceServices.Row(count.getKey(), count.getValue() + " itens", count.getKey()));
    mediaList(
        video,
        video ? "RealPlayer · Formatos de vídeo" : "Categorias de mídia",
        rows,
        row -> push(() -> mediaEntriesPage(video, "default", field, row.key)),
        () -> mediaCategoryGroups(video, field));
  }

  private void chooseMediaFiles(boolean video) {
    chooseMediaSource(video, false);
  }

  private void chooseMediaFolder(boolean video) {
    chooseMediaSource(video, true);
  }

  private void chooseMediaSource(boolean video, boolean folder) {
    dismissOverlay();
    final int epoch = pageEpoch;
    ArrayList<MediaImportPicker.Root> roots = new ArrayList<>();
    roots.add(new MediaImportPicker.Root("Arquivos do celular · Diretório do aplicativo",
        device.defaultFilesDirectory().getAbsolutePath(), false));
    try {
      roots.add(new MediaImportPicker.Root("F: Memória do telefone",
          PhoneStorage.primaryRoot().getAbsolutePath(), true));
    } catch (IOException | SecurityException ignored) {
    }
    for (EkaRuntime.Drive drive : eka.driveRoots())
      roots.add(new MediaImportPicker.Root(drive.letter + ": " + drive.label,
          drive.root.getAbsolutePath(), false));
    for (DeviceServices.Row row : device.documentRoots())
      roots.add(new MediaImportPicker.Root(row.title + " · Diretório autorizado", row.key, false));
    MediaImportPicker picker = new MediaImportPicker(this, device, mediaLibrary, worker, handler,
        new MediaImportPicker.Host() {
          @Override
          public boolean isCurrent() {
            return powered && epoch == pageEpoch;
          }

          @Override
          public void show(String heading, String path, String[] labels, Runnable[] actions,
              Runnable backAction, Runnable dismissed) {
            if (!isCurrent()) return;
            // Replacing our own sheet is navigation; external dismissal invalidates this picker.
            overlayCancel = null;
            sheetContent(heading, path, labels, actions);
            overlayMenuBack = backAction;
            overlayCancel = dismissed;
          }

          @Override
          public void close() {
            if (isCurrent()) dismissOverlay();
          }
        }, roots, video, folder);
    picker.open();
  }

  private void requestMediaScan(boolean video) {
    pendingMediaVideo = video;
    String permission =
        Build.VERSION.SDK_INT >= 33
            ? (video ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_MEDIA_AUDIO)
            : Manifest.permission.READ_EXTERNAL_STORAGE;
    if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[] {permission}, MEDIA_PERMISSION);
    else scanMedia(video);
  }

  private void scanMedia(boolean video) {
    base(video ? "RealPlayer · Escanear vídeos" : "Escanear mídia", () -> mediaHome(video));
    if (!video) mediaChrome("Escanear músicas");
    foot("Escaneando", () -> {}, "Voltar", this::back);
    TextView progress =
        label(video ? "Escaneando vídeos locais autorizados…" : "Escaneando músicas locais autorizadas…", 21, video ? fg : TtpodUi.FG);
    progress.setGravity(Gravity.CENTER);
    progress.setPadding(12, 8, 12, 8);
    body.addView(progress, new FrameLayout.LayoutParams(-1, -1));
    int epoch = pageEpoch;
    ArrayList<File> roots = new ArrayList<>();
    roots.add(device.defaultFilesDirectory());
    for (EkaRuntime.Drive drive : eka.driveRoots())
      if (Character.toUpperCase(drive.letter) != 'Z') roots.add(drive.root);
    ArrayList<Uri> trees = new ArrayList<>();
    for (UriPermission grant : getContentResolver().getPersistedUriPermissions()) {
      if (!grant.isReadPermission()) continue;
      try {
        DocumentsContract.getTreeDocumentId(grant.getUri());
        trees.add(grant.getUri());
      } catch (IllegalArgumentException ignored) {
        // A persisted single-file grant is not a directory tree (including on API 23).
      }
    }
    worker.execute(
        () -> {
          mediaLibrary.scan(
              video,
              roots,
              trees,
              (path, files, directories) ->
                  handler.post(
                      () -> {
                        if (epoch == pageEpoch)
                          progress.setText(
                              "Aguarde, escaneando arquivos...\n\n"
                                  + shorten(path, 40)
                                  + "\n\nArquivos verificados:"
                                  + files
                                  + "\nDiretórios verificados:"
                                  + directories);
                      }));
          handler.post(
              () -> deliverPageResult(epoch, () -> {
                mediaHome(video);
                notice(
                    "Escanear concluído",
                    "Biblioteca de mídia atual: "
                        + mediaLibrary.entries(video).size()
                        + " itens.\nLê apenas o dispositivo e diretórios autorizados; adicione outras mídias via “Adicionar arquivo” ou “Adicionar pasta”.");
              }));
        });
    foot("Aguarde", () -> {}, "Voltar", this::back);
  }

  private void cameraPage() {
    if (resumeRetainedShellResource("camera")) return;
    base("Câmera", this::cameraPage);
    if (!require("Câmera", Manifest.permission.CAMERA)) return;
    final int epoch = pageEpoch;
    camera =
        new CameraPanel(
            this,
            device.defaultFilesDirectory(),
            new CameraPanel.Listener() {
              public void saved(File f) {
                deliverPageResult(epoch, () -> {
                  shell.flash();
                  notice("Foto salva", f.getName() + "\nPode ser visualizado na Galeria da tela interna / Arquivos.");
                });
              }

              public void error(String m) {
                deliverPageResult(epoch, () -> notice("Câmera", m));
              }
            });
    body.addView(camera, new FrameLayout.LayoutParams(-1, -1));
    updateBackdropPlayback();
    camera.setDisplayRotation(lcdRotation);
    optionAction =
        () -> {
          if (camera != null) camera.showOptions();
        };
    acceptAction =
        () -> {
          if (camera != null) camera.capture();
        };
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void contacts() {
    List<DeviceServices.Row> rows = device.contacts("");
    list("Contatos", rows, row -> push(() -> contact(row)), this::contacts);
    final int epoch = pageEpoch;
    for (int i = 0; i < rows.size() && i < choices.size(); i++) {
      DeviceServices.Row row = rows.get(i);
      TextView item = (TextView) choices.get(i);
      setRowAvatar(item, contactPlaceholder(row.title));
      if (!row.photoUri.isEmpty()) loadContactAvatar(row, epoch, item, null);
    }
    foot(
        "Opções",
        () ->
            sheet(
                "Contatos",
                new String[] {"Abrir", "Novo contato", "Autorizar leitura"},
                new Runnable[] {
                  this::accept,
                  () -> contactForm(),
                  () -> require("Contatos", Manifest.permission.READ_CONTACTS)
                }),
        "Voltar",
        this::back);
    if (!device.hasPermission(Manifest.permission.READ_CONTACTS))
      require("Contatos", Manifest.permission.READ_CONTACTS);
  }

  private void contact(DeviceServices.Row row) {
    base(row.title, () -> contact(row));
    LinearLayout details = form();
    details.setGravity(Gravity.CENTER_HORIZONTAL);
    ImageView photo = new ImageView(this);
    photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    photo.setImageBitmap(contactPlaceholder(row.title));
    photo.setContentDescription(row.title + "Avatar de ");
    details.addView(photo, new LinearLayout.LayoutParams(88, 88));
    TextView text = label(row.title + "\n\n" + row.detail, 25, fg);
    text.setGravity(Gravity.CENTER);
    details.addView(text, new LinearLayout.LayoutParams(-1, 140));
    if (!row.photoUri.isEmpty()) loadContactAvatar(row, pageEpoch, null, photo);
    foot(
        "Opções",
        () ->
            sheet(
                "Contatos",
                new String[] {"Fazer chamada de voz", "Nova mensagem"},
                new Runnable[] {
                  () -> {
                    dial = row.key;
                    push(this::dialer);
                  },
                  () -> startCompose(row.key)
                }),
        "Voltar",
        this::back);
  }

  private void contactForm() {
    push(this::contactEditor);
  }

  private void contactEditor() {
    base("Novo contato", this::contactEditor);
    if (!require("Contatos", Manifest.permission.WRITE_CONTACTS)) return;
    LinearLayout form = form();
    EditText name = field(form, "Nome", "", false, 56);
    EditText number = field(form, "Número de telefone", "", true, 56);
    innerKeyboard(form, name, false);
    foot(
        "Salvar",
        () -> {
          if (!require("Contatos", Manifest.permission.WRITE_CONTACTS)) return;
          device.addContact(name.getText().toString(), number.getText().toString());
        },
        "Voltar",
        this::back);
  }

  private void messages() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Escrever nova mensagem", "Editar SMS e salvar rascunho", "new"));
    rows.add(new DeviceServices.Row("Caixa de entrada", "Mensagens recebidas", "folder:1"));
    rows.add(new DeviceServices.Row("Enviado", "Mensagens enviadas", "folder:2"));
    rows.add(new DeviceServices.Row("Caixa de saída", "Mensagens pendentes, com falha ou na fila", "folder:4"));
    rows.add(new DeviceServices.Row("Rascunhos", "Rascunhos de mensagens salvos localmente", "drafts"));
    rows.add(new DeviceServices.Row("Sessão", "Ver histórico de SMS por contato", "threads"));
    list(
        "Mensagens",
        rows,
        row -> {
          if (row.key.equals("new")) {
            startCompose("");
          } else if (row.key.equals("drafts")) push(this::drafts);
          else if (row.key.equals("threads")) push(this::messageThreads);
          else if (row.key.startsWith("folder:"))
            push(() -> smsFolder(Integer.parseInt(row.key.substring("folder:".length()))));
        },
        this::messages);
    foot(
        "Abrir",
        this::accept,
        "Opções",
        () ->
            sheet(
                "Mensagens",
                new String[] {"Abrir", "Caixa de entrada autorizada", "Atualizar", "Voltar"},
                new Runnable[] {
                  this::accept, () -> require("Mensagens", Manifest.permission.READ_SMS), this::messages,
                  this::back
                }));
  }

  private void messageThreads() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>(device.smsThreads());
    list(
        "Sessão",
        rows,
        row -> push(() -> conversation(row.key)),
        this::messageThreads);
  }

  private void smsFolder(int type) {
    List<DeviceServices.Row> rows;
    try {
      rows = device.smsFolder(type);
    } catch (IllegalArgumentException unsupported) {
      notice("Mensagens", "Pasta de SMS não suportada.");
      return;
    }
    list(
        "Mensagens · " + (type == 1 ? "Caixa de entrada" : type == 2 ? "Enviado" : "Caixa de saída"),
        rows,
        row -> notice(row.title, row.detail),
        () -> smsFolder(type));
  }

  private void conversation(String address) {
    List<DeviceServices.Row> rows = device.smsMessages(address);
    list(address, rows, row -> notice(row.title, row.detail), () -> conversation(address));
    foot(
        "Responder",
        () -> startCompose(address),
        "Voltar",
        this::back);
  }

  private JSONArray stored(String key) {
    try {
      return new JSONArray(getPreferences(0).getString(key, "[]"));
    } catch (JSONException e) {
      return new JSONArray();
    }
  }

  private void store(String key, JSONArray data) {
    getPreferences(0).edit().putString(key, data.toString()).apply();
  }

  private void startCompose(String address) {
    messageAddress = address == null ? "" : address;
    editingDraftIndex = -1;
    getPreferences(0).edit().remove("composeText").apply();
    push(this::compose);
  }

  private void compose() {
    base("Escrever nova mensagem", this::compose);
    LinearLayout form = form();
    EditText number = field(form, "Destinatário", messageAddress, true, 45);
    EditText content = field(form, "Corpo do texto", getPreferences(0).getString("composeText", ""), false, 88);
    number.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

          public void onTextChanged(CharSequence s, int st, int b, int c) {
            messageAddress = s.toString();
          }

          public void afterTextChanged(Editable e) {}
        });
    content.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int c, int a) {}

          public void onTextChanged(CharSequence s, int st, int b, int c) {
            getPreferences(0).edit().putString("composeText", s.toString()).apply();
          }

          public void afterTextChanged(Editable e) {}
        });
    innerKeyboard(form, content, false);
    foot(
        "Opções",
        () ->
            sheet(
                "Mensagens",
                new String[] {"Enviar SMS", "Salvar rascunho", "Limpar texto principal"},
                new Runnable[] {
                  () ->
                      sheetContent(
                          "Confirmar envio",
                          "Destinatário:" + number.getText() + "\nMensagens SMS podem gerar custos de operadora.",
                          new String[] {"Confirmar envio", "Cancelar"},
                          new Runnable[] {
                            () ->
                                device.sendSms(
                                    number.getText().toString(), content.getText().toString()),
                            () -> {}
                          }),
                  () -> {
                    JSONArray drafts = stored("drafts");
                    JSONObject draft = new JSONObject();
                    try {
                      draft.put("to", number.getText().toString());
                      draft.put("body", content.getText().toString());
                      if (editingDraftIndex >= 0 && editingDraftIndex < drafts.length())
                        drafts.put(editingDraftIndex, draft);
                      else {
                        drafts.put(draft);
                        editingDraftIndex = drafts.length() - 1;
                      }
                      store("drafts", drafts);
                      notice("Rascunho", "Salvo em Rascunhos.");
                    } catch (JSONException ignored) {
                    }
                  },
                  () -> content.setText("")
                }),
        "Voltar",
        this::back);
  }

  private void drafts() {
    JSONArray data = stored("drafts");
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (int i = 0; i < data.length(); i++) {
      JSONObject d = data.optJSONObject(i);
      if (d != null)
        rows.add(new DeviceServices.Row(d.optString("to", "Número não informado"), d.optString("body"), "" + i));
    }
    list(
        "Rascunhos",
        rows,
        row -> openDraft(Integer.parseInt(row.key)),
        this::drafts);
    foot(
        "Abrir",
        () -> {
          if (index >= 0 && index < rows.size()) openDraft(Integer.parseInt(rows.get(index).key));
        },
        "Opções",
        () -> {
          if (index < 0 || index >= rows.size()) {
            notice("Rascunhos", "Selecione um rascunho primeiro.");
            return;
          }
          final int selectedIndex = Integer.parseInt(rows.get(index).key);
          sheet(
              "Rascunhos",
              new String[] {"Abrir", "Excluir", "Voltar"},
              new Runnable[] {
                () -> openDraft(selectedIndex),
                () ->
                    sheetContent(
                        "Excluir rascunho",
                        "Confirmar exclusão do rascunho selecionado?",
                        new String[] {"Excluir", "Cancelar"},
                        new Runnable[] {
                          () -> {
                            JSONArray current = stored("drafts"), updated = new JSONArray();
                            for (int i = 0; i < current.length(); i++)
                              if (i != selectedIndex) updated.put(current.opt(i));
                            store("drafts", updated);
                            drafts();
                          },
                          () -> {}
                        }),
                () -> {}
              });
        });
  }

  private void openDraft(int draftIndex) {
    JSONObject draft = stored("drafts").optJSONObject(draftIndex);
    if (draft == null) {
      notice("Rascunhos", "Este rascunho não existe mais.");
      drafts();
      return;
    }
    editingDraftIndex = draftIndex;
    messageAddress = draft.optString("to", "");
    getPreferences(0).edit().putString("composeText", draft.optString("body", "")).apply();
    push(this::compose);
  }

  private void notes() {
    JSONArray data = stored("notes");
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("+ Nova nota", "", "new"));
    for (int i = 0; i < data.length(); i++)
      rows.add(
          new DeviceServices.Row(
              shorten(data.optString(i).replace('\n', ' '), 28), "", String.valueOf(i)));
    list(
        "Notas",
        rows,
        row -> push(() -> note(row.key.equals("new") ? -1 : Integer.parseInt(row.key))),
        this::notes);
  }

  private void note(int n) {
    base("Notas", () -> note(n));
    LinearLayout form = form();
    EditText edit = field(form, "Conteúdo", n < 0 ? "" : stored("notes").optString(n), false, 142);
    innerKeyboard(form, edit, false);
    foot(
        "Opções",
        () ->
            sheet(
                "Notas",
                new String[] {"Salvar", "Excluir"},
                new Runnable[] {
                  () -> {
                    JSONArray data = stored("notes");
                    try {
                      if (n < 0) data.put(edit.getText().toString());
                      else data.put(n, edit.getText().toString());
                      store("notes", data);
                      back();
                    } catch (JSONException ignored) {
                    }
                  },
                  () ->
                      sheetContent(
                          "Excluir nota",
                          "Confirmar exclusão desta nota?",
                          new String[] {"Excluir", "Cancelar"},
                          new Runnable[] {
                            () -> {
                              JSONArray source = stored("notes"), data = new JSONArray();
                              for (int i = 0; i < source.length(); i++)
                                if (i != n) data.put(source.opt(i));
                              store("notes", data);
                              back();
                            },
                            () -> {}
                          })
                }),
        "Voltar",
        this::back);
  }

  private void calculator() {
    base("Calculadora", this::calculator);
    LinearLayout form = form();
    EditText e = field(form, "Expressão", "", false, 70);
    TextView result = label("", 24, fg);
    form.addView(result, new LinearLayout.LayoutParams(-1, 40));
    innerKeyboard(form, e, true);
    Runnable calculate =
        () -> {
          try {
            double value = AndroidBridge.Expression.evaluate(e.getText().toString());
            String formatted = calculatorFormat(value);
            result.setText("= " + formatted);
            getPreferences(0).edit().putString("calculator-last-result", formatted).apply();
          } catch (IllegalArgumentException ex) {
            notice("Calculadora", ex.getMessage());
          }
        };
    Runnable options =
        () -> sheet(
            "Opções da calculadora",
            new String[] {"Resultado anterior", "Armazenamento", "Extrair", "Limpar armazenamento", "Limpar tela", "Raiz quadrada", "Voltar"},
            new Runnable[] {
              () -> {
                String previous = getPreferences(0).getString("calculator-last-result", "");
                if (previous.isEmpty()) notice("Calculadora", "Nenhum resultado anterior.");
                else e.append(previous);
              },
              () -> {
                try {
                  String value = calculatorFormat(AndroidBridge.Expression.evaluate(e.getText().toString()));
                  getPreferences(0).edit().putString("calculator-memory", value).apply();
                  result.setText("M = " + value);
                } catch (IllegalArgumentException ex) {
                  notice("Calculadora", ex.getMessage());
                }
              },
              () -> {
                String value = getPreferences(0).getString("calculator-memory", "");
                if (value.isEmpty()) notice("Calculadora", "Não há valor na memória.");
                else e.append(value);
              },
              () -> {
                getPreferences(0).edit().remove("calculator-memory").apply();
                notice("Calculadora", "Memória limpa.");
              },
              () -> {
                e.setText("");
                result.setText("");
              },
              () -> {
                try {
                  double value = AndroidBridge.Expression.evaluate(e.getText().toString());
                  if (value < 0) throw new IllegalArgumentException("Não é possível calcular a raiz quadrada de um número negativo.");
                  String root = calculatorFormat(Math.sqrt(value));
                  e.setText(root);
                  result.setText("√ = " + root);
                  getPreferences(0).edit().putString("calculator-last-result", root).apply();
                } catch (IllegalArgumentException ex) {
                  notice("Calculadora", ex.getMessage());
                }
              },
              this::back
            });
    acceptAction = calculate;
    foot("Calcular", calculate, "Opções", options);
  }

  private String calculatorFormat(double value) {
    if (Double.isNaN(value) || Double.isInfinite(value)) return Double.toString(value);
    return new java.math.BigDecimal(Double.toString(value)).stripTrailingZeros().toPlainString();
  }

  private JSONArray events() {
    return stored("events");
  }

  private final class CalendarDayView extends View {
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String day = "", lunar = "";
    private boolean today;

    CalendarDayView() {
      super(MainActivity.this);
      setSoundEffectsEnabled(false);
    }

    void setDate(int value, String label) {
      day = Integer.toString(value);
      lunar = label;
      invalidate();
    }

    @Override
    protected void drawableStateChanged() {
      super.drawableStateChanged();
      invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      textPaint.setColor(isSelected() ? ink : fg);
      textPaint.setTypeface(
          Typeface.create(
              ThemeTypography.load(MainActivity.this, themeFont),
              today ? Typeface.BOLD : Typeface.NORMAL));
      drawLine(canvas, day, 19, 0, getHeight() * .60f);
      drawLine(canvas, lunar, 11, getHeight() * .60f, getHeight());
    }

    private void drawLine(Canvas canvas, String text, float requested, float top, float bottom) {
      if (text.isEmpty()) return;
      textPaint.setTextSize(requested);
      Paint.FontMetrics metrics = textPaint.getFontMetrics();
      float size =
          LcdTextPolicy.fit(
              requested,
              textPaint.measureText(text),
              metrics.bottom - metrics.top,
              Math.max(1, getWidth() - 4),
              Math.max(1, bottom - top - 1));
      textPaint.setTextSize(size);
      metrics = textPaint.getFontMetrics();
      canvas.drawText(
          text,
          (getWidth() - textPaint.measureText(text)) / 2,
          (top + bottom - metrics.top - metrics.bottom) / 2,
          textPaint);
    }
  }

  private void calendarPage(int offset) {
    Calendar selected = Calendar.getInstance();
    selected.add(Calendar.MONTH, offset);
    calendarPage(selected);
  }

  private void calendarPage(Calendar selection) {
    final Calendar selected = (Calendar) selection.clone();
    base("Calendário", () -> calendarPage(selected));
    Calendar cal = (Calendar) selected.clone();
    LinearLayout content = vertical();
    body.addView(content, new FrameLayout.LayoutParams(-1, -1));
    TextView month =
        label(new SimpleDateFormat("MM/yyyy", Locale.CHINA).format(cal.getTime()), 25, fg);
    month.setGravity(Gravity.CENTER);
    content.addView(month, new LinearLayout.LayoutParams(-1, 30));
    String[] names = {"1", "2", "3", "4", "5", "6", "Dom"};
    LinearLayout days = new LinearLayout(this);
    for (String name : names) {
      TextView d = label(name, 19, fg);
      d.setGravity(Gravity.CENTER);
      days.addView(d, new LinearLayout.LayoutParams(0, 24, 1));
    }
    content.addView(days);
    Calendar today = Calendar.getInstance();
    cal.set(Calendar.DAY_OF_MONTH, 1);
    calendarMonth = (Calendar) cal.clone();
    int first = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    int max = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
    LinearLayout calendarGrid = vertical();
    content.addView(calendarGrid, new LinearLayout.LayoutParams(-1, 0, 1));
    for (int r = 0; r < 6; r++) {
      LinearLayout row = new LinearLayout(this);
      calendarGrid.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
      for (int col = 0; col < 7; col++) {
        int day = r * 7 + col - first + 1;
        CalendarDayView v = new CalendarDayView();
        row.addView(v, new LinearLayout.LayoutParams(0, -1, 1));
        if (day >= 1 && day <= max) {
          Calendar date = (Calendar) cal.clone();
          date.set(Calendar.DAY_OF_MONTH, day);
          v.setDate(day, lunarShort(date));
          String value = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(date.getTime());
          if (CalendarNavigation.monthOffset(today, date) == 0
              && day == today.get(Calendar.DAY_OF_MONTH)) {
            v.today = true;
            v.setContentDescription(value + "，" + lunarFull(date) + ", hoje");
          } else v.setContentDescription(value + "，" + lunarFull(date));
          addChoice(
              v,
              () -> {
                selected.setTimeInMillis(date.getTimeInMillis());
                eventEditor(value);
              });
        }
      }
    }
    calendarLunarLabel = label(lunarFull(selected), 15, fg);
    calendarLunarLabel.setGravity(Gravity.CENTER);
    calendarLunarLabel.setSingleLine(true);
    calendarLunarLabel.setEllipsize(TextUtils.TruncateAt.END);
    content.addView(calendarLunarLabel, new LinearLayout.LayoutParams(-1, 24));
    select(selected.get(Calendar.DAY_OF_MONTH) - 1);
    pageDirection =
        direction -> {
          // Touch/Android focus may have selected a different date since this page was built.
          Calendar date = (Calendar) selected.clone();
          date.set(Calendar.DAY_OF_MONTH, index + 1);
          calendarPage(CalendarNavigation.move(date, direction));
          playEffect(NokiaSoundEffects.Effect.MOVE);
        };
    TextView hint = label("Navegação 4 direções p/ data · Confirmar p/ criar · Agenda " + events().length() + " itens", 14, fg);
    hint.setGravity(Gravity.CENTER);
    content.addView(hint, new LinearLayout.LayoutParams(-1, 20));
    foot(
        "Opções",
        () -> {
          Calendar date = (Calendar) selected.clone();
          date.set(Calendar.DAY_OF_MONTH, index + 1);
          selected.setTimeInMillis(date.getTimeInMillis());
          sheet(
              "Calendário",
              new String[] {"Mês anterior", "Próximo mês", "Novo compromisso na data", "Lista de compromissos", "Voltar para hoje"},
              new Runnable[] {
                () -> calendarPage(CalendarNavigation.changeMonth(date, -1)),
                () -> calendarPage(CalendarNavigation.changeMonth(date, 1)),
                () ->
                    eventEditor(
                        new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(date.getTime())),
                () -> push(this::eventList),
                () -> calendarPage(0)
              });
        },
        "Voltar",
        this::back);
  }

  private void eventEditor(String day) {
    push(() -> buildEventEditor(day));
  }

  private void buildEventEditor(String day) {
    base("Novo compromisso", () -> buildEventEditor(day));
    LinearLayout form = form();
    EditText date = field(form, "Data aaaa-MM-dd", day, false, 46);
    EditText subject = field(form, "Conteúdo do compromisso", "", false, 90);
    innerKeyboard(form, subject, false);
    foot(
        "Salvar",
        () -> {
          JSONArray data = events();
          data.put(date.getText() + "  " + subject.getText());
          store("events", data);
          back();
        },
        "Voltar",
        this::back);
  }

  private void eventList() {
    JSONArray data = events();
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (int i = 0; i < data.length(); i++)
      rows.add(new DeviceServices.Row(data.optString(i), "", "" + i));
    list("Agenda local", rows, row -> notice("Agenda", row.title), this::eventList);
  }

  private void clock() {
    base("Relógio", this::clock);
    TextView clock = label("", 43, fg);
    clock.setGravity(Gravity.CENTER);
    body.addView(clock, new FrameLayout.LayoutParams(-1, -1));
    acceptAction = () -> push(this::alarms);
    int epoch = pageEpoch;
    Runnable tick =
        new Runnable() {
          public void run() {
            if (epoch != pageEpoch) return;
            clock.setText(
                new SimpleDateFormat("HH:mm:ss\nyyyy/MM/dd", Locale.CHINA).format(new Date()));
            handler.postDelayed(this, 1000);
          }
        };
    handler.post(tick);
    foot("Alarme", () -> push(this::alarms), "Voltar", this::back);
  }

  private void alarms() {
    JSONArray data = stored("alarms");
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("+ Novo alarme", "A política de economia de bateria do Android pode atrasar o alarme", "new"));
    for (int i = 0; i < data.length(); i++)
      rows.add(new DeviceServices.Row(data.optString(i), "Clique em Cancelar", "" + i));
    list(
        "Alarme",
        rows,
        row -> {
          if (row.key.equals("new")) push(this::alarmEditor);
          else {
            int id = Integer.parseInt(row.key);
            sheetContent(
                "Cancelar alarme",
                row.title,
                new String[] {"Cancelar este alarme", "Voltar"},
                new Runnable[] {
                  () -> {
                    AlarmManager manager = (AlarmManager) getSystemService(ALARM_SERVICE);
                    manager.cancel(
                        PendingIntent.getBroadcast(
                            this,
                            id,
                            new Intent(this, AlarmReceiver.class).setAction("alarm." + id),
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
                    JSONArray copy = new JSONArray();
                    for (int i = 0; i < data.length(); i++) copy.put(i == id ? "Cancelado" : data.opt(i));
                    store("alarms", copy);
                    alarms();
                  },
                  () -> {}
                });
          }
        },
        this::alarms);
  }

  private void alarmEditor() {
    base("Novo alarme", this::alarmEditor);
    LinearLayout form = form();
    EditText time = field(form, "Hora HH:mm", "07:00", false, 58);
    innerKeyboard(form, time, true);
    foot(
        "Salvar",
        () -> {
          try {
            String[] parts = time.getText().toString().split(":");
            int h = Integer.parseInt(parts[0]), m = Integer.parseInt(parts[1]);
            if (h < 0 || h > 23 || m < 0 || m > 59) throw new IllegalArgumentException();
            Calendar at = Calendar.getInstance();
            at.set(Calendar.HOUR_OF_DAY, h);
            at.set(Calendar.MINUTE, m);
            at.set(Calendar.SECOND, 0);
            if (at.getTimeInMillis() <= System.currentTimeMillis()) at.add(Calendar.DAY_OF_YEAR, 1);
            JSONArray data = stored("alarms");
            int id = data.length();
            data.put(new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(at.getTime()));
            store("alarms", data);
            PendingIntent pi =
                PendingIntent.getBroadcast(
                    this,
                    id,
                    new Intent(this, AlarmReceiver.class).setAction("alarm." + id),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            ((AlarmManager) getSystemService(ALARM_SERVICE))
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), pi);
            notice("Alarme definido", "Será notificado pelo Android no horário especificado; o modo de economia pode adiar. Permita notificações para mostrar a entrada do alarme.");
            if (Build.VERSION.SDK_INT >= 33)
              device.requestPermissions(Manifest.permission.POST_NOTIFICATIONS);
          } catch (Exception e) {
            notice("Erro de horário", "Digite de 00:00 a 23:59.");
          }
        },
        "Voltar",
        this::back);
  }

  private void recordPage() {
    if (resumeRetainedShellResource("recorder")) return;
    base("Gravador", this::recordPage);
    TextView state = label("●\n\nOK Inicia gravação\nGravação salva nos arquivos do celular", 26, fg);
    state.setGravity(Gravity.CENTER);
    body.addView(state, new FrameLayout.LayoutParams(-1, -1));
    acceptAction =
        () -> {
          if (recorder != null) {
            stopRecording();
            state.setText("Gravação salva\nPode ser aberta no player da tela interna");
            left.setText("Iniciar");
            return;
          }
          if (!require("Gravador", Manifest.permission.RECORD_AUDIO)) return;
          try {
            File file =
                new File(
                    device.defaultFilesDirectory(), "REC_" + System.currentTimeMillis() + ".m4a");
            recorder = new MediaRecorder();
            updateBackdropPlayback();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setOutputFile(file.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            state.setText("● Gravando\n\nOK Para\nSalva auto ao sair da página");
            left.setText("Parar");
          } catch (Exception e) {
            if (recorder != null) {
              recorder.release();
              recorder = null;
            }
            notice("Falha na gravação", String.valueOf(e.getMessage()));
          }
        };
    foot("Iniciar", acceptAction, "Voltar", this::back);
  }

  private void stopRecording() {
    if (recorder == null) return;
    try {
      recorder.stop();
    } catch (RuntimeException ignored) {
    }
    recorder.release();
    recorder = null;
    updateBackdropPlayback();
  }

  private LinearLayout form() {
    LinearLayout form = vertical();
    form.setPadding(8, 3, 8, 2);
    body.addView(form, new FrameLayout.LayoutParams(-1, -1));
    return form;
  }

  private EditText field(
      LinearLayout parent, String hint, String initial, boolean numeric, int height) {
    EditText edit = new EditText(this);
    edit.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21);
    edit.setTypeface(ThemeTypography.load(this, themeFont));
    TtpodSettings.styleInput(edit);
    edit.setPadding(6, 3, 6, 3);
    edit.setHint(hint);
    edit.setText(initial);
    edit.setShowSoftInputOnFocus(false);
    edit.setInputType(
        numeric
            ? android.text.InputType.TYPE_CLASS_PHONE
            : android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    edit.setSingleLine(numeric || height < 65);
    edit.setSelectAllOnFocus(false);
    edit.setFilters(new InputFilter[] {new InputFilter.LengthFilter(65536)});
    edit.setLongClickable(false);
    edit.setCustomSelectionActionModeCallback(blockTextMenu);
    edit.setCustomInsertionActionModeCallback(blockTextMenu);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, height);
    lp.bottomMargin = 4;
    parent.addView(edit, lp);
    formFields.add(edit);
    edit.setOnFocusChangeListener(
        (v, focus) -> {
          if (focus) {
            boolean changedField = editing != edit;
            editing = edit;
            if (changedField) {
              pinyin = null;
              lastDigit = "";
               int inputClass = edit.getInputType() & android.text.InputType.TYPE_MASK_CLASS;
               inputMode = inputClass == android.text.InputType.TYPE_CLASS_PHONE
                   || inputClass == android.text.InputType.TYPE_CLASS_NUMBER ? "123" : "abc";
              if (keyboard != null) renderKeyboard(calculatorKeyboard);
            }
            selectFormControl(edit);
          }
        });
    edit.setOnClickListener(
        v -> {
          editing = edit;
          selectFormControl(edit);
          hideSystemKeyboard();
        });
    return edit;
  }

  private final ActionMode.Callback blockTextMenu =
      new ActionMode.Callback() {
        public boolean onCreateActionMode(ActionMode mode, android.view.Menu menu) {
          return false;
        }

        public boolean onPrepareActionMode(ActionMode mode, android.view.Menu menu) {
          return false;
        }

        public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
          return false;
        }

        public void onDestroyActionMode(ActionMode mode) {}
      };

  private void hideSystemKeyboard() {
    ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(lcd.getWindowToken(), 0);
  }

  private void preloadPinyinDictionary() {
    if (pinyinDictionary != null || pinyinLoading || imageWorker.isShutdown()) return;
    pinyinLoading = true;
    imageWorker.execute(() -> {
      OfflinePinyinEngine.Dictionary loaded = null;
      String error = "";
      try (InputStream input = getAssets().open(OfflinePinyinEngine.ASSET)) {
        loaded = OfflinePinyinEngine.load(input);
      } catch (IOException failure) {
        error = failure.getMessage();
      }
      final OfflinePinyinEngine.Dictionary result = loaded;
      final String problem = error;
      handler.post(() -> {
        pinyinLoading = false;
        pinyinDictionary = result;
        pinyinError = problem;
        if (!isDestroyed() && keyboard != null && "中文".equals(inputMode))
          renderKeyboard(calculatorKeyboard);
      });
    });
  }

  private boolean ensurePinyinEngine() {
    if (pinyin != null) return true;
    if (pinyinDictionary == null) { preloadPinyinDictionary(); return false; }
    pinyin = new OfflinePinyinEngine(pinyinDictionary);
    pinyin.setPageSize(4);
    return true;
  }

  private boolean hasPendingPinyin() { return pinyin != null && pinyin.hasComposition(); }

  private boolean readyToSubmitText() {
    if (!hasPendingPinyin()) return true;
    Toast.makeText(this, "Selecione o caractere chinês candidato ou use o backspace para apagar o pinyin", Toast.LENGTH_SHORT).show();
    return false;
  }

  private void choosePinyinCandidate(int index) {
    if (!ensurePinyinEngine() || editing == null) return;
    List<OfflinePinyinEngine.Candidate> candidates = pinyin.candidates();
    if (index < 0 || index >= candidates.size()) return;
    String text = candidates.get(index).text;
    // Test the actual field filters before consuming the composing syllables.
    int length = editing.getText().length();
    int start = Math.min(length, Math.max(0, Math.min(editing.getSelectionStart(), editing.getSelectionEnd())));
    int end = Math.min(length, Math.max(start, Math.max(editing.getSelectionStart(), editing.getSelectionEnd())));
    CharSequence accepted = text;
    for (InputFilter filter : editing.getFilters()) {
      CharSequence filtered = filter.filter(accepted, 0, accepted.length(), editing.getText(), start, end);
      if (filtered != null) accepted = filtered;
    }
    if (!text.contentEquals(accepted)) {
      Toast.makeText(this, "O formato ou limite de comprimento deste campo não permite inserir este candidato", Toast.LENGTH_SHORT).show();
      return;
    }
    pinyin.select(index);
    insert(text);
    lastDigit = "";
    renderKeyboard(calculatorKeyboard);
  }

  private void keyboardText(String text) {
    lastDigit = "";
    if ("中文".equals(inputMode)) {
      if (!ensurePinyinEngine()) return;
      if (text.matches("[a-zA-Z']")) {
        pinyin.append(text);
        renderKeyboard(calculatorKeyboard);
        return;
      }
      if (hasPendingPinyin()) {
        if (" ".equals(text)) choosePinyinCandidate(0);
        else readyToSubmitText();
        return;
      }
    }
    insert(text);
  }

  private void innerKeyboard(LinearLayout parent, EditText focus, boolean calc) {
    keyboard = vertical();
    keyboard.setMinimumHeight(170);
    parent.addView(keyboard, new LinearLayout.LayoutParams(-1, 0, 1));
    editing = focus;
    pinyin = null;
    lastDigit = "";
    calculatorKeyboard = calc;
    int inputClass = focus.getInputType() & android.text.InputType.TYPE_MASK_CLASS;
    inputMode = calc || inputClass == android.text.InputType.TYPE_CLASS_PHONE
        || inputClass == android.text.InputType.TYPE_CLASS_NUMBER ? "123" : "abc";
    focus.requestFocus();
    renderKeyboard(calc);
    selectFormControl(focus);
  }

  private void renderKeyboard(boolean calc) {
    if (keyboard == null) return;
    calculatorKeyboard = calc;
    int selectedRow = -1, selectedColumn = 0;
    ArrayList<ArrayList<View>> previousRows = formControlRows();
    for (int r = formFields.size(); r < previousRows.size(); r++) {
      int c = previousRows.get(r).indexOf(formSelection);
      if (c >= 0) {
        selectedRow = r;
        selectedColumn = c;
        break;
      }
    }
    keyboard.removeAllViews();
    LinearLayout toolbar = new LinearLayout(this);
    keyboard.addView(toolbar, new LinearLayout.LayoutParams(-1, 27));
    String[] modes =
        calc
            ? new String[] {"Limpar tela", "←"}
            : editing != null && OfflinePinyinEngine.allowsChinese(editing.getInputType())
                ? new String[] {"123", "abc", "中文", "⇧", "Colar", "←"}
                : new String[] {"123", "abc", "⇧", "Colar", "←"};
    for (String mode : modes)
      addKeyboardButton(
          toolbar,
          mode,
          () -> {
            if (mode.equals("←")) erase();
            else if (mode.equals("Limpar tela")) {
              if (editing != null) editing.setText("");
            } else if (mode.equals("⇧")) {
              uppercase = !uppercase;
              renderKeyboard(calc);
            } else if (mode.equals("Colar")) {
              android.content.ClipboardManager cb =
                  (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
              if (cb.hasPrimaryClip() && cb.getPrimaryClip().getItemCount() > 0)
                insert(cb.getPrimaryClip().getItemAt(0).coerceToText(this).toString());
            } else {
              if (pinyin != null) pinyin.clear();
              lastDigit = "";
              inputMode = mode;
              renderKeyboard(calc);
            }
          });
    if (!calc && "中文".equals(inputMode)) {
      boolean loaded = ensurePinyinEngine();
      TextView composition = label(loaded
          ? (pinyin.hasComposition() ? pinyin.composition() : "Entrada Pinyin · v representa ü")
          : (pinyinError.isEmpty() ? "Carregando dicionário Pinyin offline…" : "Falha ao carregar dicionário, mude para inglês e tente novamente"), 17, ink);
      composition.setSingleLine(true);
      keyboard.addView(composition, new LinearLayout.LayoutParams(-1, 23));
      LinearLayout candidateRow = new LinearLayout(this);
      keyboard.addView(candidateRow, new LinearLayout.LayoutParams(-1, 31));
      addKeyboardButton(candidateRow, "‹", () -> {
        if (pinyin != null) pinyin.previousPage();
        renderKeyboard(calc);
      });
      List<OfflinePinyinEngine.Candidate> candidates = loaded
          ? pinyin.candidates() : Collections.emptyList();
      for (int i = 0; i < candidates.size(); i++) {
        final int selected = i;
        addKeyboardButton(candidateRow, candidates.get(i).text, () -> choosePinyinCandidate(selected));
      }
      addKeyboardButton(candidateRow, "›", () -> {
        if (pinyin != null) pinyin.nextPage();
        renderKeyboard(calc);
      });
    }
    String[] rows =
        calc
            ? new String[] {"789/+", "456*-", "123().", "0=()"}
            : inputMode.equals("123")
                ? new String[] {"1234567890", "+-*/()=.%:", "@#?!,;_&'\""}
                : inputMode.equals("中文")
                    ? new String[] {"qwertyuiop", "asdfghjkl", "zxcvbnm'"}
                    : new String[] {"qwertyuiop", "asdfghjkl", "zxcvbnm,."};
    for (String chars : rows) {
      LinearLayout row = new LinearLayout(this);
      keyboard.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
      for (int i = 0; i < chars.length(); i++) {
        String raw = chars.substring(i, i + 1);
        String ch = uppercase ? raw.toUpperCase(Locale.ROOT) : raw;
        addKeyboardButton(
            row,
            ch,
            () -> {
              if (calc && "=".equals(ch) && acceptAction != null) acceptAction.run();
              else keyboardText(ch);
            });
      }
    }
    LinearLayout last = new LinearLayout(this);
    keyboard.addView(last, new LinearLayout.LayoutParams(-1, 28));
    if (calc) {
      addKeyboardButton(last, "Backspace", this::erase);
      addKeyboardButton(last, "Concluído", () -> hideSystemKeyboard());
    } else {
      addKeyboardButton(last, "Espaço", () -> keyboardText(" "));
      addKeyboardButton(last, "Nova linha", () -> keyboardText("\n"));
      addKeyboardButton(
          last,
          "Concluído",
          () -> {
            if (!readyToSubmitText()) return;
            hideSystemKeyboard();
            if (keyboardComplete != null) keyboardComplete.run();
            else if (editing != null) editing.clearFocus();
          });
    }
    if (selectedRow >= 0) {
      ArrayList<ArrayList<View>> rebuiltRows = formControlRows();
      ArrayList<View> row = rebuiltRows.get(Math.min(selectedRow, rebuiltRows.size() - 1));
      selectFormControl(row.get(Math.min(selectedColumn, row.size() - 1)));
    } else if (formSelection != null) selectFormControl(formSelection);
  }

  private void addKeyboardButton(LinearLayout row, String text, Runnable run) {
    TextView b = label(text, 19, ink);
    b.setGravity(Gravity.CENTER);
    b.setBackground(gradient(0xfff0ffff, accent));
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
    p.setMargins(1, 1, 1, 1);
    row.addView(b, p);
    b.setOnClickListener(
        v -> {
          playKeySound();
          pressAnimation(v);
          final int epoch = pageEpoch;
          run.run();
          if (epoch == pageEpoch && v.isAttachedToWindow()) selectFormControl(v);
        });
  }

  private ArrayList<ArrayList<View>> formControlRows() {
    ArrayList<ArrayList<View>> rows = new ArrayList<>();
    for (EditText field : formFields) {
      ArrayList<View> row = new ArrayList<>();
      row.add(field);
      rows.add(row);
    }
    if (keyboard != null) {
      for (int r = 0; r < keyboard.getChildCount(); r++) {
        View group = keyboard.getChildAt(r);
        if (!(group instanceof ViewGroup)) continue;
        ArrayList<View> row = new ArrayList<>();
        ViewGroup line = (ViewGroup) group;
        for (int c = 0; c < line.getChildCount(); c++) {
          View v = line.getChildAt(c);
          if (v.isClickable() && v.isEnabled() && v.getVisibility() == View.VISIBLE) row.add(v);
        }
        if (!row.isEmpty()) rows.add(row);
      }
    }
    return rows;
  }

  private void selectFormControl(View selected) {
    formSelection = selected;
    for (ArrayList<View> row : formControlRows()) {
      for (View v : row) {
        boolean chosen = v == selected;
        v.setSelected(chosen);
        if (v instanceof EditText) {
          // Focus/navigation runs after field creation and after every keyboard tap.
          // Keep the editor's opaque, readable palette instead of the theme gradient.
          TtpodSettings.styleInput((EditText) v);
        } else {
          GradientDrawable background = gradient(0xffefffff, accent);
          if (chosen) background.setStroke(3, ink);
          v.setBackground(background);
        }
      }
    }
    if (selected != null)
      selected.requestRectangleOnScreen(
          new Rect(0, 0, selected.getWidth(), selected.getHeight()), true);
  }

  private boolean navigateForm(String direction) {
    ArrayList<ArrayList<View>> rows = formControlRows();
    if (rows.isEmpty()) return false;
    View selected = formSelection != null ? formSelection : editing;
    if (selected instanceof EditText && ("LEFT".equals(direction) || "RIGHT".equals(direction))) {
      EditText field = (EditText) selected;
      field.setSelection(
          Math.max(
              0,
              Math.min(
                  field.length(),
                  Math.max(0, field.getSelectionStart()) + ("LEFT".equals(direction) ? -1 : 1))));
      return true;
    }
    int rowIndex = 0, columnIndex = 0;
    int[] widths = new int[rows.size()];
    for (int r = 0; r < rows.size(); r++) {
      widths[r] = rows.get(r).size();
      int c = rows.get(r).indexOf(selected);
      if (c >= 0) {
        rowIndex = r;
        columnIndex = c;
      }
    }
    int[] position = FormNavigation.move(widths, rowIndex, columnIndex, direction);
    View target = rows.get(position[0]).get(position[1]);
    if (target instanceof EditText) {
      target.requestFocus();
      editing = (EditText) target;
    }
    selectFormControl(target);
    playEffect(NokiaSoundEffects.Effect.MOVE);
    return true;
  }

  private boolean scrollReadingPage(View view, String direction) {
    if (view instanceof ScrollView) {
      int distance =
          ("LEFT".equals(direction) || "RIGHT".equals(direction))
              ? Math.max(80, view.getHeight() - 35)
              : 70;
      ((ScrollView) view)
          .smoothScrollBy(
              0, ("UP".equals(direction) || "LEFT".equals(direction)) ? -distance : distance);
      return true;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        if (scrollReadingPage(group.getChildAt(i), direction)) return true;
      }
    }
    return false;
  }

  private void insert(String text) {
    if (editing == null) return;
    int length = editing.getText().length();
    int start = Math.min(length, Math.max(0, Math.min(editing.getSelectionStart(), editing.getSelectionEnd()))),
        end = Math.min(length, Math.max(start, Math.max(editing.getSelectionStart(), editing.getSelectionEnd())));
    editing.getText().replace(start, end, text);
    editing.requestFocus();
  }

  private void erase() {
    if ("中文".equals(inputMode) && pinyin != null && pinyin.backspace()) {
      lastDigit = "";
      renderKeyboard(calculatorKeyboard);
      return;
    }
    if (editing == null) return;
    int length = editing.getText().length();
    int start = Math.min(length, Math.max(0, Math.min(editing.getSelectionStart(), editing.getSelectionEnd()))),
        end = Math.min(length, Math.max(start, Math.max(editing.getSelectionStart(), editing.getSelectionEnd())));
    if (start != end) editing.getText().delete(start, end);
    else if (start > 0) editing.getText().delete(start - 1, start);
  }

  private void textPage(String text) {
    ScrollView scroll = new ScrollView(this);
    TextView v = label(text, 22, fg);
    v.setPadding(14, 12, 12, 12);
    v.setGravity(Gravity.TOP);
    scroll.addView(v);
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
  }

  private void dialer() {
    base("Discagem", this::dialer);
    LinearLayout form = form();
    TextView number = label(dial.isEmpty() ? "Inserir número" : dial, 31, fg);
    number.setGravity(Gravity.CENTER);
    number.setMaxLines(2);
    form.addView(number, new LinearLayout.LayoutParams(-1, 67));
    String[][] keys = {
      {"1", "2 abc", "3 def"},
      {"4 ghi", "5 jkl", "6 mno"},
      {"7 pqrs", "8 tuv", "9 wxyz"},
      {"*", "0 +", "#"}
    };
    for (String[] row : keys) {
      LinearLayout line = new LinearLayout(this);
      form.addView(line, new LinearLayout.LayoutParams(-1, 0, 1));
      for (String label : row) {
        TextView button = label(label, 26, ink);
        button.setGravity(Gravity.CENTER);
        button.setBackground(gradient(0xffe7ffff, accent));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -1, 1);
        bp.setMargins(3, 3, 3, 3);
        line.addView(button, bp);
        addChoice(
            button,
            () -> {
              dial += label.substring(0, 1);
              number.setText(dial);
            });
      }
    }
    columns = 3;
    select(0);
    foot("Discar", this::confirmCall, "Voltar", this::back);
  }

  private void confirmCall() {
    if (dial.trim().isEmpty()) {
      notice("Discagem", "Use as teclas numéricas do aparelho ou o teclado da tela interna para digitar o número.");
      return;
    }
    final String number = dial;
    sheetContent(
        "Selecionar modo de discagem",
        number + "\nO telefone preencherá o número primeiro para sua confirmação; chamadas podem gerar custos de operadora.",
        new String[] {"Usar telefone do celular / outros apps", "Usar chamada interna no corpo Ultra", "Alterar telefone padrão do Android", "Cancelar"},
        new Runnable[] {
          () -> device.openExternalDialer(number),
          () -> confirmUltraCall(number),
          this::systemDefaultPhoneSettings,
          () -> {}
        });
  }

  private void confirmUltraCall(String number) {
    TelecomManager telecom = (TelecomManager) getSystemService(TELECOM_SERVICE);
    if (telecom == null || !getPackageName().equals(telecom.getDefaultDialerPackage())) {
      sheetContent(
          "Chamada interna do dispositivo (opcional)",
          "Apenas as telas de atendimento e chamada internas exigem a função de telefone padrão do Ultra. Você também pode usar o telefone do celular diretamente sem conceder essa função.",
          new String[] {"Usar telefone do celular", "Solicitar a função de telefone padrão Ultra", "Cancelar"},
          new Runnable[] {
            () -> device.openExternalDialer(number), this::requestDefaultPhoneRole, () -> {}
          });
      return;
    }
    device.call(number);
  }

  private void defaultPhone() {
    base("Telefone padrão", this::defaultPhone);
    TelecomManager telecom = (TelecomManager) getSystemService(TELECOM_SERVICE);
    boolean selected =
        telecom != null && getPackageName().equals(telecom.getDefaultDialerPackage());
    textPage(
        (selected ? "O telefone padrão atual do Android é Ultra.\n\n" : "Ultra não está definido atualmente como o telefone padrão.\n\n")
            + "Em cada discagem, você pode escolher o telefone do celular ou a chamada interna do Ultra. A opção do celular abrirá outro app de discagem e preencherá o número, sem solicitar a função Ultra.\n\n"
            + "As telas reais de chamada recebida e em andamento são determinadas pelas configurações de telefone padrão do Android; para alterar, abra as configurações padrão do sistema. Chamadas de emergência são tratadas pelo telefone do sistema.");
    optionAction =
        () -> {
          ArrayList<String> labels = new ArrayList<>();
          ArrayList<Runnable> callbacks = new ArrayList<>();
          labels.add("Alterar telefone padrão do Android");
          callbacks.add(this::systemDefaultPhoneSettings);
          if (!selected) {
            labels.add("Solicitar a função de telefone padrão Ultra");
            callbacks.add(this::requestDefaultPhoneRole);
          }
          labels.add("Voltar à discagem");
          callbacks.add(this::dialer);
          sheet("Opções de telefone", labels.toArray(new String[0]), callbacks.toArray(new Runnable[0]));
        };
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void systemDefaultPhoneSettings() {
    try {
      Intent settings =
          new Intent(
              Build.VERSION.SDK_INT >= 24
                  ? Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS
                  : Settings.ACTION_SETTINGS);
      startActivityForResult(settings, 45);
    } catch (ActivityNotFoundException e) {
      notice("Telefone padrão", "Este dispositivo não possui configurações de app padrão para abrir. Altere o telefone padrão nas configurações do celular.");
    }
  }

  private void requestDefaultPhoneRole() {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        RoleManager roles = (RoleManager) getSystemService(ROLE_SERVICE);
        if (roles == null || !roles.isRoleAvailable(RoleManager.ROLE_DIALER)) {
          notice("Telefone padrão", "Este dispositivo não fornece a função de telefone; use a opção de telefone do celular.");
          return;
        }
        startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_DIALER), 44);
      } else {
        startActivityForResult(
            new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(
                    TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName()),
            44);
      }
    } catch (Exception e) {
      notice("Telefone padrão", "Não foi possível solicitar a função de telefone. Você pode usar a opção de telefone do celular.");
    }
  }

  private void refreshCallPageIfVisible() {
    if (!powered
        || !"Telefone".equals(pageName)
        || overlay != null
        || taskSwitcherOpen) return;
    int previousSelection = index;
    callPage();
    if ("Telefone".equals(pageName) && !choices.isEmpty())
      select(Math.min(previousSelection, choices.size() - 1));
  }

  private int nonSpeakerAudioRoute(CallAudioState audio) {
    if (audio == null) return -1;
    int mask = audio.getSupportedRouteMask();
    if ((mask & CallAudioState.ROUTE_WIRED_HEADSET) != 0) return CallAudioState.ROUTE_WIRED_HEADSET;
    if ((mask & CallAudioState.ROUTE_EARPIECE) != 0) return CallAudioState.ROUTE_EARPIECE;
    if ((mask & CallAudioState.ROUTE_BLUETOOTH) != 0) return CallAudioState.ROUTE_BLUETOOTH;
    return -1;
  }

  private String audioRouteName(int route) {
    if (route == CallAudioState.ROUTE_EARPIECE) return "Alto-falante do celular";
    if (route == CallAudioState.ROUTE_WIRED_HEADSET) return "Fone de ouvido com fio";
    if (route == CallAudioState.ROUTE_BLUETOOTH) return "Dispositivo Bluetooth";
    return "Outros dispositivos de áudio";
  }

  private boolean supportsSpeakerRoute(CallAudioState audio) {
    return audio != null && (audio.getSupportedRouteMask() & CallAudioState.ROUTE_SPEAKER) != 0;
  }

  private void callPage() {
    if (!powered) return;
    if (UltraCallService.active == null) {
      if ("Telefone".equals(pageName)) home();
      return;
    }
    booting = false;
    releaseBoot();
    base("Telefone", this::callPage);
    boolean customBackground = applyCallBackground();
    LinearLayout panel = form();
    android.telecom.Call call = UltraCallService.active;
    boolean ringing = call.getState() == android.telecom.Call.STATE_RINGING;
    CallAudioState audio =
        UltraCallService.service == null ? null : UltraCallService.service.getCallAudioState();
    boolean speaker = audio != null && audio.getRoute() == CallAudioState.ROUTE_SPEAKER;
    boolean speakerAvailable = supportsSpeakerRoute(audio);
    int alternateAudioRoute = nonSpeakerAudioRoute(audio);
    boolean canSwitchAudioRoute = speaker ? alternateAudioRoute >= 0 : speakerAvailable;
    boolean callMuted = audio != null && audio.isMuted();
    TextView state =
        label(
            UltraCallService.state() + "\n\n" + UltraCallService.number(),
            31,
            customBackground ? Color.WHITE : fg);
    state.setGravity(Gravity.CENTER);
    panel.addView(state, new LinearLayout.LayoutParams(-1, 150));
    String routeAction = speaker ? "Alternar para" + audioRouteName(alternateAudioRoute) : "Alternar para alto-falante";
    String visibleRouteAction = canSwitchAudioRoute ? routeAction : "Sem rota de áudio alternativa disponível";
    String[] labels =
        ringing
            ? new String[] {
              "Atender", "Recusar", visibleRouteAction, callMuted ? "Desativar mudo" : "Silencioso"
            }
            : new String[] {
              "Desconectar", visibleRouteAction, callMuted ? "Desativar mudo" : "Silencioso", "Enviar mensagem"
            };
    for (String action : labels) {
      TextView button = label(action, 24, ink);
      button.setGravity(Gravity.CENTER);
      button.setBackground(gradient(Color.WHITE, accent));
      button.setEnabled(!action.equals("Sem rota de áudio alternativa disponível"));
      panel.addView(button, new LinearLayout.LayoutParams(-1, 39));
      if (action.equals("Sem rota de áudio alternativa disponível")) continue;
      addChoice(
          button,
          () -> {
            android.telecom.Call activeCall = UltraCallService.active;
            if (activeCall == null) {
              home();
              return;
            }
            if (action.equals("Atender")) activeCall.answer(VideoProfile.STATE_AUDIO_ONLY);
            else if (action.equals("Recusar") || action.equals("Desconectar")) activeCall.disconnect();
            else if (action.equals(routeAction)) {
              int route = speaker ? alternateAudioRoute : CallAudioState.ROUTE_SPEAKER;
              if (UltraCallService.service != null && route >= 0)
                UltraCallService.service.setAudioRoute(route);
            } else if (action.equals("Silencioso") || action.equals("Desativar mudo")) {
              if (UltraCallService.service != null)
                UltraCallService.service.setMuted(action.equals("Silencioso"));
            } else if (action.equals("Enviar mensagem")) {
              startCompose(UltraCallService.number());
            }
          });
    }
    select(0);
    Runnable showOptions =
        () -> {
          String muteAction = callMuted ? "Desativar mudo" : "Silencioso";
          Runnable sendMessage = () -> startCompose(UltraCallService.number());
          Runnable changeMute =
              () -> {
                if (UltraCallService.service != null)
                  UltraCallService.service.setMuted(!callMuted);
              };
          Runnable hangUp =
              () -> {
                if (UltraCallService.active != null) UltraCallService.active.disconnect();
              };
          if (canSwitchAudioRoute) {
            String routeOption = speaker ? "Usar" + audioRouteName(alternateAudioRoute) : "Usar alto-falante";
            sheet(
                "Opções de chamada",
                new String[] {"Enviar mensagem", routeOption, muteAction, "Desconectar"},
                new Runnable[] {
                  sendMessage,
                  () -> {
                    int route = speaker ? alternateAudioRoute : CallAudioState.ROUTE_SPEAKER;
                    if (UltraCallService.service != null && route >= 0)
                      UltraCallService.service.setAudioRoute(route);
                  },
                  changeMute,
                  hangUp
                });
          } else {
            sheet(
                "Opções de chamada",
                new String[] {"Enviar mensagem", muteAction, "Desconectar"},
                new Runnable[] {sendMessage, changeMute, hangUp});
          }
        };
    foot(
        ringing ? "Atender" : "Opções",
        () -> {
          if (ringing && UltraCallService.active != null)
            UltraCallService.active.answer(VideoProfile.STATE_AUDIO_ONLY);
          else if (!ringing) showOptions.run();
        },
        ringing ? "Recusar" : "Desconectar",
        () -> {
          if (UltraCallService.active != null) UltraCallService.active.disconnect();
          else home();
        });
  }

  private void ensureThemeBackdrop() {
    if (handset.isQd()) { releaseBackdrop(); return; }
    String path = getPreferences(0).getString("wallpaper-path", "");
    boolean video = getPreferences(0).getBoolean("wallpaper-video", false);
    boolean fit = getPreferences(0).getBoolean("wallpaper-fit", false);
    int dim = getPreferences(0).getInt("wallpaper-dim", 35);
    String key = path + "|" + video + "|" + fit + "|" + dim;
    if (themeBackdrop != null && !key.equals(backdropKey)) releaseBackdrop();
    if (path.isEmpty() || !new File(path).isFile()) {
      releaseBackdrop();
      return;
    }
    if (themeBackdrop == null) {
      backdropKey = key;
      themeBackdrop =
          new ThemeBackdrop(
              this,
              new File(path),
              video,
              fit,
              dim,
              worker,
              message -> wallpaperError = message == null ? "Não foi possível ler o plano de fundo" : message);
      lcd.addView(themeBackdrop, 0, new FrameLayout.LayoutParams(-1, -1));
    }
    themeBackdrop.setBackground(gradient(top, bottom));
  }

  private void updateBackdropPlayback() {
    if (themeBackdrop == null) return;
    if (resumed
        && powered
        && !booting
        && !isRuntimeForeground()
        && browser == null
        && mediaPanel == null
        && camera == null
        && recorder == null) themeBackdrop.resume();
    else themeBackdrop.pause();
  }

  private void releaseBackdrop() {
    if (themeBackdrop == null) return;
    themeBackdrop.destroy();
    if (lcd != null) lcd.removeView(themeBackdrop);
    themeBackdrop = null;
    backdropKey = "";
  }

  private void backgroundSettings() {
    String path = getPreferences(0).getString("wallpaper-path", "");
    boolean video = getPreferences(0).getBoolean("wallpaper-video", false);
    boolean fit = getPreferences(0).getBoolean("wallpaper-fit", false);
    int dim = getPreferences(0).getInt("wallpaper-dim", 35);
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(
        new DeviceServices.Row(
            "Plano de fundo atual",
            path.isEmpty()
                ? "Seguir cores do tema"
                : (video ? "Vídeo personalizado · Loop mudo" : "Imagem personalizada") + (wallpaperError.isEmpty() ? "" : " · Ilegível"),
            "status"));
    rows.add(new DeviceServices.Row("Selecionar imagem de fundo", "Copiar para o aplicativo, continuar usando após reiniciar", "image"));
    rows.add(new DeviceServices.Row("Selecionar vídeo de fundo", "Loop silencioso; pausado durante jogos e reprodução de mídia", "video"));
    rows.add(new DeviceServices.Row("Modo de exibição", fit ? "Exibição inteira · Selecionar p/ preencher" : "Centralizar e preencher · Selecionar p/ exibição inteira", "fit"));
    rows.add(new DeviceServices.Row("Máscara de fundo", dim + "% · Selecione p/ ajustar o brilho", "dim"));
    rows.add(new DeviceServices.Row("Restaurar plano de fundo padrão do tema", "Remover apenas cópia importada, sem alterar arquivo original", "reset"));
    list(
        "Fundo personalizado",
        rows,
        row -> {
          switch (row.key) {
            case "image":
              chooseWallpaper(false);
              break;
            case "video":
              chooseWallpaper(true);
              break;
            case "fit":
              getPreferences(0).edit().putBoolean("wallpaper-fit", !fit).apply();
              backgroundSettings();
              break;
            case "dim":
              sheet(
                  "Máscara de fundo",
                  new String[] {"Sem máscara", "20%", "35% (Padrão)", "50%", "65%"},
                  new Runnable[] {
                    () -> setWallpaperDim(0),
                    () -> setWallpaperDim(20),
                    () -> setWallpaperDim(35),
                    () -> setWallpaperDim(50),
                    () -> setWallpaperDim(65)
                  });
              break;
            case "reset":
              wallpaperImportGeneration++;
              getPreferences(0).edit().remove("wallpaper-path").remove("wallpaper-video").apply();
              wallpaperError = "";
              backgroundSettings();
              deleteOwnedWallpaper(path);
              break;
            default:
              notice(
                  "Plano de fundo atual",
                  path.isEmpty()
                      ? "Usando o plano de fundo padrão do tema selecionado."
                      : (video ? "O vídeo de fundo é reproduzido em loop silencioso e entra em pausa durante jogos, câmera, gravação, navegador e reprodução de mídia." : "O plano de fundo de imagem foi salvo no diretório privado do aplicativo.")
                          + (wallpaperError.isEmpty() ? "" : "\n\n" + wallpaperError));
          }
        },
        this::backgroundSettings);
  }

  private void setWallpaperDim(int dim) {
    getPreferences(0).edit().putInt("wallpaper-dim", dim).apply();
    backgroundSettings();
  }

  private void chooseWallpaper(boolean video) {
    Intent intent =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(video ? "video/*" : "image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try {
      startActivityForResult(intent, video ? WALLPAPER_VIDEO : WALLPAPER_IMAGE);
    } catch (ActivityNotFoundException error) {
      notice("Selecionar plano de fundo", "Seletor de arquivos do sistema indisponível.");
    }
  }

  private void importWallpaper(Uri uri, boolean video) {
    base("Importar plano de fundo", this::backgroundSettings);
    textPage("Importando" + (video ? "Vídeo" : "Imagem") + "Plano de fundo…\n\nApenas copia os arquivos selecionados, sem alterar os originais. O vídeo não deve exceder 512 MB.");
    int epoch = pageEpoch;
    int generation = ++wallpaperImportGeneration;
    worker.execute(
        () -> {
          File imported = null;
          try {
            File directory = new File(getFilesDir(), "wallpapers");
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Não foi possível criar o diretório de plano de fundo");
            imported = File.createTempFile("background-", video ? ".video" : ".image", directory);
            try (InputStream input = getContentResolver().openInputStream(uri);
                FileOutputStream out = new FileOutputStream(imported)) {
              if (input == null) throw new IOException("Não foi possível ler o arquivo selecionado");
              byte[] buffer = new byte[65536];
              int count;
              long size = 0;
              while ((count = input.read(buffer)) != -1) {
                size += count;
                if (size > 512L * 1024 * 1024) throw new IOException("O arquivo de fundo excede 512 MB");
                out.write(buffer, 0, count);
              }
            }
            if (video) {
              MediaMetadataRetriever metadata = new MediaMetadataRetriever();
              try {
                metadata.setDataSource(imported.getAbsolutePath());
                if (!"yes"
                    .equalsIgnoreCase(
                        metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)))
                  throw new IOException("O arquivo selecionado não possui quadros de vídeo legíveis");
              } finally {
                metadata.release();
              }
            } else {
              BitmapFactory.Options options = new BitmapFactory.Options();
              options.inJustDecodeBounds = true;
              BitmapFactory.decodeFile(imported.getAbsolutePath(), options);
              if (options.outWidth <= 0 || options.outHeight <= 0)
                throw new IOException("Este formato de imagem não pode ser decodificado");
            }
            File ready = imported;
            handler.post(
                () -> {
                  if (generation != wallpaperImportGeneration || isDestroyed()) {
                    deleteOwnedWallpaper(ready.getAbsolutePath());
                    return;
                  }
                  String old = getPreferences(0).getString("wallpaper-path", "");
                  getPreferences(0)
                      .edit()
                      .putString("wallpaper-path", ready.getAbsolutePath())
                      .putBoolean("wallpaper-video", video)
                      .apply();
                  wallpaperError = "";
                  if (epoch == pageEpoch) backgroundSettings();
                  deleteOwnedWallpaper(old);
                });
          } catch (Exception error) {
            if (imported != null) deleteOwnedWallpaper(imported.getAbsolutePath());
            handler.post(
                () -> {
                  if (epoch == pageEpoch) {
                    backgroundSettings();
                    notice("Falha ao importar", errorText(error));
                  }
                });
          }
        });
    foot("Aguarde", () -> {}, "Voltar", this::back);
  }

  private void deleteOwnedWallpaper(String path) {
    if (path == null || path.isEmpty()) return;
    File file = new File(path);
    try {
      File owner = new File(getFilesDir(), "wallpapers").getCanonicalFile();
      if (owner.equals(file.getCanonicalFile().getParentFile())
          && file.getName().startsWith("background-")) file.delete();
    } catch (IOException ignored) {
    }
  }

  private void importMediaFiles(Intent data) {
    LinkedHashSet<Uri> selected = new LinkedHashSet<>();
    if (data.getData() != null) selected.add(data.getData());
    if (data.getClipData() != null)
      for (int i = 0; i < data.getClipData().getItemCount() && selected.size() < 200; i++)
        selected.add(data.getClipData().getItemAt(i).getUri());
    boolean video = pendingMediaVideo;
    base("Adicionar mídia", () -> mediaHome(video));
    textPage("Adicionando arquivos selecionados à biblioteca local…");
    int epoch = pageEpoch;
    worker.execute(
        () -> {
          int added = 0;
          for (Uri uri : selected) {
            if (uri == null) continue;
            try {
              try {
                getContentResolver()
                    .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
              } catch (SecurityException ignored) {
              }
              MediaLibrary.Entry entry = mediaLibrary.describe(uri, true);
              if (entry != null
                  && entry.isVideo() == video
                  && entry.mime.startsWith(video ? "video/" : "audio/")) {
                mediaLibrary.add(entry);
                added++;
              }
            } catch (RuntimeException ignored) {
            }
          }
          int count = added;
          handler.post(
              () -> {
                if (epoch == pageEpoch) {
                  mediaHome(video);
                  notice("Biblioteca de mídia", "Adicionado " + count + " arquivos.\nA capacidade de decodificação depende dos formatos suportados pelo celular.");
                }
              });
        });
  }

  private String homeShortcutKey(int slot) {
    return getPreferences(0).getString("home-slot-key-" + slot, shortcuts[slot]);
  }

  private String homeShortcutTitle(int slot) {
    return getPreferences(0).getString("home-slot-title-" + slot, shortcuts[slot]);
  }

  private Bitmap homeShortcutIcon(String key, String caption) {
    Bitmap icon = cachedGameIcons.get(key);
    if (icon != null) return icon;
    if (key.startsWith("android:")) {
      try {
        Drawable drawable = getPackageManager().getApplicationIcon(key.substring(8));
        Bitmap bitmap = Bitmap.createBitmap(44, 44, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 44, 44);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
      } catch (PackageManager.NameNotFoundException ignored) {
        return iconBitmap("Gerenciador de aplicações");
      }
    }
    return iconBitmap(key.startsWith("sis:") || key.startsWith("java:") ? "SIS / Java" : caption);
  }

  private void openHomeShortcut(int slot) {
    String key = homeShortcutKey(slot), name = homeShortcutTitle(slot);
    if (key.startsWith("android:")) {
      Intent intent = getPackageManager().getLaunchIntentForPackage(key.substring(8));
      if (intent == null) notice("Atalho inválido", "O aplicativo foi desinstalado ou não pode ser iniciado. Reselecione nas Configurações.");
      else
        try {
          startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
          notice("Não foi possível abrir", errorText(e));
        }
    } else if (key.startsWith("java:")) {
      if (!new File(key.substring(5)).isDirectory()) notice("Atalho inválido", "Este aplicativo Java foi removido, configure novamente.");
      else push(() -> startJava(key.substring(5), name));
    } else if (key.startsWith("sis:")) {
      try {
        int uid = Integer.parseInt(key.substring(4));
        push(() -> startSymbian(uid, name));
      } catch (NumberFormatException e) {
        notice("Atalho inválido", "Reconfigure este atalho.");
      }
    } else push(() -> launch(key));
  }

  private LcdScreenFilter loadLcdScreenFilter() {
    SharedPreferences preferences = getPreferences(0);
    LcdScreenFilter defaults = LcdScreenFilter.defaults();
    try {
      return new LcdScreenFilter(
          preferences.getBoolean("lcd-filter-enabled", defaults.enabled),
          preferences.getString("lcd-filter-preset", defaults.preset),
          preferences.getInt("lcd-filter-strength", defaults.strength),
          preferences.getInt("lcd-filter-grid", defaults.pixelGrid),
          preferences.getInt("lcd-filter-scanlines", defaults.scanlines),
          preferences.getInt("lcd-filter-backlight", defaults.backlight),
          preferences.getInt("lcd-filter-warmth", defaults.warmth),
          preferences.getInt("lcd-filter-vignette", defaults.vignette),
          preferences.getInt("lcd-filter-glare", defaults.glare),
          preferences.getInt("lcd-filter-pitch", defaults.pitch),
          preferences.getString("lcd-filter-style", defaults.style),
          preferences.getInt("lcd-filter-glass", defaults.glassThickness),
          preferences.getInt("lcd-filter-frost", defaults.frost),
          preferences.getInt("lcd-filter-noise", defaults.noise),
          preferences.getInt("lcd-filter-saturation", defaults.saturation),
          preferences.getInt("lcd-filter-contrast", defaults.contrast),
          preferences.getInt("lcd-filter-brightness", defaults.brightness),
          preferences.getInt("lcd-filter-gamma", defaults.gamma),
          preferences.getInt("lcd-filter-ntsc", defaults.ntsc));
    } catch (ClassCastException e) {
      return defaults;
    }
  }

  private void saveLcdScreenFilter() {
    getPreferences(0).edit()
        .putBoolean("lcd-filter-enabled", lcdScreenFilter.enabled)
        .putString("lcd-filter-preset", lcdScreenFilter.preset)
        .putInt("lcd-filter-strength", lcdScreenFilter.strength)
        .putInt("lcd-filter-grid", lcdScreenFilter.pixelGrid)
        .putInt("lcd-filter-scanlines", lcdScreenFilter.scanlines)
        .putInt("lcd-filter-backlight", lcdScreenFilter.backlight)
        .putInt("lcd-filter-warmth", lcdScreenFilter.warmth)
        .putInt("lcd-filter-vignette", lcdScreenFilter.vignette)
        .putInt("lcd-filter-glare", lcdScreenFilter.glare)
        .putInt("lcd-filter-pitch", lcdScreenFilter.pitch)
        .putString("lcd-filter-style", lcdScreenFilter.style)
        .putInt("lcd-filter-glass", lcdScreenFilter.glassThickness)
        .putInt("lcd-filter-frost", lcdScreenFilter.frost)
        .putInt("lcd-filter-noise", lcdScreenFilter.noise)
        .putInt("lcd-filter-saturation", lcdScreenFilter.saturation)
        .putInt("lcd-filter-contrast", lcdScreenFilter.contrast)
        .putInt("lcd-filter-brightness", lcdScreenFilter.brightness)
        .putInt("lcd-filter-gamma", lcdScreenFilter.gamma)
        .putInt("lcd-filter-ntsc", lcdScreenFilter.ntsc).apply();
  }

  private void setLcdScreenFilter(LcdScreenFilter filter, boolean save) {
    lcdScreenFilter = filter;
    applyEffectiveLcdScreenFilter();
    if (save) saveLcdScreenFilter();
  }

  /** A raw 1x game frame bypasses both pixel filters and the optional LCD glass layer. */
  private boolean foregroundGameIsRaw1x() {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    if (javaRunning && javaTaskId.equals(activeTaskId)) return graphics.getUpscale(true) == 1;
    if (nativeRunning && nativeTaskId.equals(activeTaskId)) return graphics.getUpscale(false) == 1;
    return mrpGame != null && graphics.getMrpUpscale() == 1;
  }

  private void applyEffectiveLcdScreenFilter() {
    boolean raw = foregroundGameIsRaw1x();
    LcdScreenFilter effective = raw ? LcdScreenFilter.defaults() : lcdScreenFilter;
    if (lcd != null) lcd.setScreenFilter(effective);
    LcdRuntimeColorBridge.apply(raw ? null : effective);
  }

  private String lcdFilterValue(LcdScreenFilter.Control control) {
    int value = lcdScreenFilter.value(control);
    if (control == LcdScreenFilter.Control.PITCH) return value + "×";
    if (control == LcdScreenFilter.Control.WARMTH)
      return value == 0 ? "Neutro" : (value < 0 ? "Frio " : "Quente ") + Math.abs(value);
    return value + "%";
  }

  private void lcdScreenFilterSettings() {
    List<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Alternar filtro", lcdScreenFilter.enabled ? "Ativado" : "Desativado", "enabled"));
    rows.add(new DeviceServices.Row("Predefinição de textura",
        LcdScreenFilter.presetLabel(lcdScreenFilter.preset), "preset"));
    rows.add(new DeviceServices.Row("Estilo de renderização",
        LcdScreenFilter.styleLabel(lcdScreenFilter.style), "style"));
    for (LcdScreenFilter.Control control : LcdScreenFilter.Control.values())
      rows.add(new DeviceServices.Row(control.label, lcdFilterValue(control), control.name()));
    rows.add(new DeviceServices.Row("Visualização e instruções", "LCD completo ativo · Parâmetros salvos auto", "preview"));
    rows.add(new DeviceServices.Row("Restaurar padrão", "Desativar filtro e restaurar parâmetros", "reset"));
    list("Filtro global LCD", rows, row -> {
      switch (row.key) {
        case "enabled":
          setLcdScreenFilter(lcdScreenFilter.withEnabled(!lcdScreenFilter.enabled), true);
          lcdScreenFilterSettings();
          break;
        case "preset":
          push(this::lcdScreenFilterPresets);
          break;
        case "style":
          push(this::lcdRenderStyles);
          break;
        case "preview":
          push(() -> lcdScreenFilterControl(LcdScreenFilter.Control.STRENGTH));
          break;
        case "reset":
          setLcdScreenFilter(LcdScreenFilter.defaults(), true);
          lcdScreenFilterSettings();
          break;
        default:
          LcdScreenFilter.Control control = LcdScreenFilter.Control.valueOf(row.key);
          push(() -> lcdScreenFilterControl(control));
      }
    }, this::lcdScreenFilterSettings);
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void lcdScreenFilterPresets() {
    List<DeviceServices.Row> rows = new ArrayList<>();
    for (String id : LcdScreenFilter.presetIds()) {
      String detail;
      switch (id) {
        case LcdScreenFilter.OFF: detail = "Desativar filtro e restaurar parâmetros padrão"; break;
        case LcdScreenFilter.TFT: detail = "Grade RGB, textura leve e luz de fundo"; break;
        case LcdScreenFilter.IPS: detail = "Textura leve, reflexo suave e relevo de borda"; break;
        case LcdScreenFilter.STN: detail = "Textura mais áspera, cores quentes e névoa"; break;
        case LcdScreenFilter.GLASS: detail = "Borda espessa de vidro, reflexo de superfície e textura sutil"; break;
        case LcdScreenFilter.GREEN_LCD: detail = "Pixels monocromáticos verdes clássicos e superfície de vidro"; break;
        case LcdScreenFilter.AMBER_LCD: detail = "Âmbar monocromático, textura de varredura e ruído fino"; break;
        case LcdScreenFilter.CRT: detail = "Grade RGB, linhas de varredura e vinheta de TV de tubo"; break;
        case LcdScreenFilter.NTSC: detail = "Frange de cor e ruído de TV antiga (sinal composto)"; break;
        case LcdScreenFilter.VIVID: detail = "Saturação e contraste reforçados, sem textura"; break;
        default: detail = "Tela cinza-esverdeada de baixo contraste dos Nokias antigos";
      }
      rows.add(new DeviceServices.Row(LcdScreenFilter.presetLabel(id), detail, id));
    }
    list("Estilo de tela LCD", rows, row -> {
      setLcdScreenFilter(LcdScreenFilter.preset(row.key), true);
      back();
    }, this::lcdScreenFilterPresets);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void lcdRenderStyles() {
    List<DeviceServices.Row> rows = new ArrayList<>();
    for (String style : LcdScreenFilter.styleIds()) {
      String detail = style.equals(lcdScreenFilter.style) ? "Estilo de renderização atual" : "Ajuste independente; mantém parâmetros de vidro e textura";
      if (LcdScreenFilter.LOW_COLOR.equals(style)) detail += " · Reduzir saturação";
      rows.add(new DeviceServices.Row(LcdScreenFilter.styleLabel(style), detail, style));
    }
    list("Estilo de renderização LCD", rows, row -> {
      setLcdScreenFilter(lcdScreenFilter.withStyle(row.key).withEnabled(true), true);
      back();
    }, this::lcdRenderStyles);
    for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(lcdScreenFilter.style)) select(i);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void lcdScreenFilterControl(LcdScreenFilter.Control control) {
    base(control.label, () -> lcdScreenFilterControl(control));
    ScrollView scroll = new ScrollView(this);
    LinearLayout form = vertical();
    form.setPadding(12, 8, 12, 8);
    TextView valueLabel = label("", 23, fg);
    form.addView(valueLabel, new LinearLayout.LayoutParams(-1, 32));
    SeekBar slider = new SeekBar(this);
    slider.setContentDescription(control.label);
    slider.setMax(control.max - control.min);
    slider.setProgress(lcdScreenFilter.value(control) - control.min);
    form.addView(slider, new LinearLayout.LayoutParams(-1, 44));
    TextView guide = label("Arraste para ajustar; teclas esq./dir. para ajuste fino. Tecla de seleção esquerda altera o contraste; o ajuste é ativado imediatamente.", 16, fg);
    form.addView(guide, new LinearLayout.LayoutParams(-1, -2));
    TextView light = label("LCD  Aa 123  Texto 中文", 22, Color.BLACK);
    light.setBackgroundColor(Color.WHITE);
    form.addView(light, new LinearLayout.LayoutParams(-1, 38));
    LinearLayout bars = new LinearLayout(this);
    for (int color : new int[] {Color.RED, Color.GREEN, Color.BLUE, Color.CYAN,
        Color.MAGENTA, Color.YELLOW, Color.GRAY, Color.WHITE}) {
      View swatch = new View(this);
      swatch.setBackgroundColor(color);
      bars.addView(swatch, new LinearLayout.LayoutParams(0, 26, 1));
    }
    form.addView(bars, new LinearLayout.LayoutParams(-1, 26));
    TextView dark = label("Camadas no fundo preto  ░ ▒ ▓  Aa", 21, Color.WHITE);
    dark.setBackgroundColor(Color.BLACK);
    form.addView(dark, new LinearLayout.LayoutParams(-1, 36));
    TextView scope = label("Simula cor do conteúdo, pixels, luz de fundo, vidro espesso, textura fosca e ruído fino. Intensidade 0% é a imagem original; o fosco é textura de superfície e não desfoca o texto. Parâmetros salvos automaticamente.", 15, fg);
    form.addView(scope, new LinearLayout.LayoutParams(-1, -2));
    scroll.addView(form);
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar bar, int progress, boolean user) {
        if (user) {
          setLcdScreenFilter(lcdScreenFilter.withControl(control, progress + control.min)
              .withEnabled(true), false);
          updateLcdFilterControlLabel(control, valueLabel);
        }
      }
      public void onStartTrackingTouch(SeekBar bar) {}
      public void onStopTrackingTouch(SeekBar bar) { saveLcdScreenFilter(); }
    });
    pageDirection = direction -> {
      if ("LEFT".equals(direction) || "RIGHT".equals(direction)) {
        int step = control == LcdScreenFilter.Control.PITCH ? 1 : 5;
        int value = control.normalize(lcdScreenFilter.value(control)
            + ("LEFT".equals(direction) ? -step : step));
        slider.setProgress(value - control.min);
        setLcdScreenFilter(lcdScreenFilter.withControl(control, value).withEnabled(true), true);
        updateLcdFilterControlLabel(control, valueLabel);
      } else scrollReadingPage(body, direction);
    };
    updateLcdFilterControlLabel(control, valueLabel);
  }

  private void updateLcdFilterControlLabel(LcdScreenFilter.Control control, TextView label) {
    label.setText(lcdFilterValue(control) + (lcdScreenFilter.enabled ? " · Ativado" : " · Desligado"));
    foot(lcdScreenFilter.enabled ? "Desligar filtro" : "Ativar filtro", () -> {
      setLcdScreenFilter(lcdScreenFilter.withEnabled(!lcdScreenFilter.enabled), true);
      updateLcdFilterControlLabel(control, label);
    }, "Voltar", this::back);
  }

  private int lcdContentWidth() {
    return LcdDisplayPolicy.width(lcdRotation);
  }

  private int lcdContentHeight() {
    return LcdDisplayPolicy.height(lcdRotation);
  }

  /** Existing dialogs must also fit when the sensor rotates an already open overlay. */
  private void fitOverlayToLcd() {
    if (overlay == null) return;
    for (int index = 0; index < overlay.getChildCount(); index++) {
      View child = overlay.getChildAt(index);
      if (!(child.getLayoutParams() instanceof FrameLayout.LayoutParams)) continue;
      FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) child.getLayoutParams();
      int[] preferred = overlayPreferredSizes.get(child);
      if (preferred == null) {
        preferred = new int[] {params.width, params.height};
        overlayPreferredSizes.put(child, preferred);
      }
      int width =
          preferred[0] > 0
              ? Math.min(
                  preferred[0],
                  Math.max(1, lcdContentWidth() - params.leftMargin - params.rightMargin - 12))
              : preferred[0];
      int height =
          preferred[1] > 0
              ? Math.min(
                  preferred[1],
                  Math.max(1, lcdContentHeight() - params.topMargin - params.bottomMargin - 12))
              : preferred[1];
      if (params.width != width || params.height != height) {
        params.width = width;
        params.height = height;
        child.setLayoutParams(params);
      }
    }
  }

  /** Always assign absolute transforms. Resume/focus must never multiply the old scale. */
  private void applyLcdGeometry() {
    if (lcd == null || shell == null || !(shell.scale > 0)) return;
    fitOverlayToLcd();
    float left = shell.ox + handset.lcdLeft * shell.scale;
    float top = shell.oy + handset.lcdTop * shell.scale;
    float width = handset.lcdWidth * shell.scale;
    float height = handset.lcdHeight * shell.scale;
    if (handset.isFrameless()) {
      FramelessLayout.Item item = shell.framelessLayout.item(FramelessLayout.LCD);
      left = item.left * shell.getWidth(); top = item.top * shell.getHeight();
      width = item.width * shell.getWidth(); height = item.height * shell.getHeight();
    }
    if (mediaWindowFullscreen) {
      left = 0; top = 0; width = shell.getWidth(); height = shell.getHeight();
    }
    if (!mediaWindowFullscreen && handset.isQd()) {
      // The photographed bezel is slightly wider than 176:208. Keep the QD LCD
      // square-pixel and centered rather than stretching the guest framebuffer.
      float fit = Math.min(width / lcdContentWidth(), height / lcdContentHeight());
      float fittedWidth = lcdContentWidth() * fit;
      float fittedHeight = lcdContentHeight() * fit;
      left += (width - fittedWidth) / 2f;
      top += (height - fittedHeight) / 2f;
      width = fittedWidth;
      height = fittedHeight;
    }
    float[] geometry = LcdDisplayPolicy.transform(lcdRotation, left, top, width, height);
    lcd.setPivotX(0);
    lcd.setPivotY(0);
    lcd.setRotation(lcdRotation);
    lcd.setScaleX(geometry[0]);
    lcd.setScaleY(geometry[1]);
    lcd.setTranslationX(geometry[2]);
    lcd.setTranslationY(geometry[3]);
    lcd.invalidateOutline();
  }

  private void restoreLcdGeometry() {
    if (shell == null || lcd == null) return;
    lcd.setContentRotation(lcdRotation);
    // Do not call layout() from resume/focus callbacks: it clears FORCE_LAYOUT before the
    // window traversal can remeasure retained pages and game surfaces.
    lcd.requestContentLayout();
    shell.requestLayout();
    shell.invalidate();
  }

  private void resetLcdAutoRotation() {
    handler.removeCallbacks(lcdRotationCommit);
    lcdAutoRotation.reset(lcdSensorRotation);
  }

  private void scheduleLcdAutoRotation() {
    handler.removeCallbacks(lcdRotationCommit);
    if (!resumed || !"auto".equals(lcdRotationMode)) return;
    long delay = lcdAutoRotation.nextDelayMillis(SystemClock.elapsedRealtime());
    if (delay >= 0) handler.postDelayed(lcdRotationCommit, Math.max(1, delay));
  }

  private void commitLcdAutoRotation() {
    if (!resumed || !"auto".equals(lcdRotationMode)) return;
    lcdSensorRotation = lcdAutoRotation.settle(SystemClock.elapsedRealtime());
    setLcdRotation(LcdDisplayPolicy.rotation(lcdRotationMode, lcdSensorRotation));
    scheduleLcdAutoRotation();
  }

  private void setLcdRotation(int rotation) {
    if (mediaWindowFullscreen || browserPreviousLcdRotation >= 0) return;
    if (portableGames != null) {
      portableLcdRotation = handset.isQd() ? 0 : LcdDisplayPolicy.normalizeRotation(rotation);
      if (!portableGames.followsHostRotation()) return;
    }
    int normalized = handset.isQd() ? 0 : LcdDisplayPolicy.normalizeRotation(rotation);
    if (lcdRotation == normalized) return;
    if (shell != null) shell.cancelHold();
    releaseRuntimeInput();
    if (browser != null) browser.releaseInputForOverlay();
    lcdRotation = normalized;
    if (camera != null) camera.setDisplayRotation(lcdRotation);
    restoreLcdGeometry();
  }

  private void rotationSettings() {
    if (handset.isQd()) {
      base("Orientação da tela QD", this::rotationSettings);
      textPage("O N-Gage QD usa corpo na horizontal automaticamente; o LCD central mantém proporção vertical de 176×208. Ao alternar para outro aparelho, a orientação original da tela interna é restaurada.");
      foot("Aparelho", () -> push(this::handsetSettings), "Voltar", this::back);
      return;
    }
    List<DeviceServices.Row> rows =
        Arrays.asList(
            new DeviceServices.Row("Rotação automática", "Gira a tela interna após ~0,8s estável; batidas leves e inclinações são ignoradas", "auto"),
            new DeviceServices.Row("Modo retrato", "Exibição vertical normal fixa", "portrait"),
            new DeviceServices.Row("Paisagem (sentido horário)", "Girar apenas conteúdo 90° à direita", "landscape"),
            new DeviceServices.Row("Paisagem (anti-horário)", "Girar apenas conteúdo 90° à esquerda", "landscape-reverse"));
    list(
        "Rotação da tela",
        rows,
        row -> {
          lcdRotationMode = row.key;
          getPreferences(0).edit().putString("lcd-rotation", row.key).apply();
          // Keep the current view while auto mode waits for a fresh, stable sensor direction.
          if ("auto".equals(row.key)) lcdSensorRotation = (360 - lcdRotation) % 360;
          resetLcdAutoRotation();
          if (lcdOrientationListener != null) {
            lcdOrientationListener.disable();
            if (resumed && "auto".equals(row.key) && lcdOrientationListener.canDetectOrientation())
              lcdOrientationListener.enable();
          }
          setLcdRotation(LcdDisplayPolicy.rotation(lcdRotationMode, lcdSensorRotation));
          rotationSettings();
        },
        this::rotationSettings);
    for (int n = 0; n < rows.size(); n++) if (rows.get(n).key.equals(lcdRotationMode)) select(n);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private static String gameFrameRateLabel(String mode) {
    if ("30".equals(mode)) return "30 FPS";
    if ("60".equals(mode)) return "60 FPS";
    if ("unlimited".equals(mode)) return "Sem limite";
    return "FPS nativo do jogo";
  }

  private String mrpFilterSummary(String filter, int scale) {
    String saved = GameGraphicsPolicy.filterLabel(filter);
    return scale == 1 ? "Salvo:" + saved + "; bypass em 1×" : saved;
  }

  private void gameSettings() {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    list(
        "Configurações de jogos",
        Arrays.asList(
            new DeviceServices.Row("Configurações de jogos Java", GameGraphicsPolicy.filterLabel(graphics.getFilter(true))
                + " · " + GameGraphicsPolicy.upscaleLabel(graphics.getUpscale(true)), "java"),
            new DeviceServices.Row("Resolução lógica interna do Java",
                graphics.getJavaInternalWidth() + "×" + graphics.getJavaInternalHeight() + " · Cada pixel do Canvas", "java-resolution"),
            new DeviceServices.Row("Configurações de jogos SIS", GameGraphicsPolicy.filterLabel(graphics.getFilter(false))
                + " · " + GameGraphicsPolicy.upscaleLabel(graphics.getUpscale(false)), "sis"),
            new DeviceServices.Row("Configurações de jogos Mopo / MRP", mrpFilterSummary(graphics.getMrpFilter(), graphics.getMrpUpscale())
                + " · " + GameGraphicsPolicy.mrpPresentationLabel(graphics.getMrpUpscale()), "mrp")),
        row -> push(() -> {
          if ("mrp".equals(row.key)) mrpGraphicsOptions(false);
          else if ("java-resolution".equals(row.key)) javaResolutionOptions();
          else gameTypeSettings("java".equals(row.key));
        }),
        this::gameSettings);
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void gameTypeSettings(boolean javaGame) {
    GameFrameRateSettings rates = new GameFrameRateSettings(this);
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    List<DeviceServices.Row> rows = new ArrayList<>(Arrays.asList(
        new DeviceServices.Row("Limite de FPS", gameFrameRateLabel(javaGame ? rates.getJavaMode() : rates.getSisMode()), "fps"),
        new DeviceServices.Row("Filtro de imagem", GameGraphicsPolicy.filterLabel(graphics.getFilter(javaGame)), "filter"),
        new DeviceServices.Row("Filtro composto", "Predefinições de combinação e sobreposição personalizada de até 3 camadas", "composite"),
        new DeviceServices.Row("Escala de resolução de renderização", GameGraphicsPolicy.upscaleLabel(graphics.getUpscale(javaGame)), "upscale")));
    if (javaGame) {
      rows.add(new DeviceServices.Row("Resolução lógica interna",
          graphics.getJavaInternalWidth() + "×" + graphics.getJavaInternalHeight(), "resolution"));
      rows.add(new DeviceServices.Row("Proporção da tela", graphics.isStretch(true) ? "Esticar para tela cheia" : "Manter proporção", "aspect"));
    }
    rows.add(new DeviceServices.Row("Status de execução atual", "Ver taxa de renderização real, filtros e fallback de compatibilidade", "status"));
    rows.add(new DeviceServices.Row("Descrição de resolução e filtros", "Desenho em alta escala, reconstrução de bitmap e filtros compostos", "help"));
    list(
        (javaGame ? "Java" : "SIS") + " Configurações de jogo",
        rows,
        row -> {
          if ("fps".equals(row.key)) push(() -> gameFrameRateOptions(javaGame));
          else if ("filter".equals(row.key)) push(() -> gameFilterOptions(javaGame));
          else if ("composite".equals(row.key)) push(() -> gameCompositePresets(javaGame));
          else if ("upscale".equals(row.key)) push(() -> gameUpscaleOptions(javaGame));
          else if ("resolution".equals(row.key) && javaGame) push(this::javaResolutionOptions);
          else if ("aspect".equals(row.key) && javaGame) push(this::javaAspectOptions);
          else if ("status".equals(row.key)) {
            String status = javaGame ? javax.microedition.lcdui.Canvas.getRenderScaleStatus()
                + "。" + javax.microedition.lcdui.Canvas.getPresentationStatus()
                : nativePresentation == null ? "Nenhuma tela SIS em execução" : nativePresentation.getGraphicsStatus();
            notice("Status de execução atual", status);
          }
          else notice("Resolução e filtros", "Escala e filtro de pixels configurados separadamente: 1× força o desvio do filtro de reconstrução e camada de textura LCD, mantendo pixels nativos; preferências salvas nas Configurações só restauram em 2× ou superior."
              + "Java 2×/3×/4× aumenta a precisão de rasterização de textos Canvas, vetores e buffers de desenho, mantendo o layout lógico; bitmaps de resolução fixa mantêm os pixels originais sem aplicar reconstruções tipo xBR automaticamente."
              + "A escala SIS solicita ao EKA expansão proporcional de largura/altura do buffer de renderização nativo. O status exibirá o buffer real e recuos de compatibilidade; detalhes que não existem no material original do jogo não podem ser recuperados pelo aumento de escala."
              + "HQX / xBR são filtros de reconstrução de bordas de pixel selecionáveis individualmente, não equivalentes a uma super-resolução nativa; ignorados em 1×. Filtros compostos suportam até três camadas, executadas em ordem."
              + "A tela do objeto Mythroad do MRP mantém um buffer de quadros lógico fixo; 1×—4× altera apenas os tamanhos de apresentação/reamostragem, sem gerar detalhes reais não presentes no original. Veja limitações de recursos e retornos em status de execução.");
        },
        () -> gameTypeSettings(javaGame));
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void javaResolutionOptions() {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    int currentWidth = graphics.getJavaInternalWidth(), currentHeight = graphics.getJavaInternalHeight();
    List<DeviceServices.Row> resolutions = new ArrayList<>();
    int[][] sizes = JavaResolutionPolicy.presets();
    for (int[] size : sizes) resolutions.add(new DeviceServices.Row(size[0] + "×" + size[1],
        "Altera o tamanho da tela lógica de jogos Java; a imagem se adapta totalmente ao LCD", size[0] + "x" + size[1]));
    resolutions.add(new DeviceServices.Row("Largura/Altura personalizadas", "Atual:" + currentWidth + "×" + currentHeight
        + "; cada lado 64..1280", "custom"));
    list("Resolução lógica interna do Java", resolutions, row -> {
      if ("custom".equals(row.key)) {
        push(this::javaResolutionEditor);
        return;
      }
      String[] parts = row.key.split("x");
      saveJavaResolution(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), false);
    }, this::javaResolutionOptions);
    select(JavaResolutionPolicy.selectionIndex(currentWidth, currentHeight));
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void javaResolutionEditor() {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    base("Resolução Java personalizada", this::javaResolutionEditor);
    LinearLayout panel = form();
    LinearLayout dimensions = new LinearLayout(this);
    panel.addView(dimensions, new LinearLayout.LayoutParams(-1, -2));
    LinearLayout widthColumn = vertical(), heightColumn = vertical();
    dimensions.addView(widthColumn, new LinearLayout.LayoutParams(0, -2, 1));
    dimensions.addView(heightColumn, new LinearLayout.LayoutParams(0, -2, 1));
    widthColumn.addView(label("Largura (pixels)", 20, fg), new LinearLayout.LayoutParams(-1, 25));
    EditText width = field(widthColumn, "Largura", "" + graphics.getJavaInternalWidth(), true, 46);
    heightColumn.addView(label("Altura (pixels)", 20, fg), new LinearLayout.LayoutParams(-1, 25));
    EditText height = field(heightColumn, "Altura", "" + graphics.getJavaInternalHeight(), true, 46);
    width.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    height.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    width.setSelectAllOnFocus(true);
    height.setSelectAllOnFocus(true);
    TextView message = label("Cada lado 64..1280; teclas Cima/Baixo alternam largura/altura.", 18, fg);
    panel.addView(message, new LinearLayout.LayoutParams(-1, 46));
    innerKeyboard(panel, width, false);
    width.selectAll();
    Runnable save = () -> {
      final int parsedWidth, parsedHeight;
      try {
        parsedWidth = JavaResolutionPolicy.parseDimension(width.getText().toString());
      } catch (IllegalArgumentException invalid) {
        javaResolutionInputError(width, message, "Largura:" + invalid.getMessage());
        return;
      }
      try {
        parsedHeight = JavaResolutionPolicy.parseDimension(height.getText().toString());
      } catch (IllegalArgumentException invalid) {
        javaResolutionInputError(height, message, "Altura: " + invalid.getMessage());
        return;
      }
      saveJavaResolution(parsedWidth, parsedHeight, true);
    };
    keyboardComplete = save;
    foot("Salvar", save, "Cancelar", this::back);
  }

  private void javaResolutionInputError(EditText field, TextView message, String error) {
    message.setText(error);
    field.requestFocus();
    editing = field;
    selectFormControl(field);
    field.selectAll();
    playEffect(NokiaSoundEffects.Effect.ERROR);
  }

  private void saveJavaResolution(int width, int height, boolean fromEditor) {
    new GameGraphicsSettings(this).setJavaInternalSize(width, height);
    boolean running = javaRunning;
    boolean live = running && setInlineCanvasResolution(width, height);
    String result = live ? "Alteração de tamanho do jogo atual notificada; alguns jogos com layout fixo exigem reinicialização."
        : running ? "Atualização de tamanho do jogo atual ainda não confirmada. Reinicie o jogo Java para aplicar."
        : "Aplicado na próxima vez que iniciar um jogo Java.";
    if (fromEditor) back();
    else javaResolutionOptions();
    notice("Resolução interna do Java salva", width + "×" + height + "。" + result
        + "Esta configuração não é em alta definição; a tela ainda exibe a imagem completa dentro do LCD.");
  }

  private void javaAspectOptions() {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    List<DeviceServices.Row> rows = Arrays.asList(
        new DeviceServices.Row("Manter proporção", "Exibir na proporção original do jogo, deixando bordas nas áreas restantes", "fit"),
        new DeviceServices.Row("Esticar para tela cheia", "Preenche a área utilizável do jogo na tela interna, a proporção da imagem pode mudar", "stretch"));
    list("Proporção da tela Java", rows, row -> {
      graphics.setStretch(true, "stretch".equals(row.key));
      String result = applyLiveGameGraphics(true);
      javaAspectOptions();
      notice("Proporção da tela Java atualizada", row.title + "。" + result);
    }, this::javaAspectOptions);
    select(graphics.isStretch(true) ? 1 : 0);
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void gameFilterOptions(boolean javaGame) {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    String selected = graphics.getFilter(javaGame);
    List<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Filtro composto", "Predefinição de combinação / Até 3 camadas personalizadas", "composite"));
    for (String filter : GameGraphicsPolicy.filters()) {
      rows.add(new DeviceServices.Row(GameGraphicsPolicy.filterLabel(filter),
          GameGraphicsPolicy.filterDescription(filter), filter));
    }
    list((javaGame ? "Java" : "SIS") + " Filtro de imagem", rows,
        row -> {
          if ("composite".equals(row.key)) {
            push(() -> gameCompositePresets(javaGame));
            return;
          }
          graphics.setFilter(javaGame, row.key);
          String result = applyLiveGameGraphics(javaGame);
          gameFilterOptions(javaGame);
          notice("Configurações de filtro atualizadas", row.title + "。" + result);
        }, () -> gameFilterOptions(javaGame));
    for (int n = 0; n < rows.size(); n++) if (rows.get(n).key.equals(selected)
        || (selected.contains("+") && "composite".equals(rows.get(n).key))) select(n);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void gameCompositePresets(boolean javaGame) {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    String selected = graphics.getFilter(javaGame);
    List<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Combinação personalizada", "Selecione de 1 a 3 camadas para sobrepor em ordem", "custom"));
    for (String preset : GameGraphicsPolicy.compositePresets())
      rows.add(new DeviceServices.Row(GameGraphicsPolicy.filterLabel(preset),
          GameGraphicsPolicy.filterDescription(preset), preset));
    list((javaGame ? "Java" : "SIS") + " Filtro composto", rows, row -> {
      if ("custom".equals(row.key)) {
        List<String> draft = new ArrayList<>(Arrays.asList(graphics.getFilter(javaGame).split("\\+")));
        push(() -> gameCompositeEditor(javaGame, draft));
        return;
      }
      graphics.setFilter(javaGame, row.key);
      String result = applyLiveGameGraphics(javaGame);
      gameCompositePresets(javaGame);
      notice("Filtro composto atualizado", row.title + "。" + result);
    }, () -> gameCompositePresets(javaGame));
    for (int n = 0; n < rows.size(); n++) if (rows.get(n).key.equals(selected)) select(n);
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void gameCompositeEditor(boolean javaGame, List<String> draft) {
    String chain = android.text.TextUtils.join("+", draft);
    List<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Aplicar combinação atual", GameGraphicsPolicy.filterLabel(chain), "apply"));
    for (int n = 0; n < draft.size(); n++)
      rows.add(new DeviceServices.Row("Nº " + (n + 1) + " camadas", GameGraphicsPolicy.filterLabel(draft.get(n)), "" + n));
    if (draft.size() < 3)
      rows.add(new DeviceServices.Row("Adicionar o " + (draft.size() + 1) + " camadas", "Até 3 camadas, executadas na ordem da lista", "" + draft.size()));
    rows.add(new DeviceServices.Row("Descrição da combinação", "Recomendado usar HQX / xBR primeiro, depois nitidez ou CRT / Dot", "help"));
    list("Filtro composto personalizado", rows, row -> {
      if ("apply".equals(row.key)) {
        GameGraphicsSettings graphics = new GameGraphicsSettings(this);
        graphics.setFilter(javaGame, android.text.TextUtils.join("+", draft));
        String result = applyLiveGameGraphics(javaGame);
        gameCompositeEditor(javaGame, draft);
        notice("Filtro composto atualizado", GameGraphicsPolicy.filterLabel(graphics.getFilter(javaGame)) + "。" + result);
      } else if ("help".equals(row.key)) {
        notice("Ordem de combinação", "Processar em ordem a partir da camada 1. Geralmente usa HQX / xBR para reconstruir bordas, depois nitidez, suavização ou sobreposição CRT / Dot."
            + "Após o primeiro uso de Scanlines, Dot ou CRT, as camadas subsequentes são processadas por pixels de tela para manter a textura detalhada."
            + "A reconstrução de várias camadas aumenta a carga; quando os recursos forem insuficientes, reduzirá o tamanho intermediário ou reverterá filtros. Veja os resultados reais em \"Status atual de execução\". Após editar, pressione \"Aplicar combinação atual\" para salvar.");
      } else {
        int index = Integer.parseInt(row.key);
        push(() -> gameCompositeLayer(javaGame, draft, index));
      }
    }, () -> gameCompositeEditor(javaGame, draft));
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void gameCompositeLayer(boolean javaGame, List<String> draft, int index) {
    List<DeviceServices.Row> rows = new ArrayList<>();
    if (index < draft.size() && draft.size() > 1)
      rows.add(new DeviceServices.Row("Remover esta camada", "Os filtros posteriores avançam em sequência", "remove"));
    for (String filter : GameGraphicsPolicy.filters())
      rows.add(new DeviceServices.Row(GameGraphicsPolicy.filterLabel(filter),
          GameGraphicsPolicy.filterDescription(filter), filter));
    list("Selecionar o " + (index + 1) + " camadas", rows, row -> {
      if ("remove".equals(row.key)) draft.remove(index);
      else if (index < draft.size()) draft.set(index, row.key);
      else draft.add(row.key);
      back();
    }, () -> gameCompositeLayer(javaGame, draft, index));
    if (index < draft.size())
      for (int n = 0; n < rows.size(); n++) if (rows.get(n).key.equals(draft.get(index))) select(n);
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void gameUpscaleOptions(boolean javaGame) {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    int selected = graphics.getUpscale(javaGame);
    List<DeviceServices.Row> rows = Arrays.asList(
        new DeviceServices.Row("1× Renderização nativa", "Bypass de reconstrução de filtros e textura LCD global; preferências salvas são mantidas", "1"),
        new DeviceServices.Row("2× Resolução de renderização", javaGame ? "Buffer de renderização de texto, vetores e Canvas elevado para 2× raster" : "Solicitar ao EKA buffer de renderização nativo 2×; afetado pelo suporte do kernel e modo de jogo", "2"),
        new DeviceServices.Row("3× Resolução de renderização", javaGame ? "Buffer de renderização de texto, vetores e Canvas elevado para 3× raster" : "Solicitar ao EKA buffer de renderização nativo 3×; contagem de pixels é 9 vezes a tela lógica", "3"),
        new DeviceServices.Row("4× Resolução de renderização", javaGame ? "Buffer de renderização de texto, vetores e Canvas elevado para 4× raster" : "Solicitar ao EKA buffer de renderização nativo 4×; contagem de pixels é 16 vezes a tela lógica", "4"));
    list((javaGame ? "Java" : "SIS") + " Resolução de renderização", rows,
        row -> {
          graphics.setUpscale(javaGame, Integer.parseInt(row.key));
          String result = applyLiveGameGraphics(javaGame);
          gameUpscaleOptions(javaGame);
          notice("Escala de renderização atualizada", row.title + "。" + result);
        }, () -> gameUpscaleOptions(javaGame));
    for (int n = 0; n < rows.size(); n++) if (Integer.toString(selected).equals(rows.get(n).key)) select(n);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  /** Update retained runtime objects as well as the saved defaults; never relaunch a game. */
  private String applyLiveGameGraphics(boolean javaGame) {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    if (javaGame) {
      graphics.applyJava();
      return javaRunning ? javax.microedition.lcdui.Canvas.getRenderScaleStatus()
          + ". As novas configurações serão usadas no próximo quadro ao voltar ao jogo." : "Salvo, será usado ao reiniciar o jogo.";
    }
    if (nativePresentation != null) {
      nativePresentation.updateGraphics(graphics.getFilter(false), graphics.getUpscale(false));
    }
    if (!nativeRunning || !nativeLaunchReady) return "Salvo, será usado ao reiniciar o jogo.";
    boolean applied = eka.setRenderScale(graphics.getUpscale(false));
    if (applied && nativeAttached) updateNativeRenderBuffer();
    return applied ? "Solicitação de renderização SIS enviada. Ao voltar ao jogo, a nova escala será usada e os detalhes serão atualizados com o redesenho, sem necessidade de reiniciar."
        : "Configurações de filtro atualizadas; o núcleo SIS atual não suporta escala de renderização independente, mantendo a escala original.";
  }

  private void showMrpGraphicsChoices(String title, List<DeviceServices.Row> rows, RowAction action,
      boolean floating, Runnable refresh, Runnable backAction) {
    if (floating) {
      if (mrpGame == null) return;
      String[] labels = new String[rows.size()];
      Runnable[] callbacks = new Runnable[rows.size()];
      for (int n = 0; n < rows.size(); n++) {
        DeviceServices.Row row = rows.get(n);
        labels[n] = row.title + (row.detail.isEmpty() ? "" : "\n" + row.detail);
        callbacks[n] = () -> action.accept(row);
      }
      sheetContent(title, "Configurações aplicadas à tela MRP atual; salvamento e progresso mantidos.", labels, callbacks);
      overlayMenuBack = backAction;
    } else {
      list(title, rows, action, refresh);
      foot("Selecionar", this::accept, "Voltar", this::back);
    }
  }

  private void mrpGraphicsOptions(boolean floating) {
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    List<DeviceServices.Row> rows = Arrays.asList(
        new DeviceServices.Row("Filtro de imagem", mrpFilterSummary(graphics.getMrpFilter(), graphics.getMrpUpscale()), "filter"),
        new DeviceServices.Row("Filtro composto", "Predefinição de combinação / Até 3 camadas personalizadas", "composite"),
        new DeviceServices.Row("Escala do buffer de renderização", GameGraphicsPolicy.mrpPresentationLabel(graphics.getMrpUpscale()), "scale"),
        new DeviceServices.Row("Proporção da tela", graphics.isMrpStretch() ? "Esticar para tela cheia" : "Manter proporção", "aspect"),
        new DeviceServices.Row("Status de execução atual", mrpGame == null ? "Nenhum MRP em execução" : mrpGame.getGraphicsStatus(), "status"),
        new DeviceServices.Row("Explicação de filtros e escalas", "Resolução lógica fixa do MRP; o multiplicador altera apenas o buffer de apresentação", "help"));
    showMrpGraphicsChoices("Configurações de vídeo Mopo / MRP", rows, row -> {
      if ("filter".equals(row.key)) {
        if (floating) mrpFilterOptions(true); else push(() -> mrpFilterOptions(false));
      } else if ("composite".equals(row.key)) {
        if (floating) mrpCompositeOptions(true); else push(() -> mrpCompositeOptions(false));
      } else if ("scale".equals(row.key)) {
        if (floating) mrpUpscaleOptions(true); else push(() -> mrpUpscaleOptions(false));
      } else if ("aspect".equals(row.key)) {
        if (floating) mrpAspectOptions(true); else push(() -> mrpAspectOptions(false));
      } else if ("status".equals(row.key)) {
        notice("Status de execução do MRP", mrpGame == null ? "Configurações padrão salvas, serão aplicadas ao reiniciar o MRP." : mrpGame.getGraphicsStatus());
      } else notice("Tamanho de apresentação MRP", "O objeto Mythroad continua usando o buffer de quadros lógico original. 1×—4× altera apenas o tamanho do buffer de apresentação e reamostra, sem gerar detalhes reais. 1× ignora filtros e textura LCD; ao usar HQX / xBR, apenas a reconstrução de bordas selecionada é executada."
          + "A resolução lógica e os dados salvos do MRP permanecem inalterados. Escolha manter a proporção ou esticar para tela cheia; as coordenadas de toque se mapeiam com a tela. Detalhes inexistentes no material original não podem ser restaurados por multiplicadores."
          + "Filtros podem ser selecionados individualmente ou empilhados em até 3 camadas, compartilhando cadeias de renderização HQX, xBR, Nitidez, CRT etc. com Java / SIS."
          + "Configurações aplicadas em tempo real; escala efetiva, filtros e fallback por recursos insuficientes no status.");
    }, floating, () -> mrpGraphicsOptions(false), this::mrpOptions);
  }

  private void mrpFilterOptions(boolean floating) {
    List<DeviceServices.Row> rows = new ArrayList<>();
    for (String filter : GameGraphicsPolicy.filters())
      rows.add(new DeviceServices.Row(GameGraphicsPolicy.filterLabel(filter),
          GameGraphicsPolicy.filterDescription(filter), filter));
    showMrpGraphicsChoices("Filtro de imagem MRP", rows, row -> {
      new GameGraphicsSettings(this).setMrpFilter(row.key);
      String result = applyLiveMrpGraphics();
      if (!floating) mrpFilterOptions(false);
      notice("Filtro MRP atualizado", row.title + "。" + result);
    }, floating, () -> mrpFilterOptions(false), () -> mrpGraphicsOptions(true));
  }

  private void mrpCompositeOptions(boolean floating) {
    List<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Combinação personalizada", "Selecione de 1 a 3 camadas para processar em ordem", "custom"));
    for (String preset : GameGraphicsPolicy.compositePresets())
      rows.add(new DeviceServices.Row(GameGraphicsPolicy.filterLabel(preset),
          GameGraphicsPolicy.filterDescription(preset), preset));
    showMrpGraphicsChoices("Filtro composto MRP", rows, row -> {
      if ("custom".equals(row.key)) {
        List<String> draft = new ArrayList<>(Arrays.asList(new GameGraphicsSettings(this).getMrpFilter().split("\\+")));
        if (floating) mrpCompositeEditor(true, draft); else push(() -> mrpCompositeEditor(false, draft));
      } else {
        new GameGraphicsSettings(this).setMrpFilter(row.key);
        String result = applyLiveMrpGraphics();
        if (!floating) mrpCompositeOptions(false);
        notice("Filtro composto MRP atualizado", row.title + "。" + result);
      }
    }, floating, () -> mrpCompositeOptions(false), () -> mrpGraphicsOptions(true));
  }

  private void mrpCompositeEditor(boolean floating, List<String> draft) {
    List<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Aplicar combinação atual", GameGraphicsPolicy.filterLabel(android.text.TextUtils.join("+", draft)), "apply"));
    for (int n = 0; n < draft.size(); n++) rows.add(new DeviceServices.Row("Nº " + (n + 1) + " camadas",
        GameGraphicsPolicy.filterLabel(draft.get(n)), Integer.toString(n)));
    if (draft.size() < 3) rows.add(new DeviceServices.Row("Adicionar uma camada", "Até 3 camadas", Integer.toString(draft.size())));
    showMrpGraphicsChoices("Combinação personalizada MRP", rows, row -> {
      if ("apply".equals(row.key)) {
        new GameGraphicsSettings(this).setMrpFilter(android.text.TextUtils.join("+", draft));
        String result = applyLiveMrpGraphics();
        if (!floating) mrpCompositeEditor(false, draft);
        notice("Combinação MRP atualizada", result);
        return;
      }
      int layer = Integer.parseInt(row.key);
      List<DeviceServices.Row> filters = new ArrayList<>();
      if (layer < draft.size() && draft.size() > 1)
        filters.add(new DeviceServices.Row("Remover esta camada", "As camadas posteriores avançam em sequência", "remove"));
      for (String filter : GameGraphicsPolicy.filters()) filters.add(new DeviceServices.Row(
          GameGraphicsPolicy.filterLabel(filter), GameGraphicsPolicy.filterDescription(filter), filter));
      Runnable chooseLayer = () -> showMrpGraphicsChoices("MRP Nº " + (layer + 1) + " camadas", filters, selected -> {
        if ("remove".equals(selected.key)) draft.remove(layer);
        else if (layer < draft.size()) draft.set(layer, selected.key);
        else draft.add(selected.key);
        if (floating) mrpCompositeEditor(true, draft); else back();
      }, floating, () -> mrpCompositeEditor(false, draft), () -> mrpCompositeEditor(true, draft));
      if (floating) chooseLayer.run(); else push(chooseLayer);
    }, floating, () -> mrpCompositeEditor(false, draft), () -> mrpCompositeOptions(true));
  }

  private void mrpUpscaleOptions(boolean floating) {
    List<DeviceServices.Row> rows = new ArrayList<>();
    for (int scale = 1; scale <= 4; scale++) rows.add(new DeviceServices.Row(scale + "× Escala de exibição",
        scale == 1 ? "Tamanho original do buffer de quadros da lógica; ignora filtro em 1×" : "Expandir apenas largura e altura do buffer de exibição em " + scale + "x; não gera imagens de maior resolução, pode usar com filtro de reconstrução", Integer.toString(scale)));
    showMrpGraphicsChoices("Multiplicador do buffer de apresentação MRP", rows, row -> {
      new GameGraphicsSettings(this).setMrpUpscale(Integer.parseInt(row.key));
      String result = applyLiveMrpGraphics();
      if (!floating) mrpUpscaleOptions(false);
      notice("Multiplicador de apresentação MRP atualizado", row.title + "。" + result);
    }, floating, () -> mrpUpscaleOptions(false), () -> mrpGraphicsOptions(true));
  }

  private void mrpAspectOptions(boolean floating) {
    List<DeviceServices.Row> rows = Arrays.asList(
        new DeviceServices.Row("Manter proporção", "Exibir na proporção original do jogo, deixando bordas nas áreas restantes", "fit"),
        new DeviceServices.Row("Esticar para tela cheia", "Preenche a área utilizável do jogo na tela interna, a proporção da imagem pode mudar", "stretch"));
    showMrpGraphicsChoices("Proporção da tela MRP", rows, row -> {
      new GameGraphicsSettings(this).setMrpStretch("stretch".equals(row.key));
      String result = applyLiveMrpGraphics();
      if (!floating) mrpAspectOptions(false);
      notice("Proporção da tela MRP atualizada", row.title + "。" + result);
    }, floating, () -> mrpAspectOptions(false), () -> mrpGraphicsOptions(true));
  }

  private String applyLiveMrpGraphics() {
    if (mrpGame == null) return "Salvo, será usado ao reiniciar o MRP.";
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    mrpGame.setStretchToFill(graphics.isMrpStretch());
    mrpGame.updateGraphics(graphics.getMrpFilter(), graphics.getMrpUpscale());
    applyEffectiveLcdScreenFilter();
    return "Tela atual enviada, não é necessário reiniciar o jogo.";
  }

  private void gameFrameRateOptions(boolean javaGame) {
    GameFrameRateSettings settings = new GameFrameRateSettings(this);
    String selected = javaGame ? settings.getJavaMode() : settings.getSisMode();
    List<DeviceServices.Row> rows = Arrays.asList(
        new DeviceServices.Row("FPS nativo do jogo", "Usar a taxa de quadros do jogo ou de sua configuração", "native"),
        new DeviceServices.Row("30 FPS", "Até 30 fps", "30"),
        new DeviceServices.Row("60 FPS", "Até 60 fps", "60"),
        new DeviceServices.Row("Sem limite", javaGame ? "Sem limite adicional de FPS do jogo" : "Uso de taxa de quadros máxima do núcleo SIS: 255 FPS", "unlimited"));
    list(
        (javaGame ? "Java" : "SIS") + " Limite de quadros",
        rows,
        row -> {
          if (javaGame) settings.setJavaMode(row.key);
          else settings.setSisMode(row.key);
          gameFrameRateOptions(javaGame);
          notice("Configurações de FPS salvas", gameFrameRateLabel(row.key) + ", na próxima inicialização" + (javaGame ? " Java" : " SIS") + " Efeito ativo durante os jogos.");
        },
        () -> gameFrameRateOptions(javaGame));
    for (int n = 0; n < rows.size(); n++) if (rows.get(n).key.equals(selected)) select(n);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void homeSettings() {
    list(
        "Configurações da tela inicial",
        Arrays.asList(
            new DeviceServices.Row("Seis atalhos", "Apps integrados, SIS / Java instalados ou apps Android", "shortcuts"),
            new DeviceServices.Row("Estilo do relógio", homeClockName(), "clock"),
            new DeviceServices.Row(
                "Calendário lunar da tela inicial", getPreferences(0).getBoolean("home-lunar", true) ? "Exibido" : "Oculto", "lunar")),
        row -> {
          if (row.key.equals("shortcuts")) push(this::homeShortcutSettings);
          else if (row.key.equals("clock")) push(this::homeClockSettings);
          else {
            getPreferences(0)
                .edit()
                .putBoolean("home-lunar", !getPreferences(0).getBoolean("home-lunar", true))
                .apply();
            homeSettings();
          }
        },
        this::homeSettings);
  }

  private String homeClockName() {
    String style = getPreferences(0).getString("home-clock-style", "digital");
    return "analog".equals(style) ? "Relógio analógico" : "hybrid".equals(style) ? "Analógico + Digital" : "Relógio digital";
  }

  private void homeClockSettings() {
    List<DeviceServices.Row> rows =
        Arrays.asList(
            new DeviceServices.Row("Relógio digital", "Exibição de hora/minuto grande", "digital"),
            new DeviceServices.Row("Relógio analógico", "Mostrador analógico clássico", "analog"),
            new DeviceServices.Row("Analógico + Digital", "Exibir ponteiro e números simultaneamente", "hybrid"));
    list(
        "Relógio da tela inicial",
        rows,
        row -> {
          getPreferences(0).edit().putString("home-clock-style", row.key).apply();
          homeClockSettings();
        },
        this::homeClockSettings);
    String selected = getPreferences(0).getString("home-clock-style", "digital");
    for (int n = 0; n < rows.size(); n++) if (rows.get(n).key.equals(selected)) select(n);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void homeShortcutSettings() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    for (int n = 0; n < shortcuts.length; n++)
      rows.add(new DeviceServices.Row("Atalho " + (n + 1), homeShortcutTitle(n), "" + n));
    list(
        "Seis atalhos",
        rows,
        row -> push(() -> shortcutCategories(Integer.parseInt(row.key))),
        this::homeShortcutSettings);
    optionAction =
        () ->
            sheet(
                "Atalho",
                new String[] {"Alterar local selecionado", "Restaurar seis configurações padrão"},
                new Runnable[] {
                  this::accept,
                  () -> {
                    SharedPreferences.Editor editor = getPreferences(0).edit();
                    for (int n = 0; n < shortcuts.length; n++)
                      editor.remove("home-slot-key-" + n).remove("home-slot-title-" + n);
                    editor.apply();
                    homeShortcutSettings();
                  }
                });
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void saveHomeShortcut(int slot, DeviceServices.Row row) {
    getPreferences(0)
        .edit()
        .putString("home-slot-key-" + slot, row.key)
        .putString("home-slot-title-" + slot, row.title)
        .apply();
    homeShortcutSettings();
  }

  private void shortcutCategories(int slot) {
    list(
        "Atalho " + (slot + 1),
        Arrays.asList(
            new DeviceServices.Row("Aplicativos integrados", "Selecionar função no menu", "builtin"),
            new DeviceServices.Row("Aplicativos SIS / Java", "Selecionar programa ou jogo instalado", "runtime"),
            new DeviceServices.Row("Aplicativo Android", "Abrir outros aplicativos no celular", "android")),
        row -> {
          if (row.key.equals("builtin")) {
            LinkedHashSet<String> names = new LinkedHashSet<>();
            names.addAll(Arrays.asList(mainItems));
            names.addAll(Arrays.asList(tools));
            names.addAll(Arrays.asList(connections));
            names.addAll(Arrays.asList(multimedia));
            names.addAll(Arrays.asList("Relógio", "Galeria", "Vídeo", "Câmera", "Snake", "Configurações da tela inicial", "Fonte do tema", "Fundo de chamada"));
            ArrayList<DeviceServices.Row> builtins = new ArrayList<>();
            for (String name : names) builtins.add(new DeviceServices.Row(name, "Aplicativos integrados", name));
            push(
                () ->
                    list(
                        "Selecionar app nativo",
                        builtins,
                        app -> saveHomeShortcut(slot, app),
                        () -> shortcutCategories(slot)));
          } else if (row.key.equals("android")) chooseAndroidShortcut(slot);
          else chooseRuntimeShortcut(slot);
        },
        () -> shortcutCategories(slot));
  }

  private void chooseAndroidShortcut(int slot) {
    Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    ArrayList<DeviceServices.Row> apps = new ArrayList<>();
    HashSet<String> packages = new HashSet<>();
    for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
      String pkg = info.activityInfo.packageName;
      if (pkg.equals(getPackageName()) || !packages.add(pkg)) continue;
      apps.add(
          new DeviceServices.Row(
              info.loadLabel(getPackageManager()).toString(), "Aplicativo Android", "android:" + pkg));
    }
    Collections.sort(apps, (a, b) -> a.title.compareToIgnoreCase(b.title));
    push(
        () ->
            list(
                "Selecionar app Android",
                apps,
                row -> saveHomeShortcut(slot, row),
                () -> chooseAndroidShortcut(slot)));
  }

  private void chooseRuntimeShortcut(int slot) {
    requestInstalledAppsRefresh();
    showRuntimeShortcut(slot);
  }

  private void showRuntimeShortcut(int slot) {
    ArrayList<DeviceServices.Row> apps = new ArrayList<>();
    if (cachedGames != null)
      for (DeviceServices.Row app : cachedGames)
        if (app.key.startsWith("sis:") || app.key.startsWith("java:")) apps.add(app);
    list(
        "Selecionar app instalado",
        apps,
        row -> saveHomeShortcut(slot, row),
        () -> chooseRuntimeShortcut(slot),
        cachedGameIcons);
    watchInstalledCatalogPage(() -> showRuntimeShortcut(slot));
    if (!installedCatalog.isCurrent()) title.setText("Programas instalados · Lendo");
    if (installedCatalogError != null) title.setText("Programas instalados · Falha na leitura, entre novamente para tentar");
  }

  private void fontSettings() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    String[] names = ThemeTypography.names();
    for (int n = 0; n < ThemeTypography.count(); n++) {
      String key = ThemeTypography.key(n);
      rows.add(new DeviceServices.Row(names[n], key.equals(themeFont) ? "Fonte atual" : "Aplicar à interface do tema", key));
    }
    rows.add(new DeviceServices.Row("Importando arquivo de fonte…", "Selecionar fonte chinesa TTF / OTF / TTC", "import"));
    list(
        "Fonte do tema",
        rows,
        row -> {
          if (row.key.equals("import")
              || (row.key.equals("custom")
                  && !new File(getFilesDir(), "theme-font.bin").isFile())) {
            chooseAppearanceFile(true);
            return;
          }
          themeFont = row.key;
          getPreferences(0).edit().putString("theme_font", themeFont).apply();
          ThemeTypography.apply(lcd, themeFont);
          fontSettings();
          shell.invalidate();
        },
        this::fontSettings);
    for (int n = 0; n < ThemeTypography.count() && n < choices.size(); n++)
      if (choices.get(n) instanceof TextView)
        ((TextView) choices.get(n)).setTypeface(ThemeTypography.load(this, ThemeTypography.key(n)));
    select(ThemeTypography.indexOf(themeFont));
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void callBackgroundSettings() {
    boolean custom = new File(getFilesDir(), "call-background.jpg").isFile();
    list(
        "Fundo de chamada",
        Arrays.asList(
            new DeviceServices.Row("Selecionar imagem", custom ? "Usando imagem personalizada atual" : "Seguindo tema atual", "choose"),
            new DeviceServices.Row("Visualizar interface de chamada", "Visualizar plano de fundo e botões de chamada", "preview"),
            new DeviceServices.Row("Restaurar plano de fundo do tema", "Limpar apenas fundo de chamada salvo por este app", "reset")),
        row -> {
          if (row.key.equals("choose")) chooseAppearanceFile(false);
          else if (row.key.equals("preview")) push(this::callPage);
          else {
            File image = new File(getFilesDir(), "call-background.jpg");
            if (image.exists() && !image.delete()) {
              notice("Falha na restauração", "Não foi possível limpar o plano de fundo da chamada.");
              return;
            }
            callBackgroundBitmap = null;
            callBackgroundSettings();
          }
        },
        this::callBackgroundSettings);
  }

  private void chooseAppearanceFile(boolean font) {
    Intent intent =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(font ? "*/*" : "image/*");
    try {
      startActivityForResult(intent, font ? THEME_FONT_FILE : CALL_BACKGROUND_IMAGE);
    } catch (ActivityNotFoundException e) {
      notice("Seleção de arquivo", "Este dispositivo não possui um seletor de arquivos do sistema.");
    }
  }

  private void importAppearanceFile(Uri uri, boolean font) {
    final int epoch = pageEpoch;
    imageWorker.execute(
        () -> {
          File temporary =
              new File(
                  getFilesDir(), font ? "theme-font-import.bin" : "call-background-import.jpg");
          try {
            if (font) {
              try (InputStream in = getContentResolver().openInputStream(uri);
                  OutputStream out = new FileOutputStream(temporary)) {
                if (in == null) throw new IOException("Não foi possível ler a fonte");
                byte[] buffer = new byte[8192];
                int count;
                long total = 0;
                while ((count = in.read(buffer)) != -1) {
                  total += count;
                  if (total > 32L * 1024 * 1024) throw new IOException("Fonte excede 32 MiB");
                  out.write(buffer, 0, count);
                }
              }
              byte[] magic = new byte[4];
              try (InputStream in = new FileInputStream(temporary)) {
                if (in.read(magic) != 4) throw new IOException("Arquivo de fonte incompleto");
              }
              String signature = new String(magic, java.nio.charset.StandardCharsets.ISO_8859_1);
              if (!(magic[0] == 0 && magic[1] == 1 && magic[2] == 0 && magic[3] == 0)
                  && !signature.equals("OTTO")
                  && !signature.equals("ttcf")) throw new IOException("Selecione uma fonte TTF / OTF / TTC válida");
              Typeface.createFromFile(temporary);
            } else {
              Bitmap image = decodeContactOrImage(uri.toString(), 1280);
              if (image == null) throw new IOException("Não foi possível decodificar a imagem selecionada");
              try (OutputStream out = new FileOutputStream(temporary)) {
                if (!image.compress(Bitmap.CompressFormat.JPEG, 92, out))
                  throw new IOException("Falha ao salvar imagem");
              } finally {
                image.recycle();
              }
            }
            File target = new File(getFilesDir(), font ? "theme-font.bin" : "call-background.jpg");
            if (!temporary.renameTo(target)) throw new IOException("Não foi possível substituir arquivos do app; configurações originais foram mantidas");
            handler.post(
                () -> {
                  if (isDestroyed()) return;
                  if (font) {
                    ThemeTypography.clearCache();
                    themeFont = "custom";
                    getPreferences(0).edit().putString("theme_font", themeFont).apply();
                    ThemeTypography.apply(lcd, themeFont);
                  } else callBackgroundBitmap = null;
                  if (epoch == pageEpoch) {
                    if (font) fontSettings();
                    else callBackgroundSettings();
                  }
                });
          } catch (Exception | OutOfMemoryError e) {
            if (temporary.isFile()) temporary.delete();
            handler.post(
                () -> {
                  if (!isDestroyed()) notice("Falha ao importar", errorText(e));
                });
          }
        });
  }

  private boolean applyCallBackground() {
    File file = new File(getFilesDir(), "call-background.jpg");
    if (!file.isFile()) return false;
    if (callBackgroundBitmap == null)
      callBackgroundBitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
    if (callBackgroundBitmap == null) return false;
    ImageView image = new ImageView(this);
    image.setImageBitmap(callBackgroundBitmap);
    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    body.addView(image, new FrameLayout.LayoutParams(-1, -1));
    View shade = new View(this);
    shade.setBackgroundColor(0x88000000);
    body.addView(shade, new FrameLayout.LayoutParams(-1, -1));
    return true;
  }

  private Map<String, Bitmap> fileRowIcons(List<DeviceServices.Row> rows, boolean roots) {
    HashMap<String, Bitmap> icons = new HashMap<>();
    for (DeviceServices.Row row : rows) {
      String name = row.title.toLowerCase(Locale.ROOT);
      String type =
          roots
              ? "Cartão de memória"
              : row.detail.equals("Pasta")
                  ? "Arquivos"
                  : name.matches(".*\\.(sis|sisx|jar|jad)$")
                      ? "SIS / Java"
                      : name.matches(".*\\.(jpg|jpeg|png|webp|gif|bmp|heic)$")
                          ? "Galeria"
                          : name.matches(".*\\.(mp3|aac|m4a|ogg|wav|flac|amr|mid|midi)$")
                              ? "Player"
                              : name.matches(".*\\.(mp4|3gp|mkv|avi|webm|mov)$")
                                  ? "Vídeo"
                                  : name.endsWith(".swf") ? "Player Flash..." : "Notas";
      Bitmap icon = iconBitmap(type);
      if (icon != null) icons.put(row.key, icon);
    }
    return icons;
  }

  private void storageGrants() {
    List<DeviceServices.Row> roots = device.documentRoots();
    list(
        "Gerenciar autorizações de armazenamento",
        roots,
        row ->
            sheetContent(
                "Revogar autorização de diretório",
                row.title + "\n" + row.detail + "\nOs arquivos serão mantidos; este aplicativo deixará de acessar o diretório.",
                new String[] {"Revogar autorização deste diretório", "Manter"},
                new Runnable[] {
                  () -> {
                    if (device.revokeDirectoryGrant(row.key)) {
                      history.clear();
                      storageGrants();
                    }
                  },
                  () -> {}
                }),
        this::storageGrants,
        fileRowIcons(roots, true));
    foot("Revogar autorização", this::accept, "Voltar", this::back);
  }

  private Bitmap contactPlaceholder(String name) {
    Bitmap result = Bitmap.createBitmap(88, 88, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(result);
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setColor(
        Color.HSVToColor(new float[] {(name.hashCode() & 0x7fffffff) % 360, .48f, .72f}));
    canvas.drawCircle(44, 44, 43, paint);
    paint.setColor(Color.WHITE);
    paint.setTextSize(38);
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setTypeface(ThemeTypography.load(this, themeFont));
    String initial =
        name.trim().isEmpty()
            ? "?"
            : name.trim().substring(0, name.trim().offsetByCodePoints(0, 1));
    canvas.drawText(initial, 44, 44 - (paint.ascent() + paint.descent()) / 2, paint);
    return result;
  }

  private void setRowAvatar(TextView view, Bitmap image) {
    BitmapDrawable drawable = new BitmapDrawable(getResources(), image);
    drawable.setBounds(0, 0, 44, 44);
    view.setCompoundDrawables(drawable, null, null, null);
    view.setCompoundDrawablePadding(9);
  }

  private void loadContactAvatar(
      DeviceServices.Row row, int epoch, TextView item, ImageView detail) {
    imageWorker.execute(
        () -> {
          if (epoch != pageEpoch) return;
          Bitmap image = null;
          try {
            image = decodeContactOrImage(row.photoUri, 128);
          } catch (Exception | OutOfMemoryError ignored) {
          }
          if (image == null) return;
          final Bitmap result = image;
          handler.post(
              () -> {
                if (epoch != pageEpoch || isDestroyed()) {
                  result.recycle();
                  return;
                }
                if (item != null) setRowAvatar(item, result);
                if (detail != null) detail.setImageBitmap(result);
              });
        });
  }

  private Bitmap decodeContactOrImage(String source, int size) throws IOException {
    BitmapFactory.Options options = new BitmapFactory.Options();
    options.inJustDecodeBounds = true;
    try (InputStream in = device.open(source)) {
      BitmapFactory.decodeStream(in, null, options);
    }
    if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("Não foi possível reconhecer a imagem");
    options.inSampleSize = 1;
    while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > size)
      options.inSampleSize *= 2;
    options.inJustDecodeBounds = false;
    try (InputStream in = device.open(source)) {
      return BitmapFactory.decodeStream(in, null, options);
    }
  }

  private String lunarFull(Calendar date) {
    try {
      return ChineseLunarCalendar.fromGregorian(
              date.get(Calendar.YEAR),
              date.get(Calendar.MONTH) + 1,
              date.get(Calendar.DAY_OF_MONTH))
          .fullText();
    } catch (IllegalArgumentException e) {
      return "Esta data está fora do intervalo suportado pelo calendário lunar";
    }
  }

  private String lunarShort(Calendar date) {
    try {
      return ChineseLunarCalendar.fromGregorian(
              date.get(Calendar.YEAR),
              date.get(Calendar.MONTH) + 1,
              date.get(Calendar.DAY_OF_MONTH))
          .shortLabel();
    } catch (IllegalArgumentException e) {
      return "";
    }
  }

  private void themes() {
    base("Modo de tema", this::themes);
    ScrollView scroll = new ScrollView(this);
    LinearLayout rows = vertical();
    scroll.addView(rows);
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    for (int n = 0; n < ShellThemes.count(); n++) {
      final int choice = n;
      TextView item = label((n == theme ? "✓  " : "    ") + ShellThemes.name(n), 22, fg);
      item.setPadding(10, 0, 8, 0);
      Bitmap preview = ThemeIcons.load(this, ThemeIcons.defaultStyleForTheme(n), "Mensagens");
      if (preview != null) {
        BitmapDrawable drawable = new BitmapDrawable(getResources(), preview);
        drawable.setBounds(0, 0, 42, 42);
        item.setCompoundDrawables(drawable, null, null, null);
        item.setCompoundDrawablePadding(12);
      }
      rows.addView(item, new LinearLayout.LayoutParams(-1, 74));
      addChoice(
          item,
          () -> {
            theme = choice;
            getPreferences(0).edit().putInt("theme", theme).apply();
            iconCache.clear();
            applyColors();
            themes();
          });
    }
    TextView style = label("Estilo de ícones  ›", 24, fg);
    style.setPadding(12, 0, 0, 0);
    rows.addView(style, new LinearLayout.LayoutParams(-1, 60));
    addChoice(style, () -> push(this::iconStyles));
    TextView background = label("Fundo personalizado  ›", 24, fg);
    background.setPadding(12, 0, 0, 0);
    rows.addView(background, new LinearLayout.LayoutParams(-1, 60));
    addChoice(background, () -> push(this::backgroundSettings));
    TextView font = label("Configurações de fonte  ›  " + ThemeTypography.name(themeFont), 23, fg);
    font.setPadding(12, 0, 0, 0);
    rows.addView(font, new LinearLayout.LayoutParams(-1, 60));
    addChoice(font, () -> push(this::fontSettings));
    TextView corners = label("Cantos arredondados da tela  ›  " + lcdCornerRadius, 23, fg);
    corners.setPadding(12, 0, 0, 0);
    rows.addView(corners, new LinearLayout.LayoutParams(-1, 60));
    addChoice(corners, () -> push(this::lcdCornerSettings));
    TextView material = label("Textura e estilo LCD  ›", 23, fg);
    material.setPadding(12, 0, 0, 0);
    rows.addView(material, new LinearLayout.LayoutParams(-1, 60));
    addChoice(material, () -> push(this::lcdScreenFilterSettings));
    select(theme);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void setLcdCornerRadius(int radius) {
    lcdCornerRadius = LcdAppearancePolicy.normalizeRadius(radius);
    getPreferences(0).edit().putInt("lcd-corner-radius", lcdCornerRadius).apply();
    lcd.invalidateOutline();
    lcd.invalidate();
  }

  private void lcdCornerSettings() {
    base("Cantos arredondados", this::lcdCornerSettings);
    LinearLayout form = vertical();
    form.setPadding(12, 12, 12, 12);
    TextView value = label("Raio dos cantos  " + lcdCornerRadius, 25, fg);
    form.addView(value, new LinearLayout.LayoutParams(-1, 44));
    SeekBar slider = new SeekBar(this);
    slider.setContentDescription("Raio dos cantos da tela");
    slider.setMax(LcdAppearancePolicy.MAX_RADIUS);
    slider.setProgress(lcdCornerRadius);
    form.addView(slider, new LinearLayout.LayoutParams(-1, 48));
    TextView guide = label("0 para cantos retos; arraste ou use as teclas esquerda/direita para ajustar. Aplicado em tempo real em todo o LCD, salvo automaticamente, mantido após rotação.", 20, fg);
    form.addView(guide, new LinearLayout.LayoutParams(-1, -2));
    body.addView(form, new FrameLayout.LayoutParams(-1, -1));
    slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar bar, int progress, boolean user) {
        if (!user) return;
        setLcdCornerRadius(progress);
        value.setText("Raio dos cantos  " + lcdCornerRadius);
      }
      public void onStartTrackingTouch(SeekBar bar) {}
      public void onStopTrackingTouch(SeekBar bar) {}
    });
    pageDirection = direction -> {
      if ("LEFT".equals(direction) || "RIGHT".equals(direction)) {
        setLcdCornerRadius(lcdCornerRadius + ("LEFT".equals(direction) ? -1 : 1));
        slider.setProgress(lcdCornerRadius);
        value.setText("Raio dos cantos  " + lcdCornerRadius);
      }
    };
    foot("Padrão", () -> {
      setLcdCornerRadius(LcdAppearancePolicy.DEFAULT_RADIUS);
      slider.setProgress(lcdCornerRadius);
      value.setText("Raio dos cantos  " + lcdCornerRadius);
    }, "Voltar", this::back);
  }

  private void iconStyles() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Seguir tema", "O tema altera esquema de cores e ícones", "auto"));
    String[] keys = ThemeIcons.styleKeys();
    String[] names = ThemeIcons.displayNames();
    for (int i = 0; i < keys.length; i++)
      rows.add(
          new DeviceServices.Row(
              names[i], keys[i].equals(iconStyle) ? "Estilo de ícones atual" : "Estilo de ícones independente", keys[i]));
    HashMap<String, Bitmap> previews = new HashMap<>();
    for (DeviceServices.Row row : rows) {
      String key = "auto".equals(row.key) ? ThemeIcons.defaultStyleForTheme(theme) : row.key;
      Bitmap icon = ThemeIcons.load(this, key, "Mensagens");
      if (icon != null) previews.put(row.key, icon);
    }
    list(
        "Estilo de ícones",
        rows,
        row -> {
          iconStyle = row.key;
          getPreferences(0).edit().putString("icon-style", iconStyle).apply();
          iconCache.clear();
          ThemeIcons.clearCache();
          iconStyles();
        },
        this::iconStyles,
        previews);
    for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(iconStyle)) select(i);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void handsetSettings() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    if (handset.isFrameless()) rows.add(new DeviceServices.Row(
        "Editar tela e teclas virtuais", "Arrastar, redimensionar pelos cantos, transparência, exibir/ocultar", "edit-frameless"));
    for (HandsetModel model : HandsetModel.all())
      rows.add(
          new DeviceServices.Row(
              model.label, model == handset ? "Modelo de celular atual" : model.powerHint(), model.id));
    list(
        "Aparência do aparelho",
        rows,
        row -> {
          if ("edit-frameless".equals(row.key)) { shell.framelessView.setEditing(true); return; }
          HandsetModel next = HandsetModel.fromId(row.key);
          if (handset == next) { handsetSettings(); return; }
          if (runtimePackageBusy) {
            notice("Processando pacote de software", "Aguarde a instalação ou desinstalação terminar antes de trocar de aparelho.");
            return;
          }
          boolean familyChanged = handset.isQd() != next.isQd();
          if (familyChanged) {
            dismissOverlay();
            discardTaskSessions();
            releaseContent();
            releaseBackdrop();
            history.clear();
            folderSelections.clear();
          }
          shell.framelessView.setEditing(false);
          shell.resetFeedback();
          handset = next;
          getPreferences(0).edit().putString("handset-model", handset.id).apply();
          if (familyChanged) {
            eka = new EkaRuntime(this, handset.isQd()
                ? EkaRuntime.Profile.NGAGE_QD : EkaRuntime.Profile.NOKIA_5320);
            cachedGames = null;
            cachedGameIcons = Collections.emptyMap();
            installedCatalogPageRefresh = null;
            installedCatalog.invalidate();
            installedCatalogError = null;
            applyColors();
          }
          applyHandsetOrientation();
          shell.setContentDescription(handset.label + " Carcaça, " + handset.powerHint());
          shell.requestLayout();
          shell.invalidate();
          if (familyChanged) { home(); requestInstalledAppsRefresh(); }
          else handsetSettings();
        },
        this::handsetSettings);
    for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(handset.id)) select(i);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void vibrationSettings() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Ativar vibração das teclas", keyVibration ? "Configurações atuais · Seguir feedback tátil do sistema" : "Selecionar Ligado", "on"));
    rows.add(new DeviceServices.Row("Desativar vibração das teclas", keyVibration ? "Selecionar Desligado" : "Configurações atuais", "off"));
    list(
        "Vibração das teclas",
        rows,
        row -> {
          keyVibration = "on".equals(row.key);
          getPreferences(0).edit().putBoolean("key-vibration", keyVibration).apply();
          shell.setHapticFeedbackEnabled(keyVibration);
          if (keyVibration) keyHaptic(false);
          vibrationSettings();
        },
        this::vibrationSettings);
    select(keyVibration ? 0 : 1);
    foot("Aplicativo", this::accept, "Voltar", this::back);
  }

  private void showHandsetGuide() {
    if (handset.isFrameless()) { shell.framelessView.setEditing(true); return; }
    if (handsetGuide != null) return;
    shell.cancelHold();
    handsetGuide =
        new HandsetGuideView(
            this,
            handset,
            () -> {
              if (handsetGuide == null) return;
              shell.removeView(handsetGuide);
              handsetGuide = null;
              getPreferences(0).edit().putBoolean("handset-guide-seen", true).apply();
              if (powered && !booting && overlay == null && !choices.isEmpty()) select(index);
              shell.requestLayout();
            });
    shell.addView(handsetGuide);
    shell.requestLayout();
  }

  private void soundSettings() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(
        new DeviceServices.Row("Vibração das teclas", keyVibration ? "Ativado · Selecione para configurar" : "Desativado · Selecione para configurar", "vibration"));
    rows.add(
        new DeviceServices.Row(
            "Interruptor geral de efeitos sonoros clássicos", soundEffects.isEnabled() ? "Ativado · Selecione para desativar" : "Desativado · Selecione para ativar", "toggle"));
    rows.add(
        new DeviceServices.Row(
            "Som das teclas", soundEffects.isKeyEnabled() ? "Ativado · Teclas do corpo e discagem" : "Desativado · Selecione para ativar", "keys"));
    rows.add(
        new DeviceServices.Row(
            "Som de operação",
            soundEffects.isOperationEnabled() ? "Ativado · Menu, confirmação e voltar" : "Desativado · Selecione para ativar",
            "operations"));
    rows.add(
        new DeviceServices.Row(
            "Selecionar som das teclas", soundEffects.getScheme(soundEffects.getKeySchemeId()).title, "key-scheme"));
    rows.add(
        new DeviceServices.Row(
            "Selecionar som de operação",
            soundEffects.getScheme(soundEffects.getOperationSchemeId()).title,
            "operation-scheme"));
    rows.add(new DeviceServices.Row("Importar som curto local", "PCM WAV de no máximo 2 segundos; fonte fornecida pelo importador", "import"));
    rows.add(new DeviceServices.Row("Fonte de áudio e notas de sobreposição", "Distingue som original do 5320, som reutilizado de cena e som sintetizado", "sources"));
    rows.add(new DeviceServices.Row("Ouvir som das teclas", "Testar som dos botões do dispositivo separadamente", "key-preview"));
    rows.add(new DeviceServices.Row("Ouvir som de confirmação", "Testar som de navegação do menu separadamente", "confirm"));
    rows.add(new DeviceServices.Row("Ouvir melodia clássica", "Melodia sintetizada do Nokia Tune", "tune"));
    rows.add(new DeviceServices.Row("Som do aplicativo", muted ? "Silenciado · Selecione para ativar" : "Ativado · Selecione para silenciar", "mute"));
    rows.add(new DeviceServices.Row("Diagnóstico de som", "Ver volume de mídia, mudo e estado de ligar/desligar", "diagnostics"));
    list(
        "Configurações de som",
        rows,
        row -> {
          switch (row.key) {
            case "vibration":
              push(this::vibrationSettings);
              return;
            case "key-scheme":
              push(() -> soundSchemes(true));
              return;
            case "operation-scheme":
              push(() -> soundSchemes(false));
              return;
            case "import":
              chooseSoundFile();
              return;
            case "sources":
              notice("Fonte de áudio e notas de sobreposição", NokiaSoundCatalog.COVERAGE_NOTICE);
              return;
            case "toggle":
              soundEffects.setEnabled(!soundEffects.isEnabled());
              playEffect(NokiaSoundEffects.Effect.CONFIRM);
              soundSettings();
              return;
            case "keys":
              soundEffects.setKeyEnabled(!soundEffects.isKeyEnabled());
              if (soundEffects.isKeyEnabled()) playKeySound();
              soundSettings();
              return;
            case "operations":
              soundEffects.setOperationEnabled(!soundEffects.isOperationEnabled());
              playEffect(NokiaSoundEffects.Effect.CONFIRM);
              soundSettings();
              return;
            case "mute":
              setMuted(!muted);
              soundSettings();
              return;
            case "diagnostics":
              notice(
                  "Diagnóstico de som",
                  "Som das teclas:"
                      + audioBlockMessage(soundEffects.getKeyBlockReason())
                      + "\n\nSons de operação:"
                      + audioBlockMessage(soundEffects.getOperationBlockReason())
                      + "\n\nSons de teclas e operações seguem o volume de mídia, ajustáveis pelas teclas de volume; pré-escuta de melodias segue o tom de toque. Sons de teclas do método de entrada do sistema são gerenciados por ele mesmo.");
              return;
            default:
              NokiaSoundEffects.Effect effect =
                  "key-preview".equals(row.key)
                      ? NokiaSoundEffects.Effect.KEY
                      : "tune".equals(row.key)
                          ? NokiaSoundEffects.Effect.RINGTONE
                          : NokiaSoundEffects.Effect.CONFIRM;
              NokiaSoundEffects.PlaybackBlockReason reason = soundEffects.getBlockReason(effect);
              if (reason != NokiaSoundEffects.PlaybackBlockReason.NONE)
                notice("Som não reproduzido", audioBlockMessage(reason));
              else if (!soundEffects.play(effect))
                notice("Som não reproduzido", "Dispositivo de áudio indisponível no momento. Tente novamente mais tarde. Verifique o volume e os interruptores no diagnóstico de som.");
          }
        },
        this::soundSettings);
  }

  private void soundSchemes(boolean keys) {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    String selected = keys ? soundEffects.getKeySchemeId() : soundEffects.getOperationSchemeId();
    for (NokiaSoundCatalog.Scheme scheme : soundEffects.getCatalog())
      rows.add(
          new DeviceServices.Row(
              (scheme.id.equals(selected) ? "✓ " : "") + scheme.title,
              scheme.description,
              scheme.id));
    list(
        keys ? "Esquema de som das teclas" : "Esquema de som de operação",
        rows,
        row -> {
          NokiaSoundCatalog.Scheme scheme = soundEffects.getScheme(row.key);
          String details =
              scheme.description
                  + "\n\n"
                  + scheme.mappingSummary()
                  + "\n\nOrigem:"
                  + scheme.source
                  + "\n\nAviso de direitos:"
                  + scheme.rights;
          ArrayList<String> labels = new ArrayList<>(Arrays.asList("Usar este esquema", "Ouvir", "Voltar"));
          ArrayList<Runnable> callbacks = new ArrayList<>();
          callbacks.add(
              () -> {
                boolean applied =
                    keys
                        ? soundEffects.setKeyScheme(scheme.id)
                        : soundEffects.setOperationScheme(scheme.id);
                if (applied) {
                  soundSchemes(keys);
                  previewSoundScheme(scheme.id, keys);
                }
              });
          callbacks.add(() -> previewSoundScheme(scheme.id, keys));
          callbacks.add(() -> {});
          if (scheme.imported) {
            labels.add("Remover cópia importada");
            callbacks.add(
                () -> {
                  if (soundEffects.removeImportedScheme(scheme.id)) soundSchemes(keys);
                });
          }
          sheetContent(
              scheme.title,
              details,
              labels.toArray(new String[0]),
              callbacks.toArray(new Runnable[0]));
        },
        () -> soundSchemes(keys));
    for (int i = 0; i < rows.size(); i++) if (rows.get(i).key.equals(selected)) select(i);
  }

  private void previewSoundScheme(String id, boolean keys) {
    NokiaSoundEffects.Effect effect =
        keys ? NokiaSoundEffects.Effect.KEY : NokiaSoundEffects.Effect.CONFIRM;
    NokiaSoundEffects.PlaybackBlockReason reason = soundEffects.getBlockReason(effect);
    if (reason != NokiaSoundEffects.PlaybackBlockReason.NONE)
      notice("Demonstração não reproduzida", audioBlockMessage(reason));
    else if (!soundEffects.previewScheme(id, effect)) notice("Demonstração não reproduzida", "Este som não pode ser carregado no momento, escolha outra opção.");
  }

  private void chooseSoundFile() {
    Intent intent =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("audio/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try {
      startActivityForResult(intent, SOUND_FILE);
    } catch (ActivityNotFoundException error) {
      notice("Importar som curto", "Seletor de arquivos do sistema indisponível.");
    }
  }

  private void importSoundFile(Uri uri) {
    base("Importar som curto", this::soundSettings);
    textPage("Importando áudio curto WAV…\n\nSuporta PCM16 WAV de até 2 segundos. Após a importação, pode ser definido como som de tecla ou de operação. A fonte original não será verificada ou modificada.");
    int epoch = pageEpoch;
    worker.execute(
        () -> {
          try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Não foi possível ler o arquivo selecionado");
            String label = uri.getLastPathSegment();
            String id =
                soundEffects.importLocalWave(
                    input,
                    label == null ? "Sons curtos locais" : new File(label).getName(),
                    "Áudio local selecionado pelo usuário; origem e direitos de uso são de responsabilidade de quem importou, sem verificação de autenticidade original.");
            handler.post(
                () -> {
                  if (epoch == pageEpoch) {
                    soundSettings();
                    notice("Importação concluída", "Som curto salvo. Selecione e teste em \"Selecionar tom de tecla\" ou \"Selecionar tom de operação\".\nO esquema atual não foi alterado automaticamente.");
                  }
                });
          } catch (Exception error) {
            handler.post(
                () -> {
                  if (epoch == pageEpoch) {
                    soundSettings();
                    notice("Falha ao importar", errorText(error));
                  }
                });
          }
        });
  }

  private String audioBlockMessage(NokiaSoundEffects.PlaybackBlockReason reason) {
    switch (reason) {
      case NONE:
        return "Reproduzível, segue o volume de mídia do celular.";
      case MASTER_DISABLED:
        return "O interruptor geral de efeitos sonoros clássicos está desligado.";
      case CATEGORY_DISABLED:
        return "O som desta categoria está desligado.";
      case APP_MUTED:
        return "O aplicativo está no modo silencioso, ative o som do aplicativo.";
      case MEDIA_VOLUME_ZERO:
        return "O volume de mídia do celular está em 0, use as teclas de volume para aumentá-lo.";
      case RING_VOLUME_ZERO:
        return "O volume do toque do celular está em 0. Aumente o volume do toque nas configurações de som do sistema antes de ouvir a melodia.";
      case DEVICE_SILENT:
        return "O celular está no modo silencioso ou vibratório, mude o modo de toque do sistema.";
      case DO_NOT_DISTURB:
        return "O modo Não Perturbe do celular está bloqueando os sons de notificação.";
      case ACTIVITY_PAUSED:
        return "O aplicativo não está em primeiro plano no momento.";
      case RELEASED:
      case AUDIO_UNAVAILABLE:
      default:
        return "Dispositivo de áudio temporariamente indisponível.";
    }
  }

  private void setMuted(boolean value) {
    muted = value;
    getPreferences(0).edit().putBoolean("muted", muted).apply();
    if (mrpGame != null) mrpGame.setMuted(muted);
    if (brickGame != null) brickGame.setMuted(muted);
    soundEffects.setMuted(muted);
    if (mediaPanel != null) mediaPanel.setMuted(muted);
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values()) {
      if (snapshot.media != null) snapshot.media.setMuted(muted);
      if (snapshot.mrp != null) snapshot.mrp.setMuted(muted);
      if (snapshot.brick != null) snapshot.brick.setMuted(muted);
    }
    if (bootPlayer != null) bootPlayer.setVolume(muted ? 0 : 1, muted ? 0 : 1);
  }

  private void profiles() {
    base("Perfis", this::profiles);
    List<DeviceServices.Row> rows =
        Arrays.asList(
            new DeviceServices.Row("Padrão", "Restaurar som interno do aplicativo", "normal"),
            new DeviceServices.Row("Sem som", "Desativar sons de inicialização e mídia", "silent"));
    list(
        "Perfis",
        rows,
        row -> {
          setMuted(row.key.equals("silent"));
          notice("Perfis", muted ? "Sons do aplicativo desativados. O volume de chamadas do sistema e notificações é gerenciado pelo Android." : "Sons do aplicativo ativados.");
        },
        this::profiles);
  }

  private void displayPage() {
    base("Exibição", this::displayPage);
    LinearLayout form = form();
    TextView text = label("Brilho da tela", 26, fg);
    form.addView(text, new LinearLayout.LayoutParams(-1, 55));
    SeekBar brightness = new SeekBar(this);
    brightness.setMax(100);
    brightness.setProgress(getPreferences(0).getInt("brightness", 70));
    form.addView(brightness, new LinearLayout.LayoutParams(-1, 60));
    brightness.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar b, int value, boolean user) {
            WindowManager.LayoutParams attrs = getWindow().getAttributes();
            attrs.screenBrightness = Math.max(.05f, value / 100f);
            getWindow().setAttributes(attrs);
            getPreferences(0).edit().putInt("brightness", value).apply();
          }

          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}
        });
    foot("Temas", () -> push(this::themes), "Voltar", this::back);
  }

  private void address() {
    webPage(null);
  }

  private void webPage(String url) {
    webPage(url, false);
  }

  private void webPage(String url, boolean flashHome) {
    if (flashHome) {
      flashPage();
      return;
    }
    final String browserTaskId = "browser";
    if (taskSessions.containsKey(browserTaskId)) {
      if (!browserTaskId.equals(activeTaskId)) switchToTask(browserTaskId);
      if (browser != null) {
        if (url != null && !url.isEmpty()) browser.open(url);
        return;
      }
    }
    base("Navegador", () -> webPage(url));
    setBrowserImeEnabled(false);
    final BrowserPanel[] owner = new BrowserPanel[1];
    BrowserPanel panel =
        new BrowserPanel(
            this,
            new BrowserPanel.Host() {
              private boolean isCurrentPanel() {
                return owner[0] != null && browser == owner[0];
              }

              @Override
              public void onUserOperation() {
                if (isCurrentPanel()) playEffect(NokiaSoundEffects.Effect.CONFIRM);
              }

              @Override
              public void showMessage(String heading, String message) {
                if (isCurrentPanel()) notice(heading, message);
              }

              @Override
              public void onTitleChanged(String value) {
                if (!isCurrentPanel() || title == null) return;
                String display = value == null || value.trim().isEmpty() ? "Navegador" : value.trim();
                title.setText(display);
                TaskSession session = taskSessions.get(browserTaskId);
                if (session != null) session.updateTitle(display);
              }

              @Override
              public void onManualImeChanged(boolean enabled) {
                if (isCurrentPanel()) setBrowserImeEnabled(enabled);
              }

              @Override
              public void onFullscreenChanged(boolean fullscreen) {
                if (!isCurrentPanel()) return;
                retainedBrowserFullscreen.put(browserTaskId, fullscreen);
                setBrowserLcdFullscreen(fullscreen);
              }

              @Override
              public void onOrientationRequested(boolean landscape) {
                if (isCurrentPanel()) setMediaOrientation(landscape);
              }

              @Override
              public void onExitRequested() {
                if (!isCurrentPanel()) return;
                browser = null;
                browserHeld = "";
                browserLastFocus = null;
                setBrowserImeEnabled(false);
                finishTask(browserTaskId);
                resetMediaDisplay();
                back();
              }
            });
    owner[0] = panel;
    browser = panel;
    body.addView(browser, new FrameLayout.LayoutParams(-1, -1));
    registerTask(
        browserTaskId,
        TaskSession.Kind.BROWSER,
        "Navegador",
        iconBitmap("Navegador"));
    retainedBrowserFullscreen.put(browserTaskId, false);
    updateBackdropPlayback();
    if (url != null && !url.isEmpty()) browser.open(url);
    optionAction =
        () -> {
          if (browser != null) browser.showMenu();
        };
    foot("Opções", optionAction, "Voltar", this::back);
  }

  private void flashPage() {
    if (flashPlayer != null && flashPlayer.isRunning()) return;
    if (resumeRetainedShellResource("flash")) return;
    base("Player Flash", this::flashPage);
    setBrowserImeEnabled(false);
    final String flashTaskId = "flash";
    final FlashPanel[] owner = new FlashPanel[1];
    FlashPanel panel = new FlashPanel(this, new FlashPanel.Host() {
      private boolean isCurrentPanel() {
        return owner[0] != null && flashPlayer == owner[0];
      }

      @Override
      public void onOpenLocalRequested() {
        if (!isCurrentPanel()) return;
        chooseLcdFile("swf", (name, key) -> {
          if (isCurrentPanel()) openFlashFile(name, key);
        });
      }

      @Override
      public void onExitRequested() {
        if (!isCurrentPanel()) return;
        flashPlayer = null;
        browserHeld = "";
        browserLastFocus = null;
        finishTask(flashTaskId);
        resetMediaDisplay();
        back();
      }

      @Override
      public void onOrientationRequested(boolean landscape) {
        if (isCurrentPanel()) setMediaOrientation(landscape);
      }

      @Override
      public void onTitleChanged(String value) {
        if (!isCurrentPanel()) return;
        String display = value == null || value.trim().isEmpty() ? "Player Flash" : value.trim();
        if (title != null) title.setText(display);
        TaskSession session = taskSessions.get(flashTaskId);
        if (session != null) session.updateTitle(display);
      }

      @Override
      public void onUserOperation() {
        if (isCurrentPanel()) playEffect(NokiaSoundEffects.Effect.CONFIRM);
      }

      @Override
      public void showMessage(String heading, String message) {
        if (isCurrentPanel()) notice(heading, message);
      }
    });
    owner[0] = panel;
    flashPlayer = panel;
    body.addView(panel, new FrameLayout.LayoutParams(-1, -1));
    registerTask(flashTaskId, TaskSession.Kind.SHELL, "Player Flash", iconBitmap("Player Flash"));
    if (resumed) panel.onResume();
    else panel.onPause();
    optionAction = () -> {
      if (flashPlayer == panel) panel.showMenu();
    };
    foot("Opções", optionAction, "Voltar", this::back);
    updateBackdropPlayback();
  }

  private void openFlashFile(String name, String key) {
    if (key == null || key.isEmpty()) return;
    if (flashPlayer == null || !flashPlayer.isRunning()) flashPage();
    if (flashPlayer == null) return;
    Uri uri = Uri.parse(key);
    if ("content".equalsIgnoreCase(uri.getScheme())) flashPlayer.openLocalDocument(uri);
    else if ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
      flashPlayer.open(key);
    else if ("file".equalsIgnoreCase(uri.getScheme())) flashPlayer.openLocal(new File(uri.getPath()));
    else flashPlayer.openLocal(new File(key));
  }

  private void chooseLcdFile(String extension, LcdFilePicker.Selection selection) {
    dismissOverlay();
    final int epoch = pageEpoch;
    ArrayList<MediaImportPicker.Root> roots = new ArrayList<>();
    roots.add(new MediaImportPicker.Root("Arquivos do celular · Diretório do aplicativo",
        device.defaultFilesDirectory().getAbsolutePath(), false));
    try {
      roots.add(new MediaImportPicker.Root("F: Memória do telefone",
          PhoneStorage.primaryRoot().getAbsolutePath(), true));
    } catch (IOException | SecurityException ignored) {
    }
    for (EkaRuntime.Drive drive : eka.driveRoots())
      roots.add(new MediaImportPicker.Root(drive.letter + ": " + drive.label,
          drive.root.getAbsolutePath(), false));
    for (DeviceServices.Row row : device.documentRoots())
      roots.add(new MediaImportPicker.Root(row.title + " · Diretório autorizado", row.key, false));
    LcdFilePicker picker = new LcdFilePicker(this, device, worker, handler,
        new MediaImportPicker.Host() {
          @Override
          public boolean isCurrent() {
            return powered && epoch == pageEpoch;
          }

          @Override
          public void show(String heading, String path, String[] labels, Runnable[] actions,
              Runnable backAction, Runnable dismissed) {
            if (!isCurrent()) return;
            overlayCancel = null;
            sheetContent(heading, path, labels, actions);
            overlayMenuBack = backAction;
            overlayCancel = dismissed;
          }

          @Override
          public void close() {
            if (isCurrent()) dismissOverlay();
          }
        }, roots, extension, selection);
    picker.open();
  }

  private void setBrowserImeEnabled(boolean enabled) {
    Window window = getWindow();
    if (enabled) {
      window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    } else {
      InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
      if (input != null && shell != null) input.hideSoftInputFromWindow(shell.getWindowToken(), 0);
      window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    }
    window.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
  }

  private ArrayList<TaskSession> liveTaskSessions() {
    ArrayList<TaskSession> live = new ArrayList<>();
    Iterator<Map.Entry<String, TaskSession>> entries = taskSessions.entrySet().iterator();
    while (entries.hasNext()) {
      Map.Entry<String, TaskSession> entry = entries.next();
      TaskSession session = entry.getValue();
      boolean available = session.isLive();
      if (session.kind == TaskSession.Kind.BROWSER) {
        Object view =
            entry.getKey().equals(activeTaskId) ? browser : retainedTaskViews.get(entry.getKey());
        if (view instanceof BrowserPanel) {
          session.updateTitle(((BrowserPanel) view).getCurrentTitle());
          available &= ((BrowserPanel) view).isRunning();
        } else available = false;
      } else if (session.kind == TaskSession.Kind.SYMBIAN) {
        available &= nativeRunning;
      } else if (session.kind == TaskSession.Kind.JAVA) {
        available &= javaRunning;
      } else if (session.kind == TaskSession.Kind.SHELL) {
        available &= entry.getKey().equals(activeTaskId) || retainedShellTasks.containsKey(entry.getKey());
      }
      if (!available) {
        session.finish();
        entries.remove();
        retainedTaskViews.remove(entry.getKey());
        retainedTaskIcons.remove(entry.getKey());
        retainedBrowserFullscreen.remove(entry.getKey());
        if (entry.getKey().equals(activeTaskId)) activeTaskId = "";
      } else live.add(session);
    }
    return live;
  }

  private void releaseTaskInputForOverlay() {
    if (shell != null) shell.cancelHold();
    TaskSession session = taskSessions.get(activeTaskId);
    if (session != null) session.releaseInput();
    if (browser != null) browser.releaseInputForOverlay();
    if (flashPlayer != null) flashPlayer.releaseInputForOverlay();
    browserHeld = "";
    releaseRuntimeInput();
    releaseMrpInput();
    if (mrpGame != null) mrpGame.onHostPause();
    if (portableGames != null) portableGames.setOverlayPaused(true);
    releaseBrickInput();
    if (!mediaHeld.isEmpty()) {
      if (mediaPanel != null) mediaPanel.handleKey(mediaHeld, false);
      mediaHeld = "";
    }
  }

  private void showTaskSwitcher() {
    cancelMenuNavigation();
    if (!powered || booting || overlay != null) return;
    ArrayList<TaskSession> tasks = liveTaskSessions();
    if (tasks.isEmpty()) {
      notice("Tarefas em segundo plano", "Não há aplicativos ou jogos para alternar no momento.");
      return;
    }
    dismissOverlay();
    releaseTaskInputForOverlay();
    if (brickGame != null) brickGame.onHostPause();
    taskSwitcherSnapshot.clear();
    taskSwitcherSnapshot.addAll(tasks);
    taskSwitcherOpen = true;
    overlay = new FrameLayout(this);
    overlay.setClickable(true);
    overlay.setFocusable(true);
    overlay.setBackgroundColor(0x77000000);
    overlay.setOnClickListener(v -> dismissTaskSwitcher());
    lcd.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

    LinearLayout panel = vertical();
    panel.setPadding(7, 4, 7, 3);
    panel.setBackground(gradient(top, bottom));
    panel.setOnClickListener(v -> {});
    int footerHeight =
        left != null
                && left.getParent() instanceof View
                && ((View) left.getParent()).getVisibility() == View.VISIBLE
            ? 40
            : 0;
    FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(-1, 112, Gravity.BOTTOM);
    panelParams.bottomMargin = footerHeight;
    overlay.addView(panel, panelParams);

    TextView heading = label("Tarefas em segundo plano", 17, fg);
    heading.setTypeface(ThemeTypography.load(MainActivity.this, themeFont), Typeface.BOLD);
    panel.addView(heading, new LinearLayout.LayoutParams(-1, 21));
    HorizontalScrollView strip = new HorizontalScrollView(this);
    strip.setHorizontalScrollBarEnabled(false);
    strip.setFillViewport(false);
    panel.addView(strip, new LinearLayout.LayoutParams(-1, 66));
    LinearLayout row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER_VERTICAL);
    strip.addView(row, new HorizontalScrollView.LayoutParams(-2, -1));

    taskSwitcherIndex = 0;
    for (int i = 0; i < tasks.size(); i++) {
      TaskSession session = tasks.get(i);
      if (session.id.equals(activeTaskId)) taskSwitcherIndex = i;
      LinearLayout tile = vertical();
      tile.setGravity(Gravity.CENTER);
      tile.setPadding(2, 1, 2, 1);
      tile.setFocusable(true);
      tile.setFocusableInTouchMode(true);
      tile.setTag("task-switcher-item");
      tile.setContentDescription(
          session.title() + (session.state() == TaskSession.State.FOREGROUND ? ", primeiro plano" : ", segundo plano"));
      LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(66, -1);
      tileParams.rightMargin = 3;
      row.addView(tile, tileParams);
      Bitmap icon = retainedTaskIcons.get(session.id);
      if (icon == null)
        icon =
            taskIcon(session.id, session.kind == TaskSession.Kind.BROWSER ? "Navegador" : "SIS / Java");
      Icon glyph = new Icon(session.title(), false, icon);
      tile.addView(glyph, new LinearLayout.LayoutParams(48, 42));
      TextView caption = label(shorten(session.title(), 8), 13, fg);
      caption.setGravity(Gravity.CENTER);
      caption.setSingleLine(true);
      caption.setEllipsize(TextUtils.TruncateAt.END);
      tile.addView(caption, new LinearLayout.LayoutParams(-1, 19));
      final int position = i;
      tile.setOnFocusChangeListener(
          (v, focused) -> {
            if (focused) {
              taskSwitcherIndex = position;
              for (int child = 0; child < row.getChildCount(); child++) {
                View item = row.getChildAt(child);
                item.setBackground(item == v ? gradient(0xffd9f3eb, accent) : null);
              }
            }
          });
      tile.setOnClickListener(
          v -> {
            taskSwitcherIndex = position;
            activateSelectedTask();
          });
    }
    TextView hint = label("◀ / ▶ Seleção · OK Alterna · C Limpa/Sair", 12, fg);
    hint.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    panel.addView(hint, new LinearLayout.LayoutParams(-1, 18));
    if (row.getChildCount() > 0) {
      row.getChildAt(taskSwitcherIndex).requestFocusFromTouch();
      strip.post(
          () ->
              strip.smoothScrollTo(Math.max(0, taskSwitcherIndex * 69 - strip.getWidth() / 2), 0));
    }
  }

  private void dismissTaskSwitcher() {
    if (!taskSwitcherOpen) return;
    dismissOverlay();
  }

  private void moveTaskSwitcher(int delta) {
    if (!taskSwitcherOpen || overlay == null) return;
    ArrayList<View> items = new ArrayList<>();
    for (View view : overlay.getFocusables(View.FOCUS_FORWARD))
      if ("task-switcher-item".equals(view.getTag())) items.add(view);
    if (items.isEmpty()) return;
    taskSwitcherIndex = TaskPolicy.moveSelection(taskSwitcherIndex, items.size(), delta);
    View selected = items.get(taskSwitcherIndex);
    selected.requestFocusFromTouch();
    selected.requestRectangleOnScreen(
        new Rect(0, 0, selected.getWidth(), selected.getHeight()), true);
  }

  private void switchToTask(String id) {
    TaskSession session = taskSessions.get(id);
    if (session == null || !session.isLive()) {
      dismissTaskSwitcher();
      notice("Tarefa concluída", "O programa foi encerrado e a barra de tarefas foi atualizada.");
      return;
    }
    if (id.equals(activeTaskId)) {
      dismissTaskSwitcher();
      return;
    }
    dismissTaskSwitcher();
    retainShellPageForEnd();
    parkActiveTask();
    if (session.kind == TaskSession.Kind.SHELL) {
      ShellTaskSnapshot snapshot = retainedShellTasks.remove(id);
      if (snapshot == null || snapshot.destroyed) {
        finishTask(id);
        notice("Tarefa concluída", "Esta página foi liberada.");
        return;
      }
      releaseContent();
      for (int child = lcd.getChildCount() - 1; child >= 0; child--)
        if (lcd.getChildAt(child) != themeBackdrop) lcd.removeViewAt(child);
      activeTaskId = id;
      session.foreground();
      applyEffectiveLcdScreenFilter();
      snapshot.restore();
      updateBackdropPlayback();
      return;
    }
    View retained = retainedTaskViews.get(id);
    if (session.kind == TaskSession.Kind.BROWSER) {
      if (!(retained instanceof BrowserPanel) || !((BrowserPanel) retained).isRunning()) {
        finishTask(id);
        notice("Sessão do navegador encerrada", "Não foi possível restaurar a visualização da página web liberada.");
        return;
      }
      base("Navegador", () -> switchToTask(id));
      retainedTaskViews.remove(id);
      browser = (BrowserPanel) retained;
      activeTaskId = id;
      session.foreground();
      applyEffectiveLcdScreenFilter();
      body.addView(browser, new FrameLayout.LayoutParams(-1, -1));
      title.setText(session.title());
      optionAction =
          () -> {
            if (browser != null) browser.showMenu();
          };
      foot("Opções", optionAction, "Voltar", this::back);
      boolean fullscreen = Boolean.TRUE.equals(retainedBrowserFullscreen.get(id));
      Integer rotation = retainedBrowserRotation.get(id);
      if (rotation != null) setBrowserLcdOrientation(rotation == 90);
      setBrowserLcdFullscreen(fullscreen);
      // A windowed browser may also have an explicit LCD orientation.
      if (!fullscreen && rotation != null) setBrowserLcdOrientation(rotation == 90);
      browser.resumeFromTaskSwitch();
      updateBackdropPlayback();
      return;
    }
    if (session.kind == TaskSession.Kind.SYMBIAN) {
      if (!(retained instanceof SisPresentationView) || !nativeRunning) {
        finishTask(id);
        notice("A sessão do jogo não pode ser restaurada", "Visualização do runtime nativo finalizada; não se disfarçará de sessão em segundo plano via reinício.");
        return;
      }
      runtimeBase(session.title(), () -> switchToTask(id));
      retainedTaskViews.remove(id);
      nativeTexture = (SisPresentationView) retained;
      activeTaskId = id;
      session.foreground();
      applyEffectiveLcdScreenFilter();
      body.addView(nativeTexture, new FrameLayout.LayoutParams(-1, -1));
      nativeSurface = nativeTexture.getInputSurface();
      attachNativeSurface();
      updateBackdropPlayback();
      return;
    }
    if (session.kind == TaskSession.Kind.JAVA) {
      if (!(retained instanceof FrameLayout) || !javaRunning) {
        finishTask(id);
        notice("Sessão Java irrecuperável", "A exibição do host MIDlet foi encerrada; não será disfarçada como sessão em segundo plano ao reiniciar.");
        return;
      }
      runtimeBase(session.title(), () -> switchToTask(id));
      retainedTaskViews.remove(id);
      javaViewport = (FrameLayout) retained;
      activeTaskId = id;
      session.foreground();
      applyEffectiveLcdScreenFilter();
      body.addView(javaViewport, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
      setInlineGuestChromeVisible(false);
      setGuestEditorImeEnabled(isJavaNativeScreen() && !isInlineHostKeyboardEnabled());
      resumeInlinePresentationAfterInput();
      updateBackdropPlayback();
    }
  }

  private void handleTaskSwitcherKey(String key) {
    if (key.equals("LEFT") || key.equals("UP")) moveTaskSwitcher(-1);
    else if (key.equals("RIGHT") || key.equals("DOWN")) moveTaskSwitcher(1);
    else if (key.equals("OK") || key.equals("POWER") || key.equals("SOFT_LEFT")) {
      activateSelectedTask();
    } else if (key.equals("CLEAR")) {
      closeSelectedTask();
    } else if (key.equals("SOFT_RIGHT") || key.equals("END") || key.equals("MENU")) {
      dismissTaskSwitcher();
    }
  }

  private void activateSelectedTask() {
    TaskSession selected =
        TaskPolicy.selectedTask(taskSwitcherSnapshot, taskSwitcherIndex, taskSessions);
    if (selected == null) {
      refreshTaskSwitcher();
      return;
    }
    switchToTask(selected.id);
  }

  private void refreshTaskSwitcher() {
    dismissTaskSwitcher();
    if (!liveTaskSessions().isEmpty()) showTaskSwitcher();
  }

  private void closeSelectedTask() {
    TaskSession selected =
        TaskPolicy.selectedTask(taskSwitcherSnapshot, taskSwitcherIndex, taskSessions);
    if (selected == null) {
      refreshTaskSwitcher();
      return;
    }
    final String id = selected.id;
    final boolean foreground = id.equals(activeTaskId);
    dismissTaskSwitcher();
    selected.releaseInput();
    View retained = retainedTaskViews.get(id);
    if (selected.kind == TaskSession.Kind.BROWSER) {
      BrowserPanel target =
          foreground ? browser : retained instanceof BrowserPanel ? (BrowserPanel) retained : null;
      if (target != null) {
        target.releaseInputForOverlay();
        if (target.getParent() instanceof ViewGroup)
          ((ViewGroup) target.getParent()).removeView(target);
        target.destroy();
      }
      if (foreground) {
        browser = null;
        browserHeld = "";
        browserLastFocus = null;
        setBrowserImeEnabled(false);
      }
    } else if (selected.kind == TaskSession.Kind.SYMBIAN && id.equals(nativeTaskId)) {
      releaseRuntimeInput();
      detachNativeSurface();
      closeNativeSession();
      nativeTexture = null;
    } else if (selected.kind == TaskSession.Kind.JAVA && id.equals(javaTaskId)) {
      releaseRuntimeInput();
      // Remove identity before close: its synchronous completion must not redirect a different
      // task.
      finishTask(id);
      javaRunning = false;
      javaClosePending = true;
      closeInlineMidlet();
      javaViewport = null;
    }
    if (foreground && selected.kind == TaskSession.Kind.SHELL && mediaPanel != null) {
      // Closing a task is explicit Stop, unlike ordinary navigation or END parking.
      mediaPanel.destroy();
      mediaPanel = null;
      activeMediaTracks = Collections.emptyList();
    }
    if (retained != null && retained.getParent() instanceof ViewGroup)
      ((ViewGroup) retained.getParent()).removeView(retained);
    finishTask(id);
    if (foreground) home();
    else updateBackdropPlayback();
    if (!liveTaskSessions().isEmpty()) handler.post(this::showTaskSwitcher);
  }

  private boolean isBrowserInput(KeyEvent event) {
    int code = event.getKeyCode();
    return (browser != null && browser.isMappedHardwareKey(event))
        || (flashPlayer != null && flashPlayer.isMappedHardwareKey(event))
        || (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER)
        || code == KeyEvent.KEYCODE_ENTER
        || code == KeyEvent.KEYCODE_DEL
        || code == KeyEvent.KEYCODE_ESCAPE
        || code == KeyEvent.KEYCODE_SPACE
        || event.getUnicodeChar() != 0;
  }

  private boolean dispatchBrowserInput(KeyEvent event) {
    ViewGroup panel = browser != null ? browser : flashPlayer;
    if (panel == null) return false;
    View focused = browser != null ? browser.getInputFocus() : panel.findFocus();
    if (focused != null) browserLastFocus = focused;
    boolean handled = browser != null ? browser.dispatchGameKey(event) : flashPlayer.dispatchGameKey(event);
    if (handled || panel.dispatchKeyEvent(event)) {
      focused = browser != null ? browser.getInputFocus() : panel.findFocus();
      if (focused != null) browserLastFocus = focused;
      return true;
    }
    View scope = panel.findViewWithTag(browser != null ? "browser-panel-overlay" : "flash-panel-overlay");
    if (scope == null) scope = panel;
    ArrayList<View> focusable = scope.getFocusables(View.FOCUS_FORWARD);
    focusable.remove(scope);
    focused = browser != null ? browser.getInputFocus() : panel.findFocus();
    if (!focusable.contains(focused))
      focused = focusable.contains(browserLastFocus) ? browserLastFocus : null;
    int direction;
    switch (event.getKeyCode()) {
      case KeyEvent.KEYCODE_DPAD_UP:
        direction = View.FOCUS_UP;
        break;
      case KeyEvent.KEYCODE_DPAD_DOWN:
        direction = View.FOCUS_DOWN;
        break;
      case KeyEvent.KEYCODE_DPAD_LEFT:
        direction = View.FOCUS_LEFT;
        break;
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        direction = View.FOCUS_RIGHT;
        break;
      case KeyEvent.KEYCODE_ENTER:
      case KeyEvent.KEYCODE_DPAD_CENTER:
        if (focused != null && focused.isClickable()) {
          if (event.getAction() == KeyEvent.ACTION_UP) focused.performClick();
          return true;
        }
        return false;
      default:
        return false;
    }
    if (event.getAction() == KeyEvent.ACTION_DOWN && !focusable.isEmpty()) {
      View next = focused == null ? null : focused.focusSearch(direction);
      if (!focusable.contains(next)) {
        boolean reverse = direction == View.FOCUS_UP || direction == View.FOCUS_LEFT;
        next = focusable.get(reverse ? focusable.size() - 1 : 0);
      }
      browserLastFocus = next;
      next.requestFocusFromTouch();
    }
    return true;
  }

  private boolean browserKey(String key, boolean down) {
    if (browser == null && flashPlayer == null) return false;
    if (browser != null ? browser.dispatchHandsetKey(key, down) : flashPlayer.dispatchHandsetKey(key, down)) return true;
    int code;
    switch (key) {
      case "UP":
        code = KeyEvent.KEYCODE_DPAD_UP;
        break;
      case "DOWN":
        code = KeyEvent.KEYCODE_DPAD_DOWN;
        break;
      case "LEFT":
        code = KeyEvent.KEYCODE_DPAD_LEFT;
        break;
      case "RIGHT":
        code = KeyEvent.KEYCODE_DPAD_RIGHT;
        break;
      case "OK":
        code = KeyEvent.KEYCODE_DPAD_CENTER;
        break;
      case "CLEAR":
        code = KeyEvent.KEYCODE_DEL;
        break;
      case "*":
        code = KeyEvent.KEYCODE_STAR;
        break;
      case "#":
        code = KeyEvent.KEYCODE_POUND;
        break;
      default:
        if (key.length() != 1 || key.charAt(0) < '0' || key.charAt(0) > '9') return false;
        code = KeyEvent.KEYCODE_0 + key.charAt(0) - '0';
    }
    KeyEvent event = new KeyEvent(down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code);
    return dispatchBrowserInput(event);
  }

  interface TextResult {
    boolean apply(String value);
  }

  interface InputConfiguration {
    void accept(EditText value);
  }

  private void textEntry(String name, String initial, TextResult save) {
    push(() -> textEntryPage(name, initial, save));
  }

  private void textEntryPage(String name, String initial, TextResult save) {
    base(name, () -> textEntryPage(name, initial, save));
    LinearLayout form = form();
    EditText e = field(form, name, initial, false, 80);
    innerKeyboard(form, e, false);
    foot(
        "Salvar",
        () -> {
          if (save.apply(e.getText().toString())) back();
        },
        "Cancelar",
        this::back);
  }

  private void inputOverlay(String heading, String initial, TextResult save, Runnable cancel) {
    inputOverlay(heading, initial, save, cancel, value -> {});
  }

  private void inputOverlay(String heading, String initial, TextResult save, Runnable cancel,
      InputConfiguration configure) {
    dismissOverlay();
    inputOverlayFormState = new InputOverlayFormState();
    releaseRuntimeInput();
    releaseMrpInput();
    if (mrpGame != null) mrpGame.onHostPause();
    if (portableGames != null) portableGames.setOverlayPaused(true);
    if (page != null) page.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    overlay = new FrameLayout(this);
    overlay.setClickable(true);
    overlay.setBackgroundColor(0xdd001132);
    lcd.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout card = vertical();
    card.setPadding(10, 8, 10, 8);
    card.setBackground(gradient(top, bottom));
    ScrollView entryScroll = new ScrollView(this);
    entryScroll.setFillViewport(true);
    entryScroll.addView(card, new ScrollView.LayoutParams(-1, -2));
    overlay.addView(
        entryScroll, new FrameLayout.LayoutParams(336, lcdContentHeight() - 16, Gravity.CENTER));
    TextView header = label(heading, 24, fg);
    card.addView(header, new LinearLayout.LayoutParams(-1, 32));
    EditText value = field(card, heading, initial, false, 75);
    configure.accept(value);
    innerKeyboard(card, value, false);
    LinearLayout controls = new LinearLayout(this);
    card.addView(controls, new LinearLayout.LayoutParams(-1, 36));
    final FrameLayout inputWindow = overlay;
    final boolean[] submitting = {false};
    Runnable submit = () -> {
      if (overlay != inputWindow || submitting[0] || !readyToSubmitText()) return;
      submitting[0] = true;
      try {
        if (save.apply(value.getText().toString()) && overlay == inputWindow) {
          overlayCancel = null;
          dismissOverlay();
        }
      } finally {
        submitting[0] = false;
      }
    };
    addKeyboardButton(controls, "OK", submit);
    overlaySubmit = submit;
    keyboardComplete = submit;
    addKeyboardButton(controls, "Cancelar", () -> {
      if (overlay == inputWindow) dismissOverlay();
    });
    overlayCancel = () -> {
      if (!submitting[0]) cancel.run();
    };
  }

  /** A native service request owns one editor and one completion, like upstream EKA. */
  private void guestInputOverlay(String heading, String initial, TextResult save, Runnable cancel,
      InputConfiguration configure) {
    dismissOverlay();
    inputOverlayFormState = new InputOverlayFormState();
    releaseRuntimeInput();
    releaseMrpInput();
    if (mrpGame != null) mrpGame.onHostPause();
    if (portableGames != null) portableGames.setOverlayPaused(true);
    if (page != null) page.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    final FrameLayout window = new FrameLayout(this);
    overlay = window;
    guestServiceInputWindow = window;
    window.setClickable(true);
    window.setBackgroundColor(0x99001132);
    lcd.addView(window, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout card = vertical();
    card.setPadding(10, 8, 10, 8);
    card.setBackground(themeBackground());
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.addView(card, new ScrollView.LayoutParams(-1, -2));
    window.addView(scroll, new FrameLayout.LayoutParams(312,
        lcdContentHeight() - 16, Gravity.CENTER));
    card.addView(label(heading, 20, fg), new LinearLayout.LayoutParams(-1, 30));
    EditText value = field(card, heading, initial, false, 80);
    configure.accept(value);
    value.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19);
    value.setGravity(Gravity.TOP | Gravity.LEFT);
    value.setShowSoftInputOnFocus(false);
    innerKeyboard(card, value, false);
    final boolean[] completed = {false};
    Runnable submit = () -> {
      if (overlay != window || completed[0] || !readyToSubmitText()) return;
      completed[0] = true;
      try {
        if (save.apply(value.getText().toString()) && overlay == window) {
          overlayCancel = null;
          dismissOverlay();
        } else completed[0] = false;
      } catch (RuntimeException error) {
        completed[0] = false;
        throw error;
      }
    };
    LinearLayout controls = new LinearLayout(this);
    card.addView(controls, new LinearLayout.LayoutParams(-1, 36));
    addKeyboardButton(controls, "OK", submit);
    addKeyboardButton(controls, "Cancelar", () -> { if (overlay == window) dismissOverlay(); });
    overlaySubmit = submit;
    keyboardComplete = submit;
    overlayCancel = () -> { if (!completed[0]) { completed[0] = true; cancel.run(); } };
    overlayLastFocus = value;
    value.requestFocus();
    setGuestEditorImeEnabled(false);
  }

  private void network() {
    base("Gerenc. conexões", this::network);
    ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
    Network network = cm.getActiveNetwork();
    NetworkCapabilities caps = network == null ? null : cm.getNetworkCapabilities(network);
    String type =
        caps == null
            ? "Não conectado"
            : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                ? "Wi-Fi"
                : caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "Rede móvel" : "Outras redes";
    textPage(
        "Rede atual:"
            + type
            + "\n\nInternet:"
            + (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ? "Disponível"
                : "Não verificado")
            + "\n\n"
            + "O Android 10 e superior proíbe que apps comuns alterem o Wi-Fi diretamente. Aqui é exibido o status real de conexão; o acesso à web permanece interno.\n\n"
            + "Chamadas de rede requerem serviço VoIP adicional, não integrado nesta versão.");
    foot("Atualizar", this::network, "Voltar", this::back);
  }

  private void bluetooth() {
    base("Bluetooth", this::bluetooth);
    if (Build.VERSION.SDK_INT >= 31 && !require("Bluetooth", Manifest.permission.BLUETOOTH_CONNECT))
      return;
    BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
    BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
    if (adapter == null) {
      textPage("Dispositivo não possui adaptador Bluetooth.");
      return;
    }
    try {
      ArrayList<DeviceServices.Row> rows = new ArrayList<>();
      rows.add(new DeviceServices.Row("Status do Bluetooth", adapter.isEnabled() ? "Ativado" : "Desativado", "state"));
      for (BluetoothDevice d : adapter.getBondedDevices())
        rows.add(
            new DeviceServices.Row(
                d.getName() == null ? "Dispositivo Bluetooth" : d.getName(), d.getAddress(), d.getAddress()));
      list(
          "Bluetooth",
          rows,
          row ->
              notice(
                  row.title,
                  row.key.equals("state")
                      ? "O Android 13 e superior não permite que apps comuns alterem o Bluetooth; exiba dispositivos pareados na tela interna. Esta versão não implementa transferência de arquivos por Bluetooth."
                      : "Dispositivos pareados:" + row.detail + "\nA conexão a serviços específicos requer o protocolo Bluetooth correspondente."),
          this::bluetooth);
      foot("Atualizar", this::bluetooth, "Voltar", this::back);
    } catch (SecurityException e) {
      notice("Bluetooth", "Permissão de dispositivos próximos ausente.");
    }
  }

  private void apps() {
    runtimeManager();
  }

  private void bindNativeHost() {
    bindNativeHost("", nativeSessionGeneration);
  }

  private boolean isCurrentNativeSession(String taskId, long generation) {
    return nativeRunning
        && TaskPolicy.acceptsSessionCallback(
            taskId, generation, nativeTaskId, nativeSessionGeneration);
  }

  private void submitNativeInput(String taskId, long generation, long requestId, String text) {
    // JNI completion takes the EKA control/kernel locks. Never wait for those on Android UI.
    if (worker.isShutdown() || !isCurrentNativeSession(taskId, generation)
        || !com.github.eka2l1.emu.Emulator.isInputRequestCurrent(requestId)) return;
    worker.execute(() -> {
      if (!isCurrentNativeSession(taskId, generation)
          || !com.github.eka2l1.emu.Emulator.isInputRequestCurrent(requestId)) return;
      com.github.eka2l1.emu.Emulator.submitInput(text);
    });
  }

  private void bindNativeHost(String hostTaskId, long hostGeneration) {
    com.github.eka2l1.emu.Emulator.setInputCompletionExecutor(worker);
    final String sessionId = hostTaskId == null ? "" : hostTaskId;
    final long sessionGeneration = hostGeneration;
    com.github.eka2l1.emu.Emulator.host =
        new com.github.eka2l1.emu.Emulator.Host() {
          public void input(String value, int max) {
            com.github.eka2l1.emu.Emulator.showInputDialog(value, max);
          }

          public void showGuestInput(long requestId, String value, int max) {
            handler.post(
                () -> {
                  if (!isCurrentNativeSession(sessionId, sessionGeneration)
                      || !com.github.eka2l1.emu.Emulator.isInputRequestCurrent(requestId)) return;
                  if (!sessionId.equals(activeTaskId)) {
                    submitNativeInput(sessionId, sessionGeneration, requestId, "");
                    return;
                  }
                  guestInputOverlay(
                      "Inserir texto",
                      value,
                      text -> {
                        submitNativeInput(sessionId, sessionGeneration, requestId,
                            max > 0 ? text.substring(0, Math.min(text.length(), max)) : text);
                        return true;
                      },
                      () -> submitNativeInput(sessionId, sessionGeneration, requestId, ""),
                      editor -> {
                        if (max > 0)
                          editor.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
                      });
                  nativeInputOverlay = overlay;
                  nativeInputRequestId = requestId;
                });
          }

          public void question(long id, String text, String yes, String no) {
            handler.post(
                () -> {
                  if (!isCurrentNativeSession(sessionId, sessionGeneration)) return;
                  if (!sessionId.equals(activeTaskId)) {
                    com.github.eka2l1.emu.Emulator.submitQuestionDialogResponse(id, -1);
                    return;
                  }
                  questionId = id;
                  sheetContent(
                      "5320",
                      text,
                      new String[] {yes, no},
                      new Runnable[] {
                        () -> com.github.eka2l1.emu.Emulator.submitQuestionDialogResponse(id, 0),
                        () -> com.github.eka2l1.emu.Emulator.submitQuestionDialogResponse(id, 1)
                      });
                  overlayCancel =
                      () -> com.github.eka2l1.emu.Emulator.submitQuestionDialogResponse(id, -1);
                });
          }

          public void prepareAudioRecord() {
            if (!isCurrentNativeSession(sessionId, sessionGeneration)
                || !sessionId.equals(activeTaskId)) return;
            try {
              MainActivity.this.requestPermissionsAndWait(
                  new String[] {Manifest.permission.RECORD_AUDIO});
            } catch (InterruptedException interrupted) {
              Thread.currentThread().interrupt();
            }
          }

          public void dismissInput() {
            dismissGuestInput(nativeInputRequestId);
          }

          public void dismissGuestInput(long requestId) {
            handler.post(
                () -> {
                  if (isCurrentNativeSession(sessionId, sessionGeneration)
                      && sessionId.equals(activeTaskId)
                      && requestId > 0 && requestId == nativeInputRequestId
                      && nativeInputOverlay != null && overlay == nativeInputOverlay) {
                    overlayCancel = null;
                    dismissOverlay();
                  }
                });
          }

          public void dismissQuestion(long id) {
            handler.post(
                () -> {
                  if (isCurrentNativeSession(sessionId, sessionGeneration)
                      && sessionId.equals(activeTaskId)
                      && questionId == id) dismissOverlay();
                });
          }

          public void exited() {
            handler.post(() -> onNativeTaskFinished(sessionId, sessionGeneration));
          }

          public boolean openWeb(String url) {
            if (!isCurrentNativeSession(sessionId, sessionGeneration)) return false;
            handler.post(
                () -> {
                  if (isCurrentNativeSession(sessionId, sessionGeneration)
                      && sessionId.equals(activeTaskId)) push(() -> webPage(url));
                });
            return true;
          }
        };
  }

  /** Native sensor callbacks may wait off the main thread for Android's permission result. */
  public boolean requestPermissionsAndWait(String[] requested) throws InterruptedException {
    boolean granted = true;
    for (String p : requested)
      granted &= checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    if (granted) return true;
    if (Looper.myLooper() == Looper.getMainLooper()) {
      requestPermissions(requested, 5320);
      return false;
    }
    synchronized (this) {
      CountDownLatch latch = new CountDownLatch(1);
      nativePermission = latch;
      nativePermissionGranted = false;
      runOnUiThread(() -> requestPermissions(requested, 5320));
      try {
        return latch.await(60, TimeUnit.SECONDS) && nativePermissionGranted;
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
      } finally {
        nativePermission = null;
      }
    }
  }

  private void checkQdInstalledAppsOnDisk() {
    if (!resumed || !powered || booting || !handset.isQd() || qdDiskCheckPending
        || installedCatalogDestroyed || worker.isShutdown() || !installedCatalog.isCurrent()
        || runtimePackageBusy || nativeRunning || javaRunning || nativeClosePending || javaClosePending)
      return;
    long now = SystemClock.elapsedRealtime();
    if (now - qdLastDiskCheck < 2000) return;
    qdLastDiskCheck = now;
    qdDiskCheckPending = true;
    final EkaRuntime checkRuntime = eka;
    worker.execute(() -> {
      boolean changed = false;
      try {
        if (!installedCatalogDestroyed && !runtimePackageBusy && !nativeRunning && !javaRunning
            && !nativeClosePending && !javaClosePending)
          changed = checkRuntime.installedAppsChangedOnDisk();
      } catch (IOException | IllegalStateException error) {
        android.util.Log.w("InstalledCatalog", "Unable to inspect QD game folders", error);
      }
      final boolean refresh = changed;
      handler.post(() -> {
        qdDiskCheckPending = false;
        if (refresh && eka == checkRuntime && handset.isQd() && resumed && powered && !booting
            && !installedCatalogDestroyed && !runtimePackageBusy && !nativeRunning && !javaRunning
            && !nativeClosePending && !javaClosePending)
          invalidateInstalledApps();
      });
    });
  }

  private void invalidateInstalledApps() {
    installedCatalog.invalidate();
    installedCatalogError = null;
    requestInstalledAppsRefresh();
  }

  private void watchInstalledCatalogPage(Runnable redraw) {
    installedCatalogPageEpoch = pageEpoch;
    installedCatalogPageRefresh = redraw;
  }

  private void redrawInstalledCatalogPage() {
    if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
    for (ShellTaskSnapshot snapshot : retainedShellTasks.values())
      if (!snapshot.destroyed && snapshot.catalogRefresh != null
          && snapshot.catalogEpoch == snapshot.epoch) snapshot.catalogRefreshPending = true;
    if (overlay != null) return;
    if (installedCatalogPageRefresh != null && installedCatalogPageEpoch == pageEpoch)
      installedCatalogPageRefresh.run();
  }

  private void deferInstalledAppsLoad(long token) {
    handler.post(
        () -> {
          if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
          installedCatalog.finish(token, false);
          // A close-completion callback may have run while this load still owned the slot.
          requestInstalledAppsRefresh();
        });
  }

  /** One shared worker load for cold-start, boot, game list and shortcut picker requests. */
  private void requestInstalledAppsRefresh() {
    if (installedCatalogDestroyed || isDestroyed() || isFinishing() || worker.isShutdown()) return;
    if (nativeRunning || javaRunning || nativeClosePending || javaClosePending) return;
    final long revision = installedCatalog.request();
    if (revision == InstalledCatalogLoadPolicy.NO_LOAD) return;
    installedCatalogError = null;
    final EkaRuntime loadRuntime = eka;
    worker.execute(
        () -> {
          if (installedCatalogDestroyed) return;
          if (nativeRunning || javaRunning || nativeClosePending || javaClosePending) {
            deferInstalledAppsLoad(revision);
            return;
          }
          try {
            loadRuntime.prepare((stage, done, total) -> {});
            if (installedCatalogDestroyed) return;
            if (nativeRunning || javaRunning || nativeClosePending || javaClosePending) {
              deferInstalledAppsLoad(revision);
              return;
            }
            ArrayList<DeviceServices.Row> rows = new ArrayList<>();
            rows.add(new DeviceServices.Row("Snake", "Jogos integrados", "snake"));
            HashMap<String, Bitmap> appIcons = new HashMap<>();
            loadRuntime.refreshInstalledAppsWhenIdle(!nativeRunning && !javaRunning);
            for (EkaRuntime.App app : loadRuntime.apps()) {
              String key = "sis:" + app.uid;
              rows.add(new DeviceServices.Row(app.title, "Symbian · SIS", key));
              Bitmap icon = launcherIcon(loadRuntime.appIcon(app));
              if (icon != null) appIcons.put(key, icon);
            }
            for (JavaEntry app : javaEntries()) {
              String key = "java:" + app.path;
              rows.add(new DeviceServices.Row(app.title, "Java · MIDlet", key));
              Bitmap icon = javaLauncherIcon(EkaRuntime.javaMidletIconFile(new File(app.path)));
              if (icon != null) appIcons.put(key, icon);
            }
            rows.add(
                new DeviceServices.Row(
                    "Instalar SIS / Java / N-Gage", "SIS / SISX / JAR / JAD / .n-gage / ZIP", "files"));
            handler.post(
                () -> {
                  if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
                  InstalledCatalogLoadPolicy.Completion completion = installedCatalog.finish(revision, true);
                  if (completion == InstalledCatalogLoadPolicy.Completion.STALE) {
                    requestInstalledAppsRefresh();
                    return;
                  }
                  if (completion != InstalledCatalogLoadPolicy.Completion.PUBLISHED) return;
                  cachedGames = rows;
                  cachedGameIcons = appIcons;
                  redrawInstalledCatalogPage();
                });
          } catch (Exception | LinkageError error) {
            handler.post(
                () -> {
                  if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
                  InstalledCatalogLoadPolicy.Completion completion = installedCatalog.finish(revision, false);
                  if (completion == InstalledCatalogLoadPolicy.Completion.STALE) {
                    requestInstalledAppsRefresh();
                    return;
                  }
                  if (completion != InstalledCatalogLoadPolicy.Completion.FAILED) return;
                  installedCatalogError = errorText(error);
                  android.util.Log.w("InstalledCatalog", "Unable to refresh installed apps", error);
                  redrawInstalledCatalogPage();
                });
          }
        });
  }

  private void runtimeManager() {
    requestInstalledAppsRefresh();
    showRuntimeManager();
  }

  private void showRuntimeManager() {
    ArrayList<DeviceServices.Row> initialRows = new ArrayList<>();
    initialRows.add(new DeviceServices.Row("Snake", "Jogos integrados", "snake"));
    initialRows.add(new DeviceServices.Row("Instalar SIS / Java / N-Gage", "Instalar jogos e programas do Arquivos", "files"));
    folder("Jogos", cachedGames == null ? initialRows : cachedGames, cachedGameIcons, this::openGame);
    currentPage = this::runtimeManager;
    watchInstalledCatalogPage(this::showRuntimeManager);
    if (!installedCatalog.isCurrent()) title.setText("Jogos · Lendo");
    if (installedCatalogError != null) title.setText("Jogos · Falha ao ler, recarregue para tentar novamente");
  }

  private void openGame(DeviceServices.Row row) {
    if ("snake".equals(row.key)) push(this::snakePage);
    else if ("files".equals(row.key)) push(this::installationCenter);
    else if (row.key.startsWith("sis:"))
      startSymbian(Integer.parseInt(row.key.substring(4)), row.title);
    else if (row.key.startsWith("java:")) startJava(row.key.substring(5), row.title);
  }

  private DeviceServices.Row selectedInstalledGame() {
    if (qdShell != null && folderRows != null) {
      String key = qdShell.getSelectedKey();
      for (DeviceServices.Row row : folderRows)
        if (row.key.equals(key) && InstalledGameFiles.isInstalledGame(row.key)) return row;
    }
    if (folderRows == null || index < 0 || index >= folderRows.size()) return null;
    DeviceServices.Row row = folderRows.get(index);
    return InstalledGameFiles.isInstalledGame(row.key) ? row : null;
  }

  private boolean canModifyGamePackages(String action) {
    if (runtimePackageBusy) {
      notice("Processando pacote de software", "Aguarde a conclusão da instalação ou desinstalação atual.");
      return false;
    }
    if (nativeRunning || javaRunning || nativeClosePending || javaClosePending || hasLiveRuntimeTask()) {
      notice("Saia do jogo primeiro", "O programa SIS / Java ainda está em segundo plano, primeiro plano ou fechando. Saia do jogo em execução na lista de tarefas antes de" + action + "Pacotes de software.");
      return false;
    }
    return true;
  }

  private void confirmUninstallGame(DeviceServices.Row row) {
    if (row == null || !InstalledGameFiles.isInstalledGame(row.key) || !canModifyGamePackages("Desinstalar")) return;
    sheetContent(
        "Confirmar desinstalação",
        "Desinstalar “" + row.title + "”?\nIsso excluirá os arquivos instalados do jogo/programa, diretórios correspondentes e componentes do mesmo pacote, além de remover o ícone."
            + (row.key.startsWith("java:") ? "Dados salvos e configurações do Java também serão excluídos." : "")
            + "Arquivos de instalação SIS / JAR originais não serão afetados.",
        new String[] {"Confirmar desinstalação", "Cancelar"},
        new Runnable[] {() -> performUninstallGame(row), () -> {}});
  }

  private void performUninstallGame(DeviceServices.Row row) {
    if (!canModifyGamePackages("Desinstalar")) return;
    runtimePackageBusy = true;
    base("Desinstalando", this::runtimeManager);
    textPage(row.title + "\n\nExcluindo pacotes instalados, aguarde…");
    int epoch = pageEpoch;
    foot("Aguarde", () -> {}, "Voltar", this::back);
    worker.execute(
        () -> {
          LinkedHashSet<String> removed = new LinkedHashSet<>();
          removed.add(row.key);
          Throwable failure = null;
          boolean packageRemoved = false;
          try {
            if (nativeRunning || javaRunning || nativeClosePending || javaClosePending)
              throw new IOException("O jogo ainda está em execução; o pacote não foi excluído");
            if (row.key.startsWith("java:")) {
              InstalledGameFiles.deleteJavaPackage(new File(getFilesDir(), "j2me"), row.key.substring(5));
              packageRemoved = true;
              forgetJavaEntry(row.key.substring(5));
            } else {
              eka.prepare((stage, done, total) -> {});
              for (Long uid : eka.uninstallApp(Integer.parseInt(row.key.substring(4))))
                removed.add("sis:" + (int) (long) uid);
              packageRemoved = true;
            }
          } catch (Exception | LinkageError error) {
            failure = error;
          }
          final Throwable uninstallFailure = failure;
          final boolean removedPackage = packageRemoved;
          handler.post(
              () -> {
                runtimePackageBusy = false;
                if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
                if (removedPackage) forgetUninstalledGameIcons(removed);
                invalidateInstalledApps();
                if (epoch == pageEpoch || "Jogos".equals(pageName)) {
                  runtimeManager();
                  if (uninstallFailure == null) notice("Desinstalação concluída", row.title + " pacotes de software instalados foram excluídos.");
                  else notice("Falha ao desinstalar", errorText(uninstallFailure) + "\nAtualize a lista de jogos e verifique; arquivos excluídos não serão restaurados automaticamente.");
                }
              });
        });
  }

  private void forgetJavaEntry(String installedPath) throws JSONException, IOException {
    JSONArray saved = new JSONArray(getPreferences(0).getString("java-apps", "[]"));
    JSONArray retained = new JSONArray();
    for (int n = 0; n < saved.length(); n++) {
      JSONObject app = saved.getJSONObject(n);
      if (!installedPath.equals(app.getString("path"))) retained.put(app);
    }
    if (!getPreferences(0).edit().putString("java-apps", retained.toString()).commit())
      throw new IOException("Pacote Java excluído, mas falha ao salvar a lista de aplicativos");
  }

  private void forgetUninstalledGameIcons(Set<String> removed) {
    if (cachedGames != null) {
      ArrayList<DeviceServices.Row> remaining = new ArrayList<>();
      for (DeviceServices.Row row : cachedGames) if (!removed.contains(row.key)) remaining.add(row);
      cachedGames = remaining;
    }
    HashMap<String, Bitmap> icons = new HashMap<>(cachedGameIcons);
    for (String key : removed) { icons.remove(key); retainedTaskIcons.remove(key); }
    cachedGameIcons = icons;
    for (String folder : new ArrayList<>(folderSelections.keySet()))
      if (removed.contains(folderSelections.get(folder))) folderSelections.remove(folder);
    SharedPreferences.Editor editor = getPreferences(0).edit();
    for (int slot = 0; slot < shortcuts.length; slot++)
      if (removed.contains(getPreferences(0).getString("home-slot-key-" + slot, "")))
        editor.remove("home-slot-key-" + slot).remove("home-slot-title-" + slot);
    editor.apply();
  }

  /** Decode on worker, retaining alpha and a square transparent canvas for list alignment. */
  private static Bitmap javaLauncherIcon(File file) {
    if (file == null || !file.isFile()) return null;
    BitmapFactory.Options options = new BitmapFactory.Options();
    options.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    if (options.outWidth <= 0 || options.outHeight <= 0) return null;
    options.inSampleSize = 1;
    while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 128)
      options.inSampleSize *= 2;
    options.inJustDecodeBounds = false;
    return launcherIcon(BitmapFactory.decodeFile(file.getAbsolutePath(), options));
  }

  private static Bitmap launcherIcon(Bitmap original) {
    if (original == null || original.isRecycled()) return null;
    Bitmap result = Bitmap.createBitmap(44, 44, Bitmap.Config.ARGB_8888);
    float scale = Math.min(44f / original.getWidth(), 44f / original.getHeight());
    float width = original.getWidth() * scale, height = original.getHeight() * scale;
    new Canvas(result)
        .drawBitmap(
            original,
            null,
            new RectF((44 - width) / 2, (44 - height) / 2, (44 + width) / 2, (44 + height) / 2),
            new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
    return result;
  }

  private static final class JavaEntry {
    final String title, path;

    JavaEntry(String title, String path) {
      this.title = title;
      this.path = path;
    }
  }

  private List<JavaEntry> javaEntries() throws JSONException {
    ArrayList<JavaEntry> entries = new ArrayList<>();
    JSONArray saved = new JSONArray(getPreferences(0).getString("java-apps", "[]"));
    for (int i = 0; i < saved.length(); i++) {
      JSONObject app = saved.getJSONObject(i);
      if (new File(app.getString("path")).isDirectory())
        entries.add(new JavaEntry(app.getString("title"), app.getString("path")));
    }
    return entries;
  }

  private void saveJavaEntry(String title, String path) throws JSONException {
    JSONArray data = new JSONArray();
    for (JavaEntry entry : javaEntries())
      if (!entry.path.equals(path))
        data.put(new JSONObject().put("title", entry.title).put("path", entry.path));
    data.put(new JSONObject().put("title", title).put("path", path));
    getPreferences(0).edit().putString("java-apps", data.toString()).apply();
  }

  private String errorText(Throwable error) {
    return error.getMessage() == null ? error.toString() : error.getMessage();
  }

  private static boolean isInstallPackageName(String name) {
    if (name == null) return false;
    String lower = name.toLowerCase(Locale.ROOT);
    return InstallPackagePolicy.acceptsFileName(name) || lower.endsWith(".jar") || lower.endsWith(".jad");
  }

  private void installationCenter() {
    ArrayList<DeviceServices.Row> rows = new ArrayList<>();
    rows.add(new DeviceServices.Row("Selecionar pacote SIS / Java", "SIS / SISX / JAR / JAD", "package"));
    rows.add(new DeviceServices.Row(handset.isQd() ? "Instalar cartucho N-Gage 1ª geração" : "Instalar jogo N-Gage 2",
        handset.isQd() ? "ZIP · System → QD E:; sem System, importa apps"
            : ".n-gage / ZIP · Copie e abra manualmente a plataforma de jogos", "ngage"));
    if (!handset.isQd()) rows.add(new DeviceServices.Row("Ver pacotes pendentes de instalação do N-Gage 2",
        "Verifique E:/n-gage, abra a plataforma manualmente para instalar automaticamente", "continue-ngage"));
    rows.add(new DeviceServices.Row("Selecionar no Arquivos da tela interna", "Arquivos do celular, diretórios autorizados e discos emulados do dispositivo atual", "files"));
    rows.add(new DeviceServices.Row("Selecionar no gerenciador do celular", "Autorização de arquivo único do sistema Android, sem necessidade de permissões de armazenamento ou mídia", "phone-picker"));
    rows.add(new DeviceServices.Row("Instruções de instalação do N-Gage", handset.isQd()
        ? "Atual: RH-29 / S60v1 / EKA1" : "Atual: RM-409 / S60v3 / EKA2", "help"));
    list("Instalar SIS / Java / N-Gage", rows, row -> {
      if ("files".equals(row.key)) chooseInstallPackage();
      else if ("phone-picker".equals(row.key)) chooseInstallPackageFromPhone();
      else if ("continue-ngage".equals(row.key)) continueNgageInstall();
      else if ("help".equals(row.key)) notice("Instalação do N-Gage", handset.isQd()
          ? "Usando atualmente o firmware RH-29 N-Gage QD; o disco do usuário usa o compartilhamento padrão C:/D:/E:. Quando o ZIP do cartucho tiver a pasta System, descompacte-a na raiz da unidade E:; quando não houver System, identifique apps e coloque em E:/system/apps. O nome do diretório não diferencia maiúsculas de minúsculas. O SIS é instalado de acordo com o firmware atual; para softwares S60v3 / N-Gage 2, mude para o modelo 5320."
          : "Selecione um .n-gage ou ZIP com pacotes; os arquivos serão copiados para files/eka/data/drives/e/n-gage/. Abra a plataforma de jogos N-Gage manualmente para instalar. Copiar não significa instalação concluída; para cartuchos de 1ª geração mude para o modelo N-Gage QD.");
      else chooseInstallPackage();
    }, this::installationCenter);
    foot("Selecionar", this::accept, "Voltar", this::back);
  }

  private void continueNgageInstall() {
    if (!canModifyGamePackages("Verificar pacotes a instalar")) return;
    runtimePackageBusy = true;
    final EkaRuntime runtime = eka;
    final int epoch = pageEpoch;
    worker.execute(() -> {
      try {
        runtime.prepare((stage, done, total) -> {});
        int pendingCount = runtime.pendingNgage2Packages().size();
        handler.post(() -> {
          runtimePackageBusy = false;
          if (installedCatalogDestroyed || isDestroyed() || isFinishing() || runtime != eka) return;
          if (epoch == pageEpoch) notice("Pacotes N-Gage a instalar",
              "Existe em files/eka/data/drives/e/n-gage/ " + pendingCount + " pacotes a instalar.\n\n"
                  + (pendingCount == 0 ? "Copie o arquivo .n-gage primeiro."
                      : "Abra a plataforma de jogos N-Gage manualmente; o app instalará automaticamente ao entrar."));
        });
      } catch (Exception | LinkageError error) {
        handler.post(() -> {
          runtimePackageBusy = false;
          if (!installedCatalogDestroyed && runtime == eka) notice("Instalação do N-Gage", errorText(error));
        });
      }
    });
  }

  private void chooseInstallPackage() {
    if (!canModifyGamePackages("Instalar")) return;
    push(() -> fileRoots("packages"));
  }

  private void chooseInstallPackageFromPhone() {
    if (!canModifyGamePackages("Instalar")) return;
    cancelMenuNavigation();
    try {
      startActivityForResult(InstallDocumentPicker.intent(), INSTALL_PACKAGE_DOCUMENT);
    } catch (ActivityNotFoundException | SecurityException error) {
      notice("Selecionar pacote de instalação", "Seletor de arquivos do sistema indisponível. Volte à tela interna para escolher arquivos de app ou pacotes em diretórios autorizados.");
    }
  }

  private String queryDisplayName(Uri uri) {
    try (android.database.Cursor cursor = getContentResolver().query(uri,
        new String[] {android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (cursor != null && cursor.moveToFirst()) {
        int column = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
        if (column >= 0) {
          String name = cursor.getString(column);
          if (name != null && !name.isEmpty()) return name;
        }
      }
    } catch (RuntimeException ignored) { }
    String name = uri.getLastPathSegment();
    return name == null || name.isEmpty() ? "selected-package.sis" : name;
  }

  private void installPackage(DeviceServices.Row row) {
    base("Instalador", () -> installPackage(row));
    textPage(row.title + "\n\nSIS / Java instalados no ambiente privado; cartuchos N-Gage 1ª geração extraídos no disco E: do QD, pacotes da 2ª geração devem ser abertos manualmente na plataforma N-Gage após copiar. Apps instalados rodam na pasta “Jogos”.");
    foot(
        "Instalar",
        () -> {
          sheetContent(
              "Confirmar instalação",
              "Instalar " + row.title + "? Programas da mesma versão podem sobrescrever arquivos existentes.",
              new String[] {"Instalar", "Cancelar"},
              new Runnable[] {() -> performInstall(row), () -> {}});
        },
        "Voltar",
        this::back);
  }

  private File stagePackage(DeviceServices.Row row) throws IOException {
    File stage = new File(getCacheDir(), "packages");
    if (!stage.isDirectory() && !stage.mkdirs()) throw new IOException("Não foi possível criar cache de instalação");
    File directory = new File(stage, UUID.randomUUID().toString());
    if (!directory.mkdirs()) throw new IOException("Não foi possível criar cache de instalação");
    String safeName = new File(row.title).getName();
    File target = new File(directory, safeName);
    try {
      copyPackage(row.key, target);
      if (safeName.toLowerCase(Locale.ROOT).endsWith(".jad")) {
        java.util.Properties jad = new java.util.Properties();
        try (InputStream in = new FileInputStream(target)) {
          jad.load(in);
        }
        String jar = jad.getProperty("MIDlet-Jar-URL");
        if (jar == null || jar.trim().isEmpty()) throw new IOException("JAD sem MIDlet-Jar-URL");
        jar = jar.trim();
        if (jar.contains(":") || jar.contains("/") || jar.contains("\\") || jar.equals(".."))
          throw new IOException("Coloque o JAD e o JAR referenciado no mesmo diretório ou abra o JAR diretamente para instalar");
        String source = null;
        if (!row.key.startsWith("content:")) {
          File sibling = new File(new File(row.key).getParentFile(), jar);
          if (sibling.isFile()) source = sibling.getAbsolutePath();
        } else {
          Uri selected = Uri.parse(row.key);
          List<String> segments = selected.getPathSegments();
          if (segments.size() < 2 || !"tree".equals(segments.get(0)))
            throw new IOException("Permissão de arquivo único não lê JAR no mesmo diretório; selecione o JAR diretamente ou abra o JAD de um diretório autorizado");
          String id = DocumentsContract.getDocumentId(selected);
          int slash = id.lastIndexOf('/');
          if (slash >= 0) {
            Uri parent =
                DocumentsContract.buildDocumentUriUsingTree(selected, id.substring(0, slash));
            for (DeviceServices.Row sibling : device.documents(parent.toString()))
              if (sibling.title.equals(jar)) source = sibling.key;
          }
        }
        if (source == null) throw new IOException("Não foi possível encontrar o referido por JAD: " + jar + ", selecione o JAR diretamente para instalar");
        copyPackage(source, new File(directory, jar));
      }
      return target;
    } catch (IOException | RuntimeException error) {
      clearStaged(directory);
      throw error;
    }
  }

  private void copyPackage(String key, File target) throws IOException {
    try (InputStream in = device.open(key);
        FileOutputStream out = new FileOutputStream(target)) {
      InstallDocumentPicker.copy(in, out);
    }
  }

  private void performInstall(DeviceServices.Row row) {
    if (!canModifyGamePackages("Instalar")) return;
    runtimePackageBusy = true;
    dismissOverlay();
    base("Instalando", () -> installPackage(row));
    textPage(row.title + "\n\nPreparando arquivos e instalando, aguarde…");
    int epoch = pageEpoch;
    foot("Aguarde", () -> {}, "Voltar", this::back);
    worker.execute(
        () -> {
          File staged = null;
          try {
            if (nativeRunning || javaRunning || nativeClosePending || javaClosePending)
              throw new IOException("O jogo ainda está em execução; o pacote não foi instalado");
            staged = stagePackage(row);
            String message;
            boolean pendingNgage2;
            if (row.title.toLowerCase(Locale.ROOT).matches(".*[.](jar|jad)$")) {
              message = installJava(staged);
              pendingNgage2 = false;
            } else {
              EkaRuntime.Progress progress = (stage, done, total) -> handler.post(() -> {
                if (epoch == pageEpoch) title.setText(stage);
              });
              eka.prepare(progress);
              EkaRuntime.InstallResult installed = eka.installAuto(staged, progress);
              message = installed.message;
              pendingNgage2 = installed.kind == InstallPackagePolicy.Kind.NGAGE2;
            }
            final String installedMessage = message;
            final boolean copiedNgage2 = pendingNgage2;
            handler.post(
                () -> {
                  runtimePackageBusy = false;
                  if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
                  invalidateInstalledApps();
                  if (epoch != pageEpoch && "Jogos".equals(pageName) && !nativeRunning && !javaRunning)
                    runtimeManager();
                  if (copiedNgage2)
                    sheetContent("Pacote de instalação N-Gage copiado", installedMessage,
                        new String[] {"Entendido"}, new Runnable[] {() -> {
                          if (epoch == pageEpoch) installationCenter();
                        }});
                  else if (epoch == pageEpoch)
                    sheetContent(
                        "Instalação concluída",
                        installedMessage,
                        new String[] {"Abrir pasta do jogo", "Fechar"},
                        new Runnable[] {this::runtimeManager, () -> installPackage(row)});
                });
          } catch (Exception | LinkageError e) {
            handler.post(
                () -> {
                  runtimePackageBusy = false;
                  if (installedCatalogDestroyed || isDestroyed() || isFinishing()) return;
                  invalidateInstalledApps();
                  if (epoch != pageEpoch && "Jogos".equals(pageName) && !nativeRunning && !javaRunning)
                    runtimeManager();
                  if (epoch == pageEpoch) notice("Falha na instalação", errorText(e));
                });
          } finally {
            if (staged != null) clearStaged(staged.getParentFile());
          }
        });
  }

  private String installJava(File source) throws Exception {
    ru.woesss.j2me.installer.InlineInstaller.Result installed =
        ru.woesss.j2me.installer.InlineInstaller.install(
            this, Uri.fromFile(source), new File(getFilesDir(), "j2me"), true);
    if (!installed.installed) throw new IOException("Conversão Java incompleta (" + installed.status + "）");
    saveJavaEntry(installed.title, installed.installedPath);
    return installed.title + "\n" + installed.vendor + " · " + installed.version + "\nInstalação do Java concluída";
  }

  private void clearStaged(File file) {
    // Only receives a freshly-created UUID directory below this application's package cache.
    File[] children = file.listFiles();
    if (children != null)
      for (File child : children) {
        if (child.isDirectory()) clearStaged(child);
        else child.delete();
      }
    file.delete();
  }

  /** Guest programs own the entire LCD; handset keys provide their soft-key controls. */
  private void runtimeBase(String name, Runnable redraw) {
    base(name, redraw);
    title.setVisibility(View.GONE);
    ((View) left.getParent()).setVisibility(View.GONE);
    body.setBackgroundColor(Color.BLACK);
    enterImmersiveMode();
  }

  private Bitmap taskIcon(String id, String fallback) {
    Bitmap icon = retainedTaskIcons.get(id);
    if (icon == null) icon = cachedGameIcons.get(id);
    if (icon == null) icon = iconBitmap(fallback);
    return icon;
  }

  private boolean blockSecondRuntime(String requestedId) {
    if (runtimePackageBusy) {
      notice("Processando pacote de software", "Aguarde o término da instalação ou desinstalação atual antes de iniciar o jogo.");
      return true;
    }
    if (nativeClosePending || javaClosePending) {
      notice("O programa ainda está fechando", "A sessão anterior está liberando recursos, inicie o programa mais tarde.");
      return true;
    }
    if (TaskPolicy.canStartRuntime(requestedId, taskSessions.values())) return false;
    for (TaskSession session : taskSessions.values()) {
      if (session.isLive() && session.isRuntime()) {
        notice("Programa já em execução", session.title() + " sessão em execução mantida. Alterne pela barra de tarefas e encerre-a antes de iniciar outro programa Symbian / Java.");
        return true;
      }
    }
    return false;
  }

  private void startSymbian(int uid, String name) {
    String taskId = "sis:" + uid;
    if (taskSessions.containsKey(taskId)) {
      switchToTask(taskId);
      return;
    }
    if (blockSecondRuntime(taskId)) return;
    runtimeBase(name, () -> startSymbian(uid, name));
    final long sessionGeneration = ++nativeSessionGeneration;
    nativeTaskId = taskId;
    nativeClosePending = false;
    nativeLaunchReady = false;
    nativeRunning = true;
    bindNativeHost(taskId, sessionGeneration);
    registerTask(taskId, TaskSession.Kind.SYMBIAN, name, taskIcon(taskId, "SIS / Java"));
    updateBackdropPlayback();
    GameGraphicsSettings graphics = new GameGraphicsSettings(this);
    final SisPresentationView sessionTexture = new SisPresentationView(this,
        graphics.getFilter(false), graphics.getUpscale(false),
        new SisPresentationView.Listener() {
          @Override public void onSurfaceReady(Surface surface) {
            if (!isCurrentNativeSession(taskId, sessionGeneration)) return;
            nativeSurface = surface; // Borrowed from the presentation view; never release here.
            attachNativeSurface();
            TaskSession launching = taskSessions.get(taskId);
            if (launching == null || !launching.requestLaunch()) return;
            worker.execute(
                () -> {
                  if (installedCatalogDestroyed || !isCurrentNativeSession(taskId, sessionGeneration)) return;
                  try {
                    // A cold-start home shortcut may be selected before catalogue prewarming ends.
                    // Prepare/reset on the same serialized worker, before any surface JNI or launch.
                    eka.prepare((stage, done, total) -> {});
                    if (installedCatalogDestroyed || !isCurrentNativeSession(taskId, sessionGeneration)) return;
                    eka.refreshInstalledAppsWhenIdle(!javaRunning);
                    handler.post(
                        () -> {
                          if (installedCatalogDestroyed || isDestroyed() || isFinishing()
                              || !isCurrentNativeSession(taskId, sessionGeneration)) return;
                          nativeLaunchReady = true;
                          attachNativeSurface();
                          worker.execute(
                              () -> {
                                if (installedCatalogDestroyed
                                    || !isCurrentNativeSession(taskId, sessionGeneration)) return;
                                try {
                                  new GameFrameRateSettings(MainActivity.this).applySis(eka, uid);
                                  eka.launchUid(uid);
                                } catch (Exception | LinkageError error) {
                                  symbianLaunchFailed(taskId, sessionGeneration, error);
                                }
                              });
                        });
                  } catch (Exception | LinkageError error) {
                    symbianLaunchFailed(taskId, sessionGeneration, error);
                  }
                });
          }

          @Override public void onSurfaceSizeChanged() {
            if (isCurrentNativeSession(taskId, sessionGeneration)) attachNativeSurface();
          }

          @Override public void onSurfaceDestroyed() {
            if (!isCurrentNativeSession(taskId, sessionGeneration)) return;
            detachNativeSurface();
            nativeSurface = null;
          }

          @Override public void onRenderError(String message) {
            android.util.Log.w("SisPresentation", message);
            if (isCurrentNativeSession(taskId, sessionGeneration) && message.contains("using linear"))
              notice("Dica de compatibilidade de filtro", "O dispositivo atual não pode ativar o filtro selecionado, revertido para o filtro de suavização. O jogo continua executando.");
          }

          @Override public void onRenderFatal(String message) {
            symbianLaunchFailed(taskId, sessionGeneration,
                new IllegalStateException("Falha na inicialização ou restauração da saída de vídeo SIS:" + message));
          }
        });
    nativeTexture = sessionTexture;
    nativePresentation = sessionTexture;
    body.addView(sessionTexture, new FrameLayout.LayoutParams(-1, -1));
    foot("Tecla de seleção esquerda", () -> tapRuntime("SOFT_LEFT"), "Tecla de seleção direita", () -> tapRuntime("SOFT_RIGHT"));
    title.setOnClickListener(v -> runtimeExitMenu());
  }

  private void symbianLaunchFailed(String taskId, long generation, Throwable error) {
    handler.post(
        () -> {
          if (installedCatalogDestroyed || isDestroyed() || isFinishing()
              || !isCurrentNativeSession(taskId, generation)) return;
          onNativeTaskFinished(taskId, generation);
          notice("Falha na execução", errorText(error));
        });
  }

  private void attachNativeSurface() {
    if (!nativeRunning || !nativeLaunchReady || !resumed || nativeSurface == null || nativeTexture == null
        || nativeTexture.getWidth() <= 0 || nativeTexture.getHeight() <= 0) return;
    if (nativeAttached) {
      updateNativeRenderBuffer();
      handler.removeCallbacks(nativeRenderBufferRefresh);
      handler.postDelayed(nativeRenderBufferRefresh, 250);
      return;
    }
    eka.setRenderScale(new GameGraphicsSettings(this).getUpscale(false));
    com.github.eka2l1.emu.Emulator.setScreenParams(Color.BLACK, 100, 1, 2, "", 0, true);
    updateNativeRenderBuffer();
    nativeAttached = true;
    handler.removeCallbacks(nativeRenderBufferRefresh);
    handler.postDelayed(nativeRenderBufferRefresh, 250);
  }

  /** Preserve native detail before presentation; the TextureView keeps its own display size. */
  private void updateNativeRenderBuffer() {
    if (nativeSurface == null || nativeTexture == null) return;
    float[] axes =
        LcdDisplayPolicy.transform(lcdRotation, 0, 0,
            handset.lcdWidth * shell.scale, handset.lcdHeight * shell.scale);
    nativeTexture.setDisplayPixelScale(axes[0], axes[1]);
    int[] size = eka.getRenderBufferSize();
    // A busy native kernel defers this query; retain the known buffer rather than resizing it.
    if (size == null && nativeBufferWidth > 0 && nativeBufferHeight > 0)
      size = new int[] {nativeBufferWidth, nativeBufferHeight};
    // First boot may not have a guest screen yet. Replace this bootstrap size as soon as the
    // launcher publishes the actual current screen mode; never infer a native multiplier from it.
    int width = size == null ? Math.max(1, Math.round(nativeTexture.getWidth() * axes[0])) : size[0];
    int height = size == null ? Math.max(1, Math.round(nativeTexture.getHeight() * axes[1])) : size[1];
    if (nativeAttached && width == nativeBufferWidth && height == nativeBufferHeight) return;
    nativeTexture.setSourceSize(width, height);
    com.github.eka2l1.emu.Emulator.surfaceChanged(nativeSurface, width, height);
    nativeBufferWidth = width;
    nativeBufferHeight = height;
  }

  private void detachNativeSurface() {
    handler.removeCallbacks(nativeRenderBufferRefresh);
    // Keep guest producer geometry through pause/reattach. A busy native query on resume
    // must not replace a known guest-sized buffer with physical TextureView pixels.
    if (nativeAttached) {
      com.github.eka2l1.emu.Emulator.surfaceDestroyed();
      nativeAttached = false;
    }
  }

  private void closeNativeSession() {
    final EkaRuntime closingRuntime = eka;
    final boolean installingNgage2 = nativeTaskId.equals("sis:" + InstallPackagePolicy.NGAGE_INSTALLER_UID);
    com.github.eka2l1.emu.Emulator.invalidatePendingInput();
    detachNativeSurface();
    nativeBufferWidth = nativeBufferHeight = 0;
    nativeLaunchReady = false;
    nativeRunning = false;
    nativeTaskId = "";
    final long closingGeneration = ++nativeSessionGeneration;
    nativeClosePending = true;
    nativeSurface = null;
    SisPresentationView closingView = nativePresentation;
    nativePresentation = null;
    if (closingView != null) closingView.release();
    worker.execute(
        () -> {
          String failure = null;
          try {
            if (!com.github.eka2l1.emu.Emulator.closeSessionNative())
              failure = "Sessão nativa ainda está fechando, tente novamente mais tarde";
            else if (installingNgage2) closingRuntime.markInstalledAppsChanged();
          } catch (RuntimeException error) {
            failure = errorText(error);
          }
          final String closeFailure = failure;
          handler.post(
              () -> {
                if (nativeSessionGeneration != closingGeneration) return;
                if (closeFailure == null) {
                  nativeClosePending = false;
                  if (installingNgage2 && closingRuntime == eka) invalidateInstalledApps();
                  else requestInstalledAppsRefresh();
                } else notice("Falha na liberação durante execução", "Sessão nativa ainda não confirmada como liberada:" + closeFailure);
              });
        });
  }

  private void releaseRuntimeInput() {
    TaskSession owner = taskSessions.get(activeTaskId);
    if (owner != null && owner.isRuntime()) owner.releaseInput();
    for (String key : new ArrayList<>(runtimePressedKeys)) runtimeKey(key, false);
    runtimePressedKeys.clear();
    runtimeHeld = "";
  }

  private void stopRuntime() {
    releaseRuntimeInput();
    if (nativeRunning) {
      detachNativeSurface();
      closeNativeSession();
    }
    nativeTexture = null;
    if (javaRunning) {
      javaRunning = false;
      javaClosePending = true;
      closeInlineMidlet();
    }
  }

  private void startJava(String path, String name) {
    String taskId = "java:" + path;
    if (taskSessions.containsKey(taskId)) {
      switchToTask(taskId);
      return;
    }
    if (blockSecondRuntime(taskId)) return;
    runtimeBase(name, () -> startJava(path, name));
    javaSessionGeneration++;
    javaTaskId = taskId;
    javaRunning = true;
    javaClosePending = false;
    registerTask(taskId, TaskSession.Kind.JAVA, name, taskIcon(taskId, "SIS / Java"));
    updateBackdropPlayback();
    FrameLayout viewport =
        new FrameLayout(this) {
          @Override
          protected void onMeasure(int widthSpec, int heightSpec) {
            float[] axes =
                LcdDisplayPolicy.transform(lcdRotation, 0, 0,
                    handset.lcdWidth * shell.scale, handset.lcdHeight * shell.scale);
            javax.microedition.lcdui.Canvas.setHostPresentationPixelScale(axes[0], axes[1]);
            // The runtime fits or stretches guest pixels inside the complete handset LCD.
            // Constraining this parent to 3:4 makes the stretch option unable to fill the LCD.
            super.onMeasure(widthSpec, heightSpec);
          }
        };
    javaViewport = viewport;
    body.addView(viewport, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    setInlineGuestChromeVisible(false);
    try {
      new GameFrameRateSettings(this).applyJava();
      new GameGraphicsSettings(this).applyJava();
      GameGraphicsSettings javaGraphics = new GameGraphicsSettings(this);
      setInlineDefaultCanvasResolution(javaGraphics.getJavaInternalWidth(), javaGraphics.getJavaInternalHeight());
      float[] axes = LcdDisplayPolicy.transform(lcdRotation, 0, 0,
            handset.lcdWidth * shell.scale, handset.lcdHeight * shell.scale);
      javax.microedition.lcdui.Canvas.setHostPresentationPixelScale(axes[0], axes[1]);
      launchInlineMidlet(path, name, viewport);
    } catch (RuntimeException error) {
      onInlineRuntimeError(errorText(error), error);
    }
    foot("Tecla de seleção esquerda", () -> tapRuntime("SOFT_LEFT"), "Tecla de seleção direita", () -> tapRuntime("SOFT_RIGHT"));
    title.setOnClickListener(v -> runtimeExitMenu());
  }

  private void onNativeTaskFinished(String taskId, long sessionGeneration) {
    if (!isCurrentNativeSession(taskId, sessionGeneration)) return;
    TaskSession session = taskSessions.get(taskId);
    if (session == null || session.kind != TaskSession.Kind.SYMBIAN) return;
    boolean wasForeground = taskId.equals(activeTaskId);
    View retained = retainedTaskViews.remove(taskId);
    if (retained != null && retained.getParent() instanceof ViewGroup)
      ((ViewGroup) retained.getParent()).removeView(retained);
    if (nativeTexture != null && nativeTexture.getParent() instanceof ViewGroup)
      ((ViewGroup) nativeTexture.getParent()).removeView(nativeTexture);
    releaseRuntimeInput();
    finishTask(taskId);
    nativeTexture = null;
    detachNativeSurface();
    closeNativeSession();
    if (wasForeground) runtimeManager();
  }

  private void runtimeExitMenu() {
    boolean javaGame = javaRunning;
    sheet("Executar programa", new String[] {"Continuar", "Configurações de jogos", "Sair do programa"},
        new Runnable[] {() -> {}, () -> push(() -> gameTypeSettings(javaGame)), this::exitActiveRuntime});
  }

  private void exitActiveRuntime() {
    String taskId = activeTaskId;
    if (nativeRunning || javaRunning) stopRuntime();
    if (!taskId.isEmpty()) finishTask(taskId);
    runtimeManager();
  }

  private void tapRuntime(String key) {
    if (runtimeKey(key, true)) scheduleRuntimeKeyUp(key);
  }

  private void scheduleRuntimeKeyUp(String key) {
    final TaskSession owner = taskSessions.get(activeTaskId);
    final long generation = owner == null ? -1 : owner.inputGeneration();
    handler.postDelayed(
        () -> {
          if (TaskPolicy.canDeliverInput(owner, taskSessions.get(activeTaskId), generation))
            runtimeKey(key, false);
        },
        90);
  }

  private boolean runtimeKey(String key, boolean down) {
    int editorCode = androidRuntimeKey(key);
    if (!down && javaEditorHandsetKeys.containsKey(editorCode)) {
      EditText owner = javaEditorHandsetKeys.remove(editorCode);
      if (owner == getInlineTextInputEditor()) dispatchInlineTextInputKey(editorCode, false);
      runtimePressedKeys.remove(key);
      return true;
    }
    TaskSession currentRuntime = taskSessions.get(activeTaskId);
    if ((!nativeRunning && !javaRunning)
        || activeTaskId.isEmpty()
        || currentRuntime == null
        || !currentRuntime.isRuntime()
        || (down && overlay != null)
        || key.equals("POWER")) return false;
    if (key.equals("MENU")) {
      if (down) runtimeExitMenu();
      return true;
    }
    int code = nativeKey(key);
    if (code < 0) return true;
    if (nativeRunning && !nativeLaunchReady) return true;
    if (nativeRunning) com.github.eka2l1.emu.Emulator.pressKey(code, down ? 0 : 1);
    else {
      int androidCode = androidRuntimeKey(key);
      EditText editor = getInlineTextInputEditor();
      if (androidCode != KeyEvent.KEYCODE_UNKNOWN && editor != null
          && dispatchInlineTextInputKey(androidCode, down)) {
        if (down) { javaEditorHandsetKeys.put(androidCode, editor); runtimePressedKeys.add(key); }
        else runtimePressedKeys.remove(key);
        return true;
      }
      if (androidCode != KeyEvent.KEYCODE_UNKNOWN) {
        if (down) inlineKeyDown(androidCode);
        else inlineKeyUp(androidCode);
      }
    }
    if (down) runtimePressedKeys.add(key);
    else runtimePressedKeys.remove(key);
    return true;
  }

  private int nativeKey(String key) {
    if (key.length() == 1) return key.equals("#") ? 0x7f : key.charAt(0);
    switch (key) {
      case "UP":
        return 0x10;
      case "DOWN":
        return 0x11;
      case "LEFT":
        return 0x0e;
      case "RIGHT":
        return 0x0f;
      case "OK":
        return 0xa7;
      case "SOFT_LEFT":
        return 0xa4;
      case "SOFT_RIGHT":
        return 0xa5;
      case "CLEAR":
        return 1;
      case "EDIT":
        return 0x12;
      case "CALL":
        return 0xb4;
      case "END":
        return 0xb5;
      default:
        return -1;
    }
  }

  private int androidRuntimeKey(String key) {
    if (key.length() == 1) {
      if (key.equals("*")) return KeyEvent.KEYCODE_STAR;
      if (key.equals("#")) return KeyEvent.KEYCODE_POUND;
      return KeyEvent.KEYCODE_0 + key.charAt(0) - '0';
    }
    switch (key) {
      case "UP":
        return KeyEvent.KEYCODE_DPAD_UP;
      case "DOWN":
        return KeyEvent.KEYCODE_DPAD_DOWN;
      case "LEFT":
        return KeyEvent.KEYCODE_DPAD_LEFT;
      case "RIGHT":
        return KeyEvent.KEYCODE_DPAD_RIGHT;
      case "OK":
        return KeyEvent.KEYCODE_DPAD_CENTER;
      case "SOFT_LEFT":
        return KeyEvent.KEYCODE_SOFT_LEFT;
      case "SOFT_RIGHT":
        return KeyEvent.KEYCODE_SOFT_RIGHT;
      case "CLEAR":
        return KeyEvent.KEYCODE_DEL;
      case "EDIT":
        return KeyEvent.KEYCODE_SHIFT_LEFT;
      case "CALL":
        return KeyEvent.KEYCODE_CALL;
      case "END":
        return KeyEvent.KEYCODE_ENDCALL;
      default:
        return KeyEvent.KEYCODE_UNKNOWN;
    }
  }

  @Override
  protected void onInlineRuntimeError(String message, Throwable error) {
    final String taskId = javaTaskId;
    final long generation = javaSessionGeneration;
    handler.post(
        () -> {
          if (!TaskPolicy.acceptsSessionCallback(
              taskId, generation, javaTaskId, javaSessionGeneration)) return;
          finishJavaTask(taskId, generation);
          notice("Falha ao executar Java", message);
        });
  }

  @Override
  protected void onInlineMidletFinished() {
    final String taskId = javaTaskId;
    final long generation = javaSessionGeneration;
    if (Looper.myLooper() == Looper.getMainLooper()) finishJavaTask(taskId, generation);
    else handler.post(() -> finishJavaTask(taskId, generation));
  }

  private void finishJavaTask(String taskId, long generation) {
    if (!TaskPolicy.acceptsSessionCallback(taskId, generation, javaTaskId, javaSessionGeneration))
      return;
    boolean wasForeground = taskId.equals(activeTaskId);
    if (wasForeground) releaseRuntimeInput();
    finishTask(taskId);
    javaRunning = false;
    javaClosePending = false;
    javaTaskId = "";
    javaSessionGeneration++;
    javaViewport = null;
    requestInstalledAppsRefresh();
    if (wasForeground) runtimeManager();
  }

  @Override
  protected void onInlineExitRequested() {
    final String taskId = javaTaskId;
    final long generation = javaSessionGeneration;
    handler.post(
        () -> {
          if (!javaRunning
              || !TaskPolicy.acceptsSessionCallback(
                  taskId, generation, javaTaskId, javaSessionGeneration)) return;
          if (taskId.equals(activeTaskId)) exitActiveRuntime();
          else {
            stopRuntime();
            finishTask(taskId);
          }
        });
  }

  @Override
  protected boolean onInlinePlatformRequest(String url) {
    handler.post(() -> push(() -> webPage(url)));
    return true;
  }

  @Override
  protected boolean onInlineAlert(javax.microedition.lcdui.Alert alert, Runnable dismiss) {
    javax.microedition.lcdui.Command[] commands = alert.getHostCommands();
    if (commands.length == 0) {
      sheetContent(
          alert.getTitle(), alert.getString(), new String[] {"OK"}, new Runnable[] {dismiss});
      overlayCancel = dismiss;
      if (alert.getTimeout() > 0) {
        View pending = overlay;
        handler.postDelayed(
            () -> {
              if (overlay == pending) dismissOverlay();
            },
            alert.getTimeout());
      }
    } else {
      String[] labels = new String[commands.length];
      Runnable[] actions = new Runnable[commands.length];
      for (int i = 0; i < commands.length; i++) {
        javax.microedition.lcdui.Command command = commands[i];
        labels[i] = command.getLabel();
        actions[i] =
            () -> {
              alert.fireCommandAction(command);
              dismiss.run();
            };
      }
      sheetContent(alert.getTitle(), alert.getString(), labels, actions);
      overlayCancel = dismiss;
    }
    return true;
  }

  @Override
  protected void onInlineMenuRequested() {
    runtimeExitMenu();
  }

  @Override
  protected boolean isInlineHostKeyboardEnabled() { return true; }

  @Override
  protected boolean onInlineHostTextInputRequested(EditText editor) {
    if (!resumed || !powered || !javaRunning || !javaTaskId.equals(activeTaskId)
        || !isInlineTextInputActive(editor) || overlay != null) return false;
    inputOverlayFormState = new InputOverlayFormState();
    releaseRuntimeInput();
    releaseMrpInput();
    final FrameLayout window = new FrameLayout(this);
    overlay = window;
    javaInlineInputWindow = window;
    javaInlineInputEditor = editor;
    // Keep the original TextBox/Form editor attached and visible above this keyboard.
    // Inserting through its live Editable preserves MIDP TextWatchers, filters and caret.
    lcd.addView(window, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout card = vertical();
    card.setPadding(5, 4, 5, 4);
    card.setBackground(themeBackground());
    window.addView(card, new FrameLayout.LayoutParams(-1,
        Math.min(238, lcdContentHeight() - 48), Gravity.BOTTOM));
    formFields.add(editor);
    innerKeyboard(card, editor, false);
    Runnable complete = () -> {
      if (overlay != window || javaInlineInputEditor != editor
          || !isInlineTextInputActive(editor) || !readyToSubmitText()) return;
      dismissInlineHostTextInput();
      // Same completion path as the original visible Done/IME action. Form completion
      // ends a field; TextBox alone may dispatch its unambiguous original OK command.
      if (isInlineTextInputActive(editor)) finishInlineTextInput();
    };
    keyboardComplete = complete;
    overlaySubmit = complete;
    overlayCancel = this::dismissInlineHostTextInput;
    overlayLastFocus = editor;
    setGuestEditorImeEnabled(false);
    return true;
  }

  @Override
  protected void onInlineHostTextInputClosed(EditText editor) {
    if (javaInlineInputEditor != editor || javaInlineInputWindow == null) return;
    if (overlay == javaInlineInputWindow) {
      overlayCancel = null;
      dismissOverlay();
    } else {
      javaInlineInputWindow = null;
      javaInlineInputEditor = null;
    }
  }

  @Override
  protected void onInlineInputVisibilityChanged(boolean visible) {
    setGuestEditorImeEnabled(visible && !isInlineHostKeyboardEnabled()
        && javaRunning && javaTaskId.equals(activeTaskId) && overlay == null);
    if (!visible) dismissInlineHostTextInput();
  }

  private boolean isJavaNativeScreen() {
    javax.microedition.lcdui.Displayable current = getCurrent();
    return javaRunning && javaTaskId.equals(activeTaskId) && current != null
        && !(current instanceof javax.microedition.lcdui.Canvas);
  }

  private boolean isNativeEditorHardwareKey(KeyEvent event) {
    int code = event.getKeyCode();
    return (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER)
        || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        || code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL
        || code == KeyEvent.KEYCODE_TAB || code == KeyEvent.KEYCODE_SPACE
        || code == KeyEvent.KEYCODE_SHIFT_LEFT || code == KeyEvent.KEYCODE_SHIFT_RIGHT
        || event.getUnicodeChar() != 0;
  }

  private void setGuestEditorImeEnabled(boolean enabled) {
    Window window = getWindow();
    if (enabled) {
      window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
      // Keep the handset fixed while Android pans the focused native guest editor into view.
      window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
          | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    } else {
      if (lcd != null) hideSystemKeyboard();
      window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
      window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
          | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
  }

  private void deviceInfo() {
    base("Gerenciamento de dispositivos", this::deviceInfo);
    Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    int level = battery == null ? 0 : battery.getIntExtra("level", 0),
        max = battery == null ? 100 : battery.getIntExtra("scale", 100);
    textPage(
        "Modelo:"
            + Build.MANUFACTURER
            + " "
            + Build.MODEL
            + "\nAndroid："
            + Build.VERSION.RELEASE
            + "\nAPI："
            + Build.VERSION.SDK_INT
            + "\nBateria:"
            + (max > 0 ? level * 100 / max : 0)
            + "%\n\nArmazenamento do app:\n"
            + device.defaultFilesDirectory()
            + "\n\nO modo de transferência USB e as operações do administrador do dispositivo são gerenciados pelo Android, sem acesso direto pelo app.");
  }

  private void locationPage() {
    base("Localização", this::locationPage);
    if (!require("Localização", Manifest.permission.ACCESS_COARSE_LOCATION)) return;
    android.location.LocationManager lm =
        (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
    TextView result = label("Obtendo localização…\n\nExige que a localização do dispositivo esteja ativada", 22, fg);
    result.setPadding(12, 12, 12, 12);
    result.setGravity(Gravity.TOP);
    body.addView(result, new FrameLayout.LayoutParams(-1, -1));
    int epoch = pageEpoch;
    android.location.LocationListener listener =
        new android.location.LocationListener() {
          public void onLocationChanged(android.location.Location l) {
            if (epoch != pageEpoch) return;
            result.setText(
                String.format(
                    Locale.ROOT,
                    "Latidude: %.6f\nLongitude: %.6f\nPrecisão: %.0f metros\n\nO mapa é exibido no navegador interno.",
                    l.getLatitude(),
                    l.getLongitude(),
                    l.getAccuracy()));
            foot(
                "Mapas",
                () ->
                    push(
                        () ->
                            webPage(
                                "https://www.openstreetmap.org/#map=16/"
                                    + l.getLatitude()
                                    + "/"
                                    + l.getLongitude())),
                "Voltar",
                MainActivity.this::back);
          }

          public void onProviderEnabled(String p) {}

          public void onProviderDisabled(String p) {}

          public void onStatusChanged(String p, int s, Bundle b) {}
        };
    try {
      android.location.Location last =
          lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER);
      if (last != null) listener.onLocationChanged(last);
      lm.requestSingleUpdate(
          android.location.LocationManager.NETWORK_PROVIDER, listener, Looper.getMainLooper());
      handler.postDelayed(() -> lm.removeUpdates(listener), 15000);
    } catch (SecurityException e) {
      result.setText("O Android revogou a permissão de localização.");
    } catch (Exception e) {
      result.setText("Localização indisponível no momento.\n\nConfirme se a localização do dispositivo está ativada.\n" + e.getMessage());
    }
  }

  private void openSourceLicenses() {
    try {
      JSONArray components = new JSONObject(readBundledLicense("open-source/catalog.json"))
          .getJSONArray("components");
      List<DeviceServices.Row> rows = new ArrayList<>();
      for (int i = 0; i < components.length(); i++) {
        JSONObject component = components.getJSONObject(i);
        rows.add(new DeviceServices.Row(component.getString("title"),
            component.getString("license"), Integer.toString(i)));
      }
      list("Licença open source", rows,
          row -> {
            JSONObject component = components.optJSONObject(Integer.parseInt(row.key));
            if (component != null) push(() -> openSourceComponent(component));
          }, this::openSourceLicenses);
      foot("Ver", this::accept, "Voltar", this::back);
    } catch (IOException | JSONException e) {
      notice("Licença open source", "Não foi possível ler o contrato incluído no pacote." + errorText(e));
    }
  }

  private void openSourceComponent(JSONObject component) {
    try {
      String name = component.getString("title");
      List<DeviceServices.Row> rows = new ArrayList<>();
      List<Runnable> actions = new ArrayList<>();
      rows.add(new DeviceServices.Row("Descrição do componente", component.getString("license"), "0"));
      actions.add(() -> push(() -> licenseTextPage(name,
          component.optString("description") + "\n\n" + component.optString("license"))));
      JSONArray documents = component.getJSONArray("documents");
      for (int i = 0; i < documents.length(); i++) {
        JSONObject document = documents.getJSONObject(i);
        String heading = document.getString("title"), path = document.getString("path");
        rows.add(new DeviceServices.Row(heading, "Leitura offline · Protocolo / Texto original dos direitos autorais",
            Integer.toString(actions.size())));
        actions.add(() -> {
          try {
            String text = readBundledLicense(path);
            if (path.endsWith(".html")) text = Html.fromHtml(text).toString();
            String content = text;
            push(() -> licenseTextPage(heading, content));
          } catch (IOException e) {
            notice("Não foi possível abrir o protocolo", errorText(e));
          }
        });
      }
      JSONArray sources = component.optJSONArray("sources");
      if (sources != null) for (int i = 0; i < sources.length(); i++) {
        JSONObject source = sources.getJSONObject(i);
        String heading = source.getString("title"), url = source.getString("url");
        if (!url.startsWith("https://") && !url.startsWith("http://"))
          throw new IOException("Invalid license source URL");
        rows.add(new DeviceServices.Row(heading, url, Integer.toString(actions.size())));
        actions.add(() -> push(() -> webPage(url, false)));
      }
      list(name, rows, row -> actions.get(Integer.parseInt(row.key)).run(),
          () -> openSourceComponent(component));
      foot("Ver", this::accept, "Voltar", this::back);
    } catch (IOException | JSONException e) {
      notice("Licença open source", "Não foi possível ler as informações do componente." + errorText(e));
    }
  }

  private String readBundledLicense(String path) throws IOException {
    try (Reader reader = new InputStreamReader(getAssets().open(path), "UTF-8")) {
      StringBuilder text = new StringBuilder();
      char[] buffer = new char[4096];
      int count;
      while ((count = reader.read(buffer)) != -1) {
        if (text.length() + count > 1024 * 1024)
          throw new IOException("License document exceeds reading limit");
        text.append(buffer, 0, count);
      }
      return text.toString();
    }
  }

  private void licenseTextPage(String name, String text) {
    base(name, () -> licenseTextPage(name, text));
    ScrollView scroll = new ScrollView(this);
    TextView content = label(text, 16, fg);
    content.setPadding(12, 10, 12, 12);
    content.setGravity(Gravity.TOP);
    content.setLineSpacing(2, 1.05f);
    scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
    body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
    foot("Virar página", () -> scroll.pageScroll(View.FOCUS_DOWN), "Voltar", this::back);
  }

  private void help() {
    base("Instruções de uso", this::help);
    textPage(
        handset.powerHint()
            + "\n\n"
            + "Direcionais selecionam, central confirma; tecla menu abre menu, tecla de seleção dir. volta. N79, 5730, 5320: toque curto no botão vermelho volta à tela inicial ou desliga, toque longo abre menu de energia; botão lateral laranja do Ultra volta à tela inicial.\n\n"
            + "Os atalhos horizontais da tela inicial podem ser selecionados para a esquerda/direita; pressione para entrar na lista de agenda e instruções, confirme no centro para abrir.\n\n"
            + "Menu principal → Ferramentas → Configurações → Aparência do corpo. Alterne entre Ultra, N79, 5730, 5320, N82 e N-Gage QD com salvamento automático; QD fica em modo paisagem automático. O guia de 6 passos na primeira inicialização também explica esse acesso. 5730"
            + " As três teclas de mídia à esquerda são Anterior, Reproduzir/Pausar e Próxima. A vibração das teclas pode ser ativada/desativada independentemente, seguindo o feedback tátil do Android. O software integrado mantém configurações de som; apenas em SIS / Java"
            + " Sons de tecla desativados durante a execução de apps externos; a música própria do app não é afetada.\n\n"
            + "Calendário: use as 4 direções para escolher a data, muda o mês ao passar do limite, OK cria novo compromisso na data. Na edição, cima/baixo seleciona campo ou linha do teclado, esq./dir. move cursor ou escolhe tecla, OK confirma entrada; tecla esq. salva ou calcula.\n\n"
            + "Arquivos, SMS, Contatos, Fotos, Mídia, Gravações, Notas, Temas e Navegador são todos exibidos dentro do dispositivo. TTPod para música, RealPlayer"
            + " Usado para vídeos. O modo de tema oferece sete esquemas de cores, com plano de fundo personalizado exibido com prioridade.\n\n"
            + "O texto pode ser inserido usando o teclado na tela interna ou por múltiplos toques nas teclas numéricas. Após mudar para “中文”, insira Pinyin e escolha as palavras candidatas, ‹/› para virar a página; teclas numéricas 2–9 para múltiplos toques nas letras do Pinyin, 0 seleciona a primeira opção, 1 separa sílabas, * / # viram a página. Nomes podem ser selecionados caractere por caractere, v representa ü.\n\n"
            + "Ao discar, é possível escolher entre o telefone do celular ou Ultra; apenas chamadas internas exigem a função de telefone padrão. O navegador suporta pinça para zoom e método de entrada do celular. SMS exige cartão SIM e permissões do sistema; a primeira autorização de diretório de arquivos exige"
            + " Página de autorização do Android.\n\n"
            + "SIS/SISX/JAR/JAD podem ser instalados diretamente do Arquivos. O dispositivo padrão é S60v3 Nokia"
            + " 5320, o gerenciamento de programas oculta softwares do sistema do firmware. Programas instalados são exibidos na pasta “Jogos”; opções alteram entre grade ou lista. Pressione a tecla Menu para sair ao executar.");
    foot("Guia de teclas", this::showHandsetGuide, "Voltar", this::back);
  }

  private void startBoot() {
    if (powered) return;
    installedCatalog.boot();
    requestInstalledAppsRefresh();
    powered = true;
    booting = true;
    soundEffects.playStartup(true);
    history.clear();
    releaseContent();
    releaseBackdrop();
    releaseBoot();
    lcd.removeAllViews();
    lcd.setBackgroundColor(Color.WHITE);
    TextureView texture = new TextureView(this);
    lcd.addView(texture, new FrameLayout.LayoutParams(-1, -1));
    final int epoch = pageEpoch;
    texture.setSurfaceTextureListener(
        new TextureView.SurfaceTextureListener() {
          public void onSurfaceTextureAvailable(SurfaceTexture surface, int w, int h) {
            if (!booting || epoch != pageEpoch) return;
            try {
              bootPlayer = new MediaPlayer();
              try (android.content.res.AssetFileDescriptor fd =
                  getAssets().openFd("video/nokia-startup.mp4")) {
                bootPlayer.setDataSource(
                    fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
              }
              videoSurface = new Surface(surface);
              bootPlayer.setSurface(videoSurface);
              bootPlayer.setVolume(muted ? 0 : 1, muted ? 0 : 1);
              bootPlayer.setOnPreparedListener(
                  mp -> {
                    bootReady = true;
                    if (booting && resumed) mp.start();
                  });
              bootPlayer.setOnCompletionListener(
                  mp -> {
                    booting = false;
                    releaseBoot();
                    if (videoSurface != null) {
                      videoSurface.release();
                      videoSurface = null;
                    }
                    home();
                  });
              bootPlayer.setOnErrorListener(
                  (mp, what, extra) -> {
                    booting = false;
                    releaseBoot();
                    home();
                    notice("Animação de inicialização", "Este dispositivo não pode decodificar o vídeo integrado.");
                    return true;
                  });
              bootPlayer.prepareAsync();
            } catch (IOException e) {
              booting = false;
              releaseBoot();
              home();
              notice("Animação de inicialização", String.valueOf(e.getMessage()));
            }
          }

          public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}

          public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
            return true;
          }

          public void onSurfaceTextureUpdated(SurfaceTexture s) {}
        });
    shell.invalidate();
  }

  private void powerMenu() {
    sheet(
        "Liga/Desliga",
        new String[] {"Desligar", "Reiniciar", "Perfis"},
        new Runnable[] {
          this::powerOff,
          () -> {
            powerOff();
            startBoot();
          },
          () -> push(this::profiles)
        });
  }

  private void powerOff() {
    discardTaskSessions();
    releaseContent();
    releaseBackdrop();
    releaseBoot();
    powered = false;
    booting = false;
    soundEffects.stopAll();
    history.clear();
    overlay = null;
    currentPage = null;
    lcd.removeAllViews();
    lcd.setBackgroundColor(Color.BLACK);
    shell.invalidate();
  }

  private boolean canRepeatMenuNavigation() {
    if (!powered || booting || !resumed || !menuWindowFocused) return false;
    if (overlay != null || taskSwitcherOpen) return true;
    // Each embedded player/runtime owns its press/release and optional repeat loop.
    return portableGames == null && !isRuntimeForeground() && mrpGame == null
        && brickGame == null && snakeView == null && browser == null
        && flashPlayer == null && mediaPanel == null && camera == null;
  }

  private MenuNavigationRepeat menuNavigation() {
    if (menuNavigation == null) menuNavigation = new MenuNavigationRepeat(
        new MenuNavigationRepeat.Scheduler() {
          public void postDelayed(Runnable action, long delay) { handler.postDelayed(action, delay); }
          public void removeCallbacks(Runnable action) { handler.removeCallbacks(action); }
        }, new MenuNavigationRepeat.Host() {
          public boolean canMove() { return canRepeatMenuNavigation(); }
          public void move(String direction) { key(direction); }
        });
    return menuNavigation;
  }

  private boolean beginMenuNavigation(String source, String direction) {
    return MenuNavigationRepeat.isDirection(direction) && canRepeatMenuNavigation()
        && menuNavigation().press(source, direction);
  }

  private boolean releaseMenuNavigation(String source) {
    return menuNavigation != null && menuNavigation.release(source);
  }

  void cancelMenuNavigation() {
    if (menuNavigation != null) menuNavigation.cancel();
  }

  private void key(String key) {
    if (key.isEmpty() || !powered || booting) return;
    if (portableGames != null && overlay == null && !taskSwitcherOpen) {
      PortableGamesPage target = portableGames;
      String owner = "portable-tap:" + (++portableTapSerial);
      target.handleKey(key, true, owner);
      handler.postDelayed(() -> { if (portableGames == target) target.handleKey(key, false, owner); }, 90);
      return;
    }
    if (handset.usesEndAsPower() && key.equals("POWER")) {
      key("END");
      return;
    }
    if (key.equals("END")) {
      endToStandby();
      return;
    }
    if (taskSwitcherOpen) {
      handleTaskSwitcherKey(key);
      return;
    }
    if (overlay != null) {
      if (overlaySubmit != null && editing != null) {
        if (key.equals("CLEAR")) {
          erase();
          return;
        }
        if (key.length() == 1) {
          typeDigit(key);
          return;
        }
      }
      if (brickGame != null && (key.equals("LEFT") || key.equals("RIGHT"))
          && scrollReadingPage(overlay, key)) return;
      if (key.equals("SOFT_RIGHT") || key.equals("CLEAR") || key.equals("END")) {
        if (!key.equals("END") && overlayMenuBack != null) overlayMenuBack.run();
        else dismissOverlay();
        return;
      }
      if (ttpodScreen && overlayMenuBack != null && key.equals("LEFT")) {
        overlayMenuBack.run();
        return;
      }
      if (ttpodScreen && key.equals("RIGHT")) {
        View focus = overlay.findFocus();
        if (focus == null) focus = overlayLastFocus;
        if (focus instanceof TextView
            && ((TextView) focus).getText().toString().trim().endsWith("▶")) accept();
        return;
      }
      if (key.equals("OK") || key.equals("POWER") || key.equals("SOFT_LEFT")) {
        accept();
        return;
      }
      if (key.equals("UP") || key.equals("DOWN")) {
        View focus = overlay.findFocus();
        if (focus == null) focus = overlayLastFocus;
        View next =
            focus == null
                ? null
                : focus.focusSearch(key.equals("UP") ? View.FOCUS_UP : View.FOCUS_DOWN);
        ArrayList<View> menuItems = new ArrayList<>();
        for (View candidate : overlay.getFocusables(View.FOCUS_FORWARD))
          if ("shell-overlay-choice".equals(candidate.getTag())
              && candidate.isShown()
              && candidate.isEnabled()) menuItems.add(candidate);
        if (!menuItems.isEmpty()) {
          int current = menuItems.indexOf(focus);
          int direction = key.equals("UP") ? -1 : 1;
          next = menuItems.get((current + direction + menuItems.size()) % menuItems.size());
        }
        if (next != null) {
          overlayLastFocus = next;
          next.requestFocusFromTouch();
        }
      }
      return;
    }
    if (qdShell != null && !key.equals("END") && !key.equals("CALL")
        && !key.equals("MENU") && !key.equals("EDIT")) {
      final QdShellView target = qdShell;
      if (!target.isMenuVisible() && key.equals("OK")) {
        openMainMenu();
        return;
      }
      boolean consumed = target.handleKey(key.equals("OK") ? "CENTER" : key, true);
      target.handleKey(key.equals("OK") ? "CENTER" : key, false);
      if (consumed) return;
      if (!target.isMenuVisible() && key.length() == 1 && "0123456789*#".contains(key)) {
        dial = key; push(this::dialer); return;
      }
    }
    if (key.equals("EDIT")) {
      if (javaRunning && javaTaskId.equals(activeTaskId)) requestInlineTextInput();
      else if (editing != null) {
        inputMode = "123".equals(inputMode) ? "abc" : "abc".equals(inputMode) ? "中文" : "123";
        lastDigit = "";
        if (keyboard != null) renderKeyboard(calculatorKeyboard);
      }
      return;
    }
    if (mrpCommand(key)) return;
    if (brickCommand(key)) return;
    if (key.equals("END") && camera != null && camera.handleKey("BACK")) return;
    if (camera != null && camera.handleKey(key)) return;
    if (browserKey(key, true)) {
      final BrowserPanel target = browser;
      final FlashPanel flashTarget = flashPlayer;
      final TaskSession owner = taskSessions.get(activeTaskId);
      final long generation = owner == null ? -1 : owner.inputGeneration();
      handler.postDelayed(
          () -> {
            if (browser == target && flashPlayer == flashTarget
                && TaskPolicy.canDeliverInput(owner, taskSessions.get(activeTaskId), generation))
              browserKey(key, false);
          },
          90);
      return;
    }
    if (key.equals("END")) {
      if (UltraCallService.active != null) UltraCallService.active.disconnect();
      else home();
      return;
    }
    if (runtimeKey(key, true)) {
      scheduleRuntimeKeyUp(key);
      return;
    }
    if (onlineMusicPage != null && onlineMusicPage.handleKey(key)) return;
    if (onlineMusicPage != null && embeddedMusicKey(onlineMusicPage, key)) return;
    if ("TTPod · Configurações".equals(pageName) && embeddedMusicKey(body, key)) return;
    if (mediaPanel != null && mediaPanel.handleKey(key, true)) {
      final MediaPlayerPanel target = mediaPanel;
      handler.postDelayed(
          () -> {
            if (mediaPanel == target) target.handleKey(key, false);
          },
          90);
      return;
    }
    if (key.equals("CALL")) {
      if ("Discagem".equals(pageName)) confirmCall();
      else if (UltraCallService.active != null) callPage();
      else push(this::dialer);
      return;
    }
    if (pageName.equals("Telefone")
        && UltraCallService.active != null
        && key.length() == 1
        && "0123456789*#".contains(key)) {
      android.telecom.Call call = UltraCallService.active;
      call.playDtmfTone(key.charAt(0));
      handler.postDelayed(call::stopDtmfTone, 180);
      return;
    }
    if (key.equals("CLEAR")) {
      if (editing != null) {
        erase();
        return;
      }
      DeviceServices.Row selectedGame = selectedInstalledGame();
      if (selectedGame != null) {
        confirmUninstallGame(selectedGame);
        return;
      }
      if (pageName.equals("Discagem")) {
        if (!dial.isEmpty()) dial = dial.substring(0, dial.length() - 1);
        dialer();
        return;
      }
      back();
      return;
    }
    if (key.equals("MENU")) {
      if (ttpodScreen && optionAction != null) {
        optionAction.run();
        return;
      }
      if (browser != null) {
        browser.showMenu();
        return;
      }
      openMainMenu();
      return;
    }
    if (key.equals("END")) {
      if (UltraCallService.active != null) UltraCallService.active.disconnect();
      else home();
      return;
    }
    if (key.equals("SOFT_RIGHT")) {
      rightAction.run();
      return;
    }
    if (key.equals("SOFT_LEFT")) {
      leftAction.run();
      return;
    }
    if (key.equals("CAMERA")) {
      if (camera != null) camera.capture();
      else push(this::cameraPage);
      return;
    }
    if (key.equals("PROFILE")) {
      push(this::profiles);
      return;
    }
    if (key.equals("MEDIA") || key.equals("MEDIA_PREVIOUS") || key.equals("MEDIA_NEXT")) {
      // Active players consume all three controls above, including their matching key-up.
      if (mediaPanel != null) toggleMedia();
      else push(() -> mediaHome(false));
      return;
    }
    if (snakeView != null && pageName.equals("Snake")) {
      snakeView.key(key);
      return;
    }
    if (key.equals("OK") || key.equals("POWER")) {
      accept();
      return;
    }
    if (key.equals("LEFT") || key.equals("RIGHT") || key.equals("UP") || key.equals("DOWN")) {
      if (pageDirection != null) pageDirection.accept(key);
      else if (navigateForm(key)) {
        // Fields and the on-screen keyboard share a visible directional cursor.
      } else if ("Tela inicial".equals(pageName) && choices.size() == shortcuts.length + 2) {
        select(HomeNavigation.move(index, homeShortcutIndex, key));
      } else if (!choices.isEmpty()) {
        select(
            index
                + (key.equals("LEFT")
                    ? -1
                    : key.equals("RIGHT") ? 1 : key.equals("UP") ? -columns : columns));
      } else scrollReadingPage(body, key);
      return;
    }
    if (key.length() == 1) {
      if (pageName.equals("Discagem")) {
        dial += key;
        dialer();
      } else if (editing != null) {
        typeDigit(key);
      } else if (pageName.equals("Tela inicial")) {
        dial = key;
        push(this::dialer);
      } else if (Character.isDigit(key.charAt(0)) && !key.equals("0") && !actions.isEmpty()) {
        int n = key.charAt(0) - '1';
        if (n < actions.size()) {
          select(n);
          final int epoch = pageEpoch;
          final View target = choices.get(n);
          final long choiceToken = choiceGeneration;
          handler.postDelayed(
              () -> {
                if (powered
                    && !booting
                    && overlay == null
                    && epoch == pageEpoch
                    && index == n
                    && n < choices.size()
                    && choices.get(n) == target
                    && choiceGeneration == choiceToken
                    && target.isSelected()) accept();
              },
              100);
        }
      }
    }
  }

  private void typeDigit(String digit) {
    if ("中文".equals(inputMode)) {
      if (!ensurePinyinEngine()) return;
      if ("0".equals(digit)) {
        if (hasPendingPinyin()) choosePinyinCandidate(0);
        else insert(" ");
        return;
      }
      if ("1".equals(digit)) { keyboardText("'"); return; }
      if ("*".equals(digit) || "#".equals(digit)) {
        if ("*".equals(digit)) pinyin.previousPage();
        else pinyin.nextPage();
        lastDigit = "";
        renderKeyboard(calculatorKeyboard);
        return;
      }
      int number = digit.charAt(0) - '0';
      if (number < 2 || number > 9) return;
      String[] letters = {"", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
      long now = SystemClock.uptimeMillis();
      if (digit.equals(lastDigit) && now - lastTap < 700 && pinyin.hasComposition()) {
        pinyin.backspace();
        tapIndex = (tapIndex + 1) % letters[number].length();
      } else tapIndex = 0;
      pinyin.append(letters[number].charAt(tapIndex));
      lastDigit = digit;
      lastTap = now;
      renderKeyboard(calculatorKeyboard);
      return;
    }
    if (inputMode.equals("123") || digit.equals("*") || digit.equals("#")) {
      insert(digit);
      return;
    }
    String[] groups = {
      " 0", "1.,?!", "abc2", "def3", "ghi4", "jkl5", "mno6", "pqrs7", "tuv8", "wxyz9"
    };
    int n = digit.charAt(0) - '0';
    if (n < 0 || n > 9) return;
    long now = SystemClock.uptimeMillis();
    boolean cycle =
        digit.equals(lastDigit) && now - lastTap < 700 && editing.getSelectionStart() > 0;
    if (cycle) {
      erase();
      tapIndex = (tapIndex + 1) % groups[n].length();
    } else tapIndex = 0;
    insert(groups[n].substring(tapIndex, tapIndex + 1));
    lastDigit = digit;
    lastTap = now;
  }

  @Override
  public void onBackPressed() {
    if (shell != null && handset.isFrameless() && shell.framelessView.isEditing()) {
      shell.framelessView.setEditing(false);
      return;
    }
    if (handsetGuide != null) {
      handsetGuide.closeGuide();
      return;
    }
    if (!powered) {
      super.onBackPressed();
      return;
    }
    back();
  }

  @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
    if (shell != null && event.getActionMasked() == MotionEvent.ACTION_MOVE
        && (event.getSource() & android.view.InputDevice.SOURCE_JOYSTICK)
            == android.view.InputDevice.SOURCE_JOYSTICK) {
      ExternalGamepad state = shell.gamepads.get(event.getDeviceId());
      if (state == null) {
        state = new ExternalGamepad();
        shell.gamepads.put(event.getDeviceId(), state);
      }
      int oldX = state.horizontal(), oldY = state.vertical();
      state.update(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
          event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y));
      dispatchJoystickAxis(event, oldX, state.horizontal(), KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT);
      dispatchJoystickAxis(event, oldY, state.vertical(), KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN);
      return true;
    }
    return super.dispatchGenericMotionEvent(event);
  }

  private void dispatchJoystickAxis(MotionEvent event, int before, int after, int negative, int positive) {
    if (before == after) return;
    if (before != 0) dispatchKeyEvent(new KeyEvent(event.getDownTime(), event.getEventTime(),
        KeyEvent.ACTION_UP, before < 0 ? negative : positive, 0, 0, event.getDeviceId(), 0,
        0, android.view.InputDevice.SOURCE_JOYSTICK));
    if (after != 0) dispatchKeyEvent(new KeyEvent(event.getDownTime(), event.getEventTime(),
        KeyEvent.ACTION_DOWN, after < 0 ? negative : positive, 0, 0, event.getDeviceId(), 0,
        0, android.view.InputDevice.SOURCE_JOYSTICK));
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    if (powered && resumed && !booting && overlay == null && !taskSwitcherOpen
        && portableGames != null && portableGames.hardware(event)) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
        playKeySound(); keyHaptic(false);
        String control = BrowserKeyMapping.controlForEvent(event.getKeyCode());
        if (control != null) shell.pulse(control);
      }
      return true;
    }
    String externalSource = event.getDeviceId() + ":"
        + (((event.getSource() & android.view.InputDevice.SOURCE_JOYSTICK)
            == android.view.InputDevice.SOURCE_JOYSTICK) ? "axis:" : "") + event.getKeyCode();
    int mapped = ExternalGamepad.keyCode(event.getKeyCode());
    if (mapped != event.getKeyCode()) {
      event = new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(), mapped,
          event.getRepeatCount(), event.getMetaState(), event.getDeviceId(), event.getScanCode(),
          event.getFlags(), event.getSource());
    }
    if (event.getAction() == KeyEvent.ACTION_UP && shell != null
        && shell.externalRuntimeKeys.containsKey(externalSource)) {
      String released = shell.externalRuntimeKeys.remove(externalSource);
      if (!shell.externalRuntimeKeys.containsValue(released)
          && !shell.runtimeTouchKeys.containsValue(released)) runtimeKey(released, false);
      shell.invalidate();
      return true;
    }
    if (powered && !booting && event.getKeyCode() == KeyEvent.KEYCODE_ENDCALL) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
        endToStandby();
      return true;
    }
    if (handsetGuide != null && handsetGuide.handleKey(event)) return true;
    if (event.getKeyCode() == KeyEvent.KEYCODE_MENU) {
      if (event.getAction() == KeyEvent.ACTION_DOWN) {
        if (event.getRepeatCount() == 0) shell.beginHold("MENU", 425, 1190);
        return true;
      }
      if (event.getAction() == KeyEvent.ACTION_UP) {
        if (shell.pressed.equals("MENU")) shell.endHold(true);
        return true;
      }
      return true;
    }
    if (powered
        && !booting
        && overlay == null
        && !taskSwitcherOpen
        && (browser != null || flashPlayer != null)
        && isBrowserInput(event)
        && dispatchBrowserInput(event)) {
      if (event.getAction() == KeyEvent.ACTION_DOWN
          && event.getRepeatCount() == 0
          && (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == 0) {
        playKeySound();
        keyHaptic(false);
      }
      return true;
    }
    int hardwareCode = event.getKeyCode();
    if (event.getAction() == KeyEvent.ACTION_UP && javaEditorHardwareKeys.containsKey(hardwareCode)) {
      EditText owner = javaEditorHardwareKeys.remove(hardwareCode);
      if (owner == getInlineTextInputEditor() && overlay == null && !taskSwitcherOpen)
        super.dispatchKeyEvent(event);
      return true;
    }
    if (javaRunning && javaTaskId.equals(activeTaskId) && overlay == null
        && !taskSwitcherOpen && getInlineTextInputEditor() != null
        && isNativeEditorHardwareKey(event)) {
      EditText owner = getInlineTextInputEditor();
      boolean consumed = super.dispatchKeyEvent(event);
      if (consumed && event.getAction() == KeyEvent.ACTION_DOWN)
        javaEditorHardwareKeys.put(hardwareCode, owner);
      return consumed;
    }
    String value = "";
    switch (event.getKeyCode()) {
      case KeyEvent.KEYCODE_ENTER:
      case KeyEvent.KEYCODE_DPAD_CENTER:
        value = powered ? "OK" : "POWER";
        break;
      case KeyEvent.KEYCODE_DPAD_UP:
        value = "UP";
        break;
      case KeyEvent.KEYCODE_DPAD_DOWN:
        value = "DOWN";
        break;
      case KeyEvent.KEYCODE_DPAD_LEFT:
        value = "LEFT";
        break;
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        value = "RIGHT";
        break;
      case KeyEvent.KEYCODE_STAR:
        value = "*";
        break;
      case KeyEvent.KEYCODE_POUND:
        value = "#";
        break;
      case KeyEvent.KEYCODE_CALL:
        value = "CALL";
        break;
      case KeyEvent.KEYCODE_ENDCALL:
        value = "END";
        break;
      case KeyEvent.KEYCODE_SOFT_LEFT:
        value = "SOFT_LEFT";
        break;
      case KeyEvent.KEYCODE_SOFT_RIGHT:
        value = "SOFT_RIGHT";
        break;
      case KeyEvent.KEYCODE_MENU:
        value = "MENU";
        break;
      case KeyEvent.KEYCODE_DEL:
      case KeyEvent.KEYCODE_CLEAR:
        value = "CLEAR";
        break;
      default:
        if (event.getKeyCode() >= KeyEvent.KEYCODE_0 && event.getKeyCode() <= KeyEvent.KEYCODE_9)
          value = "" + (event.getKeyCode() - KeyEvent.KEYCODE_0);
    }
    if (value.isEmpty() && powered && resumed && !booting && overlay == null
        && !taskSwitcherOpen && mrpGame != null) {
      switch (event.getKeyCode()) {
        case KeyEvent.KEYCODE_VOLUME_UP: value = "VOLUME_UP"; break;
        case KeyEvent.KEYCODE_VOLUME_DOWN: value = "VOLUME_DOWN"; break;
        case KeyEvent.KEYCODE_CAMERA: value = "CAMERA"; break;
        case KeyEvent.KEYCODE_MEDIA_PLAY:
        case KeyEvent.KEYCODE_MEDIA_PAUSE:
        case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: value = "MEDIA"; break;
        case KeyEvent.KEYCODE_MEDIA_PREVIOUS: value = "MEDIA_PREVIOUS"; break;
        case KeyEvent.KEYCODE_MEDIA_NEXT: value = "MEDIA_NEXT"; break;
      }
    }
    if (value.isEmpty()) return super.dispatchKeyEvent(event);
    if (powered && !booting && overlay == null && !taskSwitcherOpen
        && ((javaRunning && javaTaskId.equals(activeTaskId))
            || (nativeRunning && nativeTaskId.equals(activeTaskId)))
        && !value.equals("POWER") && !value.equals("MENU") && !value.equals("END")) {
      if (event.getAction() == KeyEvent.ACTION_DOWN) {
        if (!shell.externalRuntimeKeys.containsKey(externalSource)) {
          boolean alreadyDown = shell.externalRuntimeKeys.containsValue(value)
              || shell.runtimeTouchKeys.containsValue(value);
          if (alreadyDown || runtimeKey(value, true)) {
            shell.externalRuntimeKeys.put(externalSource, value);
            shell.pulse(value);
            if (!alreadyDown) { playKeySound(); keyHaptic(false); }
            return true;
          }
        } else return true;
      }
    }
    if (powered && !booting && overlay == null && !taskSwitcherOpen && mrpGame != null
        && mrpKeyCode(value) != KeyEvent.KEYCODE_UNKNOWN) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
        playKeySound(); keyHaptic(false); shell.pulse(value);
        if (mrpKey(value, true, "physical:" + externalSource))
          shell.externalMrpKeys.put(externalSource, value);
      } else if (event.getAction() == KeyEvent.ACTION_UP) {
        shell.externalMrpKeys.remove(externalSource);
        mrpKey(value, false, "physical:" + externalSource);
      }
      return true;
    }
    if (powered && !booting && overlay == null && !taskSwitcherOpen && brickGame != null
        && brickKeyCode(value) != KeyEvent.KEYCODE_UNKNOWN) {
      if (event.getAction() == KeyEvent.ACTION_DOWN) {
        if (event.getRepeatCount() == 0) {
          playKeySound();
          keyHaptic(false);
          shell.pulse(value);
          if (brickKey(value, true, "physical:" + externalSource))
            shell.externalBrickKeys.put(externalSource, value);
        }
      } else if (event.getAction() == KeyEvent.ACTION_UP) {
        shell.externalBrickKeys.remove(externalSource);
        brickKey(value, false, "physical:" + externalSource);
      }
      return true;
    }
    if (powered
        && !booting
        && overlay == null
        && !taskSwitcherOpen
        && mediaPanel != null
        && event.getAction() == KeyEvent.ACTION_DOWN
        && event.getRepeatCount() > 0
        && !value.equals("UP")
        && !value.equals("DOWN")
        && !value.equals("LEFT")
        && !value.equals("RIGHT")
        && !value.equals("2")
        && !value.equals("8")
        && !value.equals("4")
        && !value.equals("6")) return true;
    if (powered
        && !booting
        && overlay == null
        && !taskSwitcherOpen
        && mediaPanel != null
        && mediaPanel.handleKey(value, event.getAction() == KeyEvent.ACTION_DOWN)) {
      if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
        playKeySound();
        keyHaptic(false);
        shell.pulse(value);
      }
      return true;
    }
    if (MenuNavigationRepeat.isDirection(value)) {
      String owner = "menu-hardware:" + externalSource;
      if (event.getAction() == KeyEvent.ACTION_UP && releaseMenuNavigation(owner)) return true;
      if (canRepeatMenuNavigation()) {
        // Android's repeat events are consumed; one owner-controlled timer moves the menu.
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0) return true;
        if ((event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == 0) { playKeySound(); keyHaptic(false); }
        shell.pulse(value);
        if (beginMenuNavigation(owner, value)) return true;
      }
    }
    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
      if (value.equals("POWER")) shell.beginHold(value, 425, 1190);
      else {
        if ((event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == 0) {
          playKeySound();
          keyHaptic(false);
        }
        shell.pulse(value);
        key(value);
      }
    } else if (event.getAction() == KeyEvent.ACTION_UP
        && (value.equals("POWER") || shell.pressed.equals("POWER"))) shell.endHold(false);
    return true;
  }

  private MaopaoCommunityView maopaoCommunity;
  private MrpPackageStore mrpPackages;
  private MrpGameView mrpGame;
  private String mrpAppId = "";
  private String pendingMrpResourceId = "";
  private volatile String mrpResourceBusyId = "";
  private boolean mrpImportBusy;
  private final Map<String, Integer> mrpPressedKeys = new LinkedHashMap<>();

  private MrpPackageStore mrpStore() throws IOException {
    if (mrpPackages == null) mrpPackages = new MrpPackageStore(getFilesDir());
    return mrpPackages;
  }

  private void portableGamesPage(String category) {
    if (resumeRetainedShellResource("portable:" + category)) return;
    runtimeBase("korean".equals(category) ? "Emulador da versão coreana" : "Miniconsole", () -> portableGamesPage(category));
    portableLcdRotation = lcdRotation;
    final PortableGamesPage[] owner = new PortableGamesPage[1];
    portableGames = new PortableGamesPage(this, device, category, new PortableGamesPage.Host() {
      public void exit() {
        if (owner[0] == null || portableGames != owner[0]) return;
        PortableGamesPage leaving = portableGames; portableGames = null;
        if (leaving != null) leaving.destroy();
        if (portableLcdRotation >= 0) { lcdRotation = portableLcdRotation; portableLcdRotation = -1; restoreLcdGeometry(); }
        if (!history.isEmpty()) history.pop().run(); else openMainMenu();
      }
      public void lcdOrientation(String orientation) {
        if (owner[0] == null || portableGames != owner[0] || portableLcdRotation < 0) return;
        int rotation = "landscape".equals(orientation) ? 90 : "portrait".equals(orientation) ? 0 : portableLcdRotation;
        if (rotation != lcdRotation) { lcdRotation = rotation; restoreLcdGeometry(); }
      }
      public void requestPhoneStorage() {
        if (portableGames != owner[0]) return;
        pendingPhoneStorageType = "portable";
        pendingPortableStorageOwner = owner[0];
        if (Build.VERSION.SDK_INT < 30) requestPermissions(PhoneStorage.legacyPermissions(), PHONE_STORAGE_ACCESS);
        else try { startActivityForResult(PhoneStorage.accessSettingsIntent(MainActivity.this), PHONE_STORAGE_ACCESS); }
        catch (ActivityNotFoundException | SecurityException failure) {
          pendingPhoneStorageType = null;
          pendingPortableStorageOwner = null;
          notice("Permissão de armazenamento", "O sistema não disponibilizou esta página de autorização; escolha adicionar um diretório de armazenamento na tela interna.");
        }
      }
      public void requestDirectory() { device.chooseDirectory(); }
    });
    owner[0] = portableGames;
    body.addView(portableGames, new FrameLayout.LayoutParams(-1, -1));
    leftAction = portableGames::options; rightAction = portableGames::back;
    optionAction = portableGames::options;
    if (resumed) portableGames.onHostResume();
  }

  private boolean portableKey(String key, boolean down, String owner) {
    return portableGames != null && portableGames.handleKey(key, down, owner);
  }

  private void maopaoCommunityPage() {
    runtimeBase("Mopo Community", this::maopaoCommunityPage);
    maopaoCommunity = new MaopaoCommunityView(this, new MaopaoCommunityView.Listener() {
      public void onImport() { push(() -> fileRoots("mrp")); }
      public void onRun(String id) { runMrp(id); }
      public void onRemove(String id) { confirmMrpRemove(id); }
      public void onExit() { backFromMaopao(); }
      public void onHelp() { mrpHelp(); }
      public void onGraphicsSettings() { push(() -> mrpGraphicsOptions(false)); }
    });
    body.addView(maopaoCommunity, new FrameLayout.LayoutParams(-1, -1));
    leftAction = () -> key("SOFT_LEFT");
    rightAction = () -> mrpCommand("SOFT_RIGHT");
    optionAction = this::mrpCommunityOptions;
    final MaopaoCommunityView target = maopaoCommunity;
    worker.execute(() -> {
      try {
        List<MaopaoCommunityView.Entry> rows = new ArrayList<>();
        for (MrpPackageStore.Entry entry : mrpStore().list())
          rows.add(new MaopaoCommunityView.Entry(entry.id, entry.title,
              entry.sourceName + " · " + (entry.size / 1024) + " KB", true, false));
        handler.post(() -> { if (maopaoCommunity == target) target.setEntries(rows); });
      } catch (Exception error) {
        handler.post(() -> { if (maopaoCommunity == target) notice("Falha ao ler MRP", error.getMessage()); });
      }
    });
  }

  private void backFromMaopao() {
    // The community's home soft key says Exit; it does not reopen an import/browser trail.
    openMainMenu();
  }

  private void confirmMrpImport(DeviceServices.Row row) {
    if (mrpImportBusy) { notice("Instalação do MRP", "Salvando pacote de instalação, aguarde."); return; }
    sheetContent("Instalar MRP", "Definir “" + row.title + "” salvar no Mopo Community? Pode ser executado da comunidade após a instalação.",
        new String[] {"Instalar", "Cancelar"}, new Runnable[] {() -> importMrp(row), () -> {}});
  }

  private void importMrp(DeviceServices.Row row) { importMrp(row, null); }

  private void importMrp(DeviceServices.Row row, String replaceId) {
    if (mrpImportBusy) return;
    mrpImportBusy = true;
    final int epoch = pageEpoch;
    notice("Instalação do MRP", "Lendo e verificando \"" + row.title + "”…");
    worker.execute(() -> {
      try (InputStream input = device.open(row.key)) {
        MrpPackageStore.Entry entry = replaceId == null
            ? mrpStore().importPackage(input, row.title, row.key)
            : mrpStore().replacePackage(replaceId, input, row.title, row.key);
        handler.post(() -> {
          mrpImportBusy = false;
          if (!mrpPageCurrent(epoch)) return;
          maopaoCommunityPage();
          sheetContent("Instalação concluída", entry.title + " Instalado na comunidade Bubble.",
              new String[] {"Executar agora", "Voltar à comunidade"},
              new Runnable[] {() -> runMrp(entry.id), () -> {}});
        });
      } catch (MrpPackageStore.ConflictException conflict) {
        handler.post(() -> {
          mrpImportBusy = false;
          if (!mrpPageCurrent(epoch)) return;
          sheetContent("MRP instalado", conflict.getMessage() + "\n\nA instalação por cima manterá os dados salvos originais do aplicativo.",
              new String[] {"Sobrescrever instalação", "Cancelar"},
              new Runnable[] {() -> importMrp(row, conflict.existingId), () -> {}});
        });
      } catch (Exception error) {
        handler.post(() -> {
          mrpImportBusy = false;
          if (mrpPageCurrent(epoch)) notice("Falha na instalação do MRP", error.getMessage());
        });
      }
    });
  }

  private boolean mrpPageCurrent(int epoch) {
    return epoch == pageEpoch && powered && !isFinishing() && !isDestroyed();
  }

  private void confirmMrpRemove(String id) {
    sheetContent("Desinstalar MRP", "Desinstalar este aplicativo e excluir seus dados salvos?",
        new String[] {"Desinstalar", "Cancelar"}, new Runnable[] {() -> {
          final int epoch = pageEpoch;
          worker.execute(() -> {
            try {
              mrpStore().remove(id);
              handler.post(() -> { if (mrpPageCurrent(epoch)) maopaoCommunityPage(); });
            } catch (Exception error) {
              handler.post(() -> { if (mrpPageCurrent(epoch)) notice("Falha ao desinstalar", error.getMessage()); });
            }
          });
        }, () -> {}});
  }

  private void runMrp(String id) {
    if (resumeRetainedShellResource("mrp")) return;
    if (id.equals(mrpResourceBusyId)) {
      notice("Recursos mythroad", "Importando recursos deste aplicativo. Ele poderá ser iniciado quando terminar."); return;
    }
    final MrpPackageStore.Entry entry;
    final File save;
    try { entry = mrpStore().find(id); save = mrpStore().saveRoot(id); }
    catch (Exception error) { notice("Falha ao executar MRP", error.getMessage()); return; }
    runtimeBase(entry.title, this::maopaoCommunityPage);
    mrpAppId = id;
    final MrpGameView[] owner = new MrpGameView[1];
    MrpGameView view = new MrpGameView(this, new MrpGameView.Listener() {
      public void onStarted() {
        if (mrpGame == owner[0] && (!resumed || overlay != null)) mrpGame.onHostPause();
        else if (retainedMrpOwner(owner[0]) != null) owner[0].onHostPause();
      }
      public void onExit() {
        if (mrpGame == owner[0]) maopaoCommunityPage();
        else finishRetainedMrp(owner[0]);
      }
      public void onError(String message) {
        if (mrpGame != owner[0]) { finishRetainedMrp(owner[0]); return; }
        maopaoCommunityPage(); notice("Falha ao executar MRP", message);
      }
      private FrameLayout guestDialog;
      public void onDialog(String title, String message, int type) {
        if (mrpGame != owner[0]) {
          deferRetainedMrpUi(owner[0], () -> onDialog(title, message, type));
          return;
        }
        final boolean[] answered = {false};
        sheetContent(title, message, new String[] {"OK", "Cancelar"}, new Runnable[] {
            () -> { answered[0] = true; if (mrpGame == owner[0]) mrpGame.replyDialog(true, ""); },
            () -> { answered[0] = true; if (mrpGame == owner[0]) mrpGame.replyDialog(false, ""); }});
        guestDialog = overlay;
        overlayCancel = () -> handler.post(() -> {
          if (!answered[0] && mrpGame == owner[0]) {
            answered[0] = true; mrpGame.replyDialog(false, "");
          }
        });
      }
      public void onHideDialog() {
        ShellTaskSnapshot background = retainedMrpOwner(owner[0]);
        if (background != null) background.pendingMrpUi.clear();
        if (mrpGame == owner[0] && guestDialog != null && overlay == guestDialog) {
          overlayCancel = null; dismissOverlay();
        }
        guestDialog = null;
      }
      public void onTextInput(String title, String initial, int type, int maxLength) {
        if (mrpGame != owner[0]) {
          deferRetainedMrpUi(owner[0], () -> onTextInput(title, initial, type, maxLength));
          return;
        }
        guestInputOverlay(title, initial, value -> {
          if (value.length() > maxLength && maxLength > 0) return false;
          if (mrpGame == owner[0]) mrpGame.replyDialog(true, value);
          return true;
        }, () -> { if (mrpGame == owner[0]) mrpGame.replyDialog(false, ""); }, value -> {
          if (type == 1) value.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
          else if (type == 2) {
            value.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            value.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
          }
          if (maxLength > 0) value.setFilters(new InputFilter[] {new InputFilter.LengthFilter(maxLength)});
        });
        guestDialog = overlay;
      }
    });
    owner[0] = view; mrpGame = view;
    body.addView(view, new FrameLayout.LayoutParams(-1, -1));
    view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateMrpDisplayPixelScale());
    updateMrpDisplayPixelScale();
    view.setMuted(muted);
    GameGraphicsSettings mrpGraphics = new GameGraphicsSettings(this);
    view.updateGraphics(mrpGraphics.getMrpFilter(), mrpGraphics.getMrpUpscale());
    optionAction = this::mrpOptions;
    rightAction = () -> mrpCommand("SOFT_RIGHT");
    view.start(entry.file, save);
    if (!resumed) view.onHostPause();
  }

  private void updateMrpDisplayPixelScale() {
    if (mrpGame == null || shell == null) return;
    float[] axes = LcdDisplayPolicy.transform(lcdRotation, 0, 0,
        handset.lcdWidth * shell.scale, handset.lcdHeight * shell.scale);
    mrpGame.setDisplayPixelScale(axes[0], axes[1]);
  }

  private void mrpCommunityOptions() {
    sheet("Mopo Community", new String[] {"Importar recursos mythroad", "Filtros e configurações HD", "Explicação dos botões do aparelho e rede", "Voltar à comunidade"},
        new Runnable[] {() -> push(this::mrpResourceApps), () -> push(() -> mrpGraphicsOptions(false)),
            this::mrpHelp, () -> {}});
  }

  private void mrpResourceApps() {
    List<DeviceServices.Row> rows = new ArrayList<>();
    try {
      for (MrpPackageStore.Entry entry : mrpStore().list()) rows.add(new DeviceServices.Row(
          entry.title, "Selecione o diretório mythroad original ou pai para adicionar recursos mantendo os saves", entry.id));
    } catch (IOException error) { notice("Falha ao ler MRP", errorText(error)); return; }
    if (rows.isEmpty()) { notice("Recursos mythroad", "Instale um MRP na comunidade Bubble primeiro e depois importe o diretório de recursos."); return; }
    list("Recursos mythroad · Selecionar app", rows, row -> chooseMrpResourceDirectory(row.key), this::mrpResourceApps);
  }

  private void chooseMrpResourceDirectory(String id) {
    if (!mrpResourceBusyId.isEmpty()) { notice("Recursos mythroad", "Importando recursos, aguarde a conclusão."); return; }
    if (mrpGame != null && id.equals(mrpAppId)) {
      notice("Recursos mythroad", "Saia deste MRP antes de importar recursos para evitar gravação simultânea de saves com o jogo."); return;
    }
    pendingMrpResourceId = id;
    try {
      startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
          Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION), MRP_RESOURCE_DIRECTORY);
    } catch (ActivityNotFoundException error) {
      pendingMrpResourceId = "";
      notice("Falha ao selecionar diretório", "Dispositivo não possui componente de autorização de diretório do sistema.");
    }
  }

  private MrpResourceImporter.Node mrpResourceNode(androidx.documentfile.provider.DocumentFile document) {
    return new MrpResourceImporter.Node() {
      public String name() { return document.getName(); }
      public boolean directory() { return document.isDirectory(); }
      public List<MrpResourceImporter.Node> children() throws IOException {
        if (!document.canRead()) throw new IOException("A permissão de leitura do diretório expirou.");
        List<MrpResourceImporter.Node> children = new ArrayList<>();
        for (androidx.documentfile.provider.DocumentFile child : document.listFiles()) {
          if (children.size() >= 32768) throw new IOException("Muitas entradas no diretório de recursos.");
          children.add(mrpResourceNode(child));
        }
        return children;
      }
      public InputStream open() throws IOException { return getContentResolver().openInputStream(document.getUri()); }
    };
  }

  private void importMrpResourceDirectory(String id, Uri tree) {
    if (!mrpResourceBusyId.isEmpty()) { notice("Recursos mythroad", "Importação de recursos já em andamento."); return; }
    if (mrpGame != null && id.equals(mrpAppId)) {
      notice("Recursos mythroad", "Este MRP está em execução. Saia dele e tente importar novamente."); return;
    }
    mrpResourceBusyId = id;
    final int epoch = pageEpoch;
    notice("Importar mythroad", "Preenchendo recursos; arquivos de mesmo nome e saves existentes serão mantidos.");
    worker.execute(() -> {
      String message;
      boolean success = false;
      try {
        androidx.documentfile.provider.DocumentFile root =
            androidx.documentfile.provider.DocumentFile.fromTreeUri(this, tree);
        MrpPackageStore store = mrpStore();
        MrpResourceImporter.Result result = MrpResourceImporter.copy(
            root == null ? null : mrpResourceNode(root),
            (path, input) -> store.importMythroadResource(id, path, input));
        message = result.summary() + "Usado na próxima inicialização deste MRP; recursos e dados de outros apps são mantidos separadamente.";
        success = true;
      } catch (Exception error) {
        message = errorText(error) + " Arquivos concluídos serão mantidos, reimporte para preencher; arquivos existentes não foram sobrescritos.";
      }
      mrpResourceBusyId = "";
      final String resultMessage = message;
      final boolean completed = success;
      handler.post(() -> {
        if (mrpPageCurrent(epoch)) notice(completed ? "Importação mythroad concluída" : "Importação mythroad não concluída", resultMessage);
      });
    });
  }

  private void mrpOptions() {
    if (mrpGame == null) return;
    sheet("Execução do MRP", new String[] {"Continuar execução", "Filtros e configurações HD", "Explicação dos botões do aparelho", "Sair para a Comunidade Bubble"},
        new Runnable[] {() -> {}, () -> mrpGraphicsOptions(true), this::mrpHelp, this::maopaoCommunityPage});
  }

  private void mrpHelp() {
    sheetContent("Mopo Community · Instruções de uso",
        "Selecione .mrp no gerenciador de arquivos interno para instalar. Apps instalados rodam na lista local da comunidade.\n\n"
        + "Quando recursos externos forem necessários, selecione \"Importar recursos mythroad\" no menu da comunidade, escolha o app correspondente e selecione o diretório mythroad original ou pai. Os recursos serão copiados para o diretório independente do app; arquivos e saves existentes não serão sobrescritos.\n\n"
        + "Direcionais, OK central, 0–9, *, #, teclas de seleção esq./dir., Chamar, Desconectar e C são enviados ao MRP. As teclas numéricas mantêm o significado numérico original; o botão voltar do sistema envia a tecla de seleção direita.\n\n"
        + "Tecla Menu do aparelho abre opções de execução; pressione e segure Menu para alternar tarefas. Toque curto no liga/desliga para confirmar (nos modelos que usam a tecla desligar como energia, desliga); toque longo no liga/desliga abre o menu de energia. Teclas laterais de música/câmera correspondem a OK, volume/faixa correspondem a cima/baixo.\n\n"
        + "Suporta pressionar direções e ações simultaneamente; pop-ups, alternar em segundo plano e sair liberarão as teclas e pausarão a execução. Conectado ao IPv4 DNS, TCP, UDP e HTTP usado por aplicativos via TCP; o motor não possui TLS/IPv6 integrados, e proxies WAP antigos, servidores desativados e autenticações de modelos originais não serão restaurados automaticamente. A lista da comunidade exibe conteúdos reais instalados localmente.",
        new String[] {"Entendido"}, new Runnable[] {() -> {}});
  }

  private int mrpKeyCode(String key) {
    if (key.length() == 1 && key.charAt(0) >= '0' && key.charAt(0) <= '9')
      return KeyEvent.KEYCODE_0 + key.charAt(0) - '0';
    switch (key) {
      case "UP": case "VOLUME_UP": case "PREVIOUS": case "MEDIA_PREVIOUS": return KeyEvent.KEYCODE_DPAD_UP;
      case "DOWN": case "VOLUME_DOWN": case "NEXT": case "MEDIA_NEXT": return KeyEvent.KEYCODE_DPAD_DOWN;
      case "LEFT": return KeyEvent.KEYCODE_DPAD_LEFT;
      case "RIGHT": return KeyEvent.KEYCODE_DPAD_RIGHT;
      case "POWER": return handset.usesEndAsPower() ? KeyEvent.KEYCODE_ENDCALL : KeyEvent.KEYCODE_DPAD_CENTER;
      case "OK": case "CAMERA": case "PROFILE": case "MEDIA": case "MUSIC": case "PLAY": return KeyEvent.KEYCODE_DPAD_CENTER;
      case "SOFT_LEFT": return KeyEvent.KEYCODE_SOFT_LEFT;
      case "SOFT_RIGHT": return KeyEvent.KEYCODE_SOFT_RIGHT;
      case "CALL": return KeyEvent.KEYCODE_CALL;
      case "END": return KeyEvent.KEYCODE_ENDCALL;
      case "CLEAR": return KeyEvent.KEYCODE_DEL;
      case "*": return KeyEvent.KEYCODE_STAR;
      case "#": return KeyEvent.KEYCODE_POUND;
      default: return KeyEvent.KEYCODE_UNKNOWN;
    }
  }

  private boolean mrpKey(String key, boolean down, String owner) {
    int code = mrpKeyCode(key);
    if (mrpGame == null || code == KeyEvent.KEYCODE_UNKNOWN) return false;
    if (down) {
      if (overlay != null || !resumed) return false;
      if (mrpPressedKeys.containsKey(owner)) return true;
      boolean held = mrpPressedKeys.containsValue(code);
      mrpPressedKeys.put(owner, code);
      if (!held) mrpGame.keyDown(code);
    } else {
      Integer held = mrpPressedKeys.remove(owner);
      if (held != null && !mrpPressedKeys.containsValue(held)) mrpGame.keyUp(held);
    }
    return true;
  }

  private void releaseMrpInput() {
    if (shell != null) shell.releaseMrpTouches();
    mrpPressedKeys.clear();
    if (mrpGame != null) mrpGame.releaseAllKeys();
  }

  private boolean mrpCommand(String key) {
    if (mrpGame != null) {
      if (key.equals("MENU")) { mrpOptions(); return true; }
      final MrpGameView target = mrpGame;
      String owner = "tap:" + (++brickTapSerial);
      if (mrpKey(key, true, owner)) {
        handler.postDelayed(() -> { if (mrpGame == target) mrpKey(key, false, owner); }, 90);
        return true;
      }
      return true;
    }
    if (maopaoCommunity != null) {
      if (key.equals("MENU")) { mrpCommunityOptions(); return true; }
      int code = mrpKeyCode(key);
      final MaopaoCommunityView target = maopaoCommunity;
      target.keyDown(code); target.keyUp(code);
      return true;
    }
    return false;
  }

  private void brickGamePage() {
    if (resumeRetainedShellResource("brick")) return;
    if (brickGame != null && "Emulador Brick".equals(pageName)) return;
    runtimeBase("Emulador Brick", this::brickGamePage);
    brickGame = new BrickGameView(this);
    brickGame.setMuted(muted);
    body.addView(brickGame, new FrameLayout.LayoutParams(-1, -1));
    leftAction = () -> tapBrickKey("SOFT_LEFT");
    rightAction = this::brickGameOptions;
    acceptAction = () -> tapBrickKey("OK");
    optionAction = this::brickGameOptions;
    if (!resumed) brickGame.onHostPause();
    else brickGame.onHostResume();
    if (!getPreferences(0).getBoolean("brick-help-seen", false)) brickGameHelp();
  }

  private void brickGameHelp() {
    sheetContent("Emulador Brick · Ajuda de botões",
        "5 em 1 original: A Tetris / B Corrida / C Cobrinha / D Breakout / E Travessia.\n\n"
            + "Selecionar tela: 5 ou OK alterna A–E; cima/baixo ou 2/8 ajustam velocidade, esquerda/direita ou 4/6 ajustam nível; tecla de seleção esquerda, discar ou 0 para iniciar.\n\n"
            + "No jogo: D-pad ou 2/4/6/8 para mover; 5/OK para girar, atirar ou acelerar; Softkey esquerda/0 para pausar ou continuar.\n\n"
            + "1 Rever ajuda; 3 ou # Alternar som; 7/9 Reassinar jogo; * para Ação. Tecla de seleção direita/C abre Opções. Tecla Menu volta ao Menu principal, Tecla Desligar volta à Tela inicial, manter Energia pressionado abre menu de energia.\n\n"
            + "Ajuda, Opções ou alternar em segundo plano pausarão o jogo; ao voltar, pressione a tecla de seleção esquerda/0 para continuar.",
        new String[] {"Entendido"}, new Runnable[] {
          () -> getPreferences(0).edit().putBoolean("brick-help-seen", true).apply()});
  }

  private void brickGameOptions() {
    if (brickGame == null) return;
    sheet("Emulador Brick", new String[] {"Voltar ao jogo", "Ajuda de teclas", "Escolher jogo novamente",
        brickGame.isSoundEnabled() ? "Desativar som do jogo" : "Ativar som do jogo", "Sair"},
        new Runnable[] {() -> {}, this::brickGameHelp, this::confirmBrickReset,
            () -> { if (brickGame != null) brickGame.toggleSound(); }, this::back});
  }

  private void confirmBrickReset() {
    sheetContent("Escolher jogo novamente", "Encerrar a partida atual e voltar à tela de seleção A–E? A pontuação máxima será mantida.",
        new String[] {"Selecionar novamente", "Cancelar"}, new Runnable[] {
          () -> { if (brickGame != null) brickGame.resetToMenu(); }, () -> {}});
  }

  private int brickKeyCode(String key) {
    switch (key) {
      case "UP": case "2": return KeyEvent.KEYCODE_DPAD_UP;
      case "DOWN": case "8": return KeyEvent.KEYCODE_DPAD_DOWN;
      case "LEFT": case "4": return KeyEvent.KEYCODE_DPAD_LEFT;
      case "RIGHT": case "6": return KeyEvent.KEYCODE_DPAD_RIGHT;
      case "OK": case "POWER": case "5": case "*": return KeyEvent.KEYCODE_DPAD_CENTER;
      case "SOFT_LEFT": case "CALL": case "0": return KeyEvent.KEYCODE_SOFT_LEFT;
      default: return KeyEvent.KEYCODE_UNKNOWN;
    }
  }

  private boolean brickKey(String key, boolean down) {
    return brickKey(key, down, "key:" + key);
  }

  private boolean brickKey(String key, boolean down, String owner) {
    if (brickGame == null) return false;
    int code = brickKeyCode(key);
    if (code == KeyEvent.KEYCODE_UNKNOWN) return false;
    if (down) {
      if (overlay != null || !resumed) return false;
      if (brickPressedKeys.containsKey(owner)) return true;
      // Touch pointers, hardware keys and aliases independently own the same original control.
      boolean alreadyDown = brickPressedKeys.containsValue(code);
      brickPressedKeys.put(owner, code);
      return alreadyDown || brickGame.keyDown(code);
    }
    Integer releasedCode = brickPressedKeys.remove(owner);
    if (releasedCode == null || brickPressedKeys.containsValue(releasedCode)) return true;
    return brickGame.keyUp(releasedCode);
  }

  private void releaseBrickInput() {
    if (shell != null) shell.releaseBrickTouches();
    if (brickGame != null)
      for (Integer code : new HashSet<>(brickPressedKeys.values())) brickGame.keyUp(code);
    brickPressedKeys.clear();
    brickHeld = "";
  }

  private void tapBrickKey(String key) {
    BrickGameView target = brickGame;
    String owner = "tap:" + (++brickTapSerial);
    if (brickKey(key, true, owner)) handler.postDelayed(() -> {
      if (target == brickGame) brickKey(key, false, owner);
    }, 90);
  }

  private boolean brickCommand(String key) {
    if (brickGame == null) return false;
    switch (key) {
      case "1": brickGameHelp(); return true;
      case "3": case "#": brickGame.toggleSound(); return true;
      case "7": case "9": confirmBrickReset(); return true;
      case "SOFT_RIGHT": case "CLEAR": brickGameOptions(); return true;
      case "CAMERA": case "MEDIA": case "MEDIA_PREVIOUS": case "MEDIA_NEXT":
      case "PROFILE": brickGameOptions(); return true;
      default:
        if (brickKeyCode(key) == KeyEvent.KEYCODE_UNKNOWN) return false;
        tapBrickKey(key);
        return true;
    }
  }

  private SnakeView snakeView;

  private void snakePage() {
    if (resumeRetainedShellResource("snake")) return;
    base("Snake", this::snakePage);
    snakeView = new SnakeView();
    body.addView(snakeView, new FrameLayout.LayoutParams(-1, -1));
    acceptAction = () -> snakeView.key("OK");
    foot("Novo jogo", () -> snakeView.reset(), "Voltar", this::back);
  }

  private final class SnakeView extends View {
    final ArrayList<Point> snake = new ArrayList<>();
    final Random random = new Random();
    final Paint paint = new Paint(3);
    int direction = 1, next = 1, score;
    Point food = new Point(12, 9);
    boolean playing, ended;
    long previous;

    SnakeView() {
      super(MainActivity.this);
      setContentDescription("Snake: direcionais ou 2 4 6 8 para mover, OK para iniciar/pausar");
      reset();
      playing = false;
      setOnClickListener(v -> key("OK"));
    }

    void reset() {
      snake.clear();
      snake.add(new Point(5, 7));
      snake.add(new Point(4, 7));
      snake.add(new Point(3, 7));
      direction = next = 1;
      score = 0;
      ended = false;
      playing = true;
      food = new Point(12, 9);
      previous = SystemClock.uptimeMillis();
      invalidate();
    }

    void key(String k) {
      int nd =
          k.equals("UP") || k.equals("2")
              ? 0
              : k.equals("RIGHT") || k.equals("6")
                  ? 1
                  : k.equals("DOWN") || k.equals("8")
                      ? 2
                      : k.equals("LEFT") || k.equals("4") ? 3 : -1;
      if (nd >= 0 && (nd + 2) % 4 != direction) next = nd;
      if (k.equals("OK") || k.equals("5") || k.equals("POWER")) {
        if (ended) reset();
        else playing = !playing;
      }
      invalidate();
    }

    void step() {
      direction = next;
      Point h = snake.get(0);
      Point q =
          new Point(
              h.x + (direction == 1 ? 1 : direction == 3 ? -1 : 0),
              h.y + (direction == 2 ? 1 : direction == 0 ? -1 : 0));
      boolean eat = q.equals(food);
      if (q.x < 0 || q.x >= 20 || q.y < 0 || q.y >= 17) {
        ended = true;
        return;
      }
      for (int i = 0; i < snake.size() - (eat ? 0 : 1); i++)
        if (snake.get(i).equals(q)) {
          ended = true;
          return;
        }
      snake.add(0, q);
      if (eat) {
        score += 10;
        ArrayList<Point> free = new ArrayList<>();
        for (int y = 0; y < 17; y++)
          for (int x = 0; x < 20; x++) {
            Point point = new Point(x, y);
            if (!snake.contains(point)) free.add(point);
          }
        if (free.isEmpty()) ended = true;
        else food = free.get(random.nextInt(free.size()));
      } else snake.remove(snake.size() - 1);
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      long now = SystemClock.uptimeMillis();
      if (playing && !ended && resumed && now - previous > 170) {
        step();
        previous = now;
      }
      canvas.drawColor(bottom);
      paint.setColor(fg);
      paint.setTextSize(22);
      canvas.drawText("Snake   " + score, 12, 26, paint);
      paint.setColor(ink);
      canvas.drawRect(12, 40, 340, 320, paint);
      paint.setColor(accent);
      canvas.drawRect(16, 44, 336, 316, paint);
      paint.setColor(ink);
      for (Point q : snake)
        canvas.drawRoundRect(
            17 + q.x * 16, 45 + q.y * 16, 31 + q.x * 16, 59 + q.y * 16, 3, 3, paint);
      paint.setColor(0xffa34234);
      canvas.drawOval(
          17 + food.x * 16, 45 + food.y * 16, 30 + food.x * 16, 58 + food.y * 16, paint);
      if (!playing || ended) {
        paint.setColor(top);
        canvas.drawRoundRect(24, 131, 328, 221, 8, 8, paint);
        paint.setColor(fg);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(ended ? "Fim de jogo · " + score : "Tecla OK Iniciar / Pausar", 176, 172, paint);
        paint.setTextAlign(Paint.Align.LEFT);
      }
      if (resumed && pageName.equals("Snake")) postInvalidateDelayed(35);
    }
  }

  private void requestCellularAccess() {
    getPreferences(0).edit().putBoolean("dual-sim-permission-asked", true).apply();
    if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
        != PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[] {Manifest.permission.READ_PHONE_STATE}, 5321);
  }

  private String cellularDetails() {
    return cellular.cards().isEmpty() ? cellular.summary() : cellular.cardsSummary();
  }

  private void showCellularDetails() {
    if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
        == PackageManager.PERMISSION_GRANTED) {
      notice("Rede móvel", cellularDetails());
      return;
    }
    sheetContent(
        "Rede móvel",
        cellular.summary() + "\n\nLer operadoras e sinais independentes de dois cartões SIM requer permissão de telefone. Sem autorização, apenas informações do SIM padrão permitidas pelo sistema serão exibidas.",
        new String[] {"Autorizar leitura de Dual SIM", "Configurações de autorização do sistema", "Fechar"},
        new Runnable[] {
          this::requestCellularAccess,
          () ->
              startActivity(
                  new Intent(
                      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                      Uri.parse("package:" + getPackageName()))),
          () -> {}
        });
  }

  private void refreshCellularHeader() {
    updateQdStatus();
    if (title == null || cellular == null) return;
    List<CellularStatus.SimStatus> cards = cellular.cards();
    int shown = Math.min(2, cards.size());
    title.setPadding(shown > 1 ? 51 : 27, 0, 24, 0);
    title.setTextSize(TypedValue.COMPLEX_UNIT_PX, shown > 1 ? 19 : 24);
    if ("Tela inicial".equals(pageName)) {
      String operator = cellular.operator();
      if (shown > 1 && !"Modo offline".equals(operator)) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < shown; i++) {
          CellularStatus.SimStatus card = cards.get(i);
          if (i > 0) names.append("  ");
          names.append(card.slotLabel.replace("SIM", "")).append(' ').append(card.operator);
        }
        operator = names.toString();
      }
      title.setText(operator);
    }
    title.setContentDescription(title.getText() + "，" + cellularDetails());
    title.invalidate();
  }

  /** S60-style indicators drawn from device state rather than font placeholder glyphs. */
  private final class StatusTitle extends androidx.appcompat.widget.AppCompatTextView {
    private final Paint statusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    StatusTitle() {
      super(MainActivity.this);
      setTextSize(TypedValue.COMPLEX_UNIT_PX, 24);
      setTextColor(fg);
      setGravity(Gravity.CENTER_VERTICAL);
      setIncludeFontPadding(false);
      setSingleLine(true);
      setEllipsize(TextUtils.TruncateAt.END);
      setPadding(27, 0, 24, 0);
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      List<CellularStatus.SimStatus> cards =
          cellular == null ? Collections.emptyList() : cellular.cards();
      if (cards.isEmpty()) {
        drawSignal(canvas, 4, cellular == null ? -1 : cellular.level(), "", false);
      } else {
        for (int i = 0; i < Math.min(2, cards.size()); i++) {
          CellularStatus.SimStatus card = cards.get(i);
          String slot = card.slotIndex < 0 ? "S" : Integer.toString(card.slotIndex + 1);
          drawSignal(canvas, 4 + i * 23, card.level, slot, card.defaultData);
        }
      }
      statusPaint.setColor(fg);
      statusPaint.setStrokeWidth(1.4f);
      BatteryManager battery = (BatteryManager) getSystemService(BATTERY_SERVICE);
      int percent =
          battery == null ? -1 : battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
      float x = getWidth() - 15;
      statusPaint.setStyle(Paint.Style.STROKE);
      canvas.drawRect(x, 15, x + 10, 34, statusPaint);
      statusPaint.setStyle(Paint.Style.FILL);
      canvas.drawRect(x + 3, 12, x + 7, 15, statusPaint);
      if (percent >= 0 && percent <= 100) {
        float height = 15 * percent / 100f;
        canvas.drawRect(x + 2, 32 - height, x + 8, 32, statusPaint);
      }
    }

    private void drawSignal(Canvas canvas, float x, int level, String slot, boolean defaultData) {
      int bars = level < 0 ? 0 : Math.round(level * 7f / 4f);
      statusPaint.setStyle(Paint.Style.FILL);
      for (int i = 0; i < 7; i++) {
        statusPaint.setColor(i < bars ? fg : 0x44ffffff);
        float width = 3 + i * 1.6f;
        canvas.drawRoundRect(x, 23 - i * 3, x + width, 25 - i * 3, 1, 1, statusPaint);
      }
      statusPaint.setColor(fg);
      statusPaint.setTextSize(10);
      statusPaint.setTextAlign(Paint.Align.LEFT);
      if (slot.isEmpty()) {
        statusPaint.setStyle(Paint.Style.STROKE);
        statusPaint.setStrokeWidth(1.4f);
        Path aerial = new Path();
        aerial.moveTo(x + 4, 37);
        aerial.lineTo(x + 4, 29);
        aerial.moveTo(x, 27);
        aerial.lineTo(x + 4, 32);
        aerial.lineTo(x + 8, 27);
        canvas.drawPath(aerial, statusPaint);
      } else {
        canvas.drawText(slot, x + 2, 36, statusPaint);
        if (defaultData) {
          statusPaint.setStrokeWidth(1);
          canvas.drawLine(x + 1, 38, x + 9, 38, statusPaint);
        }
      }
      if (level < 0) {
        statusPaint.setStyle(Paint.Style.FILL);
        canvas.drawText("?", x + 12, 35, statusPaint);
      }
    }
  }

  private final class Icon extends View {
    final String name;
    final boolean caption;
    final Paint paint = new Paint(3);
    final Bitmap suppliedIcon;
    float focus;
    private final SelectionState selectionState = new SelectionState();
    private android.animation.ValueAnimator focusAnimator, backgroundAnimator;
    private float backgroundPhase;
    private final TextPaint captionPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private android.animation.ValueAnimator captionAnimator;
    private float captionScrollX, captionCycle;

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
      int width = MeasureSpec.getSize(widthSpec);
      int height = caption ? 84 : 48;
      setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
    }

    Icon(String text, boolean label) {
      this(text, label, null);
    }

    Icon(String text, boolean label, Bitmap bitmap) {
      super(MainActivity.this);
      name = text;
      caption = label;
      suppliedIcon = bitmap;
      setContentDescription(text);
      setSoundEffectsEnabled(false);
    }

    void choose(boolean chosen) {
      if (selectionState.isSelected() == chosen) return;
      long generation = selectionState.select(chosen);
      if (focusAnimator != null) {
        focusAnimator.cancel();
        focusAnimator = null;
      }
      // Clear the previous selection synchronously. Only the current icon may animate in.
      if (!chosen) {
        focus = 0;
        stopBackgroundAnimation();
        stopCaptionAnimation();
        invalidate();
        return;
      }
      updateBackgroundAnimation();
      updateCaptionAnimation();
      focusAnimator = android.animation.ValueAnimator.ofFloat(focus, 1);
      focusAnimator.setDuration(IconSelectionStyle.ENTER_MILLIS);
      focusAnimator.addUpdateListener(
          animation -> {
            if (selectionState.acceptsAnimation(generation) && isSelected()) {
              focus = (float) animation.getAnimatedValue();
              invalidate();
            }
          });
      focusAnimator.start();
    }

    private void configureCaptionPaint() {
      captionPaint.setTypeface(ThemeTypography.load(MainActivity.this, themeFont));
      captionPaint.setTextSize(20);
      captionPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void stopCaptionAnimation() {
      if (captionAnimator != null) {
        captionAnimator.cancel();
        captionAnimator = null;
      }
      captionScrollX = 0f;
      captionCycle = 0f;
    }

    private void updateCaptionAnimation() {
      if (!caption || !isSelected() || !isAttachedToWindow() || !isShown()
          || getWindowVisibility() != View.VISIBLE || getWidth() <= 0) {
        stopCaptionAnimation();
        return;
      }
      configureCaptionPaint();
      float textWidth = captionPaint.measureText(name);
      float available = Math.max(1, getWidth() - 10);
      if (!IconCaptionPolicy.shouldScroll(caption, true, textWidth, available)) {
        stopCaptionAnimation();
        return;
      }
      float cycle = textWidth + 28f;
      if (captionAnimator != null && Math.abs(captionCycle - cycle) < 1f) return;
      stopCaptionAnimation();
      captionCycle = cycle;
      captionAnimator = android.animation.ValueAnimator.ofFloat(0f, cycle);
      captionAnimator.setDuration(Math.max(2600L, Math.min(15000L, (long) (cycle * 48f))));
      captionAnimator.setStartDelay(550L);
      captionAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
      captionAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
      captionAnimator.addUpdateListener(
          animation -> {
            if (isSelected() && selectionState.isSelected()) {
              captionScrollX = (float) animation.getAnimatedValue();
              invalidate();
            }
          });
      captionAnimator.start();
    }

    private void stopBackgroundAnimation() {
      if (backgroundAnimator != null) {
        backgroundAnimator.cancel();
        backgroundAnimator = null;
      }
      backgroundPhase = 0f;
    }

    private void updateBackgroundAnimation() {
      if (selectionState == null) return;
      if (!selectionState.isSelected()
          || !isAttachedToWindow()
          || !isShown()
          || getWindowVisibility() != View.VISIBLE) {
        stopBackgroundAnimation();
        return;
      }
      if (backgroundAnimator != null) return;
      final long generation = selectionState.select(true);
      backgroundAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
      backgroundAnimator.setDuration(IconSelectionStyle.SHIMMER_MILLIS);
      backgroundAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
      backgroundAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
      backgroundAnimator.addUpdateListener(
          animation -> {
            if (selectionState.acceptsAnimation(generation) && isSelected()) {
              backgroundPhase = (float) animation.getAnimatedValue();
              invalidate();
            }
          });
      backgroundAnimator.start();
    }

    @Override
    protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      updateBackgroundAnimation();
      updateCaptionAnimation();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
      super.onSizeChanged(w, h, oldw, oldh);
      updateCaptionAnimation();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
      super.onVisibilityChanged(changedView, visibility);
      updateBackgroundAnimation();
      updateCaptionAnimation();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
      super.onWindowVisibilityChanged(visibility);
      updateBackgroundAnimation();
      updateCaptionAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
      selectionState.detach();
      stopBackgroundAnimation();
      stopCaptionAnimation();
      if (focusAnimator != null) {
        focusAnimator.cancel();
        focusAnimator = null;
      }
      animate().cancel();
      super.onDetachedFromWindow();
    }

    private void drawSelectionBackground(Canvas canvas, float w, float h, float progress) {
      float[] bounds = IconSelectionStyle.bounds(w, h, progress);
      RectF tile = new RectF(bounds[0], bounds[1], bounds[2], bounds[3]);
      float radius = Math.min(9f, Math.min(tile.width(), tile.height()) * .17f);
      paint.setStyle(Paint.Style.FILL);
      paint.setAlpha(255);
      paint.setShader(
          new LinearGradient(
              tile.left,
              tile.top,
              tile.left,
              tile.bottom,
              IconSelectionStyle.top(theme),
              IconSelectionStyle.bottom(theme),
              Shader.TileMode.CLAMP));
      canvas.drawRoundRect(tile, radius, radius, paint);
      // A soft light moves over the whole theme-colored tile, behind both image and caption.
      float shine = tile.left - tile.width() + backgroundPhase * tile.width() * 3f;
      paint.setShader(
          new LinearGradient(
              shine - tile.width() * .45f,
              tile.top,
              shine + tile.width() * .45f,
              tile.top,
              new int[] {0x00ffffff, 0x30ffffff, 0x00ffffff},
              new float[] {0f, .5f, 1f},
              Shader.TileMode.CLAMP));
      canvas.drawRoundRect(tile, radius, radius, paint);
      paint.setShader(null);
      paint.setColor(IconSelectionStyle.border(theme));
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(1f);
      canvas.drawRoundRect(tile, radius, radius, paint);
      paint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float w = getWidth(), h = getHeight();
      float size = caption ? 47 : 36, cy = caption ? 30 : h / 2;
      float highlight = selectionState.highlightProgress(focus);
      boolean selected = isSelected() && highlight > 0f;
      if (selected) drawSelectionBackground(canvas, w, h, highlight);
      int foreground = selected ? IconSelectionStyle.foreground(theme) : fg;
      float zoom = 1 + focus * .11f;
      canvas.save();
      canvas.scale(zoom, zoom, w / 2, cy);
      Bitmap crop = suppliedIcon != null ? suppliedIcon : iconBitmap(name);
      if (crop != null) {
        paint.setColor(Color.WHITE);
        canvas.drawBitmap(
            crop,
            null,
            new RectF(w / 2 - size / 2, cy - size / 2, w / 2 + size / 2, cy + size / 2),
            paint);
      } else {
        paint.setColor(foreground);
        paint.setTextSize(size * .65f);
        paint.setTypeface(
            Typeface.create(ThemeTypography.load(MainActivity.this, themeFont), Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(glyph(name), w / 2, cy + size * .24f, paint);
      }
      canvas.restore();
      if (caption) {
        configureCaptionPaint();
        captionPaint.setColor(foreground);
        float available = Math.max(1f, w - 10f);
        Paint.FontMetrics metrics = captionPaint.getFontMetrics();
        float baseline = 57f + ((h - 57f) - (metrics.bottom - metrics.top)) / 2f - metrics.top;
        canvas.save();
        canvas.clipRect(5f, 57f, w - 5f, h);
        float textWidth = captionPaint.measureText(name);
        if (textWidth <= available) {
          captionPaint.setTextAlign(Paint.Align.CENTER);
          canvas.drawText(name, w / 2f, baseline, captionPaint);
        } else if (IconCaptionPolicy.shouldScroll(caption, isSelected(), textWidth, available)
            && captionAnimator != null) {
          captionPaint.setTextAlign(Paint.Align.LEFT);
          float x = 5f - captionScrollX;
          canvas.drawText(name, x, baseline, captionPaint);
          canvas.drawText(name, x + textWidth + 28f, baseline, captionPaint);
        } else {
          captionPaint.setTextAlign(Paint.Align.CENTER);
          CharSequence shortened =
              android.text.TextUtils.ellipsize(
                  name, captionPaint, available, android.text.TextUtils.TruncateAt.END);
          canvas.drawText(shortened.toString(), w / 2f, baseline, captionPaint);
        }
        canvas.restore();
      }
    }
  }

  private final HashMap<String, Bitmap> iconCache = new HashMap<>();

  private Bitmap iconBitmap(String name) {
    String style = "auto".equals(iconStyle) ? ThemeIcons.defaultStyleForTheme(theme) : iconStyle;
    String cacheKey = style + ":" + name;
    if (iconCache.containsKey(cacheKey)) return iconCache.get(cacheKey);
    Bitmap bitmap = ThemeIcons.load(this, style, iconFiles.optString(name, name));
    iconCache.put(cacheKey, bitmap);
    return bitmap;
  }

  private String glyph(String name) {
    switch (name) {
      case "Mensagens":
        return "✉";
      case "Contatos":
        return "▣";
      case "Calendário":
        return "30";
      case "Ferramentas de áudio e vídeo":
        return "♫";
      case "Ferramentas":
        return "⚒";
      case "Conectividade":
        return "↔";
      case "Jogos":
      case "Emulador Brick":
      case "Snake":
        return "★";
      case "Notas":
        return "▤";
      case "Navegador":
        return "◎";
      case "Arquivos":
        return "▰";
      case "Relógio":
        return "◷";
      case "Calculadora":
        return "±";
      case "Alarme":
        return "◴";
      case "SIS / Java":
        return "J";
      case "Ajuda":
        return "?";
      case "Galeria":
        return "▧";
      case "Vídeo":
        return "▶";
      case "Câmera":
        return "●";
      default:
        return name.substring(0, 1);
    }
  }

  private final class Shell extends ViewGroup {
    final Paint paint = new Paint(3);
    final PowerButton power = new PowerButton();
    final HandsetSkinRenderer skinRenderer = new HandsetSkinRenderer();
    final FramelessLayout framelessLayout = FramelessLayout.decode(
        getPreferences(0).getString("frameless-layout-v1", ""));
    final FramelessView framelessView;
    final Map<String, String> externalRuntimeKeys = new LinkedHashMap<>();
    final Map<String, String> externalMrpKeys = new LinkedHashMap<>(), externalBrickKeys = new LinkedHashMap<>();
    final Map<Integer, ExternalGamepad> gamepads = new LinkedHashMap<>();
    float scale, ox, oy, downX, downY;
    String pressed = "", released = "";
    final Map<Integer, String> portableTouchKeys = new LinkedHashMap<>();
    final Map<Integer, Long> portableTouchPressTimes = new LinkedHashMap<>();
    final Map<Integer, float[]> portableTouchPositions = new LinkedHashMap<>();
    final Set<Integer> portableDirectionPointers = new LinkedHashSet<>();
    boolean portableTouchGesture;
    final Map<Integer, String> runtimeTouchKeys = new LinkedHashMap<>();
    final Map<Integer, Long> runtimeTouchPressTimes = new LinkedHashMap<>();
    final Map<Integer, float[]> runtimeTouchPositions = new LinkedHashMap<>();
    final Map<Integer, float[]> browserTouchPositions = new LinkedHashMap<>();
    final Map<Integer, float[]> brickTouchPositions = new LinkedHashMap<>();
    final Map<Integer, float[]> mrpTouchPositions = new LinkedHashMap<>();
    boolean runtimeTouchGesture;
    int runtimeEscapePointer = -1;
    final Map<Integer, String> browserTouchKeys = new LinkedHashMap<>();
    final Map<String, Long> browserTouchPressTimes = new LinkedHashMap<>();
    boolean browserTouchGesture;
    int browserEscapePointer = -1;
    final Map<Integer, String> mrpTouchKeys = new LinkedHashMap<>();
    final Map<Integer, Long> mrpTouchPressTimes = new LinkedHashMap<>();
    boolean mrpTouchGesture;
    int mrpEscapePointer = -1;
    final Map<Integer, String> brickTouchKeys = new LinkedHashMap<>();
    final Map<Integer, Long> brickTouchPressTimes = new LinkedHashMap<>();
    boolean brickTouchGesture;
    int brickEscapePointer = -1;
    // A direction contact survives neutral space until this pointer ends.
    final Set<Integer> runtimeDirectionPointers = new LinkedHashSet<>();
    final Set<Integer> browserDirectionPointers = new LinkedHashSet<>();
    final Set<Integer> brickDirectionPointers = new LinkedHashSet<>();
    final Set<Integer> mrpDirectionPointers = new LinkedHashSet<>();
    int holdPointer = -1;
    boolean directionHoldGesture;
    boolean holding, fired;
    long pressAt, releaseAt;
    float releaseStrength = 1;
    final List<TouchRelease> touchReleases = new ArrayList<>();
    final class TouchRelease {
      final String key;
      final float[] point, bounds;
      final long at;
      final float strength;
      TouchRelease(String key, float[] point, float[] bounds, long at, float strength) {
        this.key = key; this.point = point; this.bounds = bounds;
        this.at = at; this.strength = strength;
      }
    }
    final Runnable hold =
        () -> {
          if (holding && pressed.equals("POWER") && power.fire(SystemClock.uptimeMillis())) {
            fired = true;
            keyHaptic(true);
            if (!powered) startBoot();
            else if (!booting) powerMenu();
            invalidate();
          }
        };
    final Runnable menuHold =
        () -> {
          if (holding
              && pressed.equals("MENU")
              && TaskPolicy.isLongMenuPress(SystemClock.uptimeMillis() - pressAt)) {
            fired = true;
            keyHaptic(true);
            showTaskSwitcher();
            invalidate();
          }
        };

    Shell() {
      super(MainActivity.this);
      setWillNotDraw(false);
      setClipChildren(false);
      setFocusable(true);
      setSoundEffectsEnabled(false);
      setHapticFeedbackEnabled(keyVibration);
      framelessView = new FramelessView(MainActivity.this, framelessLayout, new FramelessView.Host() {
        public boolean enabled() { return handset.isFrameless(); }
        public boolean contentFullscreen() { return mediaWindowFullscreen; }
        public boolean pureVideoFullscreen() {
          return mediaPanel != null && mediaPanel.isVideoMode() && mediaPanel.isFullscreen();
        }
        public boolean keyPressed(String key) {
          return holding && key.equals(pressed) || runtimeTouchKeys.containsValue(key)
              || browserTouchKeys.containsValue(key) || mrpTouchKeys.containsValue(key)
              || brickTouchKeys.containsValue(key) || portableTouchKeys.containsValue(key)
              || externalRuntimeKeys.containsValue(key);
        }
        public boolean dispatchKeys(MotionEvent event) { return Shell.this.onTouchEvent(event); }
        public void beginEditing() { cancelHold(); if (mediaWindowFullscreen) setMediaFullscreen(false); }
        public void geometryChanged() { applyLcdGeometry(); framelessView.invalidate(); }
        public void saveLayout() {
          getPreferences(0).edit().putString("frameless-layout-v1", framelessLayout.encode()).apply();
        }
      });
      addView(framelessView);
      setContentDescription(handset.label + " Carcaça, " + handset.powerHint());
    }

    @Override
    protected void onMeasure(int w, int h) {
      setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
      if (lcd != null) {
        lcd.setContentRotation(lcdRotation);
        lcd.measure(
            MeasureSpec.makeMeasureSpec(lcdContentWidth(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(lcdContentHeight(), MeasureSpec.EXACTLY));
      }
      if (handsetGuide != null)
        handsetGuide.measure(
            MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
      float widthScale = getWidth() / (float) handset.width;
      float heightScale = getHeight() / (float) handset.height;
      scale = Math.min(widthScale, heightScale);
      if (handset.isQd() && getWidth() > getHeight()) {
        // QD fills a wide viewport, but squarer windows must retain every physical key.
        // These calibrated outermost controls also enclose the other keys and the LCD.
        float[] pad = handset.feedbackBounds("LEFT", 0, 0);
        float[] rightKey = handset.keyBounds("9", 0, 0);
        float[] topKey = handset.keyBounds("CLEAR", 0, 0);
        float[] bottomKey = handset.keyBounds("POWER", 0, 0);
        float safeLeft = Math.min(pad[0], handset.lcdLeft);
        float safeRight = Math.max(rightKey[2], handset.lcdLeft + handset.lcdWidth);
        float safeTop = Math.min(topKey[1], handset.lcdTop);
        float safeBottom = Math.max(bottomKey[3], handset.lcdTop + handset.lcdHeight);
        float safeWidth = 2 * Math.max(handset.width / 2f - safeLeft,
            safeRight - handset.width / 2f);
        float safeHeight = 2 * Math.max(handset.height / 2f - safeTop,
            safeBottom - handset.height / 2f);
        scale = Math.min(Math.max(widthScale, heightScale),
            Math.min(getWidth() / safeWidth, getHeight() / safeHeight));
      }
      // Body, LCD, guide, and inverse touch mapping share this centered transform.
      ox = (getWidth() - handset.width * scale) / 2;
      oy = (getHeight() - handset.height * scale) / 2;
      if (handset.isFrameless()) {
        scale = 1; ox = 0; oy = 0;
      }
      lcd.layout(0, 0, lcd.getMeasuredWidth(), lcd.getMeasuredHeight());
      applyLcdGeometry();
      framelessView.setVisibility(handset.isFrameless() ? View.VISIBLE : View.GONE);
      framelessView.measure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY),
          MeasureSpec.makeMeasureSpec(getHeight(), MeasureSpec.EXACTLY));
      framelessView.layout(0, 0, getWidth(), getHeight());
      framelessView.bringToFront();
      if (handsetGuide != null) {
        handsetGuide.updateGeometry(handset, scale, ox, oy);
        handsetGuide.layout(0, 0, getWidth(), getHeight());
      }
    }

    @Override
    protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      canvas.drawColor(Color.BLACK);
      if (handset.isFrameless()) return;
      canvas.save();
      canvas.translate(ox, oy);
      canvas.scale(scale, scale);
      Bitmap image = assets.get(handset.assetName);
      paint.setColor(Color.WHITE);
      canvas.drawBitmap(image, null, new Rect(0, 0, handset.width, handset.height), paint);
      long now = SystemClock.uptimeMillis();
      float amount =
          holding
              ? HandsetPressMotion.pressAmount(now - pressAt)
              : releaseStrength * HandsetPressMotion.releaseAmount(now - releaseAt);
      String key = holding ? pressed : released;
      if (!key.isEmpty() && amount > 0 && !browserTouchPressTimes.containsKey(key)
          && !brickTouchKeys.containsValue(key) && !mrpTouchKeys.containsValue(key)
          && !runtimeTouchKeys.containsValue(key) && !portableTouchKeys.containsValue(key)) {
        if (handset.wholePadFeedback(key)) drawRocker(canvas, image, key, amount);
        else drawPressedKey(canvas, image, key, amount);
      }
      drawTouchReleases(canvas, image, now);
      for (Map.Entry<String, Long> touch : browserTouchPressTimes.entrySet()) {
        float touchAmount = HandsetPressMotion.pressAmount(now - touch.getValue());
        float[] point = null;
        for (Map.Entry<Integer, String> contact : browserTouchKeys.entrySet())
          if (contact.getValue().equals(touch.getKey())) {
            point = browserTouchPositions.get(contact.getKey()); break;
          }
        drawTouchFeedback(canvas, image, touch.getKey(), point, touchAmount);
        if (now - touch.getValue() < HandsetPressMotion.PRESS_MILLIS) postInvalidateOnAnimation();
      }
      for (Map.Entry<Integer, Long> touch : brickTouchPressTimes.entrySet()) {
        String touchKey = brickTouchKeys.get(touch.getKey());
        if (touchKey == null) continue;
        float touchAmount = HandsetPressMotion.pressAmount(now - touch.getValue());
        drawTouchFeedback(canvas, image, touchKey,
            brickTouchPositions.get(touch.getKey()), touchAmount);
        if (now - touch.getValue() < HandsetPressMotion.PRESS_MILLIS) postInvalidateOnAnimation();
      }
      for (Map.Entry<Integer, Long> touch : mrpTouchPressTimes.entrySet()) {
        String touchKey = mrpTouchKeys.get(touch.getKey());
        if (touchKey == null) continue;
        float touchAmount = HandsetPressMotion.pressAmount(now - touch.getValue());
        drawTouchFeedback(canvas, image, touchKey,
            mrpTouchPositions.get(touch.getKey()), touchAmount);
        if (now - touch.getValue() < HandsetPressMotion.PRESS_MILLIS) postInvalidateOnAnimation();
      }
      for (Map.Entry<Integer, Long> touch : portableTouchPressTimes.entrySet()) {
        String touchKey = portableTouchKeys.get(touch.getKey());
        if (touchKey == null) continue;
        drawTouchFeedback(canvas, image, touchKey, portableTouchPositions.get(touch.getKey()),
            HandsetPressMotion.pressAmount(now - touch.getValue()));
        if (now - touch.getValue() < HandsetPressMotion.PRESS_MILLIS) postInvalidateOnAnimation();
      }
      for (Map.Entry<Integer, Long> touch : runtimeTouchPressTimes.entrySet()) {
        String touchKey = runtimeTouchKeys.get(touch.getKey());
        if (touchKey == null) continue;
        drawTouchFeedback(canvas, image, touchKey, runtimeTouchPositions.get(touch.getKey()),
            HandsetPressMotion.pressAmount(now - touch.getValue()));
        if (now - touch.getValue() < HandsetPressMotion.PRESS_MILLIS) postInvalidateOnAnimation();
      }
      if ((holding && now - pressAt < HandsetPressMotion.PRESS_MILLIS)
          || (!holding && amount > 0 && !key.isEmpty())) postInvalidateOnAnimation();
      canvas.restore();
    }

    private void drawTouchFeedback(Canvas canvas, Bitmap image, String key, float[] point, float amount) {
      float[] bounds = point == null ? handset.keyBounds(key, downX, downY) : null;
      float x = point == null ? (bounds[0] + bounds[2]) / 2 : point[0];
      float y = point == null ? (bounds[1] + bounds[3]) / 2 : point[1];
      skinRenderer.drawFeedback(canvas, image, handset, key, x, y, amount);
    }

    private void drawRocker(Canvas canvas, Bitmap image, String key, float amount) {
      skinRenderer.drawFeedback(canvas, image, handset, key, downX, downY, amount);
    }

    private void drawPressedKey(Canvas canvas, Bitmap image, String key, float amount) {
      skinRenderer.drawFeedback(canvas, image, handset, key, downX, downY, amount);
    }

    String touchKeyAt(float x, float y) {
      if (!handset.isFrameless()) return handset.keyAt(x, y);
      return getWidth() > 0 && getHeight() > 0
          ? framelessLayout.keyAt(x / getWidth(), y / getHeight(), false) : "";
    }

    @Override public void invalidate() {
      super.invalidate();
      if (framelessView != null) framelessView.invalidate();
    }

    void resetFeedback() {
      cancelHold();
      released = "";
      releaseStrength = 0;
      touchReleases.clear();
      invalidate();
    }

    void beginHold(String key, float x, float y) {
      cancelHold();
      pressed = key;
      downX = x;
      downY = y;
      pressAt = SystemClock.uptimeMillis();
      holding = true;
      fired = false;
      playKeySound();
      if (key.equals("POWER")) {
        power.press(SystemClock.uptimeMillis());
        handler.postDelayed(hold, PowerButton.HOLD_MILLIS);
      } else if (key.equals("MENU")) {
        handler.postDelayed(menuHold, TaskPolicy.MENU_HOLD_MILLIS);
      } else if (key.equals("END")) {
        // Release activates the handset END command; guest mappings cannot capture it.
      } else if (powered && !booting && overlay == null && brickKey(key, true)) {
        brickHeld = key;
        fired = true;
      } else if (powered && !booting && overlay == null && runtimeKey(key, true)) {
        runtimeHeld = key;
        fired = true;
      } else if (powered && !booting && overlay == null && browserKey(key, true)) {
        browserHeld = key;
        fired = true;
      } else if (powered
          && !booting
          && overlay == null
          && mediaPanel != null
          && mediaPanel.handleKey(key, true)) {
        mediaHeld = key;
        fired = true;
      }
      keyHaptic(false);
      invalidate();
    }

    void cancelHold() { cancelHold(true); }

    void cancelHold(boolean releaseExternal) {
      cancelMenuNavigation();
      if (releaseExternal) {
        if (portableGames != null) portableGames.releaseKeys();
        for (String key : new java.util.LinkedHashSet<>(externalRuntimeKeys.values()))
          if (!runtimeTouchKeys.containsValue(key)) runtimeKey(key, false);
        externalRuntimeKeys.clear();
        for (Map.Entry<String, String> key : externalMrpKeys.entrySet())
          mrpKey(key.getValue(), false, "physical:" + key.getKey());
        externalMrpKeys.clear();
        for (Map.Entry<String, String> key : externalBrickKeys.entrySet())
          brickKey(key.getValue(), false, "physical:" + key.getKey());
        externalBrickKeys.clear();
        for (ExternalGamepad pad : gamepads.values()) pad.reset();
        gamepads.clear();
      }
      releasePortableTouches();
      releaseRuntimeTouches();
      releaseBrowserTouches();
      releaseMrpTouches();
      releaseBrickTouches();
      if (!brickHeld.isEmpty()) {
        brickKey(brickHeld, false);
        brickHeld = "";
      }
      if (!mediaHeld.isEmpty()) {
        if (mediaPanel != null) mediaPanel.handleKey(mediaHeld, false);
        mediaHeld = "";
      }
      if (!browserHeld.isEmpty()) {
        browserKey(browserHeld, false);
        browserHeld = "";
      }
      if (!runtimeHeld.isEmpty()) {
        runtimeKey(runtimeHeld, false);
        runtimeHeld = "";
      }
      handler.removeCallbacks(hold);
      handler.removeCallbacks(menuHold);
      power.cancel();
      if (holding) {
        released = pressed;
        releaseAt = SystemClock.uptimeMillis();
        releaseStrength = Math.max(.35f, HandsetPressMotion.pressAmount(releaseAt - pressAt));
      }
      holding = false;
      pressed = "";
      holdPointer = -1;
      directionHoldGesture = false;
      invalidate();
    }

    void endHold(boolean activate) {
      String key = pressed;
      long elapsed = holding ? SystemClock.uptimeMillis() - pressAt : 0;
      boolean consumed = fired;
      boolean longMenu = key.equals("MENU") && TaskPolicy.isLongMenuPress(elapsed);
      boolean runShortMenu =
          key.equals("MENU") && TaskPolicy.shouldRunShortMenuAction(elapsed, consumed);
      cancelHold();
      if (!activate) return;
      if (longMenu) {
        if (!consumed) {
          keyHaptic(true);
          showTaskSwitcher();
        }
      } else if (key.equals("MENU")) {
        if (runShortMenu) MainActivity.this.key(key);
      } else if (!consumed) {
        MainActivity.this.key(key);
      }
    }

    void pulse(String key) {
      float[] bounds =
          handset.keyBounds(key, key.equals("MENU") ? 55 : handset.width / 2f, handset.height / 2f);
      downX = (bounds[0] + bounds[2]) / 2;
      downY = (bounds[1] + bounds[3]) / 2;
      released = key;
      releaseAt = SystemClock.uptimeMillis();
      releaseStrength = 1;
      invalidate();
    }

    private boolean physicalTouchHeld(String key, float[] bounds,
        Map<Integer, String> keys, Map<Integer, float[]> positions) {
      for (Map.Entry<Integer, String> contact : keys.entrySet()) {
        if (!key.equals(contact.getValue())) continue;
        float[] point = positions.get(contact.getKey());
        if (point != null && Arrays.equals(bounds, handset.keyBounds(key, point[0], point[1])))
          return true;
      }
      return false;
    }

    private boolean physicalTouchHeld(String key, float[] bounds) {
      return physicalTouchHeld(key, bounds, runtimeTouchKeys, runtimeTouchPositions)
          || physicalTouchHeld(key, bounds, browserTouchKeys, browserTouchPositions)
          || physicalTouchHeld(key, bounds, mrpTouchKeys, mrpTouchPositions)
          || physicalTouchHeld(key, bounds, brickTouchKeys, brickTouchPositions)
          || physicalTouchHeld(key, bounds, portableTouchKeys, portableTouchPositions);
    }

    private void pulseAt(String key, float[] point, Long started) {
      float[] bounds = point == null ? handset.keyBounds(key, downX, downY)
          : handset.keyBounds(key, point[0], point[1]);
      if (physicalTouchHeld(key, bounds)) return;
      float[] anchor = point == null
          ? new float[] {(bounds[0] + bounds[2]) / 2, (bounds[1] + bounds[3]) / 2}
          : point.clone();
      long now = SystemClock.uptimeMillis();
      float strength = started == null ? 1
          : Math.max(.35f, HandsetPressMotion.pressAmount(now - started));
      for (Iterator<TouchRelease> iterator = touchReleases.iterator(); iterator.hasNext();) {
        TouchRelease release = iterator.next();
        if (release.key.equals(key) && Arrays.equals(release.bounds, bounds)) iterator.remove();
      }
      touchReleases.add(new TouchRelease(key, anchor, bounds, now, strength));
      invalidate();
    }

    private void drawTouchReleases(Canvas canvas, Bitmap image, long now) {
      for (Iterator<TouchRelease> iterator = touchReleases.iterator(); iterator.hasNext();) {
        TouchRelease release = iterator.next();
        float amount = release.strength * HandsetPressMotion.releaseAmount(now - release.at);
        if (amount <= 0 || physicalTouchHeld(release.key, release.bounds)) {
          iterator.remove();
          continue;
        }
        drawTouchFeedback(canvas, image, release.key, release.point, amount);
        postInvalidateOnAnimation();
      }
    }

    void flash() {
      View flash = new View(MainActivity.this);
      flash.setBackgroundColor(Color.WHITE);
      lcd.addView(flash, new FrameLayout.LayoutParams(-1, -1));
      flash.animate().alpha(0).setDuration(240).withEndAction(() -> lcd.removeView(flash)).start();
    }

    private boolean isDirectionKey(String key) {
      return "UP".equals(key) || "DOWN".equals(key)
          || "LEFT".equals(key) || "RIGHT".equals(key);
    }

    private void moveTouchContacts(MotionEvent event, Map<Integer, String> keys,
        Set<Integer> directionPointers, TouchContactAction begin, TouchContactAction release) {
      Set<Integer> pointers = new LinkedHashSet<>(keys.keySet());
      pointers.addAll(directionPointers);
      for (Integer pointer : pointers) {
        int index = event.findPointerIndex(pointer);
        boolean direction = directionPointers.contains(pointer);
        String next = index < 0 ? "" : touchKeyAt(
            (event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale);
        if (direction && !isDirectionKey(next)) next = "";
        if (index < 0 || !next.equals(keys.get(pointer))) {
          release.accept(pointer);
          if (direction && index >= 0) {
            directionPointers.add(pointer);
            if (!next.isEmpty()) begin.accept(index);
          }
        }
      }
    }

    private void beginDirectionHold(String key, float x, float y, int pointer) {
      beginHold(key, x, y);
      holdPointer = pointer;
      directionHoldGesture = true;
      if (!fired && powered && !booting) {
        fired = true;
        if (!beginMenuNavigation("touch:" + pointer, key)) MainActivity.this.key(key);
      }
    }

    private boolean canBeginRuntimeTouch(String key) {
      return powered && !booting && overlay == null && !taskSwitcherOpen
          && isRuntimeForeground() && !key.isEmpty() && !"MENU".equals(key)
          && !"POWER".equals(key) && !"END".equals(key) && nativeKey(key) >= 0;
    }

    private void beginRuntimeTouch(MotionEvent event, int index) {
      float x = (event.getX(index) - ox) / scale, y = (event.getY(index) - oy) / scale;
      String key = touchKeyAt(x, y);
      int pointer = event.getPointerId(index);
      if (!canBeginRuntimeTouch(key) || runtimeTouchKeys.containsKey(pointer)) return;
      if (!runtimeTouchKeys.containsValue(key) && !externalRuntimeKeys.containsValue(key)
          && !runtimeKey(key, true)) return;
      runtimeTouchKeys.put(pointer, key);
      if (isDirectionKey(key)) runtimeDirectionPointers.add(pointer);
      runtimeTouchPositions.put(pointer, new float[] {x, y});
      runtimeTouchPressTimes.put(pointer, SystemClock.uptimeMillis());
      playKeySound(); keyHaptic(false); invalidate();
    }

    private void releaseRuntimeTouch(int pointer) {
      runtimeDirectionPointers.remove(pointer);
      String key = runtimeTouchKeys.remove(pointer);
      Long started = runtimeTouchPressTimes.remove(pointer);
      float[] point = runtimeTouchPositions.remove(pointer);
      if (key == null) return;
      if (!runtimeTouchKeys.containsValue(key) && !externalRuntimeKeys.containsValue(key)) runtimeKey(key, false);
      pulseAt(key, point, started);
    }

    private void releaseRuntimeTouches() {
      for (Integer pointer : new ArrayList<>(runtimeTouchKeys.keySet())) releaseRuntimeTouch(pointer);
      runtimeDirectionPointers.clear();
      runtimeTouchGesture = false;
      runtimeEscapePointer = -1;
    }

    private boolean handleRuntimeTouch(MotionEvent event) {
      int action = event.getActionMasked();
      if (runtimeEscapePointer >= 0) {
        int index = event.findPointerIndex(runtimeEscapePointer);
        if (action == MotionEvent.ACTION_CANCEL || index < 0) cancelHold();
        else if (action == MotionEvent.ACTION_MOVE
            && !pressed.equals(touchKeyAt((event.getX(index) - ox) / scale,
                (event.getY(index) - oy) / scale))) cancelHold();
        else if ((action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP)
            && event.getPointerId(event.getActionIndex()) == runtimeEscapePointer) {
          boolean valid = pressed.equals(touchKeyAt((event.getX(index) - ox) / scale,
              (event.getY(index) - oy) / scale));
          endHold(valid);
        }
        return true;
      }
      if (action == MotionEvent.ACTION_POINTER_DOWN) {
        int index = event.getActionIndex();
        float x = (event.getX(index) - ox) / scale, y = (event.getY(index) - oy) / scale;
        String key = touchKeyAt(x, y);
        if ("MENU".equals(key) || "POWER".equals(key) || "END".equals(key)) {
          int pointer = event.getPointerId(index);
          cancelHold(); beginHold(key, x, y);
          runtimeTouchGesture = true; runtimeEscapePointer = pointer;
        } else beginRuntimeTouch(event, index);
      } else if (action == MotionEvent.ACTION_MOVE) {
        moveTouchContacts(event, runtimeTouchKeys, runtimeDirectionPointers,
            index -> beginRuntimeTouch(event, index), this::releaseRuntimeTouch);
      } else if (action == MotionEvent.ACTION_POINTER_UP) {
        releaseRuntimeTouch(event.getPointerId(event.getActionIndex()));
      } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        releaseRuntimeTouches();
        if (action == MotionEvent.ACTION_UP) performClick();
      }
      return true;
    }

    private boolean canBeginBrowserTouch(String key) {
      return powered && !booting && overlay == null && !taskSwitcherOpen
          && (browser != null || flashPlayer != null)
          && !"MENU".equals(key) && !"POWER".equals(key) && !"END".equals(key)
          && (browser != null ? browser.hasHandsetMapping(key) : flashPlayer.hasHandsetMapping(key));
    }

    private void beginBrowserTouch(MotionEvent event, int index) {
      float x = (event.getX(index) - ox) / scale, y = (event.getY(index) - oy) / scale;
      String key = touchKeyAt(x, y);
      int pointer = event.getPointerId(index);
      if (!canBeginBrowserTouch(key) || browserTouchKeys.containsKey(pointer)) return;
      boolean first = !browserTouchKeys.containsValue(key);
      if (first && !(browser != null ? browser.dispatchHandsetKey(key, true)
          : flashPlayer.dispatchHandsetKey(key, true))) return;
      browserTouchKeys.put(pointer, key);
      if (isDirectionKey(key)) browserDirectionPointers.add(pointer);
      browserTouchPositions.put(pointer, new float[] {x, y});
      if (first) browserTouchPressTimes.put(key, SystemClock.uptimeMillis());
      playKeySound(); keyHaptic(false); invalidate();
    }

    private void releaseBrowserTouch(int pointerId) {
      browserDirectionPointers.remove(pointerId);
      String key = browserTouchKeys.remove(pointerId);
      float[] point = browserTouchPositions.remove(pointerId);
      if (key == null) return;
      Long started = browserTouchPressTimes.get(key);
      if (!browserTouchKeys.containsValue(key)) {
        browserTouchPressTimes.remove(key);
        if (browser != null) browser.dispatchHandsetKey(key, false);
        else if (flashPlayer != null) flashPlayer.dispatchHandsetKey(key, false);
      }
      pulseAt(key, point, started);
    }

    private void releaseBrowserTouches() {
      for (Integer pointer : new ArrayList<>(browserTouchKeys.keySet())) releaseBrowserTouch(pointer);
      browserDirectionPointers.clear();
      browserTouchGesture = false;
      browserEscapePointer = -1;
    }

    private boolean handleBrowserTouch(MotionEvent event) {
      if (browserEscapePointer >= 0) {
        int pointer = browserEscapePointer;
        int index = event.findPointerIndex(pointer);
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL || index < 0) cancelHold();
        else if (event.getActionMasked() == MotionEvent.ACTION_MOVE
            && !pressed.equals(touchKeyAt((event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale)))
          cancelHold();
        else if ((event.getActionMasked() == MotionEvent.ACTION_POINTER_UP || event.getActionMasked() == MotionEvent.ACTION_UP)
            && event.getPointerId(event.getActionIndex()) == pointer) {
          boolean valid = pressed.equals(touchKeyAt((event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale));
          endHold(valid);
        }
        return true;
      }
      if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
        int index = event.getActionIndex();
        float x = (event.getX(index) - ox) / scale, y = (event.getY(index) - oy) / scale;
        String key = touchKeyAt(x, y);
        if ("MENU".equals(key) || "POWER".equals(key) || "END".equals(key)) {
          int pointer = event.getPointerId(index);
          // Handset escape keys can always interrupt a browser chord.
          cancelHold(); beginHold(key, x, y);
          browserTouchGesture = true; browserEscapePointer = pointer;
          return true;
        }
      }
      switch (event.getActionMasked()) {
        case MotionEvent.ACTION_POINTER_DOWN:
          beginBrowserTouch(event, event.getActionIndex()); break;
        case MotionEvent.ACTION_MOVE:
          moveTouchContacts(event, browserTouchKeys, browserDirectionPointers,
              index -> beginBrowserTouch(event, index), this::releaseBrowserTouch);
          break;
        case MotionEvent.ACTION_POINTER_UP:
          releaseBrowserTouch(event.getPointerId(event.getActionIndex())); break;
        case MotionEvent.ACTION_UP:
          releaseBrowserTouches(); performClick(); break;
        case MotionEvent.ACTION_CANCEL:
          releaseBrowserTouches(); break;
        default: break;
      }
      return true;
    }

    private boolean canBeginBrickTouch(String key) {
      return powered && !booting && overlay == null && !taskSwitcherOpen && brickGame != null
          && !"POWER".equals(key) && brickKeyCode(key) != KeyEvent.KEYCODE_UNKNOWN;
    }

    private void beginBrickTouch(MotionEvent event, int index) {
      String key = touchKeyAt((event.getX(index) - ox) / scale,
          (event.getY(index) - oy) / scale);
      int pointer = event.getPointerId(index);
      if (!canBeginBrickTouch(key) || brickTouchKeys.containsKey(pointer)) return;
      if (!brickKey(key, true, "touch:" + pointer)) return;
      brickTouchKeys.put(pointer, key);
      if (isDirectionKey(key)) brickDirectionPointers.add(pointer);
      brickTouchPositions.put(pointer, new float[] {
          (event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale});
      brickTouchPressTimes.put(pointer, SystemClock.uptimeMillis());
      playKeySound(); keyHaptic(false); invalidate();
    }

    private void releaseBrickTouch(int pointer) {
      brickDirectionPointers.remove(pointer);
      String key = brickTouchKeys.remove(pointer);
      float[] point = brickTouchPositions.remove(pointer);
      Long started = brickTouchPressTimes.remove(pointer);
      if (key == null) return;
      brickKey(key, false, "touch:" + pointer);
      pulseAt(key, point, started);
    }

    private void releaseBrickTouches() {
      for (Integer pointer : new ArrayList<>(brickTouchKeys.keySet())) releaseBrickTouch(pointer);
      brickDirectionPointers.clear();
      brickTouchGesture = false;
      brickEscapePointer = -1;
    }

    private boolean handleBrickTouch(MotionEvent event) {
      int action = event.getActionMasked();
      if (brickEscapePointer >= 0) {
        int index = event.findPointerIndex(brickEscapePointer);
        if (action == MotionEvent.ACTION_CANCEL || index < 0) cancelHold();
        else if (action == MotionEvent.ACTION_MOVE
            && !pressed.equals(touchKeyAt((event.getX(index) - ox) / scale,
                (event.getY(index) - oy) / scale))) cancelHold();
        else if ((action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP)
            && event.getPointerId(event.getActionIndex()) == brickEscapePointer) {
          boolean valid = pressed.equals(touchKeyAt((event.getX(index) - ox) / scale,
              (event.getY(index) - oy) / scale));
          endHold(valid);
        }
        return true;
      }
      if (action == MotionEvent.ACTION_POINTER_DOWN) {
        int index = event.getActionIndex();
        float x = (event.getX(index) - ox) / scale, y = (event.getY(index) - oy) / scale;
        String key = touchKeyAt(x, y);
        if ("MENU".equals(key) || "POWER".equals(key)) {
          int pointer = event.getPointerId(index);
          cancelHold(); beginHold(key, x, y);
          brickTouchGesture = true; brickEscapePointer = pointer;
          return true;
        }
        if (canBeginBrickTouch(key)) beginBrickTouch(event, index);
        else if (!key.isEmpty()) MainActivity.this.key(key);
      } else if (action == MotionEvent.ACTION_MOVE) {
        moveTouchContacts(event, brickTouchKeys, brickDirectionPointers,
            index -> beginBrickTouch(event, index), this::releaseBrickTouch);
      } else if (action == MotionEvent.ACTION_POINTER_UP) {
        releaseBrickTouch(event.getPointerId(event.getActionIndex()));
      } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        releaseBrickTouches();
        if (action == MotionEvent.ACTION_UP) performClick();
      }
      return true;
    }

    private boolean canBeginPortableTouch(String key) {
      return powered && resumed && !booting && overlay == null && !taskSwitcherOpen
          && portableGames != null && portableGames.canHoldKey(key);
    }

    private void beginPortableTouch(MotionEvent event, int index) {
      String key = touchKeyAt((event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale);
      int pointer = event.getPointerId(index);
      if (!canBeginPortableTouch(key) || portableTouchKeys.containsKey(pointer)) return;
      if (!portableKey(key, true, "portable-touch:" + pointer)) return;
      portableTouchKeys.put(pointer, key);
      if (isDirectionKey(key)) portableDirectionPointers.add(pointer);
      portableTouchPositions.put(pointer, new float[] {(event.getX(index) - ox) / scale,
          (event.getY(index) - oy) / scale});
      portableTouchPressTimes.put(pointer, SystemClock.uptimeMillis());
      playKeySound(); keyHaptic(false); invalidate();
    }

    private void releasePortableTouch(int pointer) {
      portableDirectionPointers.remove(pointer);
      String key = portableTouchKeys.remove(pointer);
      float[] point = portableTouchPositions.remove(pointer);
      Long started = portableTouchPressTimes.remove(pointer);
      if (key == null) return;
      portableKey(key, false, "portable-touch:" + pointer);
      pulseAt(key, point, started);
    }

    private void releasePortableTouches() {
      for (Integer pointer : new ArrayList<>(portableTouchKeys.keySet())) releasePortableTouch(pointer);
      portableDirectionPointers.clear(); portableTouchGesture = false;
    }

    private boolean handlePortableTouch(MotionEvent event) {
      int action = event.getActionMasked();
      if (action == MotionEvent.ACTION_POINTER_DOWN) {
        int index = event.getActionIndex();
        String key = touchKeyAt((event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale);
        if (canBeginPortableTouch(key)) beginPortableTouch(event, index);
        else if (!key.isEmpty()) MainActivity.this.key(key);
      } else if (action == MotionEvent.ACTION_MOVE) {
        moveTouchContacts(event, portableTouchKeys, portableDirectionPointers,
            index -> beginPortableTouch(event, index), this::releasePortableTouch);
      } else if (action == MotionEvent.ACTION_POINTER_UP) {
        releasePortableTouch(event.getPointerId(event.getActionIndex()));
      } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        releasePortableTouches();
        if (action == MotionEvent.ACTION_UP) performClick();
      }
      return true;
    }

    private boolean canBeginMrpTouch(String key) {
      return powered && !booting && overlay == null && !taskSwitcherOpen && mrpGame != null
          && !"POWER".equals(key) && !"MENU".equals(key) && !"END".equals(key)
          && mrpKeyCode(key) != KeyEvent.KEYCODE_UNKNOWN;
    }

    private void beginMrpTouch(MotionEvent event, int index) {
      String key = touchKeyAt((event.getX(index) - ox) / scale,
          (event.getY(index) - oy) / scale);
      int pointer = event.getPointerId(index);
      if (!canBeginMrpTouch(key) || mrpTouchKeys.containsKey(pointer)) return;
      if (!mrpKey(key, true, "mrp-touch:" + pointer)) return;
      mrpTouchKeys.put(pointer, key);
      if (isDirectionKey(key)) mrpDirectionPointers.add(pointer);
      mrpTouchPositions.put(pointer, new float[] {
          (event.getX(index) - ox) / scale, (event.getY(index) - oy) / scale});
      mrpTouchPressTimes.put(pointer, SystemClock.uptimeMillis());
      playKeySound(); keyHaptic(false); invalidate();
    }

    private void releaseMrpTouch(int pointer) {
      mrpDirectionPointers.remove(pointer);
      String key = mrpTouchKeys.remove(pointer);
      float[] point = mrpTouchPositions.remove(pointer);
      Long started = mrpTouchPressTimes.remove(pointer);
      if (key == null) return;
      mrpKey(key, false, "mrp-touch:" + pointer);
      pulseAt(key, point, started);
    }

    private void releaseMrpTouches() {
      for (Integer pointer : new ArrayList<>(mrpTouchKeys.keySet())) releaseMrpTouch(pointer);
      mrpDirectionPointers.clear();
      mrpTouchGesture = false;
      mrpEscapePointer = -1;
    }

    private boolean handleMrpTouch(MotionEvent event) {
      int action = event.getActionMasked();
      if (mrpEscapePointer >= 0) {
        int index = event.findPointerIndex(mrpEscapePointer);
        if (action == MotionEvent.ACTION_CANCEL || index < 0) cancelHold();
        else if (action == MotionEvent.ACTION_MOVE
            && !pressed.equals(touchKeyAt((event.getX(index) - ox) / scale,
                (event.getY(index) - oy) / scale))) cancelHold();
        else if ((action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP)
            && event.getPointerId(event.getActionIndex()) == mrpEscapePointer) {
          boolean valid = pressed.equals(touchKeyAt((event.getX(index) - ox) / scale,
              (event.getY(index) - oy) / scale));
          endHold(valid);
        }
        return true;
      }
      if (action == MotionEvent.ACTION_POINTER_DOWN) {
        int index = event.getActionIndex();
        float x = (event.getX(index) - ox) / scale, y = (event.getY(index) - oy) / scale;
        String key = touchKeyAt(x, y);
        if ("MENU".equals(key) || "POWER".equals(key)) {
          int pointer = event.getPointerId(index);
          cancelHold(); beginHold(key, x, y);
          mrpTouchGesture = true; mrpEscapePointer = pointer;
          return true;
        }
        if (canBeginMrpTouch(key)) beginMrpTouch(event, index);
        else if (!key.isEmpty()) MainActivity.this.key(key);
      } else if (action == MotionEvent.ACTION_MOVE) {
        moveTouchContacts(event, mrpTouchKeys, mrpDirectionPointers,
            index -> beginMrpTouch(event, index), this::releaseMrpTouch);
      } else if (action == MotionEvent.ACTION_POINTER_UP) {
        releaseMrpTouch(event.getPointerId(event.getActionIndex()));
      } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        releaseMrpTouches();
        if (action == MotionEvent.ACTION_UP) performClick();
      }
      return true;
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
      float x = (e.getX() - ox) / scale, y = (e.getY() - oy) / scale;
      if (portableTouchGesture) return handlePortableTouch(e);
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN && canBeginPortableTouch(touchKeyAt(x, y))) {
        cancelHold(false); portableTouchGesture = true; beginPortableTouch(e, 0); return true;
      }
      if (runtimeTouchGesture) return handleRuntimeTouch(e);
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN && canBeginRuntimeTouch(touchKeyAt(x, y))) {
        cancelHold(false); runtimeTouchGesture = true; beginRuntimeTouch(e, 0); return true;
      }
      if (mrpTouchGesture) return handleMrpTouch(e);
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN && canBeginMrpTouch(touchKeyAt(x, y))) {
        cancelHold(false); mrpTouchGesture = true; beginMrpTouch(e, 0); return true;
      }
      if (brickTouchGesture) return handleBrickTouch(e);
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN && canBeginBrickTouch(touchKeyAt(x, y))) {
        cancelHold(false); brickTouchGesture = true; beginBrickTouch(e, 0); return true;
      }
      if (browserTouchGesture) return handleBrowserTouch(e);
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN && canBeginBrowserTouch(touchKeyAt(x, y))) {
        cancelHold(false); browserTouchGesture = true; beginBrowserTouch(e, 0); return true;
      }
      int index = e.findPointerIndex(holdPointer);
      if (index >= 0) {
        x = (e.getX(index) - ox) / scale;
        y = (e.getY(index) - oy) / scale;
      }
      switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          String key = touchKeyAt(x, y);
          if (key.isEmpty()) return false;
          if (isDirectionKey(key)) beginDirectionHold(key, x, y, e.getPointerId(0));
          else {
            beginHold(key, x, y);
            holdPointer = e.getPointerId(0);
          }
          return true;
        case MotionEvent.ACTION_MOVE:
          if (index < 0) cancelHold();
          else if (directionHoldGesture) {
            String next = touchKeyAt(x, y);
            if (!isDirectionKey(next)) next = "";
            if (!next.equals(pressed)) {
              int pointer = holdPointer;
              cancelHold();
              if (!next.isEmpty()) beginDirectionHold(next, x, y, pointer);
              else {
                holdPointer = pointer;
                directionHoldGesture = true;
              }
            }
          } else if (holding && !pressed.equals(touchKeyAt(x, y))) cancelHold();
          return true;
        case MotionEvent.ACTION_POINTER_UP:
          if (e.getPointerId(e.getActionIndex()) != holdPointer)
            return holding || directionHoldGesture;
          // The captured finger can finish while another finger is still down.
        case MotionEvent.ACTION_UP:
          boolean valid = index >= 0 && holding && pressed.equals(touchKeyAt(x, y));
          endHold(valid);
          performClick();
          return true;
        case MotionEvent.ACTION_CANCEL:
          cancelHold();
          return true;
        default:
          return holding || directionHoldGesture;
      }
    }

    @Override
    public boolean performClick() {
      super.performClick();
      return true;
    }
  }

  private RectF keyBounds(String key, float x, float y) {
    float[] bounds = handset.keyBounds(key, x, y);
    return new RectF(bounds[0], bounds[1], bounds[2], bounds[3]);
  }
}

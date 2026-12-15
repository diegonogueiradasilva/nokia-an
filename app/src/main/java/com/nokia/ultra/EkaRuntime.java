package com.nokia.ultra;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.util.Log;
import com.github.eka2l1.emu.Emulator;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.SequenceInputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Owns first-run setup and the small, synchronous EKA2L1 API used by the Nokia shell.
 *
 * <p>Call {@link #prepare(Progress)} on a background executor before creating a native rendering
 * surface. It installs the bundled Nokia 5320 / RM-409 and N-Gage QD / RH-29 firmware into the
 * private {@code files/eka/data} directory, then selects the requested firmware identity. Both
 * devices use upstream's shared C:/D:/E: roots and device-specific ROM/Z:. Existing user files
 * are never replaced.
 *
 * <p>After preparation, use {@link #apps()}, {@link #launch(App)}, {@link #driveRoots()}, and
 * {@link #install(File)} from a worker thread. JNI application enumeration returns alternating
 * decimal UID and caption strings. ROM registrations are identified by the UID stored in Symbian
 * registration-resource headers on Z:, with current C:/D:/E: registrations taking precedence over
 * same-UID ROM copies.
 */
public final class EkaRuntime {
  private static final String TAG = "EkaRuntime";
  private static final String ASSET_PRESET = "presets/nokia-5320.zip.";
  private static final String ASSET_CONTENT = "eka-content";
  private static final String CONFIG_NAME = "config.yml";
  private static final String READY_NAME = ".eka-ready";
  private static final String OBSERVED_NAME = ".eka-installed-uids";
  private static final String CHINESE_LANGUAGE_MARKER = ".zh-cn-v1";
  private static final String DEVICE_CODE = "rm-409";
  private static final long MIN_FIRST_RUN_BYTES = 400L * 1024L * 1024L;
  private static final long MAX_ARCHIVE_BYTES = 1024L * 1024L * 1024L;
  private static final long MAX_ENTRY_BYTES = 256L * 1024L * 1024L;
  private static final int MAX_ARCHIVE_ENTRIES = 30000;
  private static final Charset UTF8 = Charset.forName("UTF-8");

  /** Receives setup stages from the same background thread that calls prepare(). */
  public interface Progress {
    void onProgress(String stage, int completed, int total);
  }

  /** Installed Symbian application identity. UID keeps the native 32-bit bit pattern. */
  public static final class App {
    public final int uid;
    public final String title;

    private App(int uid, String title) {
      this.uid = uid;
      this.title = title;
    }

    public long unsignedUid() {
      return uid & 0xffffffffL;
    }

    public String uidHex() {
      return String.format(Locale.ROOT, "%08X", unsignedUid());
    }

    @Override
    public String toString() {
      return title;
    }
  }

  /** A filesystem root that exists inside the emulated data tree. */
  public static final class Drive {
    public final char letter;
    public final File root;
    public final String label;

    private Drive(char letter, File root, String label) {
      this.letter = letter;
      this.root = root;
      this.label = label;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  /**
   * Returns the persistent JL-Mod installed MIDlet icon file, or {@code null} when the installed
   * application has no usable extracted icon. This method only checks the file; decode it on a
   * worker thread in the caller so installed-JAR image decoding never blocks the UI thread.
   */
  public static File javaMidletIconFile(File installedAppDir) {
    if (installedAppDir == null || !installedAppDir.isDirectory()) return null;
    try {
      File appDir = installedAppDir.getCanonicalFile();
      File icon = new File(appDir, "icon.png").getCanonicalFile();
      if (!appDir.equals(icon.getParentFile()) || !icon.isFile() || icon.length() <= 0) return null;
      return icon;
    } catch (IOException ignored) {
      return null;
    }
  }

  public enum Profile {
    NOKIA_5320("rm-409", "Nokia 5320", false),
    NGAGE_QD("rh-29", "N-Gage QD", false);
    public final String firmwareCode;
    public final String title;
    public final boolean isolatedDrives;
    Profile(String firmwareCode, String title, boolean isolatedDrives) {
      this.firmwareCode = firmwareCode;
      this.title = title;
      this.isolatedDrives = isolatedDrives;
    }
  }

  private final Context context;
  private final AssetManager assets;
  private final File root;
  private final Profile profile;
  private boolean prepared;
  private final InstalledAppsRefresh installedAppsRefresh = new InstalledAppsRefresh();
  private List<String> qdAppsSnapshot;

  /** Uses the app-private directory {@code Context.getFilesDir()/eka}. */
  public EkaRuntime(Context context) {
    this(context, Profile.NOKIA_5320);
  }

  /** Profiles share one native core root and upstream C:/D:/E:, with firmware-specific ROM/Z:. */
  public EkaRuntime(Context context, Profile profile) {
    if (context == null || profile == null) throw new IllegalArgumentException("context and profile are required");
    this.context = context.getApplicationContext();
    this.assets = this.context.getAssets();
    this.root = new File(this.context.getFilesDir(), "eka");
    this.profile = profile;
  }

  public Profile getProfile() { return profile; }

  /** Upstream drive root: shared C:/D:/E: and firmware-specific Z:. */
  public File driveRoot(char letter) {
    char drive = Character.toLowerCase(letter);
    if (drive != 'c' && drive != 'd' && drive != 'e' && drive != 'z')
      throw new IllegalArgumentException("Unsupported device drive");
    String path = drive == 'z' ? "z/" + profile.firmwareCode
        : (profile.isolatedDrives ? profile.firmwareCode + "/" : "") + drive;
    return new File(root, "data/drives/" + path);
  }

  public File packageRegistryDirectory() { return new File(driveRoot('c'), "sys/install/sisregistry"); }

  public synchronized SisPackageRegistry.Plan inspectPackageOwnership(int uid, String[] packages)
      throws IOException {
    requireInitialized();
    return SisPackageRegistry.inspectDrives(driveRoot('c').getParentFile(), uid, packages);
  }

  /**
   * Removes one verified installed application/package on the serialized runtime worker. The
   * caller must first confirm that no guest game is running. Uses only pinned JNI methods and a
   * preflighted Java completion for files/registrations older native cores leave behind.
   * Returns all removed application UIDs for clearing launcher icons and shortcuts.
   */
  public synchronized Set<Long> uninstallApp(int appUid) throws IOException {
    requireInitialized();
    refreshInstalledAppsWhenIdle(true);
    SisPackageRegistry.Plan plan = SisPackageRegistry.inspectRemovalDrives(
        driveRoot('c').getParentFile(), appUid, Emulator.getPackages());
    installedAppsRefresh.installationAttempted();
    Throwable removalFailure = null;
    try {
      for (SisPackageRegistry.Package installed : plan.packages)
        Emulator.uninstallPackage(installed.uid, installed.index);
      plan.completeRemoval(Emulator.getPackages());
      Set<Long> observed = readObservedUids();
      observed.removeAll(plan.ownedAppUids);
      writeObservedUids(observed);
    } catch (IOException | RuntimeException | LinkageError error) {
      removalFailure = error;
      throw error;
    } finally {
      try {
        // Native is void and may have partly changed files even when Java verification fails.
        // A failed reset leaves InstalledAppsRefresh pending so the next idle retry can recover.
        refreshInstalledAppsWhenIdle(true);
      } catch (IOException | RuntimeException | LinkageError error) {
        if (removalFailure != null) removalFailure.addSuppressed(error);
        else throw error;
      }
    }
    // Do not trust the old Apparc snapshot. Re-enumeration happens only after a successful reset.
    for (App remaining : apps()) {
      if (plan.ownedAppUids.contains(remaining.unsignedUid()))
        throw new IOException("Ícone de registro do aplicativo ainda presente, desinstalação não confirmada:" + remaining.title);
    }
    return plan.ownedAppUids;
  }

  /** Returns the emulator root; it is {@code files/eka}. */
  public File getRoot() {
    return root;
  }

  /**
   * Performs safe first-run setup and initializes the EKA core. This method is synchronous by
   * design; callers must run it on their background executor. A successful return means the native
   * core is initialized and first-run readiness is committed.
   *
   * @throws IOException when extraction, staging, config setup, or readiness commit fails
   * @throws IllegalStateException when the native core cannot initialize
   */
  public synchronized void prepare(Progress progress) throws IOException {
    if (prepared && Emulator.isInitialized()) {
      Emulator.selectFirmware(profile.firmwareCode);
      return;
    }
    ensureDirectory(root);
    final File transaction = new File(root, ".eka-setup-" + UUID.randomUUID().toString());
    ensureDirectory(transaction);
    try {
      progress(progress, "Verificar dados do Nokia 5320", 0, 4);
      installPresetIfNeeded(transaction, progress);
      // Register both firmware identities before the singleton native core reads devices.yml.
      // Merge old isolated QD user files without replacing shared files, before metadata/native boot.
      try (InputStream qd = assets.open("presets/ngage-qd.zip")) {
        EkaFirmwareStore.installQd(root, qd);
      }
      if (profile == Profile.NOKIA_5320) {
        try (InputStream client = assets.open("presets/ngage2-client.zip")) {
          EkaFirmwareStore.repairNgage2Client(root, client);
        }
      }
      progress(progress, "Preparando recursos EKA", 2, 4);
      stageAssets(ASSET_CONTENT, root);
      writeDefaultConfigIfMissing();
      ensureDriveDirectories();
      progress(progress, "Iniciar kernel EKA", 3, 4);
      if (!Emulator.isInitialized()) Emulator.initialize(context, root.getAbsolutePath());
      if (!Emulator.isInitialized()) throw new IllegalStateException("O núcleo EKA não entrou no estado de pronto");
      Emulator.selectFirmware(profile.firmwareCode);
      writeReadyMarker();
      if (profile == Profile.NGAGE_QD) qdAppsSnapshot = currentQdAppsSnapshot();
      prepared = true;
      progress(progress, profile.title + " Pronto", 4, 4);
    } catch (IOException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new IllegalStateException("Preparando " + profile.title + " Falha no ambiente de execução: " + message(e), e);
    } finally {
      if (!deleteOwnedTree(transaction)) throw new IOException("Não foi possível limpar o diretório temporário de inicialização EKA:" + transaction);
    }
  }

  /** Explicit idempotent core check for code that already called prepare(). */
  public synchronized void initialize() {
    if (!prepared || !new File(root, READY_NAME).isFile())
      throw new IllegalStateException("Chame prepare() em segundo plano primeiro para concluir a inicialização inicial");
    if (!Emulator.isInitialized()) Emulator.initialize(context, root.getAbsolutePath());
    if (!Emulator.isInitialized()) throw new IllegalStateException("O núcleo EKA ainda não foi inicializado");
    Emulator.selectFirmware(profile.firmwareCode);
  }

  /**
   * Requests an immediate, guest-relative 1x..4x native render scale for the live EKA session.
   * The value is applied by EKA's native presentation path; it does not change the guest screen
   * mode, logical input geometry, or retained session lifetime. Returns false when
   * the core is not prepared or the loaded native library lacks the scale API.
   */
  public synchronized boolean setRenderScale(int scale) {
    return scale >= 1 && scale <= 4 && prepared && Emulator.isInitialized()
        && Emulator.setRenderScale(scale);
  }

  /**
   * Current guest-mode render-buffer size in native pixels (logical screen mode * render scale),
   * or null until EKA has produced a screen frame / when running an older native library.
   */
  public synchronized int[] getRenderBufferSize() {
    if (!prepared || !Emulator.isInitialized()) return null;
    int[] size = Emulator.getRenderBufferSize();
    return size != null && size.length == 2 && size[0] > 0 && size[1] > 0 ? size : null;
  }

  /**
   * Refreshes a registry changed by this instance's SIS installer, only when the caller confirms
   * that no Symbian or Java game is running. Call on the serialized runtime worker before apps().
   *
   * <p>The pinned JNI has no standalone registry rescan. Its session reset rebuilds guest servers
   * and launcher server references; the next getApps() initializes/scans the new app-list server.
   * This is performed once per installation attempt or detected QD registration change, never on
   * an unchanged ordinary resume/list reload.
   * Returns false when no refresh is pending or the runtime is busy; a failed native reset throws
   * and leaves the refresh pending. prepare() is not required again after a successful reset.
   */
  public synchronized boolean refreshInstalledAppsWhenIdle(boolean runtimeIdle) throws IOException {
    requireInitialized();
    List<String> snapshot = profile == Profile.NGAGE_QD ? currentQdAppsSnapshot() : null;
    if (snapshot != null && !snapshot.equals(qdAppsSnapshot)) installedAppsRefresh.installationAttempted();
    if (installedAppsRefresh.refreshWhenIdle(runtimeIdle, Emulator::closeSessionNative)) {
      if (snapshot != null) qdAppsSnapshot = snapshot;
      return true;
    }
    if (runtimeIdle && installedAppsRefresh.isPending()) throw new IOException("O EKA não pôde atualizar o registro de apps após a instalação");
    return false;
  }

  /** Metadata-only QD change probe for a serialized worker; never resets a running guest. */
  public synchronized boolean installedAppsChangedOnDisk() throws IOException {
    requireInitialized();
    return profile == Profile.NGAGE_QD && !currentQdAppsSnapshot().equals(qdAppsSnapshot);
  }

  private List<String> currentQdAppsSnapshot() throws IOException {
    return qdRegistrationSnapshot(driveRoot('c'), driveRoot('d'), driveRoot('e'));
  }

  /** Marks an external SIS mutation so a failed session reset remains pending for retry. */
  public synchronized void markInstalledAppsChanged() {
    requireInitialized();
    installedAppsRefresh.installationAttempted();
  }

  /** Returns currently registered apps, omitting ROM-only registrations. */
  public synchronized List<App> apps() throws IOException {
    requireInitialized();
    String[] pairs = Emulator.getApps();
    if (pairs == null) throw new IOException("EKA não retornou a lista de aplicativos");
    if ((pairs.length & 1) != 0) throw new IOException("Formato da lista de apps do EKA incorreto (quantidade de UID/name não coincide)");

    File data = new File(root, "data");
    Set<Long> romUids = collectRegistrationUids(data, 'z', true);
    Set<Long> liveUserUids = collectRegistrationUids(data, 'c', false);
    liveUserUids.addAll(collectRegistrationUids(data, 'd', false));
    liveUserUids.addAll(collectRegistrationUids(data, 'e', false));
    Set<Long> observed = readObservedUids();
    observed.addAll(liveUserUids);

    ArrayList<App> result = new ArrayList<>();
    HashSet<Long> seen = new HashSet<>();
    for (int i = 0; i < pairs.length; i += 2) {
      long uid;
      try {
        uid = Long.parseLong(pairs[i]);
      } catch (NumberFormatException e) {
        throw new IOException("EKA retornou UID de aplicativo inválido: " + pairs[i], e);
      }
      if (uid < 0 || uid > 0xffffffffL) throw new IOException("EKA retornou UID de aplicativo fora do limite: " + pairs[i]);
      boolean userRegistration = liveUserUids.contains(uid);
      if (romUids.contains(uid) && !userRegistration) continue;
      if (!seen.add(uid)) continue;
      String name = pairs[i + 1] == null ? "" : pairs[i + 1].trim();
      if (name.isEmpty()) name = String.format(Locale.ROOT, "Aplicativo %08X", uid);
      result.add(new App((int) uid, name));
      if (!romUids.contains(uid)) observed.add(uid);
    }
    Collections.sort(
        result,
        new Comparator<App>() {
          @Override
          public int compare(App a, App b) {
            return a.title.compareToIgnoreCase(b.title);
          }
        });
    writeObservedUids(observed);
    return Collections.unmodifiableList(result);
  }

  /**
   * Loads the registered SIS application's native icon. Invoke this on a worker thread: the pinned
   * EKA JNI performs application-registry icon lookup and decoding. The returned Bitmap preserves
   * the native icon's alpha; callers may scale a copy for presentation.
   *
   * <p>A missing/undecodable icon is local to this row and returns {@code null}; it does not abort
   * application enumeration or other icon requests.
   */
  public synchronized Bitmap appIcon(App app) {
    if (app == null) {
      Log.w(TAG, "Skipping SIS icon lookup for a null application");
      return null;
    }
    try {
      requireInitialized();
      return Emulator.getAppIcon(app.unsignedUid());
    } catch (RuntimeException | LinkageError error) {
      Log.w(TAG, "Unable to load SIS icon for UID " + app.uidHex(), error);
      return null;
    }
  }

  /**
   * Applies the persisted launch policy via EKA's existing per-app compat fps API.
   * Call on the serialized runtime worker, while no guest app is running, before launchApp.
   * Native restores the original compat scalar (or the core's 60 Hz default).
   * Unlimited selects 255 Hz: this pinned core stores refresh_rate in uint8_t and
   * maps fps=0 to 1, so it cannot express an actual unbounded guest frame rate.
   * The native setting is consumed on application focus; this is not a live control.
   */
  public synchronized void applyFrameRate(int appUid, String mode) throws IOException {
    requireInitialized();
    SisFrameRateConfig.apply(root, appUid, mode);
    Emulator.updateAppSetting(appUid);
  }

  /** Launches an app by its native Symbian UID bit pattern. */
  public void launch(App app) {
    if (app == null) throw new IllegalArgumentException("app is required");
    launchUid(app.uid);
  }

  /**
   * The pinned Android launch path takes only UID3. Apparc owns the registered drive, DLL
   * runner, entry path and command line; the host must not derive an executable from a title,
   * install-directory name or AIF file. Keep the signed Java int's original 32-bit pattern.
   */
  public synchronized void launchUid(int uid) {
    requireInitialized();
    Emulator.launchApp(uid);
  }

  /** Returns present C:/D:/E:/Z: roots in this profile's guest filesystem. */
  public List<Drive> driveRoots() {
    ArrayList<Drive> result = new ArrayList<>();
    addDrive(result, 'c', driveRoot('c'), "C: Memória do telefone");
    addDrive(result, 'd', driveRoot('d'), "D: Memória RAM do telefone");
    addDrive(result, 'e', driveRoot('e'), "E: Cartão de memória");
    addDrive(result, 'z', driveRoot('z'), "Z: ROM do sistema");
    return Collections.unmodifiableList(result);
  }

  /** A native SIS completion and a pending N-Gage2 client import are distinct outcomes. */
  public static final class InstallResult {
    public final InstallPackagePolicy.Kind kind;
    public final String message;
    public final boolean requiresClientLaunch;
    public final int clientUid;

    private InstallResult(InstallPackagePolicy.Kind kind, String message, boolean requiresClientLaunch) {
      this.kind = kind;
      this.message = message;
      this.requiresClientLaunch = requiresClientLaunch;
      this.clientUid = requiresClientLaunch ? InstallPackagePolicy.NGAGE_INSTALLER_UID : 0;
    }
  }

  /** Legacy caller adapter; N-Gage2 results prompt the user to open Games manually. */
  public synchronized String install(File source) throws IOException {
    return installAuto(source, null).message;
  }

  public synchronized InstallResult installAuto(File source) throws IOException {
    return installAuto(source, null);
  }

  /**
   * Recognizes SIS/SISX, .n-gage and card ZIPs. Invoke on the serialized runtime worker,
   * with no guest session running, just like install(File). A pending .n-gage container is copied
   * to the shared E: inbox and survives temporary-plan cleanup; it never requests a client launch.
   */
  public synchronized InstallResult installAuto(File source, Progress progress) throws IOException {
    requireInitialized();
    try (InstallPackagePolicy.Plan plan = InstallPackagePolicy.prepare(source, root,
        (stage, done, total) -> progress(progress, stage, done, total))) {
      switch (plan.kind) {
        case SIS:
          progress(progress, "Instalar Symbian SIS/SISX", 0, 1);
          installSis(plan.payload);
          progress(progress, "Instalação do SIS/SISX concluída", 1, 1);
          return new InstallResult(plan.kind, "Instalação concluída com sucesso:" + source.getName(), false);
        case NGAGE_CARD:
          if (profile != Profile.NGAGE_QD)
            throw new IOException("Cartucho de 1ª geração do N-Gage reconhecido; mude para N-Gage QD antes de instalar, dados de jogo não gravados");
          progress(progress, "Instalar cartucho N-Gage QD", 0, 1);
          NgageCardInstaller.install(plan.payload, driveRoot('e'));
          installedAppsRefresh.installationAttempted();
          refreshInstalledAppsWhenIdle(true);
          progress(progress, "Instalação do cartucho N-Gage QD concluída", 1, 1);
          return new InstallResult(plan.kind, "Cartucho instalado no N-Gage QD:" + source.getName(), false);
        case NGAGE2:
          if (profile != Profile.NOKIA_5320)
            throw new IOException("O N-Gage2 requer firmware Nokia 5320 / S60v3; o QD executa cartuchos da 1ª geração, dados do jogo não importados");
          progress(progress, "Copiar pacote de instalação N-Gage2", 0, 1);
          InstallPackagePolicy.importNgage2(plan.payload, new File(root, "data/drives/e"));
          // The shared E: inbox is intentional. Copy only; the user opens Games manually so its
          // own auto-installer handles the pending container. Never launch/reset the guest here.
          progress(progress, "Pacote de instalação N-Gage2 copiado", 1, 1);
          return new InstallResult(plan.kind,
              "O pacote de instalação foi copiado para E:\\n-gage\\ compartilhado. Inicie manualmente a plataforma N-Gage para disparar a instalação automática; copiar não significa instalação concluída", false);
        default:
          throw new IOException("Não foi possível reconhecer o tipo de pacote de instalação");
      }
    } catch (LinkageError error) {
      throw new IOException("Falta a interface de instalação necessária no núcleo EKA atual:" + message(error), error);
    }
  }

  /**
   * Explicit manual-open adapter for old callers. It only returns the Games platform identity;
   * importing a container never calls this method or launches the platform/importer automatically.
   */
  public synchronized App continueNgage2Installation() throws IOException {
    requireInitialized();
    if (profile != Profile.NOKIA_5320) throw new IOException("Continue a instalação do N-Gage2 no Nokia 5320");
    if (pendingNgage2Packages().isEmpty()) throw new IOException("E:\\n-gage não possui arquivos .n-gage a serem instalados");
    return new App(InstallPackagePolicy.NGAGE_CLIENT_UID, "Plataforma de jogos N-Gage");
  }

  /** Durable pending import inventory; never interprets an imported file as an installed title. */
  public synchronized List<File> pendingNgage2Packages() throws IOException {
    requireInitialized();
    ArrayList<File> result = new ArrayList<>();
    if (profile != Profile.NOKIA_5320) return Collections.unmodifiableList(result);
    File[] roots = new File(root, "data/drives/e").listFiles();
    if (roots == null) throw new IOException("Não foi possível ler a unidade E: do N-Gage2");
    File directory = null;
    for (File candidate : roots) if (candidate.getName().equalsIgnoreCase("n-gage")) {
      if (directory != null || !candidate.isDirectory()) throw new IOException("Diretório de importação do N-Gage2 inválido ou com conflito de maiúsculas/minúsculas");
      directory = candidate;
    }
    if (directory == null) return Collections.unmodifiableList(result);
    File[] files = directory.listFiles();
    if (files == null) throw new IOException("Não foi possível ler o diretório de importação do N-Gage2");
    for (File file : files) if (file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".n-gage"))
      result.add(file);
    Collections.sort(result);
    return Collections.unmodifiableList(result);
  }

  private void installSis(File installFile) throws IOException {
    int code;
    try {
      code = Emulator.installApp(installFile.getAbsolutePath());
    } catch (RuntimeException e) {
      throw new IOException("Falha ao instalar SIS no EKA: " + message(e), e);
    } finally {
      // Native installers may have written some registration files even when they fail/cancel.
      installedAppsRefresh.installationAttempted();
    }
    if (code != 0) {
      String reason = code == 1 ? "Instalação cancelada" : code == 2 ? "Arquivo SIS inválido ou não suportado" : "Erro de instalação do EKA " + code;
      throw new IOException(reason + "（native result=" + code + "）");
    }
    Set<Long> observed = readObservedUids();
    File data = new File(root, "data");
    observed.addAll(collectRegistrationUids(data, 'c', false));
    observed.addAll(collectRegistrationUids(data, 'd', false));
    observed.addAll(collectRegistrationUids(data, 'e', false));
    writeObservedUids(observed);
  }

  private void requireInitialized() {
    if (!prepared || !Emulator.isInitialized())
      throw new IllegalStateException("EKA ainda não está pronto, chame prepare() primeiro e aguarde o sucesso");
    if (!Emulator.isFirmwareSelected(profile.firmwareCode))
      throw new IllegalStateException("Dispositivo atual do EKA foi alternado; descartando antigo " + profile.title + " Tarefas em execução");
  }

  private void installPresetIfNeeded(File transaction, Progress progress) throws IOException {
    File data = new File(root, "data");
    if (data.isDirectory() && new File(data, "devices.yml").isFile()) return;
    if (data.exists()) {
      throw new IOException("O eka/data existente está incompleto; para proteger os dados do usuário, o processo foi interrompido e não foi sobrescrito:" + data);
    }
    long available = new android.os.StatFs(root.getAbsolutePath()).getAvailableBytes();
    if (available < MIN_FIRST_RUN_BYTES) {
      throw new IOException(
          "A primeira instalação do Nokia 5320 requer pelo menos ~400 MB de espaço disponível; disponível atualmente: " + (available / (1024L * 1024L)) + " MB");
    }
    File staged = new File(transaction, "preset-data");
    ensureDirectory(staged);
    try (InputStream raw = openPreset();
        ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw))) {
      byte[] buffer = new byte[32768];
      ZipEntry entry;
      int entries = 0;
      long expanded = 0;
      while ((entry = zip.getNextEntry()) != null) {
        if (++entries > MAX_ARCHIVE_ENTRIES) throw new IOException("5320 Limite de quantidade de arquivos ZIP pré-instalados excedido");
        String name = validateZipEntry(entry.getName());
        if (!name.startsWith("data/")) throw new IOException("A predefinição contém um caminho de nível superior não permitido: " + name);
        File target = new File(staged, name);
        requireContained(staged, target);
        if (entry.isDirectory()) {
          ensureDirectory(target);
          zip.closeEntry();
          continue;
        }
        File parent = target.getParentFile();
        ensureDirectory(parent);
        long fileBytes = 0;
        try (FileOutputStream out = new FileOutputStream(target)) {
          int count;
          while ((count = zip.read(buffer)) != -1) {
            fileBytes += count;
            expanded += count;
            if (fileBytes > MAX_ENTRY_BYTES || expanded > MAX_ARCHIVE_BYTES)
              throw new IOException("5320 Limite de tamanho de descompactação de ZIP pré-instalado excedido");
            out.write(buffer, 0, count);
          }
          out.getFD().sync();
        }
        zip.closeEntry();
        if ((entries % 500) == 0)
          progress(progress, "Descompactar predefinições do Nokia 5320", entries, MAX_ARCHIVE_ENTRIES);
      }
    } catch (IOException e) {
      deleteOwnedTree(staged);
      throw new IOException("Não foi possível descompactar com segurança as predefinições do Nokia 5320:" + message(e), e);
    }
    File stagedData = new File(staged, "data");
    File devices = new File(stagedData, "devices.yml");
    File rom = new File(stagedData, "roms/rm-409/SYM.ROM");
    if (!devices.isFile()
        || !rom.isFile()
        || !new File(stagedData, "drives/z/rm-409").isDirectory()) {
      deleteOwnedTree(staged);
      throw new IOException("A pré-configuração do Nokia 5320 não possui o dispositivo RM-409, ROM ou unidade Z:");
    }
    if (data.exists()) {
      deleteOwnedTree(staged);
      throw new IOException("eka/data apareceu durante a descompactação; para proteger dados existentes, não foi substituído");
    }
    if (!stagedData.renameTo(data)) {
      deleteOwnedTree(staged);
      throw new IOException("Não foi possível publicar atomicamente o diretório de dados do Nokia 5320");
    }
    deleteOwnedTree(staged);
  }

  private InputStream openPreset() throws IOException {
    ArrayList<InputStream> parts = new ArrayList<>();
    try {
      for (int i = 0; i < 4; i++)
        parts.add(assets.open(ASSET_PRESET + String.format(Locale.ROOT, "%03d", i)));
      return new SequenceInputStream(Collections.enumeration(parts));
    } catch (IOException error) {
      for (InputStream part : parts)
        try {
          part.close();
        } catch (IOException ignored) {
        }
      throw error;
    }
  }

  private void stageAssets(String assetPath, File destination) throws IOException {
    String[] children = assets.list(assetPath);
    if (children == null || children.length == 0) {
      copyAssetIfMissing(assetPath, destination);
      return;
    }
    ensureDirectory(destination);
    for (String child : children) {
      if (child == null || child.isEmpty() || child.equals(".") || child.equals(".."))
        throw new IOException("Diretório de recursos do aplicativo contém caminho inválido:" + assetPath);
      stageAssets(assetPath + "/" + child, new File(destination, child));
    }
  }

  private void copyAssetIfMissing(String assetPath, File destination) throws IOException {
    if (destination.exists()) return;
    File parent = destination.getParentFile();
    ensureDirectory(parent);
    File temp = new File(parent, ".eka-asset-" + UUID.randomUUID().toString());
    try (InputStream in = new BufferedInputStream(assets.open(assetPath));
        FileOutputStream out = new FileOutputStream(temp)) {
      byte[] buffer = new byte[16384];
      int count;
      while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
      out.getFD().sync();
    } catch (IOException e) {
      temp.delete();
      throw new IOException("Falha ao copiar recursos EKA (" + assetPath + "）：" + message(e), e);
    }
    if (destination.exists()) {
      temp.delete();
      return;
    }
    if (!temp.renameTo(destination)) {
      temp.delete();
      if (!destination.isFile()) throw new IOException("Não foi possível instalar atomicamente recursos EKA:" + destination);
    }
  }

  private void writeDefaultConfigIfMissing() throws IOException {
    File config = new File(root, CONFIG_NAME);
    if (config.exists()) {
      if (!config.isFile() || config.length() == 0) throw new IOException("EKA config.yml existe, mas é inválido");
    } else {
      String text =
          "# Nokia N-Gage Ultra defaults; existing user configuration is preserved.\n"
              + "device: 0\n"
              + "data-storage: data\n"
              + "hide-system-apps: true\n"
              + "language: 31\n";
      writeAtomicIfMissing(config, text.getBytes(UTF8));
    }

    File marker = new File(root, CHINESE_LANGUAGE_MARKER);
    if (marker.exists()) {
      if (!marker.isFile()) throw new IOException("A marca de migração do idioma 中文 do EKA não é um arquivo: " + marker);
      return; // A saved user choice after the one-time migration is authoritative.
    }

    byte[] existing = readFile(config);
    byte[] migrated = withChineseSystemLanguage(existing);
    if (migrated != existing) writeAtomicReplace(config, migrated);
    writeAtomicIfMissing(marker, "zh-CN / Symbian language 31\n".getBytes(UTF8));
  }

  /**
   * Performs the one-time default-language migration while leaving every other config byte alone.
   * Existing explicit language values are changed only in the returned copy; callers must publish
   * the migration marker after that copy has been committed successfully.
   */
  static byte[] withChineseSystemLanguage(byte[] existing) throws IOException {
    if (existing == null) throw new IOException("EKA config.yml com conteúdo ausente");
    String text = new String(existing, UTF8);
    String[] lines = text.split("(?<=\\n)", -1);
    StringBuilder output = new StringBuilder(text.length() + 32);
    boolean foundLanguage = false;
    boolean changed = false;
    for (String line : lines) {
      int end = line.length();
      if (end > 0 && line.charAt(end - 1) == '\n') end--;
      if (end > 0 && line.charAt(end - 1) == '\r') end--;
      String body = line.substring(0, end);
      int start = body.startsWith("\ufeff") ? 1 : 0;
      if (start < body.length()
          && body.charAt(start) != '#'
          && !Character.isWhitespace(body.charAt(start))) {
        int colon = body.indexOf(':', start);
        if (colon > start && body.substring(start, colon).trim().equals("language")) {
          foundLanguage = true;
          String tail = body.substring(colon + 1);
          int commentAt = tail.indexOf('#');
          String valueAndWhitespace = commentAt < 0 ? tail : tail.substring(0, commentAt);
          int valueStart = 0;
          while (valueStart < valueAndWhitespace.length()
              && Character.isWhitespace(valueAndWhitespace.charAt(valueStart))) valueStart++;
          int valueEnd = valueAndWhitespace.length();
          while (valueEnd > valueStart
              && Character.isWhitespace(valueAndWhitespace.charAt(valueEnd - 1))) valueEnd--;
          String leading = valueAndWhitespace.substring(0, valueStart);
          String trailing = valueAndWhitespace.substring(valueEnd);
          String replacementLeading = leading.isEmpty() ? " " : leading;
          String comment =
              commentAt < 0 ? "" : (trailing.isEmpty() ? " " : "") + tail.substring(commentAt);
          String newLine =
              body.substring(0, colon + 1)
                  + replacementLeading
                  + "31"
                  + trailing
                  + comment
                  + line.substring(end);
          output.append(newLine);
          if (!newLine.equals(line)) changed = true;
          continue;
        }
      }
      output.append(line);
    }

    if (!foundLanguage) {
      if (text.length() > 0
          && text.charAt(text.length() - 1) != '\n'
          && text.charAt(text.length() - 1) != '\r') output.append('\n');
      output.append("language: 31\n");
      changed = true;
    }
    return changed ? output.toString().getBytes(UTF8) : existing;
  }

  private static byte[] readFile(File file) throws IOException {
    try (InputStream input = new BufferedInputStream(new FileInputStream(file));
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[8192];
      int count;
      while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
      return output.toByteArray();
    }
  }

  private void ensureDriveDirectories() throws IOException {
    for (String drive : new String[] {"c", "d", "e"}) {
      File dir = driveRoot(drive.charAt(0));
      if (!dir.exists() && !dir.mkdirs()) throw new IOException("Não foi possível criar diretório de unidade convidada:" + dir);
      if (!dir.isDirectory()) throw new IOException("Caminho do drive de visitante não é um diretório: " + dir);
    }
  }

  private void writeReadyMarker() throws IOException {
    File marker = new File(root, READY_NAME);
    byte[] bytes = ("eka-runtime-v1\n" + DEVICE_CODE + "\n").getBytes(UTF8);
    writeAtomicIfMissing(marker, bytes);
  }

  private void writeObservedUids(Set<Long> uids) throws IOException {
    ArrayList<Long> sorted = new ArrayList<>(uids);
    Collections.sort(sorted);
    StringBuilder text = new StringBuilder();
    for (Long uid : sorted) text.append(Long.toHexString(uid)).append('\n');
    writeAtomicReplace(new File(root, observedName()), text.toString().getBytes(UTF8));
  }

  private String observedName() {
    return profile == Profile.NOKIA_5320 ? OBSERVED_NAME : OBSERVED_NAME + "-" + profile.firmwareCode;
  }

  private Set<Long> readObservedUids() throws IOException {
    File file = new File(root, observedName());
    HashSet<Long> result = new HashSet<>();
    if (!file.isFile()) return result;
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(new FileInputStream(file), UTF8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        try {
          long uid = Long.parseLong(line.trim(), 16);
          if (uid >= 0 && uid <= 0xffffffffL) result.add(uid);
        } catch (NumberFormatException ignored) {
          // Ignore only malformed lines in our own append-safe cache, not native data.
        }
      }
    }
    return result;
  }

  private Set<Long> collectRegistrationUids(File data, char drive, boolean rom) throws IOException {
    File drivePath = driveRoot(rom ? 'z' : drive);
    File base = new File(drivePath, "private/10003a3f");
    HashSet<Long> result = new HashSet<>();
    collectRsc(new File(base, "apps"), result);
    collectRsc(new File(base, "import/apps"), result);
    if (profile == Profile.NGAGE_QD)
      collectLegacyRegistrations(NgageCardInstaller.appsDirectory(drivePath), result);
    return result;
  }

  /** Stable, bounded registration inventory; resources and game binaries are never content-hashed. */
  static List<String> qdRegistrationSnapshot(File... drives) throws IOException {
    ArrayList<String> result = new ArrayList<>();
    int count = 0;
    for (int drive = 0; drive < drives.length; drive++) {
      File apps = NgageCardInstaller.appsDirectory(drives[drive]);
      if (!apps.exists()) continue;
      if (!apps.isDirectory()) throw new IOException("O caminho de registro de apps QD não é um diretório");
      result.add(drive + ":" + apps.getPath());
      File[] directories = apps.listFiles();
      if (directories == null) throw new IOException("Não foi possível ler o diretório de registro de apps do QD");
      for (File directory : directories) {
        if (++count > MAX_ARCHIVE_ENTRIES) throw new IOException("O número de arquivos de registro de apps QD excede o limite");
        SafeStoragePaths.child(apps, directory);
        if (!directory.isDirectory()) continue;
        String key = drive + ":" + directory.getName();
        result.add(key + "/");
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Não foi possível ler o diretório de apps do QD");
        for (File file : files) {
          if (++count > MAX_ARCHIVE_ENTRIES) throw new IOException("O número de arquivos de registro de apps QD excede o limite");
          String name = file.getName().toLowerCase(Locale.ROOT);
          if (!(name.endsWith(".app") || name.endsWith(".aif") || name.endsWith(".rsc")
              || name.matches(".*\\.r[0-9a-z]{2,3}$"))) continue;
          SafeStoragePaths.child(apps, file);
          if (!file.isFile()) continue;
          String entry = key + "/" + file.getName() + ":" + file.length() + ":" + file.lastModified();
          if (name.endsWith(".aif")) {
            byte[] header = new byte[12];
            try (InputStream input = new FileInputStream(file)) {
              int offset = 0, n;
              while (offset < header.length && (n = input.read(header, offset, header.length - offset)) > 0)
                offset += n;
              entry += ":" + (offset == header.length ? legacyRegistrationUidFromHeader(header) : -1);
            }
          }
          result.add(entry);
        }
      }
    }
    Collections.sort(result);
    return result;
  }

  /** EKA1 discovers application UID3 through AIF headers in one directory per app. */
  private void collectLegacyRegistrations(File apps, Set<Long> target) throws IOException {
    if (!apps.exists()) return;
    File[] directories = apps.listFiles();
    if (directories == null) throw new IOException("Não foi possível ler o diretório de registro de apps do QD");
    for (File directory : directories) {
      SafeStoragePaths.child(apps, directory);
      if (!directory.isDirectory()) continue;
      File[] files = directory.listFiles();
      if (files == null) throw new IOException("Não foi possível ler o diretório de apps do QD");
      for (File file : files) {
        if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".aif")) continue;
        SafeStoragePaths.child(apps, file);
        byte[] header = new byte[12];
        try (InputStream input = new FileInputStream(file)) {
          int at = 0, n;
          while (at < header.length && (n = input.read(header, at, header.length - at)) > 0) at += n;
          if (at != header.length) continue;
        }
        long uid = legacyRegistrationUidFromHeader(header);
        if (uid > 0) target.add(uid);
      }
    }
  }

  static long legacyRegistrationUidFromHeader(byte[] header) {
    return NgageCardInstaller.legacyUid(header);
  }

  private void collectRsc(File directory, Set<Long> target) throws IOException {
    if (!directory.exists()) return;
    if (!directory.isDirectory()) throw new IOException("Caminho de registro do aplicativo não é um diretório:" + directory);
    File[] children = directory.listFiles();
    if (children == null) throw new IOException("Não foi possible ler o diretório de registro do aplicativo:" + directory);
    for (File file : children) {
      if (!file.isFile()) continue;
      String lower = file.getName().toLowerCase(Locale.ROOT);
      if (!(lower.endsWith(".rsc") || lower.matches(".*\\.r[0-9a-z]{2,3}$"))) continue;
      Long uid = registrationUid(file);
      if (uid != null && uid != 0) target.add(uid);
    }
  }

  /** Symbian E32 registration-resource header stores the 32-bit UID at byte offset 8. */
  private Long registrationUid(File file) throws IOException {
    byte[] header = new byte[12];
    try (InputStream in = new FileInputStream(file)) {
      int offset = 0;
      while (offset < header.length) {
        int n = in.read(header, offset, header.length - offset);
        if (n < 0) break;
        offset += n;
      }
      if (offset < header.length) return null;
    }
    long uid = registrationUidFromHeader(header);
    return uid < 0 ? null : uid;
  }

  private static void addDrive(List<Drive> output, char letter, File root, String label) {
    if (root.isDirectory()) output.add(new Drive(letter, root, label));
  }

  private static void writeAtomicIfMissing(File target, byte[] content) throws IOException {
    if (target.exists()) return;
    writeAtomicReplace(target, content);
  }

  private static void writeAtomicReplace(File target, byte[] content) throws IOException {
    File parent = target.getParentFile();
    ensureDirectory(parent);
    File temp = new File(parent, "." + target.getName() + ".tmp-" + UUID.randomUUID().toString());
    try (FileOutputStream out = new FileOutputStream(temp)) {
      out.write(content);
      out.getFD().sync();
    } catch (IOException e) {
      temp.delete();
      throw e;
    }
    if (!temp.renameTo(target)) {
      temp.delete();
      throw new IOException("Não foi possível enviar arquivos atomicamente:" + target);
    }
  }

  private static void ensureDirectory(File dir) throws IOException {
    if (dir == null) throw new IOException("O diretório de destino não tem diretório pai");
    if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory())
      throw new IOException("Não foi possível criar diretório:" + dir);
    if (!dir.isDirectory()) throw new IOException("O caminho não é um diretório: " + dir);
  }

  static long registrationUidFromHeader(byte[] header) {
    return SisPackageRegistry.registrationUidFromHeader(header);
  }

  static boolean hideRomRegistration(long uid, Set<Long> romUids, Set<Long> userUids) {
    return romUids.contains(uid) && !userUids.contains(uid);
  }

  static String validateZipEntry(String entry) throws IOException {
    if (entry == null || entry.isEmpty() || entry.indexOf('\0') >= 0)
      throw new IOException("O ZIP contém um caminho vazio");
    String normalized = entry.replace('\\', '/');
    if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*"))
      throw new IOException("O ZIP contém um caminho absoluto:" + entry);
    String[] pieces = normalized.split("/", -1);
    for (String piece : pieces)
      if (piece.equals("..") || piece.equals(".")) throw new IOException("O ZIP contém travessia de caminho:" + entry);
    return normalized;
  }

  private static void requireContained(File base, File target) throws IOException {
    String basePath = base.getCanonicalPath() + File.separator;
    String targetPath = target.getCanonicalPath();
    if (!targetPath.startsWith(basePath)) throw new IOException("Caminho do ZIP fora dos limites:" + target);
  }

  private static boolean deleteOwnedTree(File file) {
    if (file == null || !file.exists()) return true;
    if (file.isDirectory()) {
      File[] children = file.listFiles();
      if (children == null) return false;
      for (File child : children) if (!deleteOwnedTree(child)) return false;
    }
    return file.delete();
  }

  private static void progress(Progress progress, String stage, int done, int total) {
    if (progress != null) progress.onProgress(stage, done, total);
  }

  private static String message(Throwable error) {
    String value = error.getMessage();
    return value == null || value.trim().isEmpty() ? error.getClass().getSimpleName() : value;
  }
}

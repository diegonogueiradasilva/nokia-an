package com.nokia.ultra;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.telephony.SmsManager;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.*;

/** Device data and permissions; all application UI is supplied by the inner LCD. */
public final class DeviceServices {
  public interface Listener {
    void onChanged();

    void onNotice(String title, String message);
  }

  public static final class Row {
    public final String title, detail, key, photoUri;

    public Row(String t, String d, String k) {
      this(t, d, k, "");
    }

    public Row(String t, String d, String k, String photo) {
      title = t == null ? "" : t;
      detail = d == null ? "" : d;
      key = k == null ? "" : k;
      photoUri = photo == null ? "" : photo;
    }
  }

  private final Activity activity;
  private final Listener listener;
  private final ArrayList<BroadcastReceiver> receivers = new ArrayList<>();

  public DeviceServices(Activity a, Listener l) {
    activity = a;
    listener = l;
  }

  public boolean hasPermission(String p) {
    return activity.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
  }

  public void requestPermissions(String... permissions) {
    ArrayList<String> missing = new ArrayList<>();
    for (String p : permissions) if (!hasPermission(p)) missing.add(p);
    if (!missing.isEmpty()) activity.requestPermissions(missing.toArray(new String[0]), 41);
  }

  public void onPermissionsResult(int request, String[] p, int[] results) {
    boolean denied = false;
    for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) denied = true;
    if (!denied) listener.onChanged();
    else
      listener.onNotice(
          "Acesso não autorizado", "As funções correspondentes exigem permissões do sistema. A leitura/envio de SMS também pode sofrer restrições pelas políticas de permissão do Android; este aplicativo não fingirá envio ou leitura bem-sucedidos. Você pode continuar usando rascunhos locais e outras funções.");
  }

  public File defaultFilesDirectory() {
    File d = activity.getExternalFilesDir(null);
    return d == null ? activity.getFilesDir() : d;
  }

  public List<Row> files(File directory) {
    ArrayList<Row> rows = new ArrayList<>();
    File[] fs = directory.listFiles();
    if (fs == null) return rows;
    Arrays.sort(
        fs,
        (a, b) ->
            a.isDirectory() != b.isDirectory()
                ? (a.isDirectory() ? -1 : 1)
                : a.getName().compareToIgnoreCase(b.getName()));
    for (File f : fs) {
      if (rows.size() >= 1000) break;
      rows.add(
          new Row(f.getName(), f.isDirectory() ? "Pasta" : size(f.length()), f.getAbsolutePath()));
    }
    return rows;
  }

  /** DocumentsContract.isTreeUri is API 24; SAF trees themselves are supported on API 21+. */
  private static boolean isDocumentTree(Uri uri) {
    if (uri == null || !"content".equals(uri.getScheme())) return false;
    List<String> segments = uri.getPathSegments();
    return segments.size() >= 2 && "tree".equals(segments.get(0)) && !segments.get(1).isEmpty();
  }

  public List<Row> documentRoots() {
    ArrayList<Row> rows = new ArrayList<>();
    for (UriPermission p : activity.getContentResolver().getPersistedUriPermissions()) {
      if (!p.isReadPermission() || !isDocumentTree(p.getUri())) continue;
      String name = p.getUri().getLastPathSegment();
      try {
        androidx.documentfile.provider.DocumentFile root =
            androidx.documentfile.provider.DocumentFile.fromTreeUri(activity, p.getUri());
        if (root != null && root.getName() != null) name = root.getName();
      } catch (RuntimeException ignored) {
      }
      rows.add(
          new Row(
              name == null ? "Diretório autorizado" : name,
              (p.isWritePermission() ? "Permissão de leitura e escrita" : "Autorização somente leitura") + " · " + p.getUri().getAuthority(),
              p.getUri().toString()));
    }
    return rows;
  }

  public boolean revokeDirectoryGrant(String key) {
    Uri selected = Uri.parse(key);
    for (UriPermission grant : activity.getContentResolver().getPersistedUriPermissions()) {
      if (!grant.getUri().equals(selected) || !isDocumentTree(selected)) continue;
      int flags =
          (grant.isReadPermission() ? Intent.FLAG_GRANT_READ_URI_PERMISSION : 0)
              | (grant.isWritePermission() ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : 0);
      try {
        activity.getContentResolver().releasePersistableUriPermission(selected, flags);
        for (UriPermission remaining : activity.getContentResolver().getPersistedUriPermissions())
          if (remaining.getUri().equals(selected)) {
            listener.onNotice("Falha ao cancelar", "O sistema ainda retém a autorização deste diretório.");
            return false;
          }
        return true;
      } catch (SecurityException e) {
        listener.onNotice("Falha ao cancelar", "O sistema não permitiu revogar a autorização deste diretório.");
        return false;
      }
    }
    listener.onNotice("Autorização de diretório", "A permissão deste diretório não existe mais.");
    return true;
  }

  private boolean hasDirectoryGrant(Uri uri) {
    if (!isDocumentTree(uri)) return false;
    try {
      String tree = DocumentsContract.getTreeDocumentId(uri);
      for (UriPermission grant : activity.getContentResolver().getPersistedUriPermissions())
        if (grant.isReadPermission()
            && isDocumentTree(grant.getUri())
            && Objects.equals(uri.getAuthority(), grant.getUri().getAuthority())
            && tree.equals(DocumentsContract.getTreeDocumentId(grant.getUri()))) return true;
    } catch (IllegalArgumentException ignored) {
    }
    return false;
  }

  public void chooseDirectory() {
    Intent i =
        new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
    try {
      activity.startActivityForResult(i, 42);
    } catch (ActivityNotFoundException e) {
      listener.onNotice("Autorização de diretório", "Dispositivo não possui componente de autorização de diretório do sistema.");
    }
  }

  public void onActivityResult(int request, int result, Intent data) {
    if (request != 42 || result != Activity.RESULT_OK || data == null || data.getData() == null)
      return;
    try {
      int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
      if ((data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0)
        flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
      activity.getContentResolver().takePersistableUriPermission(data.getData(), flags);
      listener.onChanged();
    } catch (SecurityException e) {
      listener.onNotice("Falha no acesso", "Não foi possível salvar permissão do diretório. Selecione o diretório novamente.");
    }
  }

  public List<Row> documents(String key) {
    ArrayList<Row> rows = new ArrayList<>();
    Uri tree = Uri.parse(key);
    if (!hasDirectoryGrant(tree)) {
      listener.onNotice("Autorização de diretório cancelada", "Readicione o diretório de armazenamento em Arquivos.");
      return rows;
    }
    String id =
        DocumentsContract.isDocumentUri(activity, tree)
            ? DocumentsContract.getDocumentId(tree)
            : DocumentsContract.getTreeDocumentId(tree);
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
    try (Cursor c =
        activity
            .getContentResolver()
            .query(
                children,
                new String[] {
                  DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                  DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                  DocumentsContract.Document.COLUMN_MIME_TYPE,
                  DocumentsContract.Document.COLUMN_SIZE
                },
                null,
                null,
                null)) {
      if (c != null)
        while (c.moveToNext() && rows.size() < 1000)
          rows.add(
              new Row(
                  c.getString(1),
                  DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))
                      ? "Pasta"
                      : size(c.getLong(3)),
                  DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)).toString()));
    } catch (Exception e) {
      listener.onNotice("Falha no acesso", "O acesso a este diretório expirou ou o dispositivo recusou o acesso.");
    }
    Collections.sort(
        rows,
        (a, b) ->
            a.detail.equals("Pasta") != b.detail.equals("Pasta")
                ? (a.detail.equals("Pasta") ? -1 : 1)
                : a.title.compareToIgnoreCase(b.title));
    return rows;
  }

  public Uri uri(String key) {
    return key.startsWith("content:") ? Uri.parse(key) : Uri.fromFile(new File(key));
  }

  public InputStream open(String key) throws IOException {
    return key.startsWith("content:")
        ? activity.getContentResolver().openInputStream(Uri.parse(key))
        : new FileInputStream(key);
  }

  public String mime(String key) {
    if (key.startsWith("content:")) {
      try {
        String type = activity.getContentResolver().getType(Uri.parse(key));
        return type == null ? "application/octet-stream" : type;
      } catch (Exception e) {
        return "application/octet-stream";
      }
    }
    File f = new File(key);
    if (f.isDirectory()) return DocumentsContract.Document.MIME_TYPE_DIR;
    String ext = MimeTypeMap.getFileExtensionFromUrl(f.getName().replace(" ", "_"));
    String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.ROOT));
    return type == null ? "application/octet-stream" : type;
  }

  public List<Row> contacts(String query) {
    ArrayList<Row> rows = new ArrayList<>();
    if (!hasPermission(Manifest.permission.READ_CONTACTS)) return rows;
    try (Cursor c =
        activity
            .getContentResolver()
            .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[] {
                  ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                  ContactsContract.CommonDataKinds.Phone.NUMBER,
                  ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
                },
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")) {
      if (c != null)
        while (c.moveToNext() && rows.size() < 500) {
          String name = c.getString(0), number = c.getString(1);
          if (query.isEmpty()
              || (name != null && name.contains(query))
              || (number != null && number.contains(query)))
            rows.add(new Row(name == null ? number : name, number, number, c.getString(2)));
        }
    } catch (SecurityException e) {
      listener.onNotice("Contatos", "O Android não permitiu a leitura de contatos.");
    }
    return rows;
  }

  public void addContact(String name, String phone) {
    if (!hasPermission(Manifest.permission.WRITE_CONTACTS)) {
      requestPermissions(Manifest.permission.WRITE_CONTACTS);
      return;
    }
    try {
      ArrayList<ContentProviderOperation> ops = new ArrayList<>();
      ops.add(
          ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
              .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
              .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
              .build());
      ops.add(
          ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
              .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
              .withValue(
                  ContactsContract.Data.MIMETYPE,
                  ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
              .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
              .build());
      ops.add(
          ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
              .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
              .withValue(
                  ContactsContract.Data.MIMETYPE,
                  ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
              .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
              .withValue(
                  ContactsContract.CommonDataKinds.Phone.TYPE,
                  ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
              .build());
      activity.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
      listener.onNotice("Contatos", "Salvo.");
    } catch (Exception e) {
      listener.onNotice("Contatos", "Falha ao salvar:" + e.getMessage());
    }
  }

  public List<Row> smsThreads() {
    ArrayList<Row> rows = new ArrayList<>();
    if (!hasPermission(Manifest.permission.READ_SMS)) return rows;
    Set<String> seen = new HashSet<>();
    try (Cursor c =
        activity
            .getContentResolver()
            .query(
                Telephony.Sms.CONTENT_URI,
                new String[] {"address", "body", "date"},
                null,
                null,
                "date DESC")) {
      if (c != null)
        while (c.moveToNext() && rows.size() < 200) {
          String address = c.getString(0);
          if (address != null && seen.add(address))
            rows.add(new Row(address, c.getString(1), address));
        }
    } catch (Exception e) {
      listener.onNotice("Mensagens", "O Android recusou a leitura de SMS; rascunhos podem ser redigidos e salvos no dispositivo.");
    }
    return rows;
  }

  public List<Row> smsMessages(String address) {
    ArrayList<Row> rows = new ArrayList<>();
    if (!hasPermission(Manifest.permission.READ_SMS)) return rows;
    try (Cursor c =
        activity
            .getContentResolver()
            .query(
                Telephony.Sms.CONTENT_URI,
                new String[] {"body", "date", "type"},
                "address=?",
                new String[] {address},
                "date DESC")) {
      if (c != null)
        while (c.moveToNext() && rows.size() < 100)
          rows.add(
              new Row(
                  SmsStatus.label(c.getInt(2))
                      + " · "
                      + android.text.format.DateFormat.format("MM-dd HH:mm", c.getLong(1)),
                  c.getString(0),
                  ""));
    } catch (Exception e) {
      listener.onNotice("Falha na leitura", e.getMessage());
    }
    return rows;
  }

  /** type 1: inbox; type 2: sent; type 4: pending, failed, and queued messages. */
  public List<Row> smsFolder(int type) {
    if (type != 1 && type != 2 && type != 4)
      throw new IllegalArgumentException("Pasta de SMS não suportada:" + type);
    ArrayList<Row> rows = new ArrayList<>();
    if (!hasPermission(Manifest.permission.READ_SMS)) return rows;
    String selection = type == 4 ? "type IN (4,5,6)" : "type=?";
    String[] selectionArgs = type == 4 ? null : new String[] {Integer.toString(type)};
    try (Cursor c =
        activity
            .getContentResolver()
            .query(
                Telephony.Sms.CONTENT_URI,
                new String[] {"address", "body", "date", "type"},
                selection,
                selectionArgs,
                "date DESC")) {
      if (c != null)
        while (c.moveToNext() && rows.size() < 200) {
          String address = c.getString(0);
          rows.add(
              new Row(
                  (address == null || address.isEmpty() ? "Número desconhecido" : address)
                      + " · "
                      + SmsStatus.label(c.getInt(3))
                      + " · "
                      + android.text.format.DateFormat.format("MM-dd HH:mm", c.getLong(2)),
                  c.getString(1),
                  address == null ? "" : address));
        }
    } catch (Exception e) {
      listener.onNotice("Falha na leitura", e.getMessage());
    }
    return rows;
  }

  @SuppressWarnings("deprecation")
  public void sendSms(String address, String text) {
    if (address.trim().isEmpty() || text.trim().isEmpty()) {
      listener.onNotice("Mensagens", "Digite o número do destinatário e a mensagem.");
      return;
    }
    if (!hasPermission(Manifest.permission.SEND_SMS)) {
      requestPermissions(Manifest.permission.SEND_SMS);
      return;
    }
    try {
      SmsManager manager = SmsManager.getDefault();
      ArrayList<String> parts = manager.divideMessage(text);
      String action = activity.getPackageName() + ".SMS_SENT_" + System.nanoTime();
      BroadcastReceiver receiver =
          new BroadcastReceiver() {
            int received;
            boolean failed;

            public void onReceive(Context c, Intent i) {
              received++;
              failed |= getResultCode() != Activity.RESULT_OK;
              if (received >= parts.size()) {
                listener.onNotice(
                    failed ? "Falha ao enviar" : "SMS enviado",
                    failed ? "A operadora ou o sistema recusou o envio. Verifique o cartão SIM, permissões de SMS e saldo." : "Todas as partes do SMS foram entregues à operadora; isso não garante o recebimento do destinatário.");
                try {
                  activity.unregisterReceiver(this);
                } catch (Exception ignored) {
                }
                receivers.remove(this);
              }
            }
          };
      if (Build.VERSION.SDK_INT >= 33)
        activity.registerReceiver(
            receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
      else activity.registerReceiver(receiver, new IntentFilter(action));
      receivers.add(receiver);
      ArrayList<PendingIntent> intents = new ArrayList<>();
      for (int n = 0; n < parts.size(); n++)
        intents.add(
            PendingIntent.getBroadcast(
                activity,
                n,
                new Intent(action).setPackage(activity.getPackageName()),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
      manager.sendMultipartTextMessage(address, null, parts, intents, null);
      listener.onNotice("Enviando", "Solicitação de SMS enviada, aguardando resposta da operadora.");
    } catch (Exception e) {
      listener.onNotice("Falha ao enviar", "O dispositivo não suporta SMS ou o Android restringiu o envio:" + e.getMessage());
    }
  }

  /** Opens only another dialer; it never places a call or asks to become the default app. */
  public void openExternalDialer(String number) {
    if (number == null || number.trim().isEmpty()) {
      listener.onNotice("Discagem", "Digite o número de telefone.");
      return;
    }
    try {
      Intent dial = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number.trim(), null));
      ArrayList<Intent> targets = new ArrayList<>();
      Set<String> packages = new HashSet<>();
      for (android.content.pm.ResolveInfo resolved :
          activity
              .getPackageManager()
              .queryIntentActivities(dial, PackageManager.MATCH_DEFAULT_ONLY)) {
        android.content.pm.ActivityInfo info = resolved.activityInfo;
        if (info == null
            || !CallRouting.isExternalDialer(
                activity.getPackageName(),
                info.packageName,
                info.name,
                info.exported,
                info.enabled && (info.applicationInfo == null || info.applicationInfo.enabled)))
          continue;
        if (packages.add(info.packageName)) {
          targets.add(
              new Intent(dial).setComponent(new ComponentName(info.packageName, info.name)));
        }
      }
      if (targets.isEmpty()) {
        listener.onNotice("Telefone do celular", "Nenhum outro aplicativo de discagem encontrado. Você pode instalar/ativar o app Telefone do celular ou escolher chamadas no próprio Ultra.");
        return;
      }
      Intent chooser = Intent.createChooser(targets.remove(0), "Selecionar app de telefone (apenas preenche número)");
      if (!targets.isEmpty())
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, targets.toArray(new Intent[0]));
      activity.startActivity(chooser);
    } catch (ActivityNotFoundException | SecurityException e) {
      listener.onNotice("Telefone do celular", "O aplicativo de telefone selecionado não está disponível. Ative o aplicativo de telefone nas Configurações do Android e tente novamente.");
    }
  }

  public void call(String number) {
    if (number.trim().isEmpty()) {
      listener.onNotice("Discagem", "Digite o número de telefone.");
      return;
    }
    if (!hasPermission(Manifest.permission.CALL_PHONE)) {
      requestPermissions(Manifest.permission.CALL_PHONE);
      return;
    }
    try {
      android.telecom.TelecomManager telecom =
          (android.telecom.TelecomManager) activity.getSystemService(Context.TELECOM_SERVICE);
      if (!activity.getPackageName().equals(telecom.getDefaultDialerPackage())) {
        listener.onNotice("Chamada", "Solicite autorização de função na página de telefone padrão primeiro.");
        return;
      }
      telecom.placeCall(Uri.fromParts("tel", number, null), new Bundle());
    } catch (SecurityException e) {
      listener.onNotice("Chamada não autorizada", "O Android recusou ou revogou a permissão de chamadas, autorize novamente antes de confirmar a ligação.");
    } catch (Exception e) {
      listener.onNotice("Falha na chamada", "Não foi possível estabelecer a chamada:" + e.getMessage());
    }
  }

  public boolean createFolder(String parent, String name) {
    if (!validName(name)) return false;
    try {
      if (parent.startsWith("content:")) {
        Uri uri = Uri.parse(parent);
        if (!DocumentsContract.isDocumentUri(activity, uri))
          uri =
              DocumentsContract.buildDocumentUriUsingTree(
                  uri, DocumentsContract.getTreeDocumentId(uri));
        if (DocumentsContract.createDocument(
                activity.getContentResolver(), uri, DocumentsContract.Document.MIME_TYPE_DIR, name)
            == null) throw new IOException("O dispositivo não criou o diretório");
      } else if (!new File(parent, name).mkdir()) throw new IOException("O diretório já existe ou não é gravável");
      return true;
    } catch (Exception e) {
      listener.onNotice("Falha ao criar", e.getMessage());
      return false;
    }
  }

  public boolean rename(String key, String name) {
    if (!validName(name)) return false;
    try {
      if (key.startsWith("content:")) {
        if (DocumentsContract.renameDocument(activity.getContentResolver(), Uri.parse(key), name)
            == null) throw new IOException("O provedor do diretório recusou a renomeação");
      } else {
        File source = new File(key), target = new File(source.getParentFile(), name);
        if (target.exists() || !source.renameTo(target)) throw new IOException("O destino já existe ou não possui permissão de escrita");
      }
      return true;
    } catch (Exception e) {
      listener.onNotice("Falha ao renomear", e.getMessage());
      return false;
    }
  }

  public boolean delete(String key) {
    try {
      if (key.startsWith("content:")) {
        if (!DocumentsContract.deleteDocument(activity.getContentResolver(), Uri.parse(key)))
          throw new IOException("O provedor do diretório recusou a exclusão");
      } else if (!new File(key).delete()) throw new IOException("O diretório não está vazio ou não possui permissão de escrita; não será excluído recursivamente");
      return true;
    } catch (Exception e) {
      listener.onNotice("Falha ao excluir", e.getMessage());
      return false;
    }
  }

  private boolean validName(String name) {
    if (name.trim().isEmpty()
        || name.equals(".")
        || name.equals("..")
        || name.contains("/")
        || name.contains("\\")
        || name.indexOf(0) >= 0) {
      listener.onNotice("Erro de nome", "Digite um nome de arquivo normal, sem separadores de caminho.");
      return false;
    }
    return true;
  }

  public void close() {
    for (BroadcastReceiver receiver : new ArrayList<>(receivers))
      try {
        activity.unregisterReceiver(receiver);
      } catch (Exception ignored) {
      }
    receivers.clear();
  }

  static String size(long bytes) {
    if (bytes < 1024) return bytes + " B";
    if (bytes < 1048576) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
    return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
  }
}

package com.nokia.ultra;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Independent LCD-sized online music page. Host must play the returned Track's URI directly. */
public final class TtpodOnlinePage extends LinearLayout {
  public interface Host {
    void onPlay(MediaPlayerPanel.Track track);
    void onBack();
    void onUserOperation();
    default void onEditText(EditText field, Runnable onDone) {}
  }
  private final Host host;
  private final TtpodPreferences prefs;
  private final TtpodMusicApi api;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final Handler main=new Handler(Looper.getMainLooper());
  private final EditText query;
  private final TextView state;
  private final LinearLayout results;
  private final TextView sourceButton;
  private Future<?> pending;
  private int generation;
  private boolean closed;
  private String source;

  public TtpodOnlinePage(Context context, Host host) {
    super(context); this.host=host; prefs=new TtpodPreferences(context); api=new TtpodMusicApi(prefs); source=prefs.source();
    setOrientation(VERTICAL);setPadding(7,4,7,4);setBackgroundColor(0xff132735);
    addView(label("TTPod · Música online",18));
    LinearLayout search=new LinearLayout(context);
    query=new EditText(context);
    query.setSingleLine(true);
    query.setTextSize(TypedValue.COMPLEX_UNIT_PX,14);
    query.setHint("Música / Artista");
    query.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);
    query.setIncludeFontPadding(false);
    query.setMinHeight(0);
    query.setMinimumHeight(0);
    query.setPadding(6,2,6,2);
    query.setSelectAllOnFocus(false);
    TtpodSettings.styleInput(query);
    search.addView(query,new LinearLayout.LayoutParams(0,40,1));
    TextView button=button("Buscar",this::search);search.addView(button,new LinearLayout.LayoutParams(58,40));addView(search);
    state=label("Digite palavras-chave para buscar; troque a fonte de áudio ou tente novamente se o serviço estiver indisponível.",13);
    results=new LinearLayout(context);results.setOrientation(VERTICAL);
    sourceButton=button("Fonte de áudio: "+sourceLabel(),()->{source="kuwo".equals(source)?"meting":"kuwo";prefs.source(source);sourceButtonText();cancelPending();generation++;results.removeAllViews();state.setText("Fonte de áudio alterada, pesquise novamente");});
    addView(sourceButton,new LinearLayout.LayoutParams(-1,30));
    state.setMaxLines(3);addView(state);
    ScrollView scroll=new ScrollView(context);scroll.addView(results);addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    LinearLayout footer=new LinearLayout(context);footer.addView(button("Tentar novamente",this::search),new LinearLayout.LayoutParams(0,30,1));footer.addView(button("Configurações",()->showSettings()),new LinearLayout.LayoutParams(0,30,1));footer.addView(button("Voltar",host::onBack),new LinearLayout.LayoutParams(0,30,1));addView(footer);
  }
  private boolean settingsVisible;
  private void showSettings() {
    cancelPending();generation++; settingsVisible=true; results.removeAllViews();
    android.view.View settings=TtpodSettings.createView(getContext(), () -> { settingsVisible=false; results.removeAllViews(); state.setText("Pesquise uma música"); });
    EditText endpoint=settings.findViewWithTag("ttpod-source-endpoint");
    if(endpoint!=null)endpoint.setOnClickListener(v->host.onEditText(endpoint,()->{}));
    results.addView(settings);
  }
  public boolean dismissSettings() { if(!settingsVisible)return false;settingsVisible=false;results.removeAllViews();state.setText("Pesquise uma música");return true; }
  public EditText getQueryField() { return query; }
  public String getQueryText() { return query.getText().toString(); }
  /** Keep the visible editor and the searched value identical after host keyboard completion. */
  public void setQueryText(String value) {
    if(closed)return;
    query.setText(value==null?"":value);
    query.setSelection(query.length());
  }
  public void submitSearch() { if(!closed)search(); }
  private void sourceButtonText(){sourceButton.setText("Fonte de áudio: "+sourceLabel());}
  private String sourceLabel(){return "kuwo".equals(source)?"KuWo":"Agregação (NetEase Cloud→Kugou)";}
  private void search() {
    host.onUserOperation();String value=query.getText().toString().trim();if(value.isEmpty()){state.setText("Digite o nome da música ou artista");return;}
    settingsVisible=false;cancelPending();int token=++generation;String selected=source;state.setText("Pesquisando "+sourceLabel()+"…");results.removeAllViews();
    pending=worker.submit(()->{try{List<TtpodMusicApi.Song> songs=api.search(value,selected);main.post(()->{if(closed||token!=generation)return;state.setText(songs.isEmpty()?"Nenhuma música encontrada. A fonte de áudio pode estar indisponível; troque de fonte e tente novamente.":"Encontrado "+songs.size()+" faixas, toque na música p/ tocar");for(TtpodMusicApi.Song song:songs){TextView row=button(song.title+"\n"+song.artist,()->play(song));row.setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);row.setMaxLines(2);row.setPadding(8,3,8,3);results.addView(row,new LinearLayout.LayoutParams(-1,48));}});}catch(Exception error){main.post(()->{if(!closed&&token==generation)state.setText("Falha na busca:"+TtpodMusicApi.message(error)+". Pode tentar novamente ou mudar a fonte de áudio.");});}});
  }
  private void play(TtpodMusicApi.Song song) {
    host.onUserOperation();cancelPending();int token=++generation;state.setText("Analisando endereço de reprodução:"+song.title);
    pending=worker.submit(()->{try{MediaPlayerPanel.Track track=api.resolve(song);main.post(()->{if(!closed&&token==generation){state.setText("Endereço de áudio obtido");host.onPlay(track);}});}catch(Exception error){main.post(()->{if(!closed&&token==generation)state.setText("Falha na reprodução:"+TtpodMusicApi.message(error)+". Toque na música para tentar novamente ou mudar de fonte.");});}});
  }
  public boolean handleKey(String key){if("BACK".equals(key)||"ESC".equals(key)||"CLEAR".equals(key)){if(settingsVisible){settingsVisible=false;results.removeAllViews();state.setText("Pesquise uma música");}else host.onBack();return true;}if("MENU".equals(key)||"OPTIONS".equals(key)){showSettings();return true;}return false;}
  private void cancelPending(){if(pending!=null){pending.cancel(true);pending=null;}}
  public void destroy(){closed=true;generation++;cancelPending();worker.shutdownNow();main.removeCallbacksAndMessages(null);}
  private TextView label(String text,int size){TextView view=new TextView(getContext());view.setText(text);view.setTextColor(Color.WHITE);view.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);view.setIncludeFontPadding(false);view.setPadding(4,4,4,4);return view;}
  private TextView button(String text,Runnable action){TextView view=label(text,14);view.setGravity(Gravity.CENTER);view.setBackgroundColor(0xff234557);view.setFocusable(true);view.setOnClickListener(v->action.run());return view;}
}

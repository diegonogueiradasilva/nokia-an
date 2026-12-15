package com.nokia.ultra;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Embedded LCD page; no phone-sized dialog. Endpoint field tag is ttpod-source-endpoint. */
public final class TtpodSettings {
  private TtpodSettings() {}
  public static View createView(Context context,Runnable onClose) {
    TtpodPreferences prefs=new TtpodPreferences(context);
    LinearLayout body=new LinearLayout(context);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(8,6,8,6);body.setBackgroundColor(0xff183442);
    body.addView(text(context,"Configurações do TTPod",17));
    TextView font=text(context,"Tamanho da fonte da letra:"+prefs.fontSize()+" px (clique p/ alternar)",14);font.setOnClickListener(v->{prefs.fontSize(prefs.fontSize()>=20?12:prefs.fontSize()+2);font.setText("Tamanho da fonte da letra:"+prefs.fontSize()+" px (clique p/ alternar)");});body.addView(font);
    TextView display=text(context,"Exibição padrão: "+(prefs.showLyrics()?"Sincronizar letras":"Capa do álbum"),14);display.setOnClickListener(v->{prefs.showLyrics(!prefs.showLyrics());display.setText("Exibição padrão: "+(prefs.showLyrics()?"Sincronizar letras":"Capa do álbum"));});body.addView(display);
    body.addView(text(context,"Endereço do serviço Meting (NetEase / KuGou)",13));
    EditText endpoint=new EditText(context);endpoint.setTag("ttpod-source-endpoint");endpoint.setTextSize(TypedValue.COMPLEX_UNIT_PX,13);endpoint.setTextColor(Color.WHITE);endpoint.setSingleLine(false);styleInput(endpoint);endpoint.setText(prefs.endpoint());body.addView(endpoint);
    TextView status=text(context,"A fonte KuWo roda de forma independente; a disponibilidade varia conforme rede e direitos autorais.",12);body.addView(status);
    TextView save=text(context,"Salvar e voltar",14);save.setOnClickListener(v->{String url=endpoint.getText().toString().trim();try{java.net.URL parsed=new java.net.URL(url);if((!"https".equals(parsed.getProtocol())&&!"http".equals(parsed.getProtocol()))||parsed.getHost().isEmpty()||parsed.getUserInfo()!=null)throw new Exception();prefs.endpoint(url);onClose.run();}catch(Exception error){status.setText("Digite um endereço de serviço HTTP/HTTPS válido (sem credenciais de login)");}});body.addView(save);
    TextView back=text(context,"Voltar (sem salvar endereço)",14);back.setOnClickListener(v->onClose.run());body.addView(back);
    for (TextView control : new TextView[]{font, display, save, back}) {
      control.setFocusable(true); control.setFocusableInTouchMode(true);
      control.setOnFocusChangeListener((v,focused)->v.setBackgroundColor(focused?0xff315e72:Color.TRANSPARENT));
    }
    ScrollView scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.addView(body);font.requestFocus();return scroll;
  }
  /** A self-contained light editing surface stays readable in either host theme. */
  static void styleInput(EditText edit) {
    edit.setTextColor(0xff102a3a);
    edit.setHintTextColor(0xff466578);
    edit.setHighlightColor(0xffa8c9e8);
    edit.setBackgroundTintList(null);
    android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
    background.setColor(0xfff4fbff);
    background.setStroke(1, 0xff6d8b9c);
    edit.setBackground(background);
    if (android.os.Build.VERSION.SDK_INT >= 29) {
      android.graphics.drawable.GradientDrawable cursor = new android.graphics.drawable.GradientDrawable();
      cursor.setColor(0xff123d60);
      cursor.setSize(2, 32);
      edit.setTextCursorDrawable(cursor);
    }
  }
  public static boolean handleKey(View root, String key) {
    java.util.ArrayList<View> controls = new java.util.ArrayList<>();
    for(View view:root.getFocusables(View.FOCUS_FORWARD)) if(view.isEnabled() && view.getVisibility()==View.VISIBLE && (view.isClickable() || view instanceof EditText)) controls.add(view);
    if(controls.isEmpty())return false;
    View focused=root.findFocus();int current=controls.indexOf(focused);
    if("OK".equals(key)||"ENTER".equals(key)||"DPAD_CENTER".equals(key)||"5".equals(key)) { controls.get(Math.max(0,current)).performClick();return true; }
    int direction=("UP".equals(key)||"DPAD_UP".equals(key)||"LEFT".equals(key)||"DPAD_LEFT".equals(key))?-1:("DOWN".equals(key)||"DPAD_DOWN".equals(key)||"RIGHT".equals(key)||"DPAD_RIGHT".equals(key))?1:0;
    if(direction==0)return false;
    int next=current<0?0:(current+direction+controls.size())%controls.size();View target=controls.get(next);target.requestFocus();target.requestRectangleOnScreen(new android.graphics.Rect(0,0,target.getWidth(),target.getHeight()));return true;
  }
  private static TextView text(Context context,String value,int size){TextView text=new TextView(context);text.setText(value);text.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);text.setTextColor(Color.WHITE);text.setIncludeFontPadding(false);text.setPadding(5,9,5,9);return text;}
}

package com.monappli.montage;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.transformer.*;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.RgbMatrix;
import androidx.media3.effect.MatrixTransformation;
import androidx.media3.effect.SpeedChangeEffect;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.Effect;
import androidx.media3.effect.TextOverlay;
import androidx.media3.effect.OverlaySettings;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.BackgroundColorSpan;
import com.google.common.collect.ImmutableList;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private LinearLayout page;
    private VideoView video;
    private EditText debut, fin, titre;
    private CheckBox muet;
    private Spinner theme, duree;
    private TextView status, position;
    private SeekBar seek;
    private boolean dragging;
    private boolean previewSelection;
    private int inMs, outMs;
    private RangeView range;
    private final ArrayList<Uri> clips=new ArrayList<>();
    private final ArrayList<Integer> clipStarts=new ArrayList<>();
    private final ArrayList<Integer> clipEnds=new ArrayList<>();
    private final ArrayList<Integer> clipDurations=new ArrayList<>();
    private ArrayAdapter<String> clipAdapter;
    private ListView clipList;
    private int selectedClip=-1;
    private ProjectTimeline projectTimeline;
    private class ProjectTimeline extends View {
        private final android.graphics.Paint p=new android.graphics.Paint(1);
        ProjectTimeline(){super(MainActivity.this);setContentDescription("Vue de la piste vidéo du projet");}
        private long length(int i){int end=clipEnds.get(i),start=clipStarts.get(i);return Math.max(1,(end>start?end:Math.max(1,clipDurations.get(i)))-start);}
        @Override protected void onDraw(android.graphics.Canvas c){
            float w=getWidth(),h=getHeight();p.setColor(0xff202838);c.drawRoundRect(0,0,w,h,dp(8),dp(8),p);
            if(clips.isEmpty()){p.setColor(0xffaab4c8);p.setTextSize(dp(13));c.drawText("Aucun clip",dp(8),h/2,p);return;}
            long total=0;for(int i=0;i<clips.size();i++)total+=length(i);
            float x=0;for(int i=0;i<clips.size();i++){
                float right=i==clips.size()-1?w:x+w*length(i)/(float)total;
                p.setColor(i==selectedClip?0xff56c9ff:0xff426487);c.drawRect(x+1,dp(5),Math.max(x+1,right-1),h-dp(5),p);
                if(right-x>dp(18)){p.setColor(0xffffffff);p.setTextSize(dp(13));c.drawText(""+(i+1),x+dp(4),h/2+dp(4),p);}x=right;
            }
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            if(busy||clips.isEmpty())return false;
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP){
                long total=0;for(int i=0;i<clips.size();i++)total+=length(i);
                float x=0;for(int i=0;i<clips.size();i++){x+=getWidth()*length(i)/(float)total;if(e.getX()<=x||i==clips.size()-1){selectClip(i);break;}}
                performClick();
            }return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
    private class RangeView extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(1);
        RangeView(){super(MainActivity.this);setContentDescription("Plage de montage sélectionnée : glisser les repères de début et de fin");}
        private int active;
        private void move(float x){
            if(duration<=0||getWidth()<=0)return;
            int p=Math.round(Math.max(0f,Math.min(1f,x/getWidth()))*duration);
            if(active==1)inMs=Math.max(0,Math.min(p,outMs-1));
            if(active==2)outMs=Math.min(duration,Math.max(p,inMs+1));
            updateMarks();
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            if(duration<=0||busy||getWidth()<=0)return false;
            float x=e.getX(),a=getWidth()*inMs/(float)duration,b=getWidth()*outMs/(float)duration;
            switch(e.getActionMasked()){
                case android.view.MotionEvent.ACTION_DOWN:
                    active=Math.abs(x-a)<=Math.abs(x-b)?1:2;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    move(x);return true;
                case android.view.MotionEvent.ACTION_MOVE: move(x);return true;
                case android.view.MotionEvent.ACTION_UP:
                    move(x);
                case android.view.MotionEvent.ACTION_CANCEL:
                    active=0;getParent().requestDisallowInterceptTouchEvent(false);return true;
                default:return true;
            }
        }
        @Override protected void onDraw(android.graphics.Canvas canvas){
            float w=getWidth(),h=getHeight(),y=h/2f;
            paint.setColor(0xff394052);canvas.drawRoundRect(0,y-dp(4),w,y+dp(4),dp(4),dp(4),paint);
            if(duration<=0)return;
            float a=w*Math.max(0,Math.min(1,inMs/(float)duration)),b=w*Math.max(0,Math.min(1,outMs/(float)duration));
            paint.setColor(0xff56c9ff);canvas.drawRoundRect(a,y-dp(4),b,y+dp(4),dp(4),dp(4),paint);
            canvas.drawCircle(a,y,dp(6),paint);canvas.drawCircle(b,y,dp(6),paint);
        }
    }
    private SceneView scene;
    private Uri source;
    private Uri audioSource;
    private AudioTimeline audioTimeline;
    private class AudioTimeline extends View {
        private final android.graphics.Paint p=new android.graphics.Paint(1);
        AudioTimeline(){super(MainActivity.this);setContentDescription("Piste audio indépendante");}
        @Override protected void onDraw(android.graphics.Canvas c){float w=getWidth(),h=getHeight();p.setColor(0xff202838);c.drawRoundRect(0,0,w,h,dp(6),dp(6),p);if(audioSource==null)return;p.setColor(0xff478f72);c.drawRoundRect(0,dp(3),w,h-dp(3),dp(6),dp(6),p);p.setColor(0xffffffff);p.setTextSize(dp(13));c.drawText("Audio ajouté — départ à 0 s",dp(8),h/2+dp(4),p);}
    }
    private TextView audioLabel;
    private EditText titleOverlay;
    private TextView titlePreview;
    private Spinner titleColor, titleSize, titlePosition;
    private EditText titleStart, titleLength;
    private Spinner titleAnimation, transitionType;
    private EditText transitionDuration;
    private Spinner filterPreset, visualAnimation, playbackSpeed;
    private SeekBar brightness, contrast, saturation;
    private EditText titleFade;
    private final int[] titleColors={Color.WHITE,Color.YELLOW,Color.CYAN,Color.RED,Color.BLACK};
    private final float[] titleSizes={0.8f,1.2f,1.6f,2.0f};
    private File resultat;
    private Transformer transformer;
    private boolean busy;
    private int duration;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String s){TextView t=new TextView(this);t.setText(s);t.setTextColor(Color.WHITE);t.setTextSize(18);page.addView(t);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);page.addView(b);return b;}
    private EditText field(String hint){EditText e=new EditText(this);e.setHint(hint);e.setTextColor(Color.WHITE);page.addView(e);return e;}
    private Spinner spinner(String[] values){Spinner s=new Spinner(this);s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,values));page.addView(s);return s;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff101421);
        page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(16),dp(16),dp(16),dp(16));scroll.addView(page);setContentView(scroll);
        label("ELIX Studio — prototype 0.24");
        label("Montage vidéo");
        button("Importer une ou plusieurs vidéos").setOnClickListener(v->{if(busy)return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("video/*");i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,1);});
        label("Timeline — piste vidéo");
        projectTimeline=new ProjectTimeline();page.addView(projectTimeline,new LinearLayout.LayoutParams(-1,dp(52)));
        label("Clips du projet — touche un clip pour le prévisualiser");
        clipList=new ListView(this);clipAdapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_activated_1,new ArrayList<>());clipList.setAdapter(clipAdapter);page.addView(clipList,new LinearLayout.LayoutParams(-1,dp(120)));
        clipList.setOnItemClickListener((parent,view,index,id)->selectClip(index));
        button("Monter le clip sélectionné").setOnClickListener(v->moveClip(-1));
        button("Descendre le clip sélectionné").setOnClickListener(v->moveClip(1));
        button("Retirer le clip sélectionné").setOnClickListener(v->removeSelectedClip());
        video=new VideoView(this);page.addView(video,new LinearLayout.LayoutParams(-1,dp(200)));
        debut=field("Début en secondes");debut.setInputType(2);debut.setText("0");
        fin=field("Fin en secondes");fin.setInputType(2);
        position=label("Position : 0 s");
        seek=new SeekBar(this);page.addView(seek);
        range=new RangeView();page.addView(range,new LinearLayout.LayoutParams(-1,dp(28)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){dragging=true;previewSelection=false;}
            public void onStopTrackingTouch(SeekBar s){video.seekTo(s.getProgress());dragging=false;}
            public void onProgressChanged(SeekBar s,int p,boolean user){if(user)position.setText("Position : "+(p/1000)+" s");}
        });
        video.setOnPreparedListener(p->{duration=p.getDuration();if(selectedClip>=0&&selectedClip<clips.size()){clipDurations.set(selectedClip,duration);inMs=Math.max(0,Math.min(clipStarts.get(selectedClip),duration));int savedEnd=clipEnds.get(selectedClip);outMs=savedEnd>inMs?Math.min(savedEnd,duration):duration;}else{inMs=0;outMs=duration;}debut.setText(""+(inMs/1000));fin.setText(""+((outMs+999)/1000));seek.setMax(Math.max(1,duration));range.invalidate();if(projectTimeline!=null)projectTimeline.invalidate();});
        video.setOnErrorListener((p,what,extra)->{status.setText("Lecture impossible pour ce format vidéo.");return true;});
        seek.post(new Runnable(){public void run(){if(isFinishing()||isDestroyed())return;if(!dragging&&duration>0){int p=video.getCurrentPosition();if(previewSelection&&p>=outMs){previewSelection=false;video.pause();video.seekTo(outMs);p=outMs;}seek.setProgress(p);position.setText("Position : "+(p/1000)+" / "+((duration+999)/1000)+" s");}seek.postDelayed(this,500);}});
        button("Marquer le début ici").setOnClickListener(v->{if(duration>0){inMs=video.getCurrentPosition();if(inMs>=outMs)outMs=duration;updateMarks();}});
        button("Marquer la fin ici").setOnClickListener(v->{if(duration>0){int p=video.getCurrentPosition();if(p>inMs){outMs=p;updateMarks();}else status.setText("La fin doit suivre le début.");}});
        button("Réinitialiser les repères").setOnClickListener(v->{if(duration>0){inMs=0;outMs=duration;updateMarks();}});
        button("Aperçu de la sélection").setOnClickListener(v->{if(duration<=0||busy||outMs<=inMs)return;previewSelection=true;video.seekTo(inMs);video.start();status.setText("Aperçu de la sélection en cours.");});
        button("Reculer de 0,1 seconde").setOnClickListener(v->seekBy(-100));
        button("Avancer de 0,1 seconde").setOnClickListener(v->seekBy(100));
        button("Reculer de 1 seconde").setOnClickListener(v->seekBy(-1000));
        button("Avancer de 1 seconde").setOnClickListener(v->seekBy(1000));
        button("Lecture / pause").setOnClickListener(v->{previewSelection=false;if(video.isPlaying())video.pause();else if(duration>0)video.start();});
        muet=new CheckBox(this);muet.setText("Retirer le son");muet.setTextColor(Color.WHITE);page.addView(muet);
        label("Piste audio indépendante");
        audioLabel=label("Aucun fichier audio");
        audioTimeline=new AudioTimeline();page.addView(audioTimeline,new LinearLayout.LayoutParams(-1,dp(38)));
        button("Importer une piste audio").setOnClickListener(v->{if(busy)return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("audio/*");startActivityForResult(i,3);});
        button("Retirer la piste audio").setOnClickListener(v->{if(busy)return;audioSource=null;audioLabel.setText("Aucun fichier audio");if(projectTimeline!=null)projectTimeline.invalidate();if(audioTimeline!=null)audioTimeline.invalidate();});
        label("Piste de titres — réglages par clip");
        titleOverlay=field("Saisir le titre à afficher");
        titleOverlay.setSingleLine(true);
        titleColor=spinner(new String[]{"Blanc","Jaune","Cyan","Rouge","Noir"});
        titleSize=spinner(new String[]{"Petit","Normal","Grand","Très grand"});titleSize.setSelection(1);
        titlePosition=spinner(new String[]{"Centre","Haut","Bas","Haut gauche","Haut droite","Bas gauche","Bas droite"});
        titleStart=field("Début du titre en secondes");titleStart.setInputType(2);titleStart.setText("0");
        titleLength=field("Durée en secondes (0 = tout le clip)");titleLength.setInputType(2);titleLength.setText("0");
        titleAnimation=spinner(new String[]{"Aucune animation","Fondu entrant","Fondu sortant","Fondu entrant et sortant"});
        titleFade=field("Durée du fondu en millisecondes");titleFade.setInputType(2);titleFade.setText("500");
        titlePreview=label("Aucun titre");
        button("Aperçu du titre").setOnClickListener(v->{String t=titleOverlay.getText().toString().trim();titlePreview.setText(t.isEmpty()?"Aucun titre":t);titlePreview.setTextColor(titleColors[titleColor.getSelectedItemPosition()]);titlePreview.setTextSize(18*titleSizes[titleSize.getSelectedItemPosition()]);titlePreview.setBackgroundColor(0xff333333);int pos=titlePosition.getSelectedItemPosition();titlePreview.setGravity((pos==1||pos==3||pos==4?android.view.Gravity.TOP:pos>=2?android.view.Gravity.BOTTOM:android.view.Gravity.CENTER_VERTICAL)|(pos==3||pos==5?android.view.Gravity.LEFT:pos==4||pos==6?android.view.Gravity.RIGHT:android.view.Gravity.CENTER_HORIZONTAL));});
        button("Retirer le titre").setOnClickListener(v->{if(busy)return;titleOverlay.setText("");titlePreview.setText("Aucun titre");});
        label("Filtres vidéo — tout le montage");
        filterPreset=spinner(new String[]{"Original","Cinéma","Noir et blanc","Couleurs vives","Chaud"});
        label("Luminosité");brightness=new SeekBar(this);brightness.setMax(200);brightness.setProgress(100);page.addView(brightness);
        label("Contraste");contrast=new SeekBar(this);contrast.setMax(200);contrast.setProgress(100);page.addView(contrast);
        label("Saturation");saturation=new SeekBar(this);saturation.setMax(200);saturation.setProgress(100);page.addView(saturation);
        filterPreset.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int n,long id){
                int[] b={100,95,100,105,108}, c={100,120,115,110,105}, a={100,85,0,140,115};
                brightness.setProgress(b[n]);contrast.setProgress(c[n]);saturation.setProgress(a[n]);
            }
        });
        label("Vitesse vidéo et audio — par clip");
        playbackSpeed=spinner(new String[]{"0,5× — ralenti","0,75× — lent","1× — normal","1,25× — rapide","1,5× — accéléré","2× — très rapide"});
        playbackSpeed.setSelection(2);
        label("Animation visuelle — par clip");
        visualAnimation=spinner(new String[]{"Aucune","Zoom avant","Zoom arrière","Zoom aller-retour"});
        label("Transitions vidéo");
        transitionType=spinner(new String[]{"Coupe directe","Fondu au noir entre les clips","Zoom vers le noir","Glissement horizontal"});
        transitionDuration=field("Durée du fondu en millisecondes");transitionDuration.setInputType(2);transitionDuration.setText("500");
        button("Exporter le montage").setOnClickListener(v->couper());
        label("Monde animé — paysages procéduraux");
        theme=spinner(new String[]{"Prairie","Coucher de soleil","Nuit"});
        titre=field("Titre du paysage");
        duree=spinner(new String[]{"3 secondes","5 secondes","10 secondes"});duree.setSelection(1);
        scene=new SceneView(this);scene.setVisibility(View.GONE);page.addView(scene,new LinearLayout.LayoutParams(-1,dp(200)));
        button("Aperçu du paysage").setOnClickListener(v->{scene.setThemeIndex(theme.getSelectedItemPosition());scene.setCaption(titre.getText().toString());scene.setVisibility(View.VISIBLE);});
        button("Exporter le paysage MP4").setOnClickListener(v->exportScene());
        status=label("Prototype local, sans modèle vidéo entraîné.");
    }
    private void refreshClipList(){
        if(projectTimeline!=null)projectTimeline.invalidate();if(clipAdapter==null)return;clipAdapter.clear();for(int i=0;i<clips.size();i++){String name=clips.get(i).getLastPathSegment();String trim=clipEnds.get(i)>clipStarts.get(i)?"  ["+(clipStarts.get(i)/1000)+"–"+((clipEnds.get(i)+999)/1000)+" s]":"  [clip entier]";clipAdapter.add((i+1)+". "+(name==null?"Vidéo":name)+trim+(i==selectedClip?"  • sélectionné":""));}clipAdapter.notifyDataSetChanged();
    }
    private void selectClip(int index){
        if(index<0||index>=clips.size()||busy)return;saveCurrentClipRange();selectedClip=index;source=clips.get(index);previewSelection=false;duration=0;inMs=clipStarts.get(index);outMs=clipEnds.get(index);range.invalidate();seek.setProgress(0);debut.setText(""+(inMs/1000));fin.setText(outMs>0?""+((outMs+999)/1000):"");refreshClipList();video.setVideoURI(source);video.start();status.setText("Clip "+(index+1)+" sélectionné : règle ses points de début et de fin.");
    }
    private void saveCurrentClipRange(){if(selectedClip>=0&&selectedClip<clips.size()&&duration>0){clipStarts.set(selectedClip,inMs);clipEnds.set(selectedClip,outMs);clipDurations.set(selectedClip,duration);}}
    private void moveClip(int delta){
        saveCurrentClipRange();int target=selectedClip+delta;if(selectedClip<0||target<0||target>=clips.size()||busy)return;Uri u=clips.remove(selectedClip);clips.add(target,u);int a=clipStarts.remove(selectedClip),b=clipEnds.remove(selectedClip),d=clipDurations.remove(selectedClip);clipStarts.add(target,a);clipEnds.add(target,b);clipDurations.add(target,d);selectedClip=target;refreshClipList();clipList.setItemChecked(target,true);status.setText("Ordre des clips modifié.");
    }
    private void removeSelectedClip(){
        saveCurrentClipRange();if(selectedClip<0||selectedClip>=clips.size()||busy)return;clips.remove(selectedClip);clipStarts.remove(selectedClip);clipEnds.remove(selectedClip);clipDurations.remove(selectedClip);selectedClip=-1;source=null;duration=0;inMs=0;outMs=0;video.stopPlayback();range.invalidate();seek.setProgress(0);debut.setText("0");fin.setText("");refreshClipList();if(!clips.isEmpty())selectClip(Math.min(clips.size()-1,0));else status.setText("Liste des clips vide.");
    }
    private void applyTextTrimToSelectedClip(){if(selectedClip<0||duration<=0)return;long start=Long.parseLong(debut.getText().toString())*1000L;long end=Long.parseLong(fin.getText().toString())*1000L;if(start<0||end<=start||start>=duration)throw new IllegalArgumentException("Repères invalides pour le clip sélectionné");inMs=(int)Math.min(start,duration);outMs=(int)Math.min(end,duration);if(outMs<=inMs)throw new IllegalArgumentException("La fin doit suivre le début.");}
    private int readDuration(Uri uri)throws IOException{MediaMetadataRetriever retriever=new MediaMetadataRetriever();try{retriever.setDataSource(this,uri);String value=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);if(value==null)throw new IOException("Durée inconnue");return Integer.parseInt(value);}catch(RuntimeException e){throw new IOException("Impossible de lire la durée du clip",e);}finally{try{retriever.release();}catch(RuntimeException ignored){}}}
    private Effects titleEffects(){
        String text=titleOverlay.getText().toString().trim();
        if(text.isEmpty())return new Effects(java.util.Collections.emptyList(),java.util.Collections.emptyList());
        SpannableString styled=new SpannableString(text);
        styled.setSpan(new ForegroundColorSpan(titleColors[titleColor.getSelectedItemPosition()]),0,text.length(),0);
        styled.setSpan(new BackgroundColorSpan(0x99000000),0,text.length(),0);
        styled.setSpan(new RelativeSizeSpan(titleSizes[titleSize.getSelectedItemPosition()]),0,text.length(),0);
        int pos=titlePosition.getSelectedItemPosition();
        float x=pos==3||pos==5?-0.8f:pos==4||pos==6?0.8f:0f;
        float y=pos==1||pos==3||pos==4?0.8f:pos==2||pos==5||pos==6?-0.8f:0f;
        OverlaySettings settings=new OverlaySettings.Builder().setOverlayFrameAnchor(0f,0f).setBackgroundFrameAnchor(x,y).build();
        long startMs, lengthMs;
        try {
            startMs=Long.parseLong(titleStart.getText().toString().trim())*1000L;
            lengthMs=Long.parseLong(titleLength.getText().toString().trim())*1000L;
        } catch (NumberFormatException e) {throw new IllegalArgumentException("Durée du titre invalide");}
        if(startMs<0||lengthMs<0||startMs>Integer.MAX_VALUE||lengthMs>Integer.MAX_VALUE)throw new IllegalArgumentException("Temps du titre invalide");
        final long startUs=startMs*1000L, lengthUs=lengthMs*1000L;
        final int animation=titleAnimation.getSelectedItemPosition();
        final long fadeUs;
        try {
            long ms=Long.parseLong(titleFade.getText().toString().trim());
            if(ms<0||ms>60000)throw new IllegalArgumentException("Fondu : 0 à 60000 ms");
            fadeUs=ms*1000L;
        } catch(NumberFormatException e){throw new IllegalArgumentException("Durée du fondu invalide");}
        if(animation>=2&&lengthUs==0)throw new IllegalArgumentException("Un fondu sortant nécessite une durée de titre supérieure à 0.");
        TextOverlay overlay=new TextOverlay(){
            @Override public SpannableString getText(long presentationTimeUs){return styled;}
            @Override public OverlaySettings getOverlaySettings(long presentationTimeUs){
                long elapsed=presentationTimeUs-startUs;
                float alpha=elapsed<0||(lengthUs>0&&elapsed>=lengthUs)?0f:1f;
                if(alpha>0&&fadeUs>0){
                    if(animation==1||animation==3)alpha=Math.min(alpha,elapsed/(float)fadeUs);
                    if((animation==2||animation==3)&&lengthUs>0)alpha=Math.min(alpha,(lengthUs-elapsed)/(float)fadeUs);
                }
                return new OverlaySettings.Builder().setOverlayFrameAnchor(0f,0f).setBackgroundFrameAnchor(x,y).setAlphaScale(Math.max(0f,alpha)).build();
            }
        };
        return new Effects(java.util.Collections.emptyList(),java.util.Collections.singletonList(new OverlayEffect(ImmutableList.of(overlay))));
    }
    // Keep video timestamps and audio playback speed synchronized.
    private Effects withPlaybackSpeed(Effects base){
        int choice=playbackSpeed.getSelectedItemPosition();
        final float[] speeds={0.5f,0.75f,1f,1.25f,1.5f,2f};
        final float speed=speeds[choice];
        if(speed==1f)return base;
        List<Effect> videoEffects=new ArrayList<>();
        videoEffects.add(new SpeedChangeEffect(speed));
        videoEffects.addAll(base.videoEffects);
        List<androidx.media3.common.audio.AudioProcessor> audioProcessors=new ArrayList<>(base.audioProcessors);
        SonicAudioProcessor sonic=new SonicAudioProcessor();
        sonic.setSpeed(speed);
        sonic.setPitch(1f);
        audioProcessors.add(sonic);
        return new Effects(audioProcessors,videoEffects);
    }
    // Apply a centered, subtle zoom to the video before titles and transitions.
    private Effects withVisualAnimation(Effects base,long lengthMs){
        final int mode=visualAnimation.getSelectedItemPosition();
        if(mode==0||lengthMs<=0)return base;
        final long lengthUs=lengthMs*1000L;
        List<Effect> effects=new ArrayList<>();
        effects.add(new MatrixTransformation(){
            @Override public android.graphics.Matrix getMatrix(long timeUs){
                float t=Math.max(0f,Math.min(1f,timeUs/(float)lengthUs));
                float amount=mode==1?t:mode==2?1f-t:(float)Math.sin(Math.PI*t);
                float scale=1f+0.12f*amount;
                android.graphics.Matrix matrix=new android.graphics.Matrix();
                matrix.setScale(scale,scale);
                return matrix;
            }
        });
        effects.addAll(base.videoEffects);
        return new Effects(base.audioProcessors,effects);
    }
    // Snapshot global color controls at export time. Media3 uses column-major RGBA matrices.
    private Effects withColorFilter(Effects base){
        final float b=(brightness.getProgress()-100)/100f;
        final float c=contrast.getProgress()/100f;
        final float sat=saturation.getProgress()/100f;
        if(b==0f&&c==1f&&sat==1f)return base;
        final float offset=0.5f*(1f-c)+b;
        final float[] matrix=new float[16];
        float[] lum={0.2126f,0.7152f,0.0722f};
        for(int col=0;col<3;col++){
            for(int row=0;row<3;row++){
                matrix[col*4+row]=c*((1f-sat)*lum[col]+(col==row?sat:0f));
            }
        }
        matrix[12]=offset;matrix[13]=offset;matrix[14]=offset;matrix[15]=1f;
        List<Effect> effects=new ArrayList<>();
        effects.add(new RgbMatrix(){
            @Override public float[] getMatrix(long timeUs,boolean useHdr){return matrix;}
            @Override public boolean isNoOp(int width,int height){return false;}
        });
        effects.addAll(base.videoEffects);
        return new Effects(base.audioProcessors,effects);
    }
    // Fade the outgoing and incoming video frames to black without overlapping clips.
    private Effects montageEffects(long clipLengthMs, boolean fadeIn, boolean fadeOut){
        Effects titles=withPlaybackSpeed(withVisualAnimation(withColorFilter(titleEffects()),clipLengthMs));
        if(transitionType.getSelectedItemPosition()==0||(!fadeIn&&!fadeOut))return titles;
        long ms;
        try{ms=Long.parseLong(transitionDuration.getText().toString().trim());}
        catch(NumberFormatException e){throw new IllegalArgumentException("Durée de transition invalide");}
        if(ms<1||ms>60000)throw new IllegalArgumentException("Transition : 1 à 60000 ms");
        final long lengthUs=clipLengthMs*1000L;
        final long fadeUs=Math.min(ms*1000L,lengthUs/2);
        if(fadeUs<=0)return titles;
        final int style=transitionType.getSelectedItemPosition();
        List<Effect> effects=new ArrayList<>();
        if(style==2||style==3){
            effects.add(new MatrixTransformation(){
                @Override public android.graphics.Matrix getMatrix(long timeUs){
                    float progress=0f;
                    if(fadeIn)progress=Math.max(progress,1f-Math.max(0f,timeUs/(float)fadeUs));
                    if(fadeOut)progress=Math.max(progress,1f-Math.max(0f,(lengthUs-timeUs)/(float)fadeUs));
                    progress=Math.min(1f,progress);
                    android.graphics.Matrix m=new android.graphics.Matrix();
                    if(style==2){float scale=1f+0.25f*progress;m.setScale(scale,scale);}
                    else {float shift=0f;
                        if(fadeIn)shift-=2f*Math.max(0f,1f-timeUs/(float)fadeUs);
                        if(fadeOut)shift+=2f*Math.max(0f,1f-(lengthUs-timeUs)/(float)fadeUs);
                        m.setTranslate(shift,0f);}
                    return m;
                }
            });
        }
        if(style!=3){
            RgbMatrix fade=new RgbMatrix(){
                @Override public float[] getMatrix(long timeUs,boolean useHdr){
                    float a=1f;
                    if(fadeIn)a=Math.min(a,Math.max(0f,timeUs/(float)fadeUs));
                    if(fadeOut)a=Math.min(a,Math.max(0f,(lengthUs-timeUs)/(float)fadeUs));
                    return new float[]{a,0,0,0, 0,a,0,0, 0,0,a,0, 0,0,0,1};
                }
                @Override public boolean isNoOp(int width,int height){return false;}
            };
            effects.add(fade);
        }
        effects.addAll(titles.videoEffects);
        return new Effects(titles.audioProcessors,effects);
    }
    private void exportComposition(){
        try{applyTextTrimToSelectedClip();saveCurrentClipRange();List<EditedMediaItem> items=new ArrayList<>();for(int i=0;i<clips.size();i++){Uri uri=clips.get(i);int clipDuration=clipDurations.get(i);if(clipDuration<=0)clipDuration=readDuration(uri);int start=Math.max(0,Math.min(clipStarts.get(i),clipDuration));int end=clipEnds.get(i)>start?Math.min(clipEnds.get(i),clipDuration):clipDuration;if(end<=start)throw new IllegalArgumentException("Plage invalide pour le clip "+(i+1));MediaItem media=new MediaItem.Builder().setUri(uri).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()).build();items.add(new EditedMediaItem.Builder(media).setRemoveAudio(muet.isChecked()).setEffects(montageEffects(end-start,i>0,i<clips.size()-1)).build());}
            EditedMediaItemSequence sequence=EditedMediaItemSequence.withAudioAndVideoFrom(items);
            Composition composition;
            if(audioSource!=null){
                long total=0;
                for(int i=0;i<clips.size();i++){int d=clipDurations.get(i);if(d<=0)d=readDuration(clips.get(i));int a=clipStarts.get(i),b=clipEnds.get(i);total+=Math.max(0,(b>a?Math.min(b,d):d)-a);}
                int audioDuration=readDuration(audioSource);
                if(total<=0||audioDuration<=0)throw new IllegalArgumentException("Durée audio ou vidéo invalide");
                MediaItem audio=new MediaItem.Builder().setUri(audioSource).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setEndPositionMs(Math.min(total,audioDuration)).build()).build();
                EditedMediaItem audioItem=new EditedMediaItem.Builder(audio).setRemoveVideo(true).build();
                EditedMediaItemSequence audioSequence=new EditedMediaItemSequence.Builder(java.util.Collections.singletonList(audioItem)).build();
                composition=new Composition.Builder(sequence,audioSequence).build();
            }else{composition=new Composition.Builder(sequence).build();}
            resultat=new File(getCacheDir(),"montage_multi_"+System.currentTimeMillis()+".mp4");busy=true;previewSelection=false;video.pause();status.setText("Assemblage de "+clips.size()+" clips en cours…");
            transformer=new Transformer.Builder(this).addListener(new Transformer.Listener(){
                @Override public void onCompleted(Composition c,ExportResult r){busy=false;transformer=null;save();}
                @Override public void onError(Composition c,ExportResult r,ExportException e){busy=false;transformer=null;status.setText("Erreur d’assemblage : "+e.getMessage());}
            }).build();transformer.start(composition,resultat.getAbsolutePath());
        }catch(Exception e){busy=false;status.setText("Impossible d’assembler les clips : "+e.getMessage());}
    }
    private void seekBy(int delta){
        if(duration<=0||busy)return;
        previewSelection=false;
        int target=Math.max(0,Math.min(duration,video.getCurrentPosition()+delta));
        video.seekTo(target);seek.setProgress(target);
        position.setText("Position : "+(target/1000.0)+" / "+(duration/1000.0)+" s");
    }
    private void updateMarks(){previewSelection=false;saveCurrentClipRange();if(projectTimeline!=null)projectTimeline.invalidate();range.invalidate();debut.setText(""+(inMs/1000));fin.setText(""+((outMs+999)/1000));status.setText("Sélection : "+(inMs/1000)+" à "+((outMs+999)/1000)+" s.");}
    private void couper(){
        if(busy)return;
        if(clips.size()>1||audioSource!=null){exportComposition();return;}
        if(source==null||duration<=0){status.setText("Importe une vidéo lisible.");return;}
        try{
            long start=Long.parseLong(debut.getText().toString())*1000L,end=Math.min(Long.parseLong(fin.getText().toString())*1000L,duration);
            if(debut.getText().toString().equals(""+(inMs/1000)) && fin.getText().toString().equals(""+((outMs+999)/1000))){start=inMs;end=outMs;}
            if(start<0||end<=start)throw new IllegalArgumentException("Repères invalides");
            MediaItem item=new MediaItem.Builder().setUri(source).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()).build();
            EditedMediaItem edit=new EditedMediaItem.Builder(item).setRemoveAudio(muet.isChecked()).setEffects(withPlaybackSpeed(withVisualAnimation(withColorFilter(titleEffects()),end-start))).build();
            resultat=new File(getCacheDir(),"montage_"+System.currentTimeMillis()+".mp4");busy=true;status.setText("Export en cours…");video.pause();
            transformer=new Transformer.Builder(this).addListener(new Transformer.Listener(){
                @Override public void onCompleted(Composition c,ExportResult r){busy=false;transformer=null;save();}
                @Override public void onError(Composition c,ExportResult r,ExportException e){busy=false;transformer=null;status.setText("Erreur : "+e.getMessage());}
            }).build();
            transformer.start(edit,resultat.getAbsolutePath());
        }catch(Exception e){busy=false;status.setText("Erreur : "+e.getMessage());}
    }
    private void exportScene(){
        if(busy)return;
        int t=theme.getSelectedItemPosition(), seconds=new int[]{3,5,10}[duree.getSelectedItemPosition()];
        String caption=titre.getText().toString();
        File file=new File(getCacheDir(),"scene_"+System.currentTimeMillis()+".mp4");
        busy=true;status.setText("Création du paysage…");
        new Thread(()->{try{SceneExporter.export(getApplicationContext(),t,caption,seconds,0,1f,file);runOnUiThread(()->{busy=false;resultat=file;if(!isDestroyed())save();});}catch(Exception e){runOnUiThread(()->{busy=false;status.setText("Erreur : "+e.getMessage());});}}).start();
    }
    private void save(){if(resultat==null||!resultat.isFile()||resultat.length()==0){status.setText("Export vide.");return;}Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("video/mp4");i.putExtra(Intent.EXTRA_TITLE,"ELIX_video.mp4");startActivityForResult(i,2);}
    @Override protected void onActivityResult(int code,int ok,Intent data){
        super.onActivityResult(code,ok,data);
        if(ok!=RESULT_OK||data==null||(code==1&&data.getData()==null&&data.getClipData()==null)||((code==2||code==3)&&data.getData()==null)){if(code==2&&resultat!=null){resultat.delete();resultat=null;}return;}
        if(code==3){if(busy)return;audioSource=data.getData();try{getContentResolver().takePersistableUriPermission(audioSource,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}audioLabel.setText("Audio : "+audioSource.getLastPathSegment());if(audioTimeline!=null)audioTimeline.invalidate();if(projectTimeline!=null)projectTimeline.invalidate();status.setText("Piste audio ajoutée à l’export.");}
        if(code==1){previewSelection=false;clips.clear();clipStarts.clear();clipEnds.clear();clipDurations.clear();selectedClip=-1;android.content.ClipData picked=data.getClipData();try{if(picked!=null){for(int n=0;n<picked.getItemCount();n++){Uri u=picked.getItemAt(n).getUri();getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);if(!clips.contains(u)){clips.add(u);clipStarts.add(0);clipEnds.add(0);clipDurations.add(0);}}}else{Uri u=data.getData();getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);clips.add(u);clipStarts.add(0);clipEnds.add(0);clipDurations.add(0);}}catch(Exception ignored){}refreshClipList();if(!clips.isEmpty())selectClip(0);}
        if(code==2){File f=resultat;Uri dest=data.getData();status.setText("Enregistrement…");new Thread(()->{try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(dest)){if(out==null)throw new IOException("Destination inaccessible");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);f.delete();runOnUiThread(()->status.setText("Vidéo enregistrée."));}catch(Exception e){runOnUiThread(()->status.setText("Erreur : "+e.getMessage()));}}).start();}
    }
    @Override protected void onDestroy(){if(transformer!=null)transformer.cancel();super.onDestroy();}
}

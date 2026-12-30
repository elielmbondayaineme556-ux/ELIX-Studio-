package com.monappli.montage;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Small procedural landscape preview; not a trained generative model. */
public class SceneView extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private int theme;
    private int palette;
    private float speed=1f;
    public void setSpeed(float value){speed=value;invalidate();}
    public void setPalette(int value){palette=value;invalidate();}
    private String caption="";
    private long start=SystemClock.uptimeMillis();
    public SceneView(Context c){super(c);}
    public void setCaption(String value){caption=value==null?"":value; invalidate();}
    public void setThemeIndex(int index){theme=index;start=SystemClock.uptimeMillis();invalidate();}
    private int c(int a,int b,int d){return Color.rgb(a,b,d);}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas); float w=getWidth(),h=getHeight(); if(w<=0||h<=0)return;
        drawScene(canvas,w,h,theme,(SystemClock.uptimeMillis()-start)/1000f*speed);
        if(isShown())postInvalidateDelayed(33);
    }
    public void drawScene(Canvas canvas,float w,float h,int theme,float t){
        canvas.save(); canvas.scale(w/640f,h/360f);
        int sky=theme==0?c(88,175,236):theme==1?c(103,64,142):c(12,20,55);
        int horizon=theme==0?c(205,235,248):theme==1?c(255,166,104):c(65,76,123);
        if(palette==1){sky=c(42,160,150);horizon=c(190,240,205);}
        if(palette==2){sky=c(175,83,126);horizon=c(255,205,157);}
        if(palette==3){sky=c(32,78,145);horizon=c(170,210,255);}
        if(palette==4){sky=c(185,105,48);horizon=c(255,224,150);}
        p.setShader(new LinearGradient(0,0,0,270,sky,horizon,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,640,360,p);p.setShader(null);
        p.setColor(theme==2?c(245,245,220):c(255,223,133));
        canvas.drawCircle(470,85,32,p);
        if(theme==2){p.setColor(sky);canvas.drawCircle(482,76,27,p);p.setColor(Color.WHITE);for(int i=0;i<32;i++)canvas.drawCircle((i*97+21)%630,(i*41+12)%130,1.5f,p);}
        else {p.setColor(0x99ffffff); for(int i=0;i<3;i++){float x=((i*250+t*8)%800)-80;canvas.drawOval(x,45+i*23,x+85,59+i*23,p);}}
        hill(canvas,155,35,theme==0?c(100,145,155):c(94,81,119),t,1);
        hill(canvas,205,26,theme==0?c(75,139,100):c(65,77,105),t,2);
        hill(canvas,258,20,theme==0?c(72,158,82):c(43,65,82),t,3);
        for(int i=0;i<15;i++){float x=(i*83+15)%640;float y=270+(i*31)%65; p.setColor(theme==0?c(37,103,62):c(32,48,65));canvas.drawRect(x-2,y-15,x+2,y+8,p);path.reset();path.moveTo(x,y-39);path.lineTo(x-14,y-10);path.lineTo(x+14,y-10);path.close();canvas.drawPath(path,p);}
        if(!caption.trim().isEmpty()) {
            String label=caption.trim();
            if(label.length()>80) label=label.substring(0,80);
            p.setShader(null); p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER); p.setTextSize(28);
            while(p.measureText(label)>560 && p.getTextSize()>12) p.setTextSize(p.getTextSize()-1);
            float half=Math.min(300,p.measureText(label)/2+16);
            p.setColor(0xb0000000); canvas.drawRoundRect(320-half,278,320+half,334,10,10,p);
            p.setColor(Color.WHITE); canvas.drawText(label,320,306-(p.ascent()+p.descent())/2,p);
        }
        canvas.restore();
    }
    private void hill(Canvas c,float base,float amp,int color,float t,int layer){
        path.reset();path.moveTo(0,360);path.lineTo(0,base);
        for(int x=0;x<=640;x+=8){float y=base+(float)Math.sin(x*.014+layer+t*.04)*amp+(float)Math.sin(x*.031+layer)*amp*.25f;path.lineTo(x,y);}
        path.lineTo(640,360);path.close();p.setColor(color);c.drawPath(path,p);
    }
}

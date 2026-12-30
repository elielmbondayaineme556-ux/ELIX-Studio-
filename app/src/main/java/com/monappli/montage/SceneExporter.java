package com.monappli.montage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.*;
import java.io.File;
import java.nio.ByteBuffer;

/** Local procedural animation encoder. Requires an AVC encoder with flexible YUV input. */
public final class SceneExporter {
    public static final int WIDTH=640, HEIGHT=360, FPS=24;
    private SceneExporter() {}
    public static void export(Context context, int theme, String caption, int seconds, int palette, float speed, File file) throws Exception {
        if(seconds!=3 && seconds!=5 && seconds!=10) throw new IllegalArgumentException("Durée invalide");
        MediaCodec codec=null; MediaMuxer mux=null; Bitmap bitmap=null;
        boolean started=false, muxStarted=false, success=false;
        try {
            MediaFormat format=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,WIDTH,HEIGHT);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            format.setInteger(MediaFormat.KEY_BIT_RATE,1500000);
            format.setInteger(MediaFormat.KEY_FRAME_RATE,FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start(); started=true;
            mux=new MediaMuxer(file.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            bitmap=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(bitmap); SceneView scene=new SceneView(context); scene.setCaption(caption); scene.setPalette(palette);
            int[] pixels=new int[WIDTH*HEIGHT]; int frame=0, track=-1; boolean inputDone=false, outputDone=false;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo(); long last=android.os.SystemClock.elapsedRealtime();
            while(!outputDone) {
                if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                boolean progress=false;
                if(!inputDone) {
                    int index=codec.dequeueInputBuffer(10000);
                    if(index>=0) {
                        if(frame==FPS*seconds) { codec.queueInputBuffer(index,0,0,(long)frame*1000000/FPS,MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone=true; }
                        else {
                            scene.drawScene(canvas,WIDTH,HEIGHT,theme,(float)frame/FPS*speed);
                            bitmap.getPixels(pixels,0,WIDTH,0,0,WIDTH,HEIGHT);
                            Image image=codec.getInputImage(index);
                            if(image==null) throw new IllegalStateException("Encodeur sans entrée YUV compatible");
                            fillYuv(image,pixels);
                            codec.queueInputBuffer(index,0,WIDTH*HEIGHT*3/2,(long)frame*1000000/FPS,0); frame++;
                        }
                        progress=true;
                    }
                }
                int out=codec.dequeueOutputBuffer(info,10000);
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if(muxStarted) throw new IllegalStateException("Format vidéo modifié");
                    track=mux.addTrack(codec.getOutputFormat()); mux.start(); muxStarted=true; progress=true;
                } else if(out>=0) {
                    ByteBuffer data=codec.getOutputBuffer(out);
                    if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0) info.size=0;
                    if(info.size>0 && data!=null) {
                        if(!muxStarted) throw new IllegalStateException("Piste vidéo absente");
                        data.position(info.offset); data.limit(info.offset+info.size); mux.writeSampleData(track,data,info);
                    }
                    outputDone=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    codec.releaseOutputBuffer(out,false); progress=true;
                }
                if(progress) last=android.os.SystemClock.elapsedRealtime();
                else if(android.os.SystemClock.elapsedRealtime()-last>30000) throw new IllegalStateException("Encodeur bloqué");
            }
            if(!muxStarted) throw new IllegalStateException("Aucune piste vidéo");
            mux.stop(); muxStarted=false; success=true;
        } finally {
            if(codec!=null){try{if(started)codec.stop();}catch(Exception ignored){} codec.release();}
            if(mux!=null){try{if(muxStarted)mux.stop();}catch(Exception ignored){} mux.release();}
            if(bitmap!=null)bitmap.recycle();
            if(!success)file.delete();
        }
    }
    private static void fillYuv(Image image,int[] pixels) {
        Image.Plane[] planes=image.getPlanes();
        ByteBuffer y=planes[0].getBuffer(), u=planes[1].getBuffer(), v=planes[2].getBuffer();
        int y0=y.position(),u0=u.position(),v0=v.position();
        for(int row=0;row<HEIGHT;row++) for(int col=0;col<WIDTH;col++) {
            int c=pixels[row*WIDTH+col], r=(c>>16)&255,g=(c>>8)&255,b=c&255;
            int yy=16+((66*r+129*g+25*b+128)>>8);
            y.put(y0+row*planes[0].getRowStride()+col*planes[0].getPixelStride(),(byte)yy);
            if((row&1)==0 && (col&1)==0) {
                int uu=128+((-38*r-74*g+112*b+128)>>8), vv=128+((112*r-94*g-18*b+128)>>8);
                u.put(u0+(row/2)*planes[1].getRowStride()+(col/2)*planes[1].getPixelStride(),(byte)uu);
                v.put(v0+(row/2)*planes[2].getRowStride()+(col/2)*planes[2].getPixelStride(),(byte)vv);
            }
        }
    }
}

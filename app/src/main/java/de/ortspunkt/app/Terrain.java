package de.ortspunkt.app;

import android.content.res.AssetManager;
import android.util.LruCache;
import java.io.*;
import java.nio.*;
import java.util.zip.InflaterInputStream;

/** Offline ETOPO5 terrain and EGM96 geoid separation. Longitudes wrap at the date line. */
final class Terrain {
    private static final int COLS=4320, ROWS=2160;
    private final ByteBuffer relief, geoid;
    private final LruCache<Integer,short[]> rows=new LruCache<>(4);

    Terrain(AssetManager assets) throws IOException {
        relief=load(assets,"earth.dem");
        geoid=load(assets,"geoid.dem");
    }
    private static ByteBuffer load(AssetManager assets,String file) throws IOException {
        try(InputStream in=assets.open(file); ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[16384];
            for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);
            return ByteBuffer.wrap(out.toByteArray());
        }
    }
    private short[] row(int y) throws IOException {
        short[] found=rows.get(y);
        if(found!=null)return found;
        int start=relief.getInt(4*y), end=relief.getInt(4*(y+1));
        byte[] raw=new byte[2*COLS];
        try(DataInputStream in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(relief.array(),start,end-start)))){
            in.readFully(raw);
        }
        short[] result=new short[COLS];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(result);
        rows.put(y,result);
        return result;
    }
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    double ground(double lat,double lon) throws IOException {
        double x=((lon<0?lon+360:lon)%360)*12, y=Math.min(ROWS-1,(90-lat)*12);
        int i=(int)x, j=(int)y, next=(i+1)%COLS;
        short[] a=row(j), b=row(Math.min(j+1,ROWS-1));
        return mix(mix(a[i],a[next],x-i),mix(b[i],b[next],x-i),y-j);
    }
    private double geoidAt(int x,int y){return geoid.getShort(2*(y*360+(x%360)))/10.0;}
    double separation(double lat,double lon){
        double x=lon+180,y=lat+90;
        int i=(int)x,j=(int)y,k=Math.min(180,j+1);
        return mix(mix(geoidAt(i,j),geoidAt(i+1,j),x-i),mix(geoidAt(i,k),geoidAt(i+1,k),x-i),y-j);
    }
}

package jp.poteto.hyperscan;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;
import java.util.Objects;

public final class Stress015 {
    static final int W=Integer.getInteger("scan.w",640),H=Integer.getInteger("scan.h",480),N=36;
    static final String CODE="https://example.org/stress";
    static final String DENSE="FIDO:/"+"35284390".repeat(23);
    interface Read { String read(ByteBuffer b); }
    static ByteBuffer frame(String payload,double angle,double squeeze,double depth,int black,int white,int noise,int seed) throws Exception {
        final int side=payload!=null&&payload.startsWith("big:")?320:216;
        if(side==320)payload=payload.substring(4);
        var qr=payload==null?null:new QRCodeWriter().encode(payload,BarcodeFormat.QR_CODE,side,side);
        byte[] p=new byte[W*H];
        Random r=new Random(seed);
        double c=Math.cos(angle),s=Math.sin(angle);
        for(int y=0;y<H;y++) for(int x=0;x<W;x++) {
            double dx=x-W*.52,dy=y-H*.50;
            double px=(c*dx+s*dy)/side, py=(-s*dx+c*dy)/side;
            double denom=squeeze-px*depth;
            double x0=denom>0?px/denom:10;
            double u=x0+.5, v=py*(1+depth*x0)+.5;
            boolean ink=qr!=null&&u>=0&&u<1&&v>=0&&v<1&&qr.get((int)(u*side),(int)(v*side));
            int n=noise==0?0:r.nextInt(2*noise+1)-noise;
            int brightness=(ink?black:white)+4*x/W+n;
            p[y*W+x]=(byte)Math.max(0,Math.min(255,brightness));
        }
        return ByteBuffer.wrap(p);
    }
    static void run(String name,String payload,double angle,double squeeze,double depth,int black,int white,int noise) throws Exception {
        var prev=new V015QrDecode(); var next=new QrDecode();
        Read a=b->prev.read(b,W,H,W,1), f=b->next.read(b,W,H,W,1);
        ByteBuffer[] imgs=new ByteBuffer[6];
        for(int j=0;j<6;j++) imgs[j]=frame(payload,angle,squeeze,depth,black,white,noise,777+j);
        for(int j=0;j<18;j++){a.read(imgs[j%6]);f.read(imgs[j%6]);}
        prev.resetCadence();next.resetCadence();
        long[] aT=new long[N],fT=new long[N];int aGood=0,fGood=0,aFirst=0,fFirst=0;
        for(int j=0;j<N;j++) {
            ByteBuffer b=imgs[(j+j/6)%6];
            long t=System.nanoTime();
            String p=a.read(b);
            aT[j]=System.nanoTime()-t;
            t=System.nanoTime();
            String n=f.read(b);
            fT[j]=System.nanoTime()-t;
            String expected=payload!=null&&payload.startsWith("big:")?payload.substring(4):payload;
            if(p!=null&&!p.equals(expected)||n!=null&&!n.equals(expected)) throw new AssertionError("Wrong payload");
            if(Objects.equals(p,expected)) {if(aFirst==0)aFirst=j+1;aGood++;}
            if(Objects.equals(n,expected)) {if(fFirst==0)fFirst=j+1;fGood++;}
        }
        Arrays.sort(aT);Arrays.sort(fT);
        System.out.printf("%s: %d→%d/%d, first %d→%d, median %.2f→%.2f ms, p95 %.2f→%.2f ms%n",
                name,aGood,fGood,N,aFirst,fFirst,aT[N/2]/1e6,fT[N/2]/1e6,aT[N*95/100]/1e6,fT[N*95/100]/1e6);
    }
    public static void main(String[] args)throws Exception {
        run("bright",CODE,0,1,0,18,230,3);
        run("dark, low contrast",CODE,0,1,0,20,34,4);
        run("dark, noisy",CODE,0,1,0,19,38,8);
        run("slanted mild",CODE,.13,.82,.10,24,214,3);
        run("squeezed",CODE,0,.50,0,24,214,3);
        run("rotated",CODE,.48,1,0,24,214,3);
        run("projective mild",CODE,0,.78,.22,24,214,3);
        run("slanted moderate",CODE,.28,.60,.52,24,214,3);
        run("slanted steep",CODE,.10,.37,.62,24,210,3);
        run("slanted extreme",CODE,.07,.27,.50,22,210,3);
        run("dark + mild slant",CODE,.12,.80,.14,18,36,5);
        run("dark + slanted",CODE,.12,.47,.55,18,34,5);
        run("dense slanted",DENSE,.10,.49,.47,18,200,3);
        run("dense dark slanted",DENSE,.21,.49,.47,18,36,5);
        run("dense dark slanted larger","big:"+DENSE,.21,.49,.47,18,36,5);
        run("no QR dark",null,0,1,0,20,28,5);
    }
}

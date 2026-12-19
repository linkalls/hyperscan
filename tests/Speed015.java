package jp.poteto.hyperscan;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

public final class Speed015 {
    static final int W=1280,H=720,N=720,STRIDE=1344,OFFSET=19;
    static final String PLAIN="https://example.org/stress";
    static ByteBuffer img(String s,int side,int cx,int cy,int lo,int hi,int variant,boolean direct) throws Exception {
        var code=new QRCodeWriter().encode(s,BarcodeFormat.QR_CODE,side,side);
        byte[] packed=new byte[OFFSET + STRIDE*H];
        var rng = new Random(9031+variant);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int qx=x-cx+side/2,qy=y-cy+side/2;
            boolean ink=qx>=0&&qx<side&&qy>=0&&qy<side&&code.get(qx,qy);
            packed[OFFSET+y*STRIDE+x]=(byte)((ink?lo:hi)+rng.nextInt(7)-3);
        }
        ByteBuffer image=direct?ByteBuffer.allocateDirect(packed.length):ByteBuffer.allocate(packed.length);
        image.put(packed).clear().position(OFFSET);
        return image;
    }
    static void run(String name,String s,int side,int cx,int cy,int lo,int hi,boolean direct)throws Exception{
        var old=new V015QrDecode();var now=new QrDecode();
        ByteBuffer[] images=new ByteBuffer[9];
        for (int i=0;i<images.length;i++) images[i]=img(s,side,cx+i%3-1,cy+i/3-1,lo,hi,i,direct);
        int passed=0, quick=0;
        long[] a=new long[N],b=new long[N];
        for(int rep=-300;rep<N;rep++){
            var im=images[Math.floorMod(rep,images.length)];
            long begin=System.nanoTime();String p,q;long t,n;
            if((rep&1)==0){
                p=old.read(im,W,H,STRIDE,1);t=System.nanoTime()-begin;begin=System.nanoTime();
                q=now.read(im,W,H,STRIDE,1);n=System.nanoTime()-begin;
            }else{
                q=now.read(im,W,H,STRIDE,1);n=System.nanoTime()-begin;begin=System.nanoTime();
                p=old.read(im,W,H,STRIDE,1);t=System.nanoTime()-begin;
            }
            if(!s.equals(p)||!s.equals(q)||im.position()!=OFFSET)throw new AssertionError(name+" unexpected result on "+rep);
            if(rep>=0){a[rep]=t;b[rep]=n;passed++;if(!now.path().equals("fallback"))quick++;}
        }
        Arrays.sort(a);Arrays.sort(b);
        System.out.printf("%s %d/%d (quick %d), median %.3f -> %.3f ms, p95 %.3f -> %.3f ms%n",
            name,passed,N,quick,a[N/2]/1e6,b[N/2]/1e6,a[N*95/100]/1e6,b[N*95/100]/1e6);
    }
    public static void main(String[] args)throws Exception{
        run("bright centered 216px direct",PLAIN,216,640,360,18,229,true);
        run("bright centered 320px direct",PLAIN,320,640,360,18,229,true);
        run("bright centered 216px heap",PLAIN,216,640,360,18,229,false);
        run("bright off-center 216px direct",PLAIN,216,325,350,18,229,true);
        run("bright far left direct",PLAIN,216,175,348,18,229,true);
        run("bright far top direct",PLAIN,216,638,148,18,229,true);
        run("bright centered dense 216px direct",Stress.DENSE,216,640,360,18,229,true);
        run("bright centered dense 320px direct",Stress.DENSE,320,640,360,18,229,true);
    }
}

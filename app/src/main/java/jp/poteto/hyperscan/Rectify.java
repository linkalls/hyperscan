package jp.poteto.hyperscan;

import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.Decoder;
import com.google.zxing.ChecksumException;
import com.google.zxing.FormatException;
import java.util.ArrayList;
import java.util.Arrays;

/** QR-only recovery: find the three printed finder rings and fit a projective map. */
final class Rectify {
    private static final int MAX_PIXELS=1_200_000, MAX_RINGS=10, DIRECTIONS=32;
    private static final double[] DX=new double[DIRECTIONS], DY=new double[DIRECTIONS];
    static {
        for (int i=0;i<DIRECTIONS;i++) { DX[i]=Math.cos(i*2*Math.PI/DIRECTIONS); DY[i]=Math.sin(i*2*Math.PI/DIRECTIONS); }
    }
    private final Decoder decoder=new Decoder();
    private final int[] hist=new int[256];
    private byte[] mask=new byte[0];
    private int[] queue=new int[0];
    private record Ring(int[] x,int[] y,double cx,double cy,int area,int bw,int bh) {}
    private record Fit(double[] h,int dim,double err) {}

    String read(byte[] gray,byte[] raw,int w,int h) {
        int n=w*h;
        if(n>MAX_PIXELS || w<32 || h<32) return null;
        int t=threshold(gray,n);
        if(t<0) return null;
        if(mask.length!=n) { mask=new byte[n]; queue=new int[n]; }
        for(int i=0;i<n;i++) mask[i]=(byte)((gray[i]&255)<=t?1:0);
        var rings=new ArrayList<Ring>(8);
        int cap=Math.min(w,h)/2;
        for(int i=0;i<n;i++) {
            if(mask[i]!=1) continue;
            mask[i]=2; queue[0]=i;
            int head=0,tail=1,x0=w,y0=h,x1=0,y1=0;
            while(head<tail) {
                int p=queue[head++], y=p/w,x=p-y*w;
                x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);
                if(x>0&&mask[p-1]==1){mask[p-1]=2;queue[tail++]=p-1;}
                if(x+1<w&&mask[p+1]==1){mask[p+1]=2;queue[tail++]=p+1;}
                if(y>0&&mask[p-w]==1){mask[p-w]=2;queue[tail++]=p-w;}
                if(y+1<h&&mask[p+w]==1){mask[p+w]=2;queue[tail++]=p+w;}
            }
            int bw=x1-x0+1,bh=y1-y0+1,area=bw*bh;
            if(bw<7||bh<7||bw>cap||bh>cap||bw>bh*6||bh>bw*6||tail<area*.12||tail>area*.72) continue;
            int cx=(x0+x1)/2,cy=(y0+y1)/2;
            if(mask[cy*w+cx]==0||tail>area*.65||tail<20) continue;
            for(int j=0;j<tail;j++) mask[queue[j]]=3;
            int rays=0;
            if(mask[cy*w+cx]!=3) {
                if(nestedRay(cx,cy,1,0,bw,w,h))rays++;
                if(nestedRay(cx,cy,-1,0,bw,w,h))rays++;
                if(nestedRay(cx,cy,0,1,bh,w,h))rays++;
                if(nestedRay(cx,cy,0,-1,bh,w,h))rays++;
            }
            boolean nested=rays>=3;
            for(int j=0;j<tail;j++) mask[queue[j]]=2;
            if(!nested)continue;
            int[] xx=new int[DIRECTIONS], yy=new int[DIRECTIONS];
            double[] best=new double[DIRECTIONS]; Arrays.fill(best,-Double.MAX_VALUE);
            for(int j=0;j<tail;j++){
                int pp=queue[j],y=pp/w,x=pp-y*w;
                if(x>x0&&x<x1&&y>y0&&y<y1&&mask[pp-1]!=0&&mask[pp+1]!=0&&mask[pp-w]!=0&&mask[pp+w]!=0)continue;
                for(int k=0;k<DIRECTIONS;k++) {
                    double f=x*DX[k]+y*DY[k];
                    if(f>best[k]){best[k]=f;xx[k]=x;yy[k]=y;}
                }
            }
            rings.add(new Ring(xx,yy,(x0+x1)*.5,(y0+y1)*.5,tail,bw,bh));
            if(rings.size()>MAX_RINGS) return null; // bounded work in textured backgrounds
        }
        if(rings.size()<3)return null;
        if(rings.size()>5) {
            rings.sort(java.util.Comparator.comparingInt(Ring::area).reversed());
            rings.subList(5,rings.size()).clear();
        }
        var fits=new ArrayList<Fit>();
        for(int i=0;i<rings.size();i++) for(int j=0;j<rings.size();j++) if(j!=i)
            for(int k=j+1;k<rings.size();k++) if(k!=i) {
                Ring a=rings.get(i), b=rings.get(j),c=rings.get(k);
                double cross=(b.cx-a.cx)*(c.cy-a.cy)-(b.cy-a.cy)*(c.cx-a.cx);
                if(cross<0){Ring tmp=b;b=c;c=tmp;}
                addFits(fits,a,b,c,w,h);
            }
        fits.sort(java.util.Comparator.comparingDouble(Fit::err));
        int rawT=raw==gray?t:threshold(raw,n);
        for(int z=0;z<Math.min(6,fits.size());z++){
            Fit f=fits.get(z);
            String best=decode(sample(f,w,h,null,0,0,0));
            if(best!=null)return best;
            if(z>=2||rawT<0)continue;
            best=decode(sample(f,w,h,raw,rawT,0,0));
            if(best!=null)return best;
            if(f.dim<33)continue;
            // Small sub-module offsets for dense grids, bounded to the best two fits.
            for(int j=0;j<4;j++){
                double dx=j==0?-.20:j==1?.20:0,dy=j==2?-.20:j==3?.20:0;
                best=decode(sample(f,w,h,raw,rawT,dx,dy));
                if(best!=null)return best;
            }
        }
        return null;
    }
    private boolean nestedRay(int x,int y,int dx,int dy,int size,int w,int h) {
        boolean gap=false;
        for(int s=1;s<=size/2+2;s++){
            int px=x+s*dx,py=y+s*dy;
            if(px<0||px>=w||py<0||py>=h)return false;
            int v=mask[py*w+px];
            if(v==3)return gap;
            if(v==0)gap=true;
            else if(gap)return false;
        }
        return false;
    }
    private int threshold(byte[] gray,int n) {
        Arrays.fill(hist,0); int ct=0,sum=0;
        for(int i=0;i<n;i+=13){int g=gray[i]&255;hist[g]++;sum+=g;ct++;}
        int ac=0,as=0,threshold=-1;double best=0;
        for(int i=0;i<255;i++){
            ac+=hist[i];as+=hist[i]*i;
            if(ac==0||ac==ct||ac<ct/200||ac>=ct-ct/100)continue;
            double d=(double)as/ac-(double)(sum-as)/(ct-ac);
            double score=(double)ac*(ct-ac)*d*d;
            if(score>best){best=score;threshold=i;}
        }
        return threshold;
    }
    private void addFits(ArrayList<Fit> fits,Ring a,Ring b,Ring c,int w,int h) {
        double ux=b.cx-a.cx,uy=b.cy-a.cy,vx=c.cx-a.cx,vy=c.cy-a.cy;
        double det=ux*vy-uy*vx;
        if(det<50 || det/Math.hypot(ux,uy)/Math.hypot(vx,vy)<.42)return;
        double[][] px={corners(a,ux,uy,vx,vy,det),corners(b,ux,uy,vx,vy,det),corners(c,ux,uy,vx,vy,det)};
        // Outer-ring corners map to known module coordinates, regardless of payload.
        for(int dim=21;dim<=97;dim+=4){
            double[][] eq=new double[8][9];
            for(int k=0;k<3;k++)for(int j=0;j<4;j++){
                double u=((k==1?dim-7:0)+(j%2==0?.12:6.88))/dim;
                double v=((k==2?dim-7:0)+(j<2?.12:6.88))/dim;
                double x=px[k][j*2]/w,y=px[k][j*2+1]/h;
                accumulate(eq,new double[]{u,v,1,0,0,0,-u*x,-v*x},x);
                accumulate(eq,new double[]{0,0,0,u,v,1,-u*y,-v*y},y);
            }
            double[] map=solve(eq); if(map==null)continue;
            double err=0;
            for(int k=0;k<3;k++)for(int j=0;j<4;j++){
                double u=((k==1?dim-7:0)+(j%2==0?.12:6.88))/dim;
                double v=((k==2?dim-7:0)+(j<2?.12:6.88))/dim;
                double q=1+map[6]*u+map[7]*v;
                if(q<.2){err=1e9;continue;}
                double x=(map[0]*u+map[1]*v+map[2])/q*w,y=(map[3]*u+map[4]*v+map[5])/q*h;
                err+=Math.pow(x-px[k][2*j],2)+Math.pow(y-px[k][2*j+1],2);
            }
            if(err<=250) fits.add(new Fit(map,dim,err));
        }
    }
    private static double[] corners(Ring r,double ux,double uy,double vx,double vy,double det) {
        double[] out=new double[8];
        for(int j=0;j<4;j++){
            double signU=j%2==0?-1:1, signV=j<2?-1:1,best=-Double.MAX_VALUE;
            for(int k=0;k<DIRECTIONS;k++){
                double x=r.x[k]-r.cx,y=r.y[k]-r.cy;
                double score=signU*(vy*x-vx*y)/det+signV*(ux*y-uy*x)/det;
                if(score>best){best=score;out[j*2]=r.x[k];out[j*2+1]=r.y[k];}
            }
        }
        return out;
    }
    private static void accumulate(double[][] m,double[] row,double y) {
        for(int i=0;i<8;i++){for(int j=0;j<8;j++)m[i][j]+=row[i]*row[j];m[i][8]+=row[i]*y;}
    }
    private static double[] solve(double[][] a) {
        for(int i=0;i<8;i++){
            int best=i;for(int j=i+1;j<8;j++)if(Math.abs(a[j][i])>Math.abs(a[best][i]))best=j;
            if(Math.abs(a[best][i])<1e-10)return null;
            double[] tmp=a[i];a[i]=a[best];a[best]=tmp;
            double p=a[i][i];
            for(int j=i;j<9;j++)a[i][j]/=p;
            for(int k=0;k<8;k++)if(k!=i){double d=a[k][i];for(int j=i;j<9;j++)a[k][j]-=d*a[i][j];}
        }
        double[] x=new double[8];for(int i=0;i<8;i++)x[i]=a[i][8];return x;
    }
    private String decode(BitMatrix bits) {
        if(bits==null)return null;
        try{return decoder.decode(bits).getText();}
        catch(ChecksumException | FormatException ignored){return null;}
    }
    private BitMatrix sample(Fit f,int w,int h,byte[] raw,int threshold,double dx,double dy) {
        int d=f.dim;double[] a=f.h;
        BitMatrix bits=new BitMatrix(d);
        for(int y=0;y<d;y++)for(int x=0;x<d;x++){
            double u=(x+.5+dx)/d,v=(y+.5+dy)/d,q=1+a[6]*u+a[7]*v;
            if(q<.15)return null;
            int px=(int)Math.round(w*(a[0]*u+a[1]*v+a[2])/q),py=(int)Math.round(h*(a[3]*u+a[4]*v+a[5])/q);
            if(px<0||px>=w||py<0||py>=h)return null;
            if(raw==null ? mask[py*w+px]!=0 : (raw[py*w+px]&255)<=threshold)bits.set(x,y);
        }
        // Reject most bad fits using the two alternating timing lines.
        int right=0,total=(d-16)*2;
        for(int i=8;i<d-8;i++) {
            if(bits.get(i,6)==((i&1)==0))right++;
            if(bits.get(6,i)==((i&1)==0))right++;
        }
        return right*5>=total*3?bits:null;
    }
}

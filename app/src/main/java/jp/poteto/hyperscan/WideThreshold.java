package jp.poteto.hyperscan;

import com.google.zxing.*;
import com.google.zxing.common.*;
import java.util.Arrays;

/** Low-resolution, high-contrast only: use samples from the whole view,
 * not just the centre rows/columns used by the initial ZXing histogram. */
final class WideThreshold extends Binarizer {
    private final int[] bins = new int[32];
    private int cutoff = -1;
    private BitMatrix matrix;

    WideThreshold(LuminanceSource image) { super(image); }

    private int cutoff() throws NotFoundException {
        if (cutoff >= 0) return cutoff;
        Arrays.fill(bins,0);
        byte[] y = getLuminanceSource().getMatrix();
        int total=0, allWeight=0;
        // Cyclic step three retains sparse finder modules at the outer edges.
        for(int i=0; i<y.length; i+=3) {
            int b=(y[i]&255)>>>3;
            bins[b]++; total++; allWeight+=b;
        }
        int left=0, weight=0, best=-1;
        double bestScore=-1;
        for(int b=0;b<31;b++){
            int count=bins[b];
            left+=count; weight+=b*count;
            if(count==0||left<13||total-left<13) continue;
            // Maximum separation of the two luminance bands (Otsu).
            double m0=(double)weight/left, m1=(double)(allWeight-weight)/(total-left);
            double diff=m1-m0;
            if(diff<7.0)continue;
            double score=diff*diff*left*(total-left);
            if(score>bestScore){bestScore=score;best=(int)((m0+m1)*4+4);}
        }
        if(best<0)throw NotFoundException.getNotFoundInstance();
        return cutoff=best;
    }

    @Override public BitArray getBlackRow(int row, BitArray target) throws NotFoundException {
        byte[] luma = getLuminanceSource().getRow(row,null);
        int w=getWidth(), t=cutoff();
        if(target==null||target.getSize()<w) target=new BitArray(w);
        else target.clear();
        for(int x=0;x<w;x++) if((luma[x]&255)<t)target.set(x);
        return target;
    }

    @Override public BitMatrix getBlackMatrix() throws NotFoundException {
        if(matrix!=null)return matrix;
        byte[] luma = getLuminanceSource().getMatrix();
        int w=getWidth(), h=getHeight(), t=cutoff();
        BitMatrix result=new BitMatrix(w,h);
        for(int y=0,k=0;y<h;y++)for(int x=0;x<w;x++,k++)
            if((luma[k]&255)<t)result.set(x,y);
        return matrix=result;
    }

    @Override public Binarizer createBinarizer(LuminanceSource image) { return new WideThreshold(image); }
}

package jp.poteto.hyperscan;

import java.util.Arrays;

/** Fallback transforms are applied only after the unmodified frame misses. */
final class QrRecovery {
    private final int[] histogram = new int[256];
    private final byte[] lut = new byte[256];
    private byte[] contrast = new byte[0], stretched = new byte[0];

    byte[] contrast(byte[] gray, int w, int h) {
        int area=w*h;
        Arrays.fill(histogram, 0);
        int count=0;
        for (int i=0;i<area;i+=17) { histogram[gray[i]&255]++; count++; }
        int low=percentile(count / 200 + 1), high=percentile(count - count / 100);
        int range=high-low;
        // Don't boost an already high contrast image or amplify essentially flat noise.
        if (range<5 || range>85) return null;
        int middle=(low+high)/2, gain=Math.min(8, Math.max(2, 180/range));
        for (int i=0;i<256;i++) lut[i]=(byte)Math.max(0,Math.min(255,128+(i-middle)*gain));
        if (contrast.length!=area) contrast=new byte[area];
        for (int i=0;i<area;i++) contrast[i]=lut[gray[i]&255];
        // Small Gaussian-like filter before amplifying shadows, preserving the native
        // unfiltered attempt for dense symbols and fine edges.
        for (int y=1;y<h-1;y++) for (int x=1;x<w-1;x++) {
            int i=y*w+x;
            int value=4*(gray[i]&255)+2*((gray[i-1]&255)+(gray[i+1]&255)
                    +(gray[i-w]&255)+(gray[i+w]&255))+(gray[i-w-1]&255)
                    +(gray[i-w+1]&255)+(gray[i+w-1]&255)+(gray[i+w+1]&255);
            contrast[i]=lut[(value+8)>>4];
        }
        return contrast;
    }

    private int percentile(int index) {
        for (int i=0;i<256;i++) { index-=histogram[i]; if(index<=0) return i; }
        return 255;
    }

    byte[] stretch(byte[] gray, int w, int h, boolean horizontal) {
        int ew=horizontal?w*2:w, eh=horizontal?h:h*2;
        long area=(long)ew*eh;
        if (area>2_100_000 || ew==w && eh==h) return null;
        if (stretched.length!=(int)area) stretched=new byte[(int)area];
        if (horizontal) {
            for(int y=0;y<h;y++) {
                int src=y*w, dst=y*ew;
                for(int x=0;x<ew;x++) {
                    int j=x>>1, rem=x&1;
                    int a=gray[src+j]&255, b=gray[src+Math.min(w-1,j+1)]&255;
                    stretched[dst+x]=(byte)((a*(2-rem)+b*rem+1)>>1);
                }
            }
        } else {
            for(int y=0;y<eh;y++) {
                int j=y>>1, rem=y&1, dst=y*ew;
                int lo=j*w, hi=Math.min(h-1,j+1)*w;
                for(int x=0;x<w;x++) {
                    int a=gray[lo+x]&255,b=gray[hi+x]&255;
                    stretched[dst+x]=(byte)((a*(2-rem)+b*rem+1)>>1);
                }
            }
        }
        return stretched;
    }
}

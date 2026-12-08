package com.minihome.tv;

import android.graphics.Bitmap;

/** 壁纸覆盖层淡入结束后, 把新图落到底层并清掉覆盖层 */
public class WallSwap implements Runnable {
    private final MainActivity act;
    private final Bitmap bmp;

    public WallSwap(MainActivity a, Bitmap b) {
        act = a;
        bmp = b;
    }

    public void run() {
        act.finishWallSwap(bmp);
    }
}

package com.minihome.tv;

import android.content.AbstractThreadedSyncAdapter;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.Intent;
import android.content.SyncResult;
import android.accounts.Account;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;

/** 周期同步回调: 同步调度由系统框架开机后自行恢复, 不走广播、不受 MIUI 自启动管制。
 *  只在两种时刻拉起极简桌面, 且都过 HealGate 闸门(每次开机只放行一次, 有人在看不抢):
 *  1. 刚开机(内核计时 <5 分钟)且本次开机还没拉起过;
 *  2. 系统真休眠过(休眠累计量突然变大)后的第一次同步。
 *  2015 老系统的 HOME 键写死指向旧桌面, 这是唯一能在开机后把极简桌面送到前台的手段。 */
public class SyncStub extends AbstractThreadedSyncAdapter {

    private static final long FRESH_BOOT_MS = 5 * 60 * 1000L;
    private static final long SLEEP_GAP_MS = 3 * 60 * 1000L;
    /** 开机头两分钟只有系统自己的声音(信号源/开机画面), 照常拉起; 不算"有人在看" */
    private static final long FIRST_CHANCE_MS = 120 * 1000L;
    private final Context mCtx;

    public SyncStub(Context c) {
        super(c, true);
        mCtx = c;
    }

    public void onPerformSync(Account account, Bundle extras, String authority,
            ContentProviderClient provider, SyncResult result) {
        try {
            heal();
        } catch (Throwable ignored) {
        }
    }

    private void heal() {
        long nowElapsed = SystemClock.elapsedRealtime();
        // 休眠累计量: elapsedRealtime 含休眠时间, uptimeMillis 不含, 差值变大 = 系统真睡过。
        // 同步停摆、时钟跳变都不会让这个差值变化, 不会误判。
        long sleepNow = nowElapsed - SystemClock.uptimeMillis();
        SharedPreferences sp = mCtx.getSharedPreferences("home", Context.MODE_PRIVATE);
        long sleepLast = sp.getLong("sync_sleep", sleepNow);
        sp.edit().putLong("sync_sleep", sleepNow).commit();
        boolean woke = sleepNow - sleepLast > SLEEP_GAP_MS;
        boolean popped = HealGate.popped(mCtx);
        boolean freshBoot = nowElapsed < FRESH_BOOT_MS && !popped;
        android.util.Log.i("MiniWall", "elapsed=" + (nowElapsed / 1000) + "s bootId="
                + (HealGate.bootId().length() > 0 ? "ok" : "none") + " popped=" + popped
                + " freshBoot=" + freshBoot + " woke=" + woke);
        if (!freshBoot && !woke) return;   // 本次开机已拉起过 / 不是刚开机: 绝不打扰
        if (nowElapsed >= FIRST_CHANCE_MS && HealGate.mediaActive(mCtx)) {
            android.util.Log.i("MiniWall", "skip: 媒体正在播放, 不抢前台");
            return;
        }
        HomeOwner.setup(mCtx);
        Intent it = new Intent(mCtx, MainActivity.class);
        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        mCtx.startActivity(it);
        HealGate.mark(mCtx);
        android.util.Log.i("MiniWall", "拉起极简桌面");
    }
}

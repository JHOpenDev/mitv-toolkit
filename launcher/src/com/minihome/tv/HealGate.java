package com.minihome.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.SystemClock;

/** 开机自愈的统一闸门: 无论谁触发(周期同步 / 广播), 每次开机只放行一次。
 *  v48/v49 的教训: 自愈没有"已拉起"记忆, 开机后 5 分钟内每分钟把桌面强拉到前台,
 *  把正在播放的投屏/应用全踢掉 —— 就是用户看到的"闪退"。 */
public class HealGate {

    /** 拉起后给桌面这么长时间到场确认, 超时才算没拉成(允许重试) */
    private static final long CONFIRM_MS = 20 * 1000L;
    private static final long BOOT_TOL_MS = 20 * 1000L;

    /** 本次开机是否已经拉起过桌面: 桌面已到场, 或刚拉起还在确认期内 */
    public static boolean popped(Context c) {
        SharedPreferences sp = sp(c);
        if (sameBoot(c, "heal_seen", sp)) return true;   // 桌面到过前台(自愈拉的或用户自己开的)
        if (!sameBoot(c, "heal_mark", sp)) return false;
        return SystemClock.elapsedRealtime() - sp.getLong("heal_mark_elapsed", 0) < CONFIRM_MS;
    }

    /** 拉起成功后记账 */
    public static void mark(Context c) {
        putBoot(c, "heal_mark");
        sp(c).edit().putLong("heal_mark_elapsed", SystemClock.elapsedRealtime()).commit();
    }

    /** 桌面自己报到: 我已经到前台了 */
    public static void seen(Context c) {
        putBoot(c, "heal_seen");
    }

    /** 有东西正在出声(视频 / 音乐 / 投屏) */
    public static boolean mediaActive(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.isMusicActive();
    }

    private static void putBoot(Context c, String key) {
        sp(c).edit().putString(key, bootId())
                .putLong(key + "_wall", System.currentTimeMillis() - SystemClock.elapsedRealtime())
                .commit();
    }

    /** 记录是不是本次开机留下的 */
    private static boolean sameBoot(Context c, String key, SharedPreferences sp) {
        String id = bootId();
        if (id.length() > 0) return id.equals(sp.getString(key, ""));
        // 读不到 boot_id 的系统: 退回按"本次开机的墙钟起点"判断
        long bootWall = System.currentTimeMillis() - SystemClock.elapsedRealtime();
        return Math.abs(bootWall - sp.getLong(key + "_wall", Long.MIN_VALUE / 4)) < BOOT_TOL_MS;
    }

    /** 内核每次开机随机生成的身份串; 个别系统不给读, 返回空串 */
    static String bootId() {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream("/proc/sys/kernel/random/boot_id");
            try {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 64; i++) {
                    int b = in.read();
                    if (b <= 0 || b == '\n') break;
                    sb.append((char) b);
                }
                return sb.toString();
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return "";
        }
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }
}

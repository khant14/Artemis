package com.limelight.binding.video;

import android.content.Context;
import android.util.Log;


/**
 * Perf-test builds only: runtime switches set over adb by broadcast, so pacing strategies and
 * codec parameters can be A/B tested within one live stream. Defaults apply in normal builds.
 */
public final class PerfExperiments {
    /** -1 = use the build's default, otherwise force a specific strategy. */
    static volatile int pace = -1;
    /** Runtime codec parameters (exp.txt lines "vp:name=int"), applied via setParameters on change. */
    static volatile java.util.Map<String, Integer> codecParams = java.util.Collections.emptyMap();
    static volatile int generation;
    static volatile int timeoutUs = 2000;
    static volatile boolean forceH264;
    /**
     * Vsync slotting: deadline margin, and after how many frames spent a refresh behind to
     * catch up (one skipped frame). Tuned on a Helio G99: repeated frames 7% -> 2% for ~2.5 ms.
     */
    static volatile int marginUs = defaultMarginUs();
    /**
     * Snapdragon 8 Gen 2 (AYN Thor, 120 Hz): SurfaceFlinger presents a frame about 6 ms after it is
     * queued, well before the deadline its frame timeline predicts, so slots can be targeted
     * 2.5 ms earlier. Measured 14.9 -> 11.8 ms frame-ready to on screen, stutter 0.8% -> 1.1%.
     */
    static int defaultMarginUs() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            String soc = android.os.Build.SOC_MODEL;
            if ("QCS8550".equalsIgnoreCase(soc) || "SM8550".equalsIgnoreCase(soc)) return -2500;
        }
        return 500;
    }
    static volatile int catchUp = 30;
    /** Stream FPS multiplier override (exp "warp=N"), 0 = use settings. */
    public static volatile int warp;
    /** Configure-time decoder keys (exp.txt "vk:name=int"); take effect on the next stream start. */
    static volatile java.util.Map<String, Integer> configKeys = java.util.Collections.emptyMap();

    private static android.content.BroadcastReceiver receiver;

    /**
     * Switch over adb:
     *   adb shell am broadcast -a com.limelight.PERF_EXP --es exp "pace=1;vp:some.key=1"
     */
    static synchronized void start(Context context) {
        if (!com.limelight.BuildConfig.PERF_PROBE || receiver != null || context == null) return;
        receiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context c, android.content.Intent intent) {
                String exp = intent.getStringExtra("exp");
                String prefs = intent.getStringExtra("prefs");
                if (prefs != null) {
                    applyPrefs(c, prefs);
                    return;
                }
                c.getSharedPreferences("perf_exp", Context.MODE_PRIVATE).edit().putString("exp", exp).apply();
                apply(exp);
            }
        };
        android.content.IntentFilter filter0 = null;
        apply(context.getSharedPreferences("perf_exp", Context.MODE_PRIVATE).getString("exp", null));
        registerReceiverCompat(context, filter0);
    }

    private static synchronized void apply(String exp) {
        {
            {
                int newPace = -1;
                marginUs = defaultMarginUs();
                catchUp = 30;
                forceH264 = exp != null && exp.contains("h264=1");
                warp = 0;
                java.util.Map<String, Integer> newParams = new java.util.TreeMap<>();
                java.util.Map<String, Integer> newKeys = new java.util.TreeMap<>();
                if (exp != null) {
                    for (String line : exp.split(";")) {
                        line = line.trim();
                        try {
                            if (line.startsWith("pace=")) newPace = Integer.parseInt(line.substring(5).trim());
                            else if (line.startsWith("to=")) timeoutUs = Integer.parseInt(line.substring(3).trim());
                            else if (line.startsWith("mar=")) marginUs = Integer.parseInt(line.substring(4).trim());
                            else if (line.startsWith("cu=")) catchUp = Integer.parseInt(line.substring(3).trim());
                            else if (line.startsWith("warp=")) warp = Integer.parseInt(line.substring(5).trim());
                            else if (line.startsWith("vp:") && line.indexOf('=') > 3) {
                                int eq = line.indexOf('=');
                                newParams.put(line.substring(3, eq).trim(), Integer.parseInt(line.substring(eq + 1).trim()));
                            }
                            else if (line.startsWith("vk:") && line.indexOf('=') > 3) {
                                int eq = line.indexOf('=');
                                newKeys.put(line.substring(3, eq).trim(), Integer.parseInt(line.substring(eq + 1).trim()));
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                }
                pace = newPace;
                codecParams = newParams;
                configKeys = newKeys;
                generation++;
                Log.i("ArtemisPerf", "experiments: " + describe());
            }
        }
    }

    /**
     * Writes app settings for the next stream start, so they can be A/B tested over adb:
     *   adb shell am broadcast -a com.limelight.PERF_EXP --es prefs "'b:checkbox_ultra_low_latency=true;s:frame_pacing=latency'"
     * b: boolean, s: string, i: int, ss: comma-separated string set, rm: remove. "dump" logs all settings.
     */
    private static void applyPrefs(Context c, String spec) {
        android.content.SharedPreferences sp = android.preference.PreferenceManager.getDefaultSharedPreferences(c);
        if (spec.trim().equals("dump")) {
            for (java.util.Map.Entry<String, ?> e : new java.util.TreeMap<>(sp.getAll()).entrySet()) {
                Log.i("ArtemisPerf", "pref " + e.getKey() + "=" + e.getValue());
            }
            return;
        }
        android.content.SharedPreferences.Editor ed = sp.edit();
        for (String line : spec.split(";")) {
            line = line.trim();
            int colon = line.indexOf(':'), eq = line.indexOf('=');
            if (colon < 0) continue;
            String type = line.substring(0, colon);
            String key = (eq > colon ? line.substring(colon + 1, eq) : line.substring(colon + 1)).trim();
            String val = eq > colon ? line.substring(eq + 1).trim() : "";
            try {
                switch (type) {
                    case "b": ed.putBoolean(key, Boolean.parseBoolean(val)); break;
                    case "s": ed.putString(key, val); break;
                    case "i": ed.putInt(key, Integer.parseInt(val)); break;
                    case "ss": ed.putStringSet(key, val.isEmpty() ? new java.util.HashSet<String>()
                            : new java.util.HashSet<>(java.util.Arrays.asList(val.split(",")))); break;
                    case "rm": ed.remove(key); break;
                    default: continue;
                }
                Log.i("ArtemisPerf", "pref " + type + ":" + key + "=" + val);
            } catch (NumberFormatException ignored) {}
        }
        ed.commit();
    }

    private static void registerReceiverCompat(Context context, android.content.IntentFilter unused) {
        android.content.IntentFilter filter = new android.content.IntentFilter("com.limelight.PERF_EXP");
        Context app = context.getApplicationContext();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
        Log.i("ArtemisPerf", "experiments receiver registered");
    }

    static String describe() {
        StringBuilder sb = new StringBuilder("pace=").append(pace);
        if (pace == 3) sb.append(",to=").append(timeoutUs);
        if (pace == 4) sb.append(",mar=").append(marginUs).append(",cu=").append(catchUp);
        if (forceH264) sb.append(",h264");
        if (warp > 0) sb.append(",warp=").append(warp);
        for (java.util.Map.Entry<String, Integer> e : codecParams.entrySet()) {
            String k = e.getKey();
            sb.append(',').append(k.substring(k.lastIndexOf("vdec.") >= 0 ? k.lastIndexOf("vdec.") + 5 : 0)).append('=').append(e.getValue());
        }
        if (!configKeys.isEmpty()) sb.append(",cfg=").append(configKeys.toString().replace(" ", ""));
        return sb.toString();
    }
}

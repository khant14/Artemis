# AYN Thor (Snapdragon 8 Gen 2 / QCS8550) latency notes

Build: `./gradlew assembleNonRoot_gameRelease -PdeviceTarget=sd8g2 -PsideBySide` (Artemis Fast,
com.limelight.sd8g2.noirfast) or `-PperfTest` (Artemis Perf, com.limelight.sd8g2.noirperf).

Measured 2026-12-12, 1080p 120 FPS game stream, Apollo host, frame ready -> on screen from
`dumpsys SurfaceFlinger --latency` (the app's own onFrameRendered times are not real present
times on Qualcomm):

| Setting | Decode | Ready -> screen | Stutter |
|---|---|---|---|
| Lowest latency, Thor slot timing (default in this build) | 2.3 ms | 10.7 ms | 1.1% |
| Lowest latency, Pocket Micro slot timing | 2.4 ms | 14-15 ms | 0.6-1.3% |
| Instant release, no slotting | 2.3 ms | 6.2-6.6 ms | 12-21% (frames lost) |
| Balanced pacing | 2.0 ms | 17.4 ms | 0.6% |
| AV1 / HEVC / H.264 | 2.3 / 2.4 / 2.5 ms | | |
| Ultra Low Latency off | 6.2 ms | | |
| Thread tweaks + ADPF off | 2.5 ms | 11.5 ms | 1.1% |
| Bitrate 28 vs 50 Mbps | no difference | | |

No root, so SurfaceFlinger timing can't be changed; it is already short (10.3 ms at 120 Hz,
hardware composition).

Root: the Thor ignores debug.sf.*.sf.duration (SF duration stays 10.33 ms at 120 Hz, likely set by the Qualcomm display extension), and restarting SurfaceFlinger blanks both screens for a long time. Not worth doing.

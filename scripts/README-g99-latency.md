# Helio G99 (AYANEO Pocket Micro) display latency scripts

Run with **AYANEO Settings > Device > Root Script**. That runner executes each line as a
separate root command (no variables, loops or comments), so these files are one command per line.

| Script | Effect | Measured |
|---|---|---|
| `g99-sf-set.sh` then `g99-sf-restart.sh` | SurfaceFlinger duration 27.6 ms -> 20 ms, then restarts the Android UI (~20 s; wireless debugging turns off) | frame release -> on screen 35.6 -> 28.2 ms avg, no extra missed frames |
| `g99-sf-set-fast.sh` then `g99-sf-restart.sh` | 16.7 ms instead of 20 ms | not recommended: GPU composition misses the deadline, frames show a refresh late and stutter more |
| `g99-gpu-floor.sh` | Pins GPU at 700 MHz | no measurable latency change; not recommended (battery) |

Everything is undone by a normal reboot, so re-run both SF scripts after each boot.
To undo the GPU floor without rebooting: `echo -1 > /proc/gpufreqv2/fix_target_opp_index`.

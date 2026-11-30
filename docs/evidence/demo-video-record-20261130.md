# Demonstration video: production record (2026-11-29 and 2026-11-30)

The video file is not stored in the repository (about 104 MB). This record gives what it contains and how it was made, so that the uploaded copy can be checked.

| Item | Value |
|---|---|
| File | `ScholarChain-50K-demo-FINAL.mp4` |
| sha256 | `6edd267f05d362c0682387ba10bf86553c0d06292c6f3c5ba6eefbffeb9f6948` |
| Duration | 17 min 9 s (1029.3 s) |
| Format | H.264 2560x1440 30 fps, AAC mono 48 kHz, 103,810,643 bytes |
| YouTube link | https://youtu.be/V3u_WQumSrY (unlisted; supplied by the owner, who reported on 2026-11-29 that it plays; the orchestrator did not open it) |

How it was made. The owner recorded 12 screen captures (clips 01 to 11, with clip 10 recorded in two parts) from a terminal, following `VIDEO-SCRIPT-v2` (an operator script kept outside the repository). The orchestrator joined them with ffmpeg: each clip was scaled to fit 2560x1440 with black padding (no stretching) and re-encoded, a 2-second title card was put before each numbered clip, and the segments were concatenated in order 01 to 11. The original clips were not modified.

Two clips were recorded without sound and received a voice-over recorded afterwards by the owner while watching the capture: clip 03 ("A real phase record") and clip 09 ("A live query against the stores"). The voice tracks were laid on the unchanged picture with no time shift. The owner listened to both and confirmed that the voice matches the picture. No speed change was applied by the joiner; whether the owner sped up any waiting time inside a clip is not recorded here.

Content map (start time in the joined video): 01 introduction 0:02, 02 agent workflow 0:56, 03 phase record 2:35, 04 dataset 3:46, 05 Hadoop tests 4:44, 06 Spark and R4 6:36, 07 pipeline plan 7:33, 08 results of run 39 8:41, 09 live query 10:12, 10 cleanup and inventory 11:41, 11 limits and conclusion 15:13.

What the video shows live and what it reads from stored evidence, according to the script that the owner followed (the orchestrator checked the picture of clip 03 only and the sound levels of all clips; it did not watch the other clips). Live, per the script: the agent-file validator, the guard fixture replay, the guard probe, the read-only query of the stores of run 39, the destroy of the stores of runs 39 and 37, and the inventory. Read from stored evidence of run 39 (not rerun in the video): the Hadoop, Spark and R4 stages and the pipeline log. The video does not show an elasticity measurement; items 19 and 20 of the demonstration list are not covered.

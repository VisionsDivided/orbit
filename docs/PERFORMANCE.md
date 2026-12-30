# Performance on a TV

Measured 2026-12-29 on a Sony BRAVIA (Android 12, 32-bit, 3 GB), release builds, Shows page. Scrolling: the same 30-odd
arrow presses through the rows, twice, read with `dumpsys gfxinfo`. Opening: cold start on a screen recording.

| | 0.1.0 of November | Rust core only | Backdrop painted once, app compiled |
|---|---|---|---|
| Typical frame (50th) | 44 ms | 44-46 ms | 17-18 ms |
| 95th percentile | 65 ms | 133-150 ms (not compiled) | 44-61 ms |
| Janky frames | 22-24 % | 28-30 % (not compiled) | 10-11 % |
| GPU, typical | 22 ms | 22 ms | 12 ms |
| Launch to rows on the right page | about 1.1 s, after a jump from Home | about 1 s | about 0.5 s |

What mattered:

- **The backdrop** was four full-screen gradients, a saved layer and three scrims in every frame. `BackdropBake` paints
  it once per title. New full-screen gradients or `saveLayer` calls behind moving content bring the problem back.
- **Compile after a sideload.** `adb install` leaves the app uncompiled until the TV's nightly job:
  `adb shell cmd package compile -m speed -f io.github.visionsdivided.orbit`.
- **StartCache** keeps the last Home, Movies and Shows pages, so a start does not wait for the server.
- The debug build takes about four times as long to its first frame (1.3 s against 0.34 s): never judge speed with it.
- **Accessibility services.** Any of them, even a launcher's that only watches the Home button, made Compose describe the
  whole screen after every change: about 40 % of the guide's work. `ScreenReaders` leaves the screen undescribed unless a
  service can read it (TalkBack and the like still get everything).

Live TV guide, same evening and TV, the same arrow presses (few frames each, so read these as rough):

| Janky frames | Before | After, second pass |
|---|---|---|
| Down the channel names | 48 % | 12 % |
| Up and down the programmes | 67 % | 15 % |
| Forward in time (every row changes) | 75 % | 44 % |

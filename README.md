# Paddle

A one-bit brick game for the Light Phone III, where the scroll wheel is the paddle knob: the kind of controller the first home consoles came with. Five boards, and then it's over.

<p align="center">
  <img src="screenshots/serve.png" width="240" alt="Board one, ready to serve">
  <img src="screenshots/play.png" width="240" alt="The ball in play">
</p>

- **Move** with the scroll wheel, the volume keys, or by sliding a finger anywhere on the screen: the paddle follows how far you slide, like a trackpad, so your finger never covers it. The middle button pauses.
- **Serve** by pressing the wheel, tapping the field, pressing the camera button or **SERVE**.
- Five original boards; dotted bricks take two hits. Three lives. Clear all five and the game ends; your best score is kept.
- Drawn in 1-bit pixels on a faint LCD grid, with square-wave blips that follow the ringer volume.

## Privacy

No account, no tracking, no analytics, no ads, no network access and no permissions.

## License

MIT, see `LICENSE`.

## Build

This repo holds only the `tool/` module. Copy it into a checkout of [light-sdk](https://github.com/lightphone/light-sdk), replacing its `tool/`, then:

```sh
./gradlew :tool:testDebugUnitTest :tool:assembleRelease
```

---

More tools for the Light Phone III: [lp3.sevgjan.dev](https://lp3.sevgjan.dev)

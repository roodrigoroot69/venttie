# Assets

The POC ships **no binary assets**. Sprites are drawn programmatically
(`ui/Sprites.kt`) and sounds are synthesized (`audio/SoundPlayer.kt`), so the
project runs with zero fabricated GIFs/WAVs while staying trivially swappable.

To use real art/audio later, drop files here and point the loaders at them:

| State / cue | Expected file (replace the placeholder) |
|-------------|------------------------------------------|
| idle        | `sprites/idle.gif`      |
| working     | `sprites/working.gif`   |
| happy       | `sprites/happy.gif`     |
| error       | `sprites/error.gif`     |
| alert       | `sprites/alert.gif`     |
| success     | `sounds/success.wav`    |
| error       | `sounds/error.wav`      |
| attention   | `sounds/attention.wav`  |
| tray icon   | `icon/tray.png`         |

`PetState.animationAsset()` / `PetState.sound()` already define these logical
paths. Replace `Sprites.render(...)` with a resource/GIF loader and
`SoundPlayer.render(...)` with a clip loader — no other code changes.

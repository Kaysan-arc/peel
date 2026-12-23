# How Peel works

All the code is in [`app/src/main/java/app/peel/stickers`](../app/src/main/java/app/peel/stickers). It is plain Java with Android views.

## From a file to a sticker

```mermaid
flowchart LR
  A[Photo, GIF, WebP] --> D[Frames, 512 x 512]
  B[Video] --> D
  C[Telegram .tgs or .webm] --> D
  D --> E[Your edits]
  E --> F[WebP under the size limit]
  B --> G[Ogg Opus sound]
  F --> H[Pack on the phone]
  G --> H
  H --> I[WhatsApp]
```

| Step | Class |
|---|---|
| Runs a whole job in the background and reports progress | `PackJob` |
| Finds out what a file is and turns it into frames | `StickerConverter` |
| Reads a video once from front to back, which is quicker than jumping to each frame | `VideoFrames` |
| Reads see-through VP9 video, where Android's own reader drops the transparency | `WebmAlphaDecoder` |
| Crops, turns, trims and writes text. The preview and the result use the same code. | `Edit`, `EditView`, `EditActivity` |
| Writes still and moving WebP | `WebpWriter` |
| Takes a video's sound and evens out the volume | `StickerSound` |
| Writes the Ogg file. Android's own writer stores wrong times, and WhatsApp rejects those. | `OggOpus` |

`WebpWriter` tries lower quality first, then fewer frames, until a moving sticker is below 490 KB. Frames that don't change become one longer frame, and only the part of a frame that isn't see-through is stored. A sticker that already fits the rules is used as it is.

## Packs

- `PackStore` keeps packs on the phone. A change is written to a new folder first, and the old one stays until the new one is complete.
- Editing a built-in pack saves a copy that takes the place of the original.
- `Undo` copies the packs that are about to change, and keeps the last 10 steps.
- `Backup` writes your packs to one zip file. Loading it never overwrites a pack that has changed since.
- `StickerContentProvider` hands the packs to WhatsApp. Its column names and addresses are fixed by WhatsApp, so don't change them. When a pack changes, its version goes up, which tells WhatsApp to load it again.

## Telegram

`TelegramClient` takes the pack's name out of the link. Without a key it asks fstik.app's public catalogue. If the pack isn't public there, Peel asks for a bot key, and from then on it uses Telegram's own API. A key that Telegram rejects is forgotten.

## Themes

- `Look` lists the themes: name, scene, sky and hill colours.
- `res/values/looks.xml` has the colours of text, cards and buttons.
- `SkyView` paints the sky, moon and hills. What stands still is painted once and kept, and only the moving parts are drawn for each frame.
- `World` has the scenes that are more than hills under a moon, such as the pond and the city.
- `Glass` makes the buttons. On Android 13 and newer a small shader bends what is behind them. Older phones get the same shape and light without the bending.

### Add a theme

1. Add an entry to `Look`, with an existing `Art` or a new one.
2. Add its style to `looks.xml` and its name to `app_strings.xml`.
3. For a new `Art`, draw it in `World`: `whole()` if it fills the screen, otherwise `behind()` and `inFront()`.

The chooser shows every entry of `Look` by itself.

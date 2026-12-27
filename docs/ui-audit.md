# UI audit

Made on 27 December 2026 at commit `d52e37d`, before anything was changed. Line numbers are of that commit.
What replaces all of it is in [Tokens.kt](../app/src/main/java/com/mira/player/ui/Tokens.kt); `TokensTest` fails if a screen goes around it.

## Summary

| What | Found | Allowed from now on |
|---|---|---|
| Spacing values | 26 different, 20 of them outside the scale | 4, 8, 12, 16, 24, 32 |
| Text styles | 10 Material styles with 6 sizes, no font of its own | 1 font, 5 sizes, 2 weights |
| Hard-coded colours | 33 hex values, plus white and black at 12 strengths | one palette, one accent |
| Corner radii | 8, 10, 12, 14, 16, 18, 22, 24, 26 and full | 4 artwork, 8 controls, full for play, none on rows |
| Icon sizes | 15, 20, 22, 24, 28, 30, 34, 44, 56 and 52% of the button | 16, 24, 32 |
| Icon sources | Material Icons Rounded, plus 4 hand-drawn ones of another set | Material Symbols Sharp, filled, one weight |
| Gradients | 1 over every video, 4 in the optional light beside the picture | none in the interface |
| Things that press | 4 kinds of text button, 3 of icon button, 3 of text field | one of each |

## Spacing outside the scale

| Value | Where |
|---|---|
| 1 | Learning 95 |
| 2 | Cards 44, CleanUpPage 66, Home 199, Panels 212 |
| 3 | Timeline 158 |
| 5 | Learning 100 |
| 6 | Cards 96 97 116, CleanUpPage 86, Home 324 338 508, Learning 100, Panels 145 386, PlayerScreen 483, Timeline 158 |
| 7 | Cards 44, Panels 373 |
| 9 | WordPanels 122 |
| 10 | Cards 79 96 109, Home 362, MorePanels 193, Panels 113 130, PlayerScreen 478 508 509 561 641 643, PosterCards 71, Timeline 158, WordPanels 68 85 160 202 |
| 13 | PlayerScreen 560 |
| 14 | Home 199 254 344 354 558, Learning 92, Panels 188 384, PcPages 208, PlayerScreen 461, PosterCards 90, WordPanels 98 |
| 18 | Home 324, Learning 105, Panels 145, PlayerScreen 508 |
| 20 | PcPages 95, PlayerScreen 461 560 |
| 26, 28 | PlayerScreen 366 451 516 530 535, SettingsPage 117 |
| 36, 56, 84 | PlayerScreen 571 525 370 |
| 90, 104, 112 | Home 344, PcPages 172, PlayerScreen 322 366 559 |

## Text

`headlineSmall` 1, `titleLarge` 3, `titleMedium` 5, `titleSmall` 4, `bodyLarge` 4, `bodyMedium` 7, `bodySmall` 19, `labelLarge` 16, `labelMedium` 4,
`labelSmall` 2 uses. The title of a video is `bodyMedium` on a card, `titleSmall` in a row and on a large card, `bodyMedium` again when cleaning up.
Notes under a setting are `bodySmall` in the settings and `bodyMedium` in the player. Times have no fixed width, so the timer moves while it runs.

## Colours

- Theme: 32 hex values for two themes, tinted red, with coral (`#FF8562`, `#B8401C`) as the accent.
- Around it: `#1C1A1C` at 55, 75, 92 and 94% in PlayerScreen and Learning, white at 30, 35, 60, 70, 75 and 80%, black at 35, 50, 60, 65, 75 and 88%.
- The accent is on headings, icons of folders and PCs, buttons, times, notes and tiles, so it no longer says what is active.
- White text at 70 to 80% over a gradient: less than 4.5:1 over a bright picture.

## Corners

8 (label on a picture), 10 (words, time of the preview), 12 (small picture), 14 (picture in a row, preview, line), 16 (rows), 18 (cards, tiles, fields),
22 (large card), 24 (line card), 26 (panels, next episode), full (nearly every button, search, answers, labels).
Rows of a list have round corners although nothing can be seen of them until they are pressed.

## Icons

Rounded for the app, sharp Material ones for the floating window and the notification (`ic_play`, `ic_pause`, `ic_back`, `ic_on`), an outlined eye as the
app's icon. Play is drawn at 24, 30 and 41 dp.

## Screens and their states

| Screen | Loading | Empty | Error | Not allowed |
|---|---|---|---|---|
| Home | blank | text only | **missing** | asks, but **does nothing** once Android stopped asking |
| Search | – | text only | – | – |
| Folder, collection, show | blank | text only | – | – |
| A link | **no place for it**, only by pasting it in the search | **missing** | only in the player | – |
| PCs | line | text | – | – |
| Folder on a PC | line | text only | good | good |
| Private | blank | text only | dialog | good |
| Clean up | says "Comparing" with the empty icon | text only | **missing** | – |
| Player | circle | – | good | said to be damaged |
| Bookmarks, details | blank | blank | – | – |

## What makes it look generic

- A search pill, rows of rounded cards and coral accents: any app could look like this.
- Labels and ticks lie on the pictures, a play sign lies on the largest one.
- Controls float as grey bubbles in the middle of the video, over a gradient that darkens all of it.
- Tiles, answers, buttons and panels are all rounded boxes inside rounded boxes.
- Every setting has a sentence in the accent's neighbourhood; nothing leads the eye.

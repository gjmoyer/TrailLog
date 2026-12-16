# TrailLog assets

TrailLog bundles its typeface and illustration so both work offline.

## Typography

[Plus Jakarta Sans](https://github.com/google/fonts/tree/main/ofl/plusjakartasans)
by the Plus Jakarta Sans Project Authors is bundled as a
[variable font](../app/src/main/res/font/plus_jakarta_sans.ttf).
The [SIL Open Font License](../app/src/main/assets/licenses/PlusJakartaSans.txt)
ships with the app.

## Alpine valley

The [panorama](../app/src/main/res/drawable-nodpi/alpine_valley.webp)
appears in the monthly summary, on the recorder before a location fix,
in the theme previews and on the widget. The summary anchors the artwork
at the right so the sun and summit stay in view as the window changes size.
All labels and metrics are rendered by the app.

The built-in image generator produced the illustration from the prompt below.
The original was encoded as WebP at quality 89 for Android.

<details>
<summary>Illustration prompt</summary>

```text
Use case: illustration-story
Asset type: full-bleed panoramic landscape art for an outdoor journal, wide 2.5:1 horizontal aspect ratio. Image only.
An original screen-printed alpine national park poster illustration. A sunlit, sharply silhouetted, snow-streaked mountain massif on the RIGHT, seen across successive layers of pine-covered foothills, a slender winding river reflecting the sunlight in the valley at bottom right, and a few beautifully cut tall foreground firs framing the far right edge. One distinct soft apricot golden sun disk above the mountains in the right third. Minimal wisps of clouds. Bold graphic shapes with hand-cut angular edges, very subtle tactile fine ink grain, editorial illustration with great depth. Limited palette of deep pine and dark blue spruce greens, lighter dusty jade and pale mint ridges, cream-tipped mountains and golden peach sun. Mood of stillness, early morning adventure. Asymmetric panoramic composition is important. All the focal detail (sun, bright sky, tallest peaks, river) is concentrated between 60% and 93% of the width, comfortably within the frame. The LEFT 45% is very dark, quiet forest green negative space, a large shadowed pine forest slope sloping down to the valley at right, atmospheric tonal layers, no high contrast objects. Lighter sky on upper right only. No lettering of any kind, no logos, no symbols, no people, no frames, no border, no rounded corners, no mockups, no UI, no type.
```

</details>

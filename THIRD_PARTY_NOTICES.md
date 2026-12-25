# Third-party notices

## TV Home Universal glass material

The following glass-material implementation is adapted from the MIT-licensed project
[Frangga11/tv-home-universal](https://github.com/Frangga11/tv-home-universal), source revision
`1c57fa905bfa76a0b0e8e8593d5efd7d1d97d33e`:

- `DockGlassDrawable.java` material layers, gradients, sweep reflection and rim composition,
  adapted into `UniversalGlassDrawable.java`.
- `GlassMenu.background()` panel shade/layer composition and `GlassControls.surface()`
  idle-control surface, adapted into `UniversalGlassMaterial.java`.

Copyright (c) 2026 Mihir Gupta

MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Recitation of the prayer for breaking the fast

`launcher/app/src/main/assets/doa-berbuka.ogg` was supplied by the project's owner, then trimmed, levelled and
converted to Ogg. Source: the YouTube channel mediumislam (<https://www.youtube.com/@mediumislam>), "Doa Buka Puasa
Ramadhan Dzahaba Dzoma u", 4 April 2023 (<https://www.youtube.com/shorts/TUUPgnEousc>). The page names no reciter and
no licence for reuse. Permission has been asked for and, as of 25 December 2026, not yet received; the owner chose to release 1.0.2 with
the recording meanwhile. The answer is to be recorded here, and the recording replaced if it is no. It is not covered by this project's licence.

## Interface sounds

The guided setup's opening (`guide_opening.ogg`) is synthesised for this project by `tools/guide-sounds/opening.py`.

The three sound packs (PlayStation 5, PS2 System and Nintendo Switch) were taken from TV Home Universal by Mihir Gupta and trimmed, levelled and converted to Ogg for Dempo Home. Their
source files are listed in [docs/SOUND-SOURCES.json](docs/SOUND-SOURCES.json). These recordings, and the console
and game names and trademarks, remain with their respective rights holders; they are not covered by this
project's MIT licence, and no separate licence to redistribute them has been verified. Inclusion does not imply
endorsement.

## Place search

Typing a place name on the Location screen searches OpenStreetMap data through the Nominatim service
(https://nominatim.openstreetmap.org), within its usage policy: the app names itself, searches only when
OK is pressed and at most once a second. Place data © OpenStreetMap contributors, available under the Open
Database License (https://www.openstreetmap.org/copyright); the screen shows this credit beside the results.
The chosen place's altitude comes from the Open-Meteo elevation API (https://open-meteo.com), which also
serves the weather.

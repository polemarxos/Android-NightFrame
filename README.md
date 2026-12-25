# NightFrame

A night sky planner for photographers, for Android 10 and newer. Find the Milky Way core, follow the Moon, catch golden and blue hour, and never miss an eclipse, a blood moon or a meteor shower.

All sky calculations run on the phone (Astronomy Engine), for your exact location. Only the cloud forecast (Open-Meteo, no account) and the map tiles (OpenStreetMap) use the internet.

<p>
<img src="store/screenshots/1.png" width="240"> <img src="store/screenshots/2.png" width="240"> <img src="store/screenshots/3.png" width="240">
</p>

## Features

**Tonight**
- Night sky score (0–100) from darkness, moonlight and the hourly cloud forecast, with an hour-by-hour chart and the next 7 nights
- Sunrise and sunset with their directions, golden hour, blue hour, civil / nautical / astronomical twilight, day length
- Moon phase, moonrise and moonset, the Milky Way window, visible planets and what's coming up
- Any date: step through days or pick one from the calendar

**Moon**
- Phase, % lit, moon age, distance, position
- Month calendar with the Moon drawn for every night
- Next phases and the next 12 full moons with their names (Wolf Moon, Harvest Moon…), **supermoons**, **micromoons** and **blue moons**
- Upcoming lunar eclipses (blood moons)

**Milky Way**
- When the galactic core is up in a dark sky, the moon-free part, the best moment, its height and direction
- Chart of the core and Moon heights through the night over the darkness of the sky
- The season: a year of nights checked, month by month, and the best nights (tap one to plan it)

**Events**
- Solar and lunar eclipses for the next 10 years: total, annular, partial, penumbral, blood moons; local start / maximum / end times, how much of the Sun is covered, and whether you can see it; the centre of the eclipse path on the map
- Meteor showers (Quadrantids, Lyrids, Eta Aquariids, Perseids, Orionids, Leonids, Geminids…) with the peak time, the meteors per hour you can expect, the Moon and the best hour
- Planets tonight (rise, set, best time, direction, brightness, constellation) and close pairings of the Moon and planets for the next 4 months

**Planner**
- Map (OpenStreetMap): drop a pin at your shooting spot and see the lines to sunrise, sunset, moonrise, moonset and the Milky Way core
- Time slider showing where the Sun, Moon and core are at any moment
- **Sky finder** (the **AR** button in the bottom bar): choose the Moon, the Milky Way core, the Milky Way band or a meteor shower's radiant (where its meteors seem to come from, with example trails) and hold up the phone; arrows at the screen edges and "Turn right 40° · Tilt up 15°" directions guide you to it, now, at moonrise, at the core's best time, at full darkness or when the radiant is highest. The drawn sky shows the real sky for that moment: twilight and moonlight, the Milky Way glowing with its dark Great Rift, thousands of faint stars, constellations and the horizon
- The real shape of the Milky Way glows over the camera picture; or switch to a drawn night sky with stars, constellations, the Milky Way, the Moon and the Sun

**Widgets and alerts**
- Four resizable home screen widgets: **Moon phase** (1×1 to 4×2), **Tonight's sky** (score, sunset, golden hour, Milky Way, Moon; taller: next full moon and eclipses), **Eclipses & events** (pictures of how the next solar and lunar eclipse, full moon and meteor shower will look, with dates and countdowns; also a compact strip) and **Full moon & eclipse** (the next full moon and solar eclipse, and whether you can see it from where you are; from 2×1 up). Events are always sorted by date. Each widget has its own settings (opens when you add it, on long-press → settings, or from Settings → Home screen widgets): background colour and opacity, text colour, corners, text size, what it shows (the events widget can show pictures only, with dates and days left), date or countdown, its own location, what a tap opens, and the refresh rate. Widgets also refresh just after midnight, after a restart and every half hour; on Xiaomi phones switch on Autostart and set Battery to No restrictions (buttons in the widget settings)
- Pictures of how each eclipse will look from where you are, and small planet pictures
- Alerts: a good night for photos (with the cloud forecast), full moon rise, eclipses (the day before and an hour before), meteor shower peaks, golden hour (optional)

**Languages**
- English and Greek (Ελληνικά), in the app, the widgets and the alerts

**Other**
- Location from the phone (no Google services needed) or picked on the map
- Updates itself from GitHub Releases

## Accuracy

Positions and times come from [Astronomy Engine](https://github.com/cosinekitty/astronomy) (MIT licence, by Don Cross), accurate to about a minute for rise/set and eclipse times. Golden hour is the Sun between −4° and +6°, blue hour between −6° and −4°. A supermoon here is a full moon closer than 363,000 km.

## Build

```
./gradlew testDebugUnitTest assembleRelease
```

Store screenshots and the layout check (Robolectric): `./gradlew testDebugUnitTest -Pscreenshots --tests '*Screens*'`.
Icons: `python3 tools/make_icon.py`. Publishing to the Agora store: `python3 tools/publish_agora.py --store <BoardGames-Android> --apk NightFrame.apk`.

Every push to `main` builds and tests; a new version in `app/build.gradle.kts` is released automatically with the APK and screenshots.

## Credits

- Sky calculations: Astronomy Engine © Don Cross, MIT licence (`app/src/main/java/io/github/cosinekitty/astronomy/`)
- Cloud forecast: [Open-Meteo](https://open-meteo.com)
- Map: © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, via osmdroid
- Stars, constellations and the Milky Way outline: [d3-celestial](https://github.com/ofrohn/d3-celestial) © 2015 Olaf Frohn, BSD licence (`app/src/main/assets/sky/`, rebuilt with `tools/make_sky_data.py`)

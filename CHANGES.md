# Changes

## 1.9.1
- Widgets refresh reliably: just after midnight, after a restart, an app update or a time change, and every half hour, besides the background scheduler (which Xiaomi/HyperOS can hold back)
- Widgets never show past events or "in -1 days"; a meteor shower stays through its peak night, then the next one shows
- Widget settings and Settings → Widgets: a note with buttons for Battery "No restrictions" and (Xiaomi) Autostart when the phone may hold back refreshes
## 1.9.0
- New AR button in the bottom bar: opens the sky finder full screen (Moon from the Moon page, the core from the Milky Way page, else the last target)
- Milky Way page: the two "Find…" buttons are gone (use AR)
- Bottom bar: compact, all six labels share one size and always fit
## 1.8.0
- Meteor showers: "Where the meteors come from" on each shower opens the sky finder on its radiant, with example trails; new Meteors target in the finder ("Best time" = radiant highest on the peak night)
- Drawn sky made realistic: sky colour by Sun height (twilight glow towards the Sun), moonlight, haze near the horizon, the Milky Way as a soft glow from real data (with the Great Rift) instead of flat shapes that could show inverted, thousands of faint stars, star colours and glow, stars fading in twilight/moonlight/low down, Moon and Sun glow, low hills
- Greek reviewed: modern constellation names everywhere, grammar fixes (constellations, radiant, "ύψος 41°"), clearer wording, no accents on capitals, decimal commas, finder fits at the largest text size
## 1.7.1
- Eclipses & events widget (pictures only): can now be made much thinner, down to about 110 dp, instead of jumping to a single picture. Very thin sizes use smaller pictures and the date without the weekday, so nothing is cut
## 1.7.0
- Eclipses & events widget: new "pictures only" look. In its settings, turn off Title and Names next to pictures to show just each picture with its date and days left; it then also fits narrow sizes and shows more rows
- Event names in that widget shrink to fit instead of splitting a word
## 1.6.0
- Widget settings for every widget: background colour, opacity (0–100%), text colour, corners, text size, what it shows, date/countdown, its own location, what a tap opens
- Widget refresh rate: 30 min, 1 h, 3 h or 6 h
- Settings → Home screen widgets lists your widgets with a Customise button
## 1.5.0
- Full moon & eclipse widget can now be much smaller: a one-row 4×1 size (both dates side by side) and a tiny 2×1 size (two pictures with days left)
- Eclipses & events widget: events are now sorted by date, soonest first
## 1.4.0
- New widget "Full moon & eclipse": the next full moon and the next solar eclipse, whether you can see it from where you are (and when the next one you can see is)
- Eclipses & events widget: pictures of how each event will look instead of names, and a new compact strip size (four pictures with dates)
- Pictures of how every eclipse will look from where you are: total (with corona), ring of fire, partial with the real covered part, blood moon, partial and penumbral lunar
- Small planet pictures (Mercury, Venus, Mars, Jupiter, Saturn) instead of coloured dots; meteor shower picture
- Greek: no more words cut in half; shorter date in the date bar; "Σχέδιο" tab name

## 1.3.0
- Greek translation of the whole app, widgets and alerts (Settings → Language: phone's language, English or Ελληνικά); dates follow the language
- New widgets, redesigned: Moon phase (1×1, 2×2 and wide), Tonight's sky (score, sunset, golden hour, Milky Way, Moon; taller sizes add the next full moon and eclipses) and the new Eclipses & events widget (next solar and lunar eclipse, full moon, meteor shower)
- Widget dates are never cut: they get their own column and shrink to fit
- Real previews in the widget picker, in English and Greek
- Tonight page: "Coming up" now shows the next solar and the next lunar eclipse separately
- Sky finder: buttons fit on narrow screens and in Greek

## 1.2.0
- Sky finder: new "Band" target that guides you to the brightest part of the Milky Way you can see now (Cygnus, Cassiopeia, Auriga… or the core in summer), or at full darkness
- The real shape of the Milky Way glows over the camera picture
- New drawn night sky: switch between Camera and Sky to see stars, constellations, the Milky Way, the Moon and the Sun, even without the camera
- Arrows no longer hide under the buttons or text; the Moon / Core / Band choice moved into the bottom card
- When the target is far behind you, the arrow points the way to turn
- "Find the Milky Way band" button on the Milky Way page

## 1.1.0
- New Sky finder instead of the AR view: pick the Moon or the Milky Way, and arrows at the screen edges guide you to it, with "Turn right / Tilt up" directions and a green "Right in front of you" when you're on it
- Sky finder can also show where the Moon will rise and where the Milky Way core is at its best time tonight
- "Find in the sky" buttons on the Moon and Milky Way pages
- Moon pictures: the shadowed part is now clearly visible, so a nearly full moon no longer looks full
- Dates and day names are always in English, like the rest of the app

## 1.0.0
- First version: Tonight page with a night sky score from the cloud forecast, sun times, golden and blue hour, twilight
- Moon: phase, moonrise and moonset, month calendar, full moons with names, supermoons, micromoons and blue moons
- Milky Way: tonight's core window and best moment, night chart, the season and the best nights of the year
- Events: solar and lunar eclipses (blood moons) with local times, meteor showers, planets and close pairings
- Planner: map with sun, moon and Milky Way directions, time slider and an AR sky view
- Two home screen widgets and alerts for good nights, full moon rise, eclipses, meteor showers and golden hour

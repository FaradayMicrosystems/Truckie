# Changelog

Since 1.14b (beta) versions are X.Y plus a stage letter: a alpha, b beta, c release candidate, none
once stable; Y goes up with every release, and a small fix may add a third number (1.15.1b). Up to 0.14.1 they were X.Y.Z (X primary releases, Y
features, Z fixes and looks). Every change ships straight from `main`. Sections marked
"experimental" are older test builds (letter e).

## v1.22 — 2026-12-18

- **Map beside the stops on wide screens.** When Truckie's window has room for two phone-width
  columns (phone turned sideways, a square or wide split-screen window, a tablet), the stops list
  stays pinned on the left and the live map fills the right half. On a tablet using the whole
  screen the map gets two thirds; the stops third never gets narrower than a phone, so the
  next-stop card reads the same. Switches live as the window is resized. Phone portrait is
  unchanged (map behind the Map button).
- **End shift asks first: "Clear all stops too?"** Two smaller buttons side by side, "Yes, clear"
  (end the shift and clear the stops) and "No, keep" (end the shift, keep the stops), with a big blue
  "✕ Cancel" underneath that keeps the shift going, so a stray tap mid-day is harmless. The GPS log
  and Work history are kept either way.
- **Stop list a notch smaller.** Addresses 15 sp (was 17), slimmer rows and number badges, so more
  of the run fits on screen. The next-stop card is unchanged.

## v1.21.1 — 2026-12-18

- **Km to do fixed: it was far too high on city runs.** The road route behind "km to do" wasn't
  allowed to turn around at a stop, so after every drop it had to drive on and find a way back
  (sometimes along a motorway beside the stop). One run showed 108 km for about 23 km. It may now
  turn around at stops, like a real driver. The stop order (Optimize) was never affected, and
  neither are the GPS-logged km in Work history.
- **No more 10% buffer.** "Km to do" is back to the plain route distance (1.20.3's +10% is gone),
  and the "Charge here" line uses plain road km too. The 30% dotted line stays as the only warning.

## v1.21 — 2026-12-18

- **EV range and a "Charge here" line.** Tapping Start/Continue in the shift pop-up now asks
  "What's your estimated range?": punch in the km on the dash (Skip keeps today's earlier one).
  Truckie takes off the km you've driven since (from the shift log), walks your to-do stops in order
  by road plus the 10% buffer, and draws a thick light-blue dotted "⚡ Charge here · ~98 km left"
  line under the last stop that keeps you above 30% of the range you typed. Already under 30%, it
  shows "⚡ Charge now" above the next stop. No line when the whole run fits. Works for any vehicle,
  since the reference is whatever you type. A range typed on another day doesn't count.

## v1.20.3 — 2026-12-18

- **Km to do includes a 10% buffer.** The "142 km to do" heading now shows the road distance
  through the stops still to do plus 10% (the offline "~" guess too), since real driving runs a bit
  over the route. Handy for keeping a range reserve at the end of the day. The time left isn't
  changed by this.

## v1.20.2 — 2026-12-18

- **Time left instead of a finish time.** The shift readout (main screen and map bar) now shows
  just "1:06 left": driving time to go by road (plus 15% for the van) plus a flat 15 minutes for
  each stop still to do. The clock-time "Done ~2:15 pm" is gone, and so is the switch to today's
  average per stop.
- **It counts down as you drive.** Before, it only changed when a stop was ticked off. Now the time
  since the road time was worked out comes off the drive part, redrawn on every GPS update (about
  every 5 seconds on shift, and at least every 15 seconds), and the road time is fetched again every
  minute once you've moved 300 m (no more often, so the free route server doesn't block Truckie).

## v1.20.1 — 2026-12-18

- **Finish time can't show a time in the past any more, and shows the time left.** It reads like
  "Done ~2:15 pm · 1:06 left". The clock it counts from now lives in the app itself, moves on every
  30 seconds and every time Truckie comes back on screen, and the phone's real clock is checked
  again each time it's drawn. If the sum ever came out earlier than now, it shows now instead.
  A unit test pins the result against a fixed Brisbane clock.

## v1.20 — 2026-12-18

- **Deliveries per day and per hour in Work history.** Tap a day: under its shifts you now see
  time on shift, how many deliveries you did, and deliveries per hour (deliveries ÷ time on shift;
  a shift still on counts up to now). Pickups aren't counted as deliveries.
- The count lives in a **new `drops` table** in the trip log (one row per stop ticked off, with its
  type). The database upgrade only adds that table: nothing already saved is changed or deleted.
  Undo / put back takes the tick away again, as before.
- Days before 1.20 had no delivery count, so they show "Stops done (before 1.20)" (pickups
  included) and the per-hour from that. On the day you update, only ticks after the update count
  as deliveries.

## v1.19.2 — 2026-12-18

- **Finish time no longer lands in the past.** It could show "Done ~11:12 am" at 12:34 pm: the
  time it counted from could get stuck while Truckie sat behind Maps or the screen was off. It now
  reads the real clock every time it updates, and refreshes when you come back to Truckie.
- **10 minutes per stop to start.** The finish time allows 10 minutes at each stop still to do
  until 3 stops are done today, then switches to your real average per stop for the day. The
  drive part is unchanged (road time plus 15% for the van).

## v1.19.1 — 2026-12-18

- **Voice keeps the whole address.** Saying "258 Leitchs Road Brendale" sometimes sent you to the
  middle of Leitchs Road or the middle of Brendale. Three causes, all fixed:
  - The phone writes "St." / "Rd." or puts a full stop where you pause ("258 Leitchs Road.
    Brendale."), and Truckie split there, so the suburb became a stop of its own. A full stop now
    only starts a new stop when what follows looks like a new address (a number, "next", "pick
    up"…), not a suburb, state or postcode.
  - A longer pause made the phone hand over the street and the suburb as two separate bits. An
    address that ends in a street type ("…Road", "…St") or is just a number now waits up to 6
    seconds for the rest before it's added.
  - When the lookup didn't know the house number it answered with the street or suburb only, and
    Truckie saved that answer as the address, which is what Navigate sends to Google Maps / Waze.
    Now answers with the house number you said come first (OpenStreetMap is asked too), and if
    none has it Truckie keeps the address as you said it, so Maps / Waze find the house themselves.
    The pin on Truckie's map is then only near it.

## v1.19 — 2026-12-18

- **Shift readout on the map.** With a shift on, the map's navy top bar shows today's km, drive
  time and stop time in its upper right, so the numbers stay in view while the map is open.
- **Estimated finish time.** The shift readout (lower left on the main screen, and on the map bar)
  gains a line like "Done ~3:45 pm": driving time left through every stop still to do, in list
  order, plus time at each of those stops. Drive time comes from the road route (stretched 15% for
  a van, since the free route server assumes a car with no traffic), or a 40 km/h guess offline.
  Time per stop is today's average once 2 stops are done (kept between 2 and 20 min), 5 min before
  that. Updates as you tick stops off, move, or every 30 s.

## v1.18.2 — 2026-12-17

- **Optimize from GPS or from first in run.** New choice in the ⋮ menu. "Optimize from GPS" works
  as before: the nearest stop to you by road becomes stop 1. "Optimize from first in run" keeps the
  stop at the top of the list as stop 1 and orders the rest by road distance from it, so dragging a
  stop to the top and tapping Optimize starts the run there, even from the middle of the area (no
  GPS needed). The Optimize button's second line shows which one is on.

## v1.18.1 — 2026-12-17

- **The whole run scrolls into view again.** Since 1.18 the GPS badge and the shift readout in the
  lower left sat on top of the last stops, so the end of a long run couldn't be scrolled clear of
  them. The list now leaves room for however tall those badges are, plus a margin, and the keyboard
  no longer double-counts the nav bar.

## v1.18 — 2026-12-16

- **Shift log survives updates and restarts.** Installing an update or restarting the phone stops
  Android's GPS logging, and Android won't let Truckie restart it alone. Now, if a shift was on, a
  "Shift log paused: tap to keep logging" notification pops up straight away: one tap and it carries
  on, no need to open Truckie. Opening Truckie mid-shift also restarts the log every time. Saved
  days and shifts were never lost in updates (the log database hasn't changed since 1.16).
- **Shift readout on screen.** While a shift is on, a small box in the lower left (under the GPS
  badge) shows today's km, drive time and stop time, e.g. "84.2 km / Drive 3:12 / Stop 1:05".

## v1.17.4 — 2026-12-16

- **Title bar always comes back.** Closing the map, or a list too short to scroll, now always brings
  back Truckie's title bar with Map, Optimize and ⋮. It could stay slid away before, taking those
  buttons with it.

## v1.17.3 — 2026-12-16

- **Map takes the whole app again, with its own top bar.** Tap Map and it fills Truckie's window (its
  half in split screen). Truckie's title bar and tabs are swapped for a navy map bar with a white ✕,
  the title and the legend. The bar sits below the phone's status bar and the map can't draw over it,
  so the ✕ is always in plain sight. Back closes it too. (Replaces 1.17.2's half-screen panel.)

## v1.17.2 — 2026-12-16

- **Map is a panel, not a cover.** Tapping Map opens it in the top half of Truckie's screen, under the
  tabs, with your list still there below it. The title bar stays put, so "Hide map" (where Map was) and
  the ✕ on the map are always in plain sight. Back closes it too.
- The map can no longer draw over the rest of the screen (it was spilling over the ✕ and the header).

## v1.17.1 — 2026-12-16

- **Map works in split screen.** The map now opens inside Truckie's own half instead of a separate
  pop-up window, which Android sized for the whole screen. It fills exactly Truckie's half, and when
  you drag the divider or fold/unfold the phone it resizes and re-fits your stops (until you pan or
  zoom it yourself). The ✕ and Back still close it.
- Resizing Truckie in split screen no longer restarts the app screen, so the map and list keep their place.

## v1.17 — 2026-12-16

- **"Stop" ends voice entry**, same as "done". Say it on its own, or at the end ("12 Smith St, stop").
  "Next stop", "new stop" and names like "Truck Stop" or "Bus Stop" still don't end it.
- **Start/Continue opens the mic.** Tapping Start/Continue on the shift pop-up starts listening for stops
  straight away, no 🎤 tap needed. If you say nothing for 20 seconds it quietly turns off. (Not with
  "Voice: check list before adding" on; tap 🎤 then, as before.)
- **Mic turns off after 30 seconds of quiet**, every time, 🎤 taps included (was 5 minutes).
- **Tabs: Run and Work history.** Swipe left or right to change tab; it loops round. Or tap the tab.
- **Work history.** Every shift that ends (End shift, or by itself after 3 hours parked) is a row with
  its date and the km driven, from GPS. Each date shows one total and the stops done that day (removed
  stops never count); tap it to see that day's shifts. Rows are never merged or rewritten, so two
  shifts on one day stay two rows under one total.
- **Tap a map pin to copy its address.** It's copied straight away ("Address copied"), and a pop-up
  offers Navigate or Copy address.

## v1.16 — 2026-12-15

- **Out of beta.** Truckie is stable now, so versions drop the letter: 1.16. Installs on any 1.x
  beta update to it as normal.
- **Shifts and the day summary.** Truckie now logs your driving from GPS: km driven, driving time,
  time stopped (between your first and last drive), stops of 2 min+, stops ticked off, first and last
  move, average and top speed. It lives in its own database, apart from the stop list, so deleting or
  clearing stops never touches it.
  - A pop-up with two big buttons, **Start/Continue** and **End shift**, shows when you open Truckie,
    when the last stop is done and when you clear the stops. Start/Continue starts (or keeps) logging
    in the background, with a notification showing today's km. Closing Truckie keeps it logging.
  - **End shift** closes that shift's row and shows the day summary. It never deletes or overwrites:
    an accidental End shift just gives you two shifts that add up.
  - ⋮ > **Day summary**: ◀ ▶ through every day logged, each shift's times and km, the last 7 days'
    total, and Share as text.
  - GPS jitter is filtered out: readings worse than ±30 m are dropped, a parked phone wandering a few
    metres adds nothing (25 m minimum move), glitch jumps over 250 km/h are ignored, and gaps over 3
    minutes count no time.
  - Under the two buttons: "Remember to do your logbook before and after your shift."
  - **End shift = end of the day:** all GPS stops, auto-complete's watcher included, so Truckie uses
    no battery until the next Start/Continue. Auto-complete only runs during a shift.
  - Every reading is saved as it comes in. Days split at midnight. A forgotten End shift ends itself
    after 3 hours parked, to save the battery.

## v1.15.1b — 2026-12-11

- **Distance leads the heading.** The to-do heading now reads "142 km to do (12)" instead of a
  separate "142 km to go" beside the done counter. "~" still marks the straight-line guess with no
  signal; with no distance yet it stays "To do (12)".

## v1.15b — 2026-12-11

- **Distance to go.** Beside "3 of 15 done" the to-do heading now shows how far there is left to
  drive, e.g. "142 km to go": from where you are through every stop still to do, in the order on
  screen, by road (OSRM). With no signal it shows a straight-line estimate with a "~". It updates
  when stops are done, added or moved, and as you drive (at most every 90 s, only after 300 m+).
  Just a label: nothing to tap.
- **CSV export and import.** ⋮ > "Share to-do stops (CSV)" sends the run (order, type, address,
  lat, lng) to Sheets, Drive, Gmail or any app. Fix it by hand, then ⋮ > "Import stops from CSV…",
  or open/share the CSV to Truckie from any app. Choose Replace (the file becomes the to-do list,
  done stops stay under Done) or Add to end. Rows without lat/lng are looked up by address; the
  order column sorts the rows.

## v1.14b — 2026-12-09

- **Beta.** Truckie is now in beta, and versions are two numbers plus the stage letter (1.14b).
  Installs on 0.14.1 or older update to it as normal. (This build went out for a few minutes as
  1.13b; that release is withdrawn, and 1.13b installs update to 1.14b.)
- **Solid orange truck.** "You are here" on the map is now a solid orange truck with a white edge,
  much easier to spot than the outline.

## v0.14.1 — 2026-12-09

- **Orange truck.** "You are here" is now a little orange outline truck, side on, instead of the green
  disc, so it can't be mistaken for a stop pin.

## v0.14.0 — 2026-12-08

- **You are here.** The map now shows a little green truck where you are, live while the map is open
  (GPS, updates every few seconds), and the opening zoom fits the truck in with all your stops.
- **✕ to close the map.** A round ✕ in the upper left closes the map and takes you back to the list.
  The title and legend no longer share one row, so nothing gets squashed or pushed off screen in a
  narrow split-screen half.

## v0.13.0 — 2026-12-08

- **Copy address.** Tap a stop in the list: "Copy address" sits right under "Navigate here" and puts
  the address on the clipboard, with an "Address copied" note.
- **Map view.** New **Map** button in the title bar shows every stop still to do on an OpenStreetMap
  map (free, no key): pickups are yellow pins, drop-offs blue, numbered in driving order, and it zooms
  to fit them all as it opens. Tap a pin for its address; pinch to zoom.
- **New defaults.** Auto-complete on arrival is now on, with a 1:00 stop timer and a 250 m zone.
  Phones that already have Truckie switch to these once; change them in ⋮ as before and they stick.
  "Open Maps by itself" needs Android's OK, so Truckie asks once ("Let Truckie open Maps by itself?").
- **Split screen setup, step by step.** "Start split screen from full screen" now explains what to tap
  instead of dropping you in Accessibility settings, including Android 13+'s "Allow restricted
  settings" step for apps installed from a download, with App info and Accessibility buttons.

## v0.12.1 — 2026-12-07

Full release of everything tested on experimental since v0.6.0 (the last test build was v0.12.1e).
Highlights: the whole screen scrolls as one list with a foldable next-stop card (0.7), Maps/Waze opens
in the other half of split screen (0.8, plus an optional helper from full screen in 0.11), and voice
stops: say your stops hands-free, Truckie keeps listening until you say "done" and tags pickups and
deliveries (0.9 to 0.12). Details for each step are below.


- **Google Play, automatically.** Every experimental build now uploads itself to Play's Internal testing,
  and a main build to Closed testing (or, later, Production as a draft you send for review). It switches on
  once the `PLAY_SERVICE_ACCOUNT_JSON` secret is set; until then nothing changes. Steps in
  docs/google-play/PLAYBOOK.md, which works for any of Aurora's apps.
- **Play build drops the split-screen helper.** Play only allows accessibility services for disability
  support, so the Play version hides "Start split screen from full screen". The GitHub APK keeps it.
- Store listing, privacy policy and data safety answers updated for voice stops.

## v0.12.0 — experimental, released in v0.12.1

- **Voice waits for you.** Truckie now listens itself instead of opening the phone's voice pop-up, which
  gave up after a second or two of quiet. A pause, a cough or a "didn't catch that" just opens the mic
  again, so it keeps listening until you say **"done"** (or "stop", "that's it"), tap **Stop** on the
  new listening card, leave Truckie, or say nothing for 5 minutes. Each stop also gets up to 6 seconds of
  quiet before it counts as finished. First time, Truckie asks for the microphone; say no and you get
  the old pop-up. The check-list mode still uses the pop-up.
- **Say "pick up" or "delivery" to tag stops.** "Pick up", "pickup", "pick-up", "picked up" and
  "delivery", "deliver (to)", "drop off" now start a new stop as well as tag it, so *"pick up 258 Leitchs
  Road Brendale delivery 207 Todds Road Lawnton"* is two stops: a pickup, then a delivery. "Next" and
  "then" still work too; a stop with no tag word is a delivery.

## v0.11.0 — experimental, released in v0.12.1

- **Split screen from full screen.** Phones ignore "open in the other half" while Truckie is full screen,
  so Maps still covered it. New optional helper: **⋮ > Start split screen from full screen** opens
  Android's Accessibility settings; turn on **Truckie split screen**. Then Navigate on a full-screen
  Truckie presses Android's split-screen button for you and opens Maps or Waze in the other half.
  The helper reads nothing on screen. If the phone refuses, Maps opens the old way, so Navigate still works.

## v0.10.0 — experimental, released in v0.12.1

- **Hands-free voice stops.** Tap **🎤** once, then just keep talking: each stop you say is looked up
  and added to the end straight away (best match), and the mic opens again by itself. Say a few at once
  with "next" between them if you like. Say **"done"** (or "stop", "that's it"), or close the mic, to
  finish; you can also end with *"…12 Smith St, done"*. Truckie then says how many it added and names
  any it couldn't find, so you can type those in. Stops land in the order you said them, even while
  lookups catch up. Want the v0.9 check list back? **⋮ > Voice: check list before adding**.

## v0.9.0 — experimental, released in v0.12.1

- **Add several stops by voice.** With the add box empty, tap **🎤** and say your stops in one go with
  **"next"** (or "then", "next stop") between them, e.g. *"12 Smith Street Newtown, next 40 King Street
  Penrith, next pickup 5 Depot Road Erskine Park"*. Truckie shows a check list of what it found: tap a
  row for the next match, **✎** to retype a misheard one, **✕** to drop it, or the **Pickup** chip to
  flip it. **Add all** puts them on the end in the order you said them. **🎤 Add more** keeps going.
  Start a stop with "pickup" to make it a pickup (or turn on Pickup before tapping 🎤 to make them all
  pickups). Plain "and" and commas don't split, since addresses carry them. Uses the phone's own voice
  typing: no microphone permission, no API key.

## v0.8.0 — experimental, released in v0.12.1

- **Split screen: Truckie stays on screen.** With Truckie in split screen (or a pop-up window) beside
  Google Maps or Waze, Navigate now opens the nav app in the **other half** instead of over Truckie.
  If the nav app is already open in the other half, Truckie hands it the next stop there. Same for
  auto-complete's "Open Maps by itself" and the notification's Navigate button. On by default; turn off
  with **⋮ > Split screen: Maps in other half** if your phone acts up. If the phone refuses, Truckie
  falls back to opening Maps the old way, so Navigate always works.

## v0.7.0 — experimental, released in v0.12.1

- **The whole screen scrolls as one.** The next-stop card, the add-stop box and every stop are now one
  list, so the run gets the room on any window size, including split screen and pop-up windows.
- **Title bar slides away** as you scroll down the run and comes back as soon as you scroll up.
- **Smaller next-stop card.** Shorter Navigate and green buttons (64 instead of 80 high), address on two
  lines. Tap **▴ Fold** to fold it to one slim line with the address and small **Navigate** and
  **Done ✓** buttons. Truckie remembers your choice, and starts folded in a short window.
- **Easier to read stops:** bigger address text, a numbered round badge (amber for pickups), and the
  next stop in bold. Done stops are one grey line each with a tick.
- **Progress bar:** "12 of 30 done" over the list.
- **Add-stop row is one line:** the Pickup switch now sits inside the address box.

- **Android Auto: works with sideloaded installs again.** Android Auto 17+ only lists apps installed by
  Google Play, so Truckie must be installed with the installer set to `com.android.vending` (Shizuku +
  Install with Options, or `adb install -i`). New **⋮ > Android Auto: check setup** says whether this
  install qualifies and how to fix it. **Update now** on a qualifying install opens the APK in Install
  with Options, so an update doesn't hide Truckie from Android Auto again. (Z bump: a compatibility fix.)
- **Google Play build** (for Android Auto, which hides sideloaded apps). Every build now also makes
  `truckie-v…-play.aab`, the file to upload in Play Console > Internal testing. The Play copy updates
  through Google Play only (no GitHub update check, no install permission), as Play requires.
  Listing text, Play Console answers and a privacy policy are in `docs/google-play/`.
- Targets Android 16 (API 36), which Google Play requires for new apps. Build tools updated to match.

## v0.6.0 — 2026-11-06

Full release of everything tested on experimental (the last test build was `v0.5.3e+41`).

- **Experimental builds are now `e` versions** (`v0.5.3e+40`), and every experimental APK is named with
  its version (`truckie-v0.5.3e-build40.apk`), so a download can never be mistaken for another build.
  The app shows the same version. The fixed link is now the page
  https://github.com/FaradayMicrosystems/truckie/releases/tag/experimental, which holds only the newest
  APK. Older `a` builds update to the `e` builds normally.

- **Two release channels.** `main` is stable (v0.5.2 for now) and only changes on a full release.
  All new work goes to `experimental`, and each change there publishes a pre-release such as
  `v0.5.3a+28` (alpha of 0.5.3, build 28). Stable installs only ever update to stable releases.
  Experimental installs update to newer a/b/c builds, and to the stable release once it ships.
- Build numbers come from GitHub, so any newer APK installs over any older one on either channel.
- **GPS test indicator** (lower left, while auto-complete is on): a small location crosshair that is
  **yellow** outside the next stop's arrival zone and **green** inside it, with the distance, or the
  **2:00 countdown** while you're stopped in the zone. Lets you see auto-complete working while testing.
- **Stop timer** in the ⋮ menu (under Arrival zone): how long you stay stopped in the zone before the
  stop is ticked off. 1:00, 1:30, 2:00 (default), 2:30 or 3:00. The GPS indicator counts down from it.
- **Arrival zone is now 250 m by default** (choices 100 / 150 / 250 m), because big industrial sites put
  the parking well away from the address. A saved 50/75 m setting moves to 250 m.
- The rolling `latest` debug build is retired: the newest experimental pre-release replaces it.
- The first experimental build went out as `v0.6-exp.27`, numbered wrongly: it is 0.5.3 alpha
  (a behind-the-scenes change is a Z bump). It still updates to the `v0.5.3a+…` builds.

## v0.5.2 — 2026-11-05

- **Reverted v0.5.1's "Android Auto only" navigation.** Navigate opens Maps or Waze on the phone
  again, same as v0.5. In v0.5.1, a phone connected to Android Auto refused to navigate whenever
  Truckie wasn't open on the car screen, and Android Auto currently hides Truckie, so Navigate did nothing.

## v0.5.1 — 2026-11-05

- **Android Auto only navigation.** While the phone is connected to Android Auto and Truckie is open
  on the car screen, **Navigate** on the phone (and auto-complete's next stop) sends the route to the
  car screen. Google Maps no longer pops up on the phone.
  - Connected but Truckie not opened on the car screen yet: the phone says to open Truckie there
    once, and doesn't open Maps.
  - Not connected to Android Auto: Maps or Waze opens on the phone, same as before.

## v0.5 — 2026-11-05

- **Auto-complete on arrival** (⋮ menu, off by default). Stopped within 75 m of the next stop for
  2 minutes = the same as tapping **That one's done! Let's ride!**: the stop is struck out and
  navigation to the next stop opens after 5 seconds.
  - Never fires early: only the next stop is watched, the vehicle must have driven (15 km/h+)
    towards it first, GPS readings worse than ±30 m are ignored, and moving faster than 7 km/h or
    leaving the zone resets the 2-minute clock.
  - **Undo** on the notification puts the stop back, and it won't fire again until you drive off.
  - **Arrival zone** 50 / 75 / 100 m in the ⋮ menu.
  - **Open Maps by itself** (⋮ menu, Android's "Display over other apps") lets Truckie open the next
    stop while Maps is in front. Without it, tap **Navigate** on the notification.
  - Android Auto: the car screen shows **Navigate to next stop?**, and the Done alert shows on the car screen.
  - A small "Auto-complete is on" notification shows while it watches GPS, with **Turn off**.
- Truckie now asks for notification permission (Android 13+) for the Undo alert.

## v0.4.2 — 2026-11-04

- **Check for updates** now says exactly what happened: you're up to date (and which release is
  the latest), GitHub couldn't be reached, or GitHub refused the update token (with what to fix).
- The green button now reads **That one's done! Let's ride!** for pickups and deliveries, on the phone and in Android Auto.
- **Optimize by drive time removed** (hidden, code kept behind `Features.OPTIMIZE_BY_DRIVE_TIME`).
  It gave bad orders in real use: the free OSRM server has no live traffic, so drive time chases
  highways and zig-zags. Optimize now always uses **road distance**, and the ⋮ menu toggle is gone.
- **One permanent signing key** (in `signing/`, private repo), so from now on updates install over
  the old app. Uninstall a pre-v0.4.2 build once before installing this one.
- README fixed: install links now point at the Releases page (the old direct link 404s when not
  signed in to GitHub), the signing steps match how it works now, and the update check is described.

## v0.4.1 — 2026-11-04

- **Optimize chains by road:** from where you are, it goes to the nearest stop, then from that stop
  to the nearest one left, and so on. (Before, every stop was measured from your position only.)
- **Choose what "nearest" means** in the ⋮ menu: **Optimize by drive time** (default) or
  **Optimize by road distance**. Truckie remembers your choice.
- The **Optimize** button is wider and shows the mode underneath ("by drive time" / "by road distance").
- One road lookup covers all stops. With no signal it falls back to straight-line distance and says so.

## v0.4 — 2026-11-04

- The next-stop card now has two big pill buttons side by side, so they're easy to tell apart:
  - **Navigate** on the left: blue with white text (shows which app it opens).
  - **Delivery completed?** / **Picked up?** on the right: green.
- Android Auto uses the same colours and order.
- **Undo optimize** in the ⋮ menu puts the stops still to do back in the order you added them
  (this also undoes any dragging). Done stops stay done.
- "Navigate to next stop?" with the 5-second countdown is unchanged.

## v0.3.1 — 2026-11-04

- **Fix:** Navigate sent Google Maps / Waze the coordinates Truckie had looked up, and those
  sometimes pointed at the middle of the suburb instead of the house. Navigate now sends the
  address itself, so Google Maps / Waze find it (phone and Android Auto). Stops entered as
  `lat,lng` still navigate to those exact coordinates.

## v0.3 — 2026-11-04

- **Android Auto:** Truckie shows up on the car screen.
  - Home: the next stop with **Delivery completed?** (or **Picked up?**) and **Navigate**.
  - After a stop: **Navigate to next stop?**, which opens navigation after 5 seconds unless you tap **No**.
  - **Undo** brings back the stop you just completed. **Stops** lists the stops still to do; tap one to navigate there.
  - Phone and car share one list, so a stop ticked off in the car is ticked off on the phone.
  - In the car, navigation opens in Android Auto's default navigation app.
- Adding and dragging stops stays on the phone (Android Auto doesn't allow typing or dragging).
- Sideloaded apps only appear in Android Auto with **Unknown sources** turned on in its developer settings.

## v0.2 — 2026-11-04

- Stops stay in the order you add them, until you move them.
- **Hold and drag:** hold a stop for half a second and it lifts (with a buzz). Drag it anywhere in
  the list and let go. The stops in between shift up or down, and the numbers update.
- **Optimize** now sorts the stops still to do nearest to farthest from where you are, by road
  distance (straight-line when there's no signal). It needs location turned on.
- "Make next stop", "Move up" and "Move down" are gone from the stop menu; dragging replaces them.
- The full route solver from v0.1 is kept in the code, switched off in `Features.kt`.

## v0.1 — 2026-11-03

First build: the routing loop.

- Add stops by typing an address (or pasting lat,lng or a Google Maps link). New stops always go
  on the end of the list, in the order you add them. Tick "Pickup" to mark a pickup.
- **Optimize** re-orders the stops still to do, starting from where you are. It uses road drive
  times when there is signal and straight-line estimates when there isn't. It never runs by itself.
- The next stop is shown in large type with one big **Delivery completed?** (or **Picked up?**) button.
  The stop is struck out into the Done list, where **Restore** puts it back.
- After each stop, **Navigate to next stop?** counts down from 5 and then opens Google Maps (or Waze)
  already driving to it. Tap **No** to stay in Truckie.
- Tap any stop to navigate there, make it next, move it up or down, switch pickup/delivery, or remove it.
- Menu: choose Google Maps or Waze, check for updates, clear all stops for a new day.
- On launch, Truckie checks GitHub for a newer release and offers **Update now / Later**.

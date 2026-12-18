# Droid Repo (POC)

![Droid, Drive, Sound & light, Routines and Workshop screens](docs/screens.png)

An Android controller for Galaxy's Edge Droid Depot droids, built on community reverse engineering. Kotlin + Jetpack Compose, minSdk 31, no network access, no accounts.

## What it does

Five screens sit on the bar along the bottom (a rail down the side when the phone is sideways): **Droid**, **Drive**, **Sound & light**, **Routines** and **Workshop**. The app opens on Droid. The droid's drawing, its name and whether it's connected stay across the top; tap the name to pick another droid or claim one. Everything you set up rather than play with is in the Workshop, a short menu where each row shows what it's set to and opens a page of its own: your droids, motors and wiring, dome lights, driving, gamepad, backdrop, part art, beacons and the console. A routine that's running, or a beacon on air, shows in a strip above the bar on every screen, with its Stop.

- **Droid**: the droid, drawn from its build sheet on the backdrop you picked, with what's known about it. Swipe across the drawing to turn the dome, or use the three dome keys under it. The key in the drawing's corner shares it as a card. **Edit build** swaps the keys for the parts picker right there, with the drawing above following each change until you save or cancel. Below the dome keys: a couple of sounds and the accessory, then a key for each routine you've picked to keep there. Tap one to play it once, and tap it again to stop it. **Choose** picks which of your own routines and the presets get a key.
- **Drive**: pick what drives the wheels, **1 stick**, **2 sticks** (forward/back on one, steering on the other) or **Buttons**. The dome is always the same three keys: hold left or right to turn it, tap Center to face it front. Also a big Stop key, a top-speed limit, calibrated start power, adjustable deadzone, response curve and ramps, plus gamepad support. Upright the drive control sits at the bottom under your thumb; sideways it's on the left with the dome keys on the right, Center above the two turn keys. Sideways in Buttons mode the cross splits between the hands: forward and back on the left, and the two steer keys on the right under the dome keys. A **Parked** key beside Stop locks the wheels, for a droid on a shelf: it's kept per droid across restarts, the wheel sticks lock, and the app holds back every wheel frame above zero speed, from the sticks, the gamepad, routines and the console, plus the droid's own scripts unless you've seen them stay put. Stops, the dome, sounds and lights still go through. **Buttons** swaps the stick for four direction keys like the droid's own remote: hold to drive at the remote's fixed speeds; two at once arc, like forward and left. When the build sheet has jets or blasters, a key plays their sound from the chip and flashes their lights.

The built-in reactions run inside the droid, so the app can't filter their motor commands or know in advance which ones roll the wheels, and nobody has published that. So it learns per droid: after a reaction plays unparked, the Routines tab's Reactions list asks whether the wheels moved. The lamp beside each reaction shows the answer (green stays put, red moves, dark not seen yet), and only green ones play while parked. Your own routines need none of this: drive steps are held while parked but dome, sound and light steps run, so **Shelf chatter** (dome, chirps and dome lights) works on a shelf as it is.
- **Sound & light**: two sides, switched at the top. **Lights** has the light keys in even rows: the dome's, the accessory port's two, and a last row for all of them at once, **Auto** (hand them back to the droid's own animation) and **Freeze**. **Sounds** has volume (0–31), then the 12 sound banks as a grid of keys. Pick a bank and one set of keys plays from it: a random track, the next track, or tracks 1 to 6. How many tracks a group holds depends on the personality chip, and a track the chip doesn't have plays nothing; groups 9 and 10 are usually empty. Press and hold a silent track to grey it out for that chip.
- **Build sheet**: pick the droid's line, part shapes, colors and accessories, and the app draws it to match.
- **Backdrop**: the droid stands in one of six scenes from Galaxy's Edge, from the Falcon's corridor to the Star Destroyer hangar in Rise of the Resistance, on the Droid screen, the build sheet and the share card. The droid keeps its usual size, so it's as easy to tap; the photo is zoomed and moved to fit it, so the droid stands on the photo's floor and the scene is to scale for a real droid of its line: an R or A-LT as tall as R2-D2 (1.09 m), a C as tall as Chopper (1.04 m), a BB as tall as BB-8 (67 cm). Each photo carries the spot on its floor where the droid stands and how tall an inch is there, worked out from the horizon and things of known size (the crate by the Falcon's doorway, the barriers, the landing-gear chocks, the stormtroopers). Workshop → Backdrop picks a scene, none, or a photo of your own; your own has no scale to go by, so it just fills the view.
- **Share**: from the Droid screen, a card for your droid written up as a Black Spire Outpost registry record: its drawing, line, chip, each part with its paints dabbed beside it, what's fitted, and a registry number. Three looks: a plain datacard, standing on a backdrop, or as a hologram. The Share key sends it as a picture through Android's share sheet. The registry number is made from the droid's name and claim date, never its Bluetooth address.
- **Routines**: a small scripting language (drive, spin, dome, sound, LEDs, scripts, waits, loops). The tab lists your own routines, then the presets; tap Run to play one once. **Edit** opens a routine on the editor page, to change it, test it as it stands and save it; **New routine** starts from a short script that runs as it is and shows most of the commands, each with a note. Presets stay as they ship, so theirs is **Copy**, and saving makes your own. **Reactions** lists the droid's built-in park-reaction scripts.
- **Beacons** (in the Workshop): the phone broadcasts park location beacons or other-droid beacons, so the droid reacts the way it does in the park. The bytes match Droid Toolbox's. If your droid stays quiet, the page lists what to rule out (see How sure each part is).
- **Console** (in the Workshop): send raw hex frames and see notifications (dome limit events, firmware info). This is how to probe unknown commands.

## Install

Grab the APK from the latest [release](../../releases) or the build artifacts on the Actions tab.

## Building and signing

`./gradlew assembleRelease` works with JDK 17+ and the Android SDK. Locally it signs with your debug key. CI signs with the release key when these repository secrets are set:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | the release keystore, base64-encoded |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | `droidrepo` |
| `KEY_PASSWORD` | key password |

To publish a release, either push a `v*` tag or run the Build workflow by hand (Actions → Build → Run workflow) with a release tag such as `v0.14.0`. Both build, sign and attach the APK to a GitHub release. A manual run creates the tag on the commit it built.

## Using it

Turn the droid on and its remote **off**. A droid connected to anything else stops advertising.

## Protocol summary

Service `09b600a0-3e42-41fc-b474-e9c0c8f0c801`, command characteristic `…b1` (write), notify `…b0`.

Frame: `[0x20 | (len-1)] [0x42 multipurpose / 0x00 otherwise] [cmd] [0x40 | payload len] payload`

| What | Bytes |
|---|---|
| Login (send twice on connect) | `22 20 01` |
| Motor | `29 00 05 46 [dir<<4 \| motor] [speed] [ramp ms BE16] [delay BE16]`, dir 0 fwd / 8 back, motor 0 L / 1 R / 2 head |
| Dome rotate (R) | `2b 42 0f 48 44 02 [00 left / ff right] [speed] [ramp BE16] 00 00` |
| Dome center | `27 42 0f 44 44 01 [speed] [offset]` |
| Audio op | `27 42 0f 44 44 00 [op] [arg]`: 0x1F select group, 0x18 play track, 0x10 random from group, 0x0E volume (0–31), 0x48/0x49 LED on/off, 0x4A/0x4B LED manual/auto |
| Next track | `26 42 0f 43 44 00 1c` |
| Script | `25 00 0c 42 [id] 02`. **13 is a full-throttle motor test and is blocked.** |
| Heartbeat | `23 00 0e 40` (sent after 8 s idle) |

Motor quirk (from pyDroidDepot, seen on a real R2): a zero only stops a motor running in the direction it was sent with. The app sends a zero in the old direction before reversing or stopping.

Beacon manufacturer data (company 0x0183): location `0A 04 [loc 1-7] [minutes*12] [0x80+|dBm|] 01`, droid `03 04 44 [01|0x80 paired] [0x80+aff*2] [personality]`.

## Tests

`./gradlew testDebugUnitTest` runs 266 tests on the JVM. They check every frame byte-for-byte against the reference implementations, the roster, build sheet and part drawings, and the view model against a fake droid that records each frame it's sent (`FakeHardware` swaps in for Bluetooth). Robolectric runs every screen, the claim flow, the GATT link against mocked Bluetooth objects, and the activity's gamepad handling.

`./gradlew koverHtmlReportDebug` writes a coverage report to `app/build/reports/kover/htmlDebug`. CI runs `koverVerifyDebug`, which fails the build below 80% of lines; it's at 90%.

## How sure each part is

The tests can't stand in for the droid itself. These parts are the least certain:

- **Byte 2 of motor frames.** pyDroidDepot sends `0x00` and the older WebBluetooth write-up sends `0x42`. Both are reported to work. If motors don't respond, try the other one in the console: `2942054600a0012c0000` spins the left wheel forward, and `29420546000000000000` stops it.
- **Dome.** It uses the multipurpose "rotate R head" command. If that does nothing on your unit, turn on *Workshop → Motors and wiring → Drive dome as motor 2*.
- **Beacon reactions.** Not yet seen working from this app on a real droid. The payloads match Droid Toolbox's byte for byte, so what's left is around them: logging in turns off the droid's own advertising, and whether it still listens for beacons while connected is unknown, so test with the app disconnected and the droid switched on; a droid reacts at most once a minute; and the beacon's own signal threshold can rule the phone out (the page now starts at the most forgiving, -80 dBm). One difference from the park's beacons is that Android leaves the flags field out of a broadcast it calls non-connectable. *Send the flags field too* on the Beacons page adds it, as an experiment: nobody has shown whether droids care.
- **Wheel direction.** If arcade turning is mirrored, turn on *Workshop → Motors and wiring → Swap left and right wheels*.

## Droids

**Your droids** lists every droid you've claimed. Open it by tapping the droid's name at the top of any screen, or from the Workshop. Each one keeps its own name, start power, wheel and dome wiring switches, and volume. Selecting a droid loads its calibration. Stick feel (deadzone, response, top speed, ramps) applies to every droid. The app drives one droid at a time.

No droid to hand yet? **Build one first** adds a droid from its build sheet alone: it gets a suggested name (rename it from the list), shows on the Droid screen and can be shared as a card, but there is nothing to connect to. Its key on the bar and in the list reads **Claim it**; claiming a real droid from there gives that droid the name and build you already chose, in place of the stand-in.

To add a real one, tap **Claim a droid**:

1. **Find:** a scanner shows droids in range. Closer droids sit nearer the centre, and droids you've already claimed show in green.
2. **Identify:** the app links to the droid. Make it chirp or flash its lights to check it's the one you meant.
3. **Bolt:** press and hold the restraining bolt until it seats, with a haptic tick as it winds in. The droid then plays its activation reaction.
4. **Build:** fill in the build sheet (below), or skip it and do it later from the droid's card.
5. **Tag:** name it, or take a suggested designation in its series' style that avoids well-known canon names.

Updating from 0.3 turns your old single-droid calibration into a saved droid called "My droid".

![Claim flow](docs/claim.png)

## Build sheet

The droid can't report its colors or parts over Bluetooth. Its advert only carries the personality chip, affiliation and whether it's paired to a remote. So you enter the build by hand and the app draws a front view from it. The drawing shows in the claim flow, on the claim tag, on each droid's card, beside its name on every screen, on the share card, and on the Droid screen, where it's also a control panel.

Every paint row ends in a pot to **mix your own** color (hue, strength and brightness), for a custom paint job. Body detail pieces and accessory panels come as separate pieces that needn't match: switch on **A color for each piece** under either to paint them one by one.

The parts library follows Disney's Droid Depot page:

| Line | Parts |
|---|---|
| R-series | dome, body, center leg or wheel, R side legs |
| C-series (Chopper style) | flat-top dome, body, center wheel, C side legs |
| A-LT series | dome, body, extendable A-LT side legs, no center leg |
| BB-series | head and body sphere (the connection plate and motivator sit inside) |

R, C and A-LT parts fit each other, so any dome, body and leg set can go on any of those lines. The build sheet shows the catalog as drawn parts to tap:

| Slot | Parts |
|---|---|
| Domes | R2 (4), R3 clear-top (3), R4 (2), R5 (3), R0 (2), R6 (3), C (4), A-LT (2) |
| Bodies | R (3), C (2), A-LT (2) |
| Leg sets | R (3, with center leg), C (2, with center wheel), A-LT (2, treads, no center) |
| Extras | jet or blaster attachments (light up from the accessory port, mask 8/16), body detail pieces, accessory panels, A-LT accent strips, C dome arms and antenna, body extender, tow cable and crate, R-series tools |
| BB heads | round (4), flat (3), tall (3) |
| BB body spheres | rings (3), hub (3), wedge, plain, cutaway |

The catalog and its colors follow Bobby Sussman's *Droid Parts, series R, C & A-LT* chart (v1.0, [Galaxy's Edge Explorers](https://galaxysedgeexplorers.com)). The part drawings are Sam's own (see Part art below), not traces of the chart. Droid Depot keeps changing its range, so every slot also has **Paint your own**: pick the shape, then main and trim colors from 15 swatches. BB heads and spheres are each drawn in their own colors, so they're picked whole.

![Your droids, the build step and the Lights side of Sound & light](docs/build.png)

When a droid has no build sheet yet, the Droid screen draws a guess from its personality chip. The default chips name their line (R-Series, BB-Series, C1-Series, A-LT Unit). Color chips fit both R and BB units, so for those the guess is an R-unit.

Control is the same for every line, because the line can't be read from the droid either. The drawing leaves the dome lights out, because which lights each dome shows, and where, isn't known yet (see Dome lights below).

## Part art

The droids are drawn with Sam's part drawings, one SVG per part shape, in `app/src/main/assets/part-art`. They're all drawn to one scale, and the app works out each droid's size and joints from the parts themselves:

- the side legs stand on the ground, and the body hangs from them by its shoulder bumps;
- the center leg or wheel stands on the ground under the body's middle, and the body extender goes on over the skirt;
- the dome sits on the body's dome ring; Chopper's arms and antenna plug into the dome's top;
- jets or blasters plug into the outside of the legs, the plug pushed right in and the attachment leaning in a little at the top, and glow when their accessory light is on. They share the accessory port, so fitting one takes the other off;
- R-series tools stand in the tall front panels of an R body, three a side: articulated arm, computer terminal arm and power charge arm on the left; utility saw, grasping arm and data probe on the right;
- the tow cable hooks onto the body's right side, with its crate on the ground.

A BB unit's head sits on top of its sphere. The sheet's BB parts were drawn larger than the astromech parts, so the pack shrinks them to Droid Depot's sizes (a BB unit about 10 in tall, an R unit about 12.5 in). A droid that fits is drawn at the same scale as any other, so droids compare by size; a wide one (tow crate, articulated arm) is shrunk to fit.

### Your own drawings

In **Workshop → Part art**, load SVG files, or a ZIP of them, to replace any of the bundled drawings. Each file replaces one part shape everywhere it's drawn: the droid, the part tiles and the Droid screen. The files stay in the app's private storage. Turn them off with **Use my part drawings**, or remove them with **Remove all**; the bundled drawings come back.

The easiest start is to edit the bundled files. In each SVG:

- coordinates are in the bundled set's units. Keep a replacement at the same scale as the part it replaces.
- shapes with `class="body"` take the colorway's main color and `class="accent"` its trim. Each keeps its drawn color as a `fill` attribute (not in `style`), and `data-main` and `data-trim` on the root name that colorway, which is then drawn exactly as drawn. Anything without a class keeps its colors.
- `class="detail"` (the R body's pills), `class="panels"` (the R body's lower boxes) and `class="strips"` (the A-LT grille fills) take the matching accessory's color when it's fitted. To let each piece take a color of its own, number them instead: `detail-1` and `detail-2` (upper, lower), `panels-1` to `panels-5` (left tall, left small, inner left, center, right), one class per shape.
- rects with ids `mount-…` mark the joints, at the top level, in viewBox units, outside any transformed group. A missing mount falls back to an edge of the drawing.

| Part | Mounts |
|---|---|
| Body | `mount-dome` (top of the dome ring), `mount-legs` (the shoulder bumps), `mount-extender` (top of the skirt), `mount-tow`, and on the R body `mount-tools-left` and `mount-tools-right` (the front panels) |
| Dome | `mount-body` (its seat), `mount-arm-left`, `mount-arm-right`, `mount-antenna` |
| Side leg | `mount-body` (the shoulder tab), `mount-acc` (where jets and blasters clip), `mount-ground` |
| Center leg or wheel | `mount-ground` |
| Jet, blaster | `mount-leg` (the plug that pushes into the leg: all of it goes in, behind the leg), `mount-glow` (where it lights up) |
| Arm, antenna | `mount-dome` (the plug) |
| Tool, extender | `mount-body` (the plug, or the top edge) |
| BB body sphere | `mount-head` (where the head's bottom sits), `mount-ground` |
| BB head | `mount-body` (its bottom edge) |
| Tow cable | `mount-body` (the hook end), `mount-ground` (the crate's bottom) |

Side legs, jets, blasters and the left dome arm are drawn for the left side and mirrored for the right. A file named after a catalog part, like `dome-r6-red.svg`, overrides the shape's file for that one colorway; the clear A-LT dome ships that way, as `dome-alt-clear.svg`. Files can be up to 1 MB each, and up to 200 per load. Anything not named below is skipped and listed in the report.

| File | Part | Also accepted |
|---|---|---|
| `R2.svg` | R2 dome |  |
| `R3.svg` | R3 dome |  |
| `R4.svg` | R4 dome |  |
| `R5.svg` | R5 dome |  |
| `R6.svg` | R6 dome |  |
| `R0.svg` | R0 dome |  |
| `C-flat.svg` | C flat dome | `C-taper.svg` |
| `C-round.svg` | C round dome |  |
| `A-LT.svg` | A-LT dome | `AL7.svg` |
| `R-body.svg` | R body |  |
| `C-body.svg` | C body |  |
| `A-LT-body.svg` | A-LT body | `AL7-body.svg` |
| `R-leg.svg` | R side leg |  |
| `C-leg.svg` | C side leg |  |
| `A-LT-leg.svg` | A-LT side leg | `AL7-leg.svg` |
| `R-center-leg.svg` | R center leg |  |
| `C-center-wheel.svg` | C center wheel |  |
| `C-arm-left.svg` | C dome arm, left |  |
| `C-arm-right.svg` | C dome arm, right (optional) |  |
| `C-antenna.svg` | C dome antenna |  |
| `extender.svg` | Body extender |  |
| `jet.svg` | Jet | `jet-left.svg` |
| `blaster.svg` | Blaster | `blaster-left.svg` |
| `tow-cable.svg` | Tow cable and crate |  |
| `tool-articulated-arm.svg` | Articulated arm |  |
| `tool-computer-terminal.svg` | Computer terminal arm |  |
| `tool-power-charge.svg` | Power charge arm |  |
| `tool-data-probe.svg` | Data probe |  |
| `tool-grasping-arm.svg` | Grasping arm |  |
| `tool-utility-saw.svg` | Utility saw |  |
| `BB-round-head.svg`, `BB-flat-head.svg`, `BB-tall-head.svg` | BB heads |  |
| `BB-rings-body.svg`, `BB-hub-body.svg`, `BB-wedge-body.svg`, `BB-plain-body.svg`, `BB-cutaway-body.svg` | BB body spheres |  |

BB heads and spheres carry no recolor classes: each file is one colorway. The shape's file is its first colorway, and the others ship as catalog-part files such as `dome-bb-round-black.svg` and `body-bb-hub-purple.svg`.

## Stick tuning

In Workshop → Driving (the slider key beside the drive mode on the Drive tab opens it too):

- **Drive like the remote (on by default):** past a third of its travel, the drive stick is one of eight buttons, each at one speed, like the droid's own remote. Forward and back run at top speed, turning on the spot runs at turn speed, and the diagonals arc. Off, speed follows how far you push.
- **Turn speed:** how fast the droid spins on the spot, compared with driving straight. A sideways push within about 22 degrees of the axis turns on the spot.
- **Turn while driving:** how much the inside wheel slows when you steer while driving, so forward and a turn together make an arc. The outside wheel keeps the driving speed; the inside one runs at a share of it, down to 30% at the default with the steering hard over. A motor stalls under start power, so once the share would put the inside wheel below it, that wheel stops and the droid swings round it. A slight sideways drift while driving (under about 8 degrees with a proportional stick) is ignored, so a straight push stays straight.
- **Deadzone (0–30%):** stick travel ignored around centre, measured round the stick rather than per wheel. The dashed ring on each dial shows it, or the button threshold when driving like the remote.
- **Response:** linear, or curved for finer control just above start power.
- **Start power:** the minimum that actually turns each motor, set by calibration in Workshop → Motors and wiring and saved per droid.
- **Top speed (Drive tab) and dome top speed:** measured from start power, so 0% is the slowest the motor turns and 100% is full. Routines are held to it too.
- **Drive ramp and dome ramp:** the motor ramp sent with each command, set separately.
- **Reverse pause (120 ms by default):** how long a wheel rests at stop before the sticks start it the other way, so a flick from forward to back doesn't throw the motor against a wheel that's still rolling. Going back to the way it was rolling doesn't wait, and routines keep their own timing.

## Motor start power

The droid's motors stall (they hum without turning) below a minimum speed value. The sticks map any movement past the deadzone onto start power → top speed, so there's no dead stretch at the bottom of the stick. To measure start power, open Workshop → Motors and wiring and hold a calibrate key: the speed rises slowly, and letting go when the motor turns saves the value. Routine speeds below start power are raised to it.

## LEDs

### Dome lights

The droid has three dome light bits (1, 2, 4, from pyDroidDepot). Every dome seems to sit over the same light board, with the shell's openings deciding what shows through, and nobody has published which dome shows which. So there's a check, in **Workshop → Dome lights** (the Droid screen links to it until the dome's been checked): connected, tap **Check this dome's lights**. The app blinks one bit at a time, with the others held off, and you say where you see it: left, middle, right or nothing. The answers are saved for that dome shape, on every droid that has one. After that, the dome keys show only the lights that dome has, named by where they appear. Until a dome is checked, the keys assume all three, except the A-LT dome, which has only left and middle.

Accessory LEDs (mask 8/16) are in the accessory port and need the jet or blaster attachments plugged in. Both light up and have their own sound groups (11 blaster, 12 thruster). Which side is 8 and which is 16 is unverified. The LED masks come from pyDroidDepot alone. The Workshop's Dome lights page has probe keys for the unmapped bits 32/64/128, under **Unmapped bits**.

## Gamepad

The sticks and triggers are fixed. Left stick drives (one stick) and right stick X turns the dome; with two sticks the left stick's Y is forward/back and the right stick's X steers. The triggers turn the dome in every mode. In Buttons mode the D-pad is the remote's direction keys: hold it to drive at the remote's fixed speeds (two directions at once arc), and the left stick drives while it's let go.

Every button can be rebound in **Workshop → Gamepad**: A, B, X, Y, L1, R1, both stick clicks, Start, Select and the four D-pad directions each take one action from a list (stop, park, fire the accessory, hold to turn the dome or drive, center the dome, the sounds, next track, volume, run or stop the routine, or nothing). Press a button on the pad and its row lights up, so you needn't know what your pad calls it. Out of the box: A/B/X/Y play sounds, L1 stops everything, R1 centers the dome, D-pad up/down changes volume, left is next track, right is the alert sound, Start runs the routine open in the editor, saved or not, and Select stops it.

## Next steps

1. Capture the official app's traffic (Bluetooth HCI snoop log, on any older phone that can still install it) to confirm the motor and dome frames and to decode `FLASH_PAIRING_LED` and the script-writing commands (cmd 0x06 / 0x0D).
2. Upload custom scripts to the droid (script slots above 13), so routines can run without the phone.
3. Pull per-personality track counts into the Sound tab.

## Look

Black Spire Outpost workshop. Controls are chunky keycaps in the spirit of Andor's prop brief: bone keys for sounds, dark keys for everything else, ochre for the main action and oxide for Stop. Each key sits on a visible side wall and travels when pressed. Latching keys stay pressed in. Getting around is Material's navigation bar in the outpost's colours, the open screen on an ochre pill, with icons drawn as plain strokes to sit with the stencil type. Drive mode, on/off settings and beacon tags also get a chrome-ring lamp, the bezel-and-lens light from the original trilogy sets, mounted beside the key so your thumb never covers it. Panels are rounded sheet metal with slotted screws, on a dusk-stone palette. Type is Big Shoulders Stencil for headings and Archivo Narrow for text, both under the SIL Open Font License, with licenses in `licenses/`.

## Credits

Backdrop photos by Sam (safwyls), taken at Star Wars: Galaxy's Edge.

Part drawings by Sam (safwyls). The parts catalog follows Bobby Sussman's Droid Parts chart (Galaxy's Edge Explorers). Protocol knowledge comes from [pyDroidDepot](https://github.com/Graimalkin/pyDroidDepot) (MIT), [Droid-Toolbox](https://github.com/ruthsarian/Droid-Toolbox) (MIT) and [baptistelaget's WebBluetooth write-up](https://medium.com/@baptistelaget/controlling-disneys-droids-from-droid-depots-with-webbluetooth-febbabe50587). Not affiliated with Disney or Lucasfilm.

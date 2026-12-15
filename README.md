# Droid Repo (POC)

![Drive, Droids and Beacons screens](docs/screens.png)

An Android controller for Galaxy's Edge Droid Depot droids, built on community reverse engineering. Kotlin + Jetpack Compose, minSdk 31, no network access, no accounts.

## What it does

- **Drive**: two touch sticks (one stick: drive + dome; split: forward/back + steering; or tank: one wheel per stick), a big Stop key, a top-speed limit, calibrated start power, adjustable deadzone, response curve and ramps, plus gamepad support. A **Parked** key beside Stop locks the wheels, for a droid on a shelf: it's kept per droid across restarts, the wheel sticks lock, and the app holds back every wheel frame above zero speed, from the sticks, the gamepad, routines and the console, plus the droid's own scripts unless you've seen them stay put. Stops, the dome, sounds and lights still go through.

The built-in reactions run inside the droid, so the app can't filter their motor commands or know in advance which ones roll the wheels, and nobody has published that. So it learns per droid: after a reaction plays unparked, the Routines tab asks whether the wheels moved. The lamp beside each reaction shows the answer (green stays put, red moves, dark not seen yet), and only green ones play while parked. Your own routines need none of this: drive steps are held while parked but dome, sound and light steps run, so **Shelf chatter** (dome, chirps and dome lights) works on a shelf as it is.
- **Sound**: volume (0–31), random track from any of the 12 audio groups, or a specific track.
- **Build sheet**: pick the droid's line, part shapes, colors and accessories, and the app draws it to match.
- **Lights**: dome and accessory lights on and off from keys, or handed back to the droid's own animation. A light check finds which lights each dome shows, and where. Above the keys, tap the drawn droid to turn its dome, play a sound or light its jets and blasters.
- **Routines**: a small scripting language (drive, spin, dome, sound, LEDs, scripts, waits, loops) with presets, plus the droid's built-in park-reaction scripts.
- **Beacons**: the phone broadcasts park location beacons or other-droid beacons, so the droid reacts the way it does in the park.
- **Console**: send raw hex frames and see notifications (dome limit events, firmware info). This is how to probe unknown commands.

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

To publish a release, either push a `v*` tag or run the Build workflow by hand (Actions → Build → Run workflow) with a release tag such as `v0.6.3`. Both build, sign and attach the APK to a GitHub release. A manual run creates the tag on the commit it built.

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

## How sure each part is

Unit tests check every frame byte-for-byte against the reference implementations, plus the roster, build sheet and tap zones (76 tests). Nothing has been run against a droid yet. These parts are the least certain:

- **Byte 2 of motor frames.** pyDroidDepot sends `0x00` and the older WebBluetooth write-up sends `0x42`. Both are reported to work. If motors don't respond, try the other one in the console: `2942054600a0012c0000` spins the left wheel forward, and `29420546000000000000` stops it.
- **Dome.** It uses the multipurpose "rotate R head" command. If that does nothing on your unit, turn on *Setup → Drive dome as motor 2*.
- **Beacon reactions while connected.** Logging in turns off the droid's own advertising. Whether it still reacts to beacons while connected is unknown, so test beacons with the app disconnected.
- **Wheel direction.** If arcade turning is mirrored, turn on *Setup → Swap left and right wheels*.

## Droids

The Droids tab lists every droid you've claimed. Each one keeps its own name, start power, wheel and dome wiring switches, and volume. Selecting a droid loads its calibration. Stick feel (deadzone, response, top speed, ramps) applies to every droid. The app drives one droid at a time.

To add one, tap **Claim a droid**:

1. **Find:** a scanner shows droids in range. Closer droids sit nearer the centre, and droids you've already claimed show in green.
2. **Identify:** the app links to the droid. Make it chirp or flash its lights to check it's the one you meant.
3. **Bolt:** press and hold the restraining bolt until it seats, with a haptic tick as it winds in. The droid then plays its activation reaction.
4. **Build:** fill in the build sheet (below), or skip it and do it later from the droid's card.
5. **Tag:** name it, or take a suggested designation in its series' style that avoids well-known canon names.

Updating from 0.3 turns your old single-droid calibration into a saved droid called "My droid".

![Claim flow](docs/claim.png)

## Build sheet

The droid can't report its colors or parts over Bluetooth. Its advert only carries the personality chip, affiliation and whether it's paired to a remote. So you enter the build by hand and the app draws a front view from it. The drawing shows in the claim flow, on the claim tag, on each droid's card, and on the Lights tab, where it's also a control panel.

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
| Extras | jet and blaster attachments (light up from the accessory port, mask 8/16), body detail pieces, accessory panels, A-LT accent strips, C dome arms, body extender, tow cable and crate, drum kit |

The catalog and its colors follow Bobby Sussman's *Droid Parts, series R, C & A-LT* chart (v1.0, [Galaxy's Edge Explorers](https://galaxysedgeexplorers.com)). The drawings are the app's own, not traces of the chart. Droid Depot keeps changing its range, so every slot also has **Paint your own**: pick the shape, then main and trim colors from 14 swatches.

![Drawn droids, the build step and the Lights tab](docs/build.png)

When a droid has no build sheet yet, the Lights tab draws a guess from its personality chip. The default chips name their line (R-Series, BB-Series, C1-Series, A-LT Unit). Color chips fit both R and BB units, so for those the guess is an R-unit.

Control is the same for every line, because the line can't be read from the droid either. The drawing leaves the dome lights out, because which lights each dome shows, and where, isn't known yet (see Dome lights below).

## Custom part art

You can replace the built-in drawings with your own. In **Setup → Part art**, load SVG files, or a ZIP of them. Each file replaces one part shape everywhere it's drawn: the droid, the part tiles and the Lights tab. The files are copied into the app's private storage and stay on the phone; the app ships no part art of its own. Turn them off with **Use my part drawings**, or remove them with **Remove all**.

One drawing per shape covers every colorway. In each SVG:

- the group with `id="body"` takes the colorway's main color, and `id="accent"` its trim color (`main` and `trim` work too, as ids or classes). Anything else, such as a `shading` group, keeps its own colors. Child shapes shouldn't set their own `fill`.
- a `glass` group is a clear-plastic overlay. For clear colorways (the R3s, the clear A-LT), the body takes the base color and the glass shows at 45% opacity.
- an optional rect with `id="anchor"` marks the part of the drawing that fills the slot, for example the body without the dome ring drawn above it. Without one, the whole viewBox is used.
- put markers at the top level, in viewBox units, not inside a transformed group.
- the viewBox sets the drawing's units. A `width` and `height` on the root, which Inkscape and Illustrator always write, are ignored.

Domes are fitted to the body's width and sit on its top edge. Bodies are fitted to the same width and stand on the skirt line, and a body drawing replaces the built-in skirt. Side legs and center pieces are fitted to their height and stand on the ground. The right leg is the left one mirrored, and so is the right dome arm unless you supply `C-arm-right.svg`. The other extras sit where the built-in ones do.

A file named after a catalog part, like `dome-r6-red.svg`, overrides the shape's file for that one colorway, for parts whose paint pattern differs. Files can be up to 1 MB each, and up to 200 per load. Anything not named below is skipped and listed in the report.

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
| `R-leg.svg` | R side leg | `R-leg-front.svg` |
| `C-leg.svg` | C side leg | `C-leg-front.svg` |
| `A-LT-leg.svg` | A-LT side leg | `AL7-leg-front.svg` |
| `R-center-leg.svg` | R center leg | `R-foot-front.svg` |
| `C-center-wheel.svg` | C center wheel | `C-wheel-front.svg` |
| `C-arm-left.svg` | C dome arm, left |  |
| `C-arm-right.svg` | C dome arm, right |  |
| `R-pill-upper.svg` | Body detail piece, upper | `R-strip-upper.svg` |
| `R-pill-lower.svg` | Body detail piece, lower | `R-strip-lower.svg` |
| `A-LT-strip-long.svg` | A-LT accent strip, long | `AL7-long.svg` |
| `A-LT-strip-short.svg` | A-LT accent strip, short | `AL7-short.svg` |
| `extender.svg` | Body extender | `C-AL7-bracket.svg` |

## Stick tuning

In Setup:

- **Deadzone (0–30%):** stick travel ignored around centre. The dashed ring on each dial shows it.
- **Response:** linear, or curved for finer control just above start power.
- **Start power:** the minimum that actually turns each motor, set by calibration and saved per droid.
- **Top speed (Drive tab) and dome top speed:** measured from start power, so 0% is the slowest the motor turns and 100% is full. Routines are held to it too.
- **Drive ramp and dome ramp:** the motor ramp sent with each command, set separately.

## Motor start power

The droid's motors stall (they hum without turning) below a minimum speed value. The sticks map any movement past the deadzone onto start power → top speed, so there's no dead stretch at the bottom of the stick. To measure start power, open Setup and hold a calibrate button: the speed rises slowly, and letting go when the motor turns saves the value. Routine speeds below start power are raised to it.

## LEDs

### Dome lights

The droid has three dome light bits (1, 2, 4, from pyDroidDepot). Every dome seems to sit over the same light board, with the shell's openings deciding what shows through, and nobody has published which dome shows which. So the Lights tab has a check: connected, tap **Check this dome's lights**. The app blinks one bit at a time, with the others held off, and you say where you see it: left, middle, right or nothing. The answers are saved for that dome shape, on every droid that has one. After that, the dome keys show only the lights that dome has, named by where they appear. Until a dome is checked, the keys assume all three, except the A-LT dome, which has only left and middle.

Accessory LEDs (mask 8/16) are in the accessory port and need the jet or blaster attachments plugged in. Both light up and have their own sound groups (11 blaster, 12 thruster). Which side is 8 and which is 16 is unverified. The LED masks come from pyDroidDepot alone. The Lights tab has probe buttons for the unmapped bits 32/64/128.

## Gamepad

Left stick drives (one stick). Right stick X turns the dome. In split mode the left stick's Y is forward/back, the right stick's X steers, and the triggers turn the dome. In tank mode the sticks are wheels and the triggers turn the dome. A/B/X/Y play sounds, L1 stops everything, R1 centers the dome, D-pad up/down changes volume, Start runs the routine, Select stops it.

## Next steps

1. Capture the official app's traffic (Bluetooth HCI snoop log, on any older phone that can still install it) to confirm the motor and dome frames and to decode `FLASH_PAIRING_LED` and the script-writing commands (cmd 0x06 / 0x0D).
2. Upload custom scripts to the droid (script slots above 13), so routines can run without the phone.
3. Pull per-personality track counts into the Sound tab.

## Look

Black Spire Outpost workshop. Controls are chunky keycaps in the spirit of Andor's prop brief: bone keys for sounds, dark keys for everything else, ochre for the main action and oxide for Stop. Each key sits on a visible side wall and travels when pressed. Latching keys stay pressed in. The open tab is a latched bone key. Drive mode, on/off settings and beacon tags also get a chrome-ring lamp, the bezel-and-lens light from the original trilogy sets, mounted beside the key so your thumb never covers it. Panels are rounded sheet metal with slotted screws, on a dusk-stone palette. Type is Big Shoulders Stencil for headings and Archivo Narrow for text, both under the SIL Open Font License, with licenses in `licenses/`.

## Credits

The parts catalog follows Bobby Sussman's Droid Parts chart (Galaxy's Edge Explorers). Protocol knowledge comes from [pyDroidDepot](https://github.com/Graimalkin/pyDroidDepot) (MIT), [Droid-Toolbox](https://github.com/ruthsarian/Droid-Toolbox) (MIT) and [baptistelaget's WebBluetooth write-up](https://medium.com/@baptistelaget/controlling-disneys-droids-from-droid-depots-with-webbluetooth-febbabe50587). Not affiliated with Disney or Lucasfilm.

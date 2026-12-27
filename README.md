# SysUI Tweaks

Xposed module that customizes SystemUI and the launcher on **LineageOS 24 (Android 17)**. It changes the unlock
animations, adds a pill with what's playing and a bubble with your notifications to the lock screen, puts an
island around the camera, and gives the lock screen shortcuts, the status bar, the quick settings, the
notification panel, the volume, the back gesture, the power menu, the home screen folders, the long-press
menu and the recent apps the same look:

| Part | Styles | Settings |
|---|---|---|
| Lock screen exit | 12 styles, instant, random and custom | duration, intensity, curve, notification delay, when the fade starts |
| Fingerprint and face | rings, hexagons, shockwave, glow, particles, confetti, spiral, random, no effect | duration, color, opacity, size, reach, amount, curve, hide the effect while holding your finger down |
| PIN and pattern | 7 as a whole, 4 key by key, instant, random | duration, intensity, curve, key order and gap |

The **Custom** exit style combines size, movement, rotation, 3D tilt and blur. Each of the three has a switch, and
its page shows every style as a small moving picture, drawn with the same numbers SystemUI will use: tap one to
play it and pick it. Turning a part off and on again brings back the one you had.

## Style

Everything shares one style: material, color, roundness and motion. Pick a ready-made one (Subtle, Glass, Vivid,
Minimal or One color) and fine-tune it, in **Style** or in each part. The preview walks through all of them: lock
screen, player, unlock, island with the status bar, quick settings, panel, volume, back gesture, power menu,
folders, long-press menu, app drawer, icons and page dots, recent apps.

- **Main color**: from the wallpaper, from the cover of what's playing, or your own. The pill, the island, the
  volume, the status bar, the quick settings and the fingerprint effect follow it when their color is set to *Main color*, and each
  can have a different one instead. With nothing playing, the cover gives way to the wallpaper. Picking a ready-made style
  changes which parts follow it, never the color itself.
- **Material**, for the pill, the bubble, the shortcuts, the player, the notifications, the power menu, the folders, the long-press menu and the app drawer: frosted (shows the wallpaper
  blurred, with a lit edge and some shadow), plain, or glass, which also bends the background at the edges and
  is experimental. Notifications don't bend it: with glass they look frosted.
- **Colored outline**: a line in the color of what they show, around the island, the pill, the bubble, the
  notifications and the rest: the cover, the app that sent the notification, the timer… It follows the color chosen for the
  island, and an app's own color wins. It dims while the music is paused and goes away on the always-on display.
- **Motion**: natural, calm (slower, no bounces), springy or crisp. It sets how the island, the pill, the
  bubble, the player, the status bar, the notifications, the folders, the long-press menu and the lock screen move. Durations and curves you've
  chosen yourself stay as they are.

You can save your own styles and share them as a file. A style keeps how everything looks and moves, including
the unlock effects and the sizes, but not what each part shows, its gestures or whether it's on. Values in an
imported file go through the same limits as the controls, and anything that isn't part of a style is ignored.
Settings that a style doesn't know, because it was saved with an older version, stay as they are.

**Automatic style**, in the same page, puts another style on at night (between two hours, or while the dark theme
is on) or with one of Android's modes, such as Sleeping or Do Not Disturb, and brings yours back afterwards. A
mode wins over the night, and has to be enabled in Android to be listed. It changes how things look, never whether they're on. The phone isn't woken up for it.

With automatic text color, backgrounds get darker if the wallpaper is too bright. With a live wallpaper there is
no way to know what is behind them, so they look plain, with the edge and the shadow.

## Apps

In **Apps**, choose where each one shows up: everywhere, only while the phone is unlocked, only on the lock
screen, or only in the notification panel. While unlocked that covers the island and Android's own banners; on
the lock screen, the bubble, the list and the always-on display. The music it plays follows the same rule, in the
island and in the pill. Nothing is ever taken out of the panel, and sounds stay as set in Android.

Calls and alarms always come through, whatever the rule. If you tap a notification's chip in the status bar, it
opens too.

Each app can also have its own color, for its cards in the island and in the panel, and for the bubble while it
announces it. It wins over the color of the style.

Apps with a rule come first in the list, then the ones that notified you last. The module tells the app which
ones they are; it's kept in memory only and never leaves the phone. Rules aren't part of the styles you export,
but they are in the backup, which names the apps that have one.

The lock screen part goes through the same check SystemUI already uses to hide notifications there
(`KeyguardNotificationVisibilityProvider`). If a future version changes it, everything shows as usual.

## Music pill

Off by default. It sits between the two lock screen shortcuts and shows what the phone is playing (any app
with media controls); it can also hide the large player. It doesn't recognize music around you, as «Now
Playing» does on Pixels. When paused it stays for 10 minutes, or as long as you choose.

It has two shapes. The floating pill, the default, takes the material of the style. **Plasma** flows up from
the bottom edge of the screen instead, in the same thick black liquid as the volume: it rises towards your
finger, ripples when the song changes, and sinks back when it has nothing to show.

It comes in as a drop and stretches to fit the song, swells under your finger, and flips the cover when the
song changes. While paused, the cover dims and shows the resume icon.

Tap it to pause or resume. Swipe it up, or touch and hold it, and it grows into a full-screen player, with
the large cover, the progress bar and the buttons over the blurred wallpaper. The swipe can be turned off
and the other two gestures can be changed; blur, dimming and duration are in the advanced options.

The player follows your finger and can be caught halfway. Swipe down or tap the cover to close it, and swipe
the cover sideways to change songs.

The player background takes the colors of the cover, darkened as much as needed to keep the text readable.
While it plays, those colors drift slowly. They can be kept still, or the background left black.

Below the fingerprint icon, the player shows synced lyrics when there are any. The module's app looks them
up on [LRCLIB](https://lrclib.net), sending it the title, the artist and the duration, and only while the
player is open. It can be turned off. Lyrics don't appear in the preview, nor on phones whose fingerprint
sensor isn't in the lower half of the screen.

The pill shares its spot with the indication text («Charging…»), which is hidden while the pill is showing.
Fingerprint, face and security messages push it aside for a moment.

## Notification bubble

Off by default. It gathers the lock screen notifications in a bubble above the pill, with the app icons and
how many more there are, and keeps the clock large. Without music, it moves down to the pill's spot. When a
notification arrives, its icon joins the others and the bubble widens for a moment to say who it's from. If
its content is hidden on the lock screen, it's hidden there too.

Tap it or swipe it up and the list rises like a curtain, the clock shrinks, and you can keep scrolling to
the last one. Drag down or tap outside to close it. While it's open, the fingerprint icon is hidden and the
sensor doesn't respond.

The list is SystemUI's own, so it keeps its gestures and groups. On the always-on display you only see the
ones the system allows there: Do Not Disturb, for example, may hide some.

## Lock screen shortcuts

Off by default. The two shortcuts at the bottom of the lock screen get the material, the corners and the color
of the pill between them, and sprout along with it when the screen turns on.

- While you hold one, a line closes around it, so you can see how much is left. Let go before it does and it
  goes back. It can be turned off.
- When it turns something on, like the flashlight, color fills it from the center. It's the same color as the
  quick settings that are on: Android's, or the main color.

Which shortcuts there are, where they go and what they do is up to Android, and so is the way they grow into
the app they open. Android would make them half as big again while you hold them, right over the pill: that's
the only thing that's stopped. The clock isn't touched.

They're still Android's own views. The module only swaps their background and tints the icon, and if anything
fails it puts both back.

## PIN pad

Off by default. The keys of the PIN get the material, the corners and the color of the pill.

- **They're born as drops**, row by row, when you're asked for the PIN.
- **When you touch one** it swells, color fills it from under your finger, and the ones next to it move aside a
  little.
- **What you type** is a row of drops: each one splits off the previous one, and goes back into it when you delete
  it. If it's wrong, they turn red, shake and leave together. It can be turned off.

If **Enhanced PIN privacy** is on in Android's settings, which key you touch isn't shown here either. The module
never reads what you type, only how many digits there are. The keys, the vibration and the unlocking are Android's
own, and how the PIN leaves is still **PIN and pattern animation**. If anything fails, Android's PIN pad comes back.
The pattern and the password aren't touched.

## Fingerprint icon

Off by default. It redraws the icon over the fingerprint sensor, on the lock screen and when an app asks for it.

- **Four drawings**: lines, fine lines, dots or a ring, in the main color or in Android's, and from 70 to 130% of
  its size. The padlock that takes its place when your finger isn't enough is drawn the same way.
- **On a drop of the material**, which swells under your finger. It can be turned off.
- **While it reads**, a line closes around your finger. If it matches, it opens up and leaves; if it doesn't, it
  turns red and shakes.
- **When the screen wakes** it draws itself line by line or, if it was already on the always-on display, a wave
  runs through it.
- **On the always-on display** it's thinner and has nothing behind it. It can be left to Android.

Nothing moves right under your finger while it reads, and the module doesn't touch the sensor or how it's read:
Android still decides what to show, where and when. The effect over the whole screen is still **Fingerprint and
face**. If anything fails, Android's icon comes back.

## Camera island

Off by default. While the phone is unlocked, the camera hole widens to tell you what's going on: music,
calls, timers, screen recordings, downloads, and the flashlight with its brightness. It also speaks up for a
moment when charging starts, when headphones connect, and when the ringer, Do Not Disturb or airplane mode
change. If there are two things, the less important one splits off into a circle. Each can be turned off.

Swipe the island sideways to bring the next one forward. It stays there until something more important
starts, such as a call.

Tap it to open a card below the camera, with the music controls or the notification's buttons; swipe up or
tap outside to close it. Touch and hold the island, or tap the card, to open the app. Swiping down from the
island still opens the panel. It doesn't show in landscape, in full screen, or for the app you already have
in front of you.

What tapping, holding and swiping do can be changed: for example, tap to pause, or swipe to change songs. So can
its height around the camera, the color of the card (from what it shows, the main color, or black),
and what goes first when there are several things: the usual order, music, or the latest. Calls always
go first. The island itself is always black and round, so it blends into the camera.

Notifications that Android would show as a banner drop from the island like a droplet, with their buttons,
and you can reply without leaving what you're doing. They go back by themselves after five seconds, or
as long as you choose, or when you swipe up. Incoming calls wait until you answer; swipe them up and they stay in
the island, still ringing.

Android decides what deserves a banner, as always, and still shows it itself when the island can't: with the
phone locked or in landscape, with the panel open, while sharing the screen, and for alarms.

The status bar makes room for it, and the Android chips it would repeat are removed while it shows. The ones
for sharing or casting the screen always stay.

It's a window of SystemUI itself: no permissions, no service, no permanent notification. The idea and the way
it moves come from Droidbubble, part of [droidtools](https://github.com/Velocity081/droidtools): same timings
and bounces; the code is our own.

### On the lock screen

The island is there too, but only with what the lock screen doesn't already show: the flashlight, with its
brightness and a button to turn it off, and those brief changes to Bluetooth, the ringer, Do Not Disturb or
airplane mode. Music, notifications and charging have their own place there, so they aren't repeated.

If the phone has Face Unlock, the island also shows it working: a face that looks around while Android looks for
you, and then a green check or a red shake of the head. It only appears if the search takes a moment, so
unlocking with your finger doesn't make it flicker, and it just goes away if nobody is there. It only reads how
Android's own search is going; it doesn't change it or see the camera.

It's a view inside the lock screen's own window, above the PIN too. It hides with the screen off, on the
always-on display and while the panel or Quick Settings come down. When you unlock with the flashlight on, the
usual island is already underneath, so nothing moves. Both the lock screen and Face Unlock can be turned off on
their own.

## Status bar

Off by default. The clock, the battery and the icons match the island:

- **Color**: black or white depending on what's behind, as in Android, or the main color, light over something dark
  and dark over something light so it can always be read. It fades from one to another when the cover changes.
- **Clock**: its weight, in the same typeface as the island. When the minute changes, only the digits that are
  different roll: the old one leaves upwards and the new one comes from below. With seconds on they don't roll,
  since they'd never stop. This is the small clock in the bar; the one on the lock screen isn't touched.
- **Battery**: a capsule filled with liquid up to the charge left, with or without the percentage. Plugging the phone
  in makes it splash and turn green; it's red at 20% or less, and yellow with Battery Saver. Android's battery can
  stay instead, and it takes the main color too.
- **Icons**: notifications, Wi-Fi, mobile signal, Bluetooth, silent, alarm, VPN, hotspot and NFC can be hidden one by
  one. The rest, like airplane mode or location, always show, because they warn you about something. LineageOS has
  its own list of icons and its own settings for the clock and the battery: they aren't changed, and still apply.

As the island grows, both sides of the bar move slightly outwards with the same spring. The bar on the lock screen
and the one above the panel follow along, except that the one above the panel keeps Android's color.

Where everything goes and when it shows is still up to Android. The color is changed in the one place where it tints
the whole bar (`DarkIconDispatcherImpl`), and the battery is drawn over Android's own, which stays there unseen. So
above the panel you won't see the time left that Android shows next to the battery. If anything fails, the bar goes
back to Android's.

## Quick settings

Off by default. The tiles, the brightness and the player match the cards below them. Each can be left as in Android:

- **Tiles**: dark and see-through when off, like the cards, and lit in Android's color or in the main color when on,
  with the corners of the style and the thin line around them. The text is black or white, whichever reads better.
- **Brightness**: the volume's liquid tube, lying down. The sun's rays grow with the light, and it shows the
  percentage while you hold it. Drag from anywhere, or tap to jump there. The button for automatic brightness
  next to it matches.
- **Player**: the colors of the cover blended into each other instead of the cover itself, with everything else in
  white. When the song changes they fade from one to the other, and they dim while paused.

Which tiles there are, their size, where they go and what they do is up to Android, and so are the buttons and
gestures of the player. Android still decides how bright the screen can get, and explains why when it can't be
changed.

SystemUI draws the tiles and the slider with Compose. The module doesn't bring its own: it changes the colors and
the corners where the tiles ask for them (`TileDefaults`), and puts its bar where the slider would go. Each of the
three goes back to Android's on its own if it fails.

## Notification panel

Off by default. The notifications in the panel become the same card that drops from the island: black at the
top, with the color of the app coming up from the bottom, the corners and the outline of the style, and some
space between them. They arrive one after another as the panel comes down, sink a little under your finger, and
make room for each other with the style's motion.

An open group comes apart into cards of its own, one for the header and one for each notification, a bit closer
together than the rest.

Only the card changes. What's inside, groups, conversations, replies, buttons and swipes are Android's, and a
notification that brings its own background keeps it. So is the blur: Android already blurs the whole panel once,
and the cards just let it through, so there is nothing extra to blur. When Android turns it off, for example to
save battery, the cards turn solid.

On the lock screen they show the wallpaper blurred behind them, like the pill, and go black on the always-on
display. That can be turned off on its own.

It replaces one layer of `NotificationBackgroundView` and asks for the corners the way SystemUI's own parts do
(`Roundable`). If anything fails, every card goes back to Android's.

## Volume

The volume buttons make the edge of the screen flow inwards, right next to them, like a thick black liquid with
a glass tube inside that fills up to the level. It wobbles when the level changes and stretches when there's
nothing left to turn up or down.

Slide along it to change the level. Pull it away from the edge, or tap it, and it flows further to let out the
rest: ring, notifications, alarms, the call you're in and the ringer mode. Push it back to the edge, or touch
anywhere else, to put it away.

It looks the same on the lock screen (that can be turned off), over the notification panel and in full screen,
because it's in a window above all of them. You choose the side, how far down it is, its length and its color.
With the phone sideways the buttons are no longer on that edge, so it's centered, and away from the camera.

Android's panel still shows up with TalkBack or with a pinned app, and the warnings about listening too loud
are always Android's. SystemUI asks for its panel from a single place,
`VolumeDialogControllerImpl.C.onShowRequested()`, and that's where the module answers instead. If anything
fails, the panel comes back on that same press.

## Back gesture

Off by default. Swiping in from the edge to go back pulls a small drop of the same black liquid out of it, with the
arrow inside, instead of Android's bubble. It gathers and the arrow lights up when letting go would take you back,
and the edge takes it in again when you let go. Its size can be changed.

Only the drawing changes. How far you have to swipe, the vibration, the preview of where you're going and the
sensitivity of each edge are Android's: the module reads the values its springs give (`BackPanel`) and draws the
drop with them. If anything fails, the arrow comes back in that same frame.

## Power menu

Off by default. It flows out of the edge next to the power button, lets go of it, and opens into a card with the
material, the corners and the outline of the style. The actions come in one after another, and color fills the one
you press from the center. When you close it, the edge takes it back.

What's behind gets blurred and dimmed, unless Android has window blur off, for example to save battery: then the
card turns almost solid so it can still be read. The blur can be turned off here too.

The actions, their order and what each one does are Android's, and emergency keeps its red. The smaller menus for
powering off and restarting match. Opened from the quick settings, it grows out of that button, as always. With
animations removed it just appears, and if anything fails Android's menu shows in its place.

## Folders

Off by default, under **Home screen**. They belong to the launcher, so it has to be enabled in Vector too (see
[Install](#install)); the app says so if it's missing.

- **Closed**: the pill's material and outline, in the icon shape chosen in Android.
- **Open**: it comes out of its icon like a drop, with the side that travels the farthest going first, and settles
  into a card with the roundness of the style. When you close it, it goes back into the icon. The names inside are
  written in whichever color can be read on it.
- **What's behind** gets blurred, unless Android has window blur off. It can be turned off here too.

What's inside, where it goes, the drag and drop and the name are the launcher's. Only LineageOS' own launcher
(`com.android.launcher3`) is supported. It can't read the wallpaper or what's playing, so SystemUI leaves a tiny
blurred copy, the color of the cover and the current automatic style in the app, and only the launcher is given
them. If anything fails, Android's folders come back.

It works next to Pixel Launcher Enhanced as long as its own folder background is off. That module brings Android's
back every time a folder opens, so it's hidden again.

## Long-press menu

Off by default, under **Home screen**, and also part of the launcher. It's the menu you get by holding an icon, a
folder, a widget or an empty spot, on the home screen and in the app drawer.

- **One card** instead of several pieces and an arrow, with the pill's material, the outline and the roundness of
  the style. Groups are separated by a thin line.
- **It grows out of what you're holding** like a drop, and the options come in one after another, starting with the
  closest one. When you close it, it goes back, from wherever it was.
- What you touch lights up with rounded corners that follow the card's.

Which options there are, where the menu goes and what each one does are Android's, and shortcuts keep the colors of
their app. It adds no blur behind it, so the icon you're holding stays sharp. If anything fails, Android's menu shows
in its place.

## App drawer

Off by default, under **Home screen**, and also part of the launcher.

- **The sheet** that comes up has the color, the opacity, the lit edge, the outline and the roundness of the style.
  Its opacity is the one of the notifications and the quick settings. The blur behind it is the launcher's own, not
  another one on top; when Android turns it off, for example to save battery, the sheet covers more, so the icons
  behind it can't be read through it.
- **It moves like a liquid**: the top edge bows towards where it's going, and the apps trail behind and settle row by
  row, the lowest ones last. It all comes from the speed, so it follows your finger too, and does nothing while the
  drawer is still. How much it bounces depends on the **Motion** of the style, and it's gone if Android's animations
  are off.
- **The search field** matches it. When you type, it grows a little and the outline around it lights up.

The apps, their order, the search results and how the drawer opens and closes are Android's. Colors follow the light
or dark theme, like the names of the apps. If anything fails, Android's drawer comes back.

## Icons and page dots

Off by default, under **Home screen**, and also part of the launcher. Each of the three has its own switch.

- **Page dots**: the page you're on is a drop. When you swipe it stretches to the next dot, thins in the middle and
  pulls its tail in, following your finger, and swells a little as it swallows the dot. It has the color of the
  outline when the style has one. Also inside folders. When the dots show up and fade is Android's.
- **Touching an icon or a folder** makes it sink and spring back, instead of growing. The name of a folder stays
  where it is. How much it bounces depends on the **Motion** of the style.
- **Themed icons** take the main color, on the home screen, in folders and in the drawer, and change along with it
  without reloading. Only the ones Android already shows as themed: turn those on in **Wallpaper & style**. The
  others keep their own colors.

If one of them fails, that one goes back to Android's and the others stay.

## Recent apps

Off by default, under **Home screen**, and also part of the launcher. Everything in it can be chosen separately.

- **Layout**: side by side, as they come; with the ones on the sides smaller; in a stack, with the older ones
  tucked under; or around a big wheel. *How much* sets how far it goes. The card in the middle never leaves its
  place, which is where apps shrink to and open from. The others arrive already in theirs, coming out from under
  the first one in the stack and rolling in around the wheel, and they all leave together when you go home. The
  app you come from is still running behind its card, and it moves with it. Tapping a card on the side brings it
  to the middle and opens it from there. Swiping along the bottom to change apps stays as it was.
- **Size of the cards**, from 75% to 110%. It's changed where Android measures them, so the app you leave shrinks
  right into its card, and the buttons follow.
- **Darken the ones on the sides**, and the **background** (in the advanced options): less of it lets more of the
  wallpaper through.
- **Clear all** and the **free memory**, below the cards; the screenshot button can go. With *Clear all* there, the
  one at the end of the list goes away.
- **Corners**: the cards take the roundness of the style. It's changed where Android decides it, so an app opens
  from its card and shrinks back into it with the same corners.
- **Outline**: a line in the color of each app, inside its card, brighter on the one in the middle. It comes in as
  the app shrinks. It belongs to the outline of the style: with that off, the cards have none either.
- **Buttons, app names and their menu** are made of the material of the style. They show the wallpaper that's
  really behind them as they move, rise into place one after another, and sink when you touch them. The menu of an
  app comes out from under its name like a drop, and goes back in.

With the cards side by side, where they go and how they move is the launcher's. So it works next to Pixel Launcher
Enhanced: that module can keep arranging and darkening them, and the buttons it adds are dressed too. To use a
layout from here, leave its recents style on default, or both would move the same cards. It remembers the corners
from the first time it sees them, so restart the launcher after changing them. Tablets and rotated screens keep the
launcher's layout, and freeform windows in desktop mode keep Android's look. If one part fails, that one goes back
to Android's and the others stay.

## Settings

Everything is under **Interface** in Android Settings, between Display and Wallpaper. The parts are also where
you'd look for them, with their own switch and showing whether they're on:

- **Notifications**: the island and the notification panel.
- **Display**: the status bar and the quick settings.
- **Sound**: the volume.
- **Lock screen**: the music pill, the notification bubble, the shortcuts and the unlock animation.
- **System**, in Gestures: the back gesture and the power menu.

Settings search finds them too. The app icon opens the same page, and it works without Android Settings.

Each part has its own page, with a preview that runs the same code as SystemUI; tap it to play it again. What
they share is in **Style**, the first one.

**Backup**, at the bottom, saves everything to a file: what each part shows, its gestures, your styles and when
they change, and the rules for each app. Restoring it replaces what you have, after asking.

Android Settings can already show entries that other apps declare in their manifest, but only if they come
with the system. The module makes an exception for this one (`SettingsHook`); it changes nothing else there.

The preview shows your lock screen wallpaper. The app can't read it, so the module hands it over while the
app is open. It isn't stored and never leaves the phone.

## Haptics

The pill, the bubble and the island vibrate slightly when something happens: on reaching the point where
letting go opens or closes them, at both ends of the progress bar, when swiping to another song, and when
opening the island or swiping it to something else. You can turn it off in the advanced options of Style, and it
respects Android's touch feedback setting.

## Accessibility

- **Remove animations**: everything goes straight to its place, and the equalizer, the recording dot and long
  titles stay still. The other animation speeds are respected too.
- **Large text**: the cards, the player and the lyrics grow with the system font. Next to the camera and in
  the pill, where space is fixed, text grows only as far as it fits.
- **TalkBack**: reads the pill, the bubble, the player and the island, and offers as actions what the others
  do with a gesture: opening the player, switching activity, or closing a card. The progress and brightness
  bars work like any other slider. A notification isn't taken away while it's being read.
- **Always-on display**: nothing moves there. The phone sleeps between one frame and the next, so changes
  appear all at once.

## Install

1. You need root and [Vector](https://github.com/JingMatrix/Vector) 2.1 or later (the successor to LSPosed;
   earlier versions don't support Android 17).
2. Install the APK and enable the module in Vector for **System UI**, for **Settings** if you want the
   entries in Android Settings, and for the launcher (`com.android.launcher3`) if you want the **Home screen** part.
3. Restart the phone. From then on, settings apply on the next unlock.

In the Vector log, each part writes `SysuiTweaks: active: …` or `NOT available on this version: …`, and each
settings change, `settings read: …`. The app says at the top whether SystemUI is responding.

The APKs in [Releases](https://github.com/user161803/sistemUILineageOS/releases) are signed with the project's own
key since 1.8.1, and install over the published 1.8.0 keeping its settings. An APK you built yourself has another
key, so Android asks you to uninstall it first. The SHA-256 of the certificate, to check with
`apksigner verify --print-certs`:

```
730ec25506d93c6d6dc4cce90db06f373677fc13d9ae830c2c13e34bbef348c5
```

After updating the module there's no need to restart the phone: open the app and tap **Restart SystemUI**.
The module does it itself, and restarts the launcher too; if it isn't loaded or is older than 0.3.0, the app asks
for root.

If SystemUI crashes three times in a row within five minutes, the module turns itself off, whether or not it was
to blame, and the app says so and lets you turn it back on (`Breaker`). Installing another version turns it back
on too. The launcher is counted apart: if that's what crashes, only the home screen part turns itself off.
Restarting them on purpose doesn't count. If that isn't enough, disable the module in Vector or boot
into Magisk/KernelSU safe mode.

## When the original animation is kept

- Lock screen exit: when swiping (your finger drives it), when unlocking with the screen off or on the
  always-on display (the system removes the lock screen at once), with the panel open, when tapping a
  notification, and after entering the PIN (the PIN and pattern effect plays there).
- Password: its animation is tied to the keyboard closing.
- With a custom exit style, the launcher icons come in as a normal window, without their staggered animation.

## Build

Requires JDK 17+ and Android SDK 36.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew testDebugUnitTest    # leaves screenshots of the effects in app/build/previews
```

The release APK comes out unsigned, because the key isn't in the repository: sign it with yours to install it.
For your own use, the debug one is ready as it is.

The APK goes through R8 to drop the parts of Material that aren't used, because SystemUI loads all of its code
into memory. Everything in `dev.sysuitweaks` is left as is (`app/proguard-rules.pro`). The tests don't go
through R8: after changing something in the settings app, open it on a phone or in the emulator.

## Adding a setting

Declare it once in `Prefs.java` (key, limits and when it's shown); the app creates the control and SystemUI
receives it with no other changes. If it's about how something looks, add it to `APPEARANCE` too, so that saved
styles keep it. The backup includes every setting that's in a page.

## Automatic styles

The app keeps which style goes with each moment and sends its values along with the settings; SystemUI puts them
on top while it lasts (`Moments`, `MomentWatcher`). The modes come from `NotificationManager.getZenModeConfig()`,
which only the system can read. If that ever changes, the night still works.

## Adding or fixing hooks

LineageOS builds SystemUI with R8, which removes or inlines many methods: **something being in the source code
doesn't mean it's on the phone**. For example, `startUnlockedRipple()` and `isKeyguardGoingAway()` aren't in
the build. Always check the names with `dexdump` on `/system_ext/priv-app/SystemUI/SystemUI.apk`, and on the
launcher's APK for what's in `Main.atHome`.

The current ones are checked against `lineage-24.0-20261223-nightly-akita`; the full player and the bubble,
against `lineage-24.0-20261215-nightly-tegu`. The test doubles in `app/src/test/java/com/android` mimic those
builds.

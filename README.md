# AA Video on Demand

Android app that shows streaming video sites on the Android Auto screen of the car. The phone app is used to sign in and to change settings; the car screen shows the sites and the playback controls.

> **⚠️ Safety warning: do not watch videos while driving.**
> Use this app only when the vehicle is stopped in a safe place. The driver is solely responsible for how the app is used and for following local traffic laws. The app shows this notice on first launch and asks you to accept it; it is also shown on the car screen each time it starts.

> **Sign in on the phone first.** Open the app on the phone and sign in to each site you want to use. Only then will the videos of your accounts be available on the Android Auto screen.

Sites on the home page: YouTube, Netflix, Disney+, Prime Video, HBO Max, Paramount+, DTV GO, TikTok, Instagram, Facebook, Pluto TV, Twitch, Apple TV+, Flow, Red Bull TV, Plex, Globe Radio (live radio) and IPTV (live TV, see below).

## Installation

Install the app with AAAI:

https://github.com/pablosguajardo/AAAI/releases

The phone app checks how it was installed. If it was not installed with AAAI, it shows a warning and a notification when the car connects, with a button that opens the AAAI releases page.

### Step by Step:
<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_1.jpg" alt="App1" width="250"><img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_2.jpg" alt="App2" width="250"><img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_3.jpg" alt="App3" width="250">

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_4.jpg" alt="App4" width="250"><img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_5.jpg" alt="App5" width="250"><img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_6.jpg" alt="App6" width="250">

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_7.jpg" alt="App7" width="250"><img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAAI_8.jpg" alt="App8" width="250">


Requires Android 10 or newer (API 29).

## What it does

### On the car screen

- Home page with the sites; the chosen site is shown on the car's navigation surface.
- Back, Home and Play/Pause buttons in the top strip. The settings button is on the home page (it can also be shown on every page).
- Back goes to the previous page; when there is no history (for example after the car restarts and resumes a video) it goes to the site's start page. Home always goes to the app's home page.
- Optional previous/next buttons beside the map while watching a video.
- A tap goes to the page, so the site's own controls are used.
- Double tap on the player skips 10 seconds back (left half) or forward (right half).
- To fast-forward or rewind: Click on the video currently playing and select the progress bar; if it cannot be dragged, simply click on the point in the video you wish to view.
- Steering-wheel and media-card controls: play, pause, next, previous and hold to seek.
- Countdown back to the home page when a video ends.
- Next turn of Waze or Google Maps shown over the video.
- Audio-only cover while the car is moving (uses the phone's GPS).
- Keeps playing while another car app is on screen.
- Loading screen and automatic retries while there is no connection.
- Sign-in is done on the phone; the car uses the same session.
- Alert on the car screen: if you press play, next or previous before the app is open in the car, an alert appears and tapping it opens the app.

### IPTV (live TV)

- A live TV browser that is set up on the phone and works on the Android Auto screen.
- The channel database is built into the app (sources: https://github.com/iptv-org/iptv and https://github.com/free-tv/iptv), so no account is needed to browse.
- Filter by language, country and category, or search by name (typing is done on the phone).
- Mark channels as favorites and keep your own list ("Mine"): add your own stream URLs on the phone and play them on the car screen.
- If a channel has several stream URLs, all of them are kept.

### On the phone

- Browser with the same sites, a remote bar to control the car playback and a banner to sign in.
- Settings screen, grouped as Playback and In the car. Options include showing the navigation controls, the settings button outside the home page, and the play/pause button.
- Notifications: the app asks for the notification permission on first launch (needed for the alert on the car screen). "Check alerts" in Settings re-checks it at any time and asks to enable it if it is off.
- Checks GitHub for newer releases.

### Developer mode

For users who want to try items still in testing: tap "Version" in Settings 7 times quickly. This adds extra tiles to the home page and a "Package name" row in Settings. Turn it off from the same screen.


## Languages

English, Spanish, Portuguese, German, French, Italian, Polish, Russian, Turkish, Indonesian and Arabic.

## Screenshots

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAVOD_1.jpg" alt="AAVOD1" width="1024">

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAVOD_2.jpg" alt="AAVOD2" width="1024">

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAVOD_3.jpg" alt="AAVOD3" width="1024">

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAVOD_4.jpg" alt="AAVOD4" width="1024">

<img src="https://raw.githubusercontent.com/pablosguajardo/AAVOD/refs/heads/master/img/screenshots/AAVOD_5.jpg" alt="AAVOD5" width="1024">


## License

[MIT](LICENSE)

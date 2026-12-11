# SpeedVoice GPS v1.0 — experimental

A separate Android 11+ APK (ie.speedvoice.gps) that works offline with GPS and a bundled Irish road geometry and speed-limit database. Does not read the screen or require accessibility. Start and configure while safely parked. Android Auto can run alongside it; routing of navigation audio depends on the hardware. This is not a native Android Auto launcher app.

Uses explicit mapped nonconditional speed-limit values only (km/h or mph). Rejects unreliable fixes, uncertain headings, conflicting road matches, unknown road limits and data over 90 days old. Requires several matching samples before warnings. GPS matching is imperfect; map data may be inaccurate or stale. Alerts may be wrong, delayed or absent. Follow posted signs and vehicle speedometer; no reliance during driving.

Privacy: precise GPS and speed are processed locally during monitoring. No app internet permission, accessibility, screenshots or GPS history. Speech uses the device's chosen TTS provider.

Source and data licence: [DATA_LICENSE.md](DATA_LICENSE.md). The GitHub workflow builds the DB using the public Geofabrik extract, runs road matching tests, then builds and publishes the APK and the derived DB.

The offline data uses independently compressed spatial tiles, limited to nine adjacent grid cells on each lookup.

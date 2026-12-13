# SpeedVoice GPS v1.2 — experimental

Separate Android 11+ APK (ie.speedvoice.gps) with offline Irish OSM road data. No accessibility, screenshots or app internet permission. Set up while safely parked. Android Auto can run alongside it; routing varies by car. Not a native Android Auto launcher app.

v1.2 adds spoken "Ahead" previews for increases and decreases. Two approaching fixes are required. The trigger window opens 8.5 seconds before the change, capped at 225 metres. Audio traffic, GPS errors, unclear junctions, low speed and gaps in coverage can prevent previews. Current-limit confirmation and overspeed checks stay independent. The parked voice test demonstrates a preview.

v1.1: conservative direction fallback when the GPS device supplies speed but omits bearing or bearing accuracy; two straight, accurately measured displacement legs must agree. Specific diagnostics for missing mapped limits, ambiguous roads, weak GPS direction and unavailable road tiles. Does not guess limits or relax existing road-match ambiguity checks. Some roads still have no recorded limit. Silence does not mean you are driving within the legal limit. Follow posted signs and your vehicle speedometer. GPS and offline map data can be inaccurate, stale or absent.

Privacy: precise GPS and speed are processed locally during monitoring. No persistent location history. Speech uses the device's chosen TTS provider. Source and data licence: [DATA_LICENSE.md](DATA_LICENSE.md).

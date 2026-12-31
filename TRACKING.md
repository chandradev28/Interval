# Tracking in Interval

Open **Settings → Tracking** and expand the service you want to use.

1. Tap **Connect**. Sign in with your own account on the provider's website and approve Interval. Trakt and SIMKL return to the app automatically. For MDBList, use the displayed code if prompted and return to Interval.
2. Wait for the first sync. A service marked unavailable needs to be enabled by the developer in a future build. You can keep using local tracking meanwhile.
3. Use **Library Source** to choose where adding or removing a title takes effect. Trakt supports the watchlist and personal lists, SIMKL supports status lists, and MDBList supports the watchlist and static lists. Choose a specific list under **Library list**. Changing sources leaves the other libraries intact. Trakt and MDBList keep Interval-only shelf labels on this device.
4. Use **Watch Progress** independently for resume, Continue Watching and history. For example, combine a Trakt library with SIMKL progress. Newer local playback wins over older remote positions. Interval converts percentages to positions once the player knows the duration. An external player needs to return playback information for Interval to record progress.

## Developer setup

Register **Interval** once per provider. The app never needs user passwords or a shared client secret. Put the three **public client IDs** in [Repository variables](https://github.com/chandradev28/Interval/settings/variables/actions) using **New repository variable**. Only enter the ID itself, without quotes. Variables are read when GitHub Actions builds the APK. Changes require a new APK. A missing ID disables only that provider.

| Variable | Where to register | Preview configuration |
| --- | --- | --- |
| `TRAKT_CLIENT_ID` | [Trakt My Apps](https://developer.trakt.tv/apps) | Create a development app, enable browser sign-in with PKCE and register `com.chandradev.interval.preview://login/oauth/trakt`. Invite testers in Trakt. |
| `SIMKL_CLIENT_ID` | [SIMKL developer settings](https://simkl.com/settings/developer/) | Choose AUTH V2 and **Mobile, desktop & browser apps**. Register `com.chandradev.interval.preview://login/oauth/simkl`. Interval requests `media:read media:write`. |
| `MDBLIST_CLIENT_ID` | [MDBList developer portal](https://mdblist.com/developer/) | Register an OAuth app with device authorization and write access. This flow uses no redirect. The metadata API key in Integrations is separate. |

For unsigned-by-Preview development builds, the default URI scheme is `com.chandradev.interval.dev`. Use the same variable names in the environment for non-Actions builds.

### Verified links for public distribution

[Trakt production access](https://developer.trakt.tv/docs/create-an-app) requires a domain you control and a separate production client ID. Use HTTPS also if a provider does not accept the development scheme.

1. Set the optional repository variable `INTERVAL_OAUTH_HOST` to your hostname without protocol or path, for example `login.example.org`. This switches **both** redirect addresses to HTTPS.
2. Register `https://login.example.org/oauth/trakt` and `https://login.example.org/oauth/simkl` with the respective services, substituting your actual hostname. No trailing slash. Update the client IDs to match those registrations.
3. Serve [the Preview association file](docs/assetlinks.preview.json) as `https://login.example.org/.well-known/assetlinks.json` with JSON content type and no redirects. Merge it with existing entries if present. It contains only the public signing fingerprint and package name verified by the Preview workflow. For another signing certificate or package use the corresponding values. See [Android App Links](https://developer.android.com/training/app-links/configure-assetlinks).
4. Build and install the configured APK. Verify link handling on a device before inviting users. Avoid logging OAuth callback query strings on the website.

## What gets shared

Automatic scrobbling sends the title identifiers, episode numbers and playback percentage to each enabled service. Each card has separate switches for playback, watched history, episode progress, ratings and watchlists. A service may update its own history or watchlist in response to playback. Playing a title alone does not add it to the local Library. The normal completion rule uses 90% or credits. Selecting another threshold uses that percentage or the end of playback.

**Private mode** uses local sources and pauses outbound sync. Changes made while private stay local. Previously queued changes resume when private mode ends. **Disconnect** clears the local connection and queued changes for that account. You can also revoke access at the provider.

**Import watched history** explicitly copies watched dates and episode marks into local history. It preserves newer dates and does not invent watch hours. Statistics count actual measured viewing time separately from completions. Removing a SIMKL list entry can also remove its remote watched history. Interval asks before removing it.

**Sync now** refreshes the account. **Sync activity** shows failures and pending writes. Connect TMDB under Integrations for title ID matching and Next Up when a service lacks season information. Interval requests season counts for up to 20 recent unfinished shows per refresh. Items without matching IDs are skipped and counted. A failed refresh leaves the last usable snapshot available.

## Checks for a device with test accounts

- Connect each service, deny or expire a code, reconnect, and restart the app. Confirm disconnected options remain unavailable and credentials never appear in activity messages.
- Choose different library and progress services. Switch lists, save and remove a test title, then return to Interval Library. Verify the original local membership and likes.
- Play a movie, an episode and a special. Pause, seek, change sources, stop, resume, finish and replay. Check all enabled accounts, Continue Watching, episode marks and Statistics. Confirm buffering and seeking alone do not create completions.
- Disable a sync category and check the next change. Repeat in private mode. Make changes offline, reconnect and check pending writes. Disconnect with a pending change and confirm another account never receives it.
- Check a stale remote position against a newer local play, a newer completion against an old resume position, and repeated history imports. Check denied or expired authorization, an unavailable provider and a title without a matching ID.

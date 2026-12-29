# Tracking in Interval

Open **Settings → Tracking** to connect Trakt, SIMKL or MDBList. Each service needs a registered OAuth application with device authorization. This checkout contains no application credentials for those services.

1. Expand the service card. Use **Application settings** to find the provider's settings. Enter the client ID and, for Trakt, the client secret from your own application. Only enter credentials on your device. The MDBList metadata API key in Integrations is separate.
2. Tap **Connect**, open the provider in your browser and approve the code. Return to Interval before the code expires. After the first sync, choose either or both sources.
3. Use **Library Source** to choose where adding or removing a title takes effect. Trakt supports the watchlist and personal lists, SIMKL supports status lists, and MDBList supports the watchlist and static lists. Choose a specific list under **Library list**. Changing sources leaves the other libraries intact. Trakt and MDBList keep Interval-only shelf labels on this device.
4. Use **Watch Progress** independently for resume, Continue Watching and history. For example, combine a Trakt library with SIMKL progress. Newer local playback wins over older remote positions. Interval converts percentages to positions once the player knows the duration. An external player needs to return playback information for Interval to record progress.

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

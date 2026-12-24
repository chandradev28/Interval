# Interval fallback API

Run `python -B api/server.py` with Python 3.10 or newer. The service binds to localhost on port 8765. Keep credentials in process environment variables, outside Git and the APK.

- `MDBLIST_API_KEY` enables metadata by IMDb ID.
- `JUSTWATCH_PARTNER_TOKEN` enables Indian offers using the [JustWatch Partner API](https://apis.justwatch.com/docs/api/). A consuming UI must show the branded JustWatch link returned with each offer panel.

GET /health checks the server only. GET /v1/movie/tt0137523/550 or /v1/show/tt0903747/1396 requests title data. Omit the final numeric TMDB ID to use the ID from MDBList when available. The server never contacts TMDB. The numeric ID permits a direct partner lookup even when MDBList is down.

HTTP 200 can include partial results. Inspect errors for missing providers. HTTP 503 means neither provider returned usable data. Successful responses are cached in memory in ten-minute windows.

This prototype is local only. Before connecting the Android app, configure an authenticated HTTPS deployment with rate limits and confirm redistribution rights. Do not expose this development server publicly.

Run tests with `python -B -m unittest discover -s api`.
